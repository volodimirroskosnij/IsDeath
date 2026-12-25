package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;

/**
 * Retaliates against attackers while yielding immediately to nearby Players or closer targets
 * (`>= 2` blocks closer) so hurt-by aggro never pins a Mole to a distant enemy.
 */
public final class MoleHurtByTargetGoal extends HurtByTargetGoal {

    public MoleHurtByTargetGoal(PathfinderMob mob) {
        super(mob);
        this.setAlertOthers(ZombifiedPiglin.class);
    }

    @Override
    protected double getFollowDistance() {
        return Math.max(MoleTargetGoal.TARGET_RANGE, super.getFollowDistance());
    }

    @Override
    public boolean canUse() {
        if (!super.canUse()) {
            return false;
        }
        LivingEntity attacker = this.mob.getLastHurtByMob();
        if (attacker == null) {
            return false;
        }
        LivingEntity better = MoleTargetGoal.findBetterTarget(this.mob, attacker);
        return better == null;
    }

    @Override
    public boolean canContinueToUse() {
        if (!super.canContinueToUse()) {
            return false;
        }
        LivingEntity current = this.mob.getTarget();
        MoleRuntimeState runtime = MoleMiningController.getOrCreateState(this.mob);
        long tick = this.mob.tickCount;
        boolean checkPlayer = MoleTargetGoal.isScanDue(tick, runtime.nextPlayerScanTick);
        boolean checkMob = !(current instanceof Player)
                && MoleTargetGoal.isScanDue(tick, runtime.nextMobRetargetTick);
        if (!checkPlayer && !checkMob) {
            return true;
        }
        if (checkPlayer) {
            runtime.nextPlayerScanTick = tick + MoleTargetGoal.PLAYER_SCAN_INTERVAL_TICKS;
        }
        if (checkMob) {
            runtime.nextMobRetargetTick = tick + MoleTargetGoal.MOB_RETARGET_INTERVAL_TICKS;
        }
        return MoleTargetGoal.findBetterTarget(this.mob, current) == null;
    }
}
