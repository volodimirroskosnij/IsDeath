package io.github.volodimirroskosnij.isdeath.module.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * State machine for Kamikaze Camel:
 * sleeps in sitting pose until a Survival/Adventure player enters 20-block line of sight,
 * then wakes instantly, leaps ballistically toward the nearest player, and detonates.
 */
public final class KamikazeController {

    public static final double KAMIKAZE_MAX_HEALTH = 1.0;
    public static final double DETECTION_RANGE = 20.0;
    public static final double DETECTION_RANGE_SQR = DETECTION_RANGE * DETECTION_RANGE;
    public static final int PLAYER_SCAN_INTERVAL_TICKS = 4;
    public static final double DETONATE_CONTACT_RANGE = 2.5;
    public static final double DETONATE_CONTACT_RANGE_SQR = DETONATE_CONTACT_RANGE * DETONATE_CONTACT_RANGE;
    public static final int MIN_LEAP_TICKS_BEFORE_IMPACT = 3;
    public static final int MAX_LEAP_TICKS = 60;
    public static final double FLAT_LEAP_MAX_DELTA_Y = 1.0;
    public static final double FLAT_LEAP_SPEED = 1.45;
    public static final double FLAT_LEAP_INITIAL_LIFT_VY = 0.22;

    private static final double AIR_HORIZ_DRAG = 0.91;
    private static final double AIR_VERT_DRAG = 0.98;
    private static final double GRAVITY_PER_TICK = 0.08;
    private static final double MIN_LEAP_VY = 0.42;
    private static final double MAX_LEAP_VY = 1.25;
    private static final double MAX_LEAP_HORIZ_SPEED = 2.25;
    private static final int SADDLE_SLOT_INDEX = 400;

    private KamikazeController() {
    }

    static KamikazeRuntimeState getOrCreateState(Mob mob) {
        if (mob instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof KamikazeRuntimeState existing) {
                return existing;
            }
            KamikazeRuntimeState created = new KamikazeRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new KamikazeRuntimeState();
    }

    public static boolean isLeaping(Mob mob) {
        if (mob instanceof IsDeathMobData data && data.isdeath$getRuntimeData() instanceof KamikazeRuntimeState state) {
            return state.phase == KamikazeRuntimeState.Phase.LEAPING;
        }
        return false;
    }

    public static boolean isSleeping(Mob mob) {
        return !isLeaping(mob);
    }

    /**
     * Returns {@code true} when {@code source} is allowed to trigger Kamikaze detonation on hit:
     * any damage/projectile originating from a {@link Player} (including 0-damage snowballs and eggs),
     * excluding invulnerability-bypassing sources like {@code /kill} and the void.
     */
    public static boolean isPlayerTriggerSource(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        return source.getEntity() instanceof Player;
    }

    /**
     * Returns {@code true} when target is on the same height level ({@code |deltaY| <= 1.0}) so Kamikaze
     * should execute a straight flat dash instead of a high parabolic arc.
     */
    public static boolean isFlatLeap(Vec3 from, Vec3 to) {
        return Math.abs(to.y - from.y) <= FLAT_LEAP_MAX_DELTA_Y;
    }

    /**
     * Computes the straight-line cruise velocity and duration (in ticks) for a same-Y flat dash.
     */
    public static Vec3 computeFlatLeapVelocity(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double deltaY = to.y - from.y;
        double horizDist = Math.hypot(dx, dz);
        if (horizDist <= 1e-4) {
            return Vec3.ZERO;
        }
        int cruiseTicks = computeFlatLeapTicks(horizDist);
        double vx = (dx / horizDist) * FLAT_LEAP_SPEED;
        double vz = (dz / horizDist) * FLAT_LEAP_SPEED;
        double vy = Math.abs(deltaY) > 1e-3 ? Mth.clamp(deltaY / cruiseTicks, -0.15, 0.15) : 0.0;
        return new Vec3(vx, vy, vz);
    }

    public static int computeFlatLeapTicks(double horizDist) {
        return Mth.clamp((int) Math.ceil(horizDist / FLAT_LEAP_SPEED) + 2, 4, 20);
    }

    /**
     * Solves discrete Minecraft air-drag + gravity kinematics for a ballistic leap from {@code from} to {@code to}.
     */
    public static Vec3 computeLeapVelocity(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double deltaY = to.y - from.y;
        double horizDist = Math.hypot(dx, dz);

        int flightTicks = Mth.clamp((int) Math.round(8.0 + horizDist * 0.8), 10, 26);

        double horizFactor = 0.0;
        double hDecay = 1.0;
        double vertFactor = 0.0;
        double vDecay = 1.0;
        double gravDrop = 0.0;
        double gravVel = 0.0;
        for (int t = 0; t < flightTicks; t++) {
            horizFactor += hDecay;
            hDecay *= AIR_HORIZ_DRAG;
            vertFactor += vDecay;
            vDecay *= AIR_VERT_DRAG;
            gravDrop += gravVel;
            gravVel = (gravVel - GRAVITY_PER_TICK) * AIR_VERT_DRAG;
        }

        double vh = horizDist > 1e-4 ? Math.min(MAX_LEAP_HORIZ_SPEED, horizDist / horizFactor) : 0.0;
        double vx = horizDist > 1e-4 ? (dx / horizDist) * vh : 0.0;
        double vz = horizDist > 1e-4 ? (dz / horizDist) * vh : 0.0;
        double vy = Mth.clamp((deltaY - gravDrop) / vertFactor, MIN_LEAP_VY, MAX_LEAP_VY);
        return new Vec3(vx, vy, vz);
    }

    public static void onAttach(Camel camel, CompoundTag state, boolean initialSpawn) {
        AttributeInstance maxHealth = camel.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(KAMIKAZE_MAX_HEALTH);
        }
        camel.setHealth((float) KAMIKAZE_MAX_HEALTH);
        camel.setCanPickUpLoot(false);
        sanitizeEquipmentAndRiders(camel);

        KamikazeRuntimeState runtime = getOrCreateState(camel);
        runtime.phase = KamikazeRuntimeState.Phase.SLEEPING;
        runtime.leapTicks = 0;
        runtime.nextScanTick = -1L;
        runtime.detonated = false;
        runtime.flatDash = false;
        runtime.flatDashTicks = 0;
        runtime.flatCruiseVelocity = Vec3.ZERO;
        runtime.targetPlayerId = null;

        camel.setNoGravity(false);
        camel.getNavigation().stop();
        camel.setDashing(false);
        forceSleepPose(camel);
    }

    @Nullable
    public static Boolean handleHurt(Camel camel, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return null;
        }
        KamikazeRuntimeState runtime = getOrCreateState(camel);
        if (runtime.detonated || !camel.isAlive()) {
            return Boolean.FALSE;
        }
        if (isPlayerTriggerSource(source)) {
            if (camel.level() instanceof ServerLevel serverLevel) {
                detonate(serverLevel, camel, runtime);
            }
            return Boolean.TRUE;
        }
        return Boolean.FALSE;
    }

    public static void tick(Camel camel, CompoundTag state) {
        if (!(camel.level() instanceof ServerLevel level)) {
            return;
        }
        KamikazeRuntimeState runtime = getOrCreateState(camel);
        if (runtime.detonated || !camel.isAlive()) {
            return;
        }

        sanitizeEquipmentAndRiders(camel);
        if (camel.getHealth() > (float) KAMIKAZE_MAX_HEALTH) {
            camel.setHealth((float) KAMIKAZE_MAX_HEALTH);
        }

        if (runtime.phase == KamikazeRuntimeState.Phase.SLEEPING) {
            tickSleeping(level, camel, runtime);
        } else {
            tickLeaping(level, camel, runtime);
        }
    }

    private static void tickSleeping(ServerLevel level, Camel camel, KamikazeRuntimeState runtime) {
        if (!camel.isCamelSitting() || camel.getPose() != Pose.SITTING) {
            forceSleepPose(camel);
        }
        camel.getNavigation().stop();
        if (camel.isDashing()) {
            camel.setDashing(false);
        }
        if (camel.onGround()) {
            Vec3 motion = camel.getDeltaMovement();
            if (motion.x != 0.0 || motion.z != 0.0) {
                camel.setDeltaMovement(0.0, motion.y, 0.0);
            }
        }

        long tick = camel.tickCount;
        if (runtime.nextScanTick >= 0L && tick < runtime.nextScanTick) {
            return;
        }
        runtime.nextScanTick = tick + PLAYER_SCAN_INTERVAL_TICKS;

        Player nearest = findNearestVisiblePlayer(level, camel);
        if (nearest != null) {
            wakeAndLeap(level, camel, runtime, nearest);
        }
    }

    private static void wakeAndLeap(
            ServerLevel level,
            Camel camel,
            KamikazeRuntimeState runtime,
            Player target
    ) {
        runtime.phase = KamikazeRuntimeState.Phase.LEAPING;
        runtime.leapTicks = 0;
        runtime.targetPlayerId = target.getUUID();

        camel.standUpInstantly();
        camel.getNavigation().stop();

        double dx = target.getX() - camel.getX();
        double dz = target.getZ() - camel.getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        camel.setYRot(yaw);
        camel.setYBodyRot(yaw);
        camel.setYHeadRot(yaw);
        camel.getLookControl().setLookAt(target, 180.0f, 180.0f);

        Vec3 from = camel.position();
        Vec3 to = target.position();
        Vec3 launchVelocity;
        if (isFlatLeap(from, to)) {
            double horizDist = Math.hypot(to.x - from.x, to.z - from.z);
            Vec3 cruise = computeFlatLeapVelocity(from, to);
            runtime.flatDash = true;
            runtime.flatDashTicks = computeFlatLeapTicks(horizDist);
            runtime.flatCruiseVelocity = cruise;
            // Small initial lift clears ground friction without arcing high into the sky
            launchVelocity = new Vec3(cruise.x, FLAT_LEAP_INITIAL_LIFT_VY, cruise.z);
            camel.setNoGravity(true);
        } else {
            runtime.flatDash = false;
            runtime.flatDashTicks = 0;
            runtime.flatCruiseVelocity = Vec3.ZERO;
            camel.setNoGravity(false);
            launchVelocity = computeLeapVelocity(from, to);
        }
        camel.setOnGround(false);
        camel.setDeltaMovement(launchVelocity);
        camel.hasImpulse = true;
        camel.setDashing(true);

        level.playSound(null, camel.blockPosition(), SoundEvents.CAMEL_DASH, SoundSource.HOSTILE, 1.2f, 1.15f);
        level.playSound(null, camel.blockPosition(), SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, 1.2f, 0.9f);
        level.sendParticles(
                ParticleTypes.FLAME,
                camel.getX(), camel.getY() + 1.2, camel.getZ(),
                12, 0.4, 0.4, 0.4, 0.05
        );

        if (camel.distanceToSqr(target) <= DETONATE_CONTACT_RANGE_SQR) {
            detonate(level, camel, runtime);
        }
    }

    private static void tickLeaping(ServerLevel level, Camel camel, KamikazeRuntimeState runtime) {
        runtime.leapTicks++;

        level.sendParticles(
                ParticleTypes.LARGE_SMOKE,
                camel.getX(), camel.getY() + 1.0, camel.getZ(),
                2, 0.25, 0.25, 0.25, 0.01
        );
        level.sendParticles(
                ParticleTypes.FLAME,
                camel.getX(), camel.getY() + 1.2, camel.getZ(),
                2, 0.2, 0.2, 0.2, 0.02
        );

        if (isAnySurvivalPlayerInContactRange(level, camel)) {
            detonate(level, camel, runtime);
            return;
        }

        if (runtime.flatDash) {
            if (runtime.leapTicks <= runtime.flatDashTicks) {
                camel.setNoGravity(true);
                camel.setDeltaMovement(runtime.flatCruiseVelocity);
                camel.hasImpulse = true;
            } else {
                runtime.flatDash = false;
                camel.setNoGravity(false);
            }
        }

        boolean impacted = runtime.leapTicks >= MIN_LEAP_TICKS_BEFORE_IMPACT
                && (camel.onGround() || camel.horizontalCollision || camel.isInWater());
        if (impacted || runtime.leapTicks >= MAX_LEAP_TICKS) {
            detonate(level, camel, runtime);
        }
    }

    private static void detonate(ServerLevel level, Camel camel, KamikazeRuntimeState runtime) {
        if (runtime.detonated) {
            return;
        }
        runtime.detonated = true;
        runtime.flatDash = false;
        camel.setNoGravity(false);
        boolean active = runtime.phase == KamikazeRuntimeState.Phase.LEAPING;
        KamikazeExplosionHelper.detonateCluster(level, camel, active);
    }

    @Nullable
    private static Player findNearestVisiblePlayer(ServerLevel level, Camel camel) {
        Player best = null;
        double bestDistSqr = DETECTION_RANGE_SQR;
        for (Player candidate : level.players()) {
            if (!isTargetablePlayer(candidate)) {
                continue;
            }
            double distSqr = camel.distanceToSqr(candidate);
            if (distSqr <= bestDistSqr && camel.hasLineOfSight(candidate)) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean isAnySurvivalPlayerInContactRange(ServerLevel level, Camel camel) {
        for (Player candidate : level.players()) {
            if (isTargetablePlayer(candidate) && camel.distanceToSqr(candidate) <= DETONATE_CONTACT_RANGE_SQR) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTargetablePlayer(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative();
    }

    private static void forceSleepPose(Camel camel) {
        long gameTime = camel.level().getGameTime();
        long fullSitTick = -Math.max(1L, gameTime - 41L);
        camel.setPose(Pose.SITTING);
        camel.resetLastPoseChangeTick(fullSitTick);
    }

    private static void sanitizeEquipmentAndRiders(Camel camel) {
        if (camel.isVehicle()) {
            camel.ejectPassengers();
        }
        if (camel.isLeashed()) {
            camel.dropLeash(true, false);
        }
        if (camel.isSaddled()) {
            camel.getSlot(SADDLE_SLOT_INDEX).set(ItemStack.EMPTY);
        }
    }
}
