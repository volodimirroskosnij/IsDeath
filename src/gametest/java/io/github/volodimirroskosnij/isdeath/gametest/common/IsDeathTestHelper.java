package io.github.volodimirroskosnij.isdeath.gametest.common;

import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Shared arena-building, bot-spawning, entity/block teardown, and stress telemetry utilities
 * used across all Is Death GameTest suites.
 */
public final class IsDeathTestHelper {

    private IsDeathTestHelper() {
    }

    public static void protectBot(BotHandle bot) {
        bot.asServerPlayer().addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2400, 4, false, false));
        bot.asServerPlayer().addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2400, 4, false, false));
    }

    public static BotHandle spawnBot(
            ServerLevel level,
            String name,
            Vec3 pos,
            GameType gameMode,
            boolean protectedBuffs
    ) {
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder(name, pos)
                .gameMode(gameMode)
                .ephemeral(true)
                .build());
        if (protectedBuffs) {
            protectBot(bot);
        }
        return bot;
    }

    public static void setTrackedBlock(
            ServerLevel level,
            Map<ServerLevel, List<BlockPos>> placedByLevel,
            BlockPos pos,
            BlockState state
    ) {
        setTrackedBlock(level, placedByLevel.computeIfAbsent(level, ignored -> new ArrayList<>()), pos, state);
    }

    public static void setTrackedBlock(
            ServerLevel level,
            List<BlockPos> placed,
            BlockPos pos,
            BlockState state
    ) {
        placed.add(pos.immutable());
        level.setBlockAndUpdate(pos, state);
    }

    public static void buildFloor(
            ServerLevel level,
            List<BlockPos> placed,
            BlockPos origin,
            int dxMin,
            int dxMax,
            int dy,
            int dzMin,
            int dzMax,
            BlockState state
    ) {
        for (int dx = dxMin; dx <= dxMax; dx++) {
            for (int dz = dzMin; dz <= dzMax; dz++) {
                setTrackedBlock(level, placed, origin.offset(dx, dy, dz), state);
            }
        }
    }

    public static void buildSealedTunnelSegment(
            ServerLevel level,
            List<BlockPos> placed,
            BlockPos origin,
            int dxMin,
            int dxMax,
            int dyMin,
            int dyMax,
            int dzMin,
            int dzMax,
            BlockState shellBlock
    ) {
        for (int dx = dxMin; dx <= dxMax; dx++) {
            for (int dy = dyMin; dy <= dyMax; dy++) {
                for (int dz = dzMin; dz <= dzMax; dz++) {
                    boolean boundary = dx == dxMin || dx == dxMax
                            || dy == dyMin || dy == dyMax
                            || dz == dzMin || dz == dzMax;
                    if (boundary) {
                        setTrackedBlock(level, placed, origin.offset(dx, dy, dz), shellBlock);
                    }
                }
            }
        }
    }

    /** Builds a sealed box with explicit interior AIR so preexisting terrain does not leak in. */
    public static void buildSealedArena(
            ServerLevel level,
            List<BlockPos> placed,
            BlockPos origin,
            int dxMin,
            int dxMax,
            int dyMin,
            int dyMax,
            int dzMin,
            int dzMax,
            BlockState shellBlock
    ) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int dx = dxMin; dx <= dxMax; dx++) {
            for (int dy = dyMin; dy <= dyMax; dy++) {
                for (int dz = dzMin; dz <= dzMax; dz++) {
                    boolean boundary = dx == dxMin || dx == dxMax
                            || dy == dyMin || dy == dyMax
                            || dz == dzMin || dz == dzMax;
                    setTrackedBlock(level, placed, origin.offset(dx, dy, dz), boundary ? shellBlock : air);
                }
            }
        }
    }

    public static void discardLooseEntitiesInBox(ServerLevel level, AABB box) {
        level.getEntitiesOfClass(ItemEntity.class, box).forEach(Entity::discard);
        level.getEntitiesOfClass(ExperienceOrb.class, box).forEach(Entity::discard);
        level.getEntitiesOfClass(Projectile.class, box).forEach(Entity::discard);
        level.getEntitiesOfClass(FallingBlockEntity.class, box).forEach(Entity::discard);
        level.getEntitiesOfClass(PrimedTnt.class, box).forEach(Entity::discard);
    }

    public static void cleanup(
            ServerLevel level,
            List<BlockPos> placed,
            Difficulty prevDifficulty,
            Collection<? extends Entity> entities,
            MinecraftServer server,
            @Nullable AABB looseCleanupBox
    ) {
        for (Entity entity : entities) {
            if (entity != null && !entity.isRemoved()) {
                entity.discard();
            }
        }
        if (looseCleanupBox != null) {
            discardLooseEntitiesInBox(level, looseCleanupBox);
        }
        for (int i = placed.size() - 1; i >= 0; i--) {
            level.setBlockAndUpdate(placed.get(i), Blocks.AIR.defaultBlockState());
        }
        PlayerSimApi.despawnAll(server);
        server.setDifficulty(prevDifficulty, true);
    }

    public static void cleanupAll(
            Map<ServerLevel, List<BlockPos>> placedByLevel,
            Difficulty prevDifficulty,
            Collection<? extends Entity> entities,
            MinecraftServer server
    ) {
        for (Entity entity : entities) {
            if (entity != null && !entity.isRemoved()) {
                entity.discard();
            }
        }
        for (Map.Entry<ServerLevel, List<BlockPos>> entry : placedByLevel.entrySet()) {
            ServerLevel targetLevel = entry.getKey();
            List<BlockPos> positions = entry.getValue();
            for (int i = positions.size() - 1; i >= 0; i--) {
                targetLevel.setBlockAndUpdate(positions.get(i), Blocks.AIR.defaultBlockState());
            }
        }
        PlayerSimApi.despawnAll(server);
        server.setDifficulty(prevDifficulty, true);
    }

    public static void assertTrueWithCleanup(
            GameTestHelper helper,
            boolean condition,
            String message,
            Runnable cleanupAction
    ) {
        if (!condition) {
            cleanupAction.run();
            helper.assertTrue(false, message);
        }
    }

    public static void deleteTreeQuietly(Path root) {
        try (var stream = Files.walk(root)) {
            stream.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    public record StressTickMetrics(int sampleCount, double avgMspt, double p95Mspt, double maxMspt) {
    }

    public static StressTickMetrics computeTickMetrics(long[] nanos, int count) {
        if (count <= 0) {
            return new StressTickMetrics(0, 0.0, 0.0, 0.0);
        }
        long[] sorted = Arrays.copyOf(nanos, count);
        Arrays.sort(sorted);
        double sumMs = 0.0;
        for (int i = 0; i < count; i++) {
            sumMs += sorted[i] / 1_000_000.0;
        }
        int p95Idx = Math.min(count - 1, (int) Math.ceil(count * 0.95) - 1);
        return new StressTickMetrics(
                count,
                sumMs / count,
                sorted[p95Idx] / 1_000_000.0,
                sorted[count - 1] / 1_000_000.0
        );
    }

    public static long latestServerTickNanos(MinecraftServer server) {
        int prevTickIdx = Math.floorMod(server.getTickCount() - 1, server.tickTimes.length);
        return Math.max(0L, server.tickTimes[prevTickIdx]);
    }

    public static long usedHeapBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    public static List<BlockPos> setChunkForceBox(ServerLevel level, BlockPos center, int chunkRadius, boolean forced) {
        int cx = center.getX() >> 4;
        int cz = center.getZ() >> 4;
        List<BlockPos> chunks = new ArrayList<>();
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                level.setChunkForced(cx + dx, cz + dz, forced);
                chunks.add(new BlockPos(cx + dx, 0, cz + dz));
            }
        }
        return chunks;
    }
}
