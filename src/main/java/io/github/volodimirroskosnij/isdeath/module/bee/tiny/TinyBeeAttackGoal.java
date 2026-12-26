package io.github.volodimirroskosnij.isdeath.module.bee.tiny;

import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import java.util.EnumSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Bee;

/**
 * Relentless fast aerial pursuit and repeated sting attack goal for {@link TinyBeeModule},
 * strictly avoiding fluids and respecting hive leash bounds.
 */
public final class TinyBeeAttackGoal extends Goal {

    private static final double MIN_ATTACK_REACH_SQR = 2.25;
    private static final double DIRECT_SWOOP_DIST_SQR = 25.0;
    private static final int ATTACK_COOLDOWN_TICKS = 12;

    private final Bee bee;
    private final double speedModifier;
    private int attackCooldown;
    private int repathTicks;

    public TinyBeeAttackGoal(Bee bee, double speedModifier) {
        this.bee = bee;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = this.bee.getTarget();
        return target != null && TinyBeeController.isValidAttackTarget(this.bee, target);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = this.bee.getTarget();
        return target != null && TinyBeeController.isValidAttackTarget(this.bee, target);
    }

    @Override
    public void start() {
        this.attackCooldown = 0;
        this.repathTicks = 0;
        this.bee.setAggressive(true);
    }

    @Override
    public void stop() {
        this.bee.setAggressive(false);
        this.bee.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = this.bee.getTarget();
        if (target == null || !TinyBeeController.isValidAttackTarget(this.bee, target)) {
            this.bee.setTarget(null);
            return;
        }
        this.attackCooldown = Math.max(0, this.attackCooldown - 1);

        double aimY = target.getY() + target.getBbHeight() * 0.6;
        if (BeeModule.isPositionNearFluid(this.bee.level(), target.getX(), aimY, target.getZ())) {
            this.bee.setTarget(null);
            return;
        }
        this.bee.getLookControl().setLookAt(target.getX(), aimY, target.getZ(), 45.0f, 45.0f);

        double distSqr = this.bee.distanceToSqr(target.getX(), aimY, target.getZ());
        if (distSqr <= DIRECT_SWOOP_DIST_SQR) {
            this.bee.getNavigation().stop();
            this.bee.getMoveControl().setWantedPosition(target.getX(), aimY, target.getZ(), this.speedModifier);
        } else if (--this.repathTicks <= 0) {
            this.repathTicks = 14;
            if (!this.bee.getNavigation().moveTo(target, this.speedModifier)) {
                this.bee.getMoveControl().setWantedPosition(target.getX(), aimY, target.getZ(), this.speedModifier);
            }
        }

        double reachSqr = Math.max(
                MIN_ATTACK_REACH_SQR,
                Math.pow(this.bee.getBbWidth() * 2.0 + target.getBbWidth() * 0.75, 2)
        );
        if (distSqr <= reachSqr && this.attackCooldown <= 0) {
            this.attackCooldown = ATTACK_COOLDOWN_TICKS;
            this.bee.swing(InteractionHand.MAIN_HAND);
            this.bee.doHurtTarget(target);
        }
    }
}
