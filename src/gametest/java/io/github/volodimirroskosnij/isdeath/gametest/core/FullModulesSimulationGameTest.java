package io.github.volodimirroskosnij.isdeath.gametest.core;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.effect.TotemBlessingService;
import io.github.volodimirroskosnij.isdeath.gametest.bee.BeeTestHelper;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikChestSide;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikTamedRecallManager;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SacredCowTracker;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Full end-to-end live simulation GameTests for newly added Freak Cat features
 * (death-revenge rip kill + Sacred Cow execution), cross-dimension Pufik recall
 * ({@code Overworld -> Nether -> End}), and a full 12-module live verification suite.
 */
public final class FullModulesSimulationGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sim_freak_death_revenge", timeoutTicks = 160)
    public void freakCatDeathRevengeRipsDistantShooterAndMobKillerWhileSkippingCreativeAndVoid(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos arenaBow = helper.absolutePos(new BlockPos(4, 15, 4));
        BlockPos arenaMob = helper.absolutePos(new BlockPos(28, 15, 4));
        BlockPos arenaSkip = helper.absolutePos(new BlockPos(44, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        for (BlockPos b : List.of(arenaBow, arenaMob, arenaSkip)) {
            IsDeathTestHelper.setChunkForceBox(level, b, 1, true);
        }
        IsDeathTestHelper.buildSealedArena(level, placed, arenaBow, -4, 18, -1, 7, -5, 5,
                Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildSealedArena(level, placed, arenaMob, -5, 5, -1, 7, -5, 5,
                Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildSealedArena(level, placed, arenaSkip, -5, 5, -1, 7, -5, 5,
                Blocks.STONE.defaultBlockState());

        // Arena A: Distant Survival Player shoots FreakCat from 14 blocks away with an arrow!
        Cat bowCat = EntityType.CAT.create(level);
        Cat mobCat = EntityType.CAT.create(level);
        Cat creativeCat = EntityType.CAT.create(level);
        Cat voidCat = EntityType.CAT.create(level);
        IronGolem golemKiller = EntityType.IRON_GOLEM.create(level);
        helper.assertTrue(bowCat != null && mobCat != null && creativeCat != null
                && voidCat != null && golemKiller != null, "Failed to create test entities");

        bowCat.moveTo(arenaBow.getX() + 0.5, arenaBow.getY(), arenaBow.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(bowCat, level, ModuleRegistry.get(FreakCatModule.ID));
        BotHandle sniperBot = IsDeathTestHelper.spawnBot(level, "freak_sniper_bot",
                new Vec3(arenaBow.getX() + 14.5, arenaBow.getY(), arenaBow.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer sniper = sniperBot.asServerPlayer();
        sniper.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));

        // Arena B: Iron Golem kills FreakCat from 6 blocks -> FreakCat lunges, rips Golem, then dies!
        mobCat.moveTo(arenaMob.getX() - 3.5, arenaMob.getY(), arenaMob.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(mobCat, level, ModuleRegistry.get(FreakCatModule.ID));
        golemKiller.moveTo(arenaMob.getX() + 2.5, arenaMob.getY(), arenaMob.getZ() + 0.5, 0.0f, 0.0f);
        golemKiller.setNoAi(true);
        level.addFreshEntity(golemKiller);

        // Arena C: Creative player & Void kill FreakCats cleanly with ZERO revenge cutscene
        creativeCat.moveTo(arenaSkip.getX() - 2.0, arenaSkip.getY(), arenaSkip.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(creativeCat, level, ModuleRegistry.get(FreakCatModule.ID));
        voidCat.moveTo(arenaSkip.getX() + 2.0, arenaSkip.getY(), arenaSkip.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(voidCat, level, ModuleRegistry.get(FreakCatModule.ID));
        BotHandle creativeBot = IsDeathTestHelper.spawnBot(level, "freak_crea_killer",
                new Vec3(arenaSkip.getX() - 2.0, arenaSkip.getY(), arenaSkip.getZ() + 2.5), GameType.CREATIVE, true);

        List<Entity> tracked = new ArrayList<>(List.of(bowCat, mobCat, creativeCat, voidCat, golemKiller));
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server,
                    new AABB(arenaBow).minmax(new AABB(arenaSkip)).inflate(14.0));
            for (BlockPos b : List.of(arenaBow, arenaMob, arenaSkip)) {
                IsDeathTestHelper.setChunkForceBox(level, b, 1, false);
            }
        };

        helper.runAfterDelay(5, () -> {
            Arrow sniperArrow = new Arrow(level, sniper);
            tracked.add(sniperArrow);
            bowCat.hurt(level.damageSources().arrow(sniperArrow, sniper), 50.0f);
            mobCat.hurt(level.damageSources().mobAttack(golemKiller), 50.0f);
            creativeCat.hurt(level.damageSources().playerAttack(creativeBot.asServerPlayer()), 50.0f);
            voidCat.hurt(level.damageSources().fellOutOfWorld(), 50.0f);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    bowCat.isAlive()
                            && FreakCatModule.isInCutscene(bowCat)
                            && bowCat.distanceTo(sniper) < 4.5
                            && mobCat.isAlive()
                            && FreakCatModule.isInCutscene(mobCat)
                            && !creativeCat.isAlive()
                            && !voidCat.isAlive(),
                    "Expected bowCat & mobCat to intercept death into revenge cutscenes, and creative/void to die: "
                            + "bowAlive=" + bowCat.isAlive() + " bowScene=" + FreakCatModule.isInCutscene(bowCat)
                            + " bowDist=" + bowCat.distanceTo(sniper)
                            + " mobScene=" + FreakCatModule.isInCutscene(mobCat)
                            + " creaAlive=" + creativeCat.isAlive() + " voidAlive=" + voidCat.isAlive(),
                    doCleanup);
        });

        // Cutscene RISING(24) + APPROACHING(22) + FLIPPING(18) + RIPPING(30) = 94 ticks -> by tick 110 both die!
        helper.runAfterDelay(110, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !sniper.isAlive()
                            && !bowCat.isAlive()
                            && !golemKiller.isAlive()
                            && !mobCat.isAlive()
                            && creativeBot.asServerPlayer().isAlive(),
                    "Expected FreakCats to rip their killers (even Totem sniper & IronGolem) then collapse dead: "
                            + "sniperAlive=" + sniper.isAlive() + " bowCatAlive=" + bowCat.isAlive()
                            + " golemAlive=" + golemKiller.isAlive() + " mobCatAlive=" + mobCat.isAlive(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sim_freak_kills_sacred_cow", timeoutTicks = 170)
    public void freakCatExecutesAndKillsSacredCowWhileSacredRemainsImmortalToNormalAttacks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 6, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        Cow sacred = EntityType.COW.create(level);
        helper.assertTrue(sacred != null, "Failed to create Sacred Cow");
        sacred.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        sacred.setNoAi(true);
        SektantCowController.spawnWithExplicitRole(sacred, level, true, 0);

        BotHandle attackerBot = IsDeathTestHelper.spawnBot(level, "sacred_norm_hit",
                new Vec3(base.getX() - 3.5, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer attacker = attackerBot.asServerPlayer();

        List<Entity> tracked = new ArrayList<>();
        tracked.add(sacred);
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        // 1. Prove Sacred Cow is STILL 100% immortal against normal lethal player sword attacks & curses attacker
        sacred.hurt(level.damageSources().playerAttack(attacker), 500.0f);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                sacred.isAlive()
                        && sacred.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                        && TotemBlessingService.isTotemBanned(attacker),
                "Sacred Cow must stay immortal to normal attacks and curse the attacker",
                doCleanup);

        // Move attacker out of FreakCat's trigger radius, then place FreakCat beside Sacred Cow!
        attacker.setGameMode(GameType.CREATIVE);
        Cat freak = EntityType.CAT.create(level);
        helper.assertTrue(freak != null, "Failed to create Freak Cat");
        freak.moveTo(base.getX() + 2.6, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(freak, level, ModuleRegistry.get(FreakCatModule.ID));
        tracked.add(freak);

        helper.runAfterDelay(8, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    FreakCatModule.isInCutscene(freak)
                            && FreakCatModule.getSyncedVictimId(freak) == sacred.getId(),
                    "FreakCat must grab Sacred Cow into its execution cutscene",
                    doCleanup);
        });

        helper.runAfterDelay(130, () -> {
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(10.0));
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !sacred.isAlive()
                            && freak.isAlive()
                            && FreakCatModule.getSyncedPhase(freak) == FreakCatPhase.DISGUISED
                            && !TotemBlessingService.isTotemBanned(freak)
                            && drops.isEmpty(),
                    "Expected FreakCat to kill Sacred Cow cleanly with 0 drops and return to DISGUISED: "
                            + "sacredAlive=" + sacred.isAlive()
                            + " freakPhase=" + FreakCatModule.getSyncedPhase(freak)
                            + " banned=" + TotemBlessingService.isTotemBanned(freak)
                            + " drops=" + drops.size(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sim_pufik_cross_dimension", timeoutTicks = 240)
    public void tamedPufikTransfersSafelyAcrossOverworldNetherAndEndPreservingCargoZeroDupes(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        MinecraftServer server = overworld.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        ServerLevel end = server.getLevel(Level.END);
        helper.assertTrue(nether != null && end != null, "Expected Nether & End levels to exist");

        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos owBase = helper.absolutePos(new BlockPos(8, 25, 8));
        BlockPos netherBase = new BlockPos(48, 64, 48);
        BlockPos endBase = new BlockPos(64, 70, 64);

        Map<ServerLevel, List<BlockPos>> placedByLevel = new HashMap<>();
        IsDeathTestHelper.setChunkForceBox(overworld, owBase, 1, true);
        IsDeathTestHelper.setChunkForceBox(nether, netherBase, 1, true);
        IsDeathTestHelper.setChunkForceBox(end, endBase, 1, true);

        IsDeathTestHelper.buildSealedArena(overworld,
                placedByLevel.computeIfAbsent(overworld, ignored -> new ArrayList<>()),
                owBase, -5, 5, -1, 8, -5, 5, Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildSealedArena(nether,
                placedByLevel.computeIfAbsent(nether, ignored -> new ArrayList<>()),
                netherBase, -6, 6, -1, 9, -6, 6, Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildSealedArena(end,
                placedByLevel.computeIfAbsent(end, ignored -> new ArrayList<>()),
                endBase, -6, 6, -1, 9, -6, 6, Blocks.STONE.defaultBlockState());

        BotHandle ownerBot = IsDeathTestHelper.spawnBot(overworld, "pufik_dim_owner",
                new Vec3(owBase.getX() + 0.5, owBase.getY(), owBase.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer owner = ownerBot.asServerPlayer();

        // Active tamed Pufik with saddle + LEFT & RIGHT cargo items
        Bee pufik = BeeTestHelper.spawnPufik(overworld, owBase.getX() + 2.5, owBase.getY() + 1.0, owBase.getZ() + 0.5);
        UUID pufikUuid = pufik.getUUID();
        BeeTestHelper.tamePufikWithFlower(pufik, owner, Items.DANDELION);
        BeeTestHelper.equipSaddle(pufik, owner);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST, 2));
        pufik.interactAt(owner, new Vec3(1.1, 1.05, 0.0), InteractionHand.MAIN_HAND);
        pufik.interactAt(owner, new Vec3(-1.1, 1.05, 0.0), InteractionHand.MAIN_HAND);

        CompoundTag pufikState = ((IsDeathMobData) pufik).isdeath$getModuleState();
        SimpleContainer leftCargo = PufikBeeController.getOrCreateCargoContainer(pufik, pufikState, PufikChestSide.LEFT);
        SimpleContainer rightCargo = PufikBeeController.getOrCreateCargoContainer(
                pufik, pufikState, PufikChestSide.RIGHT);
        helper.assertTrue(leftCargo != null && rightCargo != null, "Expected both side cargo containers");
        leftCargo.setItem(0, new ItemStack(Items.NETHERITE_INGOT, 2));
        rightCargo.setItem(3, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 1));

        // Second tamed Pufik ordered to STAY -> must remain in Overworld and NOT cross dimensions!
        Bee stayingPufik = BeeTestHelper.spawnPufik(
                overworld, owBase.getX() - 2.5, owBase.getY() + 1.0, owBase.getZ() + 0.5);
        UUID stayingUuid = stayingPufik.getUUID();
        BeeTestHelper.tamePufikWithFlower(stayingPufik, owner, Items.POPPY);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.setShiftKeyDown(true);
        stayingPufik.interact(owner, InteractionHand.MAIN_HAND);
        owner.setShiftKeyDown(false);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            for (ServerLevel dim : List.of(overworld, nether, end)) {
                Entity e1 = dim.getEntity(pufikUuid);
                if (e1 != null) {
                    all.add(e1);
                }
                Entity e2 = dim.getEntity(stayingUuid);
                if (e2 != null) {
                    all.add(e2);
                }
            }
            IsDeathTestHelper.cleanupAll(placedByLevel, prevDiff, all, server);
            IsDeathTestHelper.setChunkForceBox(overworld, owBase, 1, false);
            IsDeathTestHelper.setChunkForceBox(nether, netherBase, 1, false);
            IsDeathTestHelper.setChunkForceBox(end, endBase, 1, false);
        };

        // 1. Move owner to THE NETHER at tick 5
        helper.runAtTickTime(5, () -> {
            owner.teleportTo(nether, netherBase.getX() + 0.5, netherBase.getY(), netherBase.getZ() + 0.5, 0.0f, 0.0f);
        });

        // 2. By tick 70: Pufik must transfer Overworld -> Nether with cargo, 0 dupes, staying still in OW!
        helper.runAtTickTime(70, () -> {
            Entity inNether = nether.getEntity(pufikUuid);
            Entity leftoverInOw = overworld.getEntity(pufikUuid);
            Entity stayingInOw = overworld.getEntity(stayingUuid);

            boolean validInNether = inNether instanceof Bee bee
                    && bee.isAlive()
                    && bee.distanceTo(owner) < 16.0
                    && PufikBeeModule.isTamed(bee)
                    && PufikBeeModule.isSaddled(bee)
                    && PufikBeeModule.getLeftChestCount(bee) == 1
                    && PufikBeeModule.getRightChestCount(bee) == 1;
            int ingots = 0;
            int apples = 0;
            if (inNether instanceof Bee bee && bee instanceof IsDeathMobData data) {
                SimpleContainer lc = PufikBeeController.getOrCreateCargoContainer(
                        bee, data.isdeath$getModuleState(), PufikChestSide.LEFT);
                SimpleContainer rc = PufikBeeController.getOrCreateCargoContainer(
                        bee, data.isdeath$getModuleState(), PufikChestSide.RIGHT);
                if (lc != null && lc.getItem(0).is(Items.NETHERITE_INGOT)) {
                    ingots = lc.getItem(0).getCount();
                }
                if (rc != null && rc.getItem(3).is(Items.ENCHANTED_GOLDEN_APPLE)) {
                    apples = rc.getItem(3).getCount();
                }
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    validInNether && ingots == 2 && apples == 1
                            && leftoverInOw == null
                            && stayingInOw instanceof Bee
                            && nether.getEntity(stayingUuid) == null,
                    "Expected Overworld -> Nether Pufik transfer with cargo & staying bee left behind: "
                            + "valid=" + validInNether + " ingots=" + ingots + " apples=" + apples
                            + " leftoverOw=" + (leftoverInOw != null) + " stayingInOw=" + (stayingInOw != null),
                    doCleanup);

            // 3. Now travel Nether -> THE END!
            owner.teleportTo(end, endBase.getX() + 0.5, endBase.getY(), endBase.getZ() + 0.5, 0.0f, 0.0f);
        });

        // 4. By tick 150: Pufik must transfer Nether -> End with exact cargo and ZERO copies in OW or Nether!
        helper.runAtTickTime(150, () -> {
            Entity inEnd = end.getEntity(pufikUuid);
            Entity leftoverInNether = nether.getEntity(pufikUuid);
            Entity leftoverInOw = overworld.getEntity(pufikUuid);

            boolean validInEnd = inEnd instanceof Bee bee
                    && bee.isAlive()
                    && bee.distanceTo(owner) < 16.0
                    && PufikBeeModule.isTamed(bee)
                    && PufikBeeModule.isSaddled(bee)
                    && PufikBeeModule.getLeftChestCount(bee) == 1
                    && PufikBeeModule.getRightChestCount(bee) == 1;
            int ingots = 0;
            int apples = 0;
            if (inEnd instanceof Bee bee && bee instanceof IsDeathMobData data) {
                SimpleContainer lc = PufikBeeController.getOrCreateCargoContainer(
                        bee, data.isdeath$getModuleState(), PufikChestSide.LEFT);
                SimpleContainer rc = PufikBeeController.getOrCreateCargoContainer(
                        bee, data.isdeath$getModuleState(), PufikChestSide.RIGHT);
                if (lc != null && lc.getItem(0).is(Items.NETHERITE_INGOT)) {
                    ingots = lc.getItem(0).getCount();
                }
                if (rc != null && rc.getItem(3).is(Items.ENCHANTED_GOLDEN_APPLE)) {
                    apples = rc.getItem(3).getCount();
                }
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    validInEnd && ingots == 2 && apples == 1
                            && leftoverInNether == null
                            && leftoverInOw == null
                            && !PufikTamedRecallManager.hasPendingRecall(overworld, pufikUuid),
                    "Expected Nether -> End Pufik transfer with exact cargo & zero dupes: "
                            + "valid=" + validInEnd + " ingots=" + ingots + " apples=" + apples
                            + " leftoverNether=" + (leftoverInNether != null)
                            + " leftoverOw=" + (leftoverInOw != null),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sim_all_12_modules_healthcheck", timeoutTicks = 120)
    public void allTwelveActiveModulesCoexistAndPassCoreAbilityHealthcheck(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -12, 12, -1, 8, -12, 12,
                Blocks.STONE.defaultBlockState());

        // Spawn all 12 active modules in isolated slots inside the arena to verify zero cross-module conflicts
        Zombie mole = EntityType.ZOMBIE.create(level);
        Camel kamikaze = EntityType.CAMEL.create(level);
        Bee tiny = EntityType.BEE.create(level);
        Bee pufik = EntityType.BEE.create(level);
        Llama minigun = EntityType.LLAMA.create(level);
        Llama surprise = EntityType.LLAMA.create(level);
        Sheep fatSheep = EntityType.SHEEP.create(level);
        Cow sacred = EntityType.COW.create(level);
        Cat freak = EntityType.CAT.create(level);
        CaveSpider minmin = EntityType.CAVE_SPIDER.create(level);
        Creeper silence = EntityType.CREEPER.create(level);
        Chicken phantom = EntityType.CHICKEN.create(level);
        Pig namedPig = EntityType.PIG.create(level);
        Pig unprotectedPig = EntityType.PIG.create(level);

        helper.assertTrue(mole != null && kamikaze != null && tiny != null && pufik != null
                && minigun != null && surprise != null && fatSheep != null && sacred != null
                && freak != null && minmin != null && silence != null && phantom != null
                && namedPig != null && unprotectedPig != null, "Entity creation failed");

        mole.moveTo(base.getX() - 9.0, base.getY(), base.getZ() - 9.0, 0.0f, 0.0f);
        mole.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(mole, level, ModuleRegistry.get(MoleModule.ID));

        kamikaze.moveTo(base.getX() - 6.0, base.getY(), base.getZ() - 9.0, 0.0f, 0.0f);
        kamikaze.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(kamikaze, level, ModuleRegistry.get(KamikazeModule.ID));

        tiny.moveTo(base.getX() - 3.0, base.getY() + 1.0, base.getZ() - 9.0, 0.0f, 0.0f);
        tiny.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(tiny, level, ModuleRegistry.get(TinyBeeModule.ID));

        pufik.moveTo(base.getX(), base.getY() + 1.0, base.getZ() - 9.0, 0.0f, 0.0f);
        pufik.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(pufik, level, ModuleRegistry.get(PufikBeeModule.ID));

        minigun.moveTo(base.getX() + 4.0, base.getY(), base.getZ() - 9.0, 0.0f, 0.0f);
        minigun.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(minigun, level, ModuleRegistry.get(MinigunLlamaModule.ID));

        surprise.moveTo(base.getX() + 7.0, base.getY(), base.getZ() - 9.0, 0.0f, 0.0f);
        surprise.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(surprise, level, ModuleRegistry.get(SurpriseLlamaModule.ID));

        fatSheep.moveTo(base.getX() - 9.0, base.getY(), base.getZ() + 8.0, 0.0f, 0.0f);
        fatSheep.setNoAi(true);
        fatSheep.setColor(DyeColor.BLUE);
        fatSheep.setCustomName(Component.literal("jeb_"));
        MobModuleSpawnService.spawnWithExplicitModule(fatSheep, level, ModuleRegistry.get(FatSheepModule.ID));
        FatSheepController.setEatCountForTests(fatSheep, 25, 45.0);

        sacred.moveTo(base.getX() - 4.0, base.getY(), base.getZ() + 8.0, 0.0f, 0.0f);
        sacred.setNoAi(true);
        sacred.setCustomName(Component.literal("Holy"));
        SektantCowController.spawnWithExplicitRole(sacred, level, true, 0);

        freak.moveTo(base.getX() + 4.0, base.getY(), base.getZ() + 8.0, 0.0f, 0.0f);
        freak.setNoAi(true);
        freak.setCustomName(Component.literal("FreakSafe"));
        MobModuleSpawnService.spawnWithExplicitModule(freak, level, ModuleRegistry.get(FreakCatModule.ID));

        minmin.moveTo(base.getX() + 8.0, base.getY(), base.getZ() + 8.0, 0.0f, 0.0f);
        minmin.setNoAi(true);
        MinminSpiderController.preConfigureSingleMemberForTests(minmin, UUID.randomUUID(), 5);
        MobModuleSpawnService.spawnWithExplicitModule(minmin, level, ModuleRegistry.get(MinminSpiderModule.ID));

        silence.moveTo(base.getX() + 9.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        silence.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(silence, level, ModuleRegistry.get(SilenceCreeperModule.ID));

        namedPig.moveTo(base.getX() - 9.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        namedPig.setCustomName(Component.literal("SafePig"));
        namedPig.setNoAi(true);
        level.addFreshEntity(namedPig);

        unprotectedPig.moveTo(base.getX() - 6.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        unprotectedPig.setNoAi(true);
        level.addFreshEntity(unprotectedPig);

        // Name-tag the non-target modular animals we want kept real, then spawn Phantom Chicken to test protection!
        tiny.setCustomName(Component.literal("RealTiny"));
        pufik.setCustomName(Component.literal("RealPufik"));
        kamikaze.setCustomName(Component.literal("RealKami"));
        minigun.setCustomName(Component.literal("RealMini"));
        surprise.setCustomName(Component.literal("RealSurp"));

        phantom.moveTo(base.getX(), base.getY(), base.getZ(), 0.0f, 0.0f);
        phantom.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(phantom, level, ModuleRegistry.get(PhantomChickenModule.ID));

        List<Entity> tracked = List.of(
                mole, kamikaze, tiny, pufik, minigun, surprise,
                fatSheep, sacred, freak, minmin, silence, phantom, namedPig, unprotectedPig
        );
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server, new AABB(base).inflate(20.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.runAfterDelay(10, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    mole.getMainHandItem().is(Items.IRON_PICKAXE)
                            && Math.abs(kamikaze.getMaxHealth() - 1.0f) < 0.01f
                            && Math.abs(tiny.getMaxHealth() - 2.0f) < 0.01f
                            && Math.abs(pufik.getMaxHealth() - 300.0f) < 0.01f
                            && Math.abs(minigun.getMaxHealth() - 100.0f) < 0.01f
                            && !LlamaModule.isValidRetaliationTarget(minigun, silence)
                            && SurpriseLlamaModule.getFlasksRemaining(surprise) == 4
                            && FatSheepController.getSyncedEatCount(fatSheep) == 25
                            && SektantCowModule.isSacredCow(sacred)
                            && SacredCowTracker.countTracked(level) >= 1
                            && FreakCatModule.isFreakCat(freak)
                            && Math.abs(minmin.getBbWidth() - 0.07f) < 0.005f
                            && silence.isInvisible()
                            && silence.isSilent()
                            && PhantomChickenModule.isPhantomChicken(phantom)
                            && !PhantomChickenManager.isPhantom(namedPig)
                            && PhantomChickenManager.isPhantom(unprotectedPig),
                    "All 12 active modules must coexist cleanly and satisfy core contracts!",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }
}
