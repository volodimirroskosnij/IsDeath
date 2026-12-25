package io.github.volodimirroskosnij.isdeath.gametest.camel;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeExplosionHelper;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Camel-specific spawning and teardown facade over {@link IsDeathTestHelper}.
 */
public final class CamelTestHelper {

    private CamelTestHelper() {
    }

    public static Camel spawnKamikaze(ServerLevel level, double x, double y, double z) {
        return spawnCamelWithModule(level, x, y, z, new KamikazeModule(), false);
    }

    public static Camel spawnCamelWithModule(
            ServerLevel level,
            double x,
            double y,
            double z,
            @Nullable MobModule module,
            boolean baby
    ) {
        Camel camel = EntityType.CAMEL.create(level);
        if (camel == null) {
            throw new IllegalStateException("Failed to create Camel");
        }
        camel.moveTo(x, y, z, 0.0f, 0.0f);
        camel.setBaby(baby);
        if (baby) {
            level.addFreshEntity(camel);
        } else {
            MobModuleSpawnService.spawnWithExplicitModule(camel, level, module);
        }
        return camel;
    }

    public static void protectBot(BotHandle bot) {
        IsDeathTestHelper.protectBot(bot);
    }

    public static BotHandle spawnBot(
            ServerLevel level,
            String name,
            Vec3 pos,
            GameType gameMode,
            boolean protectedBuffs
    ) {
        return IsDeathTestHelper.spawnBot(level, name, pos, gameMode, protectedBuffs);
    }

    public static void setTrackedBlock(ServerLevel level, List<BlockPos> placed, BlockPos pos, BlockState state) {
        IsDeathTestHelper.setTrackedBlock(level, placed, pos, state);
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
        IsDeathTestHelper.buildFloor(level, placed, origin, dxMin, dxMax, dy, dzMin, dzMax, state);
    }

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
        IsDeathTestHelper.buildSealedArena(level, placed, origin, dxMin, dxMax, dyMin, dyMax, dzMin, dzMax, shellBlock);
    }

    public static void discardLooseEntitiesInBox(ServerLevel level, AABB box) {
        IsDeathTestHelper.discardLooseEntitiesInBox(level, box);
    }

    public static void cleanup(
            ServerLevel level,
            List<BlockPos> placed,
            Difficulty prevDifficulty,
            Collection<? extends Entity> entities,
            MinecraftServer server,
            @Nullable AABB looseCleanupBox
    ) {
        KamikazeExplosionHelper.setDetonationObserverForTests(null);
        IsDeathTestHelper.cleanup(level, placed, prevDifficulty, entities, server, looseCleanupBox);
    }

    public static void cleanupAll(
            Map<ServerLevel, List<BlockPos>> placedByLevel,
            Difficulty prevDifficulty,
            Collection<? extends Entity> entities,
            MinecraftServer server
    ) {
        KamikazeExplosionHelper.setDetonationObserverForTests(null);
        IsDeathTestHelper.cleanupAll(placedByLevel, prevDifficulty, entities, server);
    }

    public static void assertTrueWithCleanup(
            GameTestHelper helper,
            boolean condition,
            String message,
            Runnable cleanupAction
    ) {
        IsDeathTestHelper.assertTrueWithCleanup(helper, condition, message, cleanupAction);
    }

    public static void deleteTreeQuietly(Path root) {
        IsDeathTestHelper.deleteTreeQuietly(root);
    }

    public static IsDeathTestHelper.StressTickMetrics computeTickMetrics(long[] nanos, int count) {
        return IsDeathTestHelper.computeTickMetrics(nanos, count);
    }

    public static long latestServerTickNanos(MinecraftServer server) {
        return IsDeathTestHelper.latestServerTickNanos(server);
    }

    public static long usedHeapBytes() {
        return IsDeathTestHelper.usedHeapBytes();
    }

    public static List<BlockPos> setChunkForceBox(ServerLevel level, BlockPos center, int chunkRadius, boolean forced) {
        return IsDeathTestHelper.setChunkForceBox(level, center, chunkRadius, forced);
    }
}
