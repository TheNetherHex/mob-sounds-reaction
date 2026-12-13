package io.github.hex00.modsoundsreactions;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.zombie.Drowned;

/**
 * Таблица материалов, поглощение стенами, модификатор брони и расчёт базовой силы шума (S_raw).
 */
public final class SoundRules {

    private record MaterialProfile(double baseSound, double wallAbsorption, boolean fragile) {}

    private static final MaterialProfile PROFILE_SILENT   = new MaterialProfile(0.0, 0.0, false);
    private static final MaterialProfile PROFILE_WOOL     = new MaterialProfile(0.0, 25.0, false);
    private static final MaterialProfile PROFILE_SOFT     = new MaterialProfile(4.0, 15.0, false);
    private static final MaterialProfile PROFILE_FOLIAGE  = new MaterialProfile(6.0, 4.0, false);
    private static final MaterialProfile PROFILE_GROUND   = new MaterialProfile(8.0, 4.0, false);
    private static final MaterialProfile PROFILE_WOOD     = new MaterialProfile(12.0, 4.0, false);
    private static final MaterialProfile PROFILE_STONE    = new MaterialProfile(16.0, 5.0, false);
    private static final MaterialProfile PROFILE_FRAGILE  = new MaterialProfile(16.0, 2.0, true);
    private static final MaterialProfile PROFILE_GEMS     = new MaterialProfile(18.0, 6.0, false);
    private static final MaterialProfile PROFILE_METAL    = new MaterialProfile(20.0, 6.0, false);
    private static final MaterialProfile PROFILE_RESONANT = new MaterialProfile(22.0, 6.0, false);

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    private SoundRules() {
    }

    public static boolean isAquaticMonster(Mob mob) {
        return mob instanceof Drowned || mob instanceof Guardian;
    }

    public static double getBaseSound(BlockState state) {
        return getProfile(state).baseSound();
    }

    public static double getWallAbsorption(BlockState state) {
        if (state == null || state.isAir()) {
            return 0.0;
        }

        if ((state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCE_GATES))
                && state.hasProperty(BlockStateProperties.OPEN)
                && state.getValue(BlockStateProperties.OPEN)) {
            return 0.0;
        }

        if (isWoolGroup(state)) {
            return PROFILE_WOOL.wallAbsorption();
        }

        if (state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
            return 0.0;
        }

        return getProfile(state).wallAbsorption();
    }

    public static boolean isFragile(BlockState state) {
        return getProfile(state).fragile();
    }

    /**
     * Суммирует модификатор шума по 4 слотам брони начиная с 1.0 (минимум 0.3).
     * В 26.4 нет класса ArmorItem, поэтому проверяем через Items.* и путь в BuiltInRegistries.ITEM.
     */
    public static double getArmorNoiseMultiplier(ServerPlayer player) {
        if (player == null || !ModConfig.get().enableArmorNoise) {
            return 1.0;
        }

        double multiplier = 1.0;

        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }

            if (slot == EquipmentSlot.FEET && stack.is(Items.LEATHER_BOOTS)) {
                multiplier -= 0.20;
                continue;
            }

            Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            String path = id != null ? id.getPath() : "";
            boolean isArmorPiece = path.endsWith("_helmet")
                    || path.endsWith("_chestplate")
                    || path.endsWith("_leggings")
                    || path.endsWith("_boots");
            if (!isArmorPiece) {
                continue;
            }

            if (path.startsWith("diamond_")) {
                multiplier += 0.05;
            } else if (path.startsWith("golden_")) {
                multiplier += 0.0625;
            } else if (path.startsWith("netherite_")) {
                multiplier += 0.075;
            } else if (path.startsWith("iron_")) {
                multiplier += 0.10;
            } else if (path.startsWith("copper_")) {
                multiplier += 0.125;
            }
        }

        return Math.max(0.3, multiplier);
    }

    public static double calculateStepSound(BlockState state, boolean isSprinting, boolean isSneaking) {
        return calculateStepSound(state, isSprinting, isSneaking, 1.0);
    }

    /**
     * Проверяет, является ли моб сейчас нейтральным:
     * - NeutralMob (эндермен, зомби-пиглин, волк, железный голем, белый медведь, пчела) пока не злой;
     * - Паук / пещерный паук днём (при ярком свете) без текущей цели.
     */
    public static boolean isCurrentlyNeutral(Mob mob) {
        if (mob == null) {
            return false;
        }
        if (mob instanceof NeutralMob neutral) {
            return !neutral.isAngry() && mob.getTarget() == null;
        }
        if (mob instanceof Spider) {
            return mob.getTarget() == null && mob.getLightLevelDependentMagicValue() >= 0.5F;
        }
        return false;
    }

    /**
     * Шаги/бег с учётом множителя брони.
     * Порог тишины (< 4.0 -> 0) применяется ПОСЛЕ умножения на броню.
     */
    public static double calculateStepSound(BlockState state, boolean isSprinting, boolean isSneaking, double armorMultiplier) {
        if (isSneaking) {
            return 0.0;
        }
        double base = getBaseSound(state);
        if (base <= 0.0) {
            return 0.0;
        }
        if (isSprinting) {
            return base * armorMultiplier;
        }
        double walkSound = base * 0.75 * armorMultiplier;
        return walkSound < 4.0 ? 0.0 : walkSound;
    }

    public static double calculatePlaceSound(BlockState state, boolean isSneaking) {
        double base = getBaseSound(state);
        if (base <= 0.0) {
            return 0.0;
        }
        return base * (isSneaking ? 0.6 : 0.85);
    }

    public static double calculateBreakSound(BlockState state) {
        double base = getBaseSound(state);
        if (base <= 0.0) {
            return 0.0;
        }
        return isFragile(state) ? base * 1.5 : base * 1.25;
    }

    public static double calculateSplashSound() {
        return calculateSplashSound(1.0);
    }

    public static double calculateSplashSound(double armorMultiplier) {
        return 14.0 * armorMultiplier;
    }

    public static double calculateFallSound(BlockState state, float fallDistance) {
        return calculateFallSound(state, fallDistance, 1.0, false);
    }

    public static double calculateFallSound(BlockState state, float fallDistance, double armorMultiplier) {
        return calculateFallSound(state, fallDistance, armorMultiplier, false);
    }

    /**
     * Расчёт шума приземления с учётом высоты, мягкости блока, брони и группировки (Shift -> *0.75).
     */
    public static double calculateFallSound(
            BlockState state,
            float fallDistance,
            double armorMultiplier,
            boolean isSneaking
    ) {
        return calculateFallSound(state, fallDistance, armorMultiplier, isSneaking, 0);
    }

    /**
     * Расчёт шума приземления с учётом группировки (Shift) и зачарования «Кошачьи лапы» (cats_paws).
     */
    public static double calculateFallSound(
            BlockState state,
            float fallDistance,
            double armorMultiplier,
            boolean isSneaking,
            int catsPawsLevel
    ) {
        if (fallDistance < 1.2f || state == null || state.isAir()) {
            return 0.0;
        }

        if (isWoolGroup(state)
                || state.is(Blocks.SLIME_BLOCK)
                || state.is(Blocks.HONEY_BLOCK)
                || state.is(Blocks.WATER)
                || state.getFluidState().is(Fluids.WATER)) {
            return 0.0;
        }

        double base = getBaseSound(state);
        if (base <= 0.0) {
            return 0.0;
        }

        double multiplier = 1.0 + Math.min(fallDistance - 1.0, 10.0) * 0.25;

        if (state.is(Blocks.HAY_BLOCK) || isMoss(state)) {
            multiplier *= 0.5;
        }

        // «Кошачьи лапы» работают ТОЛЬКО если при приземлении игрок зажал Shift
        if (isSneaking) {
            if (catsPawsLevel >= 3) {
                multiplier *= (fallDistance <= 12.0f) ? 0.0 : 0.20;
            } else if (catsPawsLevel == 2) {
                multiplier *= 0.25;
            } else if (catsPawsLevel == 1) {
                multiplier *= 0.50;
            } else {
                multiplier *= 0.75; // Базовая группировка без зачарования (-25%)
            }
        }

        return base * multiplier * armorMultiplier;
    }

    /**
     * Зачарование «Аккуратность» для ручных действий (установка/ломание, зажигалка, удочка, зарядка арбалета):
     * -20% за каждый уровень (I: 0.8, II: 0.6, III: 0.4, IV: 0.2).
     */
    public static double applyCarefulness(double rawStrength, ServerPlayer player) {
        if (rawStrength <= 0.0 || player == null) {
            return rawStrength;
        }
        int level = ModEnchantments.getCarefulnessLevel(player);
        if (level <= 0) {
            return rawStrength;
        }
        double mult = Math.max(0.0, 1.0 - Math.min(level, 4) * 0.20);
        return rawStrength * mult;
    }

    /**
     * Зачарование «Аккуратность» для дверей, люков, калиток, контейнеров, кнопок и рычагов:
     * на III–IV уровне при зажатом Shift становится полностью бесшумным (0.0).
     */
    public static double applyCarefulnessInteract(double rawStrength, ServerPlayer player) {
        if (rawStrength <= 0.0 || player == null) {
            return rawStrength;
        }
        int level = ModEnchantments.getCarefulnessLevel(player);
        if (level >= 3 && player.isShiftKeyDown()) {
            return 0.0;
        }
        return applyCarefulness(rawStrength, player);
    }

    /**
     * Проверяет, есть ли на сущности металлическая, медная или незеритовая броня (для лязга в ближнем бою).
     */
    public static boolean hasMetallicArmor(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            String path = id != null ? id.getPath() : "";
            boolean isArmor = path.endsWith("_helmet")
                    || path.endsWith("_chestplate")
                    || path.endsWith("_leggings")
                    || path.endsWith("_boots");
            if (!isArmor) {
                continue;
            }
            if (path.startsWith("iron_")
                    || path.startsWith("copper_")
                    || path.startsWith("netherite_")
                    || path.startsWith("chainmail_")
                    || path.startsWith("golden_")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Расчёт шума от приземления снаряда (GameEvent.PROJECTILE_LAND) по владельцу и материалу блока.
     */
    /**
     * Расчёт шума от приземления снаряда (GameEvent.PROJECTILE_LAND) по владельцу и материалу блока.
     */
    public static double calculateProjectileSound(BlockState hitState, Projectile projectile) {
        if (projectile == null) {
            return 0.0;
        }

        var owner = projectile.getOwner();

        // Снаряды снеговика полностью игнорируем
        if (owner instanceof SnowGolem) {
            return 0.0;
        }

        boolean hasBlock = hitState != null && !hitState.isAir();
        double base = hasBlock ? getBaseSound(hitState) : 8.0;

        // Выстрел из раздатчика или без владельца
        if (owner == null) {
            return (hasBlock && isWoolGroup(hitState)) ? 0.0 : 16.0;
        }

        // Игрок кинул/выстрелил приманку
        if (owner instanceof ServerPlayer) {
            // Шерсть, кровати и паутина полностью глушат любой снаряд
            if (hasBlock && isWoolGroup(hitState)) {
                return 0.0;
            }

            boolean isHeavyProjectile = projectile instanceof AbstractArrow;
            boolean isGlassBottle = projectile instanceof AbstractThrownPotion
                    || projectile instanceof ThrownExperienceBottle;
            boolean isEnderPearl = projectile instanceof ThrownEnderpearl;

            // Мягкие блоки (мох, слизь, мёд, слой снега) сильно гасят удар
            if (hasBlock && base <= 4.0) {
                if (isGlassBottle) {
                    return 14.0; // Стеклянная колба всё равно громко разбивается
                }
                return isHeavyProjectile ? 6.0 : 2.0;
            }

            double materialScore = isFragile(hitState) ? 18.0 : base;

            if (isGlassBottle) {
                return Math.max(22.0, materialScore + 4.0);
            }
            if (isEnderPearl) {
                return Math.max(20.0, materialScore + 2.0);
            }
            if (isHeavyProjectile) {
                return Math.max(18.0, materialScore * 1.15);
            }
            // Снежок, яйцо и прочие метательные приманки
            return Math.max(15.0, materialScore * 1.1);
        }

        // Стрелы/снаряды других мобов — слабое настораживание
        if (owner instanceof Mob) {
            return (hasBlock && isWoolGroup(hitState)) ? 0.0 : 5.0;
        }

        return 0.0;
    }

    // --- Внутренняя классификация материалов ---

    private static MaterialProfile getProfile(BlockState state) {
        if (state == null || state.isAir()) {
            return PROFILE_SILENT;
        }

        if (state.is(Blocks.WATER) || state.is(Blocks.LAVA)) {
            return PROFILE_SILENT;
        }

        String path = getBlockPath(state);

        if (isWoolGroup(state)) {
            return PROFILE_WOOL;
        }

        if (isMoss(state)
                || state.is(Blocks.SLIME_BLOCK)
                || state.is(Blocks.HONEY_BLOCK)
                || state.is(Blocks.SNOW)
                || state.is(Blocks.POWDER_SNOW)) {
            return PROFILE_SOFT;
        }

        if (state.is(BlockTags.ANVIL)
                || state.is(Blocks.HEAVY_CORE)
                || state.is(Blocks.BELL)
                || state.is(Blocks.AMETHYST_BLOCK)
                || state.is(Blocks.BUDDING_AMETHYST)
                || state.is(Blocks.AMETHYST_CLUSTER)
                || state.is(Blocks.SMALL_AMETHYST_BUD)
                || state.is(Blocks.MEDIUM_AMETHYST_BUD)
                || state.is(Blocks.LARGE_AMETHYST_BUD)
                || path.contains("amethyst")) {
            return PROFILE_RESONANT;
        }

        if (state.is(BlockTags.COPPER_ORES) || state.is(Blocks.ENDER_CHEST)) {
            return PROFILE_STONE;
        }

        if (state.is(Blocks.IRON_BLOCK)
                || state.is(Blocks.RAW_IRON_BLOCK)
                || state.is(Blocks.IRON_BARS)
                || state.is(Blocks.IRON_DOOR)
                || state.is(Blocks.IRON_TRAPDOOR)
                || state.is(Blocks.HOPPER)
                || state.is(Blocks.LANTERN)
                || state.is(Blocks.SOUL_LANTERN)
                || state.is(Blocks.NETHERITE_BLOCK)
                || state.is(Blocks.ANCIENT_DEBRIS)
                || state.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)
                || state.is(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)
                || path.contains("copper")
                || path.equals("chain")
                || path.endsWith("_chain")) {
            return PROFILE_METAL;
        }

        if (state.is(Blocks.EMERALD_BLOCK)
                || state.is(Blocks.DIAMOND_BLOCK)
                || state.is(Blocks.GOLD_BLOCK)
                || state.is(Blocks.RAW_GOLD_BLOCK)
                || state.is(Blocks.REDSTONE_BLOCK)
                || state.is(Blocks.LAPIS_BLOCK)) {
            return PROFILE_GEMS;
        }

        if (state.is(BlockTags.IMPERMEABLE)
                || state.is(BlockTags.ICE)
                || path.equals("glass")
                || path.endsWith("_glass")
                || path.contains("glass_pane")
                || path.equals("ice")
                || path.endsWith("_ice")
                || path.contains("ice_")
                || path.contains("_ice_")
                || path.equals("icicle")
                || path.endsWith("_icicle")) {
            return PROFILE_FRAGILE;
        }

        if (state.is(BlockTags.LEAVES)
                || state.is(Blocks.AZALEA)
                || state.is(Blocks.FLOWERING_AZALEA)
                || state.is(Blocks.MUD)
                || state.is(Blocks.MUDDY_MANGROVE_ROOTS)
                || state.is(Blocks.HAY_BLOCK)
                || state.is(Blocks.VINE)
                || state.is(Blocks.GLOW_LICHEN)
                || state.is(Blocks.HANGING_ROOTS)
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.CROPS)
                || state.is(BlockTags.SAPLINGS)
                || path.contains("sculk")
                || path.contains("vine")
                || path.contains("leaf_litter")
                || path.contains("kelp")
                || path.contains("seagrass")
                || path.contains("dripleaf")
                || path.contains("spore_blossom")) {
            return PROFILE_FOLIAGE;
        }

        if (state.is(BlockTags.DIRT)
                || state.is(BlockTags.SAND)
                || state.is(Blocks.SOUL_SAND)
                || state.is(Blocks.SOUL_SOIL)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.SUSPICIOUS_GRAVEL)
                || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.FARMLAND)
                || state.is(Blocks.DIRT_PATH)
                || state.is(Blocks.CLAY)
                || path.contains("snow_brick")) {
            return PROFILE_GROUND;
        }

        if (state.is(BlockTags.PLANKS)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.WOODEN_DOORS)
                || state.is(BlockTags.WOODEN_TRAPDOORS)
                || state.is(BlockTags.WOODEN_STAIRS)
                || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.WOODEN_FENCES)
                || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.WOODEN_PRESSURE_PLATES)
                || state.is(BlockTags.WOODEN_BUTTONS)
                || state.is(BlockTags.ALL_SIGNS)
                || state.is(BlockTags.BANNERS)
                || state.is(BlockTags.BAMBOO_BLOCKS)
                || state.is(Blocks.BAMBOO)
                || state.is(Blocks.SCAFFOLDING)
                || state.is(Blocks.BONE_BLOCK)
                || state.is(Blocks.CHEST)
                || state.is(Blocks.TRAPPED_CHEST)
                || state.is(Blocks.BARREL)
                || state.is(Blocks.CRAFTING_TABLE)
                || state.is(Blocks.BOOKSHELF)
                || state.is(Blocks.CHISELED_BOOKSHELF)
                || state.is(Blocks.LECTERN)
                || state.is(Blocks.COMPOSTER)
                || state.is(Blocks.BEEHIVE)
                || state.is(Blocks.BEE_NEST)
                || state.is(Blocks.JUKEBOX)
                || state.is(Blocks.NOTE_BLOCK)
                || state.is(Blocks.LOOM)
                || state.is(Blocks.CARTOGRAPHY_TABLE)
                || state.is(Blocks.FLETCHING_TABLE)
                || state.is(Blocks.SMITHING_TABLE)
                || state.is(Blocks.LADDER)
                || path.contains("wood")
                || path.contains("plank")
                || path.contains("bamboo")
                || path.contains("shelf")
                || path.equals("chest")
                || path.endsWith("_chest")
                || path.contains("barrel")) {
            return PROFILE_WOOD;
        }

        return PROFILE_STONE;
    }

    private static boolean isWoolGroup(BlockState state) {
        String path = getBlockPath(state);
        return state.is(BlockTags.WOOL)
                || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.BEDS)
                || state.is(BlockTags.DAMPENS_VIBRATIONS)
                || state.is(Blocks.COBWEB)
                || path.contains("wool")
                || path.endsWith("_bed");
    }

    private static boolean isMoss(BlockState state) {
        String path = getBlockPath(state);
        return state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.MOSS_CARPET)
                || state.is(Blocks.PALE_MOSS_BLOCK)
                || state.is(Blocks.PALE_MOSS_CARPET)
                || path.equals("pale_hanging_moss");
    }

    private static String getBlockPath(BlockState state) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null ? id.getPath() : "";
    }
}