package io.github.volodimirroskosnij.isdeath.module.creeper.silence;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.creeper.CreeperModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Creeper;
import org.jetbrains.annotations.Nullable;

/**
 * Creeper module {@code silence} ("Тиша"):
 * <ul>
 *   <li>Completely invisible (zero rendering, zero shadow, zero fire/glowing/particles/stuck arrows)
 *       and completely silent across all entity sounds.</li>
 *   <li>Door-compatible {@code 0.6 x 2.0} hitbox.</li>
 *   <li>All projectiles (arrows, spectral arrows, tridents, thrown potions, etc.) pass straight through;
 *       immune to all status effects, splash/lingering potions, knockback, and entity pushing.</li>
 *   <li>Invulnerable to all gameplay damage — killed only by its own instant silent {@code 3.0f} explosion
 *       (triggers on player proximity even through solid walls), void, or {@code /kill}.</li>
 * </ul>
 */
public final class SilenceCreeperModule extends CreeperModule {

    public static final String ID = "silence";

    public SilenceCreeperModule() {
        super(ID);
    }

    public static boolean isSilenceCreeper(@Nullable Entity entity) {
        return entity instanceof Creeper creeper && SilenceCreeperController.isMobSilenceCreeper(creeper);
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public float getWidthScale(Mob mob) {
        return SilenceCreeperMath.WIDTH_SCALE;
    }

    @Override
    public float getHeightScale(Mob mob) {
        return SilenceCreeperMath.HEIGHT_SCALE;
    }

    @Override
    public float getShadowScale(Mob mob) {
        return SilenceCreeperMath.SHADOW_SCALE;
    }

    @Override
    public boolean isCompletelySilent(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsStepSound(Mob mob) {
        return true;
    }

    @Override
    public boolean playCustomAmbientSound(Mob mob) {
        return true;
    }

    @Override
    public boolean playCustomHurtSound(Mob mob, DamageSource source) {
        return true;
    }

    @Override
    public boolean hidesVisualPresence(Mob mob) {
        return true;
    }

    @Override
    public boolean passesThroughProjectiles(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToAllEffects(Mob mob) {
        return true;
    }

    @Override
    public boolean isInvulnerableToDamageSource(Mob mob, DamageSource source) {
        return SilenceCreeperController.isInvulnerableTo(mob, source);
    }

    @Override
    @Nullable
    public Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        return SilenceCreeperController.isInvulnerableTo(mob, source) ? Boolean.FALSE : null;
    }

    @Override
    public boolean isImmuneToKnockback(Mob mob) {
        return true;
    }

    @Override
    public boolean ignoresExplosionKnockback(Mob mob) {
        return true;
    }

    @Override
    public boolean isPushableByEntities(Mob mob) {
        return false;
    }

    @Override
    public boolean isImmuneToFireAndLava(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToDrowning(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsFallDamage(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToPowderSnowFreezeAndSlow(Mob mob) {
        return true;
    }

    @Override
    public boolean blocksPlayerInteraction(Mob mob) {
        return true;
    }

    @Override
    public boolean canAcceptPassenger(Mob mob, Entity passenger) {
        return false;
    }

    @Override
    public boolean onStartRidingVehicle(Mob mob, Entity vehicle) {
        return false;
    }

    @Override
    public boolean isImmuneToTinyBeeConversion(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsAllDrops(Mob mob) {
        return true;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getBaseValue() != SilenceCreeperMath.MOVEMENT_SPEED) {
            speed.setBaseValue(SilenceCreeperMath.MOVEMENT_SPEED);
        }
        AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getBaseValue() < SilenceCreeperMath.FOLLOW_RANGE) {
            followRange.setBaseValue(SilenceCreeperMath.FOLLOW_RANGE);
        }
        if (mob instanceof Creeper creeper) {
            SilenceCreeperController.onAttach(creeper, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Creeper creeper) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(1, new FloatGoal(creeper));
        goals.addGoal(2, new SilenceApproachAndDetonateGoal(creeper));
        goals.addGoal(3, new WaterAvoidingRandomStrollGoal(creeper, 0.8));
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Creeper creeper) {
            SilenceCreeperController.tick(creeper, state);
        }
    }
}
