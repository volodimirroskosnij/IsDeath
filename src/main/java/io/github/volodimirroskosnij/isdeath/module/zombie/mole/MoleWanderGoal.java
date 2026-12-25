package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;

/**
 * Wander goal that walks freely across water, lava, and powder snow while yielding completely
 * when pursuing an ore vein or holding steady beneath an overhead target.
 */
final class MoleWanderGoal extends RandomStrollGoal {

    MoleWanderGoal(PathfinderMob mob, double speedModifier) {
        super(mob, speedModifier);
    }

    @Override
    public boolean canUse() {
        return !MoleMiningController.isSuppressingWander(this.mob) && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return !MoleMiningController.isSuppressingWander(this.mob) && super.canContinueToUse();
    }
}
