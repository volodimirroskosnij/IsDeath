package io.github.volodimirroskosnij.isdeath.module.llama.surprise;

import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.horse.Llama;

/**
 * Chaotic alchemist spit attack goal for {@link SurpriseLlamaModule} ("Нежданчик"):
 * puffs cheeks during a short charge animation, then fires random-potion spit projectiles.
 */
public final class SurpriseLlamaAttackGoal extends Goal {

    private static final double FIRE_RANGE = 22.0;
    private static final double CHASE_SPEED = 1.05;
    private static final int MAX_UNSEEN_TICKS = 300;

    private final Llama llama;
    private int cooldownTicks;
    private int chargeTicks;
    private int repathTicks;
    private int unseenTicks;
    private int losCheckTicks;
    private boolean cachedCanSee;
    private int cachedTargetId = -1;

    public SurpriseLlamaAttackGoal(Llama llama) {
        this.llama = llama;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return LlamaModule.isValidRetaliationTarget(this.llama, this.llama.getTarget());
    }

    @Override
    public boolean canContinueToUse() {
        return LlamaModule.isValidRetaliationTarget(this.llama, this.llama.getTarget());
    }

    @Override
    public void start() {
        this.cooldownTicks = 4;
        this.chargeTicks = 0;
        this.repathTicks = 0;
        this.unseenTicks = 0;
        this.losCheckTicks = 0;
        this.cachedCanSee = false;
        this.cachedTargetId = -1;
        this.llama.setAggressive(true);
    }

    @Override
    public void stop() {
        this.cooldownTicks = 0;
        this.chargeTicks = 0;
        this.unseenTicks = 0;
        this.llama.setAggressive(false);
        this.llama.getNavigation().stop();
        SurpriseLlamaController.setChargingSpit(this.llama, false);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = this.llama.getTarget();
        if (!LlamaModule.isValidRetaliationTarget(this.llama, target)
                || !(this.llama.level() instanceof ServerLevel level)) {
            this.llama.setTarget(null);
            stop();
            return;
        }

        double distSqr = this.llama.distanceToSqr(target);
        if (this.cachedTargetId != target.getId() || --this.losCheckTicks <= 0) {
            this.cachedTargetId = target.getId();
            this.losCheckTicks = 2;
            this.cachedCanSee = this.llama.getSensing().hasLineOfSight(target);
        }
        boolean canSee = this.cachedCanSee;
        if (canSee) {
            this.unseenTicks = 0;
        } else if (++this.unseenTicks > MAX_UNSEEN_TICKS) {
            this.llama.setTarget(null);
            stop();
            return;
        }

        // Let vanilla LookControl smoothly aim head & pitch; gently turn body when stationary so strafing players
        // stay comfortably in front without twisting the neck to the clamp limit
        this.llama.getLookControl().setLookAt(target, 30.0f, 30.0f);

        if (!canSee || distSqr > FIRE_RANGE * FIRE_RANGE * 0.65) {
            if (--this.repathTicks <= 0) {
                this.repathTicks = 12;
                this.llama.getNavigation().moveTo(target, CHASE_SPEED);
            }
        } else {
            this.llama.getNavigation().stop();
            double dx = target.getX() - this.llama.getX();
            double dz = target.getZ() - this.llama.getZ();
            if (dx * dx + dz * dz > 1e-4) {
                float desiredBodyYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0f;
                this.llama.yBodyRot = Mth.approachDegrees(this.llama.yBodyRot, desiredBodyYaw, 10.0f);
            }
        }

        if (!canSee || distSqr > FIRE_RANGE * FIRE_RANGE) {
            this.chargeTicks = 0;
            SurpriseLlamaController.setChargingSpit(this.llama, false);
            return;
        }

        if (this.cooldownTicks > 0) {
            this.cooldownTicks--;
            SurpriseLlamaController.setChargingSpit(this.llama, false);
            return;
        }

        // Short cheek-puff charge before launching potion spit
        SurpriseLlamaController.setChargingSpit(this.llama, true);
        if (++this.chargeTicks >= SurpriseLlamaController.CHARGE_TICKS) {
            this.chargeTicks = 0;
            this.cooldownTicks = SurpriseLlamaController.ATTACK_COOLDOWN_TICKS;
            SurpriseLlamaController.setChargingSpit(this.llama, false);
            SurpriseLlamaController.fireSurpriseSpit(level, this.llama, target);
        }
    }
}
