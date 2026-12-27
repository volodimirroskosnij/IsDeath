package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Aerial follow-owner AI for tamed {@link PufikBeeModule}: flies smoothly behind and above
 * the owner, avoids fluids, and teleports safely overhead if the owner travels far away.
 */
public final class PufikFollowOwnerGoal extends Goal {

    public static final double TELEPORT_DISTANCE = 28.0;
    public static final double FOLLOW_START_DISTANCE = 6.5;
    public static final double FOLLOW_STOP_DISTANCE = 4.2;
    private static final double FAST_FOLLOW_DISTANCE = 14.0;
    private static final double CLOSE_FOLLOW_SPEED = 0.34;
    private static final double FAR_FOLLOW_SPEED = 0.54;

    private final Bee bee;
    @Nullable
    private Player cachedOwner;

    public PufikFollowOwnerGoal(Bee bee) {
        this.bee = bee;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Player owner = resolveOwner();
        if (owner == null) {
            return false;
        }
        if (this.bee.distanceToSqr(owner) < FOLLOW_START_DISTANCE * FOLLOW_START_DISTANCE) {
            return false;
        }
        this.cachedOwner = owner;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        Player owner = resolveOwner();
        if (owner == null) {
            return false;
        }
        this.cachedOwner = owner;
        return this.bee.distanceToSqr(owner) > FOLLOW_STOP_DISTANCE * FOLLOW_STOP_DISTANCE;
    }

    @Override
    public void stop() {
        this.cachedOwner = null;
        this.bee.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        // Re-validate owner/staying/ridden every tick (GoalSelector runs tickRunningGoals on odd ticks
        // without re-checking canContinueToUse)
        Player owner = resolveOwner();
        if (owner == null || !(this.bee.level() instanceof ServerLevel level)) {
            stop();
            return;
        }
        this.cachedOwner = owner;

        double distSqr = this.bee.distanceToSqr(owner);
        if (distSqr > TELEPORT_DISTANCE * TELEPORT_DISTANCE) {
            if (tryTeleportNearOwner(level, owner)) {
                return;
            }
        }

        Vec3 ownerLook = owner.getLookAngle();
        Vec3 hoverTarget = new Vec3(
                owner.getX() - ownerLook.x * 3.0,
                owner.getY() + owner.getBbHeight() + 2.0,
                owner.getZ() - ownerLook.z * 3.0
        );
        if (BeeModule.isPositionNearFluid(level, hoverTarget.x, hoverTarget.y, hoverTarget.z)) {
            hoverTarget = new Vec3(owner.getX(), owner.getY() + owner.getBbHeight() + 3.2, owner.getZ());
        }

        Vec3 delta = hoverTarget.subtract(this.bee.position());
        double dist = delta.length();
        if (dist <= 0.6) {
            this.bee.setDeltaMovement(this.bee.getDeltaMovement().scale(0.75));
            return;
        }

        double speed = (dist > FAST_FOLLOW_DISTANCE ? FAR_FOLLOW_SPEED : CLOSE_FOLLOW_SPEED)
                * PufikBeeModule.getChestSpeedMultiplier(this.bee);
        Vec3 desiredVel = delta.scale(Math.min(speed, dist * 0.25) / dist);
        if (this.bee.horizontalCollision) {
            desiredVel = new Vec3(desiredVel.x, Math.max(desiredVel.y, 0.28), desiredVel.z);
        }
        if (BeeModule.isPositionNearFluid(
                level,
                this.bee.getX() + desiredVel.x,
                this.bee.getY() + desiredVel.y,
                this.bee.getZ() + desiredVel.z
        )) {
            desiredVel = new Vec3(desiredVel.x, Math.max(0.12, desiredVel.y), desiredVel.z);
        }

        Vec3 current = this.bee.getDeltaMovement();
        Vec3 next = new Vec3(
                Mth.lerp(0.28, current.x, desiredVel.x),
                Mth.lerp(0.28, current.y, desiredVel.y),
                Mth.lerp(0.28, current.z, desiredVel.z)
        );
        this.bee.setDeltaMovement(next);
        this.bee.getLookControl().setLookAt(owner, 30.0f, 30.0f);
        if (next.horizontalDistanceSqr() > 1e-4) {
            float targetYaw = (float) (Mth.atan2(next.z, next.x) * (180.0 / Math.PI)) - 90.0f;
            float smoothYaw = Mth.rotLerp(0.22f, this.bee.getYRot(), targetYaw);
            this.bee.setYRot(smoothYaw);
            this.bee.setYBodyRot(smoothYaw);
            this.bee.setYHeadRot(smoothYaw);
        }
    }

    private boolean tryTeleportNearOwner(ServerLevel level, Player owner) {
        double[][] offsets = {
                {0.0, 3.0, 0.0},
                {3.5, 2.5, 0.0},
                {-3.5, 2.5, 0.0},
                {0.0, 2.5, 3.5},
                {0.0, 2.5, -3.5},
                {0.0, 5.0, 0.0}
        };
        for (double[] off : offsets) {
            double tx = owner.getX() + off[0];
            double ty = owner.getY() + owner.getBbHeight() + off[1];
            double tz = owner.getZ() + off[2];
            BlockPos pos = BlockPos.containing(tx, ty, tz);
            if (!level.isLoaded(pos) || BeeModule.isPositionNearFluid(level, tx, ty, tz)) {
                continue;
            }
            AABB shifted = this.bee.getBoundingBox().move(
                    tx - this.bee.getX(),
                    ty - this.bee.getY(),
                    tz - this.bee.getZ()
            );
            if (level.noCollision(this.bee, shifted)) {
                this.bee.moveTo(tx, ty, tz, owner.getYRot(), 0.0f);
                this.bee.setDeltaMovement(Vec3.ZERO);
                this.bee.getNavigation().stop();
                return true;
            }
        }
        return false;
    }

    @Nullable
    private Player resolveOwner() {
        if (!PufikBeeModule.isTamed(this.bee)
                || PufikBeeModule.isStaying(this.bee)
                || this.bee.isVehicle()
                || !(this.bee.level() instanceof ServerLevel level)
                || !(this.bee instanceof IsDeathMobData data)) {
            return null;
        }
        CompoundTag state = data.isdeath$getModuleState();
        return PufikBeeController.findOnlineOwner(level, state);
    }
}
