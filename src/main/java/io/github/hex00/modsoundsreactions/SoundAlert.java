package io.github.hex00.modsoundsreactions;

import net.minecraft.core.BlockPos;

/**
 * Данные о звуковом событии в памяти моба.
 *
 * @param pos            координата цели навигации (для берега — сухой блок берега)
 * @param actualSoundPos реальная точка источника звука (для взгляда в воду / бегства от эпицентра)
 * @param strength       сила звука
 * @param timestamp      игровой тик
 * @param borderline     услышан ли звук на дальней границе слышимости
 * @param hazard         true, если это опасный близкий взрыв/молния (вызывает FLEE)
 */
public record SoundAlert(
        BlockPos pos,
        BlockPos actualSoundPos,
        double strength,
        long timestamp,
        boolean borderline,
        boolean hazard
) {
    public SoundAlert(BlockPos pos, double strength, long timestamp) {
        this(pos, pos, strength, timestamp, false, false);
    }

    public SoundAlert(BlockPos pos, double strength, long timestamp, boolean borderline) {
        this(pos, pos, strength, timestamp, borderline, false);
    }
}