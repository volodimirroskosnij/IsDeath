package io.github.volodimirroskosnij.isdeath.gametest.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.gametest.camel.CamelTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.camel.CamelStubModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeController;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeExplosionHelper;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live Minecraft server GameTests verifying every server-to-client animation signal for Kamikaze Camel:
 * steady SLEEP sitting state, SLEEP -> FLIGHT transition on same-Y flat dash, SLEEP -> FLIGHT transition
 * on uphill ballistic arc, ANGER ground-awake state, opaque-wall SLEEP lock, and isolation from vanilla/stub camels.
 */
public final class KamikazeAnimationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "kami_anim_sleep", timeoutTicks = 100)
    public void kamikazeHoldsSteadySleepAnimationSignalsWithoutVisiblePlayers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(camel), server, new AABB(base).inflate(8.0));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            CamelTestHelper.assertTrueWithCleanup(helper, camel.isAlive(),
                    "Idle Kamikaze must remain alive", doCleanup);
            CamelTestHelper.assertTrueWithCleanup(helper,
                    KamikazeModule.ID.equals(((IsDeathMobData) camel).isdeath$getModuleId()),
                    "Kamikaze must keep synced moduleId='kamikaze'", doCleanup);
            CamelTestHelper.assertTrueWithCleanup(helper,
                    camel.isCamelSitting() && camel.getPose() == Pose.SITTING && !camel.isDashing(),
                    "Sleeping Kamikaze must hold sitting && !dashing (SLEEP state) at tick " + ticks[0], doCleanup);

            if (ticks[0] >= 45) {
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "kami_anim_flat_flight", timeoutTicks = 120)
    public void kamikazeTransitionsFromSleepToFlightDuringSameYFlatLeap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildSealedArena(level, placed, base, -2, 18, -1, 6, -3, 3, Blocks.OBSIDIAN.defaultBlockState());

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5);
        AtomicInteger detonations = new AtomicInteger();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> {
            if (mob == camel && summary.activeState()) {
                detonations.incrementAndGet();
            }
        });

        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(camel), server, new AABB(base).inflate(22.0));

        final int[] ticks = new int[1];
        final boolean[] sawSleep = new boolean[1];
        final int[] flightTicks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] <= 5) {
                if (camel.isCamelSitting() && !camel.isDashing()) {
                    sawSleep[0] = true;
                }
                if (ticks[0] == 5) {
                    CamelTestHelper.spawnBot(level, "KamiAnimFlatBot",
                            new Vec3(base.getX() + 14.5, base.getY(), base.getZ() + 0.5),
                            GameType.SURVIVAL, true);
                }
                return;
            }

            if (camel.isAlive() && !camel.isCamelSitting() && (camel.isDashing() || !camel.onGround())) {
                flightTicks[0]++;
            }

            if (detonations.get() == 1) {
                CamelTestHelper.assertTrueWithCleanup(helper, sawSleep[0],
                        "Expected initial SLEEP animation signals before player appeared", doCleanup);
                CamelTestHelper.assertTrueWithCleanup(helper, flightTicks[0] >= 3,
                        "Expected >= 3 ticks of FLIGHT animation signals during flat leap, got " + flightTicks[0],
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Kamikaze flat leap did not complete SLEEP->FLIGHT->detonate: sawSleep="
                                + sawSleep[0] + " flightTicks=" + flightTicks[0] + " dets=" + detonations.get(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "kami_anim_arc_flight", timeoutTicks = 120)
    public void kamikazeTransitionsFromSleepToAirborneFlightDuringBallisticLeap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildSealedArena(level, placed, base, -2, 16, -1, 11, -3, 3, Blocks.OBSIDIAN.defaultBlockState());
        CamelTestHelper.buildFloor(level, placed, base, 9, 14, 3, -2, 2, Blocks.OBSIDIAN.defaultBlockState());

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5);
        AtomicInteger detonations = new AtomicInteger();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> {
            if (mob == camel && summary.activeState()) {
                detonations.incrementAndGet();
            }
        });

        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(camel), server, new AABB(base).inflate(20.0));

        final int[] ticks = new int[1];
        final boolean[] sawSleep = new boolean[1];
        final int[] airborneFlightTicks = new int[1];
        final double[] maxY = {Double.NEGATIVE_INFINITY};

        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] <= 5) {
                if (camel.isCamelSitting() && !camel.isDashing()) {
                    sawSleep[0] = true;
                }
                if (ticks[0] == 5) {
                    CamelTestHelper.spawnBot(level, "KamiAnimArcBot",
                            new Vec3(base.getX() + 11.5, base.getY() + 4.0, base.getZ() + 0.5),
                            GameType.SURVIVAL, true);
                }
                return;
            }

            if (camel.isAlive()) {
                maxY[0] = Math.max(maxY[0], camel.getY());
                if (!camel.isCamelSitting() && !camel.onGround() && camel.isDashing()) {
                    airborneFlightTicks[0]++;
                }
            }

            if (detonations.get() == 1 || (airborneFlightTicks[0] >= 5 && maxY[0] >= base.getY() + 2.0)) {
                CamelTestHelper.assertTrueWithCleanup(helper, sawSleep[0],
                        "Expected initial SLEEP state before uphill wake", doCleanup);
                CamelTestHelper.assertTrueWithCleanup(helper, airborneFlightTicks[0] >= 4,
                        "Expected sustained airborne FLIGHT signals during uphill arc, got "
                                + airborneFlightTicks[0],
                        doCleanup);
                CamelTestHelper.assertTrueWithCleanup(helper, maxY[0] >= base.getY() + 1.5,
                        "Expected ballistic elevation gain during arc flight, maxY=" + maxY[0], doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Kamikaze ballistic arc failed FLIGHT verification: airborneTicks="
                                + airborneFlightTicks[0] + " maxY=" + maxY[0],
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "kami_anim_anger_ground", timeoutTicks = 100)
    public void kamikazeStandingAwakeWithoutDashingExposesAngerVisualSignals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(camel), server, new AABB(base).inflate(8.0));

        // Simulate instant wake on ground before dash flag activates -> must expose ANGER signals
        camel.standUpInstantly();
        camel.setDashing(false);
        camel.setOnGround(true);

        CamelTestHelper.assertTrueWithCleanup(helper,
                !camel.isCamelSitting() && !camel.isDashing() && camel.onGround(),
                "Awake grounded Kamikaze must satisfy ANGER visual predicate (!sitting && !dashing && onGround)",
                doCleanup);

        // On next server tick with no visible player, Kamikaze returns smoothly back to SLEEP pose
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] >= 5) {
                CamelTestHelper.assertTrueWithCleanup(helper,
                        camel.isCamelSitting() && !camel.isDashing() && KamikazeController.isSleeping(camel),
                        "Kamikaze without visible target must settle back into SLEEP pose", doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "kami_anim_wall_occluded", timeoutTicks = 100)
    public void kamikazeBehindOpaqueWallStaysLockedInSleepAnimationState(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildSealedArena(level, placed, base, -1, 11, -1, 5, -3, 3, Blocks.STONE.defaultBlockState());
        for (int dy = 0; dy <= 4; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
                CamelTestHelper.setTrackedBlock(level, placed, base.offset(5, dy, dz),
                        Blocks.STONE.defaultBlockState());
            }
        }

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 2.5, base.getY(), base.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiAnimOccludedBot",
                new Vec3(base.getX() + 8.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(camel), server, new AABB(base).inflate(14.0));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            CamelTestHelper.assertTrueWithCleanup(helper,
                    camel.isAlive() && camel.isCamelSitting() && !camel.isDashing(),
                    "Occluded Kamikaze must stay strictly in SLEEP animation state at tick " + ticks[0],
                    doCleanup);
            if (ticks[0] >= 55) {
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "kami_anim_isolation", timeoutTicks = 80)
    public void kamikazeVisualModuleIdStaysIsolatedFromVanillaStubAndBabyCamels(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildSealedArena(level, placed, base, -4, 10, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        Camel kamikaze = CamelTestHelper.spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Camel vanilla = CamelTestHelper.spawnCamelWithModule(
                level, base.getX() + 3.5, base.getY(), base.getZ() + 0.5, null, false);
        Camel stub1 = CamelTestHelper.spawnCamelWithModule(
                level, base.getX() + 6.5, base.getY(), base.getZ() + 0.5, new CamelStubModule("camel.stub.1"), false);
        Camel baby = CamelTestHelper.spawnCamelWithModule(
                level, base.getX() + 8.5, base.getY(), base.getZ() + 0.5, null, true);

        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(kamikaze, vanilla, stub1, baby), server, new AABB(base).inflate(14.0));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] >= 20) {
                CamelTestHelper.assertTrueWithCleanup(helper,
                        KamikazeModule.ID.equals(((IsDeathMobData) kamikaze).isdeath$getModuleId())
                                && kamikaze.isCamelSitting(),
                        "Adult Kamikaze must expose moduleId='kamikaze' and sitting SLEEP pose", doCleanup);
                CamelTestHelper.assertTrueWithCleanup(helper,
                        ((IsDeathMobData) vanilla).isdeath$getModuleId() == null,
                        "Vanilla Camel must have null moduleId", doCleanup);
                CamelTestHelper.assertTrueWithCleanup(helper,
                        "camel.stub.1".equals(((IsDeathMobData) stub1).isdeath$getModuleId()),
                        "Stub Camel must keep moduleId='camel.stub.1' and not be treated as Kamikaze", doCleanup);
                CamelTestHelper.assertTrueWithCleanup(helper,
                        baby.isBaby() && !KamikazeModule.ID.equals(((IsDeathMobData) baby).isdeath$getModuleId()),
                        "Baby Camel must never receive Kamikaze module or renderer", doCleanup);

                doCleanup.run();
                helper.succeed();
            }
        });
    }
}
