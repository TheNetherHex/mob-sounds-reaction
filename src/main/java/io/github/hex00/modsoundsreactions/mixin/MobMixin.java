package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.InvestigateSoundGoal;
import io.github.hex00.modsoundsreactions.MobMemory;
import io.github.hex00.modsoundsreactions.MobSoundsReaction;
import io.github.hex00.modsoundsreactions.NeutralGlanceGoal;
import io.github.hex00.modsoundsreactions.SoundRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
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

			// Сухопутные монстры стараются обходить воду по берегу, но могут поплыть при отсутствии суши
			if (!SoundRules.isAquaticMonster(monster)) {
				monster.setPathfindingMalus(PathType.WATER, 16.0F);
			}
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

		// Скелеты, видящие игрока в воде с берега, не заходят/не стрейфятся в воду, а стреляют с суши
		if (monster instanceof AbstractSkeleton skeleton
				&& !SoundRules.isAquaticMonster(skeleton)
				&& !skeleton.isInWater()
				&& target != null
				&& target.isInWater()
				&& skeleton.hasLineOfSight(target)
				&& skeleton.distanceToSqr(target) <= 225.0) {
			if (isMovingIntoWater(serverLevel, skeleton)) {
				skeleton.getNavigation().stop();
				skeleton.setZza(0.0F);
				skeleton.setXxa(0.0F);
			}
		}

		if (target instanceof ServerPlayer player && !player.isSpectator()) {
			if (monster.hasLineOfSight(player)) {
				if (memory == null) {
					memory = new MobMemory(100.0F, player.blockPosition(), MobMemory.getMaxMemoryTicks(), gameTime);
					monster.setAttached(MobSoundsReaction.MOB_MEMORY, memory);
				} else {
					memory.recordSighting(player.blockPosition(), gameTime);
				}
				return;
			}
			if (memory != null) {
				memory.tickMemoryTimer();
			}
			return;
		}

		if (memory != null) {
			memory.tickMemoryTimer();
			if ((gameTime - memory.getLastNoiseTick()) > 20L) {
				memory.decayConfidence(0.15F);
			}
			if (memory.getConfidence() <= 0.0F && memory.getMemoryTicks() <= 0) {
				monster.removeAttached(MobSoundsReaction.MOB_MEMORY);
			}
		}
	}

	@Unique
	private static boolean isMovingIntoWater(ServerLevel level, AbstractSkeleton skeleton) {
		Path path = skeleton.getNavigation().getPath();
		if (path != null && !path.isDone()) {
			BlockPos next = path.getNextNodePos();
			if (level.getFluidState(next).is(FluidTags.WATER)
					|| (level.getBlockState(next).isAir() && level.getFluidState(next.below()).is(FluidTags.WATER))) {
				return true;
			}
		}

		float strafe = skeleton.xxa;
		float forward = skeleton.zza;
		if (Math.abs(strafe) > 0.01F || Math.abs(forward) > 0.01F) {
			double yawRad = Math.toRadians(skeleton.getYRot());
			double sin = Math.sin(yawRad);
			double cos = Math.cos(yawRad);
			double worldX = strafe * cos - forward * sin;
			double worldZ = forward * cos + strafe * sin;
			double len = Math.hypot(worldX, worldZ);
			if (len > 1e-4) {
				BlockPos ahead = BlockPos.containing(
						skeleton.getX() + (worldX / len) * 0.9,
						skeleton.getY(),
						skeleton.getZ() + (worldZ / len) * 0.9
				);
				return level.getFluidState(ahead).is(FluidTags.WATER)
						|| (level.getBlockState(ahead).isAir() && level.getFluidState(ahead.below()).is(FluidTags.WATER));
			}
		}

		return false;
	}
}