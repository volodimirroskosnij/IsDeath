package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Progressive mining speed formulas, cooperative block-breaking execution, sound/arm feedback,
 * and NBT persistence flushing for {@link MoleModule}.
 */
final class MoleBreakExecutor {

    static final String NBT_BLOCKS_BROKEN = "blocksBroken";
    static final String NBT_ALIVE_TICKS = "aliveTicks";

    static final double BASE_IRON_PICKAXE_SPEED = 6.0;
    static final double BLOCK_BONUS_PER_BREAK = 0.001;
    static final double TIME_BONUS_PER_MINUTE = 0.01;
    static final int TICKS_PER_MINUTE = 1200;
    static final double MAX_SPEED_MULTIPLIER = 4.0;
    static final int MIN_BREAK_TICKS = 2;
    static final float MAX_PROGRESS_PER_TICK = 1.0f / MIN_BREAK_TICKS;

    static final int MINING_VISUAL_GRACE_TICKS = 5;

    private static final int HIT_FEEDBACK_INTERVAL_TICKS = 4;

    private MoleBreakExecutor() {
    }

    static double computeSpeedMultiplier(int blocksBroken, long aliveTicks) {
        int clampedBlocks = Math.max(0, blocksBroken);
        long clampedTicks = Math.max(0L, aliveTicks);
        double bonus = (clampedBlocks * BLOCK_BONUS_PER_BREAK)
                + (((double) clampedTicks / TICKS_PER_MINUTE) * TIME_BONUS_PER_MINUTE);
        return Math.min(MAX_SPEED_MULTIPLIER, Math.max(1.0, 1.0 + bonus));
    }

    static float computeDestroyProgressPerTick(float hardness, int blocksBroken, long aliveTicks) {
        if (hardness < 0.0f) {
            return 0.0f;
        }
        if (hardness == 0.0f) {
            return MAX_PROGRESS_PER_TICK;
        }
        double multiplier = computeSpeedMultiplier(blocksBroken, aliveTicks);
        double raw = (BASE_IRON_PICKAXE_SPEED * multiplier) / (hardness * 30.0);
        return (float) Math.min(MAX_PROGRESS_PER_TICK, raw);
    }

    static int computeCrackStage(float progress) {
        if (progress <= 0.0f) {
            return -1;
        }
        return Math.min(9, Mth.floor(progress * 10.0f));
    }

    static void flushStateToNbt(Mob mob, CompoundTag state) {
        if (mob instanceof IsDeathMobData data && data.isdeath$getRuntimeData() instanceof MoleRuntimeState runtime) {
            if (runtime.aliveTicksInitialized) {
                state.putLong(NBT_ALIVE_TICKS, runtime.aliveTicks);
            }
            if (runtime.blocksBrokenInitialized) {
                state.putInt(NBT_BLOCKS_BROKEN, runtime.blocksBroken);
            }
        }
    }

    static boolean mineBlockStep(
            ServerLevel level,
            Mob mob,
            CompoundTag state,
            MoleRuntimeState runtime,
            BlockPos targetPos,
            long aliveTicks
    ) {
        if (!targetPos.equals(runtime.activeBreakPos)) {
            MoleSharedBreakPool.releaseContributor(level, mob.getId(), runtime.activeBreakPos);
            runtime.activeBreakPos = targetPos.immutable();
            runtime.hitFeedbackCooldown = 0;
        }

        BlockState blockState = level.getBlockState(runtime.activeBreakPos);
        float hardness = blockState.getDestroySpeed(level, runtime.activeBreakPos);
        if (hardness < 0.0f || blockState.isAir()) {
            clearActiveBreak(level, mob, runtime);
            return false;
        }

        runtime.miningVisualUntilTick = mob.tickCount + MINING_VISUAL_GRACE_TICKS;

        mob.getLookControl().setLookAt(
                runtime.activeBreakPos.getX() + 0.5,
                runtime.activeBreakPos.getY() + 0.5,
                runtime.activeBreakPos.getZ() + 0.5,
                30.0f,
                30.0f
        );

        int blocksBroken = runtime.blocksBroken;
        float deltaProgress = computeDestroyProgressPerTick(hardness, blocksBroken, aliveTicks);

        if (runtime.hitFeedbackCooldown <= 0) {
            if (MoleSharedBreakPool.hasPlayerWithin(
                    level, runtime.activeBreakPos, MoleSharedBreakPool.MINING_FEEDBACK_PLAYER_RANGE_SQR)) {
                mob.swing(InteractionHand.MAIN_HAND);
                SoundType soundType = blockState.getSoundType();
                level.playSound(
                        null,
                        runtime.activeBreakPos,
                        soundType.getHitSound(),
                        SoundSource.BLOCKS,
                        (soundType.getVolume() + 1.0f) / 8.0f,
                        soundType.getPitch() * 0.5f
                );
            }
            runtime.hitFeedbackCooldown = HIT_FEEDBACK_INTERVAL_TICKS;
        } else {
            runtime.hitFeedbackCooldown--;
        }

        MoleSharedBreakPool.BreakOutcome outcome =
                MoleSharedBreakPool.contributeAndAdvance(level, mob, runtime.activeBreakPos, deltaProgress);

        if (outcome == MoleSharedBreakPool.BreakOutcome.BROKEN) {
            runtime.blocksBroken = blocksBroken + 1;
            state.putInt(NBT_BLOCKS_BROKEN, runtime.blocksBroken);
            runtime.activeBreakPos = null;
            runtime.hitFeedbackCooldown = 0;
            return true;
        }
        if (outcome == MoleSharedBreakPool.BreakOutcome.CANCELLED) {
            runtime.activeBreakPos = null;
            runtime.hitFeedbackCooldown = 0;
        }
        return false;
    }

    static void clearActiveBreak(ServerLevel level, Mob mob, MoleRuntimeState runtime) {
        if (runtime.activeBreakPos != null) {
            MoleSharedBreakPool.releaseContributor(level, mob.getId(), runtime.activeBreakPos);
            runtime.activeBreakPos = null;
        }
        runtime.hitFeedbackCooldown = 0;
    }
}
