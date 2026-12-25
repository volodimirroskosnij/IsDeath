package io.github.volodimirroskosnij.isdeath.gametest.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.gametest.camel.CamelTestHelper;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeController;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeExplosionHelper;
import io.github.volodimirroskosnij.playersim.api.BehaviorSpec;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.core.behavior.PatrolRoute;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live server gameplay, ballistics, LOS, real-projectile, fluid, hazard, and crater simulations for Kamikaze Camel.
 */
public final class KamikazeSimulationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_8dirs", timeoutTicks = 140)
    public void kamikazeLeapsInAllFourCardinalDirectionsAndFourDiagonals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Camel> camels = new ArrayList<>();

        int[] heights = {-30, 0, 30, 60, 90, 120, 150, 180};
        int[] targetDx = {11, -11, 0, 0, 8, -8, 8, -8};
        int[] targetDz = {0, 0, 11, -11, 8, 8, -8, -8};
        Vec3[] startPositions = new Vec3[8];
        Vec3[] unitDirs = new Vec3[8];

        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        for (int i = 0; i < 8; i++) {
            BlockPos laneOrigin = new BlockPos(anchor.getX(), heights[i], anchor.getZ());
            int minX = Math.min(-3, targetDx[i] - 3);
            int maxX = Math.max(3, targetDx[i] + 3);
            int minZ = Math.min(-3, targetDz[i] - 3);
            int maxZ = Math.max(3, targetDz[i] + 3);
            CamelTestHelper.buildFloor(
                    level, placed, laneOrigin, minX, maxX, -1, minZ, maxZ, Blocks.BEDROCK.defaultBlockState());

            Vec3 start = new Vec3(laneOrigin.getX() + 0.5, laneOrigin.getY(), laneOrigin.getZ() + 0.5);
            Vec3 target = new Vec3(
                    laneOrigin.getX() + targetDx[i] + 0.5, laneOrigin.getY(), laneOrigin.getZ() + targetDz[i] + 0.5);
            startPositions[i] = start;
            unitDirs[i] = target.subtract(start).normalize();

            camels.add(CamelTestHelper.spawnKamikaze(level, start.x, start.y, start.z));
            CamelTestHelper.spawnBot(level, "KamiDirBot" + i, target, GameType.SURVIVAL, true);
        }

        AABB cleanupBox = new AABB(
                anchor.getX() - 24, -40, anchor.getZ() - 24,
                anchor.getX() + 24, 200, anchor.getZ() + 24);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, camels, server, cleanupBox);

        boolean[] sawLeap = new boolean[8];
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            for (int i = 0; i < camels.size(); i++) {
                Camel c = camels.get(i);
                if (!c.isRemoved() && KamikazeController.isLeaping(c)) {
                    sawLeap[i] = true;
                }
            }
            if (detonations.size() == 8) {
                for (int i = 0; i < 8; i++) {
                    Camel c = camels.get(i);
                    KamikazeExplosionHelper.DetonationSummary s = detonations.get(c.getUUID());
                    double progress = s != null ? s.origin().subtract(startPositions[i]).dot(unitDirs[i]) : -1.0;
                    boolean ok = sawLeap[i]
                            && s != null
                            && s.activeState()
                            && s.explosionCount() == 10
                            && s.powerPerExplosion() == 6.0f
                            && c.isRemoved()
                            && progress >= 4.5;
                    CamelTestHelper.assertTrueWithCleanup(helper, ok,
                            "Lane " + i + " failed 8-dir leap: sawLeap=" + sawLeap[i]
                                    + " progress=" + progress + " summary=" + s,
                            doCleanup);
                }
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 125) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Only " + detonations.size() + "/8 directional camels detonated in 125 ticks", doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_vertical", timeoutTicks = 140)
    public void kamikazeLeapsUpToElevatedTowerAndDownIntoDeepRavine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Lane 1 (Y=10): Uphill leap onto a +5 block stone tower 9 blocks away
        BlockPos towerBase = new BlockPos(anchor.getX(), 10, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, towerBase, -3, 13, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        for (int dx = 8; dx <= 10; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    CamelTestHelper.setTrackedBlock(
                            level, placed, towerBase.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
                }
            }
        }
        Camel uphillCamel = CamelTestHelper.spawnKamikaze(
                level, towerBase.getX() + 0.5, towerBase.getY(), towerBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiTowerBot",
                new Vec3(towerBase.getX() + 9.5, towerBase.getY() + 5.0, towerBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        // Lane 2 (Y=70): Downhill leap from a +9 block cliff edge down into a ravine 11 blocks away
        BlockPos ravineBase = new BlockPos(anchor.getX(), 70, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, ravineBase, -3, 16, -1, -4, 4, Blocks.BEDROCK.defaultBlockState());
        for (int dx = -1; dx <= 0; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                CamelTestHelper.setTrackedBlock(
                        level, placed, ravineBase.offset(dx, 8, dz), Blocks.BEDROCK.defaultBlockState());
            }
        }
        Camel downhillCamel = CamelTestHelper.spawnKamikaze(
                level, ravineBase.getX() + 0.5, ravineBase.getY() + 9.0, ravineBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiRavineBot",
                new Vec3(ravineBase.getX() + 11.5, ravineBase.getY(), ravineBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        AABB cleanupBox = new AABB(
                anchor.getX() - 10, 0, anchor.getZ() - 10,
                anchor.getX() + 24, 95, anchor.getZ() + 10);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(uphillCamel, downhillCamel), server, cleanupBox);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            KamikazeExplosionHelper.DetonationSummary up = detonations.get(uphillCamel.getUUID());
            KamikazeExplosionHelper.DetonationSummary down = detonations.get(downhillCamel.getUUID());
            if (up != null && down != null) {
                boolean upOk = up.activeState()
                        && up.explosionCount() == 10
                        && up.powerPerExplosion() == 6.0f
                        && up.origin().y >= towerBase.getY() + 3.0
                        && up.origin().x >= towerBase.getX() + 4.5;
                boolean downOk = down.activeState()
                        && down.explosionCount() == 10
                        && down.powerPerExplosion() == 6.0f
                        && down.origin().x >= ravineBase.getX() + 5.0
                        && down.origin().y <= ravineBase.getY() + 4.5;
                CamelTestHelper.assertTrueWithCleanup(helper, upOk && downOk,
                        "Vertical leap failed: up=" + up + " (baseY=" + towerBase.getY()
                                + ") down=" + down + " (baseY=" + ravineBase.getY() + ")",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 125) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Vertical leaps timed out: up=" + up + " upPos=" + uphillCamel.position()
                                + " | down=" + down + " downPos=" + downhillCamel.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_ranges", timeoutTicks = 140)
    public void kamikazeDetonatesImmediatelyInContactRangeAndRespects20BlockBoundary(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        Map<UUID, Integer> detonateTick = new LinkedHashMap<>();
        final int[] ticks = new int[1];
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> {
            detonations.put(mob.getUUID(), summary);
            detonateTick.put(mob.getUUID(), ticks[0]);
        });

        // Lane A (Y=10): Instant contact range (1.8m <= 2.5m) -> immediate active 10x detonation
        BlockPos closeBase = new BlockPos(anchor.getX(), 10, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, closeBase, -3, 6, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        Camel closeCamel = CamelTestHelper.spawnKamikaze(
                level, closeBase.getX() + 0.5, closeBase.getY(), closeBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiContactBot",
                new Vec3(closeBase.getX() + 2.3, closeBase.getY(), closeBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        // Lane B (Y=50): Just inside 20m boundary (19.0m <= 20.0m) -> wakes, leaps, 10x detonation
        BlockPos edgeInBase = new BlockPos(anchor.getX(), 50, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, edgeInBase, -3, 23, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        Camel edgeInCamel = CamelTestHelper.spawnKamikaze(
                level, edgeInBase.getX() + 0.5, edgeInBase.getY(), edgeInBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiEdgeInBot",
                new Vec3(edgeInBase.getX() + 19.5, edgeInBase.getY(), edgeInBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        // Lane C (Y=90): Just outside 20m boundary (21.2m > 20.0m) -> remains asleep!
        BlockPos edgeOutBase = new BlockPos(anchor.getX(), 90, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, edgeOutBase, -3, 25, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        Camel edgeOutCamel = CamelTestHelper.spawnKamikaze(
                level, edgeOutBase.getX() + 0.5, edgeOutBase.getY(), edgeOutBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiEdgeOutBot",
                new Vec3(edgeOutBase.getX() + 21.7, edgeOutBase.getY(), edgeOutBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        AABB cleanupBox = new AABB(
                anchor.getX() - 10, 0, anchor.getZ() - 10,
                anchor.getX() + 30, 110, anchor.getZ() + 10);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(closeCamel, edgeInCamel, edgeOutCamel), server, cleanupBox);

        helper.onEachTick(() -> {
            ticks[0]++;
            if (detonations.containsKey(edgeOutCamel.getUUID())) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Camel at 21.2m unexpectedly woke/detonated!", doCleanup);
                return;
            }
            KamikazeExplosionHelper.DetonationSummary closeSum = detonations.get(closeCamel.getUUID());
            KamikazeExplosionHelper.DetonationSummary inSum = detonations.get(edgeInCamel.getUUID());
            if (ticks[0] >= 50 && closeSum != null && inSum != null) {
                int closeTick = detonateTick.getOrDefault(closeCamel.getUUID(), 999);
                boolean ok = closeSum.activeState() && closeSum.explosionCount() == 10 && closeTick <= 6
                        && inSum.activeState() && inSum.explosionCount() == 10
                        && inSum.origin().x >= edgeInBase.getX() + 8.0
                        && edgeOutCamel.isAlive()
                        && KamikazeController.isSleeping(edgeOutCamel)
                        && edgeOutCamel.isCamelSitting();
                CamelTestHelper.assertTrueWithCleanup(helper, ok,
                        "Boundary check failed: closeTick=" + closeTick + " close=" + closeSum
                                + " edgeIn=" + inSum + " edgeOutAlive=" + edgeOutCamel.isAlive()
                                + " edgeOutSleeping=" + KamikazeController.isSleeping(edgeOutCamel),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 125) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Boundary range simulation timed out: close=" + closeSum + " edgeIn=" + inSum
                                + " edgeInPos=" + edgeInCamel.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_target_priority", timeoutTicks = 120)
    public void kamikazeTargetsNearestVisiblePlayerIgnoringOccludedCreativeAndSpectatorBots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 24, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildFloor(level, placed, base, -18, 14, -1, -7, 7, Blocks.BEDROCK.defaultBlockState());

        // Solid stone occluder wall at dx=-3 blocking the close Survival bot at dx=-6
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
                CamelTestHelper.setTrackedBlock(
                        level, placed, base.offset(-3, dy, dz), Blocks.STONE.defaultBlockState());
            }
        }

        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);

        // 1. Creative (3.5m) -> ignore
        CamelTestHelper.spawnBot(level, "KamiCreativeBot",
                new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 4.0), GameType.CREATIVE, false);
        // 2. Spectator (4.5m) -> ignore
        CamelTestHelper.spawnBot(level, "KamiSpectatorBot",
                new Vec3(base.getX() + 0.5, base.getY(), base.getZ() - 4.0), GameType.SPECTATOR, false);
        // 3. Occluded Survival (6.0m behind wall) -> ignore
        CamelTestHelper.spawnBot(level, "KamiHiddenBot",
                new Vec3(base.getX() - 5.5, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
        // 4. Far visible Survival (16.4m toward -X,+Z) -> lower priority than Adventure bot
        CamelTestHelper.spawnBot(level, "KamiFarVisBot",
                new Vec3(base.getX() - 15.5, base.getY(), base.getZ() + 4.5), GameType.SURVIVAL, true);
        // 5. Nearest valid visible target: Adventure mode bot (9.0m toward +X)
        CamelTestHelper.spawnBot(level, "KamiAdventureBot",
                new Vec3(base.getX() + 9.5, base.getY(), base.getZ() + 0.5), GameType.ADVENTURE, true);

        AABB cleanupBox = new AABB(base).inflate(24.0);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, List.of(camel), server, cleanupBox);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            KamikazeExplosionHelper.DetonationSummary s = detonations.get(camel.getUUID());
            if (s != null) {
                boolean leapedToAdventure = s.activeState()
                        && s.explosionCount() == 10
                        && s.origin().x >= base.getX() + 4.5
                        && Math.abs(s.origin().z - (base.getZ() + 0.5)) <= 3.0;
                CamelTestHelper.assertTrueWithCleanup(helper, leapedToAdventure,
                        "Kamikaze targeted wrong bot! Expected +X AdventureBot (baseX=" + base.getX()
                                + "), got detonation=" + s,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 105) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Target priority camel did not detonate in 105 ticks: pos=" + camel.position(), doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_los_breach", timeoutTicks = 180)
    public void kamikazeDoorOpeningAndBreachedWallChainWithoutSympatheticExplosion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Setup 1 (Y=20): Closed wooden door blocks LOS -> open door -> wakes & detonates
        BlockPos doorBase = new BlockPos(anchor.getX(), 20, anchor.getZ());
        CamelTestHelper.buildSealedArena(
                level, placed, doorBase, -2, 11, -1, 4, -2, 2, Blocks.BEDROCK.defaultBlockState());
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                CamelTestHelper.setTrackedBlock(
                        level, placed, doorBase.offset(4, dy, dz), Blocks.STONE.defaultBlockState());
            }
        }
        BlockState closedLower = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.EAST)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)
                .setValue(DoorBlock.OPEN, Boolean.FALSE);
        BlockState closedUpper = closedLower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        CamelTestHelper.setTrackedBlock(level, placed, doorBase.offset(4, 0, 0), closedLower);
        CamelTestHelper.setTrackedBlock(level, placed, doorBase.offset(4, 1, 0), closedUpper);

        Camel doorCamel = CamelTestHelper.spawnKamikaze(
                level, doorBase.getX() + 0.5, doorBase.getY(), doorBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiDoorBot",
                new Vec3(doorBase.getX() + 8.5, doorBase.getY(), doorBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        // Setup 2 (Y=65): Front + Back sleeping camels behind stone wall -> player snowball triggers front (5x TNT),
        // blasts wall open -> back camel SURVIVES blast (no sympathetic detonation!), spots bot, leaps through breach!
        BlockPos breachBase = new BlockPos(anchor.getX(), 65, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, breachBase, -12, 14, -1, -6, 6, Blocks.BEDROCK.defaultBlockState());
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = -3; dz <= 3; dz++) {
                CamelTestHelper.setTrackedBlock(
                        level, placed, breachBase.offset(3, dy, dz), Blocks.STONE.defaultBlockState());
            }
        }
        Camel frontCamel = CamelTestHelper.spawnKamikaze(
                level, breachBase.getX() + 1.5, breachBase.getY(), breachBase.getZ() + 0.5);
        Camel backCamel = CamelTestHelper.spawnKamikaze(
                level, breachBase.getX() - 2.0, breachBase.getY(), breachBase.getZ() + 0.5);
        BotHandle breachBot = CamelTestHelper.spawnBot(level, "KamiBreachBot",
                new Vec3(breachBase.getX() + 9.5, breachBase.getY(), breachBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        AABB cleanupBox = new AABB(
                anchor.getX() - 10, 10, anchor.getZ() - 10,
                anchor.getX() + 20, 85, anchor.getZ() + 10);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(doorCamel, frontCamel, backCamel), server, cleanupBox);

        final boolean[] doorOpened = new boolean[1];
        final boolean[] snowballLaunched = new boolean[1];
        final boolean[] verifiedBackSurvivedFrontBlast = new boolean[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 15) {
                // Before opening door / blasting wall, all 3 camels must still be peacefully asleep!
                CamelTestHelper.assertTrueWithCleanup(helper,
                        KamikazeController.isSleeping(doorCamel)
                                && KamikazeController.isSleeping(frontCamel)
                                && KamikazeController.isSleeping(backCamel)
                                && detonations.isEmpty(),
                        "All 3 occluded camels must sleep before LOS opens, detonations=" + detonations.size(),
                        doCleanup);

                // Open the wooden door + replace adjacent block with GLASS window
                level.setBlockAndUpdate(doorBase.offset(4, 0, 0), closedLower.setValue(DoorBlock.OPEN, Boolean.TRUE));
                level.setBlockAndUpdate(doorBase.offset(4, 1, 0), closedUpper.setValue(DoorBlock.OPEN, Boolean.TRUE));
                CamelTestHelper.setTrackedBlock(
                        level, placed, doorBase.offset(4, 1, 1), Blocks.GLASS.defaultBlockState());
                doorOpened[0] = true;

                // Fire a real player-owned snowball into frontCamel
                Snowball sb = new Snowball(level, breachBot.asServerPlayer());
                sb.setPos(frontCamel.getX() - 1.2, frontCamel.getY() + 0.6, frontCamel.getZ());
                sb.shoot(1.0, 0.0, 0.0, 1.4f, 0.0f);
                level.addFreshEntity(sb);
                snowballLaunched[0] = true;
            }

            if (snowballLaunched[0] && !verifiedBackSurvivedFrontBlast[0]
                    && detonations.containsKey(frontCamel.getUUID())) {
                KamikazeExplosionHelper.DetonationSummary frontSum = detonations.get(frontCamel.getUUID());
                CamelTestHelper.assertTrueWithCleanup(helper,
                        !frontSum.activeState() && frontSum.explosionCount() == 5,
                        "Front camel hit by snowball must detonate sleeping 5x TNT: " + frontSum,
                        doCleanup);
                CamelTestHelper.assertTrueWithCleanup(helper,
                        backCamel.isAlive() && !detonations.containsKey(backCamel.getUUID()),
                        "Back camel must NOT sympathetically chain-detonate from front camel's blast!",
                        doCleanup);
                verifiedBackSurvivedFrontBlast[0] = true;
            }

            if (doorOpened[0] && verifiedBackSurvivedFrontBlast[0]
                    && detonations.containsKey(doorCamel.getUUID())
                    && detonations.containsKey(backCamel.getUUID())) {
                KamikazeExplosionHelper.DetonationSummary doorSum = detonations.get(doorCamel.getUUID());
                KamikazeExplosionHelper.DetonationSummary backSum = detonations.get(backCamel.getUUID());
                CamelTestHelper.assertTrueWithCleanup(helper,
                        doorSum.activeState() && doorSum.explosionCount() == 10
                                && backSum.activeState() && backSum.explosionCount() == 10
                                && backSum.origin().x >= breachBase.getX() + 1.5,
                        "Expected active 10x detonations after door open & wall breach: door="
                                + doorSum + " back=" + backSum,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }

            if (ticks[0] == 165) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Door/Breach LOS simulation timed out: doorDet=" + detonations.containsKey(doorCamel.getUUID())
                                + " frontDet=" + detonations.containsKey(frontCamel.getUUID())
                                + " backDet=" + detonations.containsKey(backCamel.getUUID())
                                + " backPos=" + backCamel.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_projectiles", timeoutTicks = 140)
    public void kamikazeRealFlyingProjectilesHitSleepingAndMidAirLeapingCamels(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Creative bot as projectile owner for lanes 0..4 so sleeping camels do NOT wake from LOS
        BotHandle shooterBot = CamelTestHelper.spawnBot(level, "KamiShooterBot",
                new Vec3(anchor.getX() - 4.0, 20.0, anchor.getZ() + 0.5), GameType.CREATIVE, false);
        ServerPlayer shooter = shooterBot.asServerPlayer();

        int[] sleepHeights = {10, 35, 60, 85, 110};
        Camel[] sleepCamels = new Camel[5];
        for (int i = 0; i < 5; i++) {
            BlockPos lane = new BlockPos(anchor.getX(), sleepHeights[i], anchor.getZ());
            CamelTestHelper.buildFloor(level, placed, lane, -5, 5, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
            sleepCamels[i] = CamelTestHelper.spawnKamikaze(level, lane.getX() + 0.5, lane.getY(), lane.getZ() + 0.5);
        }

        // Launch 5 distinct REAL flying player projectiles aimed at sleeping camel hitboxes (height 0.945)
        Snowball snowball = new Snowball(level, shooter);
        snowball.setPos(sleepCamels[0].getX() - 3.0, sleepCamels[0].getY() + 0.55, sleepCamels[0].getZ());
        snowball.shoot(1.0, 0.02, 0.0, 1.5f, 0.0f);
        level.addFreshEntity(snowball);

        ThrownEgg egg = new ThrownEgg(level, shooter);
        egg.setPos(sleepCamels[1].getX() - 3.0, sleepCamels[1].getY() + 0.55, sleepCamels[1].getZ());
        egg.shoot(1.0, 0.02, 0.0, 1.5f, 0.0f);
        level.addFreshEntity(egg);

        Arrow arrow = new Arrow(level, shooter);
        arrow.setPos(sleepCamels[2].getX() - 3.0, sleepCamels[2].getY() + 0.55, sleepCamels[2].getZ());
        arrow.shoot(1.0, 0.02, 0.0, 2.0f, 0.0f);
        level.addFreshEntity(arrow);

        ThrownTrident trident = new ThrownTrident(level, shooter, new ItemStack(Items.TRIDENT));
        trident.setPos(sleepCamels[3].getX() - 3.0, sleepCamels[3].getY() + 0.55, sleepCamels[3].getZ());
        trident.shoot(1.0, 0.02, 0.0, 2.0f, 0.0f);
        level.addFreshEntity(trident);

        ThrownPotion splashHarm = new ThrownPotion(level, shooter);
        splashHarm.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.STRONG_HARMING));
        splashHarm.setPos(sleepCamels[4].getX() - 2.0, sleepCamels[4].getY() + 0.8, sleepCamels[4].getZ());
        splashHarm.shoot(1.0, -0.05, 0.0, 1.2f, 0.0f);
        level.addFreshEntity(splashHarm);

        // Lane 5 (Y=145): Mid-air Snowball interception of a LEAPING Kamikaze -> active 10x End Crystals mid-air!
        BlockPos airBase = new BlockPos(anchor.getX(), 145, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, airBase, -3, 21, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        Camel airCamel = CamelTestHelper.spawnKamikaze(
                level, airBase.getX() + 0.5, airBase.getY(), airBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiAirBaitBot",
                new Vec3(airBase.getX() + 18.5, airBase.getY(), airBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        List<Camel> allCamels = new ArrayList<>(List.of(sleepCamels));
        allCamels.add(airCamel);
        AABB cleanupBox = new AABB(
                anchor.getX() - 12, 0, anchor.getZ() - 12,
                anchor.getX() + 26, 170, anchor.getZ() + 12);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, allCamels, server, cleanupBox);

        final boolean[] interceptedFired = new boolean[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (!interceptedFired[0] && !airCamel.isRemoved() && KamikazeController.isLeaping(airCamel)) {
                interceptedFired[0] = true;
                Vec3 vel = airCamel.getDeltaMovement();
                Vec3 interceptOrigin = airCamel.position().add(vel.scale(2.0)).add(0.0, 1.0, 0.0);
                Snowball interceptor = new Snowball(level, shooter);
                interceptor.setPos(interceptOrigin.x, interceptOrigin.y, interceptOrigin.z);
                interceptor.shoot(-Math.max(0.5, vel.x), -0.1, 0.0, 1.6f, 0.0f);
                level.addFreshEntity(interceptor);
            }

            if (detonations.size() == 6) {
                for (int i = 0; i < 5; i++) {
                    KamikazeExplosionHelper.DetonationSummary s = detonations.get(sleepCamels[i].getUUID());
                    CamelTestHelper.assertTrueWithCleanup(helper,
                            s != null && !s.activeState() && s.explosionCount() == 5 && s.powerPerExplosion() == 4.0f,
                            "Sleeping projectile lane " + i + " expected 5x TNT sleeping detonation, got " + s,
                            doCleanup);
                }
                KamikazeExplosionHelper.DetonationSummary airSum = detonations.get(airCamel.getUUID());
                CamelTestHelper.assertTrueWithCleanup(helper,
                        interceptedFired[0]
                                && airSum != null
                                && airSum.activeState()
                                && airSum.explosionCount() == 10
                                && airSum.powerPerExplosion() == 6.0f
                                && airSum.origin().x < airBase.getX() + 12.0,
                        "Mid-air snowball interception expected active 10x mid-air detonation before target: " + airSum,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 125) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Projectile simulation timed out: detonations=" + detonations.size() + "/6", doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_immunity_gauntlet", timeoutTicks = 90)
    public void kamikazeIgnoresAllHostileMobsDispensersEnvironmentalHazardsAndVehicles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> extras = new ArrayList<>();
        CamelTestHelper.buildSealedArena(
                level, placed, base, -4, 5, -1, 7, -4, 4, Blocks.BEDROCK.defaultBlockState());

        // Hazardous floor right under/around camel: MAGMA_BLOCK + CAMPFIRE + SWEET_BERRY_BUSH
        CamelTestHelper.setTrackedBlock(level, placed, base.offset(0, -1, 0), Blocks.MAGMA_BLOCK.defaultBlockState());
        CamelTestHelper.setTrackedBlock(level, placed, base.offset(1, 0, 0), Blocks.CAMPFIRE.defaultBlockState());
        CamelTestHelper.setTrackedBlock(level, placed, base.offset(0, 0, 1), Blocks.SWEET_BERRY_BUSH.defaultBlockState());

        List<KamikazeExplosionHelper.DetonationSummary> detonations = new ArrayList<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.add(summary));

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        extras.add(camel);

        // 6 Dispensers loaded with non-player snowballs, eggs, arrows, saddle, fire charge, and harming potion
        ItemStack[] dispenserItems = {
                new ItemStack(Items.SNOWBALL, 4),
                new ItemStack(Items.EGG, 4),
                new ItemStack(Items.ARROW, 4),
                new ItemStack(Items.SADDLE, 1),
                new ItemStack(Items.FIRE_CHARGE, 2),
                PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.STRONG_HARMING)
        };
        for (int i = 0; i < dispenserItems.length; i++) {
            BlockPos dispPos = base.offset(-2, (i < 3) ? 0 : 1, -1 + (i % 3));
            CamelTestHelper.setTrackedBlock(level, placed, dispPos,
                    Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
            if (level.getBlockEntity(dispPos) instanceof DispenserBlockEntity dbe) {
                dbe.setItem(0, dispenserItems[i]);
            }
            CamelTestHelper.setTrackedBlock(
                    level, placed, dispPos.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }

        // Creative bot for blocked player interaction checks
        BotHandle creativeBot = CamelTestHelper.spawnBot(level, "KamiGauntletBot",
                new Vec3(base.getX() + 2.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, false);
        ServerPlayer creativePlayer = creativeBot.asServerPlayer();

        // Hostile / Golem attackers + non-player projectiles
        Skeleton skeleton = EntityType.SKELETON.create(level);
        SnowGolem snowGolem = EntityType.SNOW_GOLEM.create(level);
        Zombie zombie = EntityType.ZOMBIE.create(level);
        IronGolem ironGolem = EntityType.IRON_GOLEM.create(level);
        helper.assertTrue(skeleton != null && snowGolem != null && zombie != null && ironGolem != null,
                "Failed to create gauntlet mobs");
        skeleton.moveTo(base.getX() + 3.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        snowGolem.moveTo(base.getX() + 3.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        zombie.moveTo(base.getX() + 2.0, base.getY(), base.getZ() - 1.5, 0.0f, 0.0f);
        ironGolem.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 1.5, 0.0f, 0.0f);
        skeleton.setNoAi(true);
        snowGolem.setNoAi(true);
        zombie.setNoAi(true);
        ironGolem.setNoAi(true);
        level.addFreshEntity(skeleton);
        level.addFreshEntity(snowGolem);
        level.addFreshEntity(zombie);
        level.addFreshEntity(ironGolem);
        extras.addAll(List.of(skeleton, snowGolem, zombie, ironGolem));

        // Real SnowGolem snowball + Skeleton arrow flying into Kamikaze
        Snowball golemSnowball = new Snowball(level, snowGolem);
        golemSnowball.setPos(camel.getX() + 2.0, camel.getY() + 0.55, camel.getZ());
        golemSnowball.shoot(-1.0, 0.0, 0.0, 1.5f, 0.0f);
        level.addFreshEntity(golemSnowball);

        Arrow skelArrow = new Arrow(level, skeleton);
        skelArrow.setPos(camel.getX() + 2.0, camel.getY() + 0.55, camel.getZ() - 0.3);
        skelArrow.shoot(-1.0, 0.0, 0.0, 2.0f, 0.0f);
        level.addFreshEntity(skelArrow);

        // Boats & Minecart vehicle mounting must be rejected
        Boat boat = new Boat(level, camel.getX(), camel.getY(), camel.getZ());
        Minecart minecart = new Minecart(level, camel.getX(), camel.getY(), camel.getZ());
        level.addFreshEntity(boat);
        level.addFreshEntity(minecart);
        extras.addAll(List.of(boat, minecart));

        // Falling Anvil + Suffocating Sand dropped directly on Kamikaze
        FallingBlockEntity anvil = FallingBlockEntity.fall(level, base.offset(0, 4, 0), Blocks.ANVIL.defaultBlockState());
        anvil.setHurtsEntities(2.0f, 40);
        extras.add(anvil);
        CamelTestHelper.setTrackedBlock(level, placed, base.offset(0, 5, 0), Blocks.SAND.defaultBlockState());

        // Lightning strike directly on Kamikaze
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(camel.getX(), camel.getY(), camel.getZ());
            bolt.setVisualOnly(false);
            level.addFreshEntity(bolt);
            extras.add(bolt);
        }

        AABB cleanupBox = new AABB(base).inflate(10.0);
        Runnable doCleanup = () -> {
            // Clear any fire or landed anvil/sand blocks inside arena
            for (int dx = -3; dx <= 4; dx++) {
                for (int dy = 0; dy <= 6; dy++) {
                    for (int dz = -3; dz <= 3; dz++) {
                        level.setBlockAndUpdate(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            CamelTestHelper.cleanup(level, placed, prevDiff, extras, server, cleanupBox);
        };

        // Direct non-player combat hits + blocked vehicle & player interactions
        CamelTestHelper.assertTrueWithCleanup(helper,
                !camel.hurt(camel.damageSources().mobAttack(zombie), 12.0f)
                        && !camel.hurt(camel.damageSources().mobAttack(ironGolem), 25.0f)
                        && !camel.hurt(camel.damageSources().inWall(), 5.0f)
                        && !camel.hurt(camel.damageSources().cramming(), 5.0f)
                        && !camel.hurt(camel.damageSources().wither(), 10.0f)
                        && !camel.hurt(camel.damageSources().magic(), 10.0f)
                        && !camel.hurt(camel.damageSources().sweetBerryBush(), 4.0f)
                        && !camel.hurt(camel.damageSources().hotFloor(), 4.0f)
                        && !camel.hurt(camel.damageSources().sonicBoom(zombie), 20.0f),
                "Kamikaze must reject every non-player DamageSource", doCleanup);

        CamelTestHelper.assertTrueWithCleanup(helper,
                !camel.startRiding(boat, true) && !camel.startRiding(minecart, true) && camel.getVehicle() == null,
                "Kamikaze must refuse Boat and Minecart mounting", doCleanup);

        creativePlayer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CACTUS));
        InteractionResult cactusRes = camel.mobInteract(creativePlayer, InteractionHand.MAIN_HAND);
        creativePlayer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        InteractionResult leadRes = camel.mobInteract(creativePlayer, InteractionHand.MAIN_HAND);
        camel.openCustomInventoryScreen(creativePlayer);
        CamelTestHelper.assertTrueWithCleanup(helper,
                cactusRes == InteractionResult.PASS && leadRes == InteractionResult.PASS
                        && !camel.isLeashed() && !camel.isSaddled(),
                "Cactus/lead/inventory interactions must remain blocked", doCleanup);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            CamelTestHelper.assertTrueWithCleanup(helper,
                    camel.isAlive()
                            && Math.abs(camel.getHealth() - 1.0f) < 0.01f
                            && !camel.isSaddled()
                            && !camel.isLeashed()
                            && !camel.isVehicle()
                            && camel.getVehicle() == null
                            && KamikazeController.isSleeping(camel)
                            && detonations.isEmpty(),
                    "Gauntlet broke Kamikaze immunity at tick " + ticks[0]
                            + ": alive=" + camel.isAlive() + " hp=" + camel.getHealth()
                            + " saddled=" + camel.isSaddled() + " dets=" + detonations.size(),
                    doCleanup);
            if (ticks[0] == 45) {
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_fluids_hazards", timeoutTicks = 160)
    public void kamikazeSurvivesSubmergedWaterDeepLavaPowderSnowAndCobwebLeap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Lane A (Y=15): 4-deep underwater tank -> sleeps submerged 35 ticks, then Survival bot wakes -> water leap detonation
        BlockPos waterBase = new BlockPos(anchor.getX(), 15, anchor.getZ());
        CamelTestHelper.buildSealedArena(
                level, placed, waterBase, -2, 11, -1, 6, -2, 2, Blocks.BEDROCK.defaultBlockState());
        for (int dx = -1; dx <= 10; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 3; dy++) {
                    CamelTestHelper.setTrackedBlock(
                            level, placed, waterBase.offset(dx, dy, dz), Blocks.WATER.defaultBlockState());
                }
            }
        }
        Camel waterCamel = CamelTestHelper.spawnKamikaze(
                level, waterBase.getX() + 0.5, waterBase.getY(), waterBase.getZ() + 0.5);

        // Lane B (Y=55): 2-deep Lava pool -> sleeps calmly, no fire, 0 explosions
        BlockPos lavaBase = new BlockPos(anchor.getX(), 55, anchor.getZ());
        CamelTestHelper.buildSealedArena(
                level, placed, lavaBase, -2, 3, -1, 4, -2, 2, Blocks.BEDROCK.defaultBlockState());
        for (int dx = -1; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    CamelTestHelper.setTrackedBlock(
                            level, placed, lavaBase.offset(dx, dy, dz), Blocks.LAVA.defaultBlockState());
                }
            }
        }
        Camel lavaCamel = CamelTestHelper.spawnKamikaze(
                level, lavaBase.getX() + 0.5, lavaBase.getY(), lavaBase.getZ() + 0.5);

        // Lane C (Y=95): Powder Snow sleep + Cobweb wall leap
        BlockPos snowBase = new BlockPos(anchor.getX(), 95, anchor.getZ());
        CamelTestHelper.buildSealedArena(
                level, placed, snowBase, -2, 3, -1, 4, -2, 2, Blocks.BEDROCK.defaultBlockState());
        for (int dx = -1; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    CamelTestHelper.setTrackedBlock(
                            level, placed, snowBase.offset(dx, dy, dz), Blocks.POWDER_SNOW.defaultBlockState());
                }
            }
        }
        Camel snowCamel = CamelTestHelper.spawnKamikaze(
                level, snowBase.getX() + 0.5, snowBase.getY(), snowBase.getZ() + 0.5);

        BlockPos webBase = new BlockPos(anchor.getX(), 135, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, webBase, -2, 13, -1, -2, 2, Blocks.BEDROCK.defaultBlockState());
        for (int dx = 2; dx <= 4; dx++) {
            for (int dy = 0; dy <= 3; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    CamelTestHelper.setTrackedBlock(
                            level, placed, webBase.offset(dx, dy, dz), Blocks.COBWEB.defaultBlockState());
                }
            }
        }
        Camel webCamel = CamelTestHelper.spawnKamikaze(
                level, webBase.getX() + 0.5, webBase.getY(), webBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiWebBot",
                new Vec3(webBase.getX() + 10.5, webBase.getY(), webBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        AABB cleanupBox = new AABB(
                anchor.getX() - 8, 5, anchor.getZ() - 8,
                anchor.getX() + 18, 155, anchor.getZ() + 8);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(waterCamel, lavaCamel, snowCamel, webCamel), server, cleanupBox);

        final boolean[] waterBotSpawned = new boolean[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            // Lava & Powder Snow camels must stay peacefully alive and immune the entire time
            CamelTestHelper.assertTrueWithCleanup(helper,
                    lavaCamel.isAlive() && !lavaCamel.isOnFire() && KamikazeController.isSleeping(lavaCamel)
                            && !detonations.containsKey(lavaCamel.getUUID()),
                    "Lava Kamikaze failed immunity at tick " + ticks[0], doCleanup);
            CamelTestHelper.assertTrueWithCleanup(helper,
                    snowCamel.isAlive() && snowCamel.getTicksFrozen() == 0 && !snowCamel.canFreeze()
                            && !detonations.containsKey(snowCamel.getUUID()),
                    "Powder Snow Kamikaze froze or failed immunity at tick " + ticks[0], doCleanup);

            if (ticks[0] <= 35) {
                boolean submergedOk = ticks[0] < 2 || waterCamel.isInWater();
                CamelTestHelper.assertTrueWithCleanup(helper,
                        waterCamel.isAlive() && submergedOk
                                && waterCamel.isCamelSitting() && waterCamel.getPose() == Pose.SITTING
                                && !detonations.containsKey(waterCamel.getUUID()),
                        "Submerged Kamikaze stood up or drowned at tick " + ticks[0]
                                + ": inWater=" + waterCamel.isInWater()
                                + " sitting=" + waterCamel.isCamelSitting() + " pose=" + waterCamel.getPose(),
                        doCleanup);
            } else if (!waterBotSpawned[0]) {
                waterBotSpawned[0] = true;
                CamelTestHelper.spawnBot(level, "KamiDiverBot",
                        new Vec3(waterBase.getX() + 8.5, waterBase.getY() + 1.0, waterBase.getZ() + 0.5),
                        GameType.SURVIVAL, true);
            }

            KamikazeExplosionHelper.DetonationSummary waterSum = detonations.get(waterCamel.getUUID());
            KamikazeExplosionHelper.DetonationSummary webSum = detonations.get(webCamel.getUUID());
            if (ticks[0] >= 45 && waterSum != null && webSum != null) {
                CamelTestHelper.assertTrueWithCleanup(helper,
                        waterSum.activeState() && waterSum.explosionCount() == 10
                                && webSum.activeState() && webSum.explosionCount() == 10,
                        "Expected 10x active detonations for water & cobweb leaps: water=" + waterSum + " web=" + webSum,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 145) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Fluid/cobweb simulation timed out: waterSum=" + waterSum + " webSum=" + webSum
                                + " webPos=" + webCamel.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_crater_contrast", timeoutTicks = 140)
    public void kamikazeCraterVolumeAndPlayerLethalityContrast5TntVs10Crystals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Build two IDENTICAL bedrock-lined stone cubes (radius 7) with identical hollow core
        BlockPos sleepBunker = new BlockPos(anchor.getX(), 15, anchor.getZ());
        BlockPos activeBunker = new BlockPos(anchor.getX(), 60, anchor.getZ());
        List<BlockPos> sleepStoneBlocks = buildStoneBunker(level, placed, sleepBunker);
        List<BlockPos> activeStoneBlocks = buildStoneBunker(level, placed, activeBunker);

        Camel sleepCamel = CamelTestHelper.spawnKamikaze(
                level, sleepBunker.getX() + 0.5, sleepBunker.getY(), sleepBunker.getZ() + 0.5);
        List<Camel> camels = new ArrayList<>();
        camels.add(sleepCamel);
        Camel[] activeCamelRef = new Camel[1];

        BotHandle creativeTrigger = CamelTestHelper.spawnBot(level, "KamiTriggerBot",
                new Vec3(sleepBunker.getX() + 1.5, sleepBunker.getY(), sleepBunker.getZ() + 0.5),
                GameType.CREATIVE, false);
        // Unprotected Survival victim in activeBunker; wait >60 ticks so login spawnInvulnerableTime expires naturally
        BotHandle victimBot = CamelTestHelper.spawnBot(level, "KamiVictimBot",
                new Vec3(activeBunker.getX() + 2.0, activeBunker.getY(), activeBunker.getZ() + 0.5),
                GameType.SURVIVAL, false);

        // Trigger sleeping camel via snowball
        Snowball sb = new Snowball(level, creativeTrigger.asServerPlayer());
        sleepCamel.hurt(sleepCamel.damageSources().thrown(sb, creativeTrigger.asServerPlayer()), 0.0f);

        AABB cleanupBox = new AABB(
                anchor.getX() - 12, 0, anchor.getZ() - 12,
                anchor.getX() + 12, 80, anchor.getZ() + 12);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, camels, server, cleanupBox);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 65 && activeCamelRef[0] == null) {
                activeCamelRef[0] = CamelTestHelper.spawnKamikaze(
                        level, activeBunker.getX() + 0.5, activeBunker.getY(), activeBunker.getZ() + 0.5);
                camels.add(activeCamelRef[0]);
            }
            KamikazeExplosionHelper.DetonationSummary sSum = detonations.get(sleepCamel.getUUID());
            KamikazeExplosionHelper.DetonationSummary aSum = activeCamelRef[0] != null
                    ? detonations.get(activeCamelRef[0].getUUID())
                    : null;
            if (sSum != null && aSum != null && ticks[0] >= 70) {
                long sleepDestroyed = sleepStoneBlocks.stream().filter(p -> level.getBlockState(p).isAir()).count();
                long activeDestroyed = activeStoneBlocks.stream().filter(p -> level.getBlockState(p).isAir()).count();
                List<ItemEntity> camelLoot = level.getEntitiesOfClass(ItemEntity.class, cleanupBox,
                        e -> e.getItem().is(Items.SADDLE) || e.getItem().is(Items.LEATHER));

                boolean ok = !sSum.activeState() && sSum.explosionCount() == 5
                        && aSum.activeState() && aSum.explosionCount() == 10
                        && sleepDestroyed >= 40
                        && activeDestroyed > sleepDestroyed
                        && !victimBot.asServerPlayer().isAlive()
                        && camelLoot.isEmpty();
                CamelTestHelper.assertTrueWithCleanup(helper, ok,
                        "Crater contrast failed: sleepDestroyed=" + sleepDestroyed
                                + " activeDestroyed=" + activeDestroyed
                                + " victimAlive=" + victimBot.asServerPlayer().isAlive()
                                + " camelLoot=" + camelLoot.size(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 125) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Crater contrast timed out: sSum=" + sSum + " aSum=" + aSum, doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_midleap_edges", timeoutTicks = 140)
    public void kamikazeHandlesDodgingBotMidLeapDespawnAndLowCeilingGlassWallImpact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Lane A (Y=15): Fast patrolling/dodging bot sidestepping perpendicular to leap
        BlockPos dodgeBase = new BlockPos(anchor.getX(), 15, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, dodgeBase, -3, 18, -1, -8, 8, Blocks.BEDROCK.defaultBlockState());
        Camel dodgeCamel = CamelTestHelper.spawnKamikaze(
                level, dodgeBase.getX() + 0.5, dodgeBase.getY(), dodgeBase.getZ() + 0.5);
        BotHandle dodgeBot = CamelTestHelper.spawnBot(level, "KamiDodgeBot",
                new Vec3(dodgeBase.getX() + 13.5, dodgeBase.getY(), dodgeBase.getZ() + 0.5),
                GameType.SURVIVAL, true);
        dodgeBot.setBehavior(BehaviorSpec.patrol(List.of(
                new PatrolRoute.Waypoint(dodgeBase.getX() + 13.5, dodgeBase.getY(), dodgeBase.getZ() - 6.0),
                new PatrolRoute.Waypoint(dodgeBase.getX() + 13.5, dodgeBase.getY(), dodgeBase.getZ() + 6.0)
        ), PatrolRoute.TraversalMode.PING_PONG));

        // Lane B (Y=55): Target bot despawns 2 ticks after Kamikaze starts leaping -> leap stays committed & detonates!
        BlockPos despawnBase = new BlockPos(anchor.getX(), 55, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, despawnBase, -3, 19, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        Camel commitCamel = CamelTestHelper.spawnKamikaze(
                level, despawnBase.getX() + 0.5, despawnBase.getY(), despawnBase.getZ() + 0.5);
        BotHandle vanishBot = CamelTestHelper.spawnBot(level, "KamiVanishBot",
                new Vec3(despawnBase.getX() + 15.5, despawnBase.getY(), despawnBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        // Lane C (Y=95): Tight 2-block-tall bedrock tunnel + GLASS barrier at dx=5:
        // solid GLASS blocks vanilla COLLIDER LOS initially; breaking a narrow 1-wide slit lets Kamikaze see bot,
        // leap into the narrow wall/ceiling choke, trigger horizontalCollision, and blast the glass wall open!
        BlockPos glassBase = new BlockPos(anchor.getX(), 95, anchor.getZ());
        CamelTestHelper.buildSealedArena(
                level, placed, glassBase, -2, 13, -1, 2, -2, 2, Blocks.BEDROCK.defaultBlockState());
        for (int dy = 0; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                CamelTestHelper.setTrackedBlock(
                        level, placed, glassBase.offset(5, dy, dz), Blocks.GLASS.defaultBlockState());
            }
        }
        Camel glassCamel = CamelTestHelper.spawnKamikaze(
                level, glassBase.getX() + 0.5, glassBase.getY(), glassBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiGlassBot",
                new Vec3(glassBase.getX() + 10.5, glassBase.getY(), glassBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        AABB cleanupBox = new AABB(
                anchor.getX() - 8, 5, anchor.getZ() - 12,
                anchor.getX() + 24, 110, anchor.getZ() + 12);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(dodgeCamel, commitCamel, glassCamel), server, cleanupBox);

        final int[] commitLeapSeenTick = new int[]{-1};
        final boolean[] vanishDespawned = new boolean[1];
        final boolean[] slitOpened = new boolean[1];
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 12 && !slitOpened[0]) {
                // Solid GLASS uses COLLIDER shape -> glassCamel must stay asleep until narrow slit opens
                CamelTestHelper.assertTrueWithCleanup(helper,
                        KamikazeController.isSleeping(glassCamel) && !detonations.containsKey(glassCamel.getUUID()),
                        "Solid GLASS wall must block vanilla COLLIDER LOS before slit opens", doCleanup);
                level.setBlockAndUpdate(glassBase.offset(5, 0, 0), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(glassBase.offset(5, 1, 0), Blocks.AIR.defaultBlockState());
                slitOpened[0] = true;
            }
            if (!vanishDespawned[0] && !commitCamel.isRemoved() && KamikazeController.isLeaping(commitCamel)) {
                if (commitLeapSeenTick[0] < 0) {
                    commitLeapSeenTick[0] = ticks[0];
                } else if (ticks[0] >= commitLeapSeenTick[0] + 2) {
                    vanishBot.despawn();
                    vanishDespawned[0] = true;
                }
            }

            if (detonations.size() == 3) {
                KamikazeExplosionHelper.DetonationSummary dSum = detonations.get(dodgeCamel.getUUID());
                KamikazeExplosionHelper.DetonationSummary cSum = detonations.get(commitCamel.getUUID());
                KamikazeExplosionHelper.DetonationSummary gSum = detonations.get(glassCamel.getUUID());
                boolean glassWallShattered = level.getBlockState(glassBase.offset(5, 0, -1)).isAir()
                        && level.getBlockState(glassBase.offset(5, 0, 1)).isAir();
                boolean ok = dSum != null && dSum.activeState() && dSum.explosionCount() == 10
                        && cSum != null && cSum.activeState() && cSum.explosionCount() == 10 && vanishDespawned[0]
                        && gSum != null && gSum.activeState() && gSum.explosionCount() == 10
                        && slitOpened[0] && glassWallShattered;
                CamelTestHelper.assertTrueWithCleanup(helper, ok,
                        "Mid-leap edges failed: dodge=" + dSum + " commit=" + cSum
                                + " vanished=" + vanishDespawned[0] + " glass=" + gSum
                                + " glassWallShattered=" + glassWallShattered,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 125) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Mid-leap edge simulation timed out: dets=" + detonations.size() + "/3"
                                + " dodgePos=" + dodgeCamel.position()
                                + " commitPos=" + commitCamel.position()
                                + " glassPos=" + glassCamel.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_sim_flat_straight_leap", timeoutTicks = 100)
    public void kamikazeLeapsInStraightFlatLineWhenPlayerIsOnSameYCoordinate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        // Flat corridor with a 3-block ceiling (dy=3) so a high mortar arc would scrape, while flat dash clears cleanly!
        CamelTestHelper.buildFloor(level, placed, base, -3, 21, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        CamelTestHelper.buildFloor(level, placed, base, -3, 21, 3, -3, 3, Blocks.BEDROCK.defaultBlockState());

        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        Camel camel = CamelTestHelper.spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiFlatBot",
                new Vec3(base.getX() + 17.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        AABB cleanupBox = new AABB(base).inflate(26.0);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, List.of(camel), server, cleanupBox);

        final double[] maxY = {base.getY()};
        final double[] maxLateralErr = {0.0};
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (!camel.isRemoved()) {
                maxY[0] = Math.max(maxY[0], camel.getY());
                maxLateralErr[0] = Math.max(maxLateralErr[0], Math.abs(camel.getZ() - (base.getZ() + 0.5)));
            }
            KamikazeExplosionHelper.DetonationSummary s = detonations.get(camel.getUUID());
            if (s != null) {
                boolean ok = s.activeState()
                        && s.explosionCount() == 10
                        && s.origin().x >= base.getX() + 14.0
                        && maxY[0] <= base.getY() + 0.85
                        && maxLateralErr[0] <= 0.35;
                CamelTestHelper.assertTrueWithCleanup(helper, ok,
                        "Flat straight leap failed: maxY=" + maxY[0] + " (baseY=" + base.getY()
                                + ") maxLat=" + maxLateralErr[0] + " summary=" + s,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 85) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Flat straight leap timed out: pos=" + camel.position() + " maxY=" + maxY[0], doCleanup);
            }
        });
    }

    private static List<BlockPos> buildStoneBunker(ServerLevel level, List<BlockPos> placed, BlockPos center) {
        List<BlockPos> stoneBlocks = new ArrayList<>();
        for (int dx = -7; dx <= 7; dx++) {
            for (int dy = -5; dy <= 5; dy++) {
                for (int dz = -7; dz <= 7; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    boolean shell = Math.abs(dx) == 7 || dy == -5 || dy == 5 || Math.abs(dz) == 7;
                    boolean coreAir = dx >= -1 && dx <= 3 && dy >= 0 && dy <= 2 && dz >= -1 && dz <= 1;
                    if (shell) {
                        CamelTestHelper.setTrackedBlock(level, placed, p, Blocks.BEDROCK.defaultBlockState());
                    } else if (coreAir) {
                        CamelTestHelper.setTrackedBlock(level, placed, p, Blocks.AIR.defaultBlockState());
                    } else {
                        CamelTestHelper.setTrackedBlock(level, placed, p, Blocks.STONE.defaultBlockState());
                        stoneBlocks.add(p.immutable());
                    }
                }
            }
        }
        return stoneBlocks;
    }
}
