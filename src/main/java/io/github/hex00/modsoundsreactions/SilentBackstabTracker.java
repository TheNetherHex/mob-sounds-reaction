package io.github.hex00.modsoundsreactions;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Кратковременный трекер тихих бэкстабов (на 2–4 тика), чтобы сам удар,
 * крит/взмах и мгновенная смерть моба (ENTITY_DAMAGE / ENTITY_DIE) не издавали шума.
 */
public final class SilentBackstabTracker {

    private static final long SILENT_WINDOW_TICKS = 4L;
    private static final Map<UUID, Long> SILENT_VICTIMS = new HashMap<>();
    private static final Map<UUID, Long> SILENT_ATTACKERS = new HashMap<>();

    private SilentBackstabTracker() {
    }

    public static void markSilent(UUID victimId, UUID attackerId, long gameTime) {
        cleanup(gameTime);
        if (victimId != null) {
            SILENT_VICTIMS.put(victimId, gameTime);
        }
        if (attackerId != null) {
            SILENT_ATTACKERS.put(attackerId, gameTime);
        }
    }

    public static boolean isVictimSilent(UUID victimId, long gameTime) {
        if (victimId == null) {
            return false;
        }
        Long markedTick = SILENT_VICTIMS.get(victimId);
        return markedTick != null && (gameTime - markedTick) >= 0L && (gameTime - markedTick) <= SILENT_WINDOW_TICKS;
    }

    public static boolean isAttackerSilent(UUID attackerId, long gameTime) {
        if (attackerId == null) {
            return false;
        }
        Long markedTick = SILENT_ATTACKERS.get(attackerId);
        return markedTick != null && (gameTime - markedTick) >= 0L && (gameTime - markedTick) <= 2L;
    }

    private static void cleanup(long gameTime) {
        if (SILENT_VICTIMS.size() > 32) {
            SILENT_VICTIMS.entrySet().removeIf(e -> (gameTime - e.getValue()) > SILENT_WINDOW_TICKS || gameTime < e.getValue());
        }
        if (SILENT_ATTACKERS.size() > 32) {
            SILENT_ATTACKERS.entrySet().removeIf(e -> (gameTime - e.getValue()) > SILENT_WINDOW_TICKS || gameTime < e.getValue());
        }
    }
}