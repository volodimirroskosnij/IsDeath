package io.github.volodimirroskosnij.isdeath.gametest.bee;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikFleeTinyBeesGoal;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikFlockGoal;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Exhaustive live server GameTests for {@link PufikBeeModule} ("Пуфик"):
 * diverse flower taming (1-10) in Survival/Creative, owner-only mount/saddle/stay security,
 * full-HP flower non-waste &amp; love-mode prevention, flower healing cap at 300 HP,
 * fluid-surface flight dive clamp (Water/Lava/Powder Snow), unsaddled hover &amp; zero fall damage,
 * live 40-tick synchronized rider bobbing verification, saddled vs unsaddled death drops,
 * mid-distance smooth follow flight without teleport, wild flock shared meadow descent,
 * meadow rest expiry back to migration with cooldown, and meadow flower-count / water thresholds.
 */
public final class PufikBeeSimulationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_flower_variety_taming", timeoutTicks = 80)
    public void pufikTamesWithAnyFlowerTypeRespecting1To10RequirementAndCreativeNonConsumption(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 10, -1, 8, -4, 4, Blocks.STONE.defaultBlockState());

        Item[] flowers = {
                Items.DANDELION,
                Items.BLUE_ORCHID,
                Items.ALLIUM,
                Items.CORNFLOWER,
                Items.SUNFLOWER
        };
        List<Bee> pufiks = new ArrayList<>();
        for (int i = 0; i < flowers.length; i++) {
            pufiks.add(BeeTestHelper.spawnPufik(level, base.getX() + i * 1.5, base.getY() + 2.0, base.getZ() + 0.5));
        }

        BotHandle survivalBot = IsDeathTestHelper.spawnBot(
                level, "PufikFlowerBot", new Vec3(base.getX() + 1.0, base.getY(), base.getZ() + 2.0),
                GameType.SURVIVAL, true);
        BotHandle creativeBot = IsDeathTestHelper.spawnBot(
                level, "PufikCreativeBot", new Vec3(base.getX() + 5.0, base.getY(), base.getZ() + 2.0),
                GameType.CREATIVE, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, new ArrayList<>(pufiks), server, new AABB(base).inflate(18.0));

        ServerPlayer survival = survivalBot.asServerPlayer();
        ServerPlayer creative = creativeBot.asServerPlayer();

        // First 4 Pufiks tamed in Survival with 4 distinct flower items -> exact consumption matches flowersRequired
        for (int i = 0; i < 4; i++) {
            Bee pufik = pufiks.get(i);
            CompoundTag state = ((IsDeathMobData) pufik).isdeath$getModuleState();
            int required = state.getInt("flowersRequired");
            IsDeathTestHelper.assertTrueWithCleanup(helper, required >= 1 && required <= 10,
                    "Wild Pufik flowersRequired must be in [1, 10], got " + required, doCleanup);

            survival.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(flowers[i], 16));
            int clicks = 0;
            while (!PufikBeeModule.isTamed(pufik) && clicks < 12) {
                pufik.interact(survival, InteractionHand.MAIN_HAND);
                clicks++;
            }
            int remaining = survival.getItemInHand(InteractionHand.MAIN_HAND).getCount();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PufikBeeModule.isTamed(pufik)
                            && clicks == required
                            && remaining == 16 - required,
                    "Pufik #" + i + " must tame on exact flower #" + required + ": clicks=" + clicks
                            + " remaining=" + remaining,
                    doCleanup);
        }

        // 5th Pufik tamed in Creative with Sunflower -> must NOT consume flower items
        Bee creativePufik = pufiks.get(4);
        creative.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(flowers[4], 10));
        for (int i = 0; i < 10 && !PufikBeeModule.isTamed(creativePufik); i++) {
            creativePufik.interact(creative, InteractionHand.MAIN_HAND);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PufikBeeModule.isTamed(creativePufik)
                        && creative.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 10,
                "Creative taming must tame Pufik without shrinking flower stack", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_owner_security", timeoutTicks = 80)
    public void pufikRejectsMountSaddleAndStayToggleFromNonOwners(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 8, -4, 4, Blocks.STONE.defaultBlockState());

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5);
        BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                level, "PufikOwnerSec", new Vec3(base.getX() + 2.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        BotHandle intruderBot = IsDeathTestHelper.spawnBot(
                level, "PufikIntruder", new Vec3(base.getX() - 1.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(14.0));

        ServerPlayer owner = ownerBot.asServerPlayer();
        ServerPlayer intruder = intruderBot.asServerPlayer();
        BeeTestHelper.tamePufikWithFlower(pufik, owner, Items.POPPY);

        // Intruder tries to saddle -> blocked, saddle preserved
        intruder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE, 1));
        pufik.interact(intruder, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !PufikBeeModule.isSaddled(pufik)
                        && intruder.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 1,
                "Non-owner must not be able to saddle someone else's Pufik", doCleanup);

        // Intruder tries to toggle stay -> blocked
        intruder.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        intruder.setShiftKeyDown(true);
        pufik.interact(intruder, InteractionHand.MAIN_HAND);
        intruder.setShiftKeyDown(false);
        IsDeathTestHelper.assertTrueWithCleanup(helper, !PufikBeeModule.isStaying(pufik),
                "Non-owner must not toggle stay mode on someone else's Pufik", doCleanup);

        // Intruder tries to mount -> blocked
        pufik.interact(intruder, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper, intruder.getVehicle() == null && !pufik.isVehicle(),
                "Non-owner must not mount someone else's Pufik", doCleanup);

        // Owner CAN saddle, toggle stay, and mount
        BeeTestHelper.equipSaddle(pufik, owner);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        pufik.interact(owner, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PufikBeeModule.isSaddled(pufik) && pufik.getControllingPassenger() == owner,
                "Owner must be able to saddle and fly their own Pufik", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_flower_heal_edges", timeoutTicks = 80)
    public void pufikFullHpDoesNotWasteFlowersOrEnterLoveModeAndHealingCapsAt300(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 8, -4, 4, Blocks.STONE.defaultBlockState());

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5);
        BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                level, "PufikHealBot", new Vec3(base.getX() + 2.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(14.0));

        ServerPlayer owner = ownerBot.asServerPlayer();
        BeeTestHelper.tamePufikWithFlower(pufik, owner, Items.DANDELION);

        // Full HP (300/300): feeding flower must NOT consume item and must NOT trigger vanilla breeding love mode
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY, 5));
        pufik.interact(owner, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                owner.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 5 && !pufik.isInLove(),
                "Full-HP tamed Pufik must not waste flowers or enter vanilla breeding love mode", doCleanup);

        // Damaged to 285 HP: feeding 1 flower consumes 1 and caps cleanly at exact 300.0 HP
        pufik.setHealth(285.0f);
        pufik.interact(owner, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                owner.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 4
                        && Math.abs(pufik.getHealth() - 300.0f) < 0.01f,
                "Flower heal near max HP must consume 1 flower and cap cleanly at 300.0 HP: hp="
                        + pufik.getHealth(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_fluid_dive_clamp", timeoutTicks = 80)
    public void pufikFlightClampsDownwardDiveAboveWaterLavaAndPowderSnow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 10, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        BeeTestHelper.fillBox(level, placed, base, 0, 2, 0, 0, -1, 1, Blocks.WATER.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, base, 4, 6, 0, 0, -1, 1, Blocks.LAVA.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, base, 8, 9, 0, 0, -1, 1, Blocks.POWDER_SNOW.defaultBlockState());

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(), server, new AABB(base).inflate(16.0));

        Vec3 dive = new Vec3(0.25, -0.45, 0.0);
        Vec3 overWater = PufikBeeController.clampVelocityAboveFluid(
                level, new Vec3(base.getX() + 1.5, base.getY() + 1.2, base.getZ() + 0.5), dive);
        Vec3 overLava = PufikBeeController.clampVelocityAboveFluid(
                level, new Vec3(base.getX() + 5.5, base.getY() + 1.2, base.getZ() + 0.5), dive);
        Vec3 overSnow = PufikBeeController.clampVelocityAboveFluid(
                level, new Vec3(base.getX() + 8.5, base.getY() + 1.2, base.getZ() + 0.5), dive);
        Vec3 overDryStone = PufikBeeController.clampVelocityAboveFluid(
                level, new Vec3(base.getX() - 2.5, base.getY() + 2.5, base.getZ() + 0.5), dive);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                overWater.y == 0.0 && overLava.y == 0.0 && overSnow.y == 0.0
                        && Math.abs(overDryStone.y - (-0.45)) < 1e-6,
                "Downward dive must clamp vy=0 above Water/Lava/PowderSnow while remaining free over dry ground",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_unsaddled_hover_and_bob", timeoutTicks = 100)
    public void pufikUnsaddledMountHoversCalmlyAndSynchronizesRiderYAcross40LiveTicks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 22, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 8, -4, 4, Blocks.STONE.defaultBlockState());

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 3.0, base.getZ() + 0.5);
        BotHandle riderBot = IsDeathTestHelper.spawnBot(
                level, "PufikBobBot", new Vec3(base.getX() + 2.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(14.0));

        ServerPlayer rider = riderBot.asServerPlayer();
        BeeTestHelper.tamePufikWithFlower(pufik, rider, Items.POPPY);

        // Give Pufik an initial push, mount without saddle -> should damp to hover AND bob rider every tick!
        pufik.setDeltaMovement(0.5, 0.0, 0.0);
        rider.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        pufik.interact(rider, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                rider.getVehicle() == pufik && pufik.getControllingPassenger() == null,
                "Unsaddled tamed Pufik must hold rider without steering control", doCleanup);

        final int[] ticks = new int[1];
        final double[] minRelativeRiderY = new double[]{Double.POSITIVE_INFINITY};
        final double[] maxRelativeRiderY = new double[]{Double.NEGATIVE_INFINITY};

        helper.onEachTick(() -> {
            ticks[0]++;
            // Verify rider sits at exact synced bob height relative to Pufik's Y
            double relY = rider.getY() - pufik.getY();
            minRelativeRiderY[0] = Math.min(minRelativeRiderY[0], relY);
            maxRelativeRiderY[0] = Math.max(maxRelativeRiderY[0], relY);

            double expectedRelY = pufik.getPassengersRidingOffset() + rider.getMyRidingOffset();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(relY - expectedRelY) < 0.08 && rider.fallDistance == 0.0f && pufik.fallDistance == 0.0f,
                    "Rider Y must stay synchronized with Pufik bobbing and zero fallDistance: rel=" + relY
                            + " expected=" + expectedRelY,
                    doCleanup);

            if (ticks[0] == 40) {
                double peakToPeak = maxRelativeRiderY[0] - minRelativeRiderY[0];
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        peakToPeak > 0.40 && peakToPeak < 0.48
                                && pufik.getDeltaMovement().horizontalDistance() < 0.05,
                        "Expected ~0.45-block synced bob peak-to-peak and calm hover: peakToPeak=" + peakToPeak
                                + " speed=" + pufik.getDeltaMovement().horizontalDistance(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_saddle_death_drops", timeoutTicks = 80)
    public void pufikDeathDropsExactOneSaddleWhenSaddledAndZeroWhenUnsaddled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 12, -1, 8, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Bee saddledPufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5);
            Bee barePufik = BeeTestHelper.spawnPufik(level, base.getX() + 8.5, base.getY() + 2.0, base.getZ() + 0.5);
            BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                    level, "PufikDropBot", new Vec3(base.getX() + 4.0, base.getY(), base.getZ() + 0.5),
                    GameType.SURVIVAL, true);

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(
                        level, placed, prevDiff, List.of(saddledPufik, barePufik), server, new AABB(base).inflate(20.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            ServerPlayer owner = ownerBot.asServerPlayer();
            BeeTestHelper.tamePufikWithFlower(saddledPufik, owner, Items.POPPY);
            BeeTestHelper.equipSaddle(saddledPufik, owner);
            BeeTestHelper.tamePufikWithFlower(barePufik, owner, Items.POPPY);

            saddledPufik.kill();
            barePufik.kill();

            List<ItemEntity> nearSaddled = level.getEntitiesOfClass(
                    ItemEntity.class, new AABB(base).inflate(4.0), e -> e.getItem().is(Items.SADDLE));
            List<ItemEntity> nearBare = level.getEntitiesOfClass(
                    ItemEntity.class, new AABB(base.offset(8, 0, 0)).inflate(4.0), e -> e.getItem().is(Items.SADDLE));

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    nearSaddled.size() == 1 && nearSaddled.get(0).getItem().getCount() == 1 && nearBare.isEmpty(),
                    "Saddled Pufik must drop exactly 1 Saddle and unsaddled must drop 0: saddled="
                            + nearSaddled.size() + " bare=" + nearBare.size(),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_follow_mid_distance", timeoutTicks = 100)
    public void tamedPufikFliesSmoothlyToFollowOwnerAtMidDistanceWithoutTeleport(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 24, 4));
        List<BlockPos> placed = new ArrayList<>();
        BeeTestHelper.fillBox(level, placed, base, -2, 2, -1, -1, -2, 2, Blocks.STONE.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, base, 14, 18, -1, -1, -2, 2, Blocks.STONE.defaultBlockState());

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5);
        BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                level, "PufikMidFollow", new Vec3(base.getX() + 1.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(30.0));

        ServerPlayer owner = ownerBot.asServerPlayer();
        BeeTestHelper.tamePufikWithFlower(pufik, owner, Items.POPPY);

        // Move owner 16 blocks away (above 6.5 start, below 28 teleport) -> must fly smoothly!
        owner.teleportTo(base.getX() + 16.5, base.getY(), base.getZ() + 0.5);
        double initialDist = pufik.distanceTo(owner);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 55) {
                double finalDist = pufik.distanceTo(owner);
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        finalDist < initialDist - 6.0,
                        "Tamed Pufik must actively fly toward mid-distance owner: start=" + initialDist
                                + " end=" + finalDist,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_flock_shared_meadow", timeoutTicks = 100)
    public void wildPufikFlockmatesJoinRestingLeaderOnFlowerMeadow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 24, 4));
        List<BlockPos> placed = new ArrayList<>();

        Bee leader = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 20.0, base.getZ() + 0.5);
        Bee wingmanA = BeeTestHelper.spawnPufik(level, base.getX() + 6.5, base.getY() + 20.0, base.getZ() + 2.5);
        Bee wingmanB = BeeTestHelper.spawnPufik(level, base.getX() - 5.5, base.getY() + 20.0, base.getZ() - 2.5);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(leader, wingmanA, wingmanB), server, new AABB(base).inflate(40.0));

        // Put leader into MEADOW_REST at base -> nearby wild flockmates must adopt the same meadow
        CompoundTag leaderState = ((IsDeathMobData) leader).isdeath$getModuleState();
        leaderState.putString("flockMode", "MEADOW_REST");
        leaderState.putBoolean("hasMeadow", true);
        leaderState.putInt("meadowX", base.getX());
        leaderState.putInt("meadowY", base.getY());
        leaderState.putInt("meadowZ", base.getZ());
        leaderState.putInt("meadowRestTicks", 3000);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 20) {
                CompoundTag stateA = ((IsDeathMobData) wingmanA).isdeath$getModuleState();
                CompoundTag stateB = ((IsDeathMobData) wingmanB).isdeath$getModuleState();
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        "MEADOW_REST".equals(stateA.getString("flockMode"))
                                && "MEADOW_REST".equals(stateB.getString("flockMode"))
                                && stateA.getInt("meadowX") == base.getX()
                                && stateB.getInt("meadowX") == base.getX(),
                        "Wild flockmates must join resting flockmate on the same flower meadow", doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_meadow_rest_expiry", timeoutTicks = 100)
    public void wildPufikLeavesMeadowAfterRestTimerExpiresAndResumesSkyMigrationWithCooldown(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 24, 4));
        List<BlockPos> placed = new ArrayList<>();

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 3.0, base.getZ() + 0.5);
        CompoundTag state = ((IsDeathMobData) pufik).isdeath$getModuleState();
        state.putString("flockMode", "MEADOW_REST");
        state.putBoolean("hasMeadow", true);
        state.putInt("meadowX", base.getX());
        state.putInt("meadowY", base.getY());
        state.putInt("meadowZ", base.getZ());
        state.putInt("meadowRestTicks", 10);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(30.0));

        double startY = pufik.getY();
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 45) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        "MIGRATING".equals(state.getString("flockMode"))
                                && !state.getBoolean("hasMeadow")
                                && state.getInt("meadowCooldownTicks") > 400
                                && pufik.getY() > startY + 1.5,
                        "After meadow rest expires, Pufik must switch to MIGRATING with cooldown and ascend: mode="
                                + state.getString("flockMode") + " y=" + pufik.getY() + " startY=" + startY,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_meadow_threshold_rules", timeoutTicks = 80)
    public void flowerMeadowDetectorRequiresFiveFlowersAndRejectsWaterSurface(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Patch 1 at base: 4 flowers -> must return null
        BeeTestHelper.fillBox(level, placed, base, -2, 2, 0, 0, -2, 2, Blocks.GRASS_BLOCK.defaultBlockState());
        int[][] four = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}};
        for (int[] off : four) {
            BlockPos p = base.offset(off[0], 1, off[1]);
            level.setBlock(p, Blocks.DANDELION.defaultBlockState(), 3);
            placed.add(p);
        }
        BlockPos result4 = PufikFlockGoal.findFlowerMeadowBelow(level, base.getX(), base.getZ());

        // Add 5th flower -> must now detect meadow
        BlockPos fifth = base.offset(0, 1, -1);
        level.setBlock(fifth, Blocks.CORNFLOWER.defaultBlockState(), 3);
        placed.add(fifth);
        BlockPos result5 = PufikFlockGoal.findFlowerMeadowBelow(level, base.getX(), base.getZ());

        // Patch 2 at base + 18 X: water surface -> must return null
        BlockPos waterBase = base.offset(18, 0, 0);
        BeeTestHelper.fillBox(level, placed, waterBase, -2, 2, -1, -1, -2, 2, Blocks.STONE.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, waterBase, -1, 1, 0, 0, -1, 1, Blocks.WATER.defaultBlockState());
        BlockPos resultWater = PufikFlockGoal.findFlowerMeadowBelow(level, waterBase.getX(), waterBase.getZ());

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(), server, new AABB(base).inflate(30.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                result4 == null && result5 != null && resultWater == null,
                "Meadow detector must require >=5 flowers and reject water: r4=" + result4
                        + " r5=" + result5 + " rWater=" + resultWater,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_auto_meadow_graze_tick", timeoutTicks = 120)
    public void pufikAutomaticallyHealsOverLiveTicksWhenHoveringOverFlowerMeadow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 7, -4, 4, Blocks.STONE.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, base, -2, 2, -1, -1, -2, 2, Blocks.GRASS_BLOCK.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, base, -1, 1, 0, 0, -1, 1, Blocks.OXEYE_DAISY.defaultBlockState());

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5);
        BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                level, "PufikAutoGraze", new Vec3(base.getX() + 2.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer owner = ownerBot.asServerPlayer();
        BeeTestHelper.tamePufikWithFlower(pufik, owner, Items.POPPY);
        // Set staying so it hovers steadily right over the flower patch
        owner.setShiftKeyDown(true);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        pufik.interact(owner, InteractionHand.MAIN_HAND);
        owner.setShiftKeyDown(false);
        pufik.setHealth(150.0f);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(14.0));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (pufik.getHealth() >= 164.5f) {
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 100) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Damaged Pufik hovering over flowers did not auto-heal within 100 ticks: hp="
                                + pufik.getHealth(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_flee_tiny_bees", timeoutTicks = 100)
    public void unmountedPufikFleesFromTinyBeesWhileMountedPufikStaysUnderRiderControl(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 28, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Scenario A: unmounted Pufik near two stationary Tiny Bees -> must actively flee away!
        Bee fleeingPufik = BeeTestHelper.spawnPufik(level, base.getX() + 5.0, base.getY() + 2.0, base.getZ() + 0.5);
        Bee tinyThreatA = BeeTestHelper.spawnTiny(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5);
        Bee tinyThreatB = BeeTestHelper.spawnTiny(level, base.getX() + 1.0, base.getY() + 2.0, base.getZ() + 1.5);
        tinyThreatA.setNoAi(true);
        tinyThreatB.setNoAi(true);

        // Scenario B (offset +30 Z): mounted saddled Pufik near Tiny Bee -> must NOT trigger flee goal
        BlockPos mountBase = base.offset(0, 0, 30);
        BeeTestHelper.fillBox(level, placed, mountBase, -2, 2, -1, -1, -2, 2, Blocks.STONE.defaultBlockState());
        Bee riddenPufik = BeeTestHelper.spawnPufik(
                level, mountBase.getX() + 0.5, mountBase.getY() + 2.0, mountBase.getZ() + 0.5);
        Bee tinyNearMount = BeeTestHelper.spawnTiny(
                level, mountBase.getX() + 4.0, mountBase.getY() + 2.0, mountBase.getZ() + 0.5);
        tinyNearMount.setNoAi(true);
        BotHandle riderBot = IsDeathTestHelper.spawnBot(
                level, "PufikFleeRider", new Vec3(mountBase.getX() + 0.5, mountBase.getY(), mountBase.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer rider = riderBot.asServerPlayer();
        BeeTestHelper.tamePufikWithFlower(riddenPufik, rider, Items.POPPY);
        BeeTestHelper.equipSaddle(riddenPufik, rider);
        rider.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        riddenPufik.interact(rider, InteractionHand.MAIN_HAND);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff,
                List.of(fleeingPufik, tinyThreatA, tinyThreatB, riddenPufik, tinyNearMount),
                server, new AABB(base).inflate(45.0));

        PufikFleeTinyBeesGoal mountedProbe = new PufikFleeTinyBeesGoal(riddenPufik);
        IsDeathTestHelper.assertTrueWithCleanup(helper, !mountedProbe.canUse(),
                "Mounted Pufik must never let flee AI hijack rider control", doCleanup);

        double startDist = fleeingPufik.distanceTo(tinyThreatA);
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 40) {
                double endDist = fleeingPufik.distanceTo(tinyThreatA);
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        endDist > startDist + 6.0 && fleeingPufik.getX() > tinyThreatA.getX() + 8.0,
                        "Unmounted Pufik must actively flee away from Tiny Bees: startDist=" + startDist
                                + " endDist=" + endDist + " x=" + fleeingPufik.getX(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "pufik_breaks_any_leaves", timeoutTicks = 80)
    public void pufikBreaksAllLeafTypesOnContactWithoutBreakingLogsStoneOrBeehives(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 18, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Place 6 distinct leaf types intersecting Pufik's 4.0x body plus protected non-leaf blocks
        BlockPos[] leafPositions = {
                base.offset(0, 1, 0),
                base.offset(1, 1, 0),
                base.offset(-1, 1, 0),
                base.offset(0, 2, 0),
                base.offset(0, 1, 1),
                base.offset(0, 1, -1)
        };
        level.setBlock(leafPositions[0], Blocks.OAK_LEAVES.defaultBlockState(), 3);
        level.setBlock(leafPositions[1], Blocks.SPRUCE_LEAVES.defaultBlockState(), 3);
        level.setBlock(leafPositions[2], Blocks.BIRCH_LEAVES.defaultBlockState(), 3);
        level.setBlock(leafPositions[3], Blocks.JUNGLE_LEAVES.defaultBlockState(), 3);
        level.setBlock(leafPositions[4], Blocks.CHERRY_LEAVES.defaultBlockState(), 3);
        level.setBlock(leafPositions[5], Blocks.AZALEA_LEAVES.defaultBlockState(), 3);
        for (BlockPos p : leafPositions) {
            placed.add(p);
        }

        BlockPos logPos = base.offset(1, 2, 1);
        BlockPos stonePos = base.offset(-1, 2, -1);
        BlockPos hivePos = base.offset(1, 2, -1);
        level.setBlock(logPos, Blocks.OAK_LOG.defaultBlockState(), 3);
        level.setBlock(stonePos, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(hivePos, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(logPos);
        placed.add(stonePos);
        placed.add(hivePos);

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 0.5, base.getZ() + 0.5);
        pufik.setDeltaMovement(0.25, 0.0, 0.0);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(12.0));

        int broken = PufikBeeController.breakIntersectingLeaves(level, pufik);
        IsDeathTestHelper.assertTrueWithCleanup(helper, broken == leafPositions.length,
                "Pufik must break all 6 intersecting leaf types, broken=" + broken, doCleanup);
        for (BlockPos leafPos : leafPositions) {
            IsDeathTestHelper.assertTrueWithCleanup(helper, level.getBlockState(leafPos).isAir(),
                    "Leaf block at " + leafPos + " must be cleared to air", doCleanup);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                level.getBlockState(logPos).is(Blocks.OAK_LOG)
                        && level.getBlockState(stonePos).is(Blocks.STONE)
                        && level.getBlockState(hivePos).is(Blocks.BEEHIVE),
                "Pufik must NEVER break logs, stone, or beehives when clearing leaves", doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
