package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Combat AI for Guardian Cows: strictly dormant (100% peaceful) when away from a Sacred Cow,
 * and fanatically aggressive against the NEAREST non-Cow living entity while escorting a Sacred Cow.
 * Shares a per-Sacred-Cow cached threat snapshot so large Guardian herds require only O(1) world scans.
 */
public final class GuardianZealotAttackGoal extends Goal {

    private static final double ATTACK_CHASE_SPEED = 1.25;
    private static final int REPATH_INTERVAL_TICKS = 6;
    private static final int IDLE_RESCAN_INTERVAL_TICKS = 4;
    private static final int ACTIVE_RETARGET_INTERVAL_TICKS = 4;
    private static final double SWITCH_HYSTERESIS_SQR = 0.25;

    private final Cow cow;
    @Nullable
    private LivingEntity target;
    private int attackCooldown;
    private int repathCooldown;
    private int idleRescanCooldown;
    private int activeRetargetCooldown;

    public GuardianZealotAttackGoal(Cow cow) {
        this.cow = cow;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!cow.isAlive() || !SektantCowModule.isGuardianCow(cow)) {
            return false;
        }
        if (!(cow.level() instanceof ServerLevel level)) {
            return false;
        }
        Cow sacred = SektantCowController.resolveCachedSacredCow(level, cow, SektantCowMath.GUARDIAN_ESCORT_RADIUS);
        if (sacred == null) {
            clearCombatState();
            return false;
        }
        if (idleRescanCooldown > 0) {
            idleRescanCooldown--;
            return false;
        }
        idleRescanCooldown = IDLE_RESCAN_INTERVAL_TICKS;
        LivingEntity found = findNearestValidTarget(level, sacred);
        if (found == null) {
            clearCombatState();
            return false;
        }
        this.target = found;
        cow.setTarget(found);
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!cow.isAlive() || !SektantCowModule.isGuardianCow(cow)) {
            return false;
        }
        if (!(cow.level() instanceof ServerLevel level)) {
            return false;
        }
        Cow sacred = SektantCowController.resolveCachedSacredCow(
                level, cow, SektantCowMath.GUARDIAN_ESCORT_LEASH_RADIUS);
        if (sacred == null) {
            return false;
        }
        if (!isValidTarget(this.target)) {
            this.target = findNearestValidTarget(level, sacred);
            cow.setTarget(this.target);
        }
        return this.target != null
                && sacred.distanceToSqr(this.target) <= SektantCowMath.GUARDIAN_ESCORT_LEASH_RADIUS_SQR;
    }

    @Override
    public void start() {
        repathCooldown = 0;
        activeRetargetCooldown = 0;
        SektantCowController.setGuardianCharging(cow, true);
    }

    @Override
    public void stop() {
        clearCombatState();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        if (repathCooldown > 0) {
            repathCooldown--;
        }
        if (activeRetargetCooldown > 0) {
            activeRetargetCooldown--;
        } else if (cow.level() instanceof ServerLevel level) {
            activeRetargetCooldown = ACTIVE_RETARGET_INTERVAL_TICKS;
            Cow sacred = SektantCowController.resolveCachedSacredCow(
                    level, cow, SektantCowMath.GUARDIAN_ESCORT_LEASH_RADIUS);
            if (sacred != null) {
                LivingEntity nearest = findNearestValidTarget(level, sacred);
                if (nearest != null && nearest != this.target) {
                    double curDistSqr = isValidTarget(this.target) ? cow.distanceToSqr(this.target) : Double.MAX_VALUE;
                    if (cow.distanceToSqr(nearest) + SWITCH_HYSTERESIS_SQR < curDistSqr) {
                        this.target = nearest;
                        cow.setTarget(nearest);
                        repathCooldown = 0;
                    }
                }
            }
        }
        if (!isValidTarget(this.target)) {
            return;
        }

        SektantCowController.setGuardianCharging(cow, true);
        cow.getLookControl().setLookAt(this.target, 30.0f, 30.0f);

        if (repathCooldown <= 0) {
            repathCooldown = REPATH_INTERVAL_TICKS;
            cow.getNavigation().moveTo(this.target, ATTACK_CHASE_SPEED);
        }

        if (attackCooldown <= 0 && cow.distanceToSqr(this.target) <= SektantCowMath.GUARDIAN_ATTACK_REACH_SQR) {
            attackCooldown = SektantCowMath.GUARDIAN_ATTACK_COOLDOWN_TICKS;
            performHeadbuttStrike(this.target);
        }
    }

    private void performHeadbuttStrike(LivingEntity victim) {
        SektantCowController.triggerHeadbuttAnimation(cow);
        victim.hurt(cow.damageSources().mobAttack(cow), SektantCowMath.GUARDIAN_ATTACK_DAMAGE);
        if (cow.level() instanceof ServerLevel level) {
            level.playSound(null, cow.blockPosition(), SoundEvents.COW_HURT,
                    SoundSource.HOSTILE, 0.55f, 1.35f);
        }
    }

    @Nullable
    private LivingEntity findNearestValidTarget(ServerLevel level, Cow sacred) {
        List<LivingEntity> threats = SektantCowController.getCachedThreatsNearSacred(level, sacred);
        LivingEntity best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (int i = 0, size = threats.size(); i < size; i++) {
            LivingEntity candidate = threats.get(i);
            if (!isValidTarget(candidate)) {
                continue;
            }
            double distSqr = cow.distanceToSqr(candidate);
            if (distSqr < bestDistSqr) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Valid target predicate: any alive living entity EXCEPT any {@link Cow} (Sacred, Guardian, vanilla, or baby)
     * and Creative/Spectator players.
     */
    public static boolean isValidTarget(@Nullable LivingEntity candidate) {
        if (candidate == null
                || !candidate.isAlive()
                || candidate.isRemoved()
                || !candidate.isAttackable()
                || candidate.isInvulnerable()
                || SilenceCreeperModule.isSilenceCreeper(candidate)
                || FreakCatModule.isInCutscene(candidate)
                || FreakCatVictimTracker.isVictimProtectedInCutscene(candidate)) {
            return false;
        }
        if (candidate instanceof Cow) {
            return false;
        }
        if (candidate instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        return true;
    }

    private void clearCombatState() {
        this.target = null;
        if (cow.getTarget() != null) {
            cow.setTarget(null);
        }
        SektantCowController.setGuardianCharging(cow, false);
    }
}
