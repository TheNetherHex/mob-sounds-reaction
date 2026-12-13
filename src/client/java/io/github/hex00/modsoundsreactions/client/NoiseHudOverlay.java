package io.github.hex00.modsoundsreactions.client;

import io.github.hex00.modsoundsreactions.ModConfig;
import io.github.hex00.modsoundsreactions.NoiseHudPayload;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;

/**
 * Настраиваемый HUD-шумометр с под-шкалой голосового чата (Minecraft 26.4).
 */
public final class NoiseHudOverlay {

    private static final int BAR_WIDTH = 100;
    private static final int BAR_HEIGHT = 5;
    private static final int VOICE_SUB_BAR_HEIGHT = 3;
    private static final int MINIMAL_BAR_WIDTH = 86;
    private static final int MINIMAL_BAR_HEIGHT = 4;
    private static final int MINIMAL_VOICE_HEIGHT = 2;
    private static final int SEGMENTS = 8;
    private static final int BLOCK_SEGMENTS = 6;
    private static final double MAX_NOISE_SCALE = 25.0;
    private static final double LOUD_THRESHOLD = 17.0;

    private static final long PEAK_HOLD_NANOS = 500_000_000L;
    private static final long SHAKE_DURATION_NANOS = 300_000_000L;

    private static final String BLOCK_FILLED = "\u2588";
    private static final String BLOCK_EMPTY = "\u2591";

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
    private static final int COLOR_VOICE_TAG     = 0xFF66DDFF;
    private static final int COLOR_WHISPER_TAG   = 0xFFA29BFE;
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
    private static final Component COMP_TAG_VOICE    = Component.translatable("hud.mob-sounds-reaction.tag.voice");
    private static final Component COMP_TAG_WHISPER  = Component.translatable("hud.mob-sounds-reaction.tag.whisper");

    private record ThemePalette(int quiet, int medium, int loud) {}

    private static final ThemePalette PALETTE_TRAFFIC = new ThemePalette(0xFF55FF55, 0xFFFF9900, 0xFFFF3333);
    private static final ThemePalette PALETTE_SCULK   = new ThemePalette(0xFF15808D, 0xFF29DFEB, 0xFF82FFFF);
    private static final ThemePalette PALETTE_MONO    = new ThemePalette(0xFFAAAAAA, 0xFFD4D4D4, 0xFFFFFFFF);

    private static final boolean VOICECHAT_LOADED = FabricLoader.getInstance().isModLoaded("voicechat");

    private static double displayedNoise = 0.0;
    private static double peakNoise = 0.0;
    private static double displayedVoice = 0.0;
    private static double peakVoice = 0.0;
    private static boolean muffledByRain = false;
    private static boolean voiceWhispering = false;
    private static int mobAlertState = 0;

    private static float hudAlpha = 0.0F;
    private static long peakHoldEndNanos = 0L;
    private static long peakVoiceHoldEndNanos = 0L;
    private static long shakeEndNanos = 0L;
    private static long lastFrameNanos = System.nanoTime();

    private NoiseHudOverlay() {
    }

    public static void onPacketReceived(NoiseHudPayload payload) {
        if (payload == null) {
            return;
        }

        mobAlertState = payload.maxMobAlertState();
        ModConfig cfg = ModConfig.get();
        long now = System.nanoTime();

        double incomingNoise = payload.noiseStrength();
        if (incomingNoise > 0.0) {
            displayedNoise = Math.max(displayedNoise, incomingNoise);
            muffledByRain = payload.muffledByRain();

            if (incomingNoise >= peakNoise) {
                peakNoise = incomingNoise;
                peakHoldEndNanos = now + PEAK_HOLD_NANOS;
            }
            if (incomingNoise >= LOUD_THRESHOLD) {
                shakeEndNanos = now + SHAKE_DURATION_NANOS;
            }
        }

        double incomingVoice = payload.voiceStrength();
        if (incomingVoice > 0.0 && cfg.hudVoiceMode != ModConfig.HudVoiceMode.HIDDEN) {
            voiceWhispering = payload.voiceWhispering();
            if (cfg.hudVoiceMode == ModConfig.HudVoiceMode.COMBINED) {
                displayedNoise = Math.max(displayedNoise, incomingVoice);
                if (incomingVoice >= peakNoise) {
                    peakNoise = incomingVoice;
                    peakHoldEndNanos = now + PEAK_HOLD_NANOS;
                }
            } else {
                displayedVoice = Math.max(displayedVoice, incomingVoice);
                if (incomingVoice >= peakVoice) {
                    peakVoice = incomingVoice;
                    peakVoiceHoldEndNanos = now + PEAK_HOLD_NANOS;
                }
            }
            if (incomingVoice >= LOUD_THRESHOLD) {
                shakeEndNanos = now + SHAKE_DURATION_NANOS;
            }
        }
    }

    public static void reset() {
        displayedNoise = 0.0;
        peakNoise = 0.0;
        displayedVoice = 0.0;
        peakVoice = 0.0;
        muffledByRain = false;
        voiceWhispering = false;
        mobAlertState = 0;
        hudAlpha = 0.0F;
        peakHoldEndNanos = 0L;
        peakVoiceHoldEndNanos = 0L;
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

            if (displayedVoice > 0.0) {
                double voiceDecay = Math.max(5.5, displayedVoice * 2.1);
                displayedVoice = Math.max(0.0, displayedVoice - voiceDecay * dtSec);
                if (displayedVoice <= 0.05) {
                    displayedVoice = 0.0;
                    voiceWhispering = false;
                }
            }

            if (peakVoice > displayedVoice) {
                if (now >= peakVoiceHoldEndNanos) {
                    double voicePeakDrop = Math.max(7.0, peakVoice * 1.6);
                    peakVoice = Math.max(displayedVoice, peakVoice - voicePeakDrop * dtSec);
                }
            } else {
                peakVoice = displayedVoice;
            }

            boolean voiceActive = cfg.hudVoiceMode != ModConfig.HudVoiceMode.HIDDEN
                    && (displayedVoice > 0.05 || (cfg.hudShowPeakHold && peakVoice > 0.05));

            boolean shouldShow = cfg.hudAlwaysShow
                    || displayedNoise > 0.05
                    || (cfg.hudShowPeakHold && peakNoise > 0.05)
                    || voiceActive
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

        boolean subBarVisible = cfg.hudVoiceMode == ModConfig.HudVoiceMode.SUB_BAR
                && (displayedVoice > 0.05
                || (cfg.hudShowPeakHold && peakVoice > 0.05)
                || (cfg.hudAlwaysShow && VOICECHAT_LOADED && cfg.enableVoiceChat));

        ThemePalette palette = resolvePalette(cfg);
        Font font = mc.font;

        int shakeX = 0;
        int shakeY = 0;
        if (cfg.hudShakeOnLoud && !mc.isPaused() && now < shakeEndNanos) {
            shakeX = (int) ((now / 35_000_000L) % 3) - 1;
            shakeY = (int) (((now / 50_000_000L) + 1) % 3) - 1;
        }

        int[] size = measureWidgetSize(cfg, font, mc.player.isShiftKeyDown(), subBarVisible);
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
            case BAR -> renderBarStyle(graphics, font, cfg, palette, drawX, drawY, panelWidth, panelHeight, effectiveAlpha, now, mc.player.isShiftKeyDown(), subBarVisible);
            case BLOCKS -> renderBlocksStyle(graphics, font, cfg, palette, drawX, drawY, panelWidth, panelHeight, effectiveAlpha, now, mc.player.isShiftKeyDown(), subBarVisible);
            case MINIMAL -> renderMinimalStyle(graphics, font, cfg, palette, drawX, drawY, effectiveAlpha, now, subBarVisible);
        }

        graphics.pose().popMatrix();
    }

    private static int[] measureWidgetSize(ModConfig cfg, Font font, boolean isSneaking, boolean subBarVisible) {
        String alertBadge = getAlertBadge(cfg);
        int alertW = alertBadge.isEmpty() ? 0 : font.width(alertBadge) + 6;

        return switch (cfg.hudStyle) {
            case BAR -> {
                int topW = measureTopTextWidth(cfg, font, isSneaking);
                int barRowW = BAR_WIDTH + alertW;
                int w = Math.max(114, Math.max(topW, barRowW) + 12);
                int h = subBarVisible ? 29 : 25;
                yield new int[]{w, h};
            }
            case BLOCKS -> {
                int blocksW = font.width(BLOCK_FILLED) * BLOCK_SEGMENTS;
                double headline = getHeadlineNoise(cfg);
                String numTag = cfg.hudShowNumericValue ? " (" + Math.round(headline) + ")" : "";
                int tagsW = measureExtraTagsWidth(cfg, font, isSneaking);
                int contentW = font.width(COMP_PREFIX_COLON) + blocksW + font.width(numTag) + tagsW + alertW;
                int pad = cfg.hudShowBackground ? 10 : 0;
                int h = (cfg.hudShowBackground ? 16 : font.lineHeight) + (subBarVisible ? 5 : 0);
                yield new int[]{contentW + pad, h};
            }
            case MINIMAL -> {
                int w = MINIMAL_BAR_WIDTH + (alertBadge.isEmpty() ? 0 : font.width(alertBadge) + 4);
                int minH = subBarVisible ? (MINIMAL_BAR_HEIGHT + MINIMAL_VOICE_HEIGHT + 4) : (MINIMAL_BAR_HEIGHT + 2);
                int h = Math.max(minH, alertBadge.isEmpty() ? minH : font.lineHeight);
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
            boolean isSneaking,
            boolean subBarVisible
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

        double headlineNoise = getHeadlineNoise(cfg);
        Component statusComp;
        int statusColor;
        if (headlineNoise <= 0.05) {
            statusComp = COMP_QUIET;
            statusColor = COLOR_SILENT_TEXT;
        } else if (headlineNoise <= 8.0) {
            statusComp = COMP_QUIET;
            statusColor = palette.quiet();
        } else if (headlineNoise < LOUD_THRESHOLD) {
            statusComp = COMP_MEDIUM;
            statusColor = palette.medium();
        } else {
            statusComp = COMP_LOUD;
            statusColor = palette.loud();
        }

        String numTag = cfg.hudShowNumericValue ? " (" + Math.round(headlineNoise) + ")" : "";
        boolean showSneak = cfg.hudShowStatusTags && isSneaking;
        boolean showRain = cfg.hudShowStatusTags && muffledByRain && displayedNoise > 0.05;
        boolean showVoiceTag = isVoiceTagVisible(cfg);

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
            textX += font.width(COMP_TAG_RAIN);
        }
        if (showVoiceTag) {
            Component voiceComp = voiceWhispering ? COMP_TAG_WHISPER : COMP_TAG_VOICE;
            int voiceTagColor = voiceWhispering ? COLOR_WHISPER_TAG : COLOR_VOICE_TAG;
            graphics.text(font, voiceComp.getVisualOrderText(), textX, textY, applyAlpha(voiceTagColor, alpha), true);
        }

        String alertBadge = getAlertBadge(cfg);
        int alertW = alertBadge.isEmpty() ? 0 : font.width(alertBadge) + 6;
        int barRowW = BAR_WIDTH + alertW;
        int barX = px + (panelWidth - barRowW) / 2;
        int barY = py + 15;

        drawPixelBar(graphics, cfg, palette, displayedNoise, peakNoise, barX, barY, BAR_WIDTH, BAR_HEIGHT, true, false, alpha);

        if (subBarVisible) {
            drawPixelBar(graphics, cfg, palette, displayedVoice, peakVoice, barX, barY + BAR_HEIGHT + 2, BAR_WIDTH, VOICE_SUB_BAR_HEIGHT, false, true, alpha);
        }

        if (!alertBadge.isEmpty()) {
            int alertColor = getAlertBadgeColor(now);
            int alertY = subBarVisible ? (barY - 1) : (barY - 2);
            graphics.text(font, alertBadge, barX + BAR_WIDTH + 6, alertY, applyAlpha(alertColor, alpha), true);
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
            boolean isSneaking,
            boolean subBarVisible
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
        int blockW = font.width(BLOCK_FILLED);
        int emptyW = font.width(BLOCK_EMPTY);
        int blocksStartX = textX;

        for (int i = 0; i < BLOCK_SEGMENTS; i++) {
            if (i < filledBlocks) {
                float t = i / (float) (BLOCK_SEGMENTS - 1);
                int col = getGradientColor(palette, t);
                graphics.text(font, BLOCK_FILLED, textX, textY, applyAlpha(col, alpha), true);
                textX += blockW;
            } else {
                graphics.text(font, BLOCK_EMPTY, textX, textY, applyAlpha(COLOR_EMPTY_BLOCK, alpha), true);
                textX += emptyW;
            }
        }

        if (cfg.hudShowNumericValue) {
            String num = " (" + Math.round(getHeadlineNoise(cfg)) + ")";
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

        if (isVoiceTagVisible(cfg)) {
            Component voiceComp = voiceWhispering ? COMP_TAG_WHISPER : COMP_TAG_VOICE;
            int voiceTagColor = voiceWhispering ? COLOR_WHISPER_TAG : COLOR_VOICE_TAG;
            graphics.text(font, voiceComp.getVisualOrderText(), textX, textY, applyAlpha(voiceTagColor, alpha), true);
            textX += font.width(voiceComp);
        }

        if (subBarVisible) {
            int subW = Math.max(48, blockW * BLOCK_SEGMENTS);
            int subY = textY + font.lineHeight + 1;
            drawPixelBar(graphics, cfg, palette, displayedVoice, peakVoice, blocksStartX, subY, subW, 2, false, true, alpha);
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
            long now,
            boolean subBarVisible
    ) {
        int barY = py + 1;
        int totalH = subBarVisible ? (MINIMAL_BAR_HEIGHT + MINIMAL_VOICE_HEIGHT + 2) : MINIMAL_BAR_HEIGHT;
        graphics.outline(px - 1, barY - 1, MINIMAL_BAR_WIDTH + 2, totalH + 2, applyAlpha(0xAA000000, alpha));
        drawPixelBar(graphics, cfg, palette, displayedNoise, peakNoise, px, barY, MINIMAL_BAR_WIDTH, MINIMAL_BAR_HEIGHT, false, false, alpha);

        if (subBarVisible) {
            drawPixelBar(graphics, cfg, palette, displayedVoice, peakVoice, px, barY + MINIMAL_BAR_HEIGHT + 2, MINIMAL_BAR_WIDTH, MINIMAL_VOICE_HEIGHT, false, true, alpha);
        }

        String alertBadge = getAlertBadge(cfg);
        if (!alertBadge.isEmpty()) {
            graphics.text(font, alertBadge, px + MINIMAL_BAR_WIDTH + 4, barY - 2, applyAlpha(getAlertBadgeColor(now), alpha), true);
        }
    }

    private static void drawPixelBar(
            GuiGraphicsExtractor graphics,
            ModConfig cfg,
            ThemePalette palette,
            double value,
            double peakValue,
            int barX,
            int barY,
            int width,
            int height,
            boolean drawTicks,
            boolean isVoiceBar,
            float alpha
    ) {
        graphics.fill(barX, barY, barX + width, barY + height, applyAlpha(COLOR_TRACK, alpha));

        double fillRatio = Math.clamp(value / MAX_NOISE_SCALE, 0.0, 1.0);
        int filledPx = (int) Math.round(fillRatio * width);
        for (int col = 0; col < filledPx; col++) {
            float t = width > 1 ? col / (float) (width - 1) : 1.0F;
            int gradColor = isVoiceBar ? getVoiceBarColor(cfg, palette, t) : getGradientColor(palette, t);
            graphics.fill(barX + col, barY, barX + col + 1, barY + height, applyAlpha(gradColor, alpha));
        }

        if (drawTicks) {
            int tickColor = applyAlpha(COLOR_TICK_MARK, alpha);
            for (int s = 1; s < SEGMENTS; s++) {
                int tickX = barX + (width * s) / SEGMENTS;
                graphics.verticalLine(tickX, barY, barY + height - 1, tickColor);
            }
        }

        if (cfg.hudShowPeakHold && peakValue > 0.5) {
            double peakRatio = Math.clamp(peakValue / MAX_NOISE_SCALE, 0.0, 1.0);
            int peakW = drawTicks ? 2 : 1;
            int peakX = barX + Math.clamp((int) Math.round(peakRatio * (width - peakW)), 0, width - peakW);
            int padY = isVoiceBar ? 0 : 1;
            graphics.fill(peakX, barY - padY, peakX + peakW, barY + height + padY, applyAlpha(COLOR_PEAK, alpha));
        }
    }

    private static double getHeadlineNoise(ModConfig cfg) {
        if (cfg.hudVoiceMode == ModConfig.HudVoiceMode.SUB_BAR) {
            return Math.max(displayedNoise, displayedVoice);
        }
        return displayedNoise;
    }

    private static boolean isVoiceTagVisible(ModConfig cfg) {
        if (!cfg.hudShowVoiceTags || cfg.hudVoiceMode == ModConfig.HudVoiceMode.HIDDEN) {
            return false;
        }
        return displayedVoice > 0.05 || (cfg.hudVoiceMode == ModConfig.HudVoiceMode.COMBINED && voiceWhispering && displayedNoise > 0.05);
    }

    private static int measureTopTextWidth(ModConfig cfg, Font font, boolean isSneaking) {
        int maxStatusW = Math.max(font.width(COMP_QUIET), Math.max(font.width(COMP_MEDIUM), font.width(COMP_LOUD)));
        String numTag = cfg.hudShowNumericValue ? " (" + Math.round(getHeadlineNoise(cfg)) + ")" : "";
        return font.width(COMP_PREFIX) + maxStatusW + font.width(numTag) + measureExtraTagsWidth(cfg, font, isSneaking);
    }

    private static int measureExtraTagsWidth(ModConfig cfg, Font font, boolean isSneaking) {
        int w = 0;
        if (cfg.hudShowStatusTags) {
            if (isSneaking) {
                w += font.width(COMP_TAG_SNEAK);
            }
            if (muffledByRain && displayedNoise > 0.05) {
                w += font.width(COMP_TAG_RAIN);
            }
        }
        if (isVoiceTagVisible(cfg)) {
            w += font.width(voiceWhispering ? COMP_TAG_WHISPER : COMP_TAG_VOICE);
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

    private static int getVoiceBarColor(ModConfig cfg, ThemePalette palette, float t) {
        if (cfg.hudVoiceColorMode == ModConfig.HudVoiceColorMode.MATCH_THEME) {
            return getGradientColor(palette, t);
        }
        int baseBright = 0xFF000000 | (cfg.customColorVoice & 0x00FFFFFF);
        int baseDark = ARGB.linearLerp(0.45F, 0xFF000000, baseBright);
        return ARGB.linearLerp(t, baseDark, baseBright);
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