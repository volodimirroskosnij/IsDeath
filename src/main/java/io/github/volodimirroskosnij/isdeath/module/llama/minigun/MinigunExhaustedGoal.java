package io.github.volodimirroskosnij.isdeath.module.llama.minigun;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps an overheated/exhausted {@link MinigunLlamaModule} collapsed motionless on the floor
 * for the full cooldown duration after firing 100 shots.
 */
public final class MinigunExhaustedGoal extends Goal {

    private final Llama llama;

    public MinigunExhaustedGoal(Llama llama) {
        this.llama = llama;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return MinigunLlamaModule.isExhausted(this.llama);
    }

    @Override
    public boolean canContinueToUse() {
        return MinigunLlamaModule.isExhausted(this.llama);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        this.llama.setAggressive(false);
        this.llama.getNavigation().stop();
    }

    @Override
    public void tick() {
        this.llama.setAggressive(false);
        this.llama.getNavigation().stop();
        Vec3 vel = this.llama.getDeltaMovement();
        if (vel.x != 0.0 || vel.z != 0.0 || vel.y > 0.0) {
            this.llama.setDeltaMovement(0.0, Math.min(vel.y, 0.0), 0.0);
        }
    }
}
