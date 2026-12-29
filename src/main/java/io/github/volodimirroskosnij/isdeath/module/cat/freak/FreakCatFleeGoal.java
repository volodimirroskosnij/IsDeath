package io.github.volodimirroskosnij.isdeath.module.cat.freak;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Skittish flee AI for disguised {@link FreakCatModule}: flees from mid-range living entities
 * ({@value FreakCatMath#FLEE_STOP_RANGE}..{@value FreakCatMath#FLEE_MAX_RANGE} blocks) while disguised,
 * then stops fleeing and freezes once a victim closes into ambush range so the cutscene reliably triggers.
 */
public final class FreakCatFleeGoal extends Goal {

    private static final double FLEE_SPEED_MODIFIER = 0.90;
    private static final int SCAN_POLL_INTERVAL = 2;
    private static final int REPATH_INTERVAL_TICKS = 10;

    private final Cat cat;
    @Nullable
    private LivingEntity threat;
    private int scanCooldown;
    private int repathCooldown;

    public FreakCatFleeGoal(Cat cat) {
        this.cat = cat;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (FreakCatModule.isInCutscene(this.cat) || !(this.cat.level() instanceof ServerLevel level)) {
            return false;
        }
        if (this.scanCooldown > 0) {
            this.scanCooldown--;
            return false;
        }
        this.scanCooldown = SCAN_POLL_INTERVAL;
        this.threat = findNearestThreat(level);
        return this.threat != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (FreakCatModule.isInCutscene(this.cat) || this.threat == null || !this.threat.isAlive()) {
            return false;
        }
        double distSqr = this.cat.distanceToSqr(this.threat);
        double minSqr = FreakCatMath.FLEE_STOP_RANGE * FreakCatMath.FLEE_STOP_RANGE;
        double maxSqr = FreakCatMath.FLEE_MAX_RANGE * FreakCatMath.FLEE_MAX_RANGE;
        return distSqr > minSqr && distSqr <= maxSqr;
    }

    @Override
    public void start() {
        this.repathCooldown = 0;
        steerAwayFromThreat();
    }

    @Override
    public void stop() {
        this.threat = null;
        this.cat.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (FreakCatModule.isInCutscene(this.cat) || this.threat == null) {
            stop();
            return;
        }
        double minSqr = FreakCatMath.FLEE_STOP_RANGE * FreakCatMath.FLEE_STOP_RANGE;
        if (this.cat.distanceToSqr(this.threat) <= minSqr) {
            this.cat.getLookControl().setLookAt(this.threat, 40.0f, 40.0f);
            stop();
            return;
        }
        if (--this.repathCooldown <= 0 || this.cat.getNavigation().isDone()) {
            this.repathCooldown = REPATH_INTERVAL_TICKS;
            steerAwayFromThreat();
        }
    }

    private void steerAwayFromThreat() {
        if (this.threat == null) {
            return;
        }
        double currentDistSqr = this.threat.distanceToSqr(this.cat);
        for (int attempt = 0; attempt < 3; attempt++) {
            Vec3 away = DefaultRandomPos.getPosAway(this.cat, 10, 4, this.threat.position());
            if (away != null && this.threat.distanceToSqr(away) > currentDistSqr) {
                if (this.cat.getNavigation().moveTo(away.x, away.y, away.z, FLEE_SPEED_MODIFIER)) {
                    return;
                }
            }
        }
        double dx = this.cat.getX() - this.threat.getX();
        double dz = this.cat.getZ() - this.threat.getZ();
        double len = Math.hypot(dx, dz);
        if (len > 1.0e-4) {
            double targetX = this.cat.getX() + (dx / len) * 6.0;
            double targetZ = this.cat.getZ() + (dz / len) * 6.0;
            this.cat.getNavigation().moveTo(targetX, this.cat.getY(), targetZ, FLEE_SPEED_MODIFIER);
        }
    }

    @Nullable
    private LivingEntity findNearestThreat(ServerLevel level) {
        double maxSqr = FreakCatMath.FLEE_MAX_RANGE * FreakCatMath.FLEE_MAX_RANGE;
        AABB box = this.cat.getBoundingBox().inflate(FreakCatMath.FLEE_MAX_RANGE, 4.0, FreakCatMath.FLEE_MAX_RANGE);
        List<LivingEntity> nearby = level.getEntitiesOfClass(
                LivingEntity.class,
                box,
                e -> FreakCatController.isValidVictim(this.cat, e) && e.distanceToSqr(this.cat) <= maxSqr
        );
        LivingEntity best = null;
        double bestDistSqr = maxSqr;
        for (LivingEntity candidate : nearby) {
            double distSqr = candidate.distanceToSqr(this.cat);
            if (distSqr < bestDistSqr) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        double minSqr = FreakCatMath.FLEE_STOP_RANGE * FreakCatMath.FLEE_STOP_RANGE;
        if (best != null && bestDistSqr <= minSqr) {
            return null;
        }
        return best;
    }
}
