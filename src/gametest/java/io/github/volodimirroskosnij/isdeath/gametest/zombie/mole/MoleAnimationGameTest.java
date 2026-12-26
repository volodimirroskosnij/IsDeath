package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleMiningController;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;

/**
 * Live Minecraft server GameTests verifying every server-to-client animation signal for Mole Zombie:
 * idle/walk neutrality, chase aggression, flicker-free mining flag across consecutive blocks,
 * idle ore mining flag lifecycle, melee swing vs mining separation, ladder climb override,
 * and flag cleanup on module detach.
 */
public final class MoleAnimationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_anim_idle_walk", timeoutTicks = 100)
    public void moleIdleAndWalkKeepMiningAndAggressiveSignalsCleared(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(level, placed, base, -3, 7, -1, 4, -3, 3, Blocks.STONE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);

        Zombie vanillaZombie = EntityType.ZOMBIE.create(level);
        if (vanillaZombie == null) {
            throw new IllegalStateException("Failed to create vanilla Zombie");
        }
        vanillaZombie.moveTo(base.getX() + 3.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        vanillaZombie.setBaby(false);
        MobModuleSpawnService.spawnWithExplicitModule(vanillaZombie, level, null);

        Zombie stubZombie = EntityType.ZOMBIE.create(level);
        if (stubZombie == null) {
            throw new IllegalStateException("Failed to create stub Zombie");
        }
        stubZombie.moveTo(base.getX() + 5.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        stubZombie.setBaby(false);
        MobModuleSpawnService.spawnWithExplicitModule(stubZombie, level, new ZombieStubModule("zombie.stub.1"));

        Runnable doCleanup = () -> MoleTestHelper.cleanup(
                level, placed, prevDiff, List.of(mole, vanillaZombie, stubZombie), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean moleMining = (((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0;
            MoleTestHelper.assertTrueWithCleanup(helper, !moleMining,
                    "Idle/walking Mole with no obstacles/ores must not set ACTION_FLAG_MINING", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, !mole.isAggressive(),
                    "Idle Mole without target must not be aggressive", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, !mole.onClimbable(),
                    "Idle Mole on flat floor must not report onClimbable", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, !mole.swinging,
                    "Idle Mole must not report melee swinging", doCleanup);

            MoleTestHelper.assertTrueWithCleanup(helper,
                    ((IsDeathMobData) vanillaZombie).isdeath$getActionFlags() == 0
                            && ((IsDeathMobData) vanillaZombie).isdeath$getModuleId() == null,
                    "Vanilla zombie must never receive Mole module or action flags", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper,
                    ((IsDeathMobData) stubZombie).isdeath$getActionFlags() == 0
                            && "zombie.stub.1".equals(((IsDeathMobData) stubZombie).isdeath$getModuleId()),
                    "Stub zombie must never receive Mole action flags", doCleanup);

            if (ticks[0] >= 35) {
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_anim_chase", timeoutTicks = 120)
    public void moleChaseSignalsAggressionAndMotionWithoutMiningFlag(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(level, placed, base, -1, 18, -1, 4, -2, 2, Blocks.STONE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5);
        MoleTestHelper.spawnSurvivalBot(level, "MoleAnimChaseBot",
                new Vec3(base.getX() + 15.5, base.getY(), base.getZ() + 0.5), true);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        final int[] chaseTicks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean mining = (((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0;
            MoleTestHelper.assertTrueWithCleanup(helper, !mining,
                    "Open-corridor chasing Mole must not set ACTION_FLAG_MINING", doCleanup);

            double speed = Math.hypot(mole.getDeltaMovement().x, mole.getDeltaMovement().z);
            if (mole.isAggressive() && !mole.onClimbable() && (speed > 0.05 || mole.walkAnimation.speed() > 0.08f)) {
                chaseTicks[0]++;
            }

            if (mole.getX() >= base.getX() + 6.5 && chaseTicks[0] >= 10) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to produce sustained CHASE animation signals: pos=" + mole.position()
                                + " aggro=" + mole.isAggressive() + " chaseTicks=" + chaseTicks[0],
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_anim_mining_smooth", timeoutTicks = 240)
    public void moleMiningFlagStaysContinuousAcrossMultiBlockWallWithoutFlicker(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(
                level, placed, base, -1, 10, -1, 3, -2, 2, Blocks.STONE.defaultBlockState());
        for (int dx = 3; dx <= 5; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, dy, dz),
                            Blocks.STONE.defaultBlockState());
                }
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5);
        MoleTestHelper.spawnSurvivalBot(level, "MoleAnimMineBot",
                new Vec3(base.getX() + 8.5, base.getY(), base.getZ() + 0.5), true);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        final int[] miningTicks = new int[1];
        final int[] singleTickFlickers = new int[1];
        final boolean[] prevMining = new boolean[1];
        final boolean[] prevPrevMining = new boolean[1];
        final boolean[] clearedAfterWall = new boolean[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            boolean mining = (((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0;
            if (mining) {
                miningTicks[0]++;
            }
            // Detect a 1-tick OFF flicker (true -> false -> true) during continuous wall excavation
            if (prevPrevMining[0] && !prevMining[0] && mining && mole.getX() < base.getX() + 6.0) {
                singleTickFlickers[0]++;
            }
            prevPrevMining[0] = prevMining[0];
            prevMining[0] = mining;

            if (mole.getX() >= base.getX() + 6.3 && !mining) {
                clearedAfterWall[0] = true;
            }

            if (clearedAfterWall[0] && miningTicks[0] >= 12) {
                MoleTestHelper.assertTrueWithCleanup(helper, singleTickFlickers[0] == 0,
                        "ACTION_FLAG_MINING flickered OFF for 1 tick between consecutive blocks: count="
                                + singleTickFlickers[0],
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 230) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed smooth mining animation signal test: pos=" + mole.position()
                                + " miningTicks=" + miningTicks[0] + " clearedAfterWall=" + clearedAfterWall[0],
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_anim_idle_ore", timeoutTicks = 220)
    public void moleIdleOreMiningSetsMiningFlagAndClearsWhenVeinExhausted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(level, placed, base, -2, 6, -1, 4, -2, 2, Blocks.STONE.defaultBlockState());
        BlockPos ore1 = base.offset(2, 0, 0);
        BlockPos ore2 = base.offset(2, 1, 0);
        MoleTestHelper.setTrackedBlock(level, placed, ore1, Blocks.COAL_ORE.defaultBlockState());
        MoleTestHelper.setTrackedBlock(level, placed, ore2, Blocks.COAL_ORE.defaultBlockState());

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        final boolean[] sawMining = new boolean[1];
        final int[] ticksAfterVeinCleared = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean mining = (((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0;
            if (mining) {
                sawMining[0] = true;
            }
            boolean bothBroken = level.getBlockState(ore1).isAir() && level.getBlockState(ore2).isAir();
            if (bothBroken) {
                ticksAfterVeinCleared[0]++;
                if (ticksAfterVeinCleared[0] >= 12) {
                    MoleTestHelper.assertTrueWithCleanup(helper, sawMining[0],
                            "Expected ACTION_FLAG_MINING during idle coal ore mining", doCleanup);
                    MoleTestHelper.assertTrueWithCleanup(helper, !mining,
                            "Expected ACTION_FLAG_MINING to clear after ore vein is exhausted", doCleanup);
                    doCleanup.run();
                    helper.succeed();
                    return;
                }
            }
            if (ticks[0] == 210) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed idle ore mining animation test: ore1Air=" + level.getBlockState(ore1).isAir()
                                + " ore2Air=" + level.getBlockState(ore2).isAir() + " sawMining=" + sawMining[0],
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_anim_attack_separation", timeoutTicks = 180)
    public void moleMeleeAttackImmediatelyClearsMiningFlagAndTriggersSwinging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(level, placed, base, -1, 7, -1, 4, -2, 2, Blocks.STONE.defaultBlockState());
        for (int dy = 0; dy <= 2; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, dy, dz),
                        Blocks.STONE.defaultBlockState());
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.8, base.getY(), base.getZ() + 0.5);
        MoleTestHelper.spawnSurvivalBot(level, "MoleAnimAttackBot",
                new Vec3(base.getX() + 3.8, base.getY(), base.getZ() + 0.5), true);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        final boolean[] sawMining = new boolean[1];
        final int[] distinctMeleeSwings = new int[1];
        final boolean[] prevMeleeSwinging = new boolean[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            boolean mining = (((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0;
            if (mining) {
                sawMining[0] = true;
            }
            boolean meleeSwing = mole.swinging && !mining;
            if (meleeSwing && !prevMeleeSwinging[0]) {
                distinctMeleeSwings[0]++;
            }
            prevMeleeSwinging[0] = meleeSwing;

            if (sawMining[0] && distinctMeleeSwings[0] >= 2) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Expected mining->melee attack transition with >= 2 clean swings: sawMining="
                                + sawMining[0] + " meleeSwings=" + distinctMeleeSwings[0]
                                + " pos=" + mole.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_anim_climb", timeoutTicks = 160)
    public void moleLadderClimbSetsOnClimbableAndSuppressesMiningFlag(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(level, placed, base, -1, 7, -1, 10, -2, 2, Blocks.STONE.defaultBlockState());

        // Solid climb shaft backing wall at dx=4, dy=0..6 and upper platform at dx=4..6, dy=6
        for (int dy = 0; dy <= 6; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(4, dy, dz),
                        Blocks.STONE.defaultBlockState());
            }
        }
        for (int dx = 4; dx <= 6; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(dx, 6, dz),
                        Blocks.STONE.defaultBlockState());
            }
        }
        for (int dy = 0; dy <= 6; dy++) {
            MoleTestHelper.setTrackedBlock(level, placed, base.offset(3, dy, 0),
                    Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5);
        MoleTestHelper.spawnSurvivalBot(level, "MoleAnimClimbBot",
                new Vec3(base.getX() + 5.2, base.getY() + 7.0, base.getZ() + 0.5), true);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        final int[] climbTicks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean mining = (((IsDeathMobData) mole).isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0;
            if (mole.onClimbable()) {
                climbTicks[0]++;
                MoleTestHelper.assertTrueWithCleanup(helper, !mining,
                        "Mole on ladder must clear ACTION_FLAG_MINING so CLIMB animation never conflicts", doCleanup);
            }
            if (climbTicks[0] >= 5 && mole.getY() >= base.getY() + 2.0) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 150) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole failed to trigger sustained CLIMB signals on ladder: pos=" + mole.position()
                                + " climbTicks=" + climbTicks[0],
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mole_anim_flag_reset", timeoutTicks = 120)
    public void moleCleanupAndModuleDetachResetSyncedActionFlags(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        MoleTestHelper.buildSealedArena(level, placed, base, -1, 7, -1, 4, -2, 2, Blocks.STONE.defaultBlockState());
        for (int dy = 0; dy <= 2; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, base.offset(2, dy, dz),
                        Blocks.OBSIDIAN.defaultBlockState());
            }
        }

        Zombie mole = MoleTestHelper.spawnMole(level, base.getX() + 0.8, base.getY(), base.getZ() + 0.5);
        MoleTestHelper.spawnSurvivalBot(level, "MoleAnimResetBot",
                new Vec3(base.getX() + 5.0, base.getY(), base.getZ() + 0.5), true);

        Runnable doCleanup = () -> MoleTestHelper.cleanup(level, placed, prevDiff, List.of(mole), server);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            IsDeathMobData data = (IsDeathMobData) mole;
            if ((data.isdeath$getActionFlags() & MoleModule.ACTION_FLAG_MINING) != 0) {
                MoleMiningController.cleanup(mole);
                MoleTestHelper.assertTrueWithCleanup(helper, data.isdeath$getActionFlags() == 0,
                        "MoleMiningController.cleanup must immediately clear ACTION_FLAG_MINING", doCleanup);

                data.isdeath$setActionFlags(MoleModule.ACTION_FLAG_MINING);
                MoleTestHelper.assertTrueWithCleanup(helper, data.isdeath$getActionFlags() == MoleModule.ACTION_FLAG_MINING,
                        "Expected manual flag set before module detach check", doCleanup);
                data.isdeath$setModuleId(null);
                MoleTestHelper.assertTrueWithCleanup(helper, data.isdeath$getActionFlags() == 0,
                        "Detaching module must reset synced action flags to 0", doCleanup);

                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                MoleTestHelper.assertTrueWithCleanup(helper, false,
                        "Mole never started mining obsidian wall to test flag reset: pos=" + mole.position(),
                        doCleanup);
            }
        });
    }
}
