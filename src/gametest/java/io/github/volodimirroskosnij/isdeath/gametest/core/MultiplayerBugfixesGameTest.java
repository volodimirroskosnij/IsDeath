package io.github.volodimirroskosnij.isdeath.gametest.core;

import io.github.volodimirroskosnij.isdeath.gametest.bee.BeeTestHelper;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.mixin.LivingEntityAccessor;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikChestSide;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikFollowOwnerGoal;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikTamedRecallManager;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepFoodHelper;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live Fabric server regression GameTests verifying all multiplayer playtest bugfixes:
 * Tiny Bee feeding lock + Phantom Tiny Bee flower safety, Pufik meadow flee without ping-pong,
 * unlimited-distance unloaded-chunk tamed Pufik recall with zero dupes, Silence Creeper server
 * invisibility, {@code jeb_} Fat Sheep rainbow wool shearing, Freak Cat approach trigger, and
 * simultaneous live Minmin swarm multi-spider damage with zero i-frame lockout.
 */
public final class MultiplayerBugfixesGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mp_fix_tiny_feed_and_phantom", timeoutTicks = 90)
    public void tinyBeeRejectsFeedingAndPhantomTinyDoesNotVanishOnFlowerClick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 6, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        Bee realTiny = BeeTestHelper.spawnTiny(level, base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        realTiny.setNoAi(true);

        Chicken phantomChicken = EntityType.CHICKEN.create(level);
        Bee phantomTiny = EntityType.BEE.create(level);
        helper.assertTrue(phantomChicken != null && phantomTiny != null, "Entity creation failed");
        phantomChicken.moveTo(base.getX() - 2.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        phantomChicken.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(
                phantomChicken, level, ModuleRegistry.get(PhantomChickenModule.ID));

        phantomTiny.moveTo(base.getX() + 2.5, base.getY() + 1.0, base.getZ() + 0.5, 0.0f, 0.0f);
        phantomTiny.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(phantomTiny, level, ModuleRegistry.get(TinyBeeModule.ID));

        BotHandle bot = IsDeathTestHelper.spawnBot(level, "tiny_feed_bot",
                new Vec3(base.getX() + 1.5, base.getY(), base.getZ() + 2.5), GameType.SURVIVAL, true);
        ServerPlayer player = bot.asServerPlayer();

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(realTiny, phantomChicken, phantomTiny),
                    server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.runAfterDelay(5, () -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY, 8));

            // 1. Real Tiny Bee must reject feeding, love mode, and leashing without consuming flowers
            InteractionResult realRes = realTiny.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    realRes == InteractionResult.PASS
                            && !realTiny.isInLove()
                            && !realTiny.canBeLeashed(player)
                            && player.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 8,
                    "Real Tiny Bee must reject flower feeding/breeding/leashing: res=" + realRes
                            + " love=" + realTiny.isInLove()
                            + " count=" + player.getItemInHand(InteractionHand.MAIN_HAND).getCount(),
                    doCleanup);

            // 2. Phantom Tiny Bee must NOT vanish on flower click (remains alive and flower unconsumed)
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(phantomTiny)
                            && ModuleRegistry.getVisualModule(phantomTiny) instanceof TinyBeeModule,
                    "Expected phantomTiny to be a Tiny-disguised phantom",
                    doCleanup);
            phantomTiny.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phantomTiny.isAlive()
                            && !phantomTiny.isRemoved()
                            && player.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 8,
                    "Phantom Tiny Bee must NOT vanish when clicked with a flower!",
                    doCleanup);

            // 3. Direct damage still vanishes the phantom cleanly
            phantomTiny.hurt(level.damageSources().playerAttack(player), 1.0f);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phantomTiny.isRemoved(),
                    "Phantom Tiny Bee must still vanish immediately when attacked",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mp_fix_pufik_no_pingpong", timeoutTicks = 130)
    public void wildPufikAbandonsTinyInfestedFlowerMeadowInsteadOfPingPonging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(12, 15, 12));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildFloor(level, placed, base, -10, 32, -1, -10, 10, Blocks.GRASS_BLOCK.defaultBlockState());

        // Flower meadow right next to 3 Tiny Bees (simulating 3 hives beside a flower field!)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos f = base.offset(dx, 0, dz);
                level.setBlock(f, Blocks.POPPY.defaultBlockState(), 3);
                placed.add(f);
            }
        }

        List<Entity> tracked = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Bee tiny = BeeTestHelper.spawnTiny(level, base.getX() - 2.0 + i, base.getY() + 1.2, base.getZ() + 0.5);
            tiny.setNoAi(true);
            tracked.add(tiny);
        }

        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 4.5, base.getY() + 2.0, base.getZ() + 0.5);
        tracked.add(pufik);
        // Seed Pufik as if it was resting on that flower meadow right before encountering Tiny Bees
        if (pufik instanceof IsDeathMobData data) {
            data.isdeath$getModuleState().putString("flockMode", "MEADOW_REST");
            data.isdeath$getModuleState().putBoolean("hasMeadow", true);
            data.isdeath$getModuleState().putInt("meadowX", base.getX());
            data.isdeath$getModuleState().putInt("meadowY", base.getY());
            data.isdeath$getModuleState().putInt("meadowZ", base.getZ());
            data.isdeath$getModuleState().putInt("meadowRestTicks", 2400);
        }

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server, new AABB(base).inflate(40.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        double startDist = pufik.distanceTo(tracked.get(0));
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                TinySwarmHiveManager.hasTinyBeesNear(level, base, 20.0),
                "TinySwarmHiveManager must detect Tiny Bees adjacent to the flower meadow",
                doCleanup);

        helper.runAfterDelay(80, () -> {
            PufikBeeController.flushFlockStateToNbt(pufik, ((IsDeathMobData) pufik).isdeath$getModuleState());
            String mode = ((IsDeathMobData) pufik).isdeath$getModuleState().getString("flockMode");
            boolean hasMeadow = ((IsDeathMobData) pufik).isdeath$getModuleState().getBoolean("hasMeadow");
            int cooldown = ((IsDeathMobData) pufik).isdeath$getModuleState().getInt("meadowCooldownTicks");
            double endDist = pufik.distanceTo(tracked.get(0));
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    "MIGRATING".equals(mode)
                            && !hasMeadow
                            && cooldown > 200
                            && endDist > startDist + 6.0,
                    "Wild Pufik must abandon Tiny-infested meadow with cooldown and migrate away: mode=" + mode
                            + " hasMeadow=" + hasMeadow + " cooldown=" + cooldown
                            + " startDist=" + startDist + " endDist=" + endDist,
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mp_fix_pufik_global_recall", timeoutTicks = 220)
    public void tamedPufikRecallsFromDistantUnloadedChunkPreservingCargoWithZeroDupes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        // Respawn home is inside the GameTest's live entity-ticking chunk; death site is 320 blocks (20 chunks) away!
        BlockPos respawnHome = helper.absolutePos(new BlockPos(8, 25, 8));
        BlockPos deathSite = respawnHome.offset(320, 0, 0);
        ChunkPos deathChunk = new ChunkPos(deathSite);
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, respawnHome, 1, true);
        IsDeathTestHelper.setChunkForceBox(level, deathSite, 1, true);
        IsDeathTestHelper.buildFloor(level, placed, respawnHome, -5, 5, -1, -5, 5, Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildFloor(level, placed, deathSite, -4, 4, -1, -4, 4, Blocks.STONE.defaultBlockState());

        BotHandle ownerBot = IsDeathTestHelper.spawnBot(level, "pufik_recall_owner",
                new Vec3(deathSite.getX() + 0.5, deathSite.getY(), deathSite.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer owner = ownerBot.asServerPlayer();

        Bee pufik = BeeTestHelper.spawnPufik(level, deathSite.getX() + 2.5, deathSite.getY() + 1.0,
                deathSite.getZ() + 0.5);
        UUID pufikUuid = pufik.getUUID();
        BeeTestHelper.tamePufikWithFlower(pufik, owner, Items.DANDELION);
        BeeTestHelper.equipSaddle(pufik, owner);

        // Attach 1 LEFT chest and store a unique Netherite Ingot to prove zero item loss & zero dupes
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST, 1));
        pufik.interactAt(owner, new Vec3(1.1, 1.05, 0.0), InteractionHand.MAIN_HAND);
        SimpleContainer cargo = PufikBeeController.getOrCreateCargoContainer(
                pufik, ((IsDeathMobData) pufik).isdeath$getModuleState(), PufikChestSide.LEFT);
        helper.assertTrue(cargo != null, "Expected LEFT Pufik chest container");
        cargo.setItem(0, new ItemStack(Items.NETHERITE_INGOT, 1));

        Runnable doCleanup = () -> {
            IsDeathTestHelper.setChunkForceBox(level, deathSite, 1, false);
            Entity current = level.getEntity(pufikUuid);
            List<Entity> all = new ArrayList<>();
            if (current != null) {
                all.add(current);
            }
            all.addAll(level.getEntitiesOfClass(Bee.class, new AABB(respawnHome).inflate(24.0)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(respawnHome).inflate(24.0));
            IsDeathTestHelper.setChunkForceBox(level, respawnHome, 1, false);
        };

        // 1. Simulate owner dying at deathSite: wait until distant EntityStorage promotes deathSite to
        //    entity-tracking (up to 40 ticks on fresh region files), then switch to SPECTATOR, move
        //    320 blocks away to respawnHome, and unforce deathSite so the Pufik genuinely unloads!
        final boolean[] departed = {false};
        final boolean[] respawned = {false};
        final boolean[] observedUnloaded = {false};
        final int[] ticks = {0};

        helper.onEachTick(() -> {
            ticks[0]++;
            if (!departed[0]) {
                if (ticks[0] >= 5 && level.getEntity(pufikUuid) != null) {
                    owner.setGameMode(GameType.SPECTATOR);
                    owner.teleportTo(level, respawnHome.getX() + 0.5, respawnHome.getY(),
                            respawnHome.getZ() + 0.5, 0.0f, 0.0f);
                    IsDeathTestHelper.setChunkForceBox(level, deathSite, 1, false);
                    departed[0] = true;
                }
                return;
            }
            // 2. Once deathChunk has fully unloaded (pufik no longer in memory), "respawn" owner as SURVIVAL!
            if (!respawned[0] && level.getEntity(pufikUuid) == null) {
                observedUnloaded[0] = true;
                respawned[0] = true;
                owner.setGameMode(GameType.SURVIVAL);
                owner.teleportTo(level, respawnHome.getX() + 0.5, respawnHome.getY(), respawnHome.getZ() + 0.5,
                        0.0f, 0.0f);
            }
        });

        helper.runAtTickTime(45, () -> IsDeathTestHelper.assertTrueWithCleanup(helper,
                departed[0],
                "Test setup: Pufik must be loaded at deathSite before owner departs",
                doCleanup));

        // 3. Fallback respawn at tick 100 if chunk GC was slower, then assert full recall + ticket release at tick 200
        helper.runAtTickTime(100, () -> {
            if (!respawned[0]) {
                respawned[0] = true;
                owner.setGameMode(GameType.SURVIVAL);
                owner.teleportTo(level, respawnHome.getX() + 0.5, respawnHome.getY(), respawnHome.getZ() + 0.5,
                        0.0f, 0.0f);
            }
        });

        helper.runAtTickTime(200, () -> {
            Entity recalled = level.getEntity(pufikUuid);
            boolean arrived = recalled instanceof Bee bee
                    && bee.isAlive()
                    && bee.distanceTo(owner) < 18.0
                    && PufikBeeModule.isTamed(bee)
                    && PufikBeeModule.isSaddled(bee)
                    && PufikBeeModule.getLeftChestCount(bee) == 1;
            int ingotCount = 0;
            if (recalled instanceof Bee bee && bee instanceof IsDeathMobData data) {
                SimpleContainer postCargo = PufikBeeController.getOrCreateCargoContainer(
                        bee, data.isdeath$getModuleState(), PufikChestSide.LEFT);
                if (postCargo != null && postCargo.getItem(0).is(Items.NETHERITE_INGOT)) {
                    ingotCount = postCargo.getItem(0).getCount();
                }
            }
            boolean chunkReleased = !level.getForcedChunks().contains(deathChunk.toLong())
                    && !PufikTamedRecallManager.hasPendingRecall(level, pufikUuid);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    observedUnloaded[0] && arrived && ingotCount == 1 && chunkReleased,
                    "Expected tamed Pufik to recall 320 blocks from genuinely unloaded chunk preserving saddle+cargo "
                            + "& releasing recall ticket: unloaded=" + observedUnloaded[0]
                            + " arrived=" + arrived + " ingots=" + ingotCount + " chunkReleased=" + chunkReleased
                            + " recallDbg=" + PufikTamedRecallManager.getDebugStatus(level, pufikUuid)
                            + " safePos=" + PufikFollowOwnerGoal.findSafeTeleportPos(level, owner)
                            + " alive=" + owner.isAlive() + " spec=" + owner.isSpectator()
                            + " deathLoaded=" + level.areEntitiesLoaded(deathChunk.toLong())
                            + " pos=" + (recalled == null ? "null" : recalled.position())
                            + " ownerPos=" + owner.position(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mp_fix_silence_invis_and_jeb", timeoutTicks = 90)
    public void silenceCreeperIsServerInvisibleAndJebFatSheepDropsLiveRainbowWool(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 6, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        Creeper silence = EntityType.CREEPER.create(level);
        Sheep fatSheep = EntityType.SHEEP.create(level);
        helper.assertTrue(silence != null && fatSheep != null, "Failed to create test mobs");

        silence.moveTo(base.getX() - 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        silence.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(silence, level, ModuleRegistry.get(SilenceCreeperModule.ID));

        fatSheep.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        fatSheep.setColor(DyeColor.WHITE);
        fatSheep.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(fatSheep, level, ModuleRegistry.get(FatSheepModule.ID));
        FatSheepController.setEatCountForTests(fatSheep, 20, 40.0);
        fatSheep.setCustomName(Component.literal("jeb_"));

        BotHandle bot = IsDeathTestHelper.spawnBot(level, "jeb_shear_bot",
                new Vec3(base.getX() + 3.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);
        ServerPlayer player = bot.asServerPlayer();

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(silence, fatSheep),
                    server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        // Advance sheep tickCount until jeb_ live rainbow color is strictly NOT white
        int targetTick = 0;
        while (FatSheepController.resolveJebRainbowColor(fatSheep.getId(), targetTick) == DyeColor.WHITE) {
            targetTick += 25;
        }
        fatSheep.tickCount = targetTick;
        DyeColor expectedRainbow = FatSheepController.resolveJebRainbowColor(fatSheep.getId(), fatSheep.tickCount);

        // Verify Silence Creeper server-side vanilla invisibility (works even for vanilla/desynced clients!)
        silence.setInvisible(false);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                silence.isInvisible() && silence.isInvisibleTo(player),
                "Silence Creeper must always report invisible=true and invisibleTo(player)=true",
                doCleanup);

        // Shear jeb_ Fat Sheep and verify dropped wool items match live rainbow color (not pre-jeb_ WHITE!)
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS, 1));
        fatSheep.interact(player, InteractionHand.MAIN_HAND);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(10.0));
        int matchingWoolCount = 0;
        int whiteWoolCount = 0;
        for (ItemEntity item : drops) {
            if (item.getItem().is(FatSheepFoodHelper.getWoolItem(expectedRainbow))) {
                matchingWoolCount += item.getItem().getCount();
            }
            if (item.getItem().is(Items.WHITE_WOOL)) {
                whiteWoolCount += item.getItem().getCount();
            }
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                FatSheepController.getSyncedEatCount(fatSheep) == 19
                        && matchingWoolCount > 0
                        && whiteWoolCount == 0,
                "Expected jeb_ Fat Sheep to shrink 20->19 and drop live rainbow wool (" + expectedRainbow
                        + "), got eatCount=" + FatSheepController.getSyncedEatCount(fatSheep)
                        + " matching=" + matchingWoolCount + " white=" + whiteWoolCount,
                doCleanup);

        // Also verify killing the jeb_ Fat Sheep drops live rainbow wool (not pre-jeb_ WHITE!)
        for (ItemEntity item : drops) {
            item.discard();
        }
        fatSheep.hurt(level.damageSources().playerAttack(player), 1000.0f);
        List<ItemEntity> deathDrops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(10.0));
        int deathMatching = 0;
        int deathWhite = 0;
        for (ItemEntity item : deathDrops) {
            if (item.getItem().is(FatSheepFoodHelper.getWoolItem(expectedRainbow))) {
                deathMatching += item.getItem().getCount();
            }
            if (item.getItem().is(Items.WHITE_WOOL)) {
                deathWhite += item.getItem().getCount();
            }
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !fatSheep.isAlive() && deathMatching > 0 && deathWhite == 0,
                "Expected killed jeb_ Fat Sheep to drop live rainbow wool (" + expectedRainbow
                        + "), got deathMatching=" + deathMatching + " deathWhite=" + deathWhite,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mp_fix_freak_and_minmin_swarm", timeoutTicks = 150)
    public void freakCatTriggersOnApproachAndLiveMinminSwarmDealsSimultaneousDamage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos arenaCat = helper.absolutePos(new BlockPos(4, 15, 4));
        BlockPos arenaSpider = helper.absolutePos(new BlockPos(24, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, arenaCat, 1, true);
        IsDeathTestHelper.setChunkForceBox(level, arenaSpider, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, arenaCat, -6, 6, -1, 7, -6, 6,
                Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildSealedArena(level, placed, arenaSpider, -6, 6, -1, 6, -6, 6,
                Blocks.GRASS_BLOCK.defaultBlockState());

        // Arena 1: FreakCat spawned 3.2 blocks from a Survival Player (e.g. /isdeath spawn or walking close!)
        Cat freak = EntityType.CAT.create(level);
        helper.assertTrue(freak != null, "Failed to create Cat");
        freak.moveTo(arenaCat.getX() + 0.5, arenaCat.getY(), arenaCat.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(freak, level, ModuleRegistry.get(FreakCatModule.ID));

        BotHandle catBot = IsDeathTestHelper.spawnBot(level, "freak_approach_bot",
                new Vec3(arenaCat.getX() + 3.7, arenaCat.getY(), arenaCat.getZ() + 0.5), GameType.SURVIVAL, true);

        // Arena 2: Survival Player surrounded by a LIVE 15-spider Minmin horde (with pre-existing i-frames tested!)
        BotHandle spiderBot = IsDeathTestHelper.spawnBot(level, "minmin_swarm_bot",
                new Vec3(arenaSpider.getX() + 0.5, arenaSpider.getY(), arenaSpider.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer swarmVictim = spiderBot.asServerPlayer();

        List<Entity> tracked = new ArrayList<>();
        tracked.add(freak);

        Runnable doCleanup = () -> {
            tracked.addAll(level.getEntitiesOfClass(CaveSpider.class, new AABB(arenaSpider).inflate(14.0)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server,
                    new AABB(arenaCat).minmax(new AABB(arenaSpider)).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, arenaCat, 1, false);
            IsDeathTestHelper.setChunkForceBox(level, arenaSpider, 1, false);
        };

        // 1. Verify FreakCat immediately enters cutscene on the 3.2-block Survival Player
        helper.runAfterDelay(5, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    FreakCatModule.isInCutscene(freak),
                    "FreakCat must reliably trigger cutscene on 3.2-block approaching Survival Player (was "
                            + FreakCatModule.getSyncedPhase(freak) + ")",
                    doCleanup);
        });

        // 2. After 60-tick ServerPlayer join-grace expires, spawn 15 live Minmin spiders 2.2 blocks away
        //    AND first test 10 different spiders biting in the EXACT SAME TICK under active invulnerableTime=20!
        helper.runAtTickTime(65, () -> {
            swarmVictim.setHealth(20.0f);
            swarmVictim.removeAllEffects();
            swarmVictim.invulnerableTime = 20;
            ((LivingEntityAccessor) swarmVictim).isdeath$setLastHurt(6.0f);

            UUID hordeId = UUID.randomUUID();
            List<CaveSpider> swarm = new ArrayList<>(15);
            for (int i = 0; i < 15; i++) {
                double angle = (Math.PI * 2.0 * i) / 15.0;
                CaveSpider spider = EntityType.CAVE_SPIDER.create(level);
                if (spider == null) {
                    throw new IllegalStateException("Failed to create CaveSpider");
                }
                spider.moveTo(
                        arenaSpider.getX() + 0.5 + Math.cos(angle) * 2.2,
                        arenaSpider.getY(),
                        arenaSpider.getZ() + 0.5 + Math.sin(angle) * 2.2,
                        0.0f, 0.0f
                );
                MinminSpiderController.preConfigureSingleMemberForTests(spider, hordeId, 15);
                MobModuleSpawnService.spawnWithExplicitModule(spider, level, ModuleRegistry.get(MinminSpiderModule.ID));
                swarm.add(spider);
            }

            // Same-tick 10-spider simultaneous burst while invulnerableTime=20 & lastHurt=6.0f -> 1.0 total damage!
            int sameTickHits = 0;
            for (int i = 0; i < 10; i++) {
                if (swarm.get(i).doHurtTarget(swarmVictim)) {
                    sameTickHits++;
                }
            }
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sameTickHits == 10
                            && Math.abs(swarmVictim.getHealth() - 19.0f) < 0.02f
                            && swarmVictim.invulnerableTime == 20
                            && swarmVictim.hurtTime == 0
                            && swarmVictim.hasEffect(MobEffects.POISON),
                    "Expected 10 distinct Minmin spiders to deal 1.0 cumulative dmg in 1 tick during i-frames: hits="
                            + sameTickHits + " hp=" + swarmVictim.getHealth()
                            + " invuln=" + swarmVictim.invulnerableTime,
                    doCleanup);

            // Reset HP & effects so live AI swarm closing + multi-spider biting can be measured cleanly
            swarmVictim.invulnerableTime = 0;
            swarmVictim.removeAllEffects();
            swarmVictim.setHealth(20.0f);
        });

        // 3. By tick 120 (55 ticks of live AI chase), multiple live spiders must close & drain > 3.5 HP!
        helper.runAtTickTime(120, () -> {
            float remainingHp = swarmVictim.getHealth();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    remainingHp <= 16.5f && swarmVictim.hasEffect(MobEffects.POISON),
                    "Expected 15 live AI Minmin spiders to rush in and deal >= 3.5 HP cumulative damage "
                            + "(more than 1 spider + poison), got remainingHp=" + remainingHp,
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }
}
