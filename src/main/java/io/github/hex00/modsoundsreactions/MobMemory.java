package io.github.hex00.modsoundsreactions;

import net.minecraft.core.BlockPos;

/**
 * Долговременная память моба об игроке: уверенность (0..100), последняя позиция и таймер охоты.
 */
public final class MobMemory {

    private float confidence;
    private BlockPos lastKnownPos;
    private int memoryTicks;
    private long lastNoiseTick;

    public MobMemory(float confidence, BlockPos lastKnownPos, int memoryTicks, long lastNoiseTick) {
        this.confidence = Math.clamp(confidence, 0.0F, 100.0F);
        this.lastKnownPos = lastKnownPos;
        this.memoryTicks = Math.clamp(memoryTicks, 0, getMaxMemoryTicks());
        this.lastNoiseTick = lastNoiseTick;
    }

    public static int getMaxMemoryTicks() {
        return Math.max(60, ModConfig.get().mobMemorySeconds * 20);
    }

    public float getConfidence() {
        return this.confidence;
    }

    public BlockPos getLastKnownPos() {
        return this.lastKnownPos;
    }

    public int getMemoryTicks() {
        return this.memoryTicks;
    }

    public long getLastNoiseTick() {
        return this.lastNoiseTick;
    }

    public void recordSighting(BlockPos playerPos, long gameTime) {
        this.confidence = 100.0F;
        this.lastKnownPos = playerPos.immutable();
        this.memoryTicks = getMaxMemoryTicks();
        this.lastNoiseTick = gameTime;
    }

    public void addSoundConfidence(float delta, BlockPos soundPos, long gameTime, boolean setHuntMemory) {
        this.confidence = Math.min(100.0F, this.confidence + delta);
        this.lastKnownPos = soundPos.immutable();
        this.lastNoiseTick = gameTime;
        if (setHuntMemory) {
            int maxTicks = getMaxMemoryTicks();
            int soundHuntTicks = Math.min(maxTicks, Math.round(maxTicks * 0.7F));
            this.memoryTicks = Math.max(this.memoryTicks, soundHuntTicks);
        }
    }

    public void tickMemoryTimer() {
        if (this.memoryTicks > 0) {
            this.memoryTicks--;
        }
    }

    public void decayConfidence(float amount) {
        if (this.confidence > 0.0F) {
            this.confidence = Math.max(0.0F, this.confidence - amount);
        }
    }

    public void expireHunt() {
        this.memoryTicks = 0;
        this.lastKnownPos = null;
        this.confidence = Math.min(this.confidence, 40.0F);
    }
}