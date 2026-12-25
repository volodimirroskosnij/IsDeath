package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleMiningController;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleSharedBreakPool;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Comprehensive Part-2 edge-case and cross-mechanic simulation suite for Mole v1.11.0.
 */
public final class MoleEdgeSimulationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_height_bounds", timeoutTicks = 220)
    public void moleRespectsWorldHeightLimitsAtBedrockBottomAndSkyCeiling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos xzAnchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Bottom lane at bedrock minBuildHeight (-64): floor -64 is BEDROCK, wall & step at -63..-60
        BlockPos bottomBase = new BlockPos(xzAnchor.getX(), -63, xzAnchor.getZ());
        MoleTestHelper.buildSealedArena(
                level, placed, bottomBase, -1, 7, -1, 3, -1, 1, Blocks.STONE.defaultBlockState());
        for (int dx = -1; dx <= 7; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(
                        level, placed, new BlockPos(bottomBase.getX() + dx, -64, bottomBase.getZ() + dz),
                        Blocks.BEDROCK.defaultBlockState());
            }
        }
        MoleTestHelper.setTrackedBlock(level, placed, bottomBase.offset(2, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, bottomBase.offset(2, 1, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, bottomBase.offset(5, 0, 0), Blocks.STONE.defaultBlockState());
        Zombie bottomMole = MoleTestHelper.spawnMole(
                level, bottomBase.getX() + 0.5, bottomBase.getY(), bottomBase.getZ() + 0.5);
        Villager bottomVillager = MoleTestHelper.spawnStationaryVillager(
                level, bottomBase.getX() + 5.5, bottomBase.getY() + 1.0, bottomBase.getZ() + 0.5);

        // Sky ceiling lane near maxBuildHeight (320): floor 317, corridor 318..319 (no blocks >= 320)
        BlockPos topBase = new BlockPos(xzAnchor.getX(), 318, xzAnchor.getZ() + 8);
        for (int dx = -1; dx <= 7; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(
                        level, placed, topBase.offset(dx, -1, dz), Blocks.BEDROCK.defaultBlockState());
                boolean wall = dx == -1 || dx == 7 || dz == -1 || dz == 1;
                for (int dy = 0; dy <= 1; dy++) {
                    MoleTestHelper.setTrackedBlock(level, placed, topBase.offset(dx, dy, dz),
                            wall ? Blocks.BEDROCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        MoleTestHelper.setTrackedBlock(level, placed, topBase.offset(2, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, topBase.offset(2, 1, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, topBase.offset(5, 0, 0), Blocks.STONE.defaultBlockState());
        Zombie topMole = MoleTestHelper.spawnMole(level, topBase.getX() + 0.5, topBase.getY(), topBase.getZ() + 0.5);
        Villager topVillager = MoleTestHelper.spawnStationaryVillager(
                level, topBase.getX() + 5.5, topBase.getY() + 1.0, topBase.getZ() + 0.5);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(bottomMole, topMole), List.of(bottomVillager, topVillager), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            bottomMole.setTarget(bottomVillager);
            topMole.setTarget(topVillager);

            boolean bottomReached = bottomMole.distanceToSqr(bottomVillager) <= 6.25;
            boolean topReached = topMole.distanceToSqr(topVillager) <= 6.25;
            if (bottomReached && topReached) {
                MoleTestHelper.assertTrueWithCleanup(helper,
                        level.getBlockState(bottomBase.offset(0, -1, 0)).is(Blocks.BEDROCK),
                        "Bottom y=-64 bedrock must stay intact", doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 210) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "World height boundary failed: bottomPos=" + bottomMole.position()
                                + " (distSqr=" + bottomMole.distanceToSqr(bottomVillager)
                                + "), topPos=" + topMole.position()
                                + " (distSqr=" + topMole.distanceToSqr(topVillager) + ")",
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_dimensions", timeoutTicks = 280)
    public void moleOperatesCleanlyInNetherAndEndDimensions(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        ServerLevel nether = server.getLevel(Level.NETHER);
        ServerLevel end = server.getLevel(Level.END);
        helper.assertTrue(nether != null && end != null, "Expected both NETHER and END ServerLevels");

        BlockPos xzAnchor = helper.absolutePos(new BlockPos(4, 0, 4));
        Map<ServerLevel, List<BlockPos>> placedByLevel = new LinkedHashMap<>();

        // Nether Combat Arena: deep lava + netherrack wall towards Villager
        BlockPos netherBase = new BlockPos(xzAnchor.getX(), 80, xzAnchor.getZ());
        List<BlockPos> netherPlaced = placedByLevel.computeIfAbsent(nether, ignored -> new ArrayList<>());
        MoleTestHelper.buildSealedArena(
                nether, netherPlaced, netherBase, -1, 8, -2, 3, -1, 1, Blocks.BEDROCK.defaultBlockState());
        for (int dx = 0; dx <= 7; dx++) {
            MoleTestHelper.setTrackedBlock(
                    nether, netherPlaced, netherBase.offset(dx, -1, 0), Blocks.NETHERRACK.defaultBlockState());
        }
        for (int dx = 2; dx <= 3; dx++) {
            for (int dy = -1; dy <= 0; dy++) {
                MoleTestHelper.setTrackedBlock(
                        nether, netherPlaced, netherBase.offset(dx, dy, 0), Blocks.LAVA.defaultBlockState());
            }
        }
        MoleTestHelper.setTrackedBlock(nether, netherPlaced, netherBase.offset(4, 0, 0), Blocks.NETHERRACK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(nether, netherPlaced, netherBase.offset(4, 1, 0), Blocks.NETHERRACK.defaultBlockState());

        // Nether Idle Ore Chamber (> 96m from both netherGoal and NetherTicker so Mole stays strictly idle)
        BlockPos netherOreBase = netherBase.offset(0, 0, 112);
        MoleTestHelper.buildSealedArena(
                nether, netherPlaced, netherOreBase, -1, 5, -1, 3, -1, 1, Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(
                nether, netherPlaced, netherOreBase.offset(1, 0, 0), Blocks.NETHER_QUARTZ_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(
                nether, netherPlaced, netherOreBase.offset(2, 0, 0), Blocks.NETHER_QUARTZ_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(
                nether, netherPlaced, netherOreBase.offset(2, 1, 0), Blocks.ANCIENT_DEBRIS.defaultBlockState());

        // End Combat Arena: end stone wall
        BlockPos endBase = new BlockPos(xzAnchor.getX(), 80, xzAnchor.getZ());
        List<BlockPos> endPlaced = placedByLevel.computeIfAbsent(end, ignored -> new ArrayList<>());
        MoleTestHelper.buildSealedArena(
                end, endPlaced, endBase, -1, 7, -1, 3, -1, 1, Blocks.BEDROCK.defaultBlockState());
        for (int dx = 2; dx <= 3; dx++) {
            MoleTestHelper.setTrackedBlock(end, endPlaced, endBase.offset(dx, 0, 0), Blocks.END_STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(end, endPlaced, endBase.offset(dx, 1, 0), Blocks.END_STONE.defaultBlockState());
        }

        // Sheltered chunk-ticking bots placed 100 blocks away (> 96m Mole aggro, within simulation distance)
        BlockPos netherTickerPos = netherBase.offset(100, 0, 0);
        MoleTestHelper.buildSealedArena(
                nether, netherPlaced, netherTickerPos, -1, 1, -1, 2, -1, 1, Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.spawnSurvivalBot(nether, "NetherTicker",
                new Vec3(netherTickerPos.getX() + 0.5, netherTickerPos.getY(), netherTickerPos.getZ() + 0.5), true);

        BlockPos endTickerPos = endBase.offset(100, 0, 0);
        MoleTestHelper.buildSealedArena(
                end, endPlaced, endTickerPos, -1, 1, -1, 2, -1, 1, Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.spawnSurvivalBot(end, "EndTicker",
                new Vec3(endTickerPos.getX() + 0.5, endTickerPos.getY(), endTickerPos.getZ() + 0.5), true);

        Zombie netherMole = MoleTestHelper.spawnMole(nether, netherBase.getX() + 0.5, netherBase.getY(), netherBase.getZ() + 0.5);
        Villager netherGoal = MoleTestHelper.spawnStationaryVillager(
                nether, netherBase.getX() + 6.5, netherBase.getY(), netherBase.getZ() + 0.5);
        Zombie netherOreMole = MoleTestHelper.spawnMole(
                nether, netherOreBase.getX() + 0.5, netherOreBase.getY(), netherOreBase.getZ() + 0.5);
        netherOreMole.setPersistenceRequired();
        Zombie endMole = MoleTestHelper.spawnMole(end, endBase.getX() + 0.5, endBase.getY(), endBase.getZ() + 0.5);
        Villager endGoal = MoleTestHelper.spawnStationaryVillager(
                end, endBase.getX() + 5.5, endBase.getY(), endBase.getZ() + 0.5);

        // Force-load entity-ticking chunks around dimension arenas so simulation works regardless of server simDist
        int netherChunkX = netherBase.getX() >> 4;
        int netherChunkZ = netherBase.getZ() >> 4;
        int netherOreChunkX = netherOreBase.getX() >> 4;
        int netherOreChunkZ = netherOreBase.getZ() >> 4;
        int endChunkX = endBase.getX() >> 4;
        int endChunkZ = endBase.getZ() >> 4;
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                nether.setChunkForced(netherChunkX + cx, netherChunkZ + cz, true);
                nether.setChunkForced(netherOreChunkX + cx, netherOreChunkZ + cz, true);
                end.setChunkForced(endChunkX + cx, endChunkZ + cz, true);
            }
        }

        List<Entity> allEntities = List.of(netherMole, netherGoal, netherOreMole, endMole, endGoal);
        Runnable doCleanup = () -> {
            MoleTestHelper.cleanupAll(placedByLevel, prevDiff, allEntities, server);
            for (int cx = -1; cx <= 1; cx++) {
                for (int cz = -1; cz <= 1; cz++) {
                    nether.setChunkForced(netherChunkX + cx, netherChunkZ + cz, false);
                    nether.setChunkForced(netherOreChunkX + cx, netherOreChunkZ + cz, false);
                    end.setChunkForced(endChunkX + cx, endChunkZ + cz, false);
                }
            }
        };

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            netherMole.setTarget(netherGoal);
            endMole.setTarget(endGoal);

            boolean netherDone = netherMole.isAlive() && !netherMole.isOnFire()
                    && netherMole.distanceToSqr(netherGoal) <= 6.25;
            boolean oreMined = netherOreMole.isAlive()
                    && ((IsDeathMobData) netherOreMole).isdeath$getModuleState()
                    .getInt(MoleMiningController.NBT_BLOCKS_BROKEN) >= 2;
            boolean endDone = endMole.isAlive() && endMole.distanceToSqr(endGoal) <= 6.25;

            if (netherDone && oreMined && endDone) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 265) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Nether/End test failed: netherDone=" + netherDone
                                + " (pos=" + netherMole.position() + ", fire=" + netherMole.isOnFire()
                                + "), oreMined=" + oreMined
                                + " (broken=" + ((IsDeathMobData) netherOreMole).isdeath$getModuleState()
                                .getInt(MoleMiningController.NBT_BLOCKS_BROKEN)
                                + "), endDone=" + endDone + " (pos=" + endMole.position() + ")",
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_falling_blocks", timeoutTicks = 280)
    public void moleDigsThroughCollapsingGravelSandAndConcretePowder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Tunnel lane: 3x5 falling gravel/sand/concrete powder overburden above 1x2 path
        MoleTestHelper.buildSealedArena(
                level, placed, base, -1, 8, -1, 5, -1, 1, Blocks.BEDROCK.defaultBlockState());
        BlockState[] falling = {
                Blocks.GRAVEL.defaultBlockState(),
                Blocks.SAND.defaultBlockState(),
                Blocks.RED_CONCRETE_POWDER.defaultBlockState()
        };
        for (int dx = 2; dx <= 4; dx++) {
            for (int dy = 0; dy <= 4; dy++) {
                MoleTestHelper.setTrackedBlock(
                        level, placed, base.offset(dx, dy, 0), falling[(dx + dy) % falling.length]);
            }
        }
        Zombie tunnelMole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Villager tunnelVillager = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 6.5, base.getY(), base.getZ() + 0.5);

        // Staircase lane: 1x3 upward dig through collapsing sand overburden
        BlockPos stairBase = base.offset(0, 0, 6);
        MoleTestHelper.buildSealedArena(
                level, placed, stairBase, -1, 8, -1, 6, -1, 1, Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stairBase.offset(5, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stairBase.offset(5, 1, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stairBase.offset(6, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, stairBase.offset(6, 1, 0), Blocks.STONE.defaultBlockState());
        for (int dx = 2; dx <= 4; dx++) {
            for (int dy = 0; dy <= 5; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, stairBase.offset(dx, dy, 0), Blocks.SAND.defaultBlockState());
            }
        }
        Zombie stairMole = MoleTestHelper.spawnMole(
                level, stairBase.getX() + 0.5, stairBase.getY(), stairBase.getZ() + 0.5);
        Villager stairVillager = MoleTestHelper.spawnStationaryVillager(
                level, stairBase.getX() + 6.5, stairBase.getY() + 2.0, stairBase.getZ() + 0.5);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(tunnelMole, stairMole), List.of(tunnelVillager, stairVillager), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            tunnelMole.setTarget(tunnelVillager);
            stairMole.setTarget(stairVillager);

            boolean tOk = tunnelMole.isAlive() && tunnelMole.distanceToSqr(tunnelVillager) <= 6.25;
            boolean sOk = stairMole.isAlive() && stairMole.distanceToSqr(stairVillager) <= 6.25;
            if (tOk && sOk) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 270) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Falling blocks test failed: tunnelPos=" + tunnelMole.position()
                                + " alive=" + tunnelMole.isAlive()
                                + " | stairPos=" + stairMole.position()
                                + " alive=" + stairMole.isAlive(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_tricky_blocks", timeoutTicks = 320)
    public void moleNavigatesAndBreaksTrickyBlocksDoorsTrapdoorsCobwebMagmaIceHoney(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Lane 1: IRON_DOOR + vertical OAK_TRAPDOOR + CHEST
        MoleTestHelper.buildSealedArena(
                level, placed, base, -1, 8, -1, 3, -1, 1, Blocks.BEDROCK.defaultBlockState());
        BlockState lowerIronDoor = Blocks.IRON_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.WEST)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upperIronDoor = lowerIronDoor.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, 0, 0), lowerIronDoor);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, 1, 0), upperIronDoor);
        BlockState openTrapdoor = Blocks.OAK_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.FACING, Direction.WEST)
                .setValue(TrapDoorBlock.OPEN, Boolean.TRUE);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, 0, 0), openTrapdoor);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, 1, 0), openTrapdoor);
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(4, 0, 0), Blocks.CHEST.defaultBlockState());
        Zombie doorMole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Villager doorVillager = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 6.5, base.getY(), base.getZ() + 0.5);

        // Lane 2: COBWEB + SWEET_BERRY_BUSH + SCAFFOLDING
        BlockPos webBase = base.offset(0, 0, 5);
        MoleTestHelper.buildSealedArena(
                level, placed, webBase, -1, 8, -1, 3, -1, 1, Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, webBase.offset(2, 0, 0), Blocks.COBWEB.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, webBase.offset(2, 1, 0), Blocks.COBWEB.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, webBase.offset(3, 0, 0), Blocks.SWEET_BERRY_BUSH.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, webBase.offset(4, 0, 0), Blocks.SCAFFOLDING.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, webBase.offset(4, 1, 0), Blocks.SCAFFOLDING.defaultBlockState());
        Zombie webMole = MoleTestHelper.spawnMole(level, webBase.getX() + 0.5, webBase.getY(), webBase.getZ() + 0.5);
        Villager webVillager = MoleTestHelper.spawnStationaryVillager(
                level, webBase.getX() + 6.5, webBase.getY(), webBase.getZ() + 0.5);

        // Lane 3: MAGMA_BLOCK + BLUE_ICE + HONEY_BLOCK + SLIME_BLOCK floor
        BlockPos floorBase = base.offset(0, 0, 10);
        MoleTestHelper.buildSealedArena(
                level, placed, floorBase, -1, 8, -1, 4, -1, 1, Blocks.BEDROCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, floorBase.offset(1, -1, 0), Blocks.MAGMA_BLOCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, floorBase.offset(2, -1, 0), Blocks.BLUE_ICE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, floorBase.offset(3, -1, 0), Blocks.HONEY_BLOCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, floorBase.offset(4, -1, 0), Blocks.SLIME_BLOCK.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, floorBase.offset(5, -1, 0), Blocks.MAGMA_BLOCK.defaultBlockState());
        Zombie floorMole = MoleTestHelper.spawnMole(
                level, floorBase.getX() + 0.5, floorBase.getY(), floorBase.getZ() + 0.5);
        Villager floorVillager = MoleTestHelper.spawnStationaryVillager(
                level, floorBase.getX() + 6.5, floorBase.getY(), floorBase.getZ() + 0.5);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff,
                List.of(doorMole, webMole, floorMole),
                List.of(doorVillager, webVillager, floorVillager),
                server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            doorMole.setTarget(doorVillager);
            webMole.setTarget(webVillager);
            floorMole.setTarget(floorVillager);

            boolean dOk = doorMole.isAlive() && doorMole.distanceToSqr(doorVillager) <= 6.25;
            boolean wOk = webMole.isAlive() && webMole.distanceToSqr(webVillager) <= 6.25;
            boolean fOk = floorMole.isAlive() && !floorMole.isOnFire()
                    && floorMole.distanceToSqr(floorVillager) <= 6.25;

            if (dOk && wOk && fOk) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 305) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Tricky blocks failed: doorOk=" + dOk + " pos=" + doorMole.position()
                                + " | webOk=" + wOk + " pos=" + webMole.position()
                                + " | floorOk=" + fOk + " pos=" + floorMole.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_water_lava", timeoutTicks = 380)
    public void moleHandlesWaterLavaCobblestoneCollisionWhileTunneling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(
                level, placed, base, -1, 8, -1, 5, -1, 1, Blocks.BEDROCK.defaultBlockState());

        // Stone wall + active water pouring onto lava source inside tunnel -> dynamic cobble/obsidian hazard
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, 1, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, 0, 0), Blocks.LAVA.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(4, 3, 0), Blocks.WATER.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Villager goal = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 6.5, base.getY(), base.getZ() + 0.5);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(mole), List.of(goal), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            mole.setTarget(goal);
            MoleTestHelper.assertTrueWithCleanup(helper,
                    mole.isAlive() && !mole.isOnFire() && mole.getRemainingFireTicks() <= 0,
                    "Mole must not burn during water+lava collision", doCleanup);

            if (mole.getX() >= base.getX() + 4.8 && mole.distanceToSqr(goal) <= 6.25) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 365) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole stalled at water+lava cobble hazard: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_chunk_border", timeoutTicks = 260)
    public void moleCrossesChunkBorderAndSurvivesChunkUnloadReloadMidMining(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 30, 4));
        int alignedX = anchor.getX() - Math.floorMod(anchor.getX(), 16) + 14;
        BlockPos base = new BlockPos(alignedX, anchor.getY(), anchor.getZ());
        List<BlockPos> placed = new ArrayList<>();

        // localX=14 (dx=0), localX=15 (dx=1, chunk border), localX=16 (dx=2, next chunk) -> dx=4 (+1 step)
        MoleTestHelper.buildSealedArena(
                level, placed, base, -1, 7, -1, 4, -1, 1, Blocks.BEDROCK.defaultBlockState());
        for (int dx = 1; dx <= 3; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, 0), Blocks.STONE.defaultBlockState());
        }
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(4, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(5, 0, 0), Blocks.STONE.defaultBlockState());

        Zombie originalMole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Villager goal = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 5.5, base.getY() + 1.0, base.getZ() + 0.5);

        final Zombie[] activeMole = {originalMole};
        final boolean[] reloadedPhase = {false};
        final int[] brokenBeforeReload = new int[1];

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(activeMole[0]), List.of(goal), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            Zombie mole = activeMole[0];
            mole.setTarget(goal);
            int broken = ((IsDeathMobData) mole).isdeath$getModuleState()
                    .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);

            if (!reloadedPhase[0] && broken >= 2) {
                brokenBeforeReload[0] = broken;
                CompoundTag saved = new CompoundTag();
                mole.saveWithoutId(saved);
                double sx = mole.getX();
                double sy = mole.getY();
                double sz = mole.getZ();
                mole.discard();

                Zombie reloaded = EntityType.ZOMBIE.create(level);
                MoleTestHelper.assertTrueWithCleanup(helper, reloaded != null,
                        "Failed to create reloaded Zombie", doCleanup);
                reloaded.load(saved);
                reloaded.moveTo(sx, sy, sz, 0.0f, 0.0f);
                level.addFreshEntity(reloaded);
                activeMole[0] = reloaded;
                reloadedPhase[0] = true;

                int restoredBroken = ((IsDeathMobData) reloaded).isdeath$getModuleState()
                        .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.assertTrueWithCleanup(helper,
                        restoredBroken == brokenBeforeReload[0]
                                && MoleModule.ID.equals(((IsDeathMobData) reloaded).isdeath$getModuleId())
                                && reloaded.getMainHandItem().is(Items.IRON_PICKAXE)
                                && reloaded.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                        "Reloaded Mole lost state across chunk border: broken=" + restoredBroken, doCleanup);
                return;
            }

            if (reloadedPhase[0]
                    && broken > brokenBeforeReload[0]
                    && mole.getX() >= base.getX() + 3.8
                    && mole.distanceToSqr(goal) <= 6.25) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 250) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Chunk border + reload mid-mining failed: reloaded=" + reloadedPhase[0]
                                + " broken=" + broken + " pos=" + mole.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_ring_512", timeoutTicks = 60)
    public void moleCarvedStepsRingBufferEvictsBoundedAt512Entries(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos anchor = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> marks = new ArrayList<>(600);
        try {
            for (int i = 0; i < 600; i++) {
                BlockPos pos = anchor.offset(i, 0, i % 11);
                marks.add(pos);
                MoleSharedBreakPool.markCarvedUpStep(level, pos);
            }
            for (int i = 0; i < 88; i++) {
                helper.assertFalse(MoleSharedBreakPool.isCarvedUpStep(level, marks.get(i)),
                        "Expected carved step #" + i + " evicted past 512 capacity");
            }
            for (int i = 88; i < 600; i++) {
                helper.assertTrue(MoleSharedBreakPool.isCarvedUpStep(level, marks.get(i)),
                        "Expected carved step #" + i + " retained within 512 capacity");
            }
            helper.succeed();
        } finally {
            for (BlockPos pos : marks) {
                MoleSharedBreakPool.removeCarvedUpStep(level, pos);
            }
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_tnt_barricade", timeoutTicks = 280)
    public void moleAdaptsWhenBotBuildsBarricadesAndTntBlastsTunnel(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> extras = new ArrayList<>();

        // Outer BEDROCK cage (dy=-3..5) with blastable STONE interior layers (dy=-2..1)
        MoleTestHelper.buildSealedArena(
                level, placed, base, -1, 11, -3, 5, -2, 2, Blocks.BEDROCK.defaultBlockState());
        for (int dx = 0; dx <= 10; dx++) {
            for (int dy = -2; dy <= -1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    MoleTestHelper.setTrackedBlock(
                            level, placed, base.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                }
            }
        }
        for (int dx = 2; dx <= 5; dx++) {
            for (int dy = 0; dy <= 1; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = MoleTestHelper.spawnSurvivalBot(level, "BarricadeBot",
                new Vec3(base.getX() + 9.5, base.getY(), base.getZ() + 0.5), true);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(extras);
            all.add(mole);
            all.addAll(level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(12.0)));
            MoleTestHelper.cleanupAll(Map.of(level, placed), prevDiff, all, server);
        };

        final boolean[] chaosTriggered = {false};
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (!chaosTriggered[0] && ticks[0] >= 15) {
                chaosTriggered[0] = true;
                // Dynamic barricade + short-fuse TNT cratering tunnel floor ahead of Mole
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(4, 0, 0), Blocks.OAK_FENCE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(4, 1, 0), Blocks.STONE.defaultBlockState());
                PrimedTnt tnt = new PrimedTnt(
                        level, base.getX() + 6.5, base.getY() + 0.5, base.getZ() + 0.5, bot.asServerPlayer());
                tnt.setFuse(5);
                level.addFreshEntity(tnt);
                extras.add(tnt);
            }

            if (mole.isAlive() && mole.distanceToSqr(bot.asServerPlayer()) <= 6.25 && chaosTriggered[0]) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 270) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed TNT + dynamic barricade adaptation: alive=" + mole.isAlive()
                                + " hp=" + mole.getHealth() + " pos=" + mole.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_crowd_retaliation", timeoutTicks = 260)
    public void moleCrowdRetargetsRetaliatesAgainstShieldAndKnockbackWithVillagersGolem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(
                level, placed, base, -2, 16, -1, 4, -4, 4, Blocks.BEDROCK.defaultBlockState());

        List<Zombie> moles = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            moles.add(MoleTestHelper.spawnMole(
                    level, base.getX() + 0.5, base.getY(), base.getZ() - 1.5 + i));
        }

        // Closer distractors (Villagers + stationary Golem) must stay lower priority than Bots
        Villager decoyVillager1 = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 2.5, base.getY(), base.getZ() - 2.0);
        Villager decoyVillager2 = MoleTestHelper.spawnStationaryVillager(
                level, base.getX() + 2.5, base.getY(), base.getZ() + 2.0);
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        helper.assertTrue(golem != null, "Failed to create IronGolem");
        golem.moveTo(base.getX() + 3.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        golem.setNoAi(true);
        level.addFreshEntity(golem);

        BotHandle farBot = MoleTestHelper.spawnSurvivalBot(level, "ShieldFarBot",
                new Vec3(base.getX() + 13.5, base.getY(), base.getZ() + 0.5), true);
        farBot.asServerPlayer().setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        farBot.asServerPlayer().startUsingItem(InteractionHand.OFF_HAND);

        BotHandle[] closeBotRef = new BotHandle[1];
        List<Entity> extras = List.of(decoyVillager1, decoyVillager2, golem);
        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(moles);
            all.addAll(extras);
            MoleTestHelper.cleanupAll(Map.of(level, placed), prevDiff, all, server);
        };

        final int[] phase = {0};
        final int[] ticks = {0};
        helper.onEachTick(() -> {
            ticks[0]++;
            if (phase[0] == 0 && ticks[0] >= 5) {
                for (Zombie mole : moles) {
                    MoleTestHelper.assertTrueWithCleanup(helper, farBot.asServerPlayer().equals(mole.getTarget()),
                            "All 4 Moles must prioritize FarBot over Villagers/Golem, got " + mole.getTarget(),
                            doCleanup);
                }
                closeBotRef[0] = MoleTestHelper.spawnSurvivalBot(level, "KbAttackerBot",
                        new Vec3(base.getX() + 4.5, base.getY(), base.getZ() + 0.5), true);
                ItemStack kbSword = new ItemStack(Items.DIAMOND_SWORD);
                kbSword.enchant(Enchantments.KNOCKBACK, 2);
                closeBotRef[0].asServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, kbSword);
                // Attacker hits first Mole to test MoleHurtByTargetGoal retaliation + Knockback II survival
                closeBotRef[0].asServerPlayer().attack(moles.get(0));
                phase[0] = 1;
                ticks[0] = 0;
            } else if (phase[0] == 1 && ticks[0] >= 25) {
                for (Zombie mole : moles) {
                    MoleTestHelper.assertTrueWithCleanup(helper,
                            closeBotRef[0].asServerPlayer().equals(mole.getTarget()),
                            "All 4 Moles must switch to closer attacking CloseBot, got " + mole.getTarget(),
                            doCleanup);
                }
                closeBotRef[0].despawn();
                phase[0] = 2;
                ticks[0] = 0;
            } else if (phase[0] == 2 && ticks[0] >= 25) {
                for (Zombie mole : moles) {
                    MoleTestHelper.assertTrueWithCleanup(helper, farBot.asServerPlayer().equals(mole.getTarget()),
                            "After CloseBot despawns, Moles must immediately re-lock FarBot instead of Villager/Golem, got "
                                    + mole.getTarget(),
                            doCleanup);
                }
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_edge_spawn_parity", timeoutTicks = 180)
    public void massMixedSpawnRandomizerNoneChanceAndCommandParitySimulation(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> spawned = new ArrayList<>();
        MoleTestHelper.buildSealedArena(
                level, placed, base, -8, 8, -1, 4, -8, 8, Blocks.BEDROCK.defaultBlockState());

        List<BotHandle> bots = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            BotHandle bot = MoleTestHelper.spawnSurvivalBot(level, "MixedSpawnBot" + i,
                    new Vec3(base.getX() - 4.0 + i * 1.5, base.getY(), base.getZ() + 0.5), true);
            bots.add(bot);
            ((IsDeathPlayerData) bot.asServerPlayer()).isdeath$setNonePercent(1 + (i % 10));
        }

        long evenMillis = LocalDateTime.of(2026, 12, 4, 14, 16, 18, 20_000_000)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli();
        ServerPlayer firstPlayer = bots.get(0).asServerPlayer();
        int beforePct = ((IsDeathPlayerData) firstPlayer).isdeath$getNonePercent();
        NoneChanceService.onPlayerJoin(firstPlayer, evenMillis, ZoneOffset.UTC);
        helper.assertTrue(((IsDeathPlayerData) firstPlayer).isdeath$getNonePercent() == beforePct + 1,
                "Even timestamp join must increment none%");
        firstPlayer.kill();
        helper.assertTrue(((IsDeathPlayerData) firstPlayer).isdeath$getNonePercent() == NoneChanceService.BASE_PERCENT,
                "Death must reset none% back to 1%");

        Zombie firstRolledAdult = null;
        String firstSavedModule = null;
        for (int i = 0; i < 50; i++) {
            Zombie z = EntityType.ZOMBIE.create(level);
            helper.assertTrue(z != null, "Failed to create Zombie");
            z.moveTo(base.getX() + 0.5 + (i % 5), base.getY(), base.getZ() - 4.0 + (i / 10.0), 0.0f, 0.0f);
            z.setBaby(false);
            MobModuleSpawnService.SpawnRollResult res =
                    MobModuleSpawnService.onEntityLoad(z, level, evenMillis + i * 3571L);
            if (res != MobModuleSpawnService.SpawnRollResult.LUCKY_TIE_DISCARDED) {
                level.addFreshEntity(z);
                spawned.add(z);
                if (firstRolledAdult == null) {
                    firstRolledAdult = z;
                    firstSavedModule = ((IsDeathMobData) z).isdeath$getModuleId();
                }
            }
        }
        for (int i = 0; i < 10; i++) {
            Zombie baby = EntityType.ZOMBIE.create(level);
            helper.assertTrue(baby != null, "Failed to create Baby Zombie");
            baby.moveTo(base.getX() - 2.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
            baby.setBaby(true);
            level.addFreshEntity(baby);
            MobModuleSpawnService.onEntityLoad(baby, level, evenMillis + i);
            spawned.add(baby);
            helper.assertTrue(((IsDeathMobData) baby).isdeath$getModuleId() == null,
                    "Baby Zombie must stay unrolled");

            Husk husk = EntityType.HUSK.create(level);
            helper.assertTrue(husk != null, "Failed to create Husk");
            husk.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
            level.addFreshEntity(husk);
            MobModuleSpawnService.onEntityLoad(husk, level, evenMillis + i);
            spawned.add(husk);
            helper.assertTrue(((IsDeathMobData) husk).isdeath$getModuleId() == null,
                    "Husk must stay unrolled");
        }

        // Verify zero re-roll after reload
        helper.assertTrue(firstRolledAdult != null, "Expected rolled adult zombie");
        CompoundTag savedTag = new CompoundTag();
        firstRolledAdult.saveWithoutId(savedTag);
        Zombie reloaded = EntityType.ZOMBIE.create(level);
        helper.assertTrue(reloaded != null, "Failed to create reloaded Zombie");
        reloaded.load(savedTag);
        MobModuleSpawnService.onEntityLoad(reloaded, level, evenMillis + 99999L);
        helper.assertTrue(java.util.Objects.equals(firstSavedModule, ((IsDeathMobData) reloaded).isdeath$getModuleId()),
                "Reloaded Zombie must not re-roll its moduleId");
        spawned.add(reloaded);

        Path tempPngDir = Files.createTempDirectory("isdeath_edge_png_");
        IsDeathCommand.setPngOutputDirForTests(tempPngDir);
        try {
            ServerPlayer cmdRunner = bots.get(1).asServerPlayer();
            for (int i = 0; i < 3; i++) {
                server.getCommands().performPrefixedCommand(
                        cmdRunner.createCommandSourceStack(),
                        "isdeath spawn minecraft:zombie random");
            }
            server.getCommands().performPrefixedCommand(
                    cmdRunner.createCommandSourceStack(),
                    "isdeath spawn minecraft:zombie ?");
            server.getCommands().performPrefixedCommand(
                    cmdRunner.createCommandSourceStack(),
                    "isdeath spawn minecraft:zombie 00111111");
        } finally {
            IsDeathCommand.setPngOutputDirForTests(null);
            MoleTestHelper.deleteTreeQuietly(tempPngDir);
            spawned.addAll(level.getEntitiesOfClass(Zombie.class, new AABB(base).inflate(12.0)));
            spawned.addAll(level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(12.0)));
            MoleTestHelper.cleanupAll(Map.of(level, placed), prevDiff, spawned, server);
        }
        helper.succeed();
    }
}
