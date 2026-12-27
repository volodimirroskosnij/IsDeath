package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.phys.Vec3;

/**
 * Calm local aerial drifting goal for idle tamed {@link PufikBeeModule} when not staying,
 * following, or ridden, strictly avoiding fluids.
 */
public final class PufikBeeWanderGoal extends Goal {

    private final Bee bee;

    public PufikBeeWanderGoal(Bee bee) {
        this.bee = bee;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return PufikBeeModule.isTamed(this.bee)
                && !PufikBeeModule.isStaying(this.bee)
                && !this.bee.isVehicle()
                && this.bee.getNavigation().isDone()
                && this.bee.getRandom().nextInt(30) == 0;
    }

    @Override
    public boolean canContinueToUse() {
        return PufikBeeModule.isTamed(this.bee)
                && !PufikBeeModule.isStaying(this.bee)
                && !this.bee.isVehicle()
                && this.bee.getNavigation().isInProgress();
    }

    @Override
    public void start() {
        Vec3 pos = BeeModule.findDryHoverPos(this.bee, 6, 3);
        if (pos != null) {
            this.bee.getNavigation().moveTo(
                    this.bee.getNavigation().createPath(BlockPos.containing(pos), 1),
                    0.55 * PufikBeeModule.getChestSpeedMultiplier(this.bee)
            );
        }
    }
}
