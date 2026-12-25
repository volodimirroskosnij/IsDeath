package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleMiningController;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleNavigationHelper;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleSharedBreakPool;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Multi-coordinate, multi-height, multi-angle live server simulation tests for Mole v1.6.0-v1.11.0.
 */
public final class MoleSimulationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_retarget", timeoutTicks = 180)
    public void moleRetargetsCloserPlayerAndCloserVillagerInYourFace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(-8, 48, -8));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -2, 20, -1, 4, -2, 2, Blocks.STONE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        mole.setInvulnerable(true);

        BotHandle farBot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("SimFarBot",
                        new Vec3(base.getX() + 14.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] phase = new int[1];
        final int[] timer = new int[1];
        final List<LivingEntity> villagers = new ArrayList<>();
        final BotHandle[] closeBotRef = new BotHandle[1];

        helper.onEachTick(() -> {
            timer[0]++;
            if (phase[0] == 0 && timer[0] >= 3) {
                helper.assertTrue(farBot.asServerPlayer().equals(mole.getTarget()),
                        "Mole should lock FarBot initially, got " + mole.getTarget());
                closeBotRef[0] = PlayerSimApi.spawn(level, BotSpawnConfig.builder("SimCloseBot",
                                new Vec3(base.getX() + 2.5, base.getY(), base.getZ() + 0.5))
                        .gameMode(GameType.SURVIVAL)
                        .ephemeral(true)
                        .build());
                phase[0] = 1;
                timer[0] = 0;
            } else if (phase[0] == 1) {
                if (closeBotRef[0].asServerPlayer().equals(mole.getTarget())) {
                    closeBotRef[0].despawn();
                    Villager inFaceVillager = MoleTestHelper.spawnStationaryVillager(
                            level, base.getX() + 1.8, base.getY(), base.getZ() + 0.5);
                    villagers.add(inFaceVillager);
                    phase[0] = 2;
                    timer[0] = 0;
                } else {
                    helper.assertTrue(timer[0] <= 25,
                            "Mole did not switch to close Player within 25 ticks, target=" + mole.getTarget());
                }
            } else if (phase[0] == 2 && timer[0] >= 22) {
                helper.assertTrue(farBot.asServerPlayer().equals(mole.getTarget()),
                        "Player within 96m must keep priority over closer Villager, got " + mole.getTarget());
                farBot.despawn();
                villagers.forEach(LivingEntity::discard);
                villagers.clear();

                Villager farVillager = MoleTestHelper.spawnStationaryVillager(
                        level, base.getX() + 14.5, base.getY(), base.getZ() + 0.5);
                villagers.add(farVillager);
                mole.setTarget(null);
                phase[0] = 3;
                timer[0] = 0;
            } else if (phase[0] == 3) {
                if (villagers.get(0).equals(mole.getTarget())) {
                    Villager closeVillager = MoleTestHelper.spawnStationaryVillager(
                            level, base.getX() + 2.2, base.getY(), base.getZ() + 0.5);
                    villagers.add(closeVillager);
                    mole.setLastHurtByMob(villagers.get(0));
                    timer[0] = 0;
                    phase[0] = 4;
                } else {
                    helper.assertTrue(timer[0] <= 45,
                            "Mole did not acquire far Villager within 45 ticks, target=" + mole.getTarget());
                }
            } else if (phase[0] == 4) {
                if (villagers.get(1).equals(mole.getTarget())) {
                    MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), villagers, server);
                    helper.succeed();
                } else {
                    helper.assertTrue(timer[0] <= 30,
                            "Mole did not retarget closer Villager in 30 ticks, target=" + mole.getTarget());
                }
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_dirs", timeoutTicks = 260)
    public void moleTunnelsCleanlyInAllFourDirectionsAcrossHeightsAndDiagonals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        List<BlockPos> placed = new ArrayList<>();
        List<Zombie> moles = new ArrayList<>();
        List<LivingEntity> goals = new ArrayList<>();
        BlockPos center = helper.absolutePos(new BlockPos(4, 24, 4));

        // 4 cardinal lanes separated cleanly by altitude (Y deltas >= 14 while own target dist <= 6)
        int[] heights = new int[]{6, 20, 34, 48};
        int[] dirX = new int[]{1, -1, 0, 0};
        int[] dirZ = new int[]{0, 0, 1, -1};
        BlockPos[] expectedGoalPositions = new BlockPos[5];

        for (int lane = 0; lane < 4; lane++) {
            BlockPos origin = new BlockPos(center.getX(), heights[lane], center.getZ());
            int minX = Math.min(-1, dirX[lane] * 7 - 1);
            int maxX = Math.max(1, dirX[lane] * 7 + 1);
            int minZ = Math.min(-1, dirZ[lane] * 7 - 1);
            int maxZ = Math.max(1, dirZ[lane] * 7 + 1);
            MoleTestHelper.buildSealedTunnelSegment(level, placed, origin, minX, maxX, -1, 3, minZ, maxZ, Blocks.STONE.defaultBlockState());

            // 3-block rock wall between mob (0) and Villager (5)
            for (int step = 2; step <= 4; step++) {
                MoleTestHelper.setTrackedBlock(level, placed, origin.offset(dirX[lane] * step, 0, dirZ[lane] * step),
                        Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, origin.offset(dirX[lane] * step, 1, dirZ[lane] * step),
                        Blocks.STONE.defaultBlockState());
            }

            moles.add(MoleTestHelper.spawnMole(level, origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5));
            BlockPos goalPos = origin.offset(dirX[lane] * 5, 0, dirZ[lane] * 5);
            expectedGoalPositions[lane] = goalPos;
            goals.add(MoleTestHelper.spawnStationaryVillager(level, goalPos.getX() + 0.5, goalPos.getY(), goalPos.getZ() + 0.5));
        }

        // 5th lane: 45-degree diagonal (+4, +4) in deep Y=-20 Deepslate + Stone
        BlockPos diagOrigin = new BlockPos(center.getX(), -20, center.getZ());
        MoleTestHelper.buildSealedTunnelSegment(level, placed, diagOrigin, -1, 6, -1, 3, -1, 6, Blocks.DEEPSLATE.defaultBlockState());
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                MoleTestHelper.setTrackedBlock(level, placed, diagOrigin.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, diagOrigin.offset(x, 1, z), Blocks.STONE.defaultBlockState());
            }
        }
        moles.add(MoleTestHelper.spawnMole(level, diagOrigin.getX() + 0.5, diagOrigin.getY(), diagOrigin.getZ() + 0.5));
        BlockPos diagGoal = diagOrigin.offset(4, 0, 4);
        expectedGoalPositions[4] = diagGoal;
        goals.add(MoleTestHelper.spawnStationaryVillager(level, diagGoal.getX() + 0.5, diagGoal.getY(), diagGoal.getZ() + 0.5));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean allReached = true;
            for (int i = 0; i < moles.size(); i++) {
                BlockPos goal = expectedGoalPositions[i];
                double distSqr = moles.get(i).distanceToSqr(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5);
                if (distSqr > 5.0) {
                    allReached = false;
                    break;
                }
            }
            if (allReached) {
                MoleTestHelper.cleanup(level, placed, prevDiff, moles, goals, server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 255) {
                StringBuilder details = new StringBuilder("Stalled lanes after 255 ticks: ");
                for (int i = 0; i < moles.size(); i++) {
                    Zombie m = moles.get(i);
                    BlockPos g = expectedGoalPositions[i];
                    LivingEntity v = goals.get(i);
                    LivingEntity probedMob = io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleTargetGoal
                            .findNearestNonPlayerTarget(m);
                    details.append("lane").append(i)
                            .append("[pos=").append(m.blockPosition())
                            .append(",goal=").append(g)
                            .append(",dist=").append(String.format(java.util.Locale.ROOT, "%.2f",
                                    Math.sqrt(m.distanceToSqr(g.getX() + 0.5, g.getY(), g.getZ() + 0.5))))
                            .append(",target=").append(m.getTarget() != null ? m.getTarget().blockPosition() : "null")
                            .append(",probedMob=").append(probedMob != null ? probedMob.blockPosition() : "null")
                            .append(",canAttack=").append(m.canAttack(v))
                            .append(",vAlive=").append(v.isAlive())
                            .append(",tunnel=").append(MoleMiningController.isActivelyTunneling(m))
                            .append("] ");
                }
                MoleTestHelper.cleanup(level, placed, prevDiff, moles, goals, server);
                helper.assertTrue(false, details.toString());
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_vertical", timeoutTicks = 420)
    public void moleAscendsClosed1x3CaveThenDescends1x3ToLowerTarget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Mountain box x=-1..14, y=-1..9, z=-1..1 filled solid except start cave (x=0..1, y=0..2),
        // upper pocket (x=6..7, y=5..7), and lower exit pocket (x=11..13, y=0..2).
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -1, 14, -1, 9, -1, 1, Blocks.STONE.defaultBlockState());
        for (int dx = 2; dx <= 13; dx++) {
            for (int dy = 0; dy <= 8; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
            }
        }
        // Clear upper pocket y=5..7 at x=6..7 and lower pocket y=0..2 at x=11..13
        for (int dx = 6; dx <= 7; dx++) {
            for (int dy = 5; dy <= 7; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.AIR.defaultBlockState());
            }
        }
        for (int dx = 11; dx <= 13; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.AIR.defaultBlockState());
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        List<LivingEntity> bait = new ArrayList<>();
        Villager upperBait = MoleTestHelper.spawnStationaryVillager(level, base.getX() + 6.5, base.getY() + 5.0, base.getZ() + 0.5);
        bait.add(upperBait);
        final boolean[] phaseDescent = new boolean[1];
        final int[] vTicks = new int[1];

        helper.onEachTick(() -> {
            vTicks[0]++;
            if (!phaseDescent[0]) {
                if (mole.getY() >= base.getY() + 3.8 && mole.getX() >= base.getX() + 4.8) {
                    upperBait.discard();
                    bait.clear();
                    mole.setTarget(null);
                    Villager lowerGoal = MoleTestHelper.spawnStationaryVillager(
                            level, base.getX() + 12.5, base.getY(), base.getZ() + 0.5);
                    bait.add(lowerGoal);
                    phaseDescent[0] = true;
                }
            } else {
                if (mole.getY() <= base.getY() + 0.8 && mole.getX() >= base.getX() + 10.5) {
                    MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), bait, server);
                    helper.succeed();
                    return;
                }
            }
            if (vTicks[0] == 410) {
                String msg = "Vertical cave failed at tick 410: phaseDescent=" + phaseDescent[0]
                        + " molePos=" + mole.blockPosition()
                        + " y=" + String.format(java.util.Locale.ROOT, "%.2f", mole.getY())
                        + " target=" + (mole.getTarget() != null ? mole.getTarget().blockPosition() : "null");
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), bait, server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_ores", timeoutTicks = 320)
    public void moleCompletesEntireBranchingOreVeinIgnoringDistractionThenRestsForCooldown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 82, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -6, 8, -1, 3, -2, 2, Blocks.STONE.defaultBlockState());

        // Stone wall separating Mole at x=0 from a 5-block 3D branching Iron Ore vein at x=3..5
        for (int dy = 0; dy <= 2; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, dy, dz), Blocks.STONE.defaultBlockState());
            }
        }
        List<BlockPos> ironVein = List.of(
                base.offset(3, 1, 0),
                base.offset(3, 0, 0),
                base.offset(4, 0, 0),
                base.offset(4, 1, 1),
                base.offset(5, 1, 1)
        );
        for (BlockPos p : ironVein) {
            MoleTestHelper.setTrackedBlock(level, placed, p, Blocks.IRON_ORE.defaultBlockState());
        }

        // Distraction Coal Ore vein slightly behind Mole at x=-4 (must remain untouched mid-vein AND during cooldown!)
        BlockPos coal1 = base.offset(-4, 1, 0);
        BlockPos coal2 = base.offset(-5, 1, 0);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(-3, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(-3, 1, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, coal1, Blocks.COAL_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, coal2, Blocks.COAL_ORE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        final int[] postVeinTicks = new int[]{-1};
        final int[] oreTicks = new int[1];

        helper.onEachTick(() -> {
            oreTicks[0]++;
            if (mole.getTarget() != null) {
                LivingEntity t = mole.getTarget();
                String msg = "Idle ore test unexpectedly acquired target: " + t.getClass().getSimpleName()
                        + " (" + t.getName().getString() + ") at " + t.blockPosition()
                        + " while mole at " + mole.blockPosition();
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
            helper.assertTrue(level.getBlockState(coal1).is(Blocks.COAL_ORE)
                            && level.getBlockState(coal2).is(Blocks.COAL_ORE),
                    "Distraction Coal Ore must not be broken before Iron Vein + cooldown");

            boolean allIronBroken = ironVein.stream().allMatch(pos -> level.getBlockState(pos).isAir());
            if (allIronBroken) {
                if (postVeinTicks[0] < 0) {
                    postVeinTicks[0] = 0;
                    List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(10.0));
                    helper.assertTrue(drops.isEmpty(), "Completed vein mining must drop zero items");
                    int broken = ((IsDeathMobData) mole).isdeath$getModuleState()
                            .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                    helper.assertTrue(broken >= 5, "Expected >= 5 blocksBroken, got " + broken);
                } else {
                    postVeinTicks[0]++;
                    if (postVeinTicks[0] >= 85) {
                        MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                        helper.succeed();
                        return;
                    }
                }
            }
            if (oreTicks[0] == 310) {
                String msg = "Idle ore timed out at 310 ticks: molePos=" + mole.blockPosition()
                        + " postVeinTicks=" + postVeinTicks[0];
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_swarm", timeoutTicks = 320)
    public void fiveMoleSwarmBreaksLayeredWallCutsUnder1BlockLedgeAndReachesTarget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 60, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -1, 10, -1, 3, -1, 1, Blocks.STONE.defaultBlockState());

        // Layered barrier: Obsidian (x=2), Deepslate (x=3), then +1 Dirt ledge (x=5..7)
        for (int dy = 0; dy <= 1; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, dy, 0), Blocks.OBSIDIAN.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, dy, 0), Blocks.DEEPSLATE.defaultBlockState());
        }
        for (int dx = 5; dx <= 7; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, 0), Blocks.DIRT.defaultBlockState());
        }

        List<Zombie> moles = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            moles.add(MoleTestHelper.spawnMole(level, base.getX() + 0.5 + (i * 0.1), base.getY(), base.getZ() + 0.35 + (i % 3) * 0.15));
        }

        BotHandle swarmBot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("SwarmBot",
                        new Vec3(base.getX() + 8.5, base.getY() + 1.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(swarmBot);

        final int[] sTicks = new int[1];
        helper.onEachTick(() -> {
            sTicks[0]++;
            for (Zombie mole : moles) {
                if (mole.getY() > base.getY() + 0.55) {
                    double yVal = mole.getY();
                    MoleTestHelper.cleanup(level, placed, prevDiff, moles, List.of(), server);
                    helper.assertTrue(false,
                            "Swarm Mole must cut through +1 ledge cleanly rather than jumping up onto it! y=" + yVal);
                }
            }
            boolean reached = moles.stream().anyMatch(m -> m.getX() >= base.getX() + 6.5);
            if (reached) {
                MoleTestHelper.cleanup(level, placed, prevDiff, moles, List.of(), server);
                helper.succeed();
                return;
            }
            if (sTicks[0] == 310) {
                double maxX = moles.stream().mapToDouble(Zombie::getX).max().orElse(0.0);
                MoleTestHelper.cleanup(level, placed, prevDiff, moles, List.of(), server);
                helper.assertTrue(false, "Swarm failed to reach +6.5 within 310 ticks, maxX=" + maxX);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_walled_ladder", timeoutTicks = 220)
    public void moleIgnoresWalledOffLadderAndMinesThroughStoneToTarget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 16, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -1, 8, -1, 5, -1, 3, Blocks.STONE.defaultBlockState());

        // Divide side lane z=2 completely behind stone wall z=1, placing an unreachable ladder at (1, 0..3, 2)
        for (int dx = -1; dx <= 8; dx++) {
            for (int dy = 0; dy <= 4; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 1), Blocks.STONE.defaultBlockState());
            }
        }
        BlockState southLadder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST);
        for (int dy = 0; dy <= 3; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(1, dy, 2), southLadder);
        }

        // Solid wall in main lane x=2..3 and +2 elevated stone platform x=4..7
        for (int dx = 2; dx <= 3; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dx = 4; dx <= 7; dx++) {
            for (int dy = 0; dy <= 1; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("WallLadderBot",
                        new Vec3(base.getX() + 6.5, base.getY() + 2.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(bot);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (level.getBlockState(base.offset(2, 1, 0)).isAir()
                    && level.getBlockState(base.offset(3, 1, 0)).isAir()
                    && mole.getX() >= base.getX() + 3.2) {
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 210) {
                String msg = "Mole stalled near walled ladder: pos=" + mole.blockPosition()
                        + " blocksBroken=" + ((IsDeathMobData) mole).isdeath$getModuleState()
                                .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_loot_deadend", timeoutTicks = 220)
    public void moleNeverPicksUpLootAndBreaksDeadEndProtectedStairsWhenStuck(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -1, 7, -1, 3, -1, 1, Blocks.STONE.defaultBlockState());

        // Sealed barrier built entirely of protected Oak Stairs (true dead end -> must allowProtected after 20 ticks!)
        BlockState eastStair = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, 0, 0), eastStair);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, 1, 0), eastStair);

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        ItemEntity swordDrop = new ItemEntity(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5,
                new ItemStack(Items.DIAMOND_SWORD));
        ItemEntity helmetDrop = new ItemEntity(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5,
                new ItemStack(Items.DIAMOND_HELMET));
        swordDrop.setNoPickUpDelay();
        helmetDrop.setNoPickUpDelay();
        level.addFreshEntity(swordDrop);
        level.addFreshEntity(helmetDrop);

        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("DeadEndBot",
                        new Vec3(base.getX() + 5.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(bot);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            helper.assertFalse(mole.canPickUpLoot(), "Mole must disable canPickUpLoot");
            helper.assertTrue(mole.getMainHandItem().is(Items.IRON_PICKAXE),
                    "Mole must keep IRON_PICKAXE instead of picking up sword, got " + mole.getMainHandItem());
            helper.assertTrue(mole.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                    "Mole must keep empty helmet slot over 3D miner model");

            if (mole.getX() >= base.getX() + 3.8 && level.getBlockState(base.offset(3, 1, 0)).isAir()) {
                swordDrop.discard();
                helmetDrop.discard();
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 210) {
                swordDrop.discard();
                helmetDrop.discard();
                String msg = "Mole failed dead-end stair breakthrough: pos=" + mole.blockPosition();
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_water_overhang", timeoutTicks = 300)
    public void moleInDeepWaterUnderShoreOverhangCarvesBankInsteadOfPacing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(5, 30, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Riverbed floor + outer containment walls so deep water cannot escape the test box
        for (int dx = -4; dx <= 7; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                if (dx == -4 || dx == 7 || dz == -2 || dz == 2) {
                    for (int dy = 0; dy <= 5; dy++) {
                        MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }
        // Solid dirt/grass shore bank at dx=-3..2, dy=0..4
        for (int dx = -3; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 3; dy++) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz), Blocks.DIRT.defaultBlockState());
                }
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 4, dz), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        // 4-block deep water basin at dx=3..6, dy=0..3 + overhanging crafting table at (3, 4, 0)
        for (int dx = 3; dx <= 6; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 3; dy++) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz), Blocks.WATER.defaultBlockState());
                }
            }
        }
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, 4, 0), Blocks.CRAFTING_TABLE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 3.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("OverhangBot",
                        new Vec3(base.getX() + 3.5, base.getY() + 5.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(bot);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getY() >= base.getY() + 3.0 && mole.getX() <= base.getX() + 2.95) {
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 290) {
                String msg = "Mole paced in deep water instead of carving shoreline bank: pos="
                        + mole.position() + " blocksBroken="
                        + ((IsDeathMobData) mole).isdeath$getModuleState().getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_ceiling_ore", timeoutTicks = 280)
    public void moleSkipsUnreachableCeilingOreVeinAndMinesReachableWallOre(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 30, 6));
        List<BlockPos> placed = new ArrayList<>();

        // Large open cave chamber: center (0..1, 0, 0) has >= 4 blocks clearance from side walls
        for (int dx = -5; dx <= 8; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 6, dz), Blocks.STONE.defaultBlockState());
                if (dx == -5 || dx == 8 || dz == -5 || dz == 5) {
                    for (int dy = 0; dy <= 5; dy++) {
                        MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }

        // Unreachable ceiling coal vein (y+4..5) above open cave air — closest ore initially (dist ~4.0)
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(0, 4, 0), Blocks.COAL_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(1, 4, 0), Blocks.COAL_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(0, 5, 0), Blocks.COAL_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(1, 5, 0), Blocks.COAL_ORE.defaultBlockState());

        // Reachable floor-level iron vein slightly farther away (dist ~5.0)
        BlockPos iron1 = base.offset(5, 0, 0);
        BlockPos iron2 = base.offset(5, 1, 0);
        MoleTestHelper.setTrackedBlock(level, placed, iron1, Blocks.IRON_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, iron2, Blocks.IRON_ORE.defaultBlockState());

        Zombie moleA = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Zombie moleB = MoleTestHelper.spawnMole(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (level.getBlockState(iron1).isAir() && level.getBlockState(iron2).isAir()) {
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(moleA, moleB), List.of(), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 270) {
                String msg = "Two Moles failed to skip unreachable ceiling ore & mine reachable vein: moleA="
                        + moleA.position() + " moleB=" + moleB.position()
                        + " iron1Air=" + level.getBlockState(iron1).isAir()
                        + " iron2Air=" + level.getBlockState(iron2).isAir();
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(moleA, moleB), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_pillar_settle", timeoutTicks = 320)
    public void moleCollapsesIsolated1x1PillarUnderTargetOnOpenPlains(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 40, 6));
        List<BlockPos> placed = new ArrayList<>();

        for (int dx = -6; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        // Isolated 5-block tall 1x1 pillar directly supporting PlayerBot on flat open plains
        for (int dy = 0; dy <= 4; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(0, dy, 0), Blocks.GILDED_BLACKSTONE.defaultBlockState());
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() - 3.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("PillarBot",
                        new Vec3(base.getX() + 0.5, base.getY() + 5.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(bot);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            double botY = bot.asServerPlayer().getY();
            if (botY <= base.getY() + 2.0 && mole.distanceTo(bot.asServerPlayer()) <= 3.0) {
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 310) {
                String msg = "Mole failed to settle 1x1 pillar: molePos=" + mole.position()
                        + " botY=" + botY + " pillarTopY=" + (base.getY() + 4)
                        + " blocksBroken="
                        + ((IsDeathMobData) mole).isdeath$getModuleState().getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_ravine_climb", timeoutTicks = 420)
    public void moleEscapesDeepRavineAlongCliffWallInsteadOfStallingAtBottom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(12, 40, 6));
        List<BlockPos> placed = new ArrayList<>();

        // Canyon floor
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // North/south canyon end walls + deep 8-block West/East cliffs with grass tops
        for (int dx = -12; dx <= 12; dx++) {
            for (int dy = 0; dy <= 7; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, -2), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 2), Blocks.STONE.defaultBlockState());
                if (dx <= -2 || dx >= 2) {
                    for (int dz = -1; dz <= 1; dz++) {
                        MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz),
                                dy >= 6 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("RavineRimBot",
                        new Vec3(base.getX() - 1.5, base.getY() + 8.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(bot);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getY() >= base.getY() + 6.5) {
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 410) {
                String msg = "Mole stalled at bottom of deep ravine: pos=" + mole.position()
                        + " blocksBroken="
                        + ((IsDeathMobData) mole).isdeath$getModuleState().getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_wide_cave_wall", timeoutTicks = 420)
    public void moleFindsDistantWallAcrossWideCavePitAt13BlocksAndClimbs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 40, 8));
        List<BlockPos> placed = new ArrayList<>();

        // Rough hollow floor stepping -1 block down across dx=4..12, keeping overhang shelf over dx=0..2
        for (int dx = -2; dx <= 22; dx++) {
            int floorY = (dx >= 4 && dx <= 12) ? -2 : -1;
            for (int dz = -2; dz <= 2; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, floorY, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // Overhead plateau shelf over dx=0..2
        for (int dx = 0; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 4, dz), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        // Only climbable cave wall stands 13 blocks away across the rough floor (dx=13..22)
        for (int dx = 13; dx <= 22; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -2; dy <= 5; dy++) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                }
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("CaveShelfBot",
                        new Vec3(base.getX() + 1.5, base.getY() + 5.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(bot);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getX() >= base.getX() + 13.0 && mole.getY() >= base.getY() + 2.0) {
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 410) {
                String msg = "Mole failed to traverse 13 blocks to cave wall and climb: pos=" + mole.position()
                        + " blocksBroken="
                        + ((IsDeathMobData) mole).isdeath$getModuleState().getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_clean_meadow", timeoutTicks = 200)
    public void moleWalksOpenGrassSlopeCleanlyWithoutDiagonalTrenchGouging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 40, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Upper grass terrace dx=-1..3 (dy=0 grass top -> mob stands at y=1), dropping -1 smoothly onto main meadow dx=4..12 (dy=-1 -> y=0)
        for (int dx = -1; dx <= 12; dx++) {
            for (int dz = -1; dz <= 8; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState());
                if (dx <= 3 && dz <= 2) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, dz), Blocks.GRASS_BLOCK.defaultBlockState());
                }
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        Villager goal = MoleTestHelper.spawnStationaryVillager(level, base.getX() + 9.5, base.getY(), base.getZ() + 6.5);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            int broken = ((IsDeathMobData) mole).isdeath$getModuleState().getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
            if (broken > 0) {
                String msg = "Mole gouged open grass meadow without obstruction: broken=" + broken
                        + " pos=" + mole.position();
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(goal), server);
                helper.assertTrue(false, msg);
                return;
            }
            if (mole.distanceTo(goal) <= 2.2) {
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(goal), server);
                helper.succeed();
                return;
            }
            if (ticks[0] == 190) {
                String msg = "Mole failed to walk diagonal open grass slope cleanly: pos=" + mole.position()
                        + " dist=" + mole.distanceTo(goal);
                MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(goal), server);
                helper.assertTrue(false, msg);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_armor_lock", timeoutTicks = 120)
    public void moleRejectsAllArmorPickupsOffhandAndDispenserArmor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -1, 1, -1, 3, -2, 1, Blocks.STONE.defaultBlockState());

        // Dispenser pointed South at (0, 0, -1) facing the Mole cell (0, 0, 0)
        BlockPos dispenserPos = base.offset(0, 0, -1);
        MoleTestHelper.setTrackedBlock(level, placed, dispenserPos,
                Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.SOUTH));
        if (level.getBlockEntity(dispenserPos) instanceof DispenserBlockEntity dispenser) {
            dispenser.setItem(0, new ItemStack(Items.NETHERITE_CHESTPLATE));
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        List<ItemEntity> droppedItems = new ArrayList<>();
        for (ItemStack stack : List.of(
                new ItemStack(Items.DIAMOND_HELMET),
                new ItemStack(Items.IRON_CHESTPLATE),
                new ItemStack(Items.GOLDEN_LEGGINGS),
                new ItemStack(Items.DIAMOND_BOOTS),
                new ItemStack(Items.SHIELD))) {
            ItemEntity drop = new ItemEntity(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, stack);
            drop.setNoPickUpDelay();
            level.addFreshEntity(drop);
            droppedItems.add(drop);
        }

        // Direct capability check + forced slot writes + redstone pulse on armor dispenser
        boolean tookHelmet = mole.canTakeItem(new ItemStack(Items.DIAMOND_HELMET));
        mole.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        mole.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        MoleTestHelper.setTrackedBlock(level, placed, dispenserPos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());

        Runnable doCleanup = () -> {
            droppedItems.forEach(ItemEntity::discard);
            level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(4.0)).forEach(ItemEntity::discard);
            MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
        };

        MoleTestHelper.assertTrueWithCleanup(helper, !tookHelmet,
                "Mole.canTakeItem must reject armor items", doCleanup);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 20) {
                for (EquipmentSlot slot : new EquipmentSlot[] {
                        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                        EquipmentSlot.FEET, EquipmentSlot.OFFHAND}) {
                    MoleTestHelper.assertTrueWithCleanup(helper, mole.getItemBySlot(slot).isEmpty(),
                            "Mole slot must remain empty: " + slot + "=" + mole.getItemBySlot(slot), doCleanup);
                }
                MoleTestHelper.assertTrueWithCleanup(helper, mole.getMainHandItem().is(Items.IRON_PICKAXE),
                        "Mole must keep IRON_PICKAXE in main hand, got " + mole.getMainHandItem(), doCleanup);
                long uncollectedDrops = droppedItems.stream().filter(drop -> !drop.isRemoved()).count();
                MoleTestHelper.assertTrueWithCleanup(helper, uncollectedDrops == droppedItems.size(),
                        "Mole must leave all ground armor/shield drops untouched, remaining=" + uncollectedDrops,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_hazards", timeoutTicks = 240)
    public void moleWalksThroughFlowingWaterBubbleColumnsDeepLavaAndPowderSnow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Lane 1 (z = 0): Flowing water current (Westbound from source at x=6) + soul sand bubble column at x=3
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -1, 9, -1, 4, -1, 1, Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, -1, 0), Blocks.SOUL_SAND.defaultBlockState());
        for (int dy = 0; dy <= 2; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, dy, 0), Blocks.WATER.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(6, dy, 0), Blocks.WATER.defaultBlockState());
        }
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(7, 0, 0), Blocks.AIR.defaultBlockState());

        // Lane 2 (z = 6): Deep lava tank x=2..5, dy=0..1 inside stone basin
        BlockPos lavaOrigin = base.offset(0, 0, 6);
        MoleTestHelper.buildSealedTunnelSegment(level, placed, lavaOrigin, -1, 9, -1, 3, -1, 1, Blocks.STONE.defaultBlockState());
        for (int dx = 2; dx <= 5; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, lavaOrigin.offset(dx, 0, 0), Blocks.LAVA.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, lavaOrigin.offset(dx, 1, 0), Blocks.LAVA.defaultBlockState());
        }

        // Lane 3 (z = 12): Flush powder snow floor bridge (dx=2..3 at dy=-1 above stone dy=-2) + walkthrough snow block (dx=4, dy=0)
        BlockPos snowOrigin = base.offset(0, 0, 12);
        MoleTestHelper.buildSealedTunnelSegment(level, placed, snowOrigin, -1, 8, -2, 3, -1, 1, Blocks.STONE.defaultBlockState());
        for (int dx = 0; dx <= 7; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, snowOrigin.offset(dx, -1, 0),
                    (dx >= 2 && dx <= 3) ? Blocks.POWDER_SNOW.defaultBlockState() : Blocks.STONE.defaultBlockState());
        }
        MoleTestHelper.setTrackedBlock(level, placed, snowOrigin.offset(4, 0, 0), Blocks.POWDER_SNOW.defaultBlockState());

        Villager waterGoal = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 7.5, base.getY(), base.getZ() + 0.5);
        Villager lavaGoal = MoleTestHelper.spawnStationaryVillager(
                level, lavaOrigin.getX() + 7.5, lavaOrigin.getY(), lavaOrigin.getZ() + 0.5);
        Villager snowGoal = MoleTestHelper.spawnStationaryVillager(
                level, snowOrigin.getX() + 6.5, snowOrigin.getY(), snowOrigin.getZ() + 0.5);

        Zombie waterMole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Zombie lavaMole = MoleTestHelper.spawnMole(level, lavaOrigin.getX() + 0.5, lavaOrigin.getY(), lavaOrigin.getZ() + 0.5);
        Zombie snowMole = MoleTestHelper.spawnMole(level, snowOrigin.getX() + 0.5, snowOrigin.getY(), snowOrigin.getZ() + 0.5);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(waterMole, lavaMole, snowMole),
                List.of(waterGoal, lavaGoal, snowGoal), server);

        final boolean[] waterReached = new boolean[1];
        final boolean[] lavaReached = new boolean[1];
        final boolean[] snowReached = new boolean[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            MoleTestHelper.assertTrueWithCleanup(helper, waterMole.getY() <= base.getY() + 0.35,
                    "Mole must walk along floor against water/bubble column instead of floating, y=" + waterMole.getY(),
                    doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper,
                    !lavaMole.isOnFire() && lavaMole.getHealth() >= lavaMole.getMaxHealth(),
                    "Mole must ignore fire/lava damage completely: fireTicks=" + lavaMole.getRemainingFireTicks()
                            + " hp=" + lavaMole.getHealth(),
                    doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper,
                    snowMole.getTicksFrozen() == 0 && snowMole.getY() >= snowOrigin.getY() - 0.1,
                    "Mole must walk on/through powder snow with zero freeze/sink: frozen="
                            + snowMole.getTicksFrozen() + " y=" + snowMole.getY(),
                    doCleanup);

            if (waterMole.distanceTo(waterGoal) <= 2.3) {
                waterReached[0] = true;
            }
            if (lavaMole.distanceTo(lavaGoal) <= 2.3) {
                lavaReached[0] = true;
            }
            if (snowMole.distanceTo(snowGoal) <= 2.3) {
                snowReached[0] = true;
            }

            if (waterReached[0] && lavaReached[0] && snowReached[0]) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 230) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed hazard traversal: waterReached=" + waterReached[0]
                                + " (pos=" + waterMole.position() + ")"
                                + ", lavaReached=" + lavaReached[0] + " (pos=" + lavaMole.position() + ")"
                                + ", snowReached=" + snowReached[0] + " (pos=" + snowMole.position() + ")",
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_carved_step_prune", timeoutTicks = 120)
    public void molePrunesBlockedCarvedStepWhenFenceRebuiltAndKeepsSubmergedCarvedSteps(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();

        for (int dx = 0; dx <= 5; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, 0), Blocks.STONE.defaultBlockState());
        }
        BlockPos stepBasePos = base.offset(3, 0, 0);
        BlockPos stepAirPos = base.offset(3, 1, 0);
        MoleTestHelper.setTrackedBlock(level, placed, stepBasePos, Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stepAirPos, Blocks.AIR.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stepAirPos.above(), Blocks.AIR.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Runnable doCleanup = () -> {
            MoleSharedBreakPool.removeCarvedUpStep(level, stepAirPos);
            MoleSharedBreakPool.removeCarvedUpStep(level, stepBasePos);
            MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
        };

        Path stepUpPath = new Path(
                List.of(
                        new Node(base.getX() + 2, base.getY(), base.getZ()),
                        new Node(stepAirPos.getX(), stepAirPos.getY(), stepAirPos.getZ())),
                stepAirPos,
                true);
        Vec3 dest = new Vec3(stepAirPos.getX() + 0.5, stepAirPos.getY(), stepAirPos.getZ() + 0.5);

        // 1. Valid open 1x3 carved stone step stays valid
        MoleSharedBreakPool.markCarvedUpStep(level, stepAirPos);
        MoleTestHelper.assertTrueWithCleanup(helper,
                MoleNavigationHelper.isJumplessPathValid(level, mole, stepUpPath, dest)
                        && MoleSharedBreakPool.isCarvedUpStep(level, stepAirPos),
                "Open carved step must stay valid", doCleanup);

        // 2. Flooded/submerged carved step stays valid and is NOT pruned
        MoleTestHelper.setTrackedBlock(level, placed, stepAirPos, Blocks.WATER.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stepAirPos.above(), Blocks.WATER.defaultBlockState());
        MoleTestHelper.assertTrueWithCleanup(helper,
                MoleNavigationHelper.isJumplessPathValid(level, mole, stepUpPath, dest)
                        && MoleSharedBreakPool.isCarvedUpStep(level, stepAirPos),
                "Submerged water carved step must stay valid and passable", doCleanup);

        // 3. Rebuilt obstacle in feet space prunes stale CARVED_STEPS entry immediately
        MoleTestHelper.setTrackedBlock(level, placed, stepAirPos.above(), Blocks.AIR.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stepAirPos, Blocks.OAK_FENCE.defaultBlockState());
        MoleTestHelper.assertTrueWithCleanup(helper,
                !MoleNavigationHelper.isJumplessPathValid(level, mole, stepUpPath, dest)
                        && !MoleSharedBreakPool.isCarvedUpStep(level, stepAirPos),
                "Fence blocking carved step space must fail validation and prune CARVED_STEPS", doCleanup);

        // 4. Fence placed on stepBasePos (collision height 1.5 > 1.01) also fails validation and prunes entry
        MoleTestHelper.setTrackedBlock(level, placed, stepAirPos, Blocks.AIR.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stepBasePos, Blocks.OAK_FENCE.defaultBlockState());
        MoleSharedBreakPool.markCarvedUpStep(level, stepAirPos);
        MoleTestHelper.assertTrueWithCleanup(helper,
                !MoleNavigationHelper.isJumplessPathValid(level, mole, stepUpPath, dest)
                        && !MoleSharedBreakPool.isCarvedUpStep(level, stepAirPos),
                "Fence replacing carved step base must fail validation and prune CARVED_STEPS", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_distant_tunnel", timeoutTicks = 180)
    public void moleTunnelsOver40BlocksBeyondPathProbeLimitAndMinesSilentlyBeyond32Blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Sealed stone tunnel at base with 2-thick stone wall at dx=2..3 and distant sheltered Bot at dx=55 (>40m, >32m)
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base, -1, 7, -1, 3, -1, 1, Blocks.STONE.defaultBlockState());
        for (int dx = 2; dx <= 3; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, 0), Blocks.STONE.defaultBlockState());
        }
        MoleTestHelper.buildSealedTunnelSegment(level, placed, base.offset(53, 0, 0), 0, 4, -1, 3, -2, 2,
                Blocks.STONE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        BotHandle farBot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("Distant55Bot",
                        new Vec3(base.getX() + 55.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        MoleTestHelper.protectBot(farBot);

        Runnable doCleanup = () -> {
            level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(8.0)).forEach(ItemEntity::discard);
            MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), List.of(), server);
        };

        MoleTestHelper.assertTrueWithCleanup(helper,
                !MoleSharedBreakPool.hasPlayerWithin(
                        level, base.offset(2, 0, 0), MoleSharedBreakPool.MINING_FEEDBACK_PLAYER_RANGE_SQR),
                "Expected no player within 32 blocks of distant tunnel wall", doCleanup);
        MoleTestHelper.assertTrueWithCleanup(helper,
                MoleSharedBreakPool.hasPlayerWithin(
                        level, base.offset(55, 0, 0), MoleSharedBreakPool.MINING_FEEDBACK_PLAYER_RANGE_SQR),
                "Expected distant bot to register within 32 blocks of its own position", doCleanup);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (level.getBlockState(base.offset(2, 1, 0)).isAir()
                    && level.getBlockState(base.offset(3, 1, 0)).isAir()
                    && mole.getX() >= base.getX() + 3.2) {
                int broken = ((IsDeathMobData) mole).isdeath$getModuleState()
                        .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(8.0));
                MoleTestHelper.assertTrueWithCleanup(helper, broken >= 4 && drops.isEmpty(),
                        "Expected >= 4 silently mined blocks with 0 drops beyond 32m, broken="
                                + broken + " drops=" + drops.size(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed distant (>40m) silent (>32m) tunneling: pos=" + mole.position()
                                + " target=" + mole.getTarget(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_sim_attack_cooldown", timeoutTicks = 120)
    public void moleHitsRepeatedlyWhileOnLadderAndDeferringVanillaAttackPath(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Lane A: Mole remains on ladder (onClimbable() early return) while repeatedly meleeing Villager
        MoleTestHelper.buildSealedTunnelSegment(
                level, placed, base, -1, 2, -1, 2, -1, 1, Blocks.BEDROCK.defaultBlockState());
        BlockState eastLadder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST);
        BlockState southLadder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH);
        for (int dy = 0; dy <= 1; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(0, dy, 0), eastLadder);
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(1, dy, 0), southLadder);
        }
        Zombie ladderMole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Villager ladderVillager = MoleTestHelper.spawnVulnerableStationaryVillager(
                level, base.getX() + 1.4, base.getY(), base.getZ() + 0.5);
        ladderMole.setTarget(ladderVillager);

        // Lane B: Mole presses into unbreakable barrier below Villager (shouldDeferVanillaAttackPath early return)
        BlockPos laneB = base.offset(0, 0, 6);
        MoleTestHelper.buildSealedTunnelSegment(
                level, placed, laneB, -1, 2, -1, 3, -1, 1, Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, laneB.offset(0, 2, 0), Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, laneB.offset(1, 0, 0), Blocks.BEDROCK.defaultBlockState());
        Zombie deferredMole = MoleTestHelper.spawnMole(level, laneB.getX() + 0.7, laneB.getY(), laneB.getZ() + 0.5);
        Villager deferredVillager = MoleTestHelper.spawnVulnerableStationaryVillager(
                level, laneB.getX() + 1.35, laneB.getY() + 1.0, laneB.getZ() + 0.5);
        deferredMole.setTarget(deferredVillager);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff,
                List.of(ladderMole, deferredMole),
                List.of(ladderVillager, deferredVillager),
                server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ladderVillager.isAlive()) {
                ladderMole.setTarget(ladderVillager);
            }
            if (deferredVillager.isAlive()) {
                deferredMole.setTarget(deferredVillager);
            }
            if (!ladderVillager.isAlive() && !deferredVillager.isAlive()) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole attack cooldown froze in early-return path: ladderHp="
                                + ladderVillager.getHealth() + " (alive=" + ladderVillager.isAlive()
                                + ", onClimbable=" + ladderMole.onClimbable() + ")"
                                + " deferredHp=" + deferredVillager.getHealth()
                                + " (alive=" + deferredVillager.isAlive() + ")",
                        doCleanup);
            }
        });
    }
}
