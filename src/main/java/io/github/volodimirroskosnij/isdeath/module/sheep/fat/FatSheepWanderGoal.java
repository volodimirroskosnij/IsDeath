package io.github.volodimirroskosnij.isdeath.module.sheep.fat;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Giant-hitbox-safe wandering goal for Fat Sheep ("Жирич").
 * Vanilla {@code WalkNodeEvaluator} frequently fails to path entities wider than 2 blocks (such as
 * Stage 2/3 sheep right after being sheared from max size on barren dirt), and vanilla
 * {@code RandomStrollGoal} stops entirely once {@code noActionTime >= 100}. This goal picks a clean
 * walkable destination and falls back to direct {@code MoveControl} steering when needed.
 */
public final class FatSheepWanderGoal extends Goal {

    private static final int RETARGET_COOLDOWN_TICKS = 15;
    private static final int MAX_WALK_TICKS = 80;

    private final Sheep sheep;
    private int cooldown;
    private int walkTicks;
    @Nullable
    private Vec3 targetPos;

    public FatSheepWanderGoal(Sheep sheep) {
        this.sheep = sheep;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!this.sheep.isAlive()
                || !FatSheepController.isMobFatSheep(this.sheep)
                || !(this.sheep.level() instanceof ServerLevel level)) {
            return false;
        }
        int eatCount = FatSheepController.getSyncedEatCount(this.sheep);
        if (FatSheepGrowthMath.isImmobile(eatCount)) {
            return false;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        this.targetPos = pickWanderTarget(level);
        if (this.targetPos == null) {
            this.cooldown = RETARGET_COOLDOWN_TICKS;
            return false;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (this.targetPos == null || !this.sheep.isAlive() || this.walkTicks >= MAX_WALK_TICKS) {
            return false;
        }
        int eatCount = FatSheepController.getSyncedEatCount(this.sheep);
        if (FatSheepGrowthMath.isImmobile(eatCount)) {
            return false;
        }
        double dx = this.targetPos.x - this.sheep.getX();
        double dz = this.targetPos.z - this.sheep.getZ();
        return (dx * dx + dz * dz) > 0.64;
    }

    @Override
    public void start() {
        this.walkTicks = 0;
        if (this.targetPos != null) {
            steerToward(this.targetPos);
        }
    }

    @Override
    public void tick() {
        this.walkTicks++;
        if (this.targetPos != null) {
            steerToward(this.targetPos);
        }
    }

    @Override
    public void stop() {
        this.targetPos = null;
        this.walkTicks = 0;
        this.cooldown = RETARGET_COOLDOWN_TICKS;
    }

    private void steerToward(Vec3 target) {
        this.sheep.getLookControl().setLookAt(target.x, this.sheep.getEyeY(), target.z, 25.0f, 25.0f);
        if (this.sheep.getBbWidth() <= 1.8f) {
            if (this.sheep.getNavigation().isDone() || this.walkTicks % 15 == 0) {
                this.sheep.getNavigation().moveTo(target.x, target.y, target.z, 1.0);
            }
            if (!this.sheep.getNavigation().isInProgress()) {
                this.sheep.getMoveControl().setWantedPosition(target.x, target.y, target.z, 1.0);
            }
        } else {
            this.sheep.getMoveControl().setWantedPosition(target.x, target.y, target.z, 1.0);
        }
    }

    @Nullable
    private Vec3 pickWanderTarget(ServerLevel level) {
        RandomSource random = this.sheep.getRandom();
        double halfWidth = this.sheep.getBbWidth() * 0.5;
        int baseY = Mth.floor(this.sheep.getY());
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * (Math.PI * 2.0);
            double dist = 2.5 + random.nextDouble() * 5.5;
            double candX = this.sheep.getX() + Math.cos(angle) * dist;
            double candZ = this.sheep.getZ() + Math.sin(angle) * dist;
            BlockPos footPos = BlockPos.containing(candX, baseY, candZ);
            if (!level.isLoaded(footPos)) {
                continue;
            }
            // Verify clear airspace at foot height and safe non-lava floor underneath
            BlockPos below = footPos.below();
            BlockState belowState = level.getBlockState(below);
            BlockState footState = level.getBlockState(footPos);
            if (belowState.isAir()
                    || belowState.getFluidState().is(Fluids.LAVA)
                    || footState.getFluidState().is(Fluids.LAVA)) {
                continue;
            }
            // Check 1 block ahead along direction so giant sheep doesn't pick a wall right in front of its face
            double probeDist = halfWidth + 0.6;
            BlockPos probe = BlockPos.containing(
                    this.sheep.getX() + Math.cos(angle) * probeDist,
                    baseY,
                    this.sheep.getZ() + Math.sin(angle) * probeDist
            );
            if (level.isLoaded(probe) && !level.getBlockState(probe).getCollisionShape(level, probe).isEmpty()) {
                continue;
            }
            return new Vec3(candX, baseY, candZ);
        }
        return null;
    }
}
