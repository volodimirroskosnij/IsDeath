package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Ground follow-owner AI for tamed {@link MagnetChickenModule} chickens:
 * follows their online owner closely and safely teleports beside them if they fall far behind
 * in the same dimension, while standing calmly in place whenever the owner is offline.
 */
public final class MagnetFollowOwnerGoal extends Goal {

    private static final double MOVE_SPEED = 1.3;

    private final Chicken chicken;
    @Nullable
    private ServerPlayer owner;
    private int recalcTicks;

    public MagnetFollowOwnerGoal(Chicken chicken) {
        this.chicken = chicken;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        ServerPlayer found = resolveOnlineOwner();
        if (found == null) {
            return false;
        }
        double startSqr = MagnetChickenMath.FOLLOW_START_DIST * MagnetChickenMath.FOLLOW_START_DIST;
        if (this.chicken.distanceToSqr(found) < startSqr) {
            return false;
        }
        this.owner = found;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        ServerPlayer found = resolveOnlineOwner();
        if (found == null) {
            return false;
        }
        this.owner = found;
        double stopSqr = MagnetChickenMath.FOLLOW_STOP_DIST * MagnetChickenMath.FOLLOW_STOP_DIST;
        return this.chicken.distanceToSqr(found) > stopSqr;
    }

    @Override
    public void start() {
        this.recalcTicks = 0;
    }

    @Override
    public void stop() {
        this.owner = null;
        this.chicken.getNavigation().stop();
    }

    @Override
    public void tick() {
        ServerPlayer currentOwner = resolveOnlineOwner();
        if (currentOwner == null || !(this.chicken.level() instanceof ServerLevel level)) {
            stop();
            return;
        }
        this.owner = currentOwner;
        this.chicken.getLookControl().setLookAt(currentOwner, 24.0f, 24.0f);
        if (--this.recalcTicks > 0) {
            return;
        }
        this.recalcTicks = 8;

        double tpSqr = MagnetChickenMath.FOLLOW_TELEPORT_DIST * MagnetChickenMath.FOLLOW_TELEPORT_DIST;
        if (this.chicken.distanceToSqr(currentOwner) >= tpSqr) {
            tryTeleportNearOwner(level, this.chicken, currentOwner);
        } else {
            this.chicken.getNavigation().moveTo(currentOwner, MOVE_SPEED);
        }
    }

    @Nullable
    private ServerPlayer resolveOnlineOwner() {
        if (!MagnetChickenModule.isTamed(this.chicken)
                || !(this.chicken.level() instanceof ServerLevel level)) {
            return null;
        }
        return MagnetChickenController.findOnlineOwnerInLevel(level, this.chicken);
    }

    static boolean tryTeleportNearOwner(ServerLevel level, Chicken chicken, ServerPlayer owner) {
        BlockPos origin = owner.blockPosition();
        for (int attempt = 0; attempt < 12; attempt++) {
            int dx = chicken.getRandom().nextInt(5) - 2;
            int dy = chicken.getRandom().nextInt(3) - 1;
            int dz = chicken.getRandom().nextInt(5) - 2;
            if (Math.abs(dx) < 1 && Math.abs(dz) < 1) {
                continue;
            }
            BlockPos target = origin.offset(dx, dy, dz);
            if (isSafeStandingSpot(level, target)) {
                chicken.moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5,
                        owner.getYRot(), 0.0f);
                chicken.resetFallDistance();
                chicken.setDeltaMovement(Vec3.ZERO);
                chicken.getNavigation().stop();
                return true;
            }
        }
        return false;
    }

    static boolean isSafeStandingSpot(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockState below = level.getBlockState(pos.below());
        BlockState at = level.getBlockState(pos);
        if (!below.isSolidRender(level, pos.below())) {
            return false;
        }
        if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.below()).isEmpty()) {
            return false;
        }
        return at.getCollisionShape(level, pos).isEmpty();
    }
}
