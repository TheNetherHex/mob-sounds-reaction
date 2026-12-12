package io.github.hex00.modsoundsreactions;

import net.minecraft.core.BlockPos;

/**
 * Данные о звуковом событии в памяти моба.
 *
 * @param pos        координата источника звука
 * @param strength   сила звука
 * @param timestamp  игровой тик (level.getGameTime())
 * @param borderline true, если звук услышан на дальней границе слышимости (75-100% R_final)
 */
public record SoundAlert(BlockPos pos, double strength, long timestamp, boolean borderline) {

    public SoundAlert(BlockPos pos, double strength, long timestamp) {
        this(pos, strength, timestamp, false);
    }
}