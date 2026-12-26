package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleMiningController;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live server GameTests for Mole Step 4: 1x2 / 1x3 tunnel digging, no drops, NBT progression, and obstructed wandering.
 */
public final class MoleStep4GameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s4_horizontal_dig", timeoutTicks = 220)
    public void moleBreaks1x2StoneWallWithoutDropsAndSavesProgressToNbt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Seal corridor on all 6 sides so maxFallDistance=256 Mole cannot walk behind dx=-1 or around wall
        for (int dx = -1; dx <= 9; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 3, dz), Blocks.STONE.defaultBlockState());
            }
            for (int dy = 0; dy <= 2; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, -2), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 2), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dy = 0; dy <= 2; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, dy, dz), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(9, dy, dz), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dx = 2; dx <= 4; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                }
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("DigHorizBot",
                        new Vec3(base.getX() + 7.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        final boolean[] observedMiningActionFlag = new boolean[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if ((((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0) {
                observedMiningActionFlag[0] = true;
            }
            if (mole.getX() >= base.getX() + 5.1) {
                // Verify 1x2 tunnel ceiling (dy = 2) stayed STONE and broken blocks dropped ZERO items
                for (int dx = 2; dx <= 4; dx++) {
                    MoleTestHelper.assertTrueWithCleanup(helper,
                            level.getBlockState(base.offset(dx, 2, 0)).is(Blocks.STONE),
                            "Horizontal 1x2 dig must not unnecessarily break block at y+2, x=" + dx,
                            doCleanup);
                }
                List<ItemEntity> dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(10.0));
                MoleTestHelper.assertTrueWithCleanup(helper, dropped.isEmpty(),
                        "Mole broken blocks must drop zero items, found " + dropped.size() + ": "
                                + dropped.stream().map(e -> e.getItem() + "@" + e.blockPosition()).toList(),
                        doCleanup);

                CompoundTag root = new CompoundTag();
                mole.saveWithoutId(root);
                CompoundTag state = root.getCompound("isdeath").getCompound("state");
                int blocksBroken = state.getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                long aliveTicks = state.getLong(MoleMiningController.NBT_ALIVE_TICKS);
                MoleTestHelper.assertTrueWithCleanup(helper, blocksBroken >= 6,
                        "Expected >= 6 stone blocks broken, got " + blocksBroken, doCleanup);
                MoleTestHelper.assertTrueWithCleanup(helper, aliveTicks > 0,
                        "Expected aliveTicks > 0 in NBT", doCleanup);
                MoleTestHelper.assertTrueWithCleanup(helper, observedMiningActionFlag[0],
                        "Expected synced ACTION_FLAG_MINING to be set while Mole mines stone wall", doCleanup);
                MoleMiningController.cleanup(mole);
                MoleTestHelper.assertTrueWithCleanup(helper,
                        (((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) == 0,
                        "Expected synced ACTION_FLAG_MINING to clear on cleanup", doCleanup);

                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 210) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to break 1x2 stone wall cleanly: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s4_upward_dig", timeoutTicks = 260)
    public void moleCarves1x3UpwardThroughSolidRockAndPreservesOpenStairs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Ground start pad (dx=0..1, dy=-1) and solid rock mountain rising across dx=2..5, dy=0..5
        for (int dx = 0; dx <= 5; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // Side and back/front guard walls so Mole stays inside test trench
        for (int dx = -1; dx <= 8; dx++) {
            for (int dy = 0; dy <= 6; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 1), Blocks.STONE.defaultBlockState());
            }
        }
        for (int dy = 0; dy <= 6; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, dy, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(8, dy, 0), Blocks.STONE.defaultBlockState());
        }
        for (int dx = 2; dx <= 5; dx++) {
            int topY = Math.min(3, dx - 1);
            for (int dy = 0; dy <= topY + 2; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
            }
        }
        // Destination platform at dx = 5..7, y = 3 -> surface at base.y + 3
        for (int dx = 5; dx <= 7; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 2, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 3, 0), Blocks.AIR.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 4, 0), Blocks.AIR.defaultBlockState());
        }
        // Decorative stair along top floor to confirm open stairs stay untouched
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(6, 2, 0),
                Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("DigUpBot",
                        new Vec3(base.getX() + 6.5, base.getY() + 3.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getY() >= base.getY() + 2.8 && mole.getX() >= base.getX() + 4.8) {
                MoleTestHelper.assertTrueWithCleanup(helper,
                        level.getBlockState(base.offset(6, 2, 0)).is(Blocks.STONE_STAIRS),
                        "Open staircase block must be preserved during ascent", doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 250) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to carve 1x3 upward staircase: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s4_downward_dig", timeoutTicks = 240)
    public void moleCarves1x3DownwardIntoUndergroundRoom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Solid earth mass x=0..6, y=0..4, z=-1..1; cave floor at y=-1, room hollow at x=4..6, y=0..1, z=0
        for (int dx = 0; dx <= 6; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
            for (int dy = 0; dy <= 3; dy++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 1), Blocks.STONE.defaultBlockState());
            }
        }
        // Solid stone roof/fill separating upper Mole (dx=0, y=4) from lower Bot (dx=5, y=0)
        for (int dx = 0; dx <= 6; dx++) {
            for (int dy = 0; dy <= 3; dy++) {
                boolean roomHollow = (dx >= 4 && dx <= 6 && dy <= 1);
                if (!roomHollow) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
                }
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY() + 4.0, base.getZ() + 0.5);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("DigDownBot",
                        new Vec3(base.getX() + 5.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getY() <= base.getY() + 0.5 && mole.getX() >= base.getX() + 3.8) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 230) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to carve 1x3 downward into underground room: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s4_speed_prog", timeoutTicks = 180)
    public void veteranMoleBreaksDeepslateSignificantlyFasterThanFreshMole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 14, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Two isolated deepslate lanes (z=0 for fresh Mole, z=6 for veteran Mole)
        for (int laneZ : new int[]{0, 6}) {
            for (int dx = 0; dx <= 6; dx++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, laneZ), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, laneZ - 1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, laneZ - 1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, laneZ + 1), Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, laneZ + 1), Blocks.STONE.defaultBlockState());
            }
            for (int dx = 2; dx <= 3; dx++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, laneZ), Blocks.DEEPSLATE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, laneZ), Blocks.DEEPSLATE.defaultBlockState());
            }
        }

        Zombie freshMole = MoleTestHelper.spawnMole(level, base);
        Zombie veteranMole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 6.5);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(freshMole, veteranMole), server);
        CompoundTag veteranState = ((IsDeathMobData) veteranMole).isdeath$getModuleState();
        veteranState.putInt(MoleMiningController.NBT_BLOCKS_BROKEN, 3000);
        veteranState.putLong(MoleMiningController.NBT_ALIVE_TICKS, 120_000L);

        PlayerSimApi.spawn(level, BotSpawnConfig.builder("SpeedBot",
                        new Vec3(base.getX() + 5.5, base.getY(), base.getZ() + 3.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final boolean[] veteranFinishedFirst = new boolean[1];
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean vetBroken = ((IsDeathMobData) veteranMole).isdeath$getModuleState()
                    .getInt(MoleMiningController.NBT_BLOCKS_BROKEN) >= 3004;
            int freshBroken = ((IsDeathMobData) freshMole).isdeath$getModuleState()
                    .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);

            if (vetBroken && !veteranFinishedFirst[0]) {
                veteranFinishedFirst[0] = true;
                MoleTestHelper.assertTrueWithCleanup(helper, freshBroken < 4,
                        "Expected 4x veteran Mole to finish 4 deepslate blocks well before fresh Mole (fresh="
                                + freshBroken + ")",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Veteran Mole did not finish deepslate blocks in time: vet="
                                + ((IsDeathMobData) veteranMole).isdeath$getModuleState()
                                        .getInt(MoleMiningController.NBT_BLOCKS_BROKEN)
                                + " fresh=" + freshBroken,
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s4_wander", timeoutTicks = 180)
    public void wanderingMoleBreaks1x2OnlyWhenObstructedAndNotOnOpenPath(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 18, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Stone runway x = -1..9, z = 0 with closed side/end walls and stone blocker at x = 5 (y=0..1)
        for (int dx = -1; dx <= 9; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, 0), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, -1), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, -1), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, 1), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, 1), Blocks.STONE.defaultBlockState());
        }
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, 1, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(9, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(9, 1, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(5, 0, 0), Blocks.STONE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, base.offset(5, 1, 0), Blocks.STONE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        // No player/target at all: first walk open runway (0 -> 3), then collide into wall at x=5 while walking East
        final boolean[] hitWallStage = new boolean[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            MoleTestHelper.assertTrueWithCleanup(helper, mole.getTarget() == null,
                    "Wander test must have no combat target", doCleanup);

            if (!hitWallStage[0]) {
                if (mole.onGround() && mole.getNavigation().isDone()) {
                    mole.getNavigation().moveTo(base.getX() + 4.2, base.getY(), base.getZ() + 0.5, 1.0);
                }
                if (mole.getX() >= base.getX() + 3.0) {
                    int brokenOpen = ((IsDeathMobData) mole).isdeath$getModuleState()
                            .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                    MoleTestHelper.assertTrueWithCleanup(helper, brokenOpen == 0,
                            "Wandering on unobstructed open floor must break 0 blocks, got " + brokenOpen, doCleanup);
                    hitWallStage[0] = true;
                } else if (ticks[0] == 170) {
                    MoleTestHelper.assertTrueWithCleanup(helper, false,
                            "Wander Mole never reached x=3 blocker approach: pos=" + mole.position(), doCleanup);
                }
                return;
            }

            // Keep pressing East into x=5 blocker so horizontalCollision triggers naturally while obstructed
            if (mole.getX() < base.getX() + 5.6) {
                mole.getMoveControl().setWantedPosition(base.getX() + 7.5, base.getY(), base.getZ() + 0.5, 1.0);
            }
            if (level.getBlockState(base.offset(5, 0, 0)).isAir()
                    && level.getBlockState(base.offset(5, 1, 0)).isAir()) {
                int broken = ((IsDeathMobData) mole).isdeath$getModuleState()
                        .getInt(MoleMiningController.NBT_BLOCKS_BROKEN);
                MoleTestHelper.assertTrueWithCleanup(helper, broken == 2,
                        "Obstructed wandering must break strictly 1x2 blocker (2 blocks), got " + broken, doCleanup);
                MoleTestHelper.assertTrueWithCleanup(helper,
                        level.getBlockState(base.offset(5, -1, 0)).is(Blocks.STONE),
                        "Floor underfoot must not be dug during wandering", doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Wandering Mole failed to break 1x2 stone blocker: pos=" + mole.position(), doCleanup);
            }
        });
    }
}
