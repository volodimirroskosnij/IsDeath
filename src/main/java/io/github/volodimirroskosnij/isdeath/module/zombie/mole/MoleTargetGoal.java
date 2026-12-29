package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Optimized 96-block wallhack target acquisition for Mole zombies:
 * strictly prioritizes Players over non-player targets and switches within 20 ticks
 * whenever a closer enemy approaches by at least {@value #RETARGET_ADVANTAGE_BLOCKS} blocks.
 */
public final class MoleTargetGoal extends TargetGoal {

    public static final double TARGET_RANGE = 96.0;
    public static final double TARGET_RANGE_SQR = TARGET_RANGE * TARGET_RANGE;
    public static final int PLAYER_SCAN_INTERVAL_TICKS = 15;
    public static final int MOB_RETARGET_INTERVAL_TICKS = 20;
    public static final int MOB_SCAN_INTERVAL_TICKS = 35;
    public static final double RETARGET_ADVANTAGE_BLOCKS = 2.0;

    private static final TargetingConditions WALLHACK_CONDITIONS = TargetingConditions.forCombat()
            .range(TARGET_RANGE)
            .ignoreLineOfSight();

    private static final Map<ServerLevel, ArrayList<Mob>> TRACKED_TARGETS_BY_LEVEL = new WeakHashMap<>();
    private static volatile int totalTrackedTargets;

    @Nullable
    private LivingEntity pendingTarget;

    public MoleTargetGoal(Mob mob) {
        super(mob, false);
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    public static boolean isScanDue(long currentTick, long nextDueTick) {
        return nextDueTick < 0L || currentTick >= nextDueTick;
    }

    public static <T> T selectTargetWithPlayerPriority(@Nullable T nearestPlayer, @Nullable T nearestNonPlayer) {
        return nearestPlayer != null ? nearestPlayer : nearestNonPlayer;
    }

    /**
     * Returns {@code true} when {@code newDistSqr} is closer than {@code currentDistSqr}
     * by at least {@code minBlockAdvantage} true Euclidean blocks.
     */
    public static boolean isStrictlyCloserByBlocks(
            double newDistSqr,
            double currentDistSqr,
            double minBlockAdvantage
    ) {
        if (currentDistSqr <= 0.0 || newDistSqr >= currentDistSqr) {
            return false;
        }
        double threshold = Math.sqrt(Math.max(0.0, newDistSqr)) + minBlockAdvantage;
        return threshold * threshold <= currentDistSqr;
    }

    public static boolean isTrackableNonPlayerTarget(@Nullable Entity entity) {
        return entity instanceof AbstractVillager
                || entity instanceof IronGolem
                || entity instanceof Turtle;
    }

    public static synchronized void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            ArrayList<Mob> removed = TRACKED_TARGETS_BY_LEVEL.remove(level);
            if (removed != null) {
                totalTrackedTargets = Math.max(0, totalTrackedTargets - removed.size());
                removed.clear();
            }
        }
        if (TRACKED_TARGETS_BY_LEVEL.isEmpty()) {
            totalTrackedTargets = 0;
        }
    }

    public static synchronized void trackNonPlayerTarget(ServerLevel level, Mob mob) {
        ArrayList<Mob> list = TRACKED_TARGETS_BY_LEVEL.computeIfAbsent(level, ignored -> new ArrayList<>(4));
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) == mob) {
                return;
            }
        }
        list.add(mob);
        totalTrackedTargets++;
    }

    public static synchronized void untrackNonPlayerTarget(ServerLevel level, Mob mob) {
        ArrayList<Mob> list = TRACKED_TARGETS_BY_LEVEL.get(level);
        if (list == null) {
            return;
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) == mob) {
                swapRemove(list, i);
                totalTrackedTargets = Math.max(0, totalTrackedTargets - 1);
                break;
            }
        }
        if (list.isEmpty()) {
            TRACKED_TARGETS_BY_LEVEL.remove(level);
        }
    }

    public static boolean isNonPlayerZombieTarget(LivingEntity entity) {
        if (entity instanceof AbstractVillager || entity instanceof IronGolem) {
            return true;
        }
        return entity instanceof Turtle turtle && Turtle.BABY_ON_LAND_SELECTOR.test(turtle);
    }

    @Nullable
    public static Player findNearestPlayer(Mob mob) {
        Player best = null;
        double bestDistSqr = TARGET_RANGE_SQR;
        for (Player candidate : mob.level().players()) {
            double distSqr = mob.distanceToSqr(candidate);
            if (distSqr <= bestDistSqr && WALLHACK_CONDITIONS.test(mob, candidate)) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        return best;
    }

    @Nullable
    public static LivingEntity findNearestNonPlayerTarget(Mob mob) {
        if (mob.level() instanceof ServerLevel serverLevel) {
            return findNearestTrackedNonPlayerTarget(serverLevel, mob);
        }
        AABB searchArea = mob.getBoundingBox().inflate(TARGET_RANGE, TARGET_RANGE, TARGET_RANGE);
        LivingEntity best = null;
        double bestDistSqr = TARGET_RANGE_SQR;
        for (Mob candidate : mob.level().getEntitiesOfClass(
                Mob.class,
                searchArea,
                MoleTargetGoal::isNonPlayerZombieTarget
        )) {
            double distSqr = mob.distanceToSqr(candidate);
            if (distSqr <= bestDistSqr && WALLHACK_CONDITIONS.test(mob, candidate)) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        return best;
    }

    @Nullable
    private static LivingEntity findNearestTrackedNonPlayerTarget(ServerLevel level, Mob mob) {
        if (totalTrackedTargets == 0) {
            return null;
        }
        return findNearestTrackedNonPlayerTargetLocked(level, mob);
    }

    @Nullable
    private static synchronized LivingEntity findNearestTrackedNonPlayerTargetLocked(ServerLevel level, Mob mob) {
        ArrayList<Mob> list = TRACKED_TARGETS_BY_LEVEL.get(level);
        if (list == null || list.isEmpty()) {
            return null;
        }
        LivingEntity best = null;
        double bestDistSqr = TARGET_RANGE_SQR;
        for (int i = list.size() - 1; i >= 0; i--) {
            Mob candidate = list.get(i);
            if (candidate.isRemoved() || !candidate.isAlive() || candidate.level() != level) {
                swapRemove(list, i);
                totalTrackedTargets = Math.max(0, totalTrackedTargets - 1);
                continue;
            }
            if (!isNonPlayerZombieTarget(candidate)) {
                continue;
            }
            double distSqr = mob.distanceToSqr(candidate);
            if (distSqr <= bestDistSqr && WALLHACK_CONDITIONS.test(mob, candidate)) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        if (list.isEmpty()) {
            TRACKED_TARGETS_BY_LEVEL.remove(level);
        }
        return best;
    }

    private static void swapRemove(ArrayList<Mob> list, int index) {
        int last = list.size() - 1;
        if (index != last) {
            list.set(index, list.get(last));
        }
        list.remove(last);
    }

    @Nullable
    public static LivingEntity findBetterTarget(Mob mob, @Nullable LivingEntity currentTarget) {
        if (currentTarget == null || !currentTarget.isAlive()) {
            Player player = findNearestPlayer(mob);
            return player != null ? player : findNearestNonPlayerTarget(mob);
        }

        double currentDistSqr = mob.distanceToSqr(currentTarget);
        Player nearestPlayer = findNearestPlayer(mob);
        if (nearestPlayer != null) {
            if (!(currentTarget instanceof Player)) {
                return nearestPlayer;
            }
            if (nearestPlayer != currentTarget
                    && isStrictlyCloserByBlocks(mob.distanceToSqr(nearestPlayer), currentDistSqr, RETARGET_ADVANTAGE_BLOCKS)) {
                return nearestPlayer;
            }
            return null;
        }

        if (!(currentTarget instanceof Player)) {
            LivingEntity nearestMob = findNearestNonPlayerTarget(mob);
            if (nearestMob != null
                    && nearestMob != currentTarget
                    && isStrictlyCloserByBlocks(mob.distanceToSqr(nearestMob), currentDistSqr, RETARGET_ADVANTAGE_BLOCKS)) {
                return nearestMob;
            }
        }
        return null;
    }

    @Override
    protected double getFollowDistance() {
        return Math.max(TARGET_RANGE, super.getFollowDistance());
    }

    @Override
    public boolean canUse() {
        MoleRuntimeState runtime = MoleMiningController.getOrCreateState(this.mob);
        long tick = this.mob.tickCount;
        boolean scanPlayer = isScanDue(tick, runtime.nextPlayerScanTick);
        boolean scanMob = isScanDue(tick, runtime.nextMobScanTick);
        if (!scanPlayer && !scanMob) {
            return false;
        }
        if (scanPlayer) {
            runtime.nextPlayerScanTick = tick + PLAYER_SCAN_INTERVAL_TICKS;
        }
        if (scanMob) {
            runtime.nextMobScanTick = tick + MOB_SCAN_INTERVAL_TICKS;
        }

        Player nearestPlayer = scanPlayer ? findNearestPlayer(this.mob) : null;
        LivingEntity nearestNonPlayer = (nearestPlayer == null && scanMob)
                ? findNearestNonPlayerTarget(this.mob)
                : null;
        LivingEntity chosen = selectTargetWithPlayerPriority(nearestPlayer, nearestNonPlayer);
        if (chosen == null) {
            return false;
        }
        this.pendingTarget = chosen;
        return true;
    }

    @Override
    public void start() {
        this.mob.setTarget(this.pendingTarget);
        this.targetMob = this.pendingTarget;
        this.pendingTarget = null;
        super.start();
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity current = this.mob.getTarget();
        if (current == null) {
            current = this.targetMob;
        }
        MoleRuntimeState runtime = MoleMiningController.getOrCreateState(this.mob);
        long tick = this.mob.tickCount;
        if (current == null || !current.isAlive() || !this.mob.canAttack(current)) {
            LivingEntity replacement = findNearestPlayer(this.mob);
            if (replacement == null && isScanDue(tick, runtime.nextMobScanTick)) {
                runtime.nextMobScanTick = tick + MOB_SCAN_INTERVAL_TICKS;
                replacement = findNearestNonPlayerTarget(this.mob);
            }
            if (replacement != null) {
                this.mob.setTarget(replacement);
                this.targetMob = replacement;
                return true;
            }
            return false;
        }
        if (!super.canContinueToUse()) {
            return false;
        }
        if (isScanDue(tick, runtime.nextPlayerScanTick)) {
            runtime.nextPlayerScanTick = tick + PLAYER_SCAN_INTERVAL_TICKS;
            Player nearestPlayer = findNearestPlayer(this.mob);
            if (nearestPlayer != null) {
                if (!(current instanceof Player)) {
                    this.mob.setTarget(nearestPlayer);
                    this.targetMob = nearestPlayer;
                    return true;
                }
                if (nearestPlayer != current
                        && isStrictlyCloserByBlocks(
                                this.mob.distanceToSqr(nearestPlayer),
                                this.mob.distanceToSqr(current),
                                RETARGET_ADVANTAGE_BLOCKS)) {
                    this.mob.setTarget(nearestPlayer);
                    this.targetMob = nearestPlayer;
                    return true;
                }
            }
        }

        if (!(current instanceof Player) && isScanDue(tick, runtime.nextMobRetargetTick)) {
            runtime.nextMobRetargetTick = tick + MOB_RETARGET_INTERVAL_TICKS;
            LivingEntity nearestMob = findNearestNonPlayerTarget(this.mob);
            if (nearestMob != null
                    && nearestMob != current
                    && isStrictlyCloserByBlocks(
                            this.mob.distanceToSqr(nearestMob),
                            this.mob.distanceToSqr(current),
                            RETARGET_ADVANTAGE_BLOCKS)) {
                this.mob.setTarget(nearestMob);
                this.targetMob = nearestMob;
            }
        }
        return true;
    }
}
