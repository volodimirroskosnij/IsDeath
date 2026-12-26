package io.github.volodimirroskosnij.isdeath.module.llama.surprise;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.phys.Vec3;

/**
 * Full-chaos random potion spit generator plus 4-flask drop &amp; self-buff cycle
 * for {@link SurpriseLlamaModule} ("Нежданчик").
 */
public final class SurpriseLlamaController {

    public static final int CHARGE_TICKS = 9;
    public static final int ATTACK_COOLDOWN_TICKS = 26;
    public static final float SPIT_SPEED = 1.65f;
    public static final float SPIT_SPREAD = 4.0f;
    public static final float SPIT_DAMAGE = 1.0f;
    public static final double MUZZLE_FORWARD_DISTANCE = 1.10;
    public static final double MUZZLE_EYE_OFFSET_Y = -0.14;

    public static final int FLASK_DROP_INTERVAL_TICKS = 200; // 10 seconds in combat
    public static final int FLASK_FALL_DURATION_TICKS = 10;  // 0.50 seconds matching drop_flask_0..3
    public static final int FLASK_REFILL_DELAY_TICKS = 200;  // 10 seconds after 4th flask breaks
    public static final int MAX_SPIT_AGE_TICKS = 60;
    public static final double STANDING_SPEED_THRESHOLD_SQR = 0.0025;

    static final String TAG_FLASKS_REMAINING = "flasksRemaining";
    static final String TAG_FLASK_COOLDOWN = "flaskCooldown";
    static final String TAG_FLASK_FALL_TICKS = "flaskFallTicks";

    public record ChaosPotionSpec(
            MobEffect effect,
            int minDurationTicks,
            int maxDurationTicks,
            int minAmplifier,
            int maxAmplifier
    ) {
    }

    /**
     * Full-chaos spit potion pool: 9 debuffs/disruptors + 3 wild surprise buffs across levels I-IV.
     */
    public static final List<ChaosPotionSpec> CHAOS_EFFECT_POOL = List.of(
            // Chaos & combat debuffs
            new ChaosPotionSpec(MobEffects.POISON, 80, 200, 0, 3),
            new ChaosPotionSpec(MobEffects.WITHER, 60, 140, 0, 2),
            new ChaosPotionSpec(MobEffects.LEVITATION, 50, 110, 0, 2),
            new ChaosPotionSpec(MobEffects.BLINDNESS, 80, 180, 0, 0),
            new ChaosPotionSpec(MobEffects.CONFUSION, 100, 220, 0, 0),
            new ChaosPotionSpec(MobEffects.MOVEMENT_SLOWDOWN, 80, 220, 0, 3),
            new ChaosPotionSpec(MobEffects.WEAKNESS, 100, 220, 0, 2),
            new ChaosPotionSpec(MobEffects.HUNGER, 100, 240, 0, 3),
            new ChaosPotionSpec(MobEffects.GLOWING, 120, 240, 0, 0),
            // Wild unexpected buffs ("Нежданчик!")
            new ChaosPotionSpec(MobEffects.MOVEMENT_SPEED, 100, 220, 1, 3),
            new ChaosPotionSpec(MobEffects.JUMP, 100, 220, 1, 3),
            new ChaosPotionSpec(MobEffects.REGENERATION, 80, 180, 0, 2)
    );

    /**
     * Strictly beneficial self-buff potion pool applied ONLY to the Surprise Llama itself
     * when one of its 4 side flasks drops and shatters at its feet.
     */
    public static final List<ChaosPotionSpec> SELF_BUFF_POOL = List.of(
            new ChaosPotionSpec(MobEffects.MOVEMENT_SPEED, 160, 280, 0, 1),
            new ChaosPotionSpec(MobEffects.REGENERATION, 120, 220, 0, 1),
            new ChaosPotionSpec(MobEffects.DAMAGE_RESISTANCE, 160, 280, 0, 1),
            new ChaosPotionSpec(MobEffects.JUMP, 160, 280, 0, 1),
            new ChaosPotionSpec(MobEffects.ABSORPTION, 200, 320, 0, 1),
            new ChaosPotionSpec(MobEffects.FIRE_RESISTANCE, 240, 360, 0, 0),
            new ChaosPotionSpec(MobEffects.SLOW_FALLING, 200, 300, 0, 0)
    );

    private SurpriseLlamaController() {
    }

    public static void initState(Llama llama, CompoundTag state, boolean initialSpawn) {
        if (initialSpawn || !state.contains(TAG_FLASKS_REMAINING, Tag.TAG_INT)) {
            state.putInt(TAG_FLASKS_REMAINING, SurpriseLlamaModule.MAX_SIDE_FLASKS);
        }
        if (initialSpawn || !state.contains(TAG_FLASK_COOLDOWN, Tag.TAG_INT)) {
            state.putInt(TAG_FLASK_COOLDOWN, FLASK_DROP_INTERVAL_TICKS);
        }
        int flasks = getFlasksRemaining(state);
        boolean dropping = getFlaskFallTicks(state) > 0 && flasks > 0;
        if (llama instanceof IsDeathMobData data) {
            data.isdeath$setActionFlags(SurpriseLlamaModule.packActionFlags(false, flasks, dropping));
        }
    }

    public static int getFlasksRemaining(CompoundTag state) {
        if (!state.contains(TAG_FLASKS_REMAINING, Tag.TAG_INT)) {
            return SurpriseLlamaModule.MAX_SIDE_FLASKS;
        }
        return Mth.clamp(state.getInt(TAG_FLASKS_REMAINING), 0, SurpriseLlamaModule.MAX_SIDE_FLASKS);
    }

    public static int getFlaskCooldown(CompoundTag state) {
        return Math.max(0, state.getInt(TAG_FLASK_COOLDOWN));
    }

    public static int getFlaskFallTicks(CompoundTag state) {
        return Math.max(0, state.getInt(TAG_FLASK_FALL_TICKS));
    }

    public static void setChargingSpit(Llama llama, boolean charging) {
        if (llama instanceof IsDeathMobData data) {
            byte current = data.isdeath$getActionFlags();
            int flasks = Mth.clamp(
                    (current & SurpriseLlamaModule.ACTION_FLASKS_MASK) >>> SurpriseLlamaModule.ACTION_FLASKS_SHIFT,
                    0,
                    SurpriseLlamaModule.MAX_SIDE_FLASKS
            );
            boolean dropping = (current & SurpriseLlamaModule.ACTION_FLAG_DROPPING_FLASK) != 0;
            data.isdeath$setActionFlags(SurpriseLlamaModule.packActionFlags(charging, flasks, dropping));
        }
    }

    public static void syncFlaskState(Llama llama, int flasksRemaining, boolean droppingFlask) {
        if (llama instanceof IsDeathMobData data) {
            boolean charging = (data.isdeath$getActionFlags() & SurpriseLlamaModule.ACTION_FLAG_CHARGING_SPIT) != 0;
            data.isdeath$setActionFlags(
                    SurpriseLlamaModule.packActionFlags(charging, flasksRemaining, droppingFlask)
            );
        }
    }

    /**
     * Rolls a completely random {@link MobEffectInstance} from {@link #CHAOS_EFFECT_POOL}
     * with randomized duration and amplifier within the spec's bounds.
     */
    public static MobEffectInstance rollChaosEffect(RandomSource random) {
        return rollFromPool(CHAOS_EFFECT_POOL, random);
    }

    /**
     * Rolls a strictly beneficial self-buff {@link MobEffectInstance} from {@link #SELF_BUFF_POOL}.
     */
    public static MobEffectInstance rollPositiveSelfBuff(RandomSource random) {
        return rollFromPool(SELF_BUFF_POOL, random);
    }

    private static MobEffectInstance rollFromPool(List<ChaosPotionSpec> pool, RandomSource random) {
        ChaosPotionSpec spec = pool.get(random.nextInt(pool.size()));
        int duration = spec.minDurationTicks
                + random.nextInt(spec.maxDurationTicks - spec.minDurationTicks + 1);
        int amplifier = spec.minAmplifier
                + random.nextInt(spec.maxAmplifier - spec.minAmplifier + 1);
        return new MobEffectInstance(spec.effect, duration, amplifier);
    }

    public static void onProvoked(Llama llama, DamageSource source) {
        if (llama.level().isClientSide || !llama.isAlive()) {
            return;
        }
        if (source.getEntity() instanceof LivingEntity attacker
                && LlamaModule.isValidRetaliationTarget(llama, attacker)) {
            llama.setTarget(attacker);
        }
    }

    public static boolean isStandingStill(Llama llama) {
        Vec3 vel = llama.getDeltaMovement();
        double horizSpeedSqr = vel.x * vel.x + vel.z * vel.z;
        return llama.onGround() && horizSpeedSqr <= STANDING_SPEED_THRESHOLD_SQR && llama.getNavigation().isDone();
    }

    public static void tick(Llama llama, CompoundTag state) {
        if (!(llama.level() instanceof ServerLevel level) || !llama.isAlive()) {
            return;
        }
        if (!state.contains(TAG_FLASKS_REMAINING, Tag.TAG_INT)) {
            initState(llama, state, true);
        }

        LivingEntity target = llama.getTarget();
        boolean inCombat = LlamaModule.isValidRetaliationTarget(llama, target);
        if (target != null && !inCombat) {
            llama.setTarget(null);
            setChargingSpit(llama, false);
        }

        int flasks = getFlasksRemaining(state);
        int fallTicks = getFlaskFallTicks(state);

        // Phase A: A side flask is actively tumbling to the ground -> count down and shatter on impact!
        if (fallTicks > 0 && flasks > 0) {
            int nextFall = fallTicks - 1;
            if (nextFall <= 0) {
                shatterDroppedFlask(level, llama, state);
            } else {
                state.putInt(TAG_FLASK_FALL_TICKS, nextFall);
                syncFlaskState(llama, flasks, true);
            }
            return;
        }

        // Phase B: All 4 side flasks have been used -> count down restock timer and restore all 4 on model
        if (flasks <= 0) {
            int cooldown = getFlaskCooldown(state);
            if (cooldown <= 1) {
                restockAllFlasks(level, llama, state);
            } else {
                state.putInt(TAG_FLASK_COOLDOWN, cooldown - 1);
                syncFlaskState(llama, 0, false);
            }
            return;
        }

        // Phase C: Only in combat! Tick down 10-second interval, then drop 1 flask when standing still
        if (inCombat) {
            int cooldown = getFlaskCooldown(state);
            if (cooldown > 0) {
                state.putInt(TAG_FLASK_COOLDOWN, cooldown - 1);
            } else if (isStandingStill(llama)) {
                startFlaskDrop(level, llama, state);
                return;
            }
        }
        syncFlaskState(llama, flasks, false);
    }

    /**
     * Begins the 10-tick falling animation for the next available side flask.
     */
    public static boolean startFlaskDrop(ServerLevel level, Llama llama, CompoundTag state) {
        int flasks = getFlasksRemaining(state);
        if (flasks <= 0 || getFlaskFallTicks(state) > 0) {
            return false;
        }
        state.putInt(TAG_FLASK_FALL_TICKS, FLASK_FALL_DURATION_TICKS);
        syncFlaskState(llama, flasks, true);
        level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                SoundEvents.GLASS_HIT, SoundSource.HOSTILE, 0.55f, 1.45f);
        return true;
    }

    /**
     * Shatters the falling side flask at ground level beside the llama, applies a random positive buff
     * strictly to the llama itself, and hides the consumed flask on the 3D model.
     */
    public static MobEffectInstance shatterDroppedFlask(ServerLevel level, Llama llama, CompoundTag state) {
        int flasksBefore = getFlasksRemaining(state);
        int droppedIndex = SurpriseLlamaModule.getDroppingFlaskIndex(true, flasksBefore);
        int flasksAfter = Math.max(0, flasksBefore - 1);

        state.remove(TAG_FLASK_FALL_TICKS);
        state.putInt(TAG_FLASKS_REMAINING, flasksAfter);
        state.putInt(TAG_FLASK_COOLDOWN, flasksAfter == 0 ? FLASK_REFILL_DELAY_TICKS : FLASK_DROP_INTERVAL_TICKS);
        syncFlaskState(llama, flasksAfter, false);

        MobEffectInstance buff = rollPositiveSelfBuff(llama.getRandom());
        // Strictly self-only buff — never affects nearby players or other mobs
        llama.addEffect(buff, llama);

        Vec3 impact = computeFlaskGroundImpactPos(llama, droppedIndex);
        spawnSelfBuffShatter(level, impact, buff.getEffect().getColor());
        return buff;
    }

    /**
     * Restores all 4 flasks onto the 3D model after all 4 have been used and the restock timer expires.
     */
    public static void restockAllFlasks(ServerLevel level, Llama llama, CompoundTag state) {
        state.remove(TAG_FLASK_FALL_TICKS);
        state.putInt(TAG_FLASKS_REMAINING, SurpriseLlamaModule.MAX_SIDE_FLASKS);
        state.putInt(TAG_FLASK_COOLDOWN, FLASK_DROP_INTERVAL_TICKS);
        syncFlaskState(llama, SurpriseLlamaModule.MAX_SIDE_FLASKS, false);

        level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                SoundEvents.BREWING_STAND_BREW, SoundSource.HOSTILE, 0.65f, 1.45f);
        level.sendParticles(
                ParticleTypes.WITCH,
                llama.getX(), llama.getY() + 1.0, llama.getZ(),
                12, 0.55, 0.25, 0.55, 0.03
        );
    }

    private static Vec3 computeFlaskGroundImpactPos(Llama llama, int flaskIndex) {
        // Indices 0 & 2 drop off the left flank (+side); indices 1 & 3 drop off the right flank (-side)
        boolean leftSide = (flaskIndex % 2) == 0;
        float bodyYawRad = llama.yBodyRot * Mth.DEG_TO_RAD;
        double sideSign = leftSide ? 1.0 : -1.0;
        double sideX = Math.cos(bodyYawRad) * 0.85 * sideSign;
        double sideZ = Math.sin(bodyYawRad) * 0.85 * sideSign;
        return new Vec3(llama.getX() + sideX, llama.getY() + 0.12, llama.getZ() + sideZ);
    }

    private static void spawnSelfBuffShatter(ServerLevel level, Vec3 pos, int color) {
        double r = ((color >> 16) & 0xFF) / 255.0;
        double g = ((color >> 8) & 0xFF) / 255.0;
        double b = (color & 0xFF) / 255.0;
        level.playSound(null, pos.x, pos.y, pos.z,
                SoundEvents.SPLASH_POTION_BREAK, SoundSource.HOSTILE, 0.85f, 1.15f);
        level.sendParticles(ParticleTypes.WITCH, pos.x, pos.y + 0.15, pos.z, 8, 0.35, 0.2, 0.35, 0.04);
        for (int i = 0; i < 6; i++) {
            double ox = (level.random.nextDouble() - 0.5) * 0.9;
            double oy = level.random.nextDouble() * 0.45;
            double oz = (level.random.nextDouble() - 0.5) * 0.9;
            level.sendParticles(
                    ParticleTypes.ENTITY_EFFECT,
                    pos.x + ox, pos.y + oy, pos.z + oz,
                    0, r, g, b, 1.0
            );
        }
    }

    public static LlamaSpit fireSurpriseSpit(ServerLevel level, Llama llama, LivingEntity target) {
        double distToTarget = Math.hypot(target.getX() - llama.getX(), target.getZ() - llama.getZ());
        double forwardDist = Math.min(MUZZLE_FORWARD_DISTANCE, Math.max(0.45, distToTarget - 0.35));
        Vec3 muzzle = LlamaModule.computeMuzzlePosition(llama, forwardDist, MUZZLE_EYE_OFFSET_Y);
        LlamaSpit spit = new LlamaSpit(level, llama);
        spit.setPos(muzzle.x, muzzle.y, muzzle.z);

        double aimX = target.getX() - muzzle.x;
        double aimY = target.getY(0.5) - muzzle.y;
        double aimZ = target.getZ() - muzzle.z;
        double horizDist = Math.hypot(aimX, aimZ);
        double flightTicks = horizDist / SPIT_SPEED;
        double gravityComp = 0.03 * flightTicks * flightTicks;

        spit.shoot(aimX, aimY + gravityComp, aimZ, SPIT_SPEED, SPIT_SPREAD);
        level.addFreshEntity(spit);

        level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                SoundEvents.LLAMA_SPIT, SoundSource.HOSTILE, 1.0f, 1.15f);
        level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                SoundEvents.BREWING_STAND_BREW, SoundSource.HOSTILE, 0.55f, 1.35f);
        level.sendParticles(ParticleTypes.WITCH, muzzle.x, muzzle.y, muzzle.z, 6, 0.15, 0.15, 0.15, 0.03);
        return spit;
    }

    /**
     * Inflicts base spit damage plus a rolled random chaos potion effect with colorful potion splash visuals.
     */
    public static boolean handleSpitImpact(Llama llama, LlamaSpit spit, Entity target) {
        if (target == llama) {
            return true;
        }
        if (!spit.level().isClientSide) {
            target.hurt(spit.damageSources().mobProjectile(spit, llama), SPIT_DAMAGE);
            if (target instanceof LivingEntity living) {
                MobEffectInstance rolled = rollChaosEffect(llama.getRandom());
                living.addEffect(rolled, llama);
                if (spit.level() instanceof ServerLevel serverLevel) {
                    spawnPotionSplash(serverLevel, target, rolled.getEffect().getColor());
                }
            }
            spit.discard();
        }
        return true;
    }

    public static void tickSpitTrail(LlamaSpit spit) {
        if (!spit.level().isClientSide) {
            if (spit.tickCount >= MAX_SPIT_AGE_TICKS) {
                spit.discard();
            }
            return;
        }
        if ((spit.tickCount & 1) == 0) {
            spit.level().addParticle(
                    ParticleTypes.WITCH,
                    spit.getX(), spit.getY(), spit.getZ(),
                    0.0, 0.02, 0.0
            );
        }
    }

    private static void spawnPotionSplash(ServerLevel level, Entity target, int color) {
        double r = ((color >> 16) & 0xFF) / 255.0;
        double g = ((color >> 8) & 0xFF) / 255.0;
        double b = (color & 0xFF) / 255.0;
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.SPLASH_POTION_BREAK, SoundSource.HOSTILE, 0.7f, 1.15f);
        level.sendParticles(
                ParticleTypes.WITCH,
                target.getX(), target.getY(0.5), target.getZ(),
                8, 0.35, 0.4, 0.35, 0.05
        );
        for (int i = 0; i < 4; i++) {
            double ox = (level.random.nextDouble() - 0.5) * 0.7;
            double oy = level.random.nextDouble() * target.getBbHeight();
            double oz = (level.random.nextDouble() - 0.5) * 0.7;
            level.sendParticles(
                    ParticleTypes.ENTITY_EFFECT,
                    target.getX() + ox, target.getY() + oy, target.getZ() + oz,
                    0, r, g, b, 1.0
            );
        }
    }

    public static boolean isMobSurpriseLlama(Mob mob) {
        return mob instanceof IsDeathMobData data && SurpriseLlamaModule.ID.equals(data.isdeath$getModuleId());
    }
}
