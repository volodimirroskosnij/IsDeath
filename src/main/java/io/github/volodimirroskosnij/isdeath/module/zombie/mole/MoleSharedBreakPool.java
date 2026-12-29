package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Coordinates shared per-block mining damage across multiple Mole zombies per world
 * and tracks recently carved upward staircase steps so Moles reliably climb what they dug.
 */
public final class MoleSharedBreakPool {

    public static final double MINING_FEEDBACK_PLAYER_RANGE = 32.0;
    public static final double MINING_FEEDBACK_PLAYER_RANGE_SQR =
            MINING_FEEDBACK_PLAYER_RANGE * MINING_FEEDBACK_PLAYER_RANGE;

    public enum BreakOutcome {
        IN_PROGRESS,
        BROKEN,
        CANCELLED
    }

    private static final int MAX_CARVED_STEPS_PER_LEVEL = 512;

    private static final class SharedEntry {
        final int primaryMobId;
        final long createdTick;
        final IntOpenHashSet contributors = new IntOpenHashSet(4);
        float progress;
        int lastCrackStage = -1;

        SharedEntry(int primaryMobId, long createdTick) {
            this.primaryMobId = primaryMobId;
            this.createdTick = createdTick;
        }
    }

    private static final class CarvedStepRing {
        final LongOpenHashSet set = new LongOpenHashSet();
        final LongArrayFIFOQueue order = new LongArrayFIFOQueue();

        void add(long key) {
            if (!set.add(key)) {
                return;
            }
            order.enqueue(key);
            while (order.size() > MAX_CARVED_STEPS_PER_LEVEL) {
                set.remove(order.dequeueLong());
            }
        }

        boolean contains(long key) {
            return set.contains(key);
        }

        void remove(long key) {
            set.remove(key);
        }
    }

    private static final Map<ServerLevel, Long2ObjectMap<SharedEntry>> POOLS = new WeakHashMap<>();
    private static final Map<ServerLevel, CarvedStepRing> CARVED_STEPS = new WeakHashMap<>();

    private MoleSharedBreakPool() {
    }

    public static void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            POOLS.remove(level);
            CARVED_STEPS.remove(level);
        }
    }

    public static boolean isReadyToBreak(float totalProgress, long elapsedTicks) {
        return totalProgress >= 1.0f && elapsedTicks >= MoleBreakExecutor.MIN_BREAK_TICKS - 1L;
    }

    public static void markCarvedUpStep(ServerLevel level, BlockPos stepPos) {
        CARVED_STEPS.computeIfAbsent(level, ignored -> new CarvedStepRing()).add(stepPos.asLong());
    }

    public static boolean isCarvedUpStep(ServerLevel level, BlockPos stepPos) {
        CarvedStepRing ring = CARVED_STEPS.get(level);
        return ring != null && ring.contains(stepPos.asLong());
    }

    public static void removeCarvedUpStep(ServerLevel level, BlockPos stepPos) {
        CarvedStepRing ring = CARVED_STEPS.get(level);
        if (ring != null) {
            ring.remove(stepPos.asLong());
        }
    }

    public static boolean hasPlayerWithin(ServerLevel level, BlockPos pos, double maxDistSqr) {
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 0.5;
        double z = pos.getZ() + 0.5;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, y, z) <= maxDistSqr) {
                return true;
            }
        }
        return false;
    }

    public static BreakOutcome contributeAndAdvance(
            ServerLevel level,
            Mob mob,
            BlockPos pos,
            float deltaProgress
    ) {
        Long2ObjectMap<SharedEntry> map = POOLS.computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
        long key = pos.asLong();
        long gameTime = level.getGameTime();

        SharedEntry entry = map.get(key);
        if (entry == null) {
            entry = new SharedEntry(mob.getId(), gameTime);
            map.put(key, entry);
        }

        entry.contributors.add(mob.getId());
        entry.progress += deltaProgress;

        long elapsedTicks = gameTime - entry.createdTick;
        boolean playerNearby = hasPlayerWithin(level, pos, MINING_FEEDBACK_PLAYER_RANGE_SQR);
        if (isReadyToBreak(entry.progress, elapsedTicks)) {
            map.remove(key);
            if (entry.lastCrackStage >= 0) {
                level.destroyBlockProgress(entry.primaryMobId, pos, -1);
            }
            BlockState current = level.getBlockState(pos);
            if (current.isAir()) {
                return BreakOutcome.CANCELLED;
            }
            // Never delete a player's Shulker Box and its 27 slots of contents: drop it intact instead
            if (current.getBlock() instanceof ShulkerBoxBlock) {
                return level.destroyBlock(pos, true, mob) ? BreakOutcome.BROKEN : BreakOutcome.CANCELLED;
            }
            if (playerNearby) {
                return level.destroyBlock(pos, false, mob) ? BreakOutcome.BROKEN : BreakOutcome.CANCELLED;
            }
            if (level.removeBlock(pos, false)) {
                level.gameEvent(mob, GameEvent.BLOCK_DESTROY, pos);
                return BreakOutcome.BROKEN;
            }
            return BreakOutcome.CANCELLED;
        }

        int crackStage = MoleMiningController.computeCrackStage(entry.progress);
        if (playerNearby && crackStage != entry.lastCrackStage) {
            entry.lastCrackStage = crackStage;
            level.destroyBlockProgress(entry.primaryMobId, pos, crackStage);
        }
        return BreakOutcome.IN_PROGRESS;
    }

    public static void releaseContributor(ServerLevel level, int mobId, @Nullable BlockPos pos) {
        if (pos == null) {
            return;
        }
        Long2ObjectMap<SharedEntry> map = POOLS.get(level);
        if (map == null) {
            return;
        }
        long key = pos.asLong();
        SharedEntry entry = map.get(key);
        if (entry == null) {
            return;
        }
        entry.contributors.remove(mobId);
        if (entry.contributors.isEmpty()) {
            map.remove(key);
            if (entry.lastCrackStage >= 0) {
                level.destroyBlockProgress(entry.primaryMobId, pos, -1);
            }
        }
    }
}
