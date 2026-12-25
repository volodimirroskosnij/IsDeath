package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleTargetGoal;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Live server GameTests for Mole Step 3: 96-block wallhack targeting, player priority, fearless cliffs, ladders, stairs.
 */
public final class MoleStep3GameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s3_wallhack", timeoutTicks = 100)
    public void moleDetectsPlayerThroughSolidWallUpTo96Blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 20, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Mole pad at base; Bot sealed inside stone box 88 blocks east (within 96 blocks, beyond vanilla 35)
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        BlockPos shelterCenter = base.offset(88, 0, 0);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 3; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean shell = Math.abs(dx) == 2 || dy == -1 || dy == 3 || Math.abs(dz) == 2;
                    if (shell) {
                        MoleTestHelper.setTrackedBlock(
                                level, placed, shelterCenter.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        MoleTestHelper.assertTrueWithCleanup(helper,
                mole.getAttributeValue(Attributes.FOLLOW_RANGE) >= MoleTargetGoal.TARGET_RANGE,
                "Mole follow range must be >= 96.0, got " + mole.getAttributeValue(Attributes.FOLLOW_RANGE),
                doCleanup);
        MoleTestHelper.assertTrueWithCleanup(helper,
                mole.getMaxFallDistance() >= MoleModule.MAX_FALL_DISTANCE,
                "Mole max fall distance must be >= 256, got " + mole.getMaxFallDistance(),
                doCleanup);

        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("WallhackBot",
                        new Vec3(shelterCenter.getX() + 0.5, shelterCenter.getY(), shelterCenter.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        ServerPlayer player = bot.asServerPlayer();

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getTarget() == player) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 90) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to target Bot 88 blocks through wall: target=" + mole.getTarget(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s3_priority", timeoutTicks = 120)
    public void molePrioritizesDistantPlayerOverCloserVillagerAndIronGolem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 20, 4));
        List<BlockPos> placed = new ArrayList<>();

        for (int dx = -2; dx <= 6; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // Seal remote player 60 blocks east
        BlockPos remoteShelter = base.offset(60, 0, 0);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 3; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) == 2 || dy == -1 || dy == 3 || Math.abs(dz) == 2) {
                        MoleTestHelper.setTrackedBlock(
                                level, placed, remoteShelter.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }

        Villager villager = EntityType.VILLAGER.create(level);
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        if (villager == null || golem == null) {
            if (villager != null) {
                villager.discard();
            }
            if (golem != null) {
                golem.discard();
            }
            MoleTestHelper.cleanup(level, placed, prevDiff, List.of(), server);
            helper.assertTrue(false, "Failed to create Villager or IronGolem");
            return;
        }
        villager.moveTo(base.getX() + 3.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        villager.setNoAi(true);
        level.addFreshEntity(villager);

        golem.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 1.5, 0.0f, 0.0f);
        golem.setNoAi(true);
        level.addFreshEntity(golem);

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(mole, villager, golem), server);

        final BotHandle[] spawnedBot = new BotHandle[1];
        final boolean[] sawNonPlayerFirst = new boolean[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (!sawNonPlayerFirst[0]) {
                if (mole.getTarget() == villager || mole.getTarget() == golem) {
                    sawNonPlayerFirst[0] = true;
                    spawnedBot[0] = PlayerSimApi.spawn(level, BotSpawnConfig.builder("PriorityBot",
                                    new Vec3(remoteShelter.getX() + 0.5, remoteShelter.getY(), remoteShelter.getZ() + 0.5))
                            .gameMode(GameType.SURVIVAL)
                            .ephemeral(true)
                            .build());
                } else if (ticks[0] == 110) {
                    MoleTestHelper.assertTrueWithCleanup(helper, false,
                            "Mole never acquired Villager/Golem before remote player check", doCleanup);
                }
                return;
            }
            if (ticks[0] == 25 && spawnedBot[0] != null) {
                // Non-player hit must not steal aggro from distant player
                mole.setLastHurtByMob(golem);
            }
            if (spawnedBot[0] != null && mole.getTarget() == spawnedBot[0].asServerPlayer() && ticks[0] > 30) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to prioritize distant player over non-player: target=" + mole.getTarget(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s3_cliff", timeoutTicks = 180)
    public void moleWalksFearlesslyOffTallCliffWithFullHealth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 2, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Upper ledge 10 blocks above lower floor: x = 0..4, y = +10; drop off East edge to x = 4..10, y = 0
        for (int dx = -1; dx <= 3; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 9, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // Railings on West/North/South edges of upper ledge so Mole steps straight East off cliff
        for (int dx = -1; dx <= 3; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 10, -2), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 11, -2), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 10, 2), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 11, 2), Blocks.STONE.defaultBlockState());
        }
        for (int dz = -2; dz <= 2; dz++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, 10, dz), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(-1, 11, dz), Blocks.STONE.defaultBlockState());
        }
        // Lower landing pad
        for (int dx = 2; dx <= 11; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY() + 10.0, base.getZ() + 0.5);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("CliffBot",
                        new Vec3(base.getX() + 8.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.getY() <= base.getY() + 0.5 && mole.onGround()) {
                MoleTestHelper.assertTrueWithCleanup(helper,
                        mole.getHealth() >= mole.getMaxHealth(),
                        "Mole must take zero fall damage dropping off 10-block cliff, hp=" + mole.getHealth(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to drop off 10-block cliff: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s3_ladder", timeoutTicks = 220)
    public void moleClimbsLadderAndReachesTopPlatform(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 4, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Ground approach pad from x = 0..4, z = -2..2 at y = -1
        for (int dx = 0; dx <= 4; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // 5-block tall solid tower: x = 4..6, y = 0..4, z = -1..1
        for (int dx = 4; dx <= 6; dx++) {
            for (int dy = 0; dy <= 4; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                }
            }
        }
        // Guard rails around sides/back of top platform (y = 5..6) so Mole stays on top
        for (int dx = 4; dx <= 6; dx++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 5, -2), Blocks.STONE.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 5, 2), Blocks.STONE.defaultBlockState());
        }
        for (int dz = -1; dz <= 1; dz++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(7, 5, dz), Blocks.STONE.defaultBlockState());
        }
        // Vertical ladder on West side of tower (x = 3, y = 0..4, z = 0) facing WEST
        BlockState westLadder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST);
        for (int dy = 0; dy <= 4; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, dy, 0), westLadder);
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("LadderBot",
                        new Vec3(base.getX() + 5.5, base.getY() + 5.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.onGround() && mole.getY() >= base.getY() + 4.95 && mole.getX() >= base.getX() + 4.1) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 210) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to climb ladder onto top platform: pos=" + mole.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_s3_stairs", timeoutTicks = 180)
    public void moleWalksUpStairsToElevatedTarget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 4, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Ground start pad
        for (int dx = 0; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // 5-step East-ascending stone stairs at x = 2..6, y = 0..4
        BlockState eastStairs = Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        for (int step = 0; step < 5; step++) {
            for (int fillY = -1; fillY < step; fillY++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(2 + step, fillY, 0), Blocks.STONE.defaultBlockState());
            }
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(2 + step, step, 0), eastStairs);
        }
        // Top landing platform at x = 7..9, y = 4
        for (int dx = 7; dx <= 9; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 4, dz), Blocks.STONE.defaultBlockState());
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("StairBot",
                        new Vec3(base.getX() + 8.5, base.getY() + 5.0, base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (mole.onGround() && mole.getY() >= base.getY() + 4.95 && mole.getX() >= base.getX() + 7.1) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to walk up stairs: pos=" + mole.position(), doCleanup);
            }
        });
    }
}
