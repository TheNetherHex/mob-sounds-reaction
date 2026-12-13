package io.github.hex00.modsoundsreactions;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

public class InvestigateSoundGoal extends Goal {

    public enum State {
        CALM_GLANCE, // Используется в NeutralGlanceGoal (для частиц в SoundDebug)
        ALERT,       // Насторожился (тихий звук / граница)
        INVESTIGATE, // Проверка (9-16)
        RUSH,        // Тревога (17+)
        HUNT,        // Охота на lastKnownPos после потери визуального контакта
        SEARCH,      // Осмотр и прочёсывание места
        BLOCKED,     // Упёрся в преграду (реакции скелета, крипера, зомби)
        FLEE         // Бегство от близкого взрыва / молнии (3–4 сек)
    }

    private enum BarrierAction {
        NONE,
        SKELETON_AIM,
        CREEPER_BREACH,
        ZOMBIE_POUND
    }

    private static final int ALERT_DURATION_TICKS = 25;
    private static final int MAX_TRAVEL_TICKS = 200;
    private static final int SEARCH_INVESTIGATE_TICKS = 70;
    private static final int SEARCH_RUSH_TICKS = 100;
    private static final int BLOCKED_DEFAULT_TICKS = 30;
    private static final int BLOCKED_SKELETON_TICKS = 90;
    private static final int BLOCKED_ZOMBIE_TICKS = 100;
    private static final int BLOCKED_CREEPER_TICKS = 40;
    private static final int STUCK_THRESHOLD_TICKS = 30;
    private static final int HEAD_SWEEP_INTERVAL = 16;
    private static final long OVERRIDE_COOLDOWN_TICKS = 40L;
    private static final long AMBIENT_COOLDOWN_TICKS = 30L;
    private static final double LOUD_SOUND_THRESHOLD = 17.0;
    private static final double QUIET_SOUND_THRESHOLD = 8.0;
    private static final double NEIGHBOR_ALERT_RADIUS = 5.0;

    private final Monster monster;
    private State state = State.ALERT;
    private BarrierAction barrierAction = BarrierAction.NONE;
    private SoundAlert currentAlert;
    private BlockPos huntTargetPos;
    private BlockPos lookTargetPos;
    private BlockPos barrierBlockPos;

    private long lastUpdateTick;
    private long lastAmbientSoundTick = -100L;

    private int stateTicks;
    private int stuckTicks;
    private int searchSweepTimer;
    private int lookSweepIndex;
    private boolean cameFromRush;
    private boolean cameFromHunt;
    private boolean creeperIgnited;
    private boolean finished;

    private Vec3 lastCheckPos = Vec3.ZERO;
    private double lookTargetX;
    private double lookTargetY;
    private double lookTargetZ;

    public InvestigateSoundGoal(Monster monster) {
        this.monster = monster;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (this.monster.getTarget() != null) {
            return false;
        }
        SoundAlert alert = this.monster.getAttached(MobSoundsReaction.SOUND_TARGET);
        if (alert != null && alert.hazard()) {
            return true;
        }
        if (SoundRules.isCurrentlyNeutral(this.monster)) {
            return false;
        }
        return alert != null || hasActiveHuntMemory();
    }

    @Override
    public void start() {
        this.finished = false;
        this.cameFromRush = false;
        this.cameFromHunt = false;
        this.barrierAction = BarrierAction.NONE;
        this.creeperIgnited = false;
        this.barrierBlockPos = null;
        this.lookTargetPos = null;

        this.currentAlert = this.monster.getAttached(MobSoundsReaction.SOUND_TARGET);
        if (this.currentAlert != null) {
            this.lastUpdateTick = this.currentAlert.timestamp();
            this.huntTargetPos = this.currentAlert.pos();
            this.lookTargetPos = this.currentAlert.actualSoundPos();

            if (this.currentAlert.hazard()) {
                enterFlee(this.currentAlert);
                return;
            }
            if (this.currentAlert.strength() >= LOUD_SOUND_THRESHOLD) {
                enterRush(this.currentAlert);
            } else if (this.currentAlert.strength() <= QUIET_SOUND_THRESHOLD || this.currentAlert.borderline()) {
                enterAlert(this.currentAlert);
            } else {
                enterInvestigate(this.currentAlert);
            }
            return;
        }

        if (!SoundRules.isCurrentlyNeutral(this.monster)) {
            MobMemory memory = this.monster.getAttached(MobSoundsReaction.MOB_MEMORY);
            if (memory != null && memory.getMemoryTicks() > 0 && memory.getLastKnownPos() != null) {
                enterHunt(memory.getLastKnownPos());
                return;
            }
        }
        this.finished = true;
    }

    @Override
    public boolean canContinueToUse() {
        if (this.monster.getTarget() != null) {
            return false;
        }
        if (this.state != State.FLEE && SoundRules.isCurrentlyNeutral(this.monster)) {
            return false;
        }
        return !this.finished;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (this.finished) {
            return;
        }

        handleIncomingAlert();

        switch (this.state) {
            case FLEE -> tickFlee();
            case ALERT -> tickAlert();
            case INVESTIGATE, RUSH, HUNT -> tickMove();
            case SEARCH -> tickSearch();
            case BLOCKED -> tickBlocked();
            case CALM_GLANCE -> this.finished = true;
        }
    }

    @Override
    public void stop() {
        if (this.monster.getTarget() != null && this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onSpottedPlayer(serverLevel, this.monster);
        }
        if (this.monster.isUsingItem() && this.monster.getTarget() == null) {
            this.monster.stopUsingItem();
        }
        if (this.cameFromHunt && this.monster.getTarget() == null) {
            MobMemory memory = this.monster.getAttached(MobSoundsReaction.MOB_MEMORY);
            if (memory != null && memory.getMemoryTicks() <= 0) {
                memory.expireHunt();
            }
        }
        this.monster.removeAttached(MobSoundsReaction.SOUND_TARGET);
        this.monster.removeAttached(MobSoundsReaction.MOB_ALERT_STATE);
        this.monster.getNavigation().stop();
        this.currentAlert = null;
        this.huntTargetPos = null;
        this.lookTargetPos = null;
        this.barrierAction = BarrierAction.NONE;
        this.finished = false;
    }

    private boolean hasActiveHuntMemory() {
        MobMemory memory = this.monster.getAttached(MobSoundsReaction.MOB_MEMORY);
        return memory != null && memory.getMemoryTicks() > 0 && memory.getLastKnownPos() != null;
    }

    private BlockPos getActiveTargetPos() {
        if (this.huntTargetPos != null) {
            return this.huntTargetPos;
        }
        return this.currentAlert != null ? this.currentAlert.pos() : this.monster.blockPosition();
    }

    private BlockPos getActiveLookPos() {
        if (this.lookTargetPos != null) {
            return this.lookTargetPos;
        }
        if (this.currentAlert != null && this.currentAlert.actualSoundPos() != null) {
            return this.currentAlert.actualSoundPos();
        }
        return getActiveTargetPos();
    }

    // --- Обработка новых звуков во время активной реакции ---

    private void handleIncomingAlert() {
        SoundAlert latestAlert = this.monster.getAttached(MobSoundsReaction.SOUND_TARGET);
        if (latestAlert == null || latestAlert.equals(this.currentAlert)) {
            return;
        }

        // Опасный взрыв/молния перебивают любое текущее состояние
        if (latestAlert.hazard()) {
            this.lastUpdateTick = latestAlert.timestamp();
            this.huntTargetPos = latestAlert.pos();
            this.lookTargetPos = latestAlert.actualSoundPos();
            enterFlee(latestAlert);
            return;
        }

        // Пока моб в панике убегает — обычные звуки его не отвлекают
        if (this.state == State.FLEE) {
            if (this.currentAlert != null) {
                this.monster.setAttached(MobSoundsReaction.SOUND_TARGET, this.currentAlert);
            }
            return;
        }

        if (SoundRules.isCurrentlyNeutral(this.monster)) {
            return;
        }

        if (this.state == State.ALERT || this.state == State.HUNT) {
            this.lastUpdateTick = latestAlert.timestamp();
            this.huntTargetPos = latestAlert.pos();
            this.lookTargetPos = latestAlert.actualSoundPos();
            if (latestAlert.strength() >= LOUD_SOUND_THRESHOLD) {
                enterRush(latestAlert);
            } else {
                enterInvestigate(latestAlert);
            }
            return;
        }

        double currentStrength = this.currentAlert != null ? this.currentAlert.strength() : 12.0;
        boolean isStrongerOrEqual = latestAlert.strength() >= currentStrength;
        boolean isCooldownExpired = (latestAlert.timestamp() - this.lastUpdateTick) > OVERRIDE_COOLDOWN_TICKS;

        if (isStrongerOrEqual || isCooldownExpired) {
            this.lastUpdateTick = latestAlert.timestamp();
            this.huntTargetPos = latestAlert.pos();
            this.lookTargetPos = latestAlert.actualSoundPos();
            if (latestAlert.strength() >= LOUD_SOUND_THRESHOLD) {
                enterRush(latestAlert);
            } else {
                enterInvestigate(latestAlert);
            }
        } else if (this.currentAlert != null) {
            this.monster.setAttached(MobSoundsReaction.SOUND_TARGET, this.currentAlert);
        }
    }

    // --- Переходы между состояниями ---

    private void enterFlee(SoundAlert alert) {
        this.state = State.FLEE;
        this.currentAlert = alert;
        this.huntTargetPos = alert.pos();
        this.lookTargetPos = alert.actualSoundPos();
        this.cameFromRush = false;
        this.cameFromHunt = false;
        this.stateTicks = 60 + this.monster.getRandom().nextInt(21); // 3–4 секунды
        this.monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, 2);

        moveAwayFromHazard(Vec3.atCenterOf(alert.actualSoundPos()));
        tryPlayAmbientSound();

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, State.FLEE, alert.actualSoundPos());
        }
    }

    private void enterAlert(SoundAlert alert) {
        this.state = State.ALERT;
        this.currentAlert = alert;
        this.huntTargetPos = alert.pos();
        this.lookTargetPos = alert.actualSoundPos();
        this.stateTicks = ALERT_DURATION_TICKS;
        this.monster.getNavigation().stop();
        this.monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, 1);
        tryPlayAmbientSound();

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, State.ALERT, alert.actualSoundPos());
        }
    }

    private void enterInvestigate(SoundAlert alert) {
        this.state = State.INVESTIGATE;
        this.currentAlert = alert;
        this.huntTargetPos = alert.pos();
        this.lookTargetPos = alert.actualSoundPos();
        this.cameFromRush = false;
        this.cameFromHunt = false;
        this.stateTicks = MAX_TRAVEL_TICKS;
        this.stuckTicks = 0;
        this.lastCheckPos = this.monster.position();
        this.monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, 1);

        BlockPos pos = alert.pos();
        this.monster.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.1);
        tryPlayAmbientSound();

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, State.INVESTIGATE, alert.actualSoundPos());
        }
    }

    private void enterRush(SoundAlert alert) {
        this.state = State.RUSH;
        this.currentAlert = alert;
        this.huntTargetPos = alert.pos();
        this.lookTargetPos = alert.actualSoundPos();
        this.cameFromRush = true;
        this.stateTicks = MAX_TRAVEL_TICKS;
        this.stuckTicks = 0;
        this.lastCheckPos = this.monster.position();
        this.monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, 2);

        BlockPos pos = alert.pos();
        this.monster.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.35);
        tryPlayAmbientSound();
        alertNearbyMonsters(alert);

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, State.RUSH, alert.actualSoundPos());
        }
    }

    private void enterHunt(BlockPos lastKnownPos) {
        this.state = State.HUNT;
        this.currentAlert = null;
        this.lookTargetPos = lastKnownPos;
        this.cameFromHunt = true;
        this.cameFromRush = false;
        this.stateTicks = MAX_TRAVEL_TICKS;
        this.stuckTicks = 0;
        this.lastCheckPos = this.monster.position();
        this.monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, 2);

        BlockPos navPos = lastKnownPos;
        if (!SoundRules.isAquaticMonster(this.monster) && this.monster.level() instanceof ServerLevel serverLevel) {
            boolean inWater = serverLevel.getFluidState(lastKnownPos).is(FluidTags.WATER)
                    || (serverLevel.getBlockState(lastKnownPos).isAir()
                    && serverLevel.getFluidState(lastKnownPos.below()).is(FluidTags.WATER));
            if (inWater) {
                BlockPos shore = SoundEmitter.findNearestShorePos(serverLevel, lastKnownPos, this.monster.position());
                if (shore != null) {
                    navPos = shore;
                }
            }
        }
        this.huntTargetPos = navPos;

        this.monster.getNavigation().moveTo(navPos.getX() + 0.5, navPos.getY(), navPos.getZ() + 0.5, 1.3);
        tryPlayAmbientSound();

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, State.HUNT, lastKnownPos);
        }
    }

    private void enterSearch() {
        this.state = State.SEARCH;
        if (this.cameFromHunt) {
            MobMemory mem = this.monster.getAttached(MobSoundsReaction.MOB_MEMORY);
            int memLeft = mem != null ? mem.getMemoryTicks() : MobMemory.getMaxMemoryTicks();
            this.stateTicks = Math.max(60, memLeft);
        } else {
            this.stateTicks = this.cameFromRush ? SEARCH_RUSH_TICKS : SEARCH_INVESTIGATE_TICKS;
        }

        this.searchSweepTimer = 0;
        this.lookSweepIndex = 0;
        this.monster.getNavigation().stop();
        this.monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, (this.cameFromRush || this.cameFromHunt) ? 2 : 1);
        updateSearchLookTarget();

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, State.SEARCH, getActiveLookPos());
        }
    }

    private void enterBlocked() {
        this.state = State.BLOCKED;
        this.barrierAction = BarrierAction.NONE;
        this.barrierBlockPos = null;
        this.creeperIgnited = false;
        this.monster.getNavigation().stop();
        this.monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, 3);
        tryPlayAmbientSound();

        setupBarrierReaction();

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onStateChange(serverLevel, this.monster, State.BLOCKED, getActiveLookPos());
        }
    }

    // --- Особые реакции за тонкой стеной/дверью ---

    private void setupBarrierReaction() {
        if (!(this.monster.level() instanceof ServerLevel serverLevel)) {
            this.stateTicks = BLOCKED_DEFAULT_TICKS;
            return;
        }

        ModConfig cfg = ModConfig.get();
        MobMemory memory = this.monster.getAttached(MobSoundsReaction.MOB_MEMORY);
        float confidence = memory != null ? memory.getConfidence() : 0.0F;
        BlockPos targetPos = (memory != null && memory.getLastKnownPos() != null)
                ? memory.getLastKnownPos()
                : getActiveTargetPos();

        if (confidence < 75.0F || targetPos == null) {
            this.stateTicks = BLOCKED_DEFAULT_TICKS;
            return;
        }

        Vec3 targetCenter = Vec3.atCenterOf(targetPos);
        double dist = this.monster.getEyePosition().distanceTo(targetCenter);
        if (dist > 6.0) {
            this.stateTicks = BLOCKED_DEFAULT_TICKS;
            return;
        }

        WallScanResult wallScan = scanThinWall(serverLevel, this.monster.getEyePosition(), targetCenter);
        if (wallScan.wallCount < 1 || wallScan.wallCount > 2 || wallScan.firstWallPos == null) {
            this.stateTicks = BLOCKED_DEFAULT_TICKS;
            return;
        }

        this.barrierBlockPos = wallScan.firstWallPos;

        if (this.monster instanceof AbstractSkeleton skeleton && cfg.enableSkeletonAmbush) {
            InteractionHand bowHand = (skeleton.getOffhandItem().getItem() instanceof BowItem
                    && !(skeleton.getMainHandItem().getItem() instanceof BowItem))
                    ? InteractionHand.OFF_HAND
                    : InteractionHand.MAIN_HAND;
            if (skeleton.getItemInHand(bowHand).getItem() instanceof BowItem) {
                skeleton.startUsingItem(bowHand);
                this.barrierAction = BarrierAction.SKELETON_AIM;
                this.stateTicks = BLOCKED_SKELETON_TICKS;
                return;
            }
        } else if (this.monster instanceof Creeper && cfg.enableCreeperWallBreach) {
            if (confidence >= 85.0F) {
                this.barrierAction = BarrierAction.CREEPER_BREACH;
                this.stateTicks = BLOCKED_CREEPER_TICKS;
                this.monster.getNavigation().moveTo(
                        wallScan.firstWallPos.getX() + 0.5,
                        wallScan.firstWallPos.getY(),
                        wallScan.firstWallPos.getZ() + 0.5,
                        1.15
                );
                return;
            }
        } else if (this.monster instanceof Zombie && cfg.enableZombieWallKnock) {
            this.barrierAction = BarrierAction.ZOMBIE_POUND;
            this.stateTicks = BLOCKED_ZOMBIE_TICKS;
            return;
        }

        this.stateTicks = BLOCKED_DEFAULT_TICKS;
    }

    private record WallScanResult(int wallCount, BlockPos firstWallPos) {}

    private static WallScanResult scanThinWall(ServerLevel level, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        double dist = delta.length();
        if (dist < 1e-4) {
            return new WallScanResult(0, null);
        }

        Vec3 dir = delta.scale(1.0 / dist);
        BlockPos startBlock = BlockPos.containing(start);
        BlockPos endBlock = BlockPos.containing(end);
        BlockPos prevBlock = startBlock;
        int walls = 0;
        BlockPos firstWall = null;

        for (double t = 0.5; t < dist; t += 0.5) {
            BlockPos current = BlockPos.containing(start.add(dir.scale(t)));
            if (current.equals(startBlock) || current.equals(endBlock) || current.equals(prevBlock)) {
                continue;
            }
            prevBlock = current;

            if (!level.hasChunk(current.getX() >> 4, current.getZ() >> 4)) {
                break;
            }
            BlockState state = level.getBlockState(current);
            if (SoundRules.getWallAbsorption(state) > 0.0) {
                walls++;
                if (firstWall == null) {
                    firstWall = current;
                }
                if (walls > 2) {
                    return new WallScanResult(walls, firstWall);
                }
            }
        }
        return new WallScanResult(walls, firstWall);
    }

    // --- Тики состояний ---

    private void tickFlee() {
        if (this.monster.getNavigation().isDone() && this.stateTicks > 15 && this.currentAlert != null) {
            moveAwayFromHazard(Vec3.atCenterOf(this.currentAlert.actualSoundPos()));
        }
        this.stateTicks--;
        if (this.stateTicks <= 0) {
            this.finished = true;
        }
    }

    private void moveAwayFromHazard(Vec3 hazardVec) {
        Vec3 fleePos = DefaultRandomPos.getPosAway(this.monster, 12, 5, hazardVec);
        if (fleePos == null) {
            Vec3 away = this.monster.position().subtract(hazardVec);
            double horizLen = Math.hypot(away.x, away.z);
            if (horizLen > 1e-4) {
                fleePos = new Vec3(
                        this.monster.getX() + (away.x / horizLen) * 8.0,
                        this.monster.getY(),
                        this.monster.getZ() + (away.z / horizLen) * 8.0
                );
            }
        }
        if (fleePos != null) {
            this.monster.getNavigation().moveTo(fleePos.x, fleePos.y, fleePos.z, 1.4);
        }
    }

    private void tickAlert() {
        BlockPos pos = getActiveLookPos();
        this.monster.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        this.stateTicks--;
        if (this.stateTicks <= 0) {
            this.finished = true;
        }
    }

    private void tickMove() {
        this.stateTicks--;

        BlockPos pos = getActiveTargetPos();
        double distSqr = this.monster.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);

        if (distSqr <= 6.25) {
            enterSearch();
            return;
        }

        if (this.stateTicks % 5 == 0) {
            Vec3 currentPos = this.monster.position();
            if (currentPos.distanceToSqr(this.lastCheckPos) < 0.0225) {
                this.stuckTicks += 5;
            } else {
                this.stuckTicks = 0;
            }
            this.lastCheckPos = currentPos;
        }

        boolean pathEndedFarAway = (MAX_TRAVEL_TICKS - this.stateTicks) > 5 && this.monster.getNavigation().isDone();
        if (pathEndedFarAway || this.stuckTicks >= STUCK_THRESHOLD_TICKS || this.stateTicks <= 0) {
            enterBlocked();
        }
    }

    private void tickSearch() {
        int sweepInterval = this.cameFromHunt ? 14 : HEAD_SWEEP_INTERVAL;
        if (this.searchSweepTimer % sweepInterval == 0) {
            updateSearchLookTarget();
            this.lookSweepIndex++;
        }
        this.searchSweepTimer++;

        this.monster.getLookControl().setLookAt(this.lookTargetX, this.lookTargetY, this.lookTargetZ);

        if (this.cameFromHunt && (this.searchSweepTimer % 35 == 1)) {
            BlockPos origin = getActiveTargetPos();
            double angle = this.monster.getRandom().nextDouble() * Math.PI * 2.0;
            double radius = 3.5 + this.monster.getRandom().nextDouble() * 2.5;
            double rx = origin.getX() + 0.5 + Math.cos(angle) * radius;
            double rz = origin.getZ() + 0.5 + Math.sin(angle) * radius;
            this.monster.getNavigation().moveTo(rx, origin.getY(), rz, 1.15);
        } else if (this.cameFromRush && (this.stateTicks == 70 || this.stateTicks == 35)) {
            BlockPos origin = getActiveTargetPos();
            double rx = origin.getX() + 0.5 + (this.monster.getRandom().nextDouble() * 6.0 - 3.0);
            double rz = origin.getZ() + 0.5 + (this.monster.getRandom().nextDouble() * 6.0 - 3.0);
            this.monster.getNavigation().moveTo(rx, origin.getY(), rz, 1.05);
        }

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            SoundDebug.onSearchTick(serverLevel, this.monster, this.stateTicks);
        }

        if (this.cameFromHunt) {
            MobMemory mem = this.monster.getAttached(MobSoundsReaction.MOB_MEMORY);
            if (mem == null || mem.getMemoryTicks() <= 0) {
                if (mem != null) {
                    mem.expireHunt();
                }
                this.finished = true;
                return;
            }
        }

        this.stateTicks--;
        if (this.stateTicks <= 0) {
            if (this.cameFromHunt) {
                MobMemory mem = this.monster.getAttached(MobSoundsReaction.MOB_MEMORY);
                if (mem != null) {
                    mem.expireHunt();
                }
            }
            this.finished = true;
        }
    }

    private void tickBlocked() {
        BlockPos lookPos = this.barrierBlockPos != null ? this.barrierBlockPos : getActiveLookPos();
        this.monster.getLookControl().setLookAt(lookPos.getX() + 0.5, lookPos.getY() + 0.5, lookPos.getZ() + 0.5);

        if (this.monster.level() instanceof ServerLevel serverLevel) {
            switch (this.barrierAction) {
                case CREEPER_BREACH -> {
                    if (!this.creeperIgnited && this.monster instanceof Creeper creeper) {
                        double wallDistSqr = this.monster.distanceToSqr(
                                lookPos.getX() + 0.5, lookPos.getY(), lookPos.getZ() + 0.5
                        );
                        if (wallDistSqr <= 4.5 || this.stateTicks <= 20) {
                            this.creeperIgnited = true;
                            this.monster.getNavigation().stop();
                            creeper.ignite();
                        }
                    }
                }
                case ZOMBIE_POUND -> {
                    if (this.stateTicks % 30 == 0) {
                        this.monster.swingForAttack(InteractionHand.MAIN_HAND);
                        BlockState wallState = serverLevel.getBlockState(lookPos);
                        var sound = (wallState.is(BlockTags.WOODEN_DOORS)
                                || wallState.is(BlockTags.PLANKS)
                                || wallState.is(BlockTags.LOGS))
                                ? SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR
                                : SoundEvents.ZOMBIE_ATTACK_IRON_DOOR;
                        serverLevel.playSound(
                                null,
                                lookPos,
                                sound,
                                SoundSource.HOSTILE,
                                0.8F,
                                0.85F + this.monster.getRandom().nextFloat() * 0.2F
                        );
                        boostNeighborConfidence(serverLevel, lookPos);
                    }
                }
                case SKELETON_AIM, NONE -> {
                    // Скелет держит натянутый лук нацеленным на преграду
                }
            }
        }

        this.stateTicks--;
        if (this.stateTicks <= 0) {
            if (this.monster.isUsingItem()) {
                this.monster.stopUsingItem();
            }
            this.finished = true;
        }
    }

    // --- Вспомогательные методы ---

    private void updateSearchLookTarget() {
        BlockPos pos = getActiveLookPos();
        double dx = (pos.getX() + 0.5) - this.monster.getX();
        double dz = (pos.getZ() + 0.5) - this.monster.getZ();
        double baseYawRad = (dx * dx + dz * dz) > 1e-4
                ? Math.atan2(-dx, dz)
                : Math.toRadians(this.monster.getYHeadRot());

        double sweepAngle = this.cameFromHunt
                ? ((this.lookSweepIndex % 4) * 70.0 - 105.0)
                : ((this.lookSweepIndex % 2 == 0) ? 45.0 : -45.0);
        double targetYaw = baseYawRad + Math.toRadians(sweepAngle);

        this.lookTargetX = this.monster.getX() - Math.sin(targetYaw) * 5.0;
        this.lookTargetY = this.monster.getEyeY();
        this.lookTargetZ = this.monster.getZ() + Math.cos(targetYaw) * 5.0;
    }

    private void tryPlayAmbientSound() {
        if (!ModConfig.get().enableMobAmbientReaction) {
            return;
        }
        long gameTime = this.monster.level().getGameTime();
        if ((gameTime - this.lastAmbientSoundTick) >= AMBIENT_COOLDOWN_TICKS) {
            this.lastAmbientSoundTick = gameTime;
            this.monster.playAmbientSound();
        }
    }

    private void alertNearbyMonsters(SoundAlert alert) {
        if (!(this.monster.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        long gameTime = serverLevel.getGameTime();
        AABB box = this.monster.getBoundingBox().inflate(NEIGHBOR_ALERT_RADIUS);
        List<Monster> neighbors = serverLevel.getEntitiesOfClass(Monster.class, box);

        SoundAlert neighborAlert = new SoundAlert(alert.pos(), alert.actualSoundPos(), QUIET_SOUND_THRESHOLD, gameTime, true, false);
        for (Monster neighbor : neighbors) {
            if (neighbor == this.monster || neighbor.getTarget() != null || SoundRules.isCurrentlyNeutral(neighbor)) {
                continue;
            }
            if (neighbor.getAttached(MobSoundsReaction.SOUND_TARGET) != null) {
                continue;
            }
            neighbor.setAttached(MobSoundsReaction.SOUND_TARGET, neighborAlert);
        }
    }

    private void boostNeighborConfidence(ServerLevel level, BlockPos targetPos) {
        long gameTime = level.getGameTime();
        AABB box = this.monster.getBoundingBox().inflate(6.0);
        List<Monster> neighbors = level.getEntitiesOfClass(Monster.class, box);

        for (Monster neighbor : neighbors) {
            if (neighbor == this.monster || neighbor.getTarget() != null || SoundRules.isCurrentlyNeutral(neighbor)) {
                continue;
            }
            MobMemory mem = neighbor.getAttached(MobSoundsReaction.MOB_MEMORY);
            if (mem == null) {
                neighbor.setAttached(MobSoundsReaction.MOB_MEMORY, new MobMemory(30.0F, targetPos, 120, gameTime));
            } else {
                mem.addSoundConfidence(20.0F, targetPos, gameTime, true);
            }
            if (neighbor.getAttached(MobSoundsReaction.SOUND_TARGET) == null) {
                neighbor.setAttached(MobSoundsReaction.SOUND_TARGET, new SoundAlert(targetPos, targetPos, 12.0, gameTime, false, false));
            }
        }
    }
}