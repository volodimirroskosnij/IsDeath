package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.nio.file.Path;
import java.util.ArrayList;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Mole-specific spawning facade over {@link IsDeathTestHelper}.
 */
final class MoleTestHelper {

    private MoleTestHelper() {
    }

    static Zombie spawnMole(ServerLevel level, BlockPos pos) {
        return spawnMole(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
    }

    static Zombie spawnMole(ServerLevel level, double x, double y, double z) {
        Zombie mole = EntityType.ZOMBIE.create(level);
        if (mole == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        mole.moveTo(x, y, z, 0.0f, 0.0f);
        mole.setBaby(false);
        MobModuleSpawnService.spawnWithExplicitModule(mole, level, new MoleModule());
        return mole;
    }

    static Villager spawnStationaryVillager(ServerLevel level, double x, double y, double z) {
        return spawnStationaryVillager(level, x, y, z, true);
    }

    /** Spawns an unbuffed stationary villager (20 HP) for repeated melee-hit tests. */
    static Villager spawnVulnerableStationaryVillager(ServerLevel level, double x, double y, double z) {
        return spawnStationaryVillager(level, x, y, z, false);
    }

    private static Villager spawnStationaryVillager(
            ServerLevel level,
            double x,
            double y,
            double z,
            boolean protectedBuffs
    ) {
        Villager villager = EntityType.VILLAGER.create(level);
        if (villager == null) {
            throw new IllegalStateException("Failed to create Villager");
        }
        villager.moveTo(x, y, z, 0.0f, 0.0f);
        villager.setNoAi(true);
        if (protectedBuffs) {
            villager.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2400, 4, false, false));
            villager.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2400, 4, false, false));
        }
        level.addFreshEntity(villager);
        return villager;
    }

    static void protectBot(BotHandle bot) {
        IsDeathTestHelper.protectBot(bot);
    }

    static BotHandle spawnSurvivalBot(ServerLevel level, String name, Vec3 pos, boolean protectedBuffs) {
        return IsDeathTestHelper.spawnBot(level, name, pos, GameType.SURVIVAL, protectedBuffs);
    }

    static void setTrackedBlock(
            ServerLevel level,
            Map<ServerLevel, List<BlockPos>> placedByLevel,
            BlockPos pos,
            BlockState state
    ) {
        IsDeathTestHelper.setTrackedBlock(level, placedByLevel, pos, state);
    }

    static void setTrackedBlock(ServerLevel level, List<BlockPos> placed, BlockPos pos, BlockState state) {
        IsDeathTestHelper.setTrackedBlock(level, placed, pos, state);
    }

    static void buildSealedTunnelSegment(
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
        IsDeathTestHelper.buildSealedTunnelSegment(
                level, placed, origin, dxMin, dxMax, dyMin, dyMax, dzMin, dzMax, shellBlock);
    }

    static void buildSealedArena(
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
        IsDeathTestHelper.buildSealedArena(
                level, placed, origin, dxMin, dxMax, dyMin, dyMax, dzMin, dzMax, shellBlock);
    }

    static IsDeathTestHelper.StressTickMetrics computeTickMetrics(long[] nanos, int count) {
        return IsDeathTestHelper.computeTickMetrics(nanos, count);
    }

    static void deleteTreeQuietly(Path root) {
        IsDeathTestHelper.deleteTreeQuietly(root);
    }

    static void cleanupAll(
            Map<ServerLevel, List<BlockPos>> placedByLevel,
            Difficulty prevDifficulty,
            List<? extends Entity> entities,
            MinecraftServer server
    ) {
        IsDeathTestHelper.cleanupAll(placedByLevel, prevDifficulty, entities, server);
    }

    static void cleanup(
            ServerLevel level,
            List<BlockPos> placed,
            Difficulty prevDifficulty,
            List<? extends LivingEntity> mobs,
            List<? extends LivingEntity> others,
            MinecraftServer server
    ) {
        List<LivingEntity> allEntities = new ArrayList<>(mobs.size() + others.size());
        allEntities.addAll(mobs);
        allEntities.addAll(others);
        IsDeathTestHelper.cleanup(level, placed, prevDifficulty, allEntities, server, null);
    }

    static void cleanup(
            ServerLevel level,
            List<BlockPos> placed,
            Difficulty prevDifficulty,
            List<? extends LivingEntity> entities,
            MinecraftServer server
    ) {
        IsDeathTestHelper.cleanup(level, placed, prevDifficulty, entities, server, null);
    }

    static void assertTrueWithCleanup(
            GameTestHelper helper,
            boolean condition,
            String message,
            Runnable cleanupAction
    ) {
        IsDeathTestHelper.assertTrueWithCleanup(helper, condition, message, cleanupAction);
    }
}
