package io.github.hex00.modsoundsreactions;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Общий JSON-конфиг мода (config/mob-sounds-reaction.json).
 */
public final class ModConfig {

    public enum HudStyle {
        BAR("config.mob-sounds-reaction.enum.hud_style.bar"),
        BLOCKS("config.mob-sounds-reaction.enum.hud_style.blocks"),
        MINIMAL("config.mob-sounds-reaction.enum.hud_style.minimal");

        private final String translationKey;

        HudStyle(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return this.translationKey;
        }
    }

    public enum HudAnchor {
        ABOVE_ACTION_BAR("config.mob-sounds-reaction.enum.hud_anchor.above_action_bar"),
        TOP_LEFT("config.mob-sounds-reaction.enum.hud_anchor.top_left"),
        TOP_RIGHT("config.mob-sounds-reaction.enum.hud_anchor.top_right"),
        BOTTOM_LEFT("config.mob-sounds-reaction.enum.hud_anchor.bottom_left"),
        BOTTOM_RIGHT("config.mob-sounds-reaction.enum.hud_anchor.bottom_right");

        private final String translationKey;

        HudAnchor(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return this.translationKey;
        }
    }

    public enum HudColorTheme {
        TRAFFIC_LIGHT("config.mob-sounds-reaction.enum.hud_color_theme.traffic_light"),
        SCULK("config.mob-sounds-reaction.enum.hud_color_theme.sculk"),
        MONOCHROME("config.mob-sounds-reaction.enum.hud_color_theme.monochrome"),
        CUSTOM("config.mob-sounds-reaction.enum.hud_color_theme.custom");

        private final String translationKey;

        HudColorTheme(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return this.translationKey;
        }
    }

    public enum HudVoiceMode {
        SUB_BAR("config.mob-sounds-reaction.enum.hud_voice_mode.sub_bar"),
        COMBINED("config.mob-sounds-reaction.enum.hud_voice_mode.combined"),
        HIDDEN("config.mob-sounds-reaction.enum.hud_voice_mode.hidden");

        private final String translationKey;

        HudVoiceMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return this.translationKey;
        }
    }

    public enum HudVoiceColorMode {
        MATCH_THEME("config.mob-sounds-reaction.enum.hud_voice_color_mode.match_theme"),
        CUSTOM("config.mob-sounds-reaction.enum.hud_voice_color_mode.custom");

        private final String translationKey;

        HudVoiceColorMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return this.translationKey;
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve(MobSoundsReaction.MOD_ID + ".json");

    private static ModConfig instance;

    // --- 1. Отладка и звук мобов ---
    public boolean debugMode = false;
    public boolean enableMobAmbientReaction = true;

    // --- 2. Шумометр (HUD) ---
    public boolean enableHud = true;
    public HudStyle hudStyle = HudStyle.BAR;
    public HudAnchor hudAnchor = HudAnchor.ABOVE_ACTION_BAR;
    public int hudOffsetX = 0;
    public int hudOffsetY = 0;
    public int hudScalePercent = 100;
    public int hudOpacityPercent = 90;
    public boolean hudAlwaysShow = false;
    public boolean hudShowBackground = true;
    public boolean hudShowPeakHold = true;
    public boolean hudShowNumericValue = false;
    public boolean hudShowStatusTags = true;
    public boolean hudShowMobAlert = true;
    public boolean hudShakeOnLoud = true;
    public HudColorTheme hudColorTheme = HudColorTheme.TRAFFIC_LIGHT;
    public int customColorQuiet = 0x55FF55;
    public int customColorMedium = 0xFF9900;
    public int customColorLoud = 0xFF3333;
    public HudVoiceMode hudVoiceMode = HudVoiceMode.SUB_BAR;
    public boolean hudShowVoiceTags = true;
    public HudVoiceColorMode hudVoiceColorMode = HudVoiceColorMode.CUSTOM;
    public int customColorVoice = 0x44CCFF;

    // --- 3. Шум и физика ---
    public double globalNoiseMultiplier = 1.0;
    public double wallAbsorptionMultiplier = 1.0;
    public boolean enableWeatherDamping = true;
    public boolean enableLightningNoise = true;
    public boolean enableArmorNoise = true;
    public boolean enableHearChance = true;

    // --- 4. Стелс и бой ---
    public boolean enableDirectionalVision = true;
    public double backBlindSpotCloseDist = 2.0;
    public boolean enableBackstab = true;
    public float backstabMultiplier = 2.0F;
    public boolean silentBackstab = true;
    public boolean enableBackstabPassiveMobs = true;
    public boolean enableBackstabPlayers = true;

    // --- 5. ИИ и засады ---
    public int mobMemorySeconds = 13;
    public boolean enableSkeletonAmbush = true;
    public boolean enableCreeperWallBreach = true;
    public boolean enableZombieWallKnock = true;

    // --- 6. Голосовой чат (Simple Voice Chat) ---
    public boolean enableVoiceChat = true;
    public int voiceSilenceThresholdDb = -48;
    public int voiceNoiseMultiplierPercent = 100;

    public static ModConfig get() {
        if (instance == null) {
            load();
        }
        return instance;
    }

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                ModConfig loaded = GSON.fromJson(reader, ModConfig.class);
                instance = loaded != null ? loaded : new ModConfig();
            } catch (Exception e) {
                System.err.println("[MobSounds] Не удалось прочитать конфиг, используем значения по умолчанию: " + e.getMessage());
                instance = new ModConfig();
            }
        } else {
            instance = new ModConfig();
        }
        instance.sanitize();
        save();
    }

    public static void save() {
        if (instance == null) {
            instance = new ModConfig();
        }
        instance.sanitize();
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(instance, writer);
            }
        } catch (IOException e) {
            System.err.println("[MobSounds] Не удалось сохранить конфиг: " + e.getMessage());
        }
    }

    private void sanitize() {
        if (this.hudStyle == null) this.hudStyle = HudStyle.BAR;
        if (this.hudAnchor == null) this.hudAnchor = HudAnchor.ABOVE_ACTION_BAR;
        if (this.hudColorTheme == null) this.hudColorTheme = HudColorTheme.TRAFFIC_LIGHT;
        if (this.hudVoiceMode == null) this.hudVoiceMode = HudVoiceMode.SUB_BAR;
        if (this.hudVoiceColorMode == null) this.hudVoiceColorMode = HudVoiceColorMode.CUSTOM;

        this.customColorVoice &= 0x00FFFFFF;
        this.hudOffsetX = Math.clamp(this.hudOffsetX, -300, 300);
        this.hudOffsetY = Math.clamp(this.hudOffsetY, -300, 300);
        this.hudScalePercent = Math.clamp(this.hudScalePercent, 75, 150);
        this.hudOpacityPercent = Math.clamp(this.hudOpacityPercent, 20, 100);
        this.customColorQuiet &= 0x00FFFFFF;
        this.customColorMedium &= 0x00FFFFFF;
        this.customColorLoud &= 0x00FFFFFF;

        this.globalNoiseMultiplier = Math.clamp(this.globalNoiseMultiplier, 0.25, 2.5);
        this.wallAbsorptionMultiplier = Math.clamp(this.wallAbsorptionMultiplier, 0.0, 2.5);
        this.backBlindSpotCloseDist = Math.clamp(this.backBlindSpotCloseDist, 0.5, 5.0);
        this.backstabMultiplier = Math.clamp(this.backstabMultiplier, 1.1F, 4.0F);
        this.mobMemorySeconds = Math.clamp(this.mobMemorySeconds, 3, 30);
        this.mobMemorySeconds = Math.clamp(this.mobMemorySeconds, 3, 30);
        this.voiceSilenceThresholdDb = Math.clamp(this.voiceSilenceThresholdDb, -70, -15);
        this.voiceNoiseMultiplierPercent = Math.clamp(this.voiceNoiseMultiplierPercent, 50, 200);
    }
}