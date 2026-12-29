package io.github.volodimirroskosnij.isdeath.module.llama.minigun;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Rapid-fire Gatling spit shooting, 100-shot overheat exhaustion, armor/shield durability shredding,
 * i-frame shortening, and relentless vendetta target retention for {@link MinigunLlamaModule}.
 */
public final class MinigunLlamaController {

    public static final int SPINUP_TICKS = 10;
    public static final int FIRE_INTERVAL_TICKS = 2;
    public static final int SHOTS_BEFORE_EXHAUSTION = 100;
    public static final int EXHAUSTION_DURATION_TICKS = 200; // 10 seconds total
    public static final int FALL_DOWN_TICKS = 32;            // 1.60s full collapse-to-floor animation
    public static final int STAND_UP_TICKS = 36;             // 1.80s full rise-from-floor animation
    public static final int MAX_SPIT_AGE_TICKS = 45;
    public static final float SPIT_SPEED = 2.15f;
    public static final float SPIT_SPREAD = 3.2f;
    public static final float SPIT_DAMAGE = 1.0f;
    public static final int POST_HIT_IFRAME_TICKS = 2;
    public static final int SHIELD_DURABILITY_DAMAGE = 4;
    public static final int ARMOR_EXTRA_DURABILITY_DAMAGE = 2;
    public static final double MUZZLE_FORWARD_DISTANCE = 1.55;
    public static final double MUZZLE_EYE_OFFSET_Y = -0.18;
    public static final double VENDETTA_REACQUIRE_RANGE = 48.0;

    static final String TAG_VENDETTA_UUID = "vendettaUuid";
    static final String TAG_SHOTS_FIRED = "shotsFired";
    static final String TAG_EXHAUSTED_TICKS = "exhaustedTicks";

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    private MinigunLlamaController() {
    }

    public static byte packActionFlags(boolean spinup, boolean firing, boolean exhausted) {
        return packActionFlags(spinup, firing, exhausted, false, false);
    }

    public static byte packActionFlags(
            boolean spinup,
            boolean firing,
            boolean exhausted,
            boolean fallingDown,
            boolean standingUp
    ) {
        byte flags = 0;
        if (spinup) {
            flags |= MinigunLlamaModule.ACTION_FLAG_SPINUP;
        }
        if (firing) {
            flags |= MinigunLlamaModule.ACTION_FLAG_FIRING;
        }
        if (exhausted) {
            flags |= MinigunLlamaModule.ACTION_FLAG_EXHAUSTED;
        }
        if (fallingDown) {
            flags |= MinigunLlamaModule.ACTION_FLAG_FALLING_DOWN;
        }
        if (standingUp) {
            flags |= MinigunLlamaModule.ACTION_FLAG_STANDING_UP;
        }
        return flags;
    }

    public static void setActionState(Llama llama, boolean spinup, boolean firing, boolean exhausted) {
        setActionState(llama, spinup, firing, exhausted, false, false);
    }

    public static void setActionState(
            Llama llama,
            boolean spinup,
            boolean firing,
            boolean exhausted,
            boolean fallingDown,
            boolean standingUp
    ) {
        if (llama instanceof IsDeathMobData data) {
            data.isdeath$setActionFlags(packActionFlags(spinup, firing, exhausted, fallingDown, standingUp));
        }
    }

    public static boolean isFallingPhase(int exhaustedTicks) {
        return exhaustedTicks > EXHAUSTION_DURATION_TICKS - FALL_DOWN_TICKS;
    }

    public static boolean isStandingUpPhase(int exhaustedTicks) {
        return exhaustedTicks > 0 && exhaustedTicks <= STAND_UP_TICKS;
    }

    public static void syncExhaustionState(Llama llama, int exhaustedTicks) {
        if (exhaustedTicks <= 0) {
            setActionState(llama, false, false, false, false, false);
        } else {
            setActionState(
                    llama,
                    false,
                    false,
                    true,
                    isFallingPhase(exhaustedTicks),
                    isStandingUpPhase(exhaustedTicks)
            );
        }
    }

    public static int getShotsFired(CompoundTag state) {
        return Math.max(0, state.getInt(TAG_SHOTS_FIRED));
    }

    public static int getExhaustedTicks(CompoundTag state) {
        return Math.max(0, state.getInt(TAG_EXHAUSTED_TICKS));
    }

    /**
     * Locks immediately onto whoever provoked this Minigun Llama (works even on tick 0 or from
     * ranged/0-damage hits) and keeps tunnel-vision vendetta until the current target dies.
     */
    public static void onProvoked(Llama llama, CompoundTag state, DamageSource source) {
        if (llama.level().isClientSide || !llama.isAlive()) {
            return;
        }
        if (!(source.getEntity() instanceof LivingEntity attacker)) {
            return;
        }
        if (!LlamaModule.isValidRetaliationTarget(llama, attacker)) {
            return;
        }
        if (!LlamaModule.isValidRetaliationTarget(llama, llama.getTarget())) {
            llama.setTarget(null);
            llama.setTarget(attacker);
            persistVendettaIfChanged(llama, state, attacker.getUUID());
        }
    }

    private static void persistVendettaIfChanged(Llama llama, CompoundTag state, UUID uuid) {
        if (llama instanceof IsDeathMobData data) {
            if (uuid.equals(data.isdeath$getRuntimeData()) && state.hasUUID(TAG_VENDETTA_UUID)) {
                return;
            }
            data.isdeath$setRuntimeData(uuid);
        }
        state.putUUID(TAG_VENDETTA_UUID, uuid);
    }

    private static void clearVendetta(Llama llama, CompoundTag state) {
        if (llama instanceof IsDeathMobData data) {
            data.isdeath$setRuntimeData(null);
        }
        state.remove(TAG_VENDETTA_UUID);
    }

    /**
     * Records a fired shot and triggers the 10-second collapsed exhaustion rest once 100 shots are reached.
     *
     * @return {@code true} if this shot triggered exhaustion.
     */
    public static boolean recordShotAndCheckExhaustion(ServerLevel level, Llama llama, CompoundTag state) {
        int nextShots = getShotsFired(state) + 1;
        if (nextShots >= SHOTS_BEFORE_EXHAUSTION) {
            state.putInt(TAG_SHOTS_FIRED, 0);
            state.putInt(TAG_EXHAUSTED_TICKS, EXHAUSTION_DURATION_TICKS);
            syncExhaustionState(llama, EXHAUSTION_DURATION_TICKS);
            llama.setAggressive(false);
            llama.getNavigation().stop();
            level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.9f, 0.75f);
            level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                    SoundEvents.IRON_GOLEM_HURT, SoundSource.HOSTILE, 0.65f, 0.65f);
            Vec3 muzzle = LlamaModule.computeMuzzlePosition(llama, MUZZLE_FORWARD_DISTANCE, MUZZLE_EYE_OFFSET_Y);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 14, 0.35, 0.25, 0.35, 0.03);
            return true;
        }
        state.putInt(TAG_SHOTS_FIRED, nextShots);
        return false;
    }

    public static void tick(Llama llama, CompoundTag state) {
        if (!(llama.level() instanceof ServerLevel level) || !llama.isAlive()) {
            return;
        }

        // Maintain vendetta validity even while resting exhausted (zero steady-state NBT UUID allocs)
        LivingEntity target = llama.getTarget();
        if (target != null) {
            if (LlamaModule.isValidRetaliationTarget(llama, target)) {
                persistVendettaIfChanged(llama, state, target.getUUID());
            } else {
                llama.setTarget(null);
                clearVendetta(llama, state);
                target = null;
            }
        }

        // Handle 10-second collapsed exhaustion (fall_down -> exhausted -> stand_up) after 100 shots
        int exhaustedTicks = getExhaustedTicks(state);
        if (exhaustedTicks > 0) {
            int remaining = exhaustedTicks - 1;
            if (remaining <= 0) {
                state.remove(TAG_EXHAUSTED_TICKS);
                syncExhaustionState(llama, 0);
                level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                        SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 0.65f, 1.25f);
            } else {
                state.putInt(TAG_EXHAUSTED_TICKS, remaining);
                syncExhaustionState(llama, remaining);
                llama.getNavigation().stop();
                Vec3 vel = llama.getDeltaMovement();
                if (vel.x != 0.0 || vel.z != 0.0 || vel.y > 0.0) {
                    llama.setDeltaMovement(0.0, Math.min(vel.y, 0.0), 0.0);
                }
                if (remaining == STAND_UP_TICKS) {
                    level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                            SoundEvents.IRON_GOLEM_STEP, SoundSource.HOSTILE, 0.7f, 0.85f);
                }
                if ((remaining % 6) == 0 && !isStandingUpPhase(remaining)) {
                    Vec3 muzzle = LlamaModule.computeMuzzlePosition(llama, 1.05, -0.85);
                    level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 2, 0.14, 0.08, 0.14, 0.02);
                }
            }
            return;
        }

        if (target != null) {
            return;
        }

        // Re-acquire living vendetta target if unloaded/reloaded or momentarily cleared
        if (state.hasUUID(TAG_VENDETTA_UUID)) {
            if (Math.floorMod(llama.tickCount + llama.getId(), 10) == 0) {
                UUID vendettaId = state.getUUID(TAG_VENDETTA_UUID);
                Entity entity = level.getEntity(vendettaId);
                if (entity instanceof LivingEntity living && LlamaModule.isValidRetaliationTarget(llama, living)) {
                    if (living.distanceToSqr(llama) <= VENDETTA_REACQUIRE_RANGE * VENDETTA_REACQUIRE_RANGE) {
                        llama.setTarget(living);
                        persistVendettaIfChanged(llama, state, vendettaId);
                        return;
                    }
                } else {
                    clearVendetta(llama, state);
                }
            }
        } else {
            LivingEntity lastAttacker = llama.getLastHurtByMob();
            if (LlamaModule.isValidRetaliationTarget(llama, lastAttacker)) {
                llama.setTarget(lastAttacker);
                persistVendettaIfChanged(llama, state, lastAttacker.getUUID());
                return;
            }
        }
        setActionState(llama, false, false, false);
    }

    /**
     * Fires a high-velocity {@link LlamaSpit} projectile directly out of the 6-barrel minigun muzzle.
     */
    public static LlamaSpit fireMinigunSpit(ServerLevel level, Llama llama, LivingEntity target, int shotIndex) {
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

        // Crisp alternating rapid-fire audio & throttled muzzle particles to stay silky under mass barrages
        if ((shotIndex & 1) == 0) {
            float pitch = 1.45f + (llama.getRandom().nextFloat() - 0.5f) * 0.2f;
            level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                    SoundEvents.LLAMA_SPIT, SoundSource.HOSTILE, 0.75f, pitch);
            level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 1, 0.06, 0.06, 0.06, 0.01);
        } else {
            level.playSound(null, llama.getX(), llama.getY(), llama.getZ(),
                    SoundEvents.DISPENSER_DISPENSE, SoundSource.HOSTILE, 0.35f, 1.85f);
        }
        if ((shotIndex % 3) == 0) {
            level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 1, 0.04, 0.04, 0.04, 0.01);
        }
        return spit;
    }

    /**
     * Handles impact of a Minigun Llama spit bullet:
     * <ul>
     *   <li>If blocked by a raised shield, shreds shield durability heavily (vanilla ignores damage &lt; 3.0).</li>
     *   <li>If unblocked, bypasses vanilla 20-tick i-frame lockout, sets 2-tick i-frames, and shreds worn armor
     *       durability without touching weapons/tools in hand.</li>
     *   <li>Discards the projectile cleanly after 1 hit.</li>
     * </ul>
     */
    public static boolean handleSpitImpact(Llama llama, LlamaSpit spit, Entity target) {
        if (target == llama) {
            return true;
        }
        if (!spit.level().isClientSide) {
            DamageSource source = spit.damageSources().mobProjectile(spit, llama);
            boolean blockedByShield = target instanceof LivingEntity living && living.isDamageSourceBlocked(source);

            if (!blockedByShield && target instanceof LivingEntity living
                    && living.invulnerableTime > POST_HIT_IFRAME_TICKS) {
                living.invulnerableTime = 0;
            }
            boolean hit = target.hurt(source, SPIT_DAMAGE);
            if (target instanceof LivingEntity living) {
                if (blockedByShield && !living.isInvulnerableTo(source)) {
                    shredRaisedShield(living);
                } else if (hit && living.isAlive()) {
                    living.invulnerableTime = POST_HIT_IFRAME_TICKS;
                    shredWornArmor(living);
                }
            }
            spit.discard();
        }
        return true;
    }

    static void shredRaisedShield(LivingEntity target) {
        if (target instanceof Player player && player.getAbilities().instabuild) {
            return;
        }
        ItemStack activeShield = target.getUseItem();
        if (activeShield.isEmpty() || !activeShield.is(Items.SHIELD)) {
            return;
        }
        InteractionHand usedHand = target.getUsedItemHand();
        activeShield.hurtAndBreak(SHIELD_DURABILITY_DAMAGE, target, entity -> entity.broadcastBreakEvent(usedHand));
        if (activeShield.isEmpty()) {
            target.setItemSlot(
                    usedHand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND,
                    ItemStack.EMPTY
            );
            target.stopUsingItem();
            target.playSound(SoundEvents.SHIELD_BREAK, 0.8f, 0.8f + target.getRandom().nextFloat() * 0.4f);
        }
    }

    static void shredWornArmor(LivingEntity target) {
        if (target instanceof Player player && player.getAbilities().instabuild) {
            return;
        }
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack piece = target.getItemBySlot(slot);
            if (!piece.isEmpty() && piece.isDamageableItem()) {
                piece.hurtAndBreak(ARMOR_EXTRA_DURABILITY_DAMAGE, target, entity -> entity.broadcastBreakEvent(slot));
            }
        }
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
                    ParticleTypes.SMOKE,
                    spit.getX(), spit.getY(), spit.getZ(),
                    0.0, 0.0, 0.0
            );
        }
    }

    public static boolean isMobMinigunLlama(Mob mob) {
        return mob instanceof IsDeathMobData data && MinigunLlamaModule.ID.equals(data.isdeath$getModuleId());
    }
}
