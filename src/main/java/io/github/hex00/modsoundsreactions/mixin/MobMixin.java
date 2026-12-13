package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.InvestigateSoundGoal;
import io.github.hex00.modsoundsreactions.MobMemory;
import io.github.hex00.modsoundsreactions.MobSoundsReaction;
import io.github.hex00.modsoundsreactions.NeutralGlanceGoal;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobMixin {
	@Shadow @Final protected GoalSelector goalSelector;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void addSoundInvestigateGoal(EntityType<? extends Mob> entityType, Level level, CallbackInfo ci) {
		if (level != null && !level.isClientSide() && (Object) this instanceof Monster monster) {
			this.goalSelector.addGoal(3, new InvestigateSoundGoal(monster));
			this.goalSelector.addGoal(4, new NeutralGlanceGoal(monster));
		}
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void updateMobSoundMemory(CallbackInfo ci) {
		if (!((Object) this instanceof Monster monster) || !(monster.level() instanceof ServerLevel serverLevel)) {
			return;
		}

		long gameTime = serverLevel.getGameTime();
		MobMemory memory = monster.getAttached(MobSoundsReaction.MOB_MEMORY);
		LivingEntity target = monster.getTarget();

		if (target instanceof ServerPlayer player && !player.isSpectator()) {
			if (monster.hasLineOfSight(player)) {
				// Видит игрока глазами — обновляем последнюю точную координату и сбрасываем таймер на 13 сек
				if (memory == null) {
					memory = new MobMemory(100.0F, player.blockPosition(), MobMemory.MAX_MEMORY_TICKS, gameTime);
					monster.setAttached(MobSoundsReaction.MOB_MEMORY, memory);
				} else {
					memory.recordSighting(player.blockPosition(), gameTime);
				}
				return;
			}
			// Потерял из виду за стеной: НЕ обновляем lastKnownPos, только тикаем таймер памяти
			if (memory != null) {
				memory.tickMemoryTimer();
			}
			return;
		}

		if (memory != null) {
			memory.tickMemoryTimer();

			// Через 1 сек тишины без новых звуков уверенность плавно падает на 0.15 за тик (~33 сек до 0)
			if ((gameTime - memory.getLastNoiseTick()) > 20L) {
				memory.decayConfidence(0.15F);
			}

			if (memory.getConfidence() <= 0.0F && memory.getMemoryTicks() <= 0) {
				monster.removeAttached(MobSoundsReaction.MOB_MEMORY);
			}
		}
	}
}