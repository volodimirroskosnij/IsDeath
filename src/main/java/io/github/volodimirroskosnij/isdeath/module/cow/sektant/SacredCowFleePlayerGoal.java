package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;

/**
 * Forces the Sacred Cow to always flee from Survival/Adventure players whenever they approach.
 */
public final class SacredCowFleePlayerGoal extends AvoidEntityGoal<Player> {

    public SacredCowFleePlayerGoal(Cow cow) {
        super(
                cow,
                Player.class,
                SektantCowMath.SACRED_FLEE_RANGE,
                SektantCowMath.SACRED_FLEE_WALK_SPEED,
                SektantCowMath.SACRED_FLEE_SPRINT_SPEED,
                entity -> entity instanceof Player player
                        && player.isAlive()
                        && !player.isSpectator()
                        && !player.isCreative()
        );
    }
}
