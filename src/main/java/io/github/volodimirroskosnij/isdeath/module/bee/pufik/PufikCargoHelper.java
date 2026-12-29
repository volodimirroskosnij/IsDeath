package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Pure deterministic cargo math, 3D oriented bounding-box (OBB) side-chest hit testing,
 * bit-packed sync encoding, and persistent per-side container storage for {@link PufikBeeModule}.
 */
public final class PufikCargoHelper {

    public static final int MAX_CHESTS_PER_SIDE = 2;
    public static final int MAX_TOTAL_CHESTS = 4;
    public static final int SINGLE_CHEST_SLOTS = 27;
    public static final int DOUBLE_CHEST_SLOTS = 54;
    public static final double SPEED_PENALTY_PER_CHEST = 0.15;
    public static final double MIN_SPEED_MULTIPLIER = 1.0 - MAX_TOTAL_CHESTS * SPEED_PENALTY_PER_CHEST;

    public static final double CHEST_LOCAL_INNER_X = 0.72;
    public static final double CHEST_LOCAL_OUTER_X = 1.52;
    public static final double CHEST_LOCAL_MIN_Y = 0.55;
    public static final double CHEST_LOCAL_MAX_Y = 1.55;
    public static final double SINGLE_CHEST_HALF_Z = 0.52;
    public static final double DOUBLE_CHEST_HALF_Z = 0.92;
    private static final double BODY_OCCLUDE_HALF_X = CHEST_LOCAL_INNER_X;
    private static final double BODY_OCCLUDE_MIN_Y = 0.50;
    private static final double BODY_OCCLUDE_MAX_Y = 2.25;
    private static final double BODY_OCCLUDE_HALF_Z = 1.25;
    private static final double MAX_RAY_DISTANCE = 6.5;

    /**
     * Model-pixel geometry constants shared between {@code PufikCargoChestLayer} and unit tests
     * guaranteeing zero overlap with vanilla {@code BeeModel}'s flapping wings (pivot {@code x=±1.5, y=-4.0},
     * max downstroke {@code 27°}).
     */
    public static final float MODEL_CHEST_INNER_X = 3.55f;
    public static final float MODEL_CHEST_DEPTH_X = 2.0f;
    public static final float MODEL_CHEST_TOP_Y = -0.6f;
    public static final float MODEL_CHEST_LID_HEIGHT_Y = 0.7f;
    public static final float MAX_LID_OPEN_ANGLE_DEG = 75.0f;
    public static final float LID_OPEN_STEP_PER_TICK = 0.10f;

    private PufikCargoHelper() {
    }

    public static int clampSideChestCount(int count) {
        return Mth.clamp(count, 0, MAX_CHESTS_PER_SIDE);
    }

    public static int packChestCounts(int leftChests, int rightChests) {
        int left = clampSideChestCount(leftChests);
        int right = clampSideChestCount(rightChests);
        return (left & 0x3) | ((right & 0x3) << 2);
    }

    public static int unpackLeftChests(int packed) {
        return clampSideChestCount(packed & 0x3);
    }

    public static int unpackRightChests(int packed) {
        return clampSideChestCount((packed >>> 2) & 0x3);
    }

    public static int computeSlotCount(int sideChestCount) {
        int clamped = clampSideChestCount(sideChestCount);
        if (clamped == 1) {
            return SINGLE_CHEST_SLOTS;
        }
        if (clamped == 2) {
            return DOUBLE_CHEST_SLOTS;
        }
        return 0;
    }

    /**
     * Computes movement speed multiplier for {@code 0..4} equipped chests:
     * {@code 1.00, 0.85, 0.70, 0.55, 0.40}.
     */
    public static double computeChestSpeedMultiplier(int totalChests) {
        int clamped = Mth.clamp(totalChests, 0, MAX_TOTAL_CHESTS);
        return Math.max(MIN_SPEED_MULTIPLIER, 1.0 - clamped * SPEED_PENALTY_PER_CHEST);
    }

    /**
     * Transforms a world-space offset (or direction) into Pufik's body-local frame:
     * {@code x = localLeft (+ left, - right)}, {@code y = worldY}, {@code z = localForward (+ head, - stinger)}.
     */
    public static Vec3 toLocalBeeSpace(Vec3 worldVector, float bodyYawDeg) {
        double rad = Math.toRadians(bodyYawDeg);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        // Forward = (-sin, 0, cos), Left = (cos, 0, sin)
        double localLeft = worldVector.x * cos + worldVector.z * sin;
        double localForward = -worldVector.x * sin + worldVector.z * cos;
        return new Vec3(localLeft, worldVector.y, localForward);
    }

    /**
     * Raycasts a player's aim (and optional interaction hit offset) against the rotated 3D side-chest
     * boxes on Pufik's left and right flanks. Returns the struck installed chest side, or {@code null}
     * if the player clicked Pufik's back, head, saddle, or an empty flank.
     */
    @Nullable
    public static PufikChestSide raycastInstalledChestSide(
            Vec3 beePos,
            float bodyYawDeg,
            double bobOffsetY,
            int leftChests,
            int rightChests,
            Vec3 rayOrigin,
            Vec3 rayDir,
            @Nullable Vec3 relHit
    ) {
        int left = clampSideChestCount(leftChests);
        int right = clampSideChestCount(rightChests);
        if (left == 0 && right == 0) {
            return null;
        }

        Vec3 localOrigin = toLocalBeeSpace(rayOrigin.subtract(beePos), bodyYawDeg);
        Vec3 localDir = toLocalBeeSpace(rayDir, bodyYawDeg);

        // Intersect the solid bee body so aiming from an empty flank NEVER shoots through the bee
        // to open a hidden chest strapped to the opposite flank!
        double tBody = intersectRayBox(
                localOrigin, localDir,
                -BODY_OCCLUDE_HALF_X, BODY_OCCLUDE_HALF_X,
                BODY_OCCLUDE_MIN_Y + bobOffsetY, BODY_OCCLUDE_MAX_Y + bobOffsetY,
                -BODY_OCCLUDE_HALF_Z, BODY_OCCLUDE_HALF_Z
        );
        double maxAllowedT = tBody >= 0.0 ? Math.min(MAX_RAY_DISTANCE, tBody + 0.05) : MAX_RAY_DISTANCE;

        double bestT = Double.MAX_VALUE;
        PufikChestSide hitSide = null;

        if (left > 0) {
            double halfZ = left >= 2 ? DOUBLE_CHEST_HALF_Z : SINGLE_CHEST_HALF_Z;
            double t = intersectRayBox(
                    localOrigin, localDir,
                    CHEST_LOCAL_INNER_X, CHEST_LOCAL_OUTER_X,
                    CHEST_LOCAL_MIN_Y + bobOffsetY, CHEST_LOCAL_MAX_Y + bobOffsetY,
                    -halfZ, halfZ
            );
            if (t >= 0.0 && t <= maxAllowedT && t < bestT) {
                bestT = t;
                hitSide = PufikChestSide.LEFT;
            }
        }

        if (right > 0) {
            double halfZ = right >= 2 ? DOUBLE_CHEST_HALF_Z : SINGLE_CHEST_HALF_Z;
            double t = intersectRayBox(
                    localOrigin, localDir,
                    -CHEST_LOCAL_OUTER_X, -CHEST_LOCAL_INNER_X,
                    CHEST_LOCAL_MIN_Y + bobOffsetY, CHEST_LOCAL_MAX_Y + bobOffsetY,
                    -halfZ, halfZ
            );
            if (t >= 0.0 && t <= maxAllowedT && t < bestT) {
                hitSide = PufikChestSide.RIGHT;
            }
        }

        if (hitSide != null) {
            return hitSide;
        }

        // Fallback for direct close-range / synthetic interactAt clicks on the flank hitbox
        if (relHit != null) {
            Vec3 localHit = toLocalBeeSpace(relHit, bodyYawDeg);
            double minY = CHEST_LOCAL_MIN_Y - 0.15 + bobOffsetY;
            double maxY = CHEST_LOCAL_MAX_Y + 0.10 + bobOffsetY;
            if (localHit.y >= minY && localHit.y <= maxY) {
                if (left > 0) {
                    double halfZ = (left >= 2 ? DOUBLE_CHEST_HALF_Z : SINGLE_CHEST_HALF_Z) + 0.12;
                    if (localHit.x >= CHEST_LOCAL_INNER_X - 0.12 && Math.abs(localHit.z) <= halfZ) {
                        return PufikChestSide.LEFT;
                    }
                }
                if (right > 0) {
                    double halfZ = (right >= 2 ? DOUBLE_CHEST_HALF_Z : SINGLE_CHEST_HALF_Z) + 0.12;
                    if (localHit.x <= -(CHEST_LOCAL_INNER_X - 0.12) && Math.abs(localHit.z) <= halfZ) {
                        return PufikChestSide.RIGHT;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Smoothly advances a normalized chest-lid openness value in {@code [0, 1]} toward open or closed
     * over {@code dtTicks} ticks, matching vanilla chest open/close duration (10 ticks = 0.5 s).
     */
    public static float stepLidProgress(float currentProgress, boolean open, float dtTicks) {
        float clampedCurrent = Mth.clamp(currentProgress, 0.0f, 1.0f);
        float safeDt = Mth.clamp(dtTicks, 0.0f, 2.0f);
        float delta = safeDt * LID_OPEN_STEP_PER_TICK;
        return open
                ? Math.min(1.0f, clampedCurrent + delta)
                : Math.max(0.0f, clampedCurrent - delta);
    }

    /**
     * Applies vanilla Minecraft's cubic ease-out curve ({@code 1 - (1 - t)^3}) and returns the
     * Z-axis lid hinge rotation in radians: negative for LEFT flank (lifting outer {@code +X} upward),
     * positive for RIGHT flank (lifting outer {@code -X} upward).
     */
    public static float computeLidAngleRadians(float progress, PufikChestSide side) {
        float t = Mth.clamp(progress, 0.0f, 1.0f);
        float inv = 1.0f - t;
        float eased = 1.0f - inv * inv * inv;
        float rad = eased * (float) Math.toRadians(MAX_LID_OPEN_ANGLE_DEG);
        return side == PufikChestSide.LEFT ? -rad : rad;
    }

    /**
     * Resolves strictly which flank ({@link PufikChestSide#LEFT} or {@link PufikChestSide#RIGHT}) was
     * clicked for chest placement. Never overflows to the opposite flank: if the clicked side already
     * holds 2 chests, returns {@code null}.
     */
    @Nullable
    public static PufikChestSide resolvePlacementSide(
            Vec3 beePos,
            float bodyYawDeg,
            double bobOffsetY,
            int leftChests,
            int rightChests,
            Vec3 rayOrigin,
            Vec3 rayDir,
            @Nullable Vec3 relHit,
            Vec3 playerPos
    ) {
        int left = clampSideChestCount(leftChests);
        int right = clampSideChestCount(rightChests);

        // 1. Check direct aim at either flank's 3D cargo zone
        PufikChestSide clicked = raycastInstalledChestSide(
                beePos, bodyYawDeg, bobOffsetY, MAX_CHESTS_PER_SIDE, MAX_CHESTS_PER_SIDE,
                rayOrigin, rayDir, relHit
        );

        // 2. Fall back to hit-vector projection, then player position relative to bee facing
        if (clicked == null) {
            Vec3 ref = relHit != null ? relHit : playerPos.subtract(beePos);
            Vec3 local = toLocalBeeSpace(ref, bodyYawDeg);
            clicked = local.x >= 0.0 ? PufikChestSide.LEFT : PufikChestSide.RIGHT;
        }

        if (clicked == PufikChestSide.LEFT) {
            return left < MAX_CHESTS_PER_SIDE ? PufikChestSide.LEFT : null;
        }
        return right < MAX_CHESTS_PER_SIDE ? PufikChestSide.RIGHT : null;
    }

    /**
     * Standard slab ray-AABB intersection returning entry distance {@code t >= 0}, or {@code -1.0} on miss.
     */
    static double intersectRayBox(
            Vec3 origin,
            Vec3 dir,
            double minX,
            double maxX,
            double minY,
            double maxY,
            double minZ,
            double maxZ
    ) {
        double tMin = 0.0;
        double tMax = MAX_RAY_DISTANCE;

        double[] orig = {origin.x, origin.y, origin.z};
        double[] d = {dir.x, dir.y, dir.z};
        double[] mins = {minX, minY, minZ};
        double[] maxs = {maxX, maxY, maxZ};

        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(d[axis]) < 1.0E-8) {
                if (orig[axis] < mins[axis] || orig[axis] > maxs[axis]) {
                    return -1.0;
                }
            } else {
                double invD = 1.0 / d[axis];
                double t1 = (mins[axis] - orig[axis]) * invD;
                double t2 = (maxs[axis] - orig[axis]) * invD;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                }
                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) {
                    return -1.0;
                }
            }
        }
        return tMin;
    }

    public static void saveContainerToNbt(CompoundTag state, PufikChestSide side, SimpleContainer container) {
        ListTag list = new ListTag();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.isEmpty()) {
                CompoundTag entry = new CompoundTag();
                entry.putByte("Slot", (byte) slot);
                stack.save(entry);
                list.add(entry);
            }
        }
        state.put(side.getItemsTag(), list);
    }

    public static void loadContainerFromNbt(CompoundTag state, PufikChestSide side, SimpleContainer container) {
        container.clearContent();
        if (!state.contains(side.getItemsTag(), Tag.TAG_LIST)) {
            return;
        }
        ListTag list = state.getList(side.getItemsTag(), Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getByte("Slot") & 0xFF;
            if (slot < container.getContainerSize()) {
                container.setItem(slot, ItemStack.of(entry));
            }
        }
    }

    /**
     * Live chest container bound to one flank of a {@link PufikBeeModule}, automatically playing
     * chest open/close audio, closing if the bee dies/moves away/upgrades, and persisting all edits to NBT.
     */
    public static final class PufikCargoContainer extends SimpleContainer {

        private final Bee bee;
        private final PufikChestSide side;
        private final int expectedChestCount;
        private final CompoundTag moduleState;
        private boolean loading;
        private boolean invalidated;

        public PufikCargoContainer(Bee bee, PufikChestSide side, int chestCount, CompoundTag moduleState) {
            super(computeSlotCount(chestCount));
            this.bee = bee;
            this.side = side;
            this.expectedChestCount = clampSideChestCount(chestCount);
            this.moduleState = moduleState;
            this.loading = true;
            loadContainerFromNbt(this.moduleState, this.side, this);
            this.loading = false;
            addListener(ignored -> {
                if (!this.loading && !this.invalidated) {
                    saveContainerToNbt(this.moduleState, this.side, this);
                }
            });
        }

        public int getExpectedChestCount() {
            return this.expectedChestCount;
        }

        /**
         * Permanently invalidates this container instance (used when upgrading 1->2 chests or
         * upon Pufik death) so stale viewers cannot duplicate items or overwrite newer NBT state.
         */
        public void invalidate() {
            this.invalidated = true;
            this.loading = true;
            clearContent();
            this.loading = false;
        }

        @Override
        public boolean stillValid(Player player) {
            return !this.invalidated
                    && this.bee.isAlive()
                    && !this.bee.isRemoved()
                    && PufikBeeModule.isPufikBee(this.bee)
                    && PufikBeeModule.getSideChestCount(this.bee, this.side) == this.expectedChestCount
                    && player.distanceToSqr(this.bee) <= 64.0;
        }

        @Override
        public void startOpen(Player player) {
            super.startOpen(player);
            if (!this.bee.level().isClientSide) {
                PufikBeeController.onChestViewerOpened(this.bee, this.moduleState, this.side, player);
                this.bee.level().playSound(
                        null,
                        this.bee.getX(),
                        this.bee.getY() + 1.1,
                        this.bee.getZ(),
                        SoundEvents.CHEST_OPEN,
                        SoundSource.NEUTRAL,
                        0.65f,
                        0.95f + this.bee.getRandom().nextFloat() * 0.1f
                );
            }
        }

        @Override
        public void stopOpen(Player player) {
            super.stopOpen(player);
            if (!this.invalidated) {
                saveContainerToNbt(this.moduleState, this.side, this);
            }
            if (!this.bee.level().isClientSide) {
                PufikBeeController.onChestViewerClosed(this.bee, this.moduleState, this.side, player);
                this.bee.level().playSound(
                        null,
                        this.bee.getX(),
                        this.bee.getY() + 1.1,
                        this.bee.getZ(),
                        SoundEvents.CHEST_CLOSE,
                        SoundSource.NEUTRAL,
                        0.65f,
                        0.95f + this.bee.getRandom().nextFloat() * 0.1f
                );
            }
        }
    }
}
