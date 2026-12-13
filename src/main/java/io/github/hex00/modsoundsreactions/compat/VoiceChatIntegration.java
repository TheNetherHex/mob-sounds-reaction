package io.github.hex00.modsoundsreactions.compat;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import io.github.hex00.modsoundsreactions.MobSoundsReaction;
import io.github.hex00.modsoundsreactions.ModConfig;
import io.github.hex00.modsoundsreactions.SoundDebug;
import io.github.hex00.modsoundsreactions.SoundEmitter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class VoiceChatIntegration implements VoicechatPlugin {

    private static final long EMIT_INTERVAL_MS = 80L;
    private static final double INSTANT_JUMP_DB = 6.0;
    private static final long STALE_DECODER_MS = 300_000L; // 5 минут неактивности

    private static final class PlayerVoiceState {
        final OpusDecoder decoder;
        double peakDb = -127.0;
        double lastEmittedDb = -127.0;
        boolean whispering = false;
        long lastEmitMs = 0L;
        long lastPacketMs;

        PlayerVoiceState(OpusDecoder decoder, long nowMs) {
            this.decoder = decoder;
            this.lastPacketMs = nowMs;
        }
    }

    private final Map<UUID, PlayerVoiceState> playerStates = new ConcurrentHashMap<>();
    private volatile long lastCleanupMs = 0L;

    @Override
    public String getPluginId() {
        return MobSoundsReaction.MOD_ID;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophonePacket);
        registration.registerEvent(VoicechatServerStoppedEvent.class, this::onServerStopped);
    }

    private void onMicrophonePacket(MicrophonePacketEvent event) {
        ModConfig cfg = ModConfig.get();
        if (!cfg.enableVoiceChat) {
            return;
        }

        VoicechatConnection connection = event.getSenderConnection();
        if (connection == null || connection.getPlayer() == null) {
            return;
        }

        Object rawPlayer = connection.getPlayer().getPlayer();
        if (!(rawPlayer instanceof ServerPlayer player) || player.isSpectator()) {
            return;
        }

        MicrophonePacket packet = event.getPacket();
        if (packet == null) {
            return;
        }

        byte[] opusData = packet.getOpusEncodedData();
        if (opusData == null || opusData.length == 0) {
            return;
        }

        long now = System.currentTimeMillis();
        UUID playerId = player.getUUID();

        PlayerVoiceState state = this.playerStates.computeIfAbsent(playerId, id -> {
            OpusDecoder decoder = event.getVoicechat().createDecoder();
            return new PlayerVoiceState(decoder, now);
        });

        double emitPeakDb = -127.0;
        boolean emitWhispering = false;
        boolean shouldEmit = false;

        synchronized (state) {
            if (state.decoder.isClosed()) {
                this.playerStates.remove(playerId, state);
                return;
            }

            short[] pcm = state.decoder.decode(opusData);
            if (pcm == null || pcm.length == 0) {
                return;
            }

            double db = calculateDbfs(pcm);
            boolean packetWhispering = packet.isWhispering();
            double effectivePacketDb = packetWhispering ? (db - 10.0) : db;

            state.lastPacketMs = now;
            if (db > state.peakDb) {
                state.peakDb = db;
                state.whispering = packetWhispering;
            } else if (packetWhispering) {
                state.whispering = true;
            }

            boolean intervalElapsed = (now - state.lastEmitMs) >= EMIT_INTERVAL_MS;
            boolean loudSpike = effectivePacketDb >= cfg.voiceSilenceThresholdDb
                    && effectivePacketDb >= (state.lastEmittedDb + INSTANT_JUMP_DB);

            if (intervalElapsed || loudSpike) {
                emitPeakDb = state.peakDb;
                emitWhispering = state.whispering;
                double candidateDb = emitWhispering ? (emitPeakDb - 10.0) : emitPeakDb;

                if (candidateDb >= cfg.voiceSilenceThresholdDb) {
                    state.lastEmittedDb = candidateDb;
                    state.lastEmitMs = now;
                    shouldEmit = true;
                } else if (intervalElapsed) {
                    state.lastEmittedDb = -127.0;
                }

                state.peakDb = -127.0;
                state.whispering = false;
            }
        }

        cleanupStaleStates(now);

        if (!shouldEmit) {
            return;
        }
        final boolean isWhispering = emitWhispering;
        double effectiveDb = isWhispering ? (emitPeakDb - 10.0) : emitPeakDb;
        double thresholdDb = cfg.voiceSilenceThresholdDb;
        if (effectiveDb < thresholdDb) {
            return;
        }

        double baseStrength = mapDbToStrength(effectiveDb, thresholdDb);
        if (isWhispering) {
            baseStrength *= 0.5;
        }


        double finalStrength = baseStrength * (cfg.voiceNoiseMultiplierPercent / 100.0);
        if (finalStrength <= 0.5) {
            return;
        }

        ServerLevel serverLevel = player.level();
        serverLevel.getServer().execute(() -> {
            if (!player.isRemoved() && player.isAlive()) {
                SoundEmitter.emitVoiceSound(serverLevel, player.getEyePosition(), finalStrength, player, isWhispering);
                SoundDebug.logVoice(player, effectiveDb, finalStrength, isWhispering);
            }
        });
    }

    private void onServerStopped(VoicechatServerStoppedEvent event) {
        for (PlayerVoiceState state : this.playerStates.values()) {
            synchronized (state) {
                if (!state.decoder.isClosed()) {
                    state.decoder.close();
                }
            }
        }
        this.playerStates.clear();
    }

    private void cleanupStaleStates(long now) {
        if ((now - this.lastCleanupMs) < 60_000L) {
            return;
        }
        this.lastCleanupMs = now;
        this.playerStates.entrySet().removeIf(entry -> {
            PlayerVoiceState state = entry.getValue();
            synchronized (state) {
                if ((now - state.lastPacketMs) > STALE_DECODER_MS) {
                    if (!state.decoder.isClosed()) {
                        state.decoder.close();
                    }
                    return true;
                }
            }
            return false;
        });
    }

    private static double calculateDbfs(short[] pcm) {
        double sumSq = 0.0;
        for (short sample : pcm) {
            sumSq += (double) sample * (double) sample;
        }
        double rms = Math.sqrt(sumSq / pcm.length);
        if (rms < 1.0) {
            return -127.0;
        }
        return 20.0 * Math.log10(rms / 32768.0);
    }

    private static double mapDbToStrength(double db, double thresholdDb) {
        if (thresholdDb >= -32.0) {
            double t = Math.clamp((db - thresholdDb) / Math.max(1.0, -thresholdDb), 0.0, 1.0);
            return 4.0 + t * 22.0;
        }
        if (db < -32.0) {
            double span = Math.max(4.0, -32.0 - thresholdDb);
            double t = Math.clamp((db - thresholdDb) / span, 0.0, 1.0);
            return 4.0 + t * 4.0;
        }
        if (db < -18.0) {
            double t = Math.clamp((db - (-32.0)) / 14.0, 0.0, 1.0);
            return 10.0 + t * 6.0;
        }
        double t = Math.clamp((db - (-18.0)) / 18.0, 0.0, 1.0);
        return 18.0 + t * 8.0;
    }
}