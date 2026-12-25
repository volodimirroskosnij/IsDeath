package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleMiningController;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleOreHelper;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live server GameTests for Mole updates: no-jump ledge cutting, water bottom walking,
 * cooperative group block breaking, idle ore vein hunting, and combat preemption.
 */
public final class MoleStep5GameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s5_no_jump", timeoutTicks = 180)
    public void moleNeverJumpsOnto1BlockLedgeAndSinksInDeepWater(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 12, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Trench x=-1..8, z=0 bounded on sides; dirt ledge +1 high at x=3..6 (surface y+1!)
        for (int dx = -1; dx <= 8; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, 0), Blocks.STONE.defaultBlockState());
            for (int dy = 0; dy <= 3; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 1), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dy = 0; dy <= 3; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, dy, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(8, dy, 0), Blocks.STONE.defaultBlockState());
        }
        for (int dx = 3; dx <= 6; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, 0), Blocks.DIRT.defaultBlockState());
        }

        // Deep water tank separately at z = 6..8, y = 0..2
        BlockPos tankBase = base.offset(0, 0, 6);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, tankBase.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy <= 3; dy++) {
                    boolean shell = Math.abs(dx) == 1 || Math.abs(dz) == 1;
                    MoleTestHelper.setTrackedBlock(
                            level,
                            placed,
                            tankBase.offset(dx, dy, dz),
                            shell ? Blocks.STONE.defaultBlockState()
                                    : (dy <= 2 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState())
                    );
                }
            }
        }

        Villager villager = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 5.5, base.getY() + 1.0, base.getZ() + 0.5);
        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Zombie waterMole = MoleTestHelper.spawnMole(level, tankBase);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(mole, waterMole, villager), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            // Mole must NEVER jump up onto y+1 dirt ledge (stay grounded at base.getY())
            MoleTestHelper.assertTrueWithCleanup(helper,
                    mole.getY() <= base.getY() + 0.15,
                    "Mole must never jump onto +1 dirt ledge, got dy=" + (mole.getY() - base.getY()),
                    doCleanup);

            if (ticks[0] >= 35
                    && level.getBlockState(base.offset(3, 0, 0)).isAir()
                    && mole.getX() >= base.getX() + 3.2) {
                MoleTestHelper.assertTrueWithCleanup(helper,
                        waterMole.getY() <= tankBase.getY() + 0.2,
                        "Mole must sink / walk on floor underwater without swimming up, y=" + waterMole.getY(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to cut +1 dirt ledge cleanly: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s5_shared_break", timeoutTicks = 180)
    public void threeMolesBreakObsidianTogetherFasterThanOneAndCreditOnlyFinisher(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 12, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Shared chamber: Obsidian wall at x=2, y=0..1; side lane at z=6 with solo Mole facing Obsidian for comparison
        for (int laneZ : new int[]{0, 6}) {
            for (int dx = -1; dx <= 5; dx++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, laneZ), Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy <= 2; dy++) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, laneZ - 1), Blocks.STONE.defaultBlockState());
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, laneZ + 1), Blocks.STONE.defaultBlockState());
                }
            }
            for (int dy = 0; dy <= 2; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, dy, laneZ), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(5, dy, laneZ), Blocks.STONE.defaultBlockState());
            }
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, 0, laneZ), Blocks.OBSIDIAN.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, 1, laneZ), Blocks.OBSIDIAN.defaultBlockState());
        }

        // 3 fresh Moles crowded right against lane z=0 obsidian wall vs 1 fresh Mole at z=6
        Zombie trio1 = MoleTestHelper.spawnMole(level, base.getX() + 1.1, base.getY(), base.getZ() + 0.3);
        Zombie trio2 = MoleTestHelper.spawnMole(level, base.getX() + 1.1, base.getY(), base.getZ() + 0.5);
        Zombie trio3 = MoleTestHelper.spawnMole(level, base.getX() + 1.1, base.getY(), base.getZ() + 0.7);
        Zombie solo = MoleTestHelper.spawnMole(level, base.getX() + 1.1, base.getY(), base.getZ() + 6.5);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(trio1, trio2, trio3, solo), server);

        PlayerSimApi.spawn(level, BotSpawnConfig.builder("CoopBot",
                        new Vec3(base.getX() + 12.5, base.getY(), base.getZ() + 3.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (level.getBlockState(base.offset(2, 1, 0)).isAir()) {
                // Solo Mole needs ~250 ticks for Obsidian; trio breaks first block around ~84 ticks!
                MoleTestHelper.assertTrueWithCleanup(helper, ticks[0] <= 120,
                        "Expected 3 Moles to break Obsidian jointly <= 120 ticks, took " + ticks[0], doCleanup);
                MoleTestHelper.assertTrueWithCleanup(helper, !level.getBlockState(base.offset(2, 1, 6)).isAir(),
                        "Solo Mole must not yet finish its Obsidian block when trio finishes", doCleanup);

                int totalBroken = ((IsDeathMobData) trio1).isdeath$getModuleState()
                        .getInt(MoleMiningController.NBT_BLOCKS_BROKEN)
                        + ((IsDeathMobData) trio2).isdeath$getModuleState()
                                .getInt(MoleMiningController.NBT_BLOCKS_BROKEN)
                        + ((IsDeathMobData) trio3).isdeath$getModuleState()
                                .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.assertTrueWithCleanup(helper, totalBroken == 1,
                        "Only the Mole delivering finishing blow gets +1 blocksBroken, got sum=" + totalBroken,
                        doCleanup);

                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Trio failed to break shared Obsidian block within 170 ticks", doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s5_idle_ores", timeoutTicks = 220)
    public void idleMoleFindsAndMinesNearbyOreVeinThroughStoneWithoutDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 14, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Sealed stone chamber x=-1..8, z=-1..1; stone wall at x=2..3 and 2-block IRON_ORE vein at x=4..5, y=1!
        for (int dx = -1; dx <= 8; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 2, dz), Blocks.STONE.defaultBlockState());
            }
            for (int dy = 0; dy <= 1; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 1), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dy = 0; dy <= 1; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, dy, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(8, dy, 0), Blocks.STONE.defaultBlockState());
        }
        for (int dx = 2; dx <= 3; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, 0), Blocks.STONE.defaultBlockState());
        }
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(4, 1, 0), Blocks.IRON_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(5, 1, 0), Blocks.IRON_ORE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            MoleTestHelper.assertTrueWithCleanup(helper, mole.getTarget() == null,
                    "Idle ore test must have no combat target", doCleanup);
            if (level.getBlockState(base.offset(4, 1, 0)).isAir()
                    && level.getBlockState(base.offset(5, 1, 0)).isAir()) {
                List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(10.0));
                MoleTestHelper.assertTrueWithCleanup(helper, drops.isEmpty(),
                        "Idle ore breaking must leave zero dropped items", doCleanup);
                int broken = ((IsDeathMobData) mole).isdeath$getModuleState()
                        .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.assertTrueWithCleanup(helper, broken >= 4,
                        "Expected stone+ores counted in blocksBroken, got " + broken, doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 210) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Idle Mole did not mine complete iron ore vein in time: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s5_ore_preempt", timeoutTicks = 120)
    public void idleMoleAbandonsOreMiningImmediatelyWhenPlayerAppears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 14, 4));
        List<BlockPos> placed = new ArrayList<>();

        for (int dx = -1; dx <= 6; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, 0), Blocks.STONE.defaultBlockState());
        }
        // Deepslate diamond ore beside Mole so it starts mining right away when idle
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, 1, 0), Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        final BotHandle[] bot = new BotHandle[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 10) {
                bot[0] = PlayerSimApi.spawn(level, BotSpawnConfig.builder("OrePreemptBot",
                                new Vec3(base.getX() + 45.5, base.getY(), base.getZ() + 0.5))
                        .gameMode(GameType.SURVIVAL)
                        .ephemeral(true)
                        .build());
            }
            if (bot[0] != null && mole.getTarget() == bot[0].asServerPlayer()) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Idle Mole failed to preempt ore mining when player appeared: target=" + mole.getTarget(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s5_closed_stair", timeoutTicks = 280)
    public void moleClimbsOwnClosedCeiling1x3CarvedStaircaseToTop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Solid mountain fill WITH solid roof blocks even at y+3..y+7 over the stairs (strict closed 1x3 tunnel test!)
        for (int dx = -1; dx <= 8; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
            for (int dy = 0; dy <= 7; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 1), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dy = 0; dy <= 7; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, dy, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(8, dy, 0), Blocks.STONE.defaultBlockState());
        }
        // Start chamber dx=0..1, dy=0..2 air, solid roof above dy=3..7
        for (int dx = 0; dx <= 1; dx++) {
            for (int dy = 3; dy <= 7; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
            }
        }
        // Solid stone hill dx=2..7 from dy=0..8, with top destination room at dx=6..7, dy=5..7 (surface dy=5)
        for (int dx = 2; dx <= 7; dx++) {
            for (int dy = 0; dy <= 8; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dx = 6; dx <= 7; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 4, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 5, 0), Blocks.AIR.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 6, 0), Blocks.AIR.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 7, 0), Blocks.AIR.defaultBlockState());
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("ClosedStairBot",
                        new Vec3(base.getX() + 6.5, base.getY() + 5.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getY() >= base.getY() + 3.8 && mole.getX() >= base.getX() + 4.8) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 270) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to climb closed-ceiling 1x3 carved staircase: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s5_nearest_ore", timeoutTicks = 180)
    public void oreFinderSelectsClosestEuclideanOreFirstBeforeFartherOres(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 16, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Test Euclidean vs Chebyshev shell ordering: diagonal (4, 0, 4) dist=5.66 vs closer orthogonal (5, 0, 0) dist=5.0!
        BlockPos diagFar = base.offset(4, 1, 4);
        BlockPos orthoNear = base.offset(5, 1, 0);
        MoleTestHelper.setTrackedBlock(level, placed, diagFar, Blocks.COAL_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, orthoNear, Blocks.IRON_ORE.defaultBlockState());

        BlockPos picked = MoleOreHelper.findNearestOre(level, base);
        if (!orthoNear.equals(picked)) {
            MoleTestHelper.cleanup(level, placed, prevDiff, List.of(), server);
            helper.assertTrue(false,
                    "Expected closest Euclidean ore " + orthoNear + " (dist=5.1) over diagonal " + diagFar
                            + " (dist=5.7), got " + picked);
            return;
        }

        // Live chamber: close Iron Ore at x+3 vs far Coal Ore at x-9 -> idle Mole must mine x+3 FIRST!
        for (int dx = -10; dx <= 5; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 2, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, -1), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, -1), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, 1), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, 1), Blocks.STONE.defaultBlockState());
        }
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, 1, 0), Blocks.IRON_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(-9, 1, 0), Blocks.COAL_ORE.defaultBlockState());
        // Remove the diagFar/orthoNear test blocks before spawning Mole
        level.setBlockAndUpdate(diagFar, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(orthoNear, Blocks.AIR.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (level.getBlockState(base.offset(3, 1, 0)).isAir()) {
                MoleTestHelper.assertTrueWithCleanup(helper,
                        level.getBlockState(base.offset(-9, 1, 0)).is(Blocks.COAL_ORE),
                        "Closer x+3 ore must be broken before far x-9 ore", doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to break closer x+3 ore first: pos=" + mole.position(), doCleanup);
            }
        });
    }
}
