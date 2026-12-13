package io.github.hex00.modsoundsreactions;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Спокойный поворот головы для нейтральных мобов (только Flag.LOOK, без блокировки движения MOVE).
 */
public class NeutralGlanceGoal extends Goal {

    private static final int GLANCE_DURATION_TICKS = 25; // ~1.25 сек

    private final Monster monster;
    private Vec3 lookTarget;
    private int ticksRemaining;

    public NeutralGlanceGoal(Monster monster) {
        this.monster = monster;
        // ВАЖНО: только LOOK — ноги (MOVE) полностью свободны, моб спокойно ходит дальше
        this.setFlags(EnumSet.of(Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (this.monster.getTarget() != null || !SoundRules.isCurrentlyNeutral(this.monster)) {
            return false;
        }
        SoundAlert alert = this.monster.getAttached(MobSoundsReaction.SOUND_TARGET);
        return alert != null && !alert.hazard();
    }

    @Override
    public void start() {
        SoundAlert alert = this.monster.getAttached(MobSoundsReaction.SOUND_TARGET);
        this.ticksRemaining = GLANCE_DURATION_TICKS;

        if (alert == null) {
            this.ticksRemaining = 0;
            return;
        }

        Vec3 target = Vec3.atCenterOf(alert.pos());
        if (this.monster.getRandom().nextInt(4) == 0 && this.monster.level() instanceof ServerLevel serverLevel) {
            var nearest = serverLevel.getNearestPlayer(this.monster, 8.0);
            if (nearest != null && !nearest.isSpectator()) {
                target = nearest.getEyePosition();
            }
        }
        this.lookTarget = target;

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, InvestigateSoundGoal.State.CALM_GLANCE, alert.pos());
        }
    }

    @Override
    public boolean canContinueToUse() {
        return this.monster.getTarget() == null
                && SoundRules.isCurrentlyNeutral(this.monster)
                && this.ticksRemaining > 0
                && this.lookTarget != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (this.lookTarget != null) {
            this.monster.getLookControl().setLookAt(this.lookTarget.x, this.lookTarget.y, this.lookTarget.z);
        }
        this.ticksRemaining--;
    }

    @Override
    public void stop() {
        this.monster.removeAttached(MobSoundsReaction.SOUND_TARGET);
        this.lookTarget = null;
        this.ticksRemaining = 0;
    }
}