package io.github.hex00.modsoundsreactions;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.Optional;

/**
 * Ключи data-driven зачарований и безопасное чтение их уровней в Minecraft 26.4.
 */
public final class ModEnchantments {

    public static final ResourceKey<Enchantment> CATS_PAWS = ResourceKey.create(
            Registries.ENCHANTMENT,
            Identifier.fromNamespaceAndPath(MobSoundsReaction.MOD_ID, "cats_paws")
    );

    public static final ResourceKey<Enchantment> CAREFULNESS = ResourceKey.create(
            Registries.ENCHANTMENT,
            Identifier.fromNamespaceAndPath(MobSoundsReaction.MOD_ID, "carefulness")
    );

    private ModEnchantments() {
    }

    public static int getCatsPawsLevel(ServerPlayer player) {
        return getEnchantmentLevel(player, EquipmentSlot.FEET, CATS_PAWS);
    }

    public static int getCarefulnessLevel(ServerPlayer player) {
        return getEnchantmentLevel(player, EquipmentSlot.CHEST, CAREFULNESS);
    }

    public static int getEnchantmentLevel(ServerPlayer player, EquipmentSlot slot, ResourceKey<Enchantment> key) {
        if (player == null) {
            return 0;
        }
        ItemStack stack = player.getItemBySlot(slot);
        if (stack.isEmpty()) {
            return 0;
        }

        var registry = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Optional<Holder.Reference<Enchantment>> holder = registry.get(key);
        return holder.map(ref -> EnchantmentHelper.getItemEnchantmentLevel(ref, stack)).orElse(0);
    }
}