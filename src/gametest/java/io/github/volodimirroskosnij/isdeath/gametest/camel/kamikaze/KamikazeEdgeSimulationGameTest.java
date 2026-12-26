package io.github.volodimirroskosnij.isdeath.gametest.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.gametest.camel.CamelTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.module.camel.CamelStubModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeController;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeExplosionHelper;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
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
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Edge-case, dimension, world-height, chunk-border NBT reload, vanilla/stub parity,
 * TNT attribution, and mass-roll simulations for Camel & Kamikaze.
 */
public final class KamikazeEdgeSimulationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_edge_height_bounds", timeoutTicks = 140)
    public void kamikazeRespectsWorldHeightLimitsAtBedrockBottomAndSkyCeiling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos xzAnchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Bottom lane at minBuildHeight (-64 bedrock floor, interior explicitly cleared to AIR at Y=-63..-59)
        BlockPos bottomBase = new BlockPos(xzAnchor.getX(), -63, xzAnchor.getZ());
        CamelTestHelper.buildSealedArena(
                level, placed, bottomBase, -3, 14, -1, 5, -3, 3, Blocks.BEDROCK.defaultBlockState());
        Camel bottomCamel = CamelTestHelper.spawnKamikaze(
                level, bottomBase.getX() + 0.5, bottomBase.getY(), bottomBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiBottomBot",
                new Vec3(bottomBase.getX() + 10.5, bottomBase.getY(), bottomBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        // Sky ceiling lane near maxBuildHeight (floor at 317, camel & bot at 318 -> leaps above Y=320!)
        BlockPos skyBase = new BlockPos(xzAnchor.getX(), 318, xzAnchor.getZ());
        CamelTestHelper.buildFloor(level, placed, skyBase, -3, 14, -1, -3, 3, Blocks.BEDROCK.defaultBlockState());
        Camel skyCamel = CamelTestHelper.spawnKamikaze(
                level, skyBase.getX() + 0.5, skyBase.getY(), skyBase.getZ() + 0.5);
        CamelTestHelper.spawnBot(level, "KamiSkyBot",
                new Vec3(skyBase.getX() + 10.5, skyBase.getY(), skyBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        AABB cleanupBox = new AABB(
                xzAnchor.getX() - 10, -64, xzAnchor.getZ() - 10,
                xzAnchor.getX() + 20, 325, xzAnchor.getZ() + 10);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(
                level, placed, prevDiff, List.of(bottomCamel, skyCamel), server, cleanupBox);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            KamikazeExplosionHelper.DetonationSummary botSum = detonations.get(bottomCamel.getUUID());
            KamikazeExplosionHelper.DetonationSummary skySum = detonations.get(skyCamel.getUUID());
            if (botSum != null && skySum != null) {
                boolean ok = botSum.activeState() && botSum.explosionCount() == 10
                        && skySum.activeState() && skySum.explosionCount() == 10
                        && level.getBlockState(bottomBase.offset(0, -1, 0)).is(Blocks.BEDROCK);
                CamelTestHelper.assertTrueWithCleanup(helper, ok,
                        "Height boundary detonations failed: bottom=" + botSum + " sky=" + skySum, doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 125) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "World height boundary timed out: bottom=" + botSum + " pos=" + bottomCamel.position()
                                + " | sky=" + skySum + " pos=" + skyCamel.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_edge_dimensions", timeoutTicks = 180)
    public void kamikazeOperatesCleanlyInNetherAndEndDimensions(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        ServerLevel nether = server.getLevel(Level.NETHER);
        ServerLevel end = server.getLevel(Level.END);
        helper.assertTrue(nether != null && end != null, "Expected both NETHER and END ServerLevels");

        BlockPos xzAnchor = helper.absolutePos(new BlockPos(4, 0, 4));
        Map<ServerLevel, List<BlockPos>> placedByLevel = new LinkedHashMap<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Nether Arena (Y=80): lava floor basin + netherrack bridge; sleeps safely in lava, then leaps on bot arrival
        BlockPos netherBase = new BlockPos(xzAnchor.getX(), 80, xzAnchor.getZ());
        List<BlockPos> netherPlaced = placedByLevel.computeIfAbsent(nether, ignored -> new ArrayList<>());
        CamelTestHelper.buildSealedArena(
                nether, netherPlaced, netherBase, -3, 14, -2, 8, -4, 4, Blocks.BEDROCK.defaultBlockState());
        for (int dx = -2; dx <= 13; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                CamelTestHelper.setTrackedBlock(
                        nether, netherPlaced, netherBase.offset(dx, -1, dz), Blocks.LAVA.defaultBlockState());
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                CamelTestHelper.setTrackedBlock(
                        nether, netherPlaced, netherBase.offset(dx, -1, dz), Blocks.NETHERRACK.defaultBlockState());
                CamelTestHelper.setTrackedBlock(
                        nether, netherPlaced, netherBase.offset(dx, 0, dz), Blocks.LAVA.defaultBlockState());
            }
        }
        for (int dx = 8; dx <= 12; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                CamelTestHelper.setTrackedBlock(
                        nether, netherPlaced, netherBase.offset(dx, 0, dz), Blocks.NETHERRACK.defaultBlockState());
            }
        }

        // End Arena (Y=80): two End Stone islands separated by a 6-block gap -> Kamikaze leaps over the gap!
        BlockPos endBase = new BlockPos(xzAnchor.getX(), 80, xzAnchor.getZ());
        List<BlockPos> endPlaced = placedByLevel.computeIfAbsent(end, ignored -> new ArrayList<>());
        CamelTestHelper.buildFloor(end, endPlaced, endBase, -3, 15, -5, -4, 4, Blocks.BEDROCK.defaultBlockState());
        for (int dx = -2; dx <= 1; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                CamelTestHelper.setTrackedBlock(
                        end, endPlaced, endBase.offset(dx, -1, dz), Blocks.END_STONE.defaultBlockState());
            }
        }
        for (int dx = 8; dx <= 13; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                CamelTestHelper.setTrackedBlock(
                        end, endPlaced, endBase.offset(dx, -1, dz), Blocks.END_STONE.defaultBlockState());
            }
        }

        CamelTestHelper.setChunkForceBox(nether, netherBase, 2, true);
        CamelTestHelper.setChunkForceBox(end, endBase, 2, true);

        Camel netherCamel = CamelTestHelper.spawnKamikaze(
                nether, netherBase.getX() + 0.5, netherBase.getY(), netherBase.getZ() + 0.5);
        Camel endCamel = CamelTestHelper.spawnKamikaze(
                end, endBase.getX() + 0.5, endBase.getY(), endBase.getZ() + 0.5);

        Runnable doCleanup = () -> {
            CamelTestHelper.discardLooseEntitiesInBox(nether, new AABB(netherBase).inflate(20.0));
            CamelTestHelper.discardLooseEntitiesInBox(end, new AABB(endBase).inflate(20.0));
            CamelTestHelper.cleanupAll(placedByLevel, prevDiff, List.of(netherCamel, endCamel), server);
            CamelTestHelper.setChunkForceBox(nether, netherBase, 2, false);
            CamelTestHelper.setChunkForceBox(end, endBase, 2, false);
        };

        final boolean[] botsSpawned = new boolean[1];
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] <= 20) {
                CamelTestHelper.assertTrueWithCleanup(helper,
                        netherCamel.isAlive() && !netherCamel.isOnFire() && KamikazeController.isSleeping(netherCamel)
                                && endCamel.isAlive() && KamikazeController.isSleeping(endCamel)
                                && detonations.isEmpty(),
                        "Nether/End camels failed idle sleep phase at tick " + ticks[0], doCleanup);
            } else if (!botsSpawned[0]) {
                botsSpawned[0] = true;
                CamelTestHelper.spawnBot(nether, "NetherKamiBot",
                        new Vec3(netherBase.getX() + 10.5, netherBase.getY() + 1.0, netherBase.getZ() + 0.5),
                        GameType.SURVIVAL, true);
                CamelTestHelper.spawnBot(end, "EndKamiBot",
                        new Vec3(endBase.getX() + 10.5, endBase.getY(), endBase.getZ() + 0.5),
                        GameType.SURVIVAL, true);
            }

            KamikazeExplosionHelper.DetonationSummary nSum = detonations.get(netherCamel.getUUID());
            KamikazeExplosionHelper.DetonationSummary eSum = detonations.get(endCamel.getUUID());
            if (nSum != null && eSum != null) {
                boolean ok = nSum.activeState() && nSum.explosionCount() == 10
                        && nSum.origin().x >= netherBase.getX() + 4.0
                        && eSum.activeState() && eSum.explosionCount() == 10
                        && eSum.origin().x >= endBase.getX() + 5.0;
                CamelTestHelper.assertTrueWithCleanup(helper, ok,
                        "Nether/End leap detonation mismatch: nether=" + nSum + " end=" + eSum, doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 165) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Nether/End timed out: nether=" + nSum + " pos=" + netherCamel.position()
                                + " | end=" + eSum + " pos=" + endCamel.position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_edge_chunk_nbt_reload", timeoutTicks = 160)
    public void kamikazeCrossesChunkBorderAndSurvivesNbtReloadWhileSleepingAndMidLeap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 30, 4));
        int alignedX = anchor.getX() - Math.floorMod(anchor.getX(), 16) + 14; // localX = 14 -> border at +2 (localX=16)
        BlockPos base = new BlockPos(alignedX, anchor.getY(), anchor.getZ());
        int startChunkX = base.getX() >> 4;
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildFloor(level, placed, base, -3, 17, -1, -4, 4, Blocks.BEDROCK.defaultBlockState());

        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        List<Camel> trackedCamels = new ArrayList<>();
        Camel initialCamel = CamelTestHelper.spawnKamikaze(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        trackedCamels.add(initialCamel);

        AABB cleanupBox = new AABB(base).inflate(22.0);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, trackedCamels, server, cleanupBox);

        final Camel[] activeCamel = {initialCamel};
        final int[] phase = {0};
        final int[] ticks = {0};

        helper.onEachTick(() -> {
            ticks[0]++;
            if (phase[0] == 0 && ticks[0] == 8) {
                // Phase 1: Save & reload while SLEEPING
                CompoundTag saved = new CompoundTag();
                activeCamel[0].saveWithoutId(saved);
                double sx = activeCamel[0].getX();
                double sy = activeCamel[0].getY();
                double sz = activeCamel[0].getZ();
                activeCamel[0].discard();

                Camel reloaded = EntityType.CAMEL.create(level);
                CamelTestHelper.assertTrueWithCleanup(helper, reloaded != null, "Failed to create reloaded Camel", doCleanup);
                reloaded.load(saved);
                reloaded.moveTo(sx, sy, sz, 0.0f, 0.0f);
                level.addFreshEntity(reloaded);
                trackedCamels.add(reloaded);
                activeCamel[0] = reloaded;

                IsDeathMobData data = (IsDeathMobData) reloaded;
                CamelTestHelper.assertTrueWithCleanup(helper,
                        data.isdeath$isRolled()
                                && KamikazeModule.ID.equals(data.isdeath$getModuleId())
                                && Math.abs(reloaded.getMaxHealth() - 1.0f) < 0.01f
                                && reloaded.isCamelSitting()
                                && reloaded.getPose() == Pose.SITTING
                                && KamikazeController.isSleeping(reloaded),
                        "Sleeping NBT reload corrupted Kamikaze state", doCleanup);

                // Spawn Survival bot across the chunk border in next chunk (dx=12 -> localX=26)
                CamelTestHelper.spawnBot(level, "KamiChunkBorderBot",
                        new Vec3(base.getX() + 12.5, base.getY(), base.getZ() + 0.5),
                        GameType.SURVIVAL, true);
                phase[0] = 1;
            } else if (phase[0] == 1 && !activeCamel[0].isRemoved() && KamikazeController.isLeaping(activeCamel[0])) {
                // Phase 2: Save & reload MID-LEAP -> must cleanly restore and re-leap across chunk border!
                CompoundTag savedMidLeap = new CompoundTag();
                activeCamel[0].saveWithoutId(savedMidLeap);
                activeCamel[0].discard();

                Camel reloadedMidLeap = EntityType.CAMEL.create(level);
                CamelTestHelper.assertTrueWithCleanup(helper, reloadedMidLeap != null,
                        "Failed to create mid-leap reloaded Camel", doCleanup);
                reloadedMidLeap.load(savedMidLeap);
                reloadedMidLeap.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
                level.addFreshEntity(reloadedMidLeap);
                trackedCamels.add(reloadedMidLeap);
                activeCamel[0] = reloadedMidLeap;

                CamelTestHelper.assertTrueWithCleanup(helper,
                        KamikazeModule.ID.equals(((IsDeathMobData) reloadedMidLeap).isdeath$getModuleId())
                                && Math.abs(reloadedMidLeap.getMaxHealth() - 1.0f) < 0.01f
                                && KamikazeController.isSleeping(reloadedMidLeap),
                        "Mid-leap NBT reload must safely reset to sleeping Kamikaze before re-acquiring target",
                        doCleanup);
                phase[0] = 2;
            } else if (phase[0] == 2) {
                KamikazeExplosionHelper.DetonationSummary sum = detonations.get(activeCamel[0].getUUID());
                if (sum != null) {
                    int detChunkX = ((int) Math.floor(sum.origin().x)) >> 4;
                    boolean ok = sum.activeState()
                            && sum.explosionCount() == 10
                            && detChunkX != startChunkX
                            && sum.origin().x >= base.getX() + 6.0;
                    CamelTestHelper.assertTrueWithCleanup(helper, ok,
                            "Reloaded Kamikaze failed cross-chunk leap: startChunkX=" + startChunkX
                                    + " detChunkX=" + detChunkX + " summary=" + sum,
                            doCleanup);
                    doCleanup.run();
                    helper.succeed();
                    return;
                }
            }
            if (ticks[0] == 145) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Chunk border / NBT reload timed out at phase=" + phase[0]
                                + " pos=" + activeCamel[0].position(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_edge_vanilla_stub_parity", timeoutTicks = 60)
    public void vanillaAndStubCamelsKeepFullVanillaBehaviorWhileKamikazeOverridesIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        CamelTestHelper.buildFloor(level, placed, base, -4, 12, -1, -4, 4, Blocks.BEDROCK.defaultBlockState());

        List<KamikazeExplosionHelper.DetonationSummary> detonations = new ArrayList<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.add(summary));

        Camel stub1 = CamelTestHelper.spawnCamelWithModule(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5,
                new CamelStubModule(CamelStubModule.STUB_1_ID), false);
        Camel stub2 = CamelTestHelper.spawnCamelWithModule(
                level, base.getX() + 3.0, base.getY(), base.getZ() + 0.5,
                new CamelStubModule(CamelStubModule.STUB_2_ID), false);
        Camel noneCamel = CamelTestHelper.spawnCamelWithModule(
                level, base.getX() + 5.5, base.getY(), base.getZ() + 0.5, null, false);
        Camel babyCamel = CamelTestHelper.spawnCamelWithModule(
                level, base.getX() + 8.0, base.getY(), base.getZ() + 0.5, null, true);
        Camel kamikaze = CamelTestHelper.spawnKamikaze(
                level, base.getX() - 2.5, base.getY(), base.getZ() + 0.5);

        BotHandle creativeBot = CamelTestHelper.spawnBot(level, "KamiParityBot",
                new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 2.5), GameType.CREATIVE, false);
        ServerPlayer player = creativeBot.asServerPlayer();

        List<Camel> allCamels = List.of(stub1, stub2, noneCamel, babyCamel, kamikaze);
        AABB cleanupBox = new AABB(base).inflate(16.0);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, allCamels, server, cleanupBox);

        try {
            // Stub 1, Stub 2, and None camels must keep 100% vanilla Camel stats & interactions
            for (Camel vanillaLike : List.of(stub1, stub2, noneCamel)) {
                CamelTestHelper.assertTrueWithCleanup(helper,
                        Math.abs(vanillaLike.getMaxHealth() - 32.0f) < 0.01f
                                && vanillaLike.isFood(new ItemStack(Items.CACTUS))
                                && vanillaLike.isSaddleable()
                                && vanillaLike.canBeLeashed(player),
                        "Vanilla/Stub camel lost vanilla properties: id="
                                + ((IsDeathMobData) vanillaLike).isdeath$getModuleId(),
                        doCleanup);

                vanillaLike.equipSaddle(null);
                CamelTestHelper.assertTrueWithCleanup(helper, vanillaLike.isSaddled(),
                        "Vanilla/Stub camel must allow saddling", doCleanup);

                boolean mounted = player.startRiding(vanillaLike, true);
                CamelTestHelper.assertTrueWithCleanup(helper, mounted && vanillaLike.isVehicle(),
                        "Vanilla/Stub camel must allow player riding", doCleanup);
                player.stopRiding();

                boolean hurtOk = vanillaLike.hurt(vanillaLike.damageSources().fall(), 2.0f);
                CamelTestHelper.assertTrueWithCleanup(helper, hurtOk && vanillaLike.getHealth() < 32.0f,
                        "Vanilla/Stub camel must take normal non-player damage", doCleanup);
            }

            // Baby camel stays unrolled & vanilla
            CamelTestHelper.assertTrueWithCleanup(helper,
                    !((IsDeathMobData) babyCamel).isdeath$isRolled()
                            && ((IsDeathMobData) babyCamel).isdeath$getModuleId() == null
                            && Math.abs(babyCamel.getMaxHealth() - 32.0f) < 0.01f
                            && babyCamel.isFood(new ItemStack(Items.CACTUS)),
                    "Baby camel must remain unrolled vanilla", doCleanup);

            // Kamikaze enforces full override
            kamikaze.equipSaddle(null);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE));
            InteractionResult res = kamikaze.mobInteract(player, InteractionHand.MAIN_HAND);
            CamelTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(kamikaze.getMaxHealth() - 1.0f) < 0.01f
                            && !kamikaze.isFood(new ItemStack(Items.CACTUS))
                            && !kamikaze.isSaddleable()
                            && !kamikaze.isSaddled()
                            && !kamikaze.canBeLeashed(player)
                            && res == InteractionResult.PASS
                            && kamikaze.isCamelSitting()
                            && detonations.isEmpty(),
                    "Kamikaze failed strict override parity check", doCleanup);

            doCleanup.run();
            helper.succeed();
        } catch (RuntimeException ex) {
            doCleanup.run();
            throw ex;
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_edge_mass_spawn", timeoutTicks = 120)
    public void massCamelSpawnRandomizerNoneChanceAndCommandParitySimulation(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> spawned = new ArrayList<>();
        // Arena for rolled camels + separated sealed box 32 blocks away for bots (no accidental LOS detonations!)
        CamelTestHelper.buildFloor(level, placed, base, -10, 10, -1, -10, 10, Blocks.BEDROCK.defaultBlockState());
        BlockPos botBox = base.offset(32, 0, 0);
        CamelTestHelper.buildSealedArena(
                level, placed, botBox, -3, 3, -1, 3, -3, 3, Blocks.BEDROCK.defaultBlockState());

        Path tempPngDir = Files.createTempDirectory("isdeath_camel_edge_png_");
        IsDeathCommand.setPngOutputDirForTests(tempPngDir);

        List<BotHandle> bots = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            BotHandle bot = CamelTestHelper.spawnBot(level, "CamelRollBot" + i,
                    new Vec3(botBox.getX() - 1.0 + (i % 3), botBox.getY(), botBox.getZ() - 1.0 + (i / 3)),
                    GameType.SURVIVAL, true);
            bots.add(bot);
            ((IsDeathPlayerData) bot.asServerPlayer()).isdeath$setNonePercent(1 + (i % 10));
        }

        Runnable doCleanup = () -> {
            IsDeathCommand.setPngOutputDirForTests(null);
            CamelTestHelper.deleteTreeQuietly(tempPngDir);
            spawned.addAll(level.getEntitiesOfClass(Camel.class, new AABB(botBox).inflate(10.0)));
            CamelTestHelper.cleanup(level, placed, prevDiff, spawned, server, new AABB(base).inflate(45.0));
        };

        try {
            long evenMillis = LocalDateTime.of(2026, 12, 25, 14, 16, 18, 20_000_000)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli();
            ServerPlayer firstPlayer = bots.get(0).asServerPlayer();
            int beforePct = ((IsDeathPlayerData) firstPlayer).isdeath$getNonePercent();
            NoneChanceService.onPlayerJoin(firstPlayer, evenMillis, ZoneOffset.UTC);
            CamelTestHelper.assertTrueWithCleanup(helper,
                    ((IsDeathPlayerData) firstPlayer).isdeath$getNonePercent() == beforePct + 1,
                    "Even timestamp join must increment none%", doCleanup);
            firstPlayer.kill();
            CamelTestHelper.assertTrueWithCleanup(helper,
                    ((IsDeathPlayerData) firstPlayer).isdeath$getNonePercent() == NoneChanceService.BASE_PERCENT,
                    "Death must reset none% to 1%", doCleanup);

            Set<String> validCamelIds = Set.of(
                    KamikazeModule.ID, CamelStubModule.STUB_1_ID, CamelStubModule.STUB_2_ID);
            int kamikazeCount = 0;
            int stub1Count = 0;
            int stub2Count = 0;
            int noneCount = 0;
            int tieCount = 0;
            Camel firstRolledAdult = null;
            String firstSavedModule = null;

            for (int i = 0; i < 60; i++) {
                Camel c = EntityType.CAMEL.create(level);
                CamelTestHelper.assertTrueWithCleanup(helper, c != null, "Failed to create Camel", doCleanup);
                c.moveTo(base.getX() - 6.0 + (i % 8) * 1.6, base.getY(), base.getZ() - 6.0 + (i / 8) * 1.6, 0.0f, 0.0f);
                c.setBaby(false);
                MobModuleSpawnService.SpawnRollResult res =
                        MobModuleSpawnService.onEntityLoad(c, level, evenMillis + i * 3571L);
                if (res == MobModuleSpawnService.SpawnRollResult.LUCKY_TIE_DISCARDED) {
                    tieCount++;
                    continue;
                }
                level.addFreshEntity(c);
                spawned.add(c);
                String modId = ((IsDeathMobData) c).isdeath$getModuleId();
                CamelTestHelper.assertTrueWithCleanup(helper,
                        ((IsDeathMobData) c).isdeath$isRolled() && (modId == null || validCamelIds.contains(modId)),
                        "Unexpected adult camel roll result: " + modId, doCleanup);
                if (modId == null) {
                    noneCount++;
                    CamelTestHelper.assertTrueWithCleanup(helper, Math.abs(c.getMaxHealth() - 32.0f) < 0.01f,
                            "None camel must keep 32 HP", doCleanup);
                } else if (KamikazeModule.ID.equals(modId)) {
                    kamikazeCount++;
                    CamelTestHelper.assertTrueWithCleanup(helper,
                            Math.abs(c.getMaxHealth() - 1.0f) < 0.01f && c.isCamelSitting(),
                            "Rolled kamikaze must have 1 HP and sleep pose", doCleanup);
                } else if (CamelStubModule.STUB_1_ID.equals(modId)) {
                    stub1Count++;
                    CamelTestHelper.assertTrueWithCleanup(helper, Math.abs(c.getMaxHealth() - 32.0f) < 0.01f,
                            "Stub 1 camel must keep 32 HP", doCleanup);
                } else {
                    stub2Count++;
                    CamelTestHelper.assertTrueWithCleanup(helper, Math.abs(c.getMaxHealth() - 32.0f) < 0.01f,
                            "Stub 2 camel must keep 32 HP", doCleanup);
                }
                if (firstRolledAdult == null) {
                    firstRolledAdult = c;
                    firstSavedModule = modId;
                }
            }

            // 15 Baby camels must stay completely unrolled
            for (int i = 0; i < 15; i++) {
                Camel baby = EntityType.CAMEL.create(level);
                CamelTestHelper.assertTrueWithCleanup(helper, baby != null, "Failed to create Baby Camel", doCleanup);
                baby.moveTo(base.getX() - 4.0 + (i % 5), base.getY(), base.getZ() + 7.0, 0.0f, 0.0f);
                baby.setBaby(true);
                level.addFreshEntity(baby);
                MobModuleSpawnService.onEntityLoad(baby, level, evenMillis + i);
                spawned.add(baby);
                CamelTestHelper.assertTrueWithCleanup(helper,
                        !((IsDeathMobData) baby).isdeath$isRolled()
                                && ((IsDeathMobData) baby).isdeath$getModuleId() == null,
                        "Baby camel must never roll", doCleanup);
            }

            // Reload first rolled adult camel -> must preserve exact module ID without rerolling
            CamelTestHelper.assertTrueWithCleanup(helper, firstRolledAdult != null,
                    "Expected at least 1 rolled adult camel", doCleanup);
            CompoundTag nbt = new CompoundTag();
            firstRolledAdult.saveWithoutId(nbt);
            Camel reloaded = EntityType.CAMEL.create(level);
            CamelTestHelper.assertTrueWithCleanup(helper, reloaded != null, "Failed to create reloaded Camel", doCleanup);
            reloaded.load(nbt);
            MobModuleSpawnService.onEntityLoad(reloaded, level, evenMillis + 99999L);
            String reloadedId = ((IsDeathMobData) reloaded).isdeath$getModuleId();
            CamelTestHelper.assertTrueWithCleanup(helper,
                    ((IsDeathMobData) reloaded).isdeath$isRolled()
                            && ((firstSavedModule == null && reloadedId == null)
                                    || (firstSavedModule != null && firstSavedModule.equals(reloadedId))),
                    "Reloaded camel changed module from " + firstSavedModule + " to " + reloadedId, doCleanup);

            // Command random parity + PNG grid export (Creative bot so spawned kamikazes don't blow up botBox)
            ServerPlayer cmdRunner = bots.get(1).asServerPlayer();
            cmdRunner.setGameMode(GameType.CREATIVE);
            for (int i = 0; i < 6; i++) {
                bots.get(i).asServerPlayer().setGameMode(GameType.CREATIVE);
            }
            for (int i = 0; i < 8; i++) {
                server.getCommands().performPrefixedCommand(
                        cmdRunner.createCommandSourceStack(),
                        "isdeath spawn minecraft:camel random");
            }
            long pngCount;
            try (var stream = Files.list(tempPngDir)) {
                pngCount = stream.filter(p -> p.getFileName().toString().endsWith(".png")).count();
            }
            CamelTestHelper.assertTrueWithCleanup(helper,
                    (kamikazeCount + stub1Count + stub2Count + noneCount + tieCount) == 60
                            && (kamikazeCount + stub1Count + stub2Count) >= 30
                            && pngCount >= 1,
                    "Mass camel roll/command parity failed: kami=" + kamikazeCount + " s1=" + stub1Count
                            + " s2=" + stub2Count + " none=" + noneCount + " tie=" + tieCount
                            + " pngs=" + pngCount,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        } catch (RuntimeException | Error ex) {
            doCleanup.run();
            throw ex;
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_edge_tnt_attribution", timeoutTicks = 90)
    public void kamikazeExplosionAttributionPlayerTntTriggersWhileRedstoneTntAndOtherKamikazeDoNot(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> extras = new ArrayList<>();
        Map<UUID, KamikazeExplosionHelper.DetonationSummary> detonations = new LinkedHashMap<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.put(mob.getUUID(), summary));

        // Creative player for TNT owner and snowball trigger (does not wake sleeping camels)
        BotHandle creativeBot = CamelTestHelper.spawnBot(level, "KamiAttrBot",
                new Vec3(anchor.getX() - 4.0, 20.0, anchor.getZ() + 0.5), GameType.CREATIVE, false);
        ServerPlayer player = creativeBot.asServerPlayer();

        // Lane 1 (Y=15): Redstone-ignited PrimedTnt (owner=null) right next to sleeping Kamikaze -> MUST IGNORE!
        BlockPos redstoneBase = new BlockPos(anchor.getX(), 15, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, redstoneBase, -6, 6, -1, -6, 6, Blocks.BEDROCK.defaultBlockState());
        Camel redstoneCamel = CamelTestHelper.spawnKamikaze(
                level, redstoneBase.getX() + 0.5, redstoneBase.getY(), redstoneBase.getZ() + 0.5);
        PrimedTnt redstoneTnt = new PrimedTnt(
                level, redstoneBase.getX() + 1.5, redstoneBase.getY() + 0.5, redstoneBase.getZ() + 0.5, null);
        redstoneTnt.setFuse(5);
        level.addFreshEntity(redstoneTnt);

        // Lane 2 (Y=55): Player-ignited PrimedTnt (owner=player) right next to sleeping Kamikaze -> MUST DETONATE 5x TNT!
        BlockPos playerTntBase = new BlockPos(anchor.getX(), 55, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, playerTntBase, -6, 6, -1, -6, 6, Blocks.BEDROCK.defaultBlockState());
        Camel playerTntCamel = CamelTestHelper.spawnKamikaze(
                level, playerTntBase.getX() + 0.5, playerTntBase.getY(), playerTntBase.getZ() + 0.5);
        PrimedTnt playerTnt = new PrimedTnt(
                level, playerTntBase.getX() + 1.5, playerTntBase.getY() + 0.5, playerTntBase.getZ() + 0.5, player);
        playerTnt.setFuse(5);
        level.addFreshEntity(playerTnt);

        // Lane 3 (Y=95): Two adjacent sleeping Kamikazes (2.5m apart) -> player snowball hits triggerCamel ->
        // triggerCamel detonates (5x TNT), bystanderCamel SURVIVES at 1 HP with ZERO chain detonation!
        BlockPos pairBase = new BlockPos(anchor.getX(), 95, anchor.getZ());
        CamelTestHelper.buildFloor(level, placed, pairBase, -10, 10, -1, -8, 8, Blocks.BEDROCK.defaultBlockState());
        Camel triggerCamel = CamelTestHelper.spawnKamikaze(
                level, pairBase.getX() + 0.5, pairBase.getY(), pairBase.getZ() + 0.5);
        Camel bystanderCamel = CamelTestHelper.spawnKamikaze(
                level, pairBase.getX() + 3.0, pairBase.getY(), pairBase.getZ() + 0.5);

        Snowball sb = new Snowball(level, player);
        sb.setPos(triggerCamel.getX() - 2.0, triggerCamel.getY() + 0.55, triggerCamel.getZ());
        sb.shoot(1.0, 0.0, 0.0, 1.5f, 0.0f);
        level.addFreshEntity(sb);

        extras.addAll(List.of(redstoneCamel, playerTntCamel, triggerCamel, bystanderCamel, redstoneTnt, playerTnt, sb));
        AABB cleanupBox = new AABB(
                anchor.getX() - 14, 5, anchor.getZ() - 14,
                anchor.getX() + 14, 115, anchor.getZ() + 14);
        Runnable doCleanup = () -> CamelTestHelper.cleanup(level, placed, prevDiff, extras, server, cleanupBox);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 30) {
                KamikazeExplosionHelper.DetonationSummary ptSum = detonations.get(playerTntCamel.getUUID());
                KamikazeExplosionHelper.DetonationSummary trigSum = detonations.get(triggerCamel.getUUID());
                boolean ok = redstoneCamel.isAlive()
                        && Math.abs(redstoneCamel.getHealth() - 1.0f) < 0.01f
                        && !detonations.containsKey(redstoneCamel.getUUID())
                        && redstoneCamel.distanceToSqr(redstoneBase.getX() + 0.5, redstoneBase.getY(), redstoneBase.getZ() + 0.5) <= 0.25
                        && ptSum != null && !ptSum.activeState() && ptSum.explosionCount() == 5
                        && trigSum != null && !trigSum.activeState() && trigSum.explosionCount() == 5
                        && bystanderCamel.isAlive()
                        && Math.abs(bystanderCamel.getHealth() - 1.0f) < 0.01f
                        && !detonations.containsKey(bystanderCamel.getUUID())
                        && bystanderCamel.distanceToSqr(pairBase.getX() + 3.0, pairBase.getY(), pairBase.getZ() + 0.5) <= 0.25;
                CamelTestHelper.assertTrueWithCleanup(helper, ok,
                        "TNT/Chain attribution failed: redstoneAlive=" + redstoneCamel.isAlive()
                                + " redstoneDet=" + detonations.containsKey(redstoneCamel.getUUID())
                                + " playerTntSum=" + ptSum
                                + " trigSum=" + trigSum
                                + " bystanderAlive=" + bystanderCamel.isAlive()
                                + " bystanderDet=" + detonations.containsKey(bystanderCamel.getUUID()),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }
}
