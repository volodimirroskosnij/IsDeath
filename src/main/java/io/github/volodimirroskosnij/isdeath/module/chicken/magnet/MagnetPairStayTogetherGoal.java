package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Chicken;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps an untamed (wild) Red + Blue {@link MagnetChickenModule} pair naturally drawn close
 * to each other so the two halves of the magnet do not drift apart in the wild.
 */
public final class MagnetPairStayTogetherGoal extends Goal {

    private static final double MOVE_SPEED = 1.2;
    private static final double MAX_PULL_DISTANCE = 24.0;

    private final Chicken chicken;
    @Nullable
    private Chicken partner;
    private int recalcTicks;

    public MagnetPairStayTogetherGoal(Chicken chicken) {
        this.chicken = chicken;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (MagnetChickenModule.isTamed(this.chicken)
                || !(this.chicken.level() instanceof ServerLevel level)) {
            return false;
        }
        Chicken found = findWildPartner(level);
        if (found == null) {
            return false;
        }
        double distSqr = this.chicken.distanceToSqr(found);
        double minStartSqr = MagnetChickenMath.WILD_PAIR_TETHER_START_DIST
                * MagnetChickenMath.WILD_PAIR_TETHER_START_DIST;
        double maxPullSqr = MAX_PULL_DISTANCE * MAX_PULL_DISTANCE;
        if (distSqr <= minStartSqr || distSqr > maxPullSqr) {
            return false;
        }
        this.partner = found;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (MagnetChickenModule.isTamed(this.chicken)
                || this.partner == null
                || !this.partner.isAlive()
                || this.partner.isRemoved()
                || MagnetChickenModule.isTamed(this.partner)
                || this.partner.level() != this.chicken.level()) {
            return false;
        }
        double distSqr = this.chicken.distanceToSqr(this.partner);
        double stopSqr = MagnetChickenMath.WILD_PAIR_TETHER_STOP_DIST
                * MagnetChickenMath.WILD_PAIR_TETHER_STOP_DIST;
        return distSqr > stopSqr && distSqr <= MAX_PULL_DISTANCE * MAX_PULL_DISTANCE;
    }

    @Override
    public void start() {
        this.recalcTicks = 0;
    }

    @Override
    public void stop() {
        this.partner = null;
        this.chicken.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (this.partner == null) {
            return;
        }
        this.chicken.getLookControl().setLookAt(this.partner, 20.0f, 20.0f);
        if (--this.recalcTicks <= 0) {
            this.recalcTicks = 10;
            this.chicken.getNavigation().moveTo(this.partner, MOVE_SPEED);
        }
    }

    @Nullable
    private Chicken findWildPartner(ServerLevel level) {
        UUID pairId = MagnetChickenController.getPairId(this.chicken);
        if (pairId == null) {
            return null;
        }
        MagnetPairWorldState.PairRecord rec = MagnetPairWorldState.get(level).getPair(pairId);
        if (rec == null || rec.dead) {
            return null;
        }
        MagnetPole myPole = MagnetChickenModule.getPole(this.chicken);
        MagnetPairWorldState.PoleEntry partnerEntry = rec.getPartner(myPole);
        if (partnerEntry == null || partnerEntry.tamed || partnerEntry.onHead
                || !level.dimension().equals(partnerEntry.dimension)) {
            return null;
        }
        Entity entity = level.getEntity(partnerEntry.chickenUuid);
        return entity instanceof Chicken other && other.isAlive() && !MagnetChickenModule.isTamed(other)
                ? other
                : null;
    }
}
