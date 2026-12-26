package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.mixin.LivingEntityAccessor;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Giant peaceful flying-mount physics, synchronized rider bobbing, flower taming (1-10),
 * saddle equipping, flower healing, and state synchronization for {@link PufikBeeModule}.
 */
public final class PufikBeeController {

    public static final double FLIGHT_CRUISE_SPEED = 0.58;
    public static final double STRAFE_SPEED_RATIO = 0.75;
    public static final double VERTICAL_ASCEND_INPUT = 0.85;
    public static final double VELOCITY_RESPONSE_ALPHA = 0.38;
    public static final double HOVER_DAMPING = 0.78;

    /**
     * Exact {@code BeeModel.setupAnim} bobbing parameters:
     * {@code bone.y = 19.0F - Mth.cos(ageInTicks * 0.18F) * 0.9F}.
     * At 4.0x scale, the bare back sits at {@code 2.25} blocks and the 3D saddle cushion top sits at
     * {@code 2.4375} blocks above feet, oscillating by {@code +/- 0.225} blocks.
     * With {@code Player.getMyRidingOffset() = -0.35} and {@code PlayerRenderer} scale {@code 0.9375}
     * (seated thigh bottom at {@code +0.586} above {@code player.getY()}), these base offsets seat
     * the player's legs and waist cleanly on top of the back / saddle without sinking inside.
     */
    public static final float MODEL_BOB_FREQUENCY = 0.18f;
    public static final float MODEL_BOB_AMPLITUDE_PX = 0.9f;
    public static final double BASE_BARE_SEAT_OFFSET_BLOCKS = 2.06;
    public static final double BASE_SADDLED_SEAT_OFFSET_BLOCKS = 2.26;

    public static double getBaseSeatOffsetBlocks(boolean saddled) {
        return saddled ? BASE_SADDLED_SEAT_OFFSET_BLOCKS : BASE_BARE_SEAT_OFFSET_BLOCKS;
    }

    public static final int MIN_TAMING_FLOWERS = 1;
    public static final int MAX_TAMING_FLOWERS = 10;
    public static final float HAND_FLOWER_HEAL_AMOUNT = 30.0f;
    public static final float MEADOW_GRAZE_HEAL_AMOUNT = 15.0f;
    public static final int MEADOW_GRAZE_INTERVAL_TICKS = 80;

    public static final double MIGRATION_ALTITUDE_ABOVE_SURFACE = 42.0;
    public static final double MIGRATION_MIN_ALTITUDE = 115.0;
    public static final double MIGRATION_MAX_ALTITUDE = 185.0;
    public static final int MIN_MEADOW_REST_TICKS = 2400;
    public static final int MAX_MEADOW_REST_TICKS = 4800;
    public static final int MEADOW_FLOWER_THRESHOLD = 5;

    static final String TAG_TAMED = "tamed";
    static final String TAG_OWNER_UUID = "ownerUuid";
    static final String TAG_FLOWERS_REQUIRED = "flowersRequired";
    static final String TAG_FLOWERS_FED = "flowersFed";
    static final String TAG_SADDLED = "saddled";
    static final String TAG_STAYING = "staying";
    static final String TAG_FLOCK_MODE = "flockMode";
    static final String TAG_HAS_MEADOW = "hasMeadow";
    static final String TAG_MEADOW_X = "meadowX";
    static final String TAG_MEADOW_Y = "meadowY";
    static final String TAG_MEADOW_Z = "meadowZ";
    static final String TAG_MEADOW_REST_TICKS = "meadowRestTicks";
    static final String TAG_MEADOW_COOLDOWN_TICKS = "meadowCooldownTicks";
    static final String TAG_MIGRATION_DIR_X = "migrationDirX";
    static final String TAG_MIGRATION_DIR_Z = "migrationDirZ";

    static final String MODE_MIGRATING = "MIGRATING";
    static final String MODE_MEADOW_REST = "MEADOW_REST";

    private PufikBeeController() {
    }

    /**
     * Computes the exact vertical bobbing offset in world blocks matching vanilla {@code BeeModel.setupAnim},
     * phase-led by +1 tick so {@code EntityRenderer}'s {@code lerp(partialTick, yo, y)} stays locked
     * to {@code LivingEntityRenderer.getBob(entity, partialTick) = tickCount + partialTick}.
     */
    public static double computeModelBobOffsetBlocks(int tickCount, boolean groundedAndStill) {
        if (groundedAndStill) {
            return 0.0;
        }
        float cos = Mth.cos((tickCount + 1) * MODEL_BOB_FREQUENCY);
        return cos * MODEL_BOB_AMPLITUDE_PX * (PufikBeeModule.SCALE / 16.0);
    }

    /**
     * Computes wild high-altitude migration target Y above terrain, clamped below sky limit.
     */
    public static double computeMigrationAltitude(int surfaceY) {
        return Mth.clamp(
                surfaceY + MIGRATION_ALTITUDE_ABOVE_SURFACE,
                MIGRATION_MIN_ALTITUDE,
                MIGRATION_MAX_ALTITUDE
        );
    }

    public static int rollFlowersRequired(RandomSource random) {
        return MIN_TAMING_FLOWERS + random.nextInt(MAX_TAMING_FLOWERS - MIN_TAMING_FLOWERS + 1);
    }

    public static byte packActionFlags(boolean tamed, boolean saddled, boolean staying) {
        byte flags = 0;
        if (tamed) {
            flags |= PufikBeeModule.ACTION_FLAG_TAMED;
        }
        if (saddled) {
            flags |= PufikBeeModule.ACTION_FLAG_SADDLED;
        }
        if (staying) {
            flags |= PufikBeeModule.ACTION_FLAG_STAYING;
        }
        return flags;
    }

    public static void syncActionFlags(Bee bee, CompoundTag state) {
        if (bee instanceof IsDeathMobData data) {
            byte flags = packActionFlags(
                    state.getBoolean(TAG_TAMED),
                    state.getBoolean(TAG_SADDLED),
                    state.getBoolean(TAG_STAYING)
            );
            data.isdeath$setActionFlags(flags);
        }
    }

    public static void onAttach(Bee bee, CompoundTag state, boolean initialSpawn) {
        int required = state.getInt(TAG_FLOWERS_REQUIRED);
        if (required < MIN_TAMING_FLOWERS || required > MAX_TAMING_FLOWERS) {
            state.putInt(TAG_FLOWERS_REQUIRED, rollFlowersRequired(bee.getRandom()));
        }
        if (!state.contains(TAG_MIGRATION_DIR_X) || !state.contains(TAG_MIGRATION_DIR_Z)) {
            double angle = bee.getRandom().nextDouble() * Math.PI * 2.0;
            state.putDouble(TAG_MIGRATION_DIR_X, Math.cos(angle));
            state.putDouble(TAG_MIGRATION_DIR_Z, Math.sin(angle));
        }
        if (!state.contains(TAG_FLOCK_MODE)) {
            state.putString(TAG_FLOCK_MODE, MODE_MIGRATING);
        }
        syncActionFlags(bee, state);
    }

    public static boolean isOwner(CompoundTag state, Player player) {
        if (!state.getBoolean(TAG_TAMED)) {
            return false;
        }
        if (!state.hasUUID(TAG_OWNER_UUID)) {
            return true;
        }
        return state.getUUID(TAG_OWNER_UUID).equals(player.getUUID());
    }

    @Nullable
    public static Player findOnlineOwner(ServerLevel level, CompoundTag state) {
        if (!state.getBoolean(TAG_TAMED) || !state.hasUUID(TAG_OWNER_UUID)) {
            return null;
        }
        UUID ownerUuid = state.getUUID(TAG_OWNER_UUID);
        Player owner = level.getPlayerByUUID(ownerUuid);
        if (owner == null || !owner.isAlive() || owner.isSpectator()) {
            return null;
        }
        return owner;
    }

    /**
     * Pure deterministic 3D look-pitch flight velocity solver:
     * {@code W/S} flies directly along the rider's 3D view vector (including up/down pitch),
     * {@code A/D} strafes horizontally, and {@code Space} adds pure vertical lift.
     * Releasing all keys smoothly damps to a calm mid-air hover.
     */
    public static Vec3 computeFlightVelocity(
            float riderYawDeg,
            float riderPitchDeg,
            float forwardInput,
            float strafeInput,
            boolean ascendInput,
            Vec3 currentVelocity
    ) {
        double yawRad = Math.toRadians(riderYawDeg);
        double pitchRad = Math.toRadians(riderPitchDeg);
        double cosPitch = Math.cos(pitchRad);

        double lookX = -Math.sin(yawRad) * cosPitch;
        double lookY = -Math.sin(pitchRad);
        double lookZ = Math.cos(yawRad) * cosPitch;

        // Horizontal left vector matching Minecraft's xxa (+1 = left / A key)
        double leftX = Math.cos(yawRad);
        double leftZ = Math.sin(yawRad);

        double dirX = lookX * forwardInput + leftX * strafeInput * STRAFE_SPEED_RATIO;
        double dirY = lookY * forwardInput + (ascendInput ? VERTICAL_ASCEND_INPUT : 0.0);
        double dirZ = lookZ * forwardInput + leftZ * strafeInput * STRAFE_SPEED_RATIO;

        double len = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        if (len <= 1e-4) {
            Vec3 damped = currentVelocity.scale(HOVER_DAMPING);
            return damped.lengthSqr() < 1e-4 ? Vec3.ZERO : damped;
        }

        double scale = Math.min(1.0, len) / len;
        Vec3 targetVel = new Vec3(
                dirX * scale * FLIGHT_CRUISE_SPEED,
                dirY * scale * FLIGHT_CRUISE_SPEED,
                dirZ * scale * FLIGHT_CRUISE_SPEED
        );
        return new Vec3(
                Mth.lerp(VELOCITY_RESPONSE_ALPHA, currentVelocity.x, targetVel.x),
                Mth.lerp(VELOCITY_RESPONSE_ALPHA, currentVelocity.y, targetVel.y),
                Mth.lerp(VELOCITY_RESPONSE_ALPHA, currentVelocity.z, targetVel.z)
        );
    }

    public static InteractionResult handleInteract(
            Bee bee,
            Player player,
            InteractionHand hand,
            CompoundTag state
    ) {
        ItemStack stack = player.getItemInHand(hand);
        boolean tamed = PufikBeeModule.isTamed(bee);
        boolean saddled = PufikBeeModule.isSaddled(bee);
        boolean clientSide = bee.level().isClientSide;

        // 1. Flowers: tame wild Pufik (1-10 flowers) or heal tamed Pufik
        if (stack.is(ItemTags.FLOWERS)) {
            if (!tamed) {
                if (!clientSide && bee.level() instanceof ServerLevel serverLevel) {
                    feedWildForTaming(serverLevel, bee, player, stack, state);
                }
                return InteractionResult.sidedSuccess(clientSide);
            }
            if (bee.getHealth() < bee.getMaxHealth()) {
                if (!clientSide && bee.level() instanceof ServerLevel serverLevel) {
                    if (!player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                    bee.heal(HAND_FLOWER_HEAL_AMOUNT);
                    serverLevel.playSound(null, bee.blockPosition(), SoundEvents.GENERIC_EAT,
                            SoundSource.NEUTRAL, 0.9f, 0.95f);
                    spawnPufikAuraParticles(serverLevel, bee, ParticleTypes.HEART, 10, 0.04);
                }
                return InteractionResult.sidedSuccess(clientSide);
            }
            return InteractionResult.PASS;
        }

        // 2. Saddle: equip on tamed Pufik (enables 3D flight control + visible saddle layer)
        if (stack.is(Items.SADDLE) && tamed && !saddled) {
            if (!clientSide) {
                if (!isOwner(state, player)) {
                    return InteractionResult.PASS;
                }
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                state.putBoolean(TAG_SADDLED, true);
                syncActionFlags(bee, state);
                bee.level().playSound(null, bee.blockPosition(), SoundEvents.HORSE_SADDLE,
                        SoundSource.NEUTRAL, 0.9f, 1.0f);
            }
            return InteractionResult.sidedSuccess(clientSide);
        }

        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        // 3. Shift + right-click with empty hand: toggle stay/follow for tamed Pufik
        if (tamed && player.isShiftKeyDown() && stack.isEmpty()) {
            if (!clientSide && bee.level() instanceof ServerLevel serverLevel) {
                if (!isOwner(state, player)) {
                    return InteractionResult.PASS;
                }
                boolean nowStaying = !state.getBoolean(TAG_STAYING);
                state.putBoolean(TAG_STAYING, nowStaying);
                syncActionFlags(bee, state);
                if (nowStaying) {
                    bee.getNavigation().stop();
                    bee.setDeltaMovement(Vec3.ZERO);
                }
                serverLevel.playSound(null, bee.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                        SoundSource.NEUTRAL, 0.6f, nowStaying ? 0.8f : 1.25f);
                spawnPufikAuraParticles(serverLevel, bee, ParticleTypes.HAPPY_VILLAGER, 8, 0.02);
            }
            return InteractionResult.sidedSuccess(clientSide);
        }

        // 4. Mount tamed Pufik (only owner can mount; flying requires a saddle)
        if (tamed && !player.isShiftKeyDown() && !bee.isVehicle() && !player.isPassenger()) {
            if (!clientSide) {
                if (!isOwner(state, player)) {
                    return InteractionResult.PASS;
                }
                bee.setNoGravity(true);
                bee.getNavigation().stop();
                player.startRiding(bee);
            }
            return InteractionResult.sidedSuccess(clientSide);
        }

        return InteractionResult.PASS;
    }

    private static void feedWildForTaming(
            ServerLevel level,
            Bee bee,
            Player player,
            ItemStack stack,
            CompoundTag state
    ) {
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        int required = state.getInt(TAG_FLOWERS_REQUIRED);
        if (required < MIN_TAMING_FLOWERS || required > MAX_TAMING_FLOWERS) {
            required = rollFlowersRequired(bee.getRandom());
            state.putInt(TAG_FLOWERS_REQUIRED, required);
        }
        int fed = state.getInt(TAG_FLOWERS_FED) + 1;
        state.putInt(TAG_FLOWERS_FED, fed);

        level.playSound(null, bee.blockPosition(), SoundEvents.GENERIC_EAT,
                SoundSource.NEUTRAL, 0.9f, 1.0f);

        if (fed >= required) {
            state.putBoolean(TAG_TAMED, true);
            state.putUUID(TAG_OWNER_UUID, player.getUUID());
            state.putBoolean(TAG_STAYING, false);
            state.putBoolean(TAG_HAS_MEADOW, false);
            state.putString(TAG_FLOCK_MODE, MODE_MIGRATING);
            syncActionFlags(bee, state);
            bee.heal(HAND_FLOWER_HEAL_AMOUNT);
            level.playSound(null, bee.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.NEUTRAL, 1.1f, 1.2f);
            spawnPufikAuraParticles(level, bee, ParticleTypes.HEART, 24, 0.05);
            level.broadcastEntityEvent(bee, (byte) 7);
        } else {
            spawnPufikAuraParticles(level, bee, ParticleTypes.SMOKE, 8, 0.02);
            spawnPufikAuraParticles(level, bee, ParticleTypes.HAPPY_VILLAGER, 4, 0.02);
        }
    }

    /**
     * Spawns a visible ring + overhead crown of particles strictly OUTSIDE Pufik's 4.0x body
     * (forced delivery to nearby players so taming/healing hearts remain visible even on Minimal particles).
     */
    private static void spawnPufikAuraParticles(
            ServerLevel level,
            Bee bee,
            ParticleOptions particle,
            int count,
            double speed
    ) {
        double cx = bee.getX();
        double cy = bee.getY();
        double cz = bee.getZ();
        double crownY = cy + bee.getBbHeight() + 0.45;
        double sideY = cy + bee.getBbHeight() * 0.75;
        double ringRadius = bee.getBbWidth() * 0.75 + 0.35;

        int ringCount = Math.max(4, count * 2 / 3);
        int crownCount = Math.max(2, count - ringCount);

        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(cx, cy, cz) > 32.0 * 32.0) {
                continue;
            }
            for (int i = 0; i < ringCount; i++) {
                double angle = (Math.PI * 2.0 * i) / ringCount + bee.getRandom().nextDouble() * 0.35;
                double px = cx + Math.cos(angle) * ringRadius;
                double pz = cz + Math.sin(angle) * ringRadius;
                double py = sideY + (bee.getRandom().nextDouble() - 0.3) * 0.9;
                level.sendParticles(viewer, particle, true, px, py, pz, 1, 0.12, 0.12, 0.12, speed);
            }
            level.sendParticles(viewer, particle, true, cx, crownY, cz, crownCount, 1.1, 0.35, 1.1, speed);
        }
    }

    static PufikRuntimeState getOrCreateRuntimeState(Bee bee) {
        if (bee instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof PufikRuntimeState existing) {
                return existing;
            }
            PufikRuntimeState created = new PufikRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new PufikRuntimeState();
    }

    public static void tick(Bee bee, CompoundTag state) {
        bee.setNoGravity(true);
        bee.fallDistance = 0.0f;
        if (bee.getTarget() != null) {
            bee.setTarget(null);
        }
        if (bee.getRemainingPersistentAngerTime() > 0) {
            bee.setRemainingPersistentAngerTime(0);
        }

        // Never submerge into water, lava, or powder snow
        BeeModule.escapeFluidHazardIfSubmerged(bee);

        // Break intersecting leaves: every tick when ridden or colliding, throttled below sky ceiling otherwise
        if (bee.level() instanceof ServerLevel serverLevel) {
            if (bee.isVehicle()
                    || bee.horizontalCollision
                    || bee.verticalCollision
                    || (bee.getY() <= 125.0 && Math.floorMod(bee.tickCount + bee.getId(), 3) == 0)) {
                breakIntersectingLeaves(serverLevel, bee);
            }
        }

        if (bee.isVehicle()) {
            bee.getNavigation().stop();
            if (bee.getFirstPassenger() instanceof Player rider) {
                rider.fallDistance = 0.0f;
            }
            if (!PufikBeeModule.isSaddled(bee)) {
                Vec3 damped = bee.getDeltaMovement().scale(HOVER_DAMPING);
                bee.setDeltaMovement(damped.lengthSqr() < 1e-4 ? Vec3.ZERO : damped);
            }
            return;
        }

        if (bee.level() instanceof ServerLevel serverLevel) {
            if (PufikBeeModule.isStaying(bee) && !PufikFleeTinyBeesGoal.hasCachedThreat(serverLevel, bee, false)) {
                bee.getNavigation().stop();
                Vec3 damped = bee.getDeltaMovement().scale(HOVER_DAMPING);
                bee.setDeltaMovement(damped.lengthSqr() < 1e-4 ? Vec3.ZERO : damped);
            }
            int cooldown = state.getInt(TAG_MEADOW_COOLDOWN_TICKS);
            if (cooldown > 0) {
                state.putInt(TAG_MEADOW_COOLDOWN_TICKS, cooldown - 1);
            }
            if (bee.getHealth() < bee.getMaxHealth()
                    && Math.floorMod(bee.tickCount + bee.getId(), MEADOW_GRAZE_INTERVAL_TICKS) == 0) {
                tryGrazeNearbyFlower(serverLevel, bee);
            }
        }
    }

    public static boolean tryGrazeNearbyFlower(ServerLevel level, Bee bee) {
        BlockPos origin = bee.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -4; dy <= 1; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (level.isLoaded(cursor) && level.getBlockState(cursor).is(BlockTags.FLOWERS)) {
                        bee.heal(MEADOW_GRAZE_HEAL_AMOUNT);
                        level.playSound(null, bee.blockPosition(), SoundEvents.GENERIC_EAT,
                                SoundSource.NEUTRAL, 0.55f, 0.85f);
                        level.sendParticles(
                                ParticleTypes.HAPPY_VILLAGER,
                                bee.getX(), bee.getY() + bee.getBbHeight() * 0.65, bee.getZ(),
                                5, 0.7, 0.5, 0.7, 0.02
                        );
                        level.sendParticles(
                                ParticleTypes.FALLING_NECTAR,
                                cursor.getX() + 0.5, cursor.getY() + 0.6, cursor.getZ() + 0.5,
                                4, 0.3, 0.2, 0.3, 0.01
                        );
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Breaks any {@link BlockTags#LEAVES} intersecting or immediately blocking Pufik's 4.0x hitbox
     * (both during autonomous flight and while ridden) so it smoothly clears tree canopies.
     */
    public static int breakIntersectingLeaves(ServerLevel level, Bee bee) {
        Vec3 vel = bee.getDeltaMovement();
        boolean activeMotion = bee.isVehicle()
                || bee.horizontalCollision
                || bee.verticalCollision
                || vel.lengthSqr() > 1.0E-4;

        AABB box = bee.getBoundingBox().inflate(activeMotion ? 0.35 : 0.05);
        if (activeMotion) {
            double stepX = vel.lengthSqr() > 1.0E-4 ? vel.x * 2.0 : (bee.getX() - bee.xo) * 2.0;
            double stepY = vel.lengthSqr() > 1.0E-4 ? vel.y * 2.0 : (bee.getY() - bee.yo) * 2.0;
            double stepZ = vel.lengthSqr() > 1.0E-4 ? vel.z * 2.0 : (bee.getZ() - bee.zo) * 2.0;
            if (bee.isVehicle() && stepX * stepX + stepY * stepY + stepZ * stepZ < 0.04) {
                Vec3 look = bee.getLookAngle();
                stepX = look.x * 0.85;
                stepY = look.y * 0.5;
                stepZ = look.z * 0.85;
            }
            double clampedX = Mth.clamp(stepX, -1.2, 1.2);
            double clampedY = Mth.clamp(stepY, -1.0, 1.0);
            double clampedZ = Mth.clamp(stepZ, -1.2, 1.2);
            box = box.expandTowards(clampedX, clampedY, clampedZ);
        }

        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);

        int broken = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    if (level.isLoaded(cursor) && level.getBlockState(cursor).is(BlockTags.LEAVES)) {
                        if (level.destroyBlock(cursor, true, bee)) {
                            broken++;
                        }
                    }
                }
            }
        }
        return broken;
    }

    public static void tickRidden(Mob mob, Player rider) {
        mob.setNoGravity(true);
        mob.fallDistance = 0.0f;
        rider.fallDistance = 0.0f;
        mob.getNavigation().stop();

        float yaw = rider.getYRot();
        mob.setYRot(yaw);
        mob.yRotO = yaw;
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setXRot(Mth.clamp(rider.getXRot() * 0.35f, -30.0f, 30.0f));
    }

    public static boolean handleRiddenTravel(Mob mob, Player rider) {
        mob.setNoGravity(true);
        mob.fallDistance = 0.0f;
        rider.fallDistance = 0.0f;

        if (!mob.isControlledByLocalInstance()) {
            return false;
        }

        boolean ascend = ((LivingEntityAccessor) rider).isdeath$isJumping();
        Vec3 nextVel = computeFlightVelocity(
                rider.getYRot(),
                rider.getXRot(),
                rider.zza,
                rider.xxa,
                ascend,
                mob.getDeltaMovement()
        );
        // Prevent diving below the surface of water, lava, or powder snow
        nextVel = clampVelocityAboveFluid(mob.level(), mob.position(), nextVel);
        mob.setDeltaMovement(nextVel);
        mob.move(MoverType.SELF, nextVel);
        mob.calculateEntityAnimation(false);
        return true;
    }

    /**
     * Prevents downward flight velocity from submerging into water, lava, or powder snow.
     */
    public static Vec3 clampVelocityAboveFluid(Level level, Vec3 position, Vec3 velocity) {
        if (velocity.y < 0.0 && BeeModule.isPositionNearFluid(
                level,
                position.x + velocity.x,
                position.y + velocity.y,
                position.z + velocity.z
        )) {
            return new Vec3(velocity.x, 0.0, velocity.z);
        }
        return velocity;
    }

    public static boolean isMobPufikBee(Mob mob) {
        return mob instanceof IsDeathMobData data && PufikBeeModule.ID.equals(data.isdeath$getModuleId());
    }
}
