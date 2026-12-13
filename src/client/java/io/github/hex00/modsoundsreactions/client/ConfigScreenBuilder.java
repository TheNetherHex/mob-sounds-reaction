package io.github.hex00.modsoundsreactions.client;

import io.github.hex00.modsoundsreactions.ModConfig;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ConfigScreenBuilder {

    private ConfigScreenBuilder() {
    }

    public static Screen build(Screen parent) {
        ModConfig cfg = ModConfig.get();
        ModConfig defaults = new ModConfig();

        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("config.mob-sounds-reaction.title"));

        builder.setSavingRunnable(() -> {
            ModConfig.save();
            if (net.minecraft.client.Minecraft.getInstance().getConnection() != null) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        new io.github.hex00.modsoundsreactions.DebugModePayload(cfg.debugMode)
                );
            }
        });

        ConfigEntryBuilder eb = builder.entryBuilder();

        // === 1. Отладка ===
        ConfigCategory debugCat = builder.getOrCreateCategory(
                Component.translatable("config.mob-sounds-reaction.category.hud_debug")
        );

        debugCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.debug_mode"),
                        cfg.debugMode
                )
                .setDefaultValue(defaults.debugMode)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.debug_mode.tooltip"))
                .setSaveConsumer(val -> cfg.debugMode = val)
                .build());

        debugCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_mob_ambient_reaction"),
                        cfg.enableMobAmbientReaction
                )
                .setDefaultValue(defaults.enableMobAmbientReaction)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_mob_ambient_reaction.tooltip"))
                .setSaveConsumer(val -> cfg.enableMobAmbientReaction = val)
                .build());

        // === 2. Шумометр (HUD) ===
        ConfigCategory hudCat = builder.getOrCreateCategory(
                Component.translatable("config.mob-sounds-reaction.category.hud")
        );

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_hud"),
                        cfg.enableHud
                )
                .setDefaultValue(defaults.enableHud)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_hud.tooltip"))
                .setSaveConsumer(val -> cfg.enableHud = val)
                .build());

        hudCat.addEntry(eb.startEnumSelector(
                        Component.translatable("config.mob-sounds-reaction.option.hud_style"),
                        ModConfig.HudStyle.class,
                        cfg.hudStyle
                )
                .setDefaultValue(defaults.hudStyle)
                .setEnumNameProvider(val -> Component.translatable(((ModConfig.HudStyle) val).getTranslationKey()))
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_style.tooltip"))
                .setSaveConsumer(val -> cfg.hudStyle = val)
                .build());

        hudCat.addEntry(eb.startEnumSelector(
                        Component.translatable("config.mob-sounds-reaction.option.hud_anchor"),
                        ModConfig.HudAnchor.class,
                        cfg.hudAnchor
                )
                .setDefaultValue(defaults.hudAnchor)
                .setEnumNameProvider(val -> Component.translatable(((ModConfig.HudAnchor) val).getTranslationKey()))
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_anchor.tooltip"))
                .setSaveConsumer(val -> cfg.hudAnchor = val)
                .build());

        hudCat.addEntry(eb.startIntSlider(
                        Component.translatable("config.mob-sounds-reaction.option.hud_offset_x"),
                        cfg.hudOffsetX,
                        -300, 300
                )
                .setDefaultValue(defaults.hudOffsetX)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_offset_x.tooltip"))
                .setSaveConsumer(val -> cfg.hudOffsetX = val)
                .build());

        hudCat.addEntry(eb.startIntSlider(
                        Component.translatable("config.mob-sounds-reaction.option.hud_offset_y"),
                        cfg.hudOffsetY,
                        -300, 300
                )
                .setDefaultValue(defaults.hudOffsetY)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_offset_y.tooltip"))
                .setSaveConsumer(val -> cfg.hudOffsetY = val)
                .build());

        hudCat.addEntry(eb.startIntSlider(
                        Component.translatable("config.mob-sounds-reaction.option.hud_scale_percent"),
                        cfg.hudScalePercent,
                        75, 150
                )
                .setDefaultValue(defaults.hudScalePercent)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_scale_percent.tooltip"))
                .setSaveConsumer(val -> cfg.hudScalePercent = val)
                .build());

        hudCat.addEntry(eb.startIntSlider(
                        Component.translatable("config.mob-sounds-reaction.option.hud_opacity_percent"),
                        cfg.hudOpacityPercent,
                        20, 100
                )
                .setDefaultValue(defaults.hudOpacityPercent)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_opacity_percent.tooltip"))
                .setSaveConsumer(val -> cfg.hudOpacityPercent = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_always_show"),
                        cfg.hudAlwaysShow
                )
                .setDefaultValue(defaults.hudAlwaysShow)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_always_show.tooltip"))
                .setSaveConsumer(val -> cfg.hudAlwaysShow = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_show_background"),
                        cfg.hudShowBackground
                )
                .setDefaultValue(defaults.hudShowBackground)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_show_background.tooltip"))
                .setSaveConsumer(val -> cfg.hudShowBackground = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_show_peak_hold"),
                        cfg.hudShowPeakHold
                )
                .setDefaultValue(defaults.hudShowPeakHold)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_show_peak_hold.tooltip"))
                .setSaveConsumer(val -> cfg.hudShowPeakHold = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_show_numeric_value"),
                        cfg.hudShowNumericValue
                )
                .setDefaultValue(defaults.hudShowNumericValue)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_show_numeric_value.tooltip"))
                .setSaveConsumer(val -> cfg.hudShowNumericValue = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_show_status_tags"),
                        cfg.hudShowStatusTags
                )
                .setDefaultValue(defaults.hudShowStatusTags)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_show_status_tags.tooltip"))
                .setSaveConsumer(val -> cfg.hudShowStatusTags = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_show_mob_alert"),
                        cfg.hudShowMobAlert
                )
                .setDefaultValue(defaults.hudShowMobAlert)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_show_mob_alert.tooltip"))
                .setSaveConsumer(val -> cfg.hudShowMobAlert = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_shake_on_loud"),
                        cfg.hudShakeOnLoud
                )
                .setDefaultValue(defaults.hudShakeOnLoud)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_shake_on_loud.tooltip"))
                .setSaveConsumer(val -> cfg.hudShakeOnLoud = val)
                .build());

        hudCat.addEntry(eb.startEnumSelector(
                        Component.translatable("config.mob-sounds-reaction.option.hud_color_theme"),
                        ModConfig.HudColorTheme.class,
                        cfg.hudColorTheme
                )
                .setDefaultValue(defaults.hudColorTheme)
                .setEnumNameProvider(val -> Component.translatable(((ModConfig.HudColorTheme) val).getTranslationKey()))
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_color_theme.tooltip"))
                .setSaveConsumer(val -> cfg.hudColorTheme = val)
                .build());

        hudCat.addEntry(eb.startColorField(
                        Component.translatable("config.mob-sounds-reaction.option.custom_color_quiet"),
                        cfg.customColorQuiet & 0x00FFFFFF
                )
                .setDefaultValue(defaults.customColorQuiet & 0x00FFFFFF)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.custom_color_quiet.tooltip"))
                .setSaveConsumer(val -> cfg.customColorQuiet = val & 0x00FFFFFF)
                .build());

        hudCat.addEntry(eb.startEnumSelector(
                        Component.translatable("config.mob-sounds-reaction.option.hud_voice_mode"),
                        ModConfig.HudVoiceMode.class,
                        cfg.hudVoiceMode
                )
                .setDefaultValue(defaults.hudVoiceMode)
                .setEnumNameProvider(val -> Component.translatable(((ModConfig.HudVoiceMode) val).getTranslationKey()))
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_voice_mode.tooltip"))
                .setSaveConsumer(val -> cfg.hudVoiceMode = val)
                .build());

        hudCat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.hud_show_voice_tags"),
                        cfg.hudShowVoiceTags
                )
                .setDefaultValue(defaults.hudShowVoiceTags)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_show_voice_tags.tooltip"))
                .setSaveConsumer(val -> cfg.hudShowVoiceTags = val)
                .build());

        hudCat.addEntry(eb.startEnumSelector(
                        Component.translatable("config.mob-sounds-reaction.option.hud_voice_color_mode"),
                        ModConfig.HudVoiceColorMode.class,
                        cfg.hudVoiceColorMode
                )
                .setDefaultValue(defaults.hudVoiceColorMode)
                .setEnumNameProvider(val -> Component.translatable(((ModConfig.HudVoiceColorMode) val).getTranslationKey()))
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.hud_voice_color_mode.tooltip"))
                .setSaveConsumer(val -> cfg.hudVoiceColorMode = val)
                .build());

        hudCat.addEntry(eb.startColorField(
                        Component.translatable("config.mob-sounds-reaction.option.custom_color_voice"),
                        cfg.customColorVoice & 0x00FFFFFF
                )
                .setDefaultValue(defaults.customColorVoice & 0x00FFFFFF)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.custom_color_voice.tooltip"))
                .setSaveConsumer(val -> cfg.customColorVoice = val & 0x00FFFFFF)
                .build());

        hudCat.addEntry(eb.startColorField(
                        Component.translatable("config.mob-sounds-reaction.option.custom_color_loud"),
                        cfg.customColorLoud & 0x00FFFFFF
                )
                .setDefaultValue(defaults.customColorLoud & 0x00FFFFFF)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.custom_color_loud.tooltip"))
                .setSaveConsumer(val -> cfg.customColorLoud = val & 0x00FFFFFF)
                .build());

        // === 3. Шум и физика ===
        ConfigCategory noisePhysics = builder.getOrCreateCategory(
                Component.translatable("config.mob-sounds-reaction.category.noise_physics")
        );

        noisePhysics.addEntry(eb.startDoubleField(
                        Component.translatable("config.mob-sounds-reaction.option.global_noise_multiplier"),
                        cfg.globalNoiseMultiplier
                )
                .setMin(0.25)
                .setMax(2.5)
                .setDefaultValue(defaults.globalNoiseMultiplier)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.global_noise_multiplier.tooltip"))
                .setSaveConsumer(val -> cfg.globalNoiseMultiplier = val)
                .build());

        noisePhysics.addEntry(eb.startDoubleField(
                        Component.translatable("config.mob-sounds-reaction.option.wall_absorption_multiplier"),
                        cfg.wallAbsorptionMultiplier
                )
                .setMin(0.0)
                .setMax(2.5)
                .setDefaultValue(defaults.wallAbsorptionMultiplier)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.wall_absorption_multiplier.tooltip"))
                .setSaveConsumer(val -> cfg.wallAbsorptionMultiplier = val)
                .build());

        noisePhysics.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_weather_damping"),
                        cfg.enableWeatherDamping
                )
                .setDefaultValue(defaults.enableWeatherDamping)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_weather_damping.tooltip"))
                .setSaveConsumer(val -> cfg.enableWeatherDamping = val)
                .build());

        noisePhysics.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_lightning_noise"),
                        cfg.enableLightningNoise
                )
                .setDefaultValue(defaults.enableLightningNoise)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_lightning_noise.tooltip"))
                .setSaveConsumer(val -> cfg.enableLightningNoise = val)
                .build());

        noisePhysics.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_armor_noise"),
                        cfg.enableArmorNoise
                )
                .setDefaultValue(defaults.enableArmorNoise)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_armor_noise.tooltip"))
                .setSaveConsumer(val -> cfg.enableArmorNoise = val)
                .build());

        noisePhysics.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_hear_chance"),
                        cfg.enableHearChance
                )
                .setDefaultValue(defaults.enableHearChance)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_hear_chance.tooltip"))
                .setSaveConsumer(val -> cfg.enableHearChance = val)
                .build());

        // === 4. Стелс и бой ===
        ConfigCategory stealthCombat = builder.getOrCreateCategory(
                Component.translatable("config.mob-sounds-reaction.category.stealth_combat")
        );

        stealthCombat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_directional_vision"),
                        cfg.enableDirectionalVision
                )
                .setDefaultValue(defaults.enableDirectionalVision)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_directional_vision.tooltip"))
                .setSaveConsumer(val -> cfg.enableDirectionalVision = val)
                .build());

        stealthCombat.addEntry(eb.startDoubleField(
                        Component.translatable("config.mob-sounds-reaction.option.back_blind_spot_close_dist"),
                        cfg.backBlindSpotCloseDist
                )
                .setMin(0.5)
                .setMax(5.0)
                .setDefaultValue(defaults.backBlindSpotCloseDist)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.back_blind_spot_close_dist.tooltip"))
                .setSaveConsumer(val -> cfg.backBlindSpotCloseDist = val)
                .build());

        stealthCombat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_backstab_passive"),
                        cfg.enableBackstabPassiveMobs
                )
                .setDefaultValue(defaults.enableBackstabPassiveMobs)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_backstab_passive.tooltip"))
                .setSaveConsumer(val -> cfg.enableBackstabPassiveMobs = val)
                .build());

        stealthCombat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_backstab_players"),
                        cfg.enableBackstabPlayers
                )
                .setDefaultValue(defaults.enableBackstabPlayers)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_backstab_players.tooltip"))
                .setSaveConsumer(val -> cfg.enableBackstabPlayers = val)
                .build());

        stealthCombat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.silent_backstab"),
                        cfg.silentBackstab
                )
                .setDefaultValue(defaults.silentBackstab)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.silent_backstab.tooltip"))
                .setSaveConsumer(val -> cfg.silentBackstab = val)
                .build());

        // === 5. ИИ и засады ===
        ConfigCategory aiAmbush = builder.getOrCreateCategory(
                Component.translatable("config.mob-sounds-reaction.category.ai_ambush")
        );

        aiAmbush.addEntry(eb.startIntSlider(
                        Component.translatable("config.mob-sounds-reaction.option.mob_memory_seconds"),
                        cfg.mobMemorySeconds,
                        3, 30
                )
                .setDefaultValue(defaults.mobMemorySeconds)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.mob_memory_seconds.tooltip"))
                .setSaveConsumer(val -> cfg.mobMemorySeconds = val)
                .build());

        aiAmbush.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_skeleton_ambush"),
                        cfg.enableSkeletonAmbush
                )
                .setDefaultValue(defaults.enableSkeletonAmbush)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_skeleton_ambush.tooltip"))
                .setSaveConsumer(val -> cfg.enableSkeletonAmbush = val)
                .build());

        aiAmbush.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_creeper_wall_breach"),
                        cfg.enableCreeperWallBreach
                )
                .setDefaultValue(defaults.enableCreeperWallBreach)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_creeper_wall_breach.tooltip"))
                .setSaveConsumer(val -> cfg.enableCreeperWallBreach = val)
                .build());

        aiAmbush.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_zombie_wall_knock"),
                        cfg.enableZombieWallKnock
                )
                .setDefaultValue(defaults.enableZombieWallKnock)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_zombie_wall_knock.tooltip"))
                .setSaveConsumer(val -> cfg.enableZombieWallKnock = val)
                .build());

        // === 6. Голосовой чат (Simple Voice Chat) ===
        ConfigCategory voiceChat = builder.getOrCreateCategory(
                Component.translatable("config.mob-sounds-reaction.category.voice_chat")
        );

        voiceChat.addEntry(eb.startBooleanToggle(
                        Component.translatable("config.mob-sounds-reaction.option.enable_voice_chat"),
                        cfg.enableVoiceChat
                )
                .setDefaultValue(defaults.enableVoiceChat)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.enable_voice_chat.tooltip"))
                .setSaveConsumer(val -> cfg.enableVoiceChat = val)
                .build());

        voiceChat.addEntry(eb.startIntSlider(
                        Component.translatable("config.mob-sounds-reaction.option.voice_silence_threshold_db"),
                        cfg.voiceSilenceThresholdDb,
                        -70, -15
                )
                .setDefaultValue(defaults.voiceSilenceThresholdDb)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.voice_silence_threshold_db.tooltip"))
                .setSaveConsumer(val -> cfg.voiceSilenceThresholdDb = val)
                .build());

        voiceChat.addEntry(eb.startIntSlider(
                        Component.translatable("config.mob-sounds-reaction.option.voice_noise_multiplier_percent"),
                        cfg.voiceNoiseMultiplierPercent,
                        50, 200
                )
                .setDefaultValue(defaults.voiceNoiseMultiplierPercent)
                .setTooltip(Component.translatable("config.mob-sounds-reaction.option.voice_noise_multiplier_percent.tooltip"))
                .setSaveConsumer(val -> cfg.voiceNoiseMultiplierPercent = val)
                .build());

        return builder.build();

    }
}