package io.github.hex00.modsoundsreactions.client;

import io.github.hex00.modsoundsreactions.ModConfig;
import io.github.hex00.modsoundsreactions.NoiseHudPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;

/**
 * Настраиваемый HUD-шумометр с полной поддержкой локализации (Minecraft 26.4).
 */
public final class NoiseHudOverlay {

    private static final int BAR_WIDTH = 100;
    private static final int BAR_HEIGHT = 5;
    private static final int MINIMAL_BAR_WIDTH = 86;
    private static final int MINIMAL_BAR_HEIGHT = 4;
    private static final int SEGMENTS = 8;
    private static final int BLOCK_SEGMENTS = 6;
    private static final double MAX_NOISE_SCALE = 25.0;
    private static final double LOUD_THRESHOLD = 17.0;

    private static final long PEAK_HOLD_NANOS = 500_000_000L;
    private static final long SHAKE_DURATION_NANOS = 300_000_000L;

    private static final int COLOR_BG            = 0x90000000;
    private static final int COLOR_BORDER        = 0xB02C2C2C;
    private static final int COLOR_BORDER_DANGER = 0xD0AA2222;
    private static final int COLOR_TRACK         = 0xCC161616;
    private static final int COLOR_TICK_MARK     = 0xAA000000;
    private static final int COLOR_PEAK          = 0xFFFFFFFF;
    private static final int COLOR_EMPTY_BLOCK   = 0xFF555555;

    private static final int COLOR_LABEL         = 0xFFE6E6E6;
    private static final int COLOR_SILENT_TEXT   = 0xFF9E9E9E;
    private static final int COLOR_SNEAK         = 0xFF999999;
    private static final int COLOR_RAIN          = 0xFF55AAFF;
    private static final int COLOR_ALERT_1       = 0xFFFFFF55;
    private static final int COLOR_ALERT_2       = 0xFFFF9900;
    private static final int COLOR_ALERT_3       = 0xFFFF3333;

    private static final Component COMP_PREFIX       = Component.translatable("hud.mob-sounds-reaction.prefix");
    private static final Component COMP_PREFIX_COLON = Component.translatable("hud.mob-sounds-reaction.prefix_colon");
    private static final Component COMP_QUIET        = Component.translatable("hud.mob-sounds-reaction.status.quiet");
    private static final Component COMP_MEDIUM       = Component.translatable("hud.mob-sounds-reaction.status.medium");
    private static final Component COMP_LOUD         = Component.translatable("hud.mob-sounds-reaction.status.loud");
    private static final Component COMP_TAG_SNEAK    = Component.translatable("hud.mob-sounds-reaction.tag.sneaking");
    private static final Component COMP_TAG_RAIN     = Component.translatable("hud.mob-sounds-reaction.tag.rain");

    private record ThemePalette(int quiet, int medium, int loud) {}

    private static final ThemePalette PALETTE_TRAFFIC = new ThemePalette(0xFF55FF55, 0xFFFF9900, 0xFFFF3333);
    private static final ThemePalette PALETTE_SCULK   = new ThemePalette(0xFF15808D, 0xFF29DFEB, 0xFF82FFFF);
    private static final ThemePalette PALETTE_MONO    = new ThemePalette(0xFFAAAAAA, 0xFFD4D4D4, 0xFFFFFFFF);

    private static double displayedNoise = 0.0;
    private static double peakNoise = 0.0;
    private static boolean muffledByRain = false;
    private static int mobAlertState = 0;

    private static float hudAlpha = 0.0F;
    private static long peakHoldEndNanos = 0L;
    private static long shakeEndNanos = 0L;
    private static long lastFrameNanos = System.nanoTime();

    private NoiseHudOverlay() {
    }

    public static void onPacketReceived(NoiseHudPayload payload) {
        if (payload == null) {
            return;
        }

        mobAlertState = payload.maxMobAlertState();

        double incoming = payload.noiseStrength();
        if (incoming > 0.0) {
            long now = System.nanoTime();
            displayedNoise = Math.max(displayedNoise, incoming);
            muffledByRain = payload.muffledByRain();

            if (incoming >= peakNoise) {
                peakNoise = incoming;
                peakHoldEndNanos = now + PEAK_HOLD_NANOS;
            }
            if (incoming >= LOUD_THRESHOLD) {
                shakeEndNanos = now + SHAKE_DURATION_NANOS;
            }
        }
    }

    public static void reset() {
        displayedNoise = 0.0;
        peakNoise = 0.0;
        muffledByRain = false;
        mobAlertState = 0;
        hudAlpha = 0.0F;
        peakHoldEndNanos = 0L;
        shakeEndNanos = 0L;
        lastFrameNanos = System.nanoTime();
    }

    public static void extract(GuiGraphicsExtractor graphics) {
        ModConfig cfg = ModConfig.get();
        if (!cfg.enableHud) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator()) {
            return;
        }

        long now = System.nanoTime();
        double dtSec = Math.clamp((now - lastFrameNanos) / 1_000_000_000.0, 0.0, 0.1);
        lastFrameNanos = now;

        if (!mc.isPaused()) {
            if (displayedNoise > 0.0) {
                double decayRate = Math.max(4.5, displayedNoise * 1.65);
                displayedNoise = Math.max(0.0, displayedNoise - decayRate * dtSec);
                if (displayedNoise <= 0.05) {
                    displayedNoise = 0.0;
                    muffledByRain = false;
                }
            }

            if (peakNoise > displayedNoise) {
                if (now >= peakHoldEndNanos) {
                    double peakDrop = Math.max(6.0, peakNoise * 1.4);
                    peakNoise = Math.max(displayedNoise, peakNoise - peakDrop * dtSec);
                }
            } else {
                peakNoise = displayedNoise;
            }

            boolean shouldShow = cfg.hudAlwaysShow
                    || displayedNoise > 0.05
                    || (cfg.hudShowPeakHold && peakNoise > 0.05)
                    || (cfg.hudShowMobAlert && mobAlertState > 0);
            float targetAlpha = shouldShow ? 1.0F : 0.0F;
            float alphaSpeed = shouldShow ? 8.0F : 4.5F;
            if (hudAlpha < targetAlpha) {
                hudAlpha = Math.min(1.0F, hudAlpha + alphaSpeed * (float) dtSec);
            } else if (hudAlpha > targetAlpha) {
                hudAlpha = Math.max(0.0F, hudAlpha - alphaSpeed * (float) dtSec);
            }
        }

        float effectiveAlpha = (cfg.hudAlwaysShow ? 1.0F : hudAlpha) * (cfg.hudOpacityPercent / 100.0F);
        if (effectiveAlpha <= 0.02F) {
            return;
        }

        ThemePalette palette = resolvePalette(cfg);
        Font font = mc.font;

        int shakeX = 0;
        int shakeY = 0;
        if (cfg.hudShakeOnLoud && !mc.isPaused() && now < shakeEndNanos) {
            shakeX = (int) ((now / 35_000_000L) % 3) - 1;
            shakeY = (int) (((now / 50_000_000L) + 1) % 3) - 1;
        }

        int[] size = measureWidgetSize(cfg, font, mc.player.isShiftKeyDown());
        int panelWidth = size[0];
        int panelHeight = size[1];

        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        float anchorX;
        float anchorY;
        int localX;
        int localY;

        switch (cfg.hudAnchor) {
            case TOP_LEFT -> {
                anchorX = 10.0F + cfg.hudOffsetX;
                anchorY = 10.0F + cfg.hudOffsetY;
                localX = 0;
                localY = 0;
            }
            case TOP_RIGHT -> {
                anchorX = screenW - 10.0F + cfg.hudOffsetX;
                anchorY = 10.0F + cfg.hudOffsetY;
                localX = -panelWidth;
                localY = 0;
            }
            case BOTTOM_LEFT -> {
                anchorX = 10.0F + cfg.hudOffsetX;
                anchorY = screenH - 10.0F + cfg.hudOffsetY;
                localX = 0;
                localY = -panelHeight;
            }
            case BOTTOM_RIGHT -> {
                anchorX = screenW - 10.0F + cfg.hudOffsetX;
                anchorY = screenH - 10.0F + cfg.hudOffsetY;
                localX = -panelWidth;
                localY = -panelHeight;
            }
            case ABOVE_ACTION_BAR -> {
                anchorX = screenW / 2.0F + cfg.hudOffsetX;
                anchorY = (screenH - 72.0F) + cfg.hudOffsetY;
                localX = -panelWidth / 2;
                localY = -panelHeight;
            }
            default -> {
                anchorX = screenW / 2.0F + cfg.hudOffsetX;
                anchorY = (screenH - 72.0F) + cfg.hudOffsetY;
                localX = -panelWidth / 2;
                localY = -panelHeight;
            }
        }

        float scale = cfg.hudScalePercent / 100.0F;
        int drawX = localX + shakeX;
        int drawY = localY + shakeY;

        graphics.pose().pushMatrix();
        graphics.pose().translate(anchorX, anchorY);
        graphics.pose().scale(scale, scale);

        switch (cfg.hudStyle) {
            case BAR -> renderBarStyle(graphics, font, cfg, palette, drawX, drawY, panelWidth, panelHeight, effectiveAlpha, now, mc.player.isShiftKeyDown());
            case BLOCKS -> renderBlocksStyle(graphics, font, cfg, palette, drawX, drawY, panelWidth, panelHeight, effectiveAlpha, now, mc.player.isShiftKeyDown());
            case MINIMAL -> renderMinimalStyle(graphics, font, cfg, palette, drawX, drawY, effectiveAlpha, now);
        }

        graphics.pose().popMatrix();
    }

    private static int[] measureWidgetSize(ModConfig cfg, Font font, boolean isSneaking) {
        String alertBadge = getAlertBadge(cfg);
        int alertW = alertBadge.isEmpty() ? 0 : font.width(alertBadge) + 6;

        return switch (cfg.hudStyle) {
            case BAR -> {
                int topW = measureTopTextWidth(cfg, font, isSneaking);
                int barRowW = BAR_WIDTH + alertW;
                int w = Math.max(114, Math.max(topW, barRowW) + 12);
                yield new int[]{w, 25};
            }
            case BLOCKS -> {
                int blocksW = font.width("█") * BLOCK_SEGMENTS;
                String numTag = cfg.hudShowNumericValue ? " (" + Math.round(displayedNoise) + ")" : "";
                int tagsW = measureExtraTagsWidth(cfg, font, isSneaking);
                int contentW = font.width(COMP_PREFIX_COLON) + blocksW + font.width(numTag) + tagsW + alertW;
                int pad = cfg.hudShowBackground ? 10 : 0;
                int h = cfg.hudShowBackground ? 16 : font.lineHeight;
                yield new int[]{contentW + pad, h};
            }
            case MINIMAL -> {
                int w = MINIMAL_BAR_WIDTH + (alertBadge.isEmpty() ? 0 : font.width(alertBadge) + 4);
                int h = Math.max(MINIMAL_BAR_HEIGHT + 2, alertBadge.isEmpty() ? MINIMAL_BAR_HEIGHT + 2 : font.lineHeight);
                yield new int[]{w, h};
            }
        };
    }

    private static void renderBarStyle(
            GuiGraphicsExtractor graphics,
            Font font,
            ModConfig cfg,
            ThemePalette palette,
            int px,
            int py,
            int panelWidth,
            int panelHeight,
            float alpha,
            long now,
            boolean isSneaking
    ) {
        if (cfg.hudShowBackground) {
            int bgColor = applyAlpha(COLOR_BG, alpha);
            int borderColor = applyAlpha(
                    (cfg.hudShowMobAlert && mobAlertState == 3) ? COLOR_BORDER_DANGER : COLOR_BORDER,
                    alpha
            );
            graphics.fill(px, py, px + panelWidth, py + panelHeight, bgColor);
            graphics.outline(px, py, panelWidth, panelHeight, borderColor);
        }

        Component statusComp;
        int statusColor;
        if (displayedNoise <= 0.05) {
            statusComp = COMP_QUIET;
            statusColor = COLOR_SILENT_TEXT;
        } else if (displayedNoise <= 8.0) {
            statusComp = COMP_QUIET;
            statusColor = palette.quiet();
        } else if (displayedNoise < LOUD_THRESHOLD) {
            statusComp = COMP_MEDIUM;
            statusColor = palette.medium();
        } else {
            statusComp = COMP_LOUD;
            statusColor = palette.loud();
        }

        String numTag = cfg.hudShowNumericValue ? " (" + Math.round(displayedNoise) + ")" : "";
        boolean showSneak = cfg.hudShowStatusTags && isSneaking;
        boolean showRain = cfg.hudShowStatusTags && muffledByRain && displayedNoise > 0.05;

        int textX = px + 6;
        int textY = py + 4;
        graphics.text(font, COMP_PREFIX.getVisualOrderText(), textX, textY, applyAlpha(COLOR_LABEL, alpha), true);
        textX += font.width(COMP_PREFIX);

        graphics.text(font, statusComp.getVisualOrderText(), textX, textY, applyAlpha(statusColor, alpha), true);
        textX += font.width(statusComp);

        if (!numTag.isEmpty()) {
            graphics.text(font, numTag, textX, textY, applyAlpha(COLOR_LABEL, alpha), true);
            textX += font.width(numTag);
        }
        if (showSneak) {
            graphics.text(font, COMP_TAG_SNEAK.getVisualOrderText(), textX, textY, applyAlpha(COLOR_SNEAK, alpha), true);
            textX += font.width(COMP_TAG_SNEAK);
        }
        if (showRain) {
            graphics.text(font, COMP_TAG_RAIN.getVisualOrderText(), textX, textY, applyAlpha(COLOR_RAIN, alpha), true);
        }

        String alertBadge = getAlertBadge(cfg);
        int alertW = alertBadge.isEmpty() ? 0 : font.width(alertBadge) + 6;
        int barRowW = BAR_WIDTH + alertW;
        int barX = px + (panelWidth - barRowW) / 2;
        int barY = py + 15;

        drawPixelBar(graphics, cfg, palette, barX, barY, BAR_WIDTH, BAR_HEIGHT, true, alpha);

        if (!alertBadge.isEmpty()) {
            int alertColor = getAlertBadgeColor(now);
            graphics.text(font, alertBadge, barX + BAR_WIDTH + 6, barY - 2, applyAlpha(alertColor, alpha), true);
        }
    }

    private static void renderBlocksStyle(
            GuiGraphicsExtractor graphics,
            Font font,
            ModConfig cfg,
            ThemePalette palette,
            int px,
            int py,
            int panelWidth,
            int panelHeight,
            float alpha,
            long now,
            boolean isSneaking
    ) {
        if (cfg.hudShowBackground) {
            int bgColor = applyAlpha(COLOR_BG, alpha);
            int borderColor = applyAlpha(
                    (cfg.hudShowMobAlert && mobAlertState == 3) ? COLOR_BORDER_DANGER : COLOR_BORDER,
                    alpha
            );
            graphics.fill(px, py, px + panelWidth, py + panelHeight, bgColor);
            graphics.outline(px, py, panelWidth, panelHeight, borderColor);
        }

        int padX = cfg.hudShowBackground ? 5 : 0;
        int textX = px + padX;
        int textY = py + (cfg.hudShowBackground ? 4 : 0);

        graphics.text(font, COMP_PREFIX_COLON.getVisualOrderText(), textX, textY, applyAlpha(COLOR_LABEL, alpha), true);
        textX += font.width(COMP_PREFIX_COLON);

        double ratio = Math.clamp(displayedNoise / MAX_NOISE_SCALE, 0.0, 1.0);
        int filledBlocks = displayedNoise <= 0.05 ? 0 : Math.clamp((int) Math.round(ratio * BLOCK_SEGMENTS), 1, BLOCK_SEGMENTS);
        int blockW = font.width("█");
        int emptyW = font.width("░");

        for (int i = 0; i < BLOCK_SEGMENTS; i++) {
            if (i < filledBlocks) {
                float t = i / (float) (BLOCK_SEGMENTS - 1);
                int col = getGradientColor(palette, t);
                graphics.text(font, "█", textX, textY, applyAlpha(col, alpha), true);
                textX += blockW;
            } else {
                graphics.text(font, "░", textX, textY, applyAlpha(COLOR_EMPTY_BLOCK, alpha), true);
                textX += emptyW;
            }
        }

        if (cfg.hudShowNumericValue) {
            String num = " (" + Math.round(displayedNoise) + ")";
            graphics.text(font, num, textX, textY, applyAlpha(COLOR_LABEL, alpha), true);
            textX += font.width(num);
        }

        if (cfg.hudShowStatusTags) {
            if (isSneaking) {
                graphics.text(font, COMP_TAG_SNEAK.getVisualOrderText(), textX, textY, applyAlpha(COLOR_SNEAK, alpha), true);
                textX += font.width(COMP_TAG_SNEAK);
            }
            if (muffledByRain && displayedNoise > 0.05) {
                graphics.text(font, COMP_TAG_RAIN.getVisualOrderText(), textX, textY, applyAlpha(COLOR_RAIN, alpha), true);
                textX += font.width(COMP_TAG_RAIN);
            }
        }

        String alertBadge = getAlertBadge(cfg);
        if (!alertBadge.isEmpty()) {
            graphics.text(font, alertBadge, textX + 6, textY, applyAlpha(getAlertBadgeColor(now), alpha), true);
        }
    }

    private static void renderMinimalStyle(
            GuiGraphicsExtractor graphics,
            Font font,
            ModConfig cfg,
            ThemePalette palette,
            int px,
            int py,
            float alpha,
            long now
    ) {
        int barY = py + 1;
        graphics.outline(px - 1, barY - 1, MINIMAL_BAR_WIDTH + 2, MINIMAL_BAR_HEIGHT + 2, applyAlpha(0xAA000000, alpha));
        drawPixelBar(graphics, cfg, palette, px, barY, MINIMAL_BAR_WIDTH, MINIMAL_BAR_HEIGHT, false, alpha);

        String alertBadge = getAlertBadge(cfg);
        if (!alertBadge.isEmpty()) {
            graphics.text(font, alertBadge, px + MINIMAL_BAR_WIDTH + 4, barY - 2, applyAlpha(getAlertBadgeColor(now), alpha), true);
        }
    }

    private static void drawPixelBar(
            GuiGraphicsExtractor graphics,
            ModConfig cfg,
            ThemePalette palette,
            int barX,
            int barY,
            int width,
            int height,
            boolean drawTicks,
            float alpha
    ) {
        graphics.fill(barX, barY, barX + width, barY + height, applyAlpha(COLOR_TRACK, alpha));

        double fillRatio = Math.clamp(displayedNoise / MAX_NOISE_SCALE, 0.0, 1.0);
        int filledPx = (int) Math.round(fillRatio * width);
        for (int col = 0; col < filledPx; col++) {
            float t = col / (float) (width - 1);
            int gradColor = getGradientColor(palette, t);
            graphics.fill(barX + col, barY, barX + col + 1, barY + height, applyAlpha(gradColor, alpha));
        }

        if (drawTicks) {
            int tickColor = applyAlpha(COLOR_TICK_MARK, alpha);
            for (int s = 1; s < SEGMENTS; s++) {
                int tickX = barX + (width * s) / SEGMENTS;
                graphics.verticalLine(tickX, barY, barY + height - 1, tickColor);
            }
        }

        if (cfg.hudShowPeakHold && peakNoise > 0.5) {
            double peakRatio = Math.clamp(peakNoise / MAX_NOISE_SCALE, 0.0, 1.0);
            int peakW = drawTicks ? 2 : 1;
            int peakX = barX + Math.clamp((int) Math.round(peakRatio * (width - peakW)), 0, width - peakW);
            graphics.fill(peakX, barY - 1, peakX + peakW, barY + height + 1, applyAlpha(COLOR_PEAK, alpha));
        }
    }

    private static int measureTopTextWidth(ModConfig cfg, Font font, boolean isSneaking) {
        int maxStatusW = Math.max(font.width(COMP_QUIET), Math.max(font.width(COMP_MEDIUM), font.width(COMP_LOUD)));
        String numTag = cfg.hudShowNumericValue ? " (" + Math.round(displayedNoise) + ")" : "";
        return font.width(COMP_PREFIX) + maxStatusW + font.width(numTag) + measureExtraTagsWidth(cfg, font, isSneaking);
    }

    private static int measureExtraTagsWidth(ModConfig cfg, Font font, boolean isSneaking) {
        if (!cfg.hudShowStatusTags) {
            return 0;
        }
        int w = 0;
        if (isSneaking) {
            w += font.width(COMP_TAG_SNEAK);
        }
        if (muffledByRain && displayedNoise > 0.05) {
            w += font.width(COMP_TAG_RAIN);
        }
        return w;
    }

    private static String getAlertBadge(ModConfig cfg) {
        if (!cfg.hudShowMobAlert) {
            return "";
        }
        return switch (mobAlertState) {
            case 1 -> "[?]";
            case 2 -> "[!]";
            case 3 -> "[!!]";
            default -> "";
        };
    }

    private static int getAlertBadgeColor(long now) {
        return switch (mobAlertState) {
            case 1 -> COLOR_ALERT_1;
            case 2 -> COLOR_ALERT_2;
            default -> ((now / 220_000_000L) % 2L == 0L) ? COLOR_ALERT_3 : 0xFF7A1515;
        };
    }

    private static ThemePalette resolvePalette(ModConfig cfg) {
        return switch (cfg.hudColorTheme) {
            case SCULK -> PALETTE_SCULK;
            case MONOCHROME -> PALETTE_MONO;
            case CUSTOM -> new ThemePalette(
                    0xFF000000 | (cfg.customColorQuiet & 0x00FFFFFF),
                    0xFF000000 | (cfg.customColorMedium & 0x00FFFFFF),
                    0xFF000000 | (cfg.customColorLoud & 0x00FFFFFF)
            );
            case TRAFFIC_LIGHT -> PALETTE_TRAFFIC;
        };
    }

    private static int getGradientColor(ThemePalette palette, float t) {
        if (t <= 0.5F) {
            return ARGB.linearLerp(t / 0.5F, palette.quiet(), palette.medium());
        }
        return ARGB.linearLerp((t - 0.5F) / 0.5F, palette.medium(), palette.loud());
    }

    private static int applyAlpha(int argb, float alphaFactor) {
        int baseAlpha = (argb >>> 24) & 0xFF;
        int finalAlpha = Math.clamp(Math.round(baseAlpha * alphaFactor), 0, 255);
        return (finalAlpha << 24) | (argb & 0x00FFFFFF);
    }
}