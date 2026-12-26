package io.github.volodimirroskosnij.isdeath.module.llama.minigun;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LlamaSpit;
import org.jetbrains.annotations.Nullable;

/**
 * Minigun Llama module ({@code minigun}, "Мініган"):
 * <ul>
 *   <li>50 hearts ({@code 100 HP}) and permanent passive Resistance II (-40% incoming damage, no potion effect).</li>
 *   <li>Cannot be mounted or ridden by players.</li>
 *   <li>Once provoked, locks relentlessly onto its attacker until death, unleashing an ultra-rapid spit barrage
 *       that shreds both worn armor and raised shields.</li>
 *   <li>Every 100 shots fired, collapses exhausted onto the floor for 10 seconds before resuming fire.</li>
 * </ul>
 */
public final class MinigunLlamaModule extends LlamaModule {

    public static final String ID = "minigun";

    public static final double MAX_HEALTH = 100.0;
    public static final float PASSIVE_RESISTANCE_II_MULTIPLIER = 0.6f;
    public static final double FOLLOW_RANGE = 40.0;
    public static final double KNOCKBACK_RESISTANCE = 1.0;

    public static final byte ACTION_FLAG_SPINUP = 1 << 0;
    public static final byte ACTION_FLAG_FIRING = 1 << 1;
    public static final byte ACTION_FLAG_EXHAUSTED = 1 << 2;
    public static final byte ACTION_FLAG_FALLING_DOWN = 1 << 3;
    public static final byte ACTION_FLAG_STANDING_UP = 1 << 4;

    public MinigunLlamaModule() {
        super(ID);
    }

    public static boolean isMinigunLlama(@Nullable Entity entity) {
        return entity instanceof Llama llama && MinigunLlamaController.isMobMinigunLlama(llama);
    }

    public static boolean isSpinningUp(@Nullable Entity entity) {
        return entity instanceof Llama llama
                && isMinigunLlama(llama)
                && llama instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_SPINUP) != 0;
    }

    public static boolean isFiring(@Nullable Entity entity) {
        return entity instanceof Llama llama
                && isMinigunLlama(llama)
                && llama instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_FIRING) != 0;
    }

    public static boolean isExhausted(@Nullable Entity entity) {
        return entity instanceof Llama llama
                && isMinigunLlama(llama)
                && llama instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_EXHAUSTED) != 0;
    }

    public static boolean isFallingDown(@Nullable Entity entity) {
        return entity instanceof Llama llama
                && isMinigunLlama(llama)
                && llama instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_FALLING_DOWN) != 0;
    }

    public static boolean isStandingUp(@Nullable Entity entity) {
        return entity instanceof Llama llama
                && isMinigunLlama(llama)
                && llama instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_STANDING_UP) != 0;
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public boolean canAcceptPassenger(Mob mob, Entity passenger) {
        return false;
    }

    @Override
    public boolean isImmuneToKnockback(Mob mob) {
        return true;
    }

    @Override
    public boolean isPushableByEntities(Mob mob) {
        return false;
    }

    @Override
    public boolean ignoresExplosionKnockback(Mob mob) {
        return true;
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        // Block mounting, taming, carpet equipping, and llama inventory opening completely
        return InteractionResult.PASS;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        AttributeInstance maxHealth = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null && maxHealth.getBaseValue() != MAX_HEALTH) {
            maxHealth.setBaseValue(MAX_HEALTH);
        }
        if (initialSpawn || mob.getHealth() > (float) MAX_HEALTH) {
            mob.setHealth((float) MAX_HEALTH);
        }
        AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getBaseValue() < FOLLOW_RANGE) {
            followRange.setBaseValue(FOLLOW_RANGE);
        }
        AttributeInstance knockbackRes = mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (knockbackRes != null && knockbackRes.getBaseValue() < KNOCKBACK_RESISTANCE) {
            knockbackRes.setBaseValue(KNOCKBACK_RESISTANCE);
        }
        if (mob.isVehicle()) {
            mob.ejectPassengers();
        }
        if (mob instanceof Llama llama) {
            MinigunLlamaController.syncExhaustionState(llama, MinigunLlamaController.getExhaustedTicks(state));
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Llama llama) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(llama));
        goals.addGoal(1, new MinigunExhaustedGoal(llama));
        goals.addGoal(2, new MinigunLlamaAttackGoal(llama));
        goals.addGoal(3, new WaterAvoidingRandomStrollGoal(llama, 0.75));
        goals.addGoal(4, new LookAtPlayerGoal(llama, Player.class, 10.0f));
        goals.addGoal(5, new RandomLookAroundGoal(llama));
    }

    @Override
    @Nullable
    public Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        if (mob instanceof Llama llama && mob instanceof IsDeathMobData data) {
            MinigunLlamaController.onProvoked(llama, data.isdeath$getModuleState(), source);
        }
        return null;
    }

    @Override
    public float adjustIncomingDamageAfterMagic(Mob mob, DamageSource source, float damage) {
        if (damage <= 0.0f
                || source.is(DamageTypeTags.BYPASSES_EFFECTS)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return damage;
        }
        // Permanent passive Resistance II (-40% damage) with zero visible status effect or particles
        return damage * PASSIVE_RESISTANCE_II_MULTIPLIER;
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Llama llama) {
            MinigunLlamaController.tick(llama, state);
        }
    }

    @Override
    public boolean onLlamaSpitHitEntity(Mob owner, LlamaSpit spit, Entity target) {
        if (owner instanceof Llama llama) {
            return MinigunLlamaController.handleSpitImpact(llama, spit, target);
        }
        return false;
    }

    @Override
    public void onLlamaSpitTick(Mob owner, LlamaSpit spit) {
        MinigunLlamaController.tickSpitTrail(spit);
    }
}
