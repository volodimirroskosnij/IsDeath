package io.github.volodimirroskosnij.isdeath.gametest.chicken;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenController;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenMath;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetHeadManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPairWorldState;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Comprehensive live GameTest suite for {@link MagnetChickenModule}:
 * 0.5x hitbox &amp; pair spawning, Iron Ingot taming &amp; healing, head mount/dismount without
 * touching helmet slot, real-time cross-dimension HUD tracking, player respawn teleport,
 * -50% physical damage resistance, paired lightning invulnerability, Freak Cat rip-kill with
 * paired mortality, and Phantom Chicken immunity rules.
 */
public final class MagnetChickenGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "magnet_pair_tame_head_hud", timeoutTicks = 120)
    public void magnetPairSpawnsHalfSizeTamesWithIronMountsOnHeadPreservingHelmetAndTracksCrossDimension(
            GameTestHelper helper
    ) {
        ServerLevel overworld = helper.getLevel();
        MinecraftServer server = overworld.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "Expected Nether dimension");
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos owBase = helper.absolutePos(new BlockPos(8, 15, 8));
        BlockPos netherBase = new BlockPos(80, 64, 80);
        Map<ServerLevel, List<BlockPos>> placedByLevel = new HashMap<>();
        IsDeathTestHelper.setChunkForceBox(overworld, owBase, 1, true);
        IsDeathTestHelper.setChunkForceBox(nether, netherBase, 1, true);
        IsDeathTestHelper.buildSealedArena(overworld,
                placedByLevel.computeIfAbsent(overworld, k -> new ArrayList<>()),
                owBase, -7, 7, -1, 6, -7, 7, Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildSealedArena(nether,
                placedByLevel.computeIfAbsent(nether, k -> new ArrayList<>()),
                netherBase, -5, 5, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        Chicken primary = EntityType.CHICKEN.create(overworld);
        helper.assertTrue(primary != null, "Failed to create primary Chicken");
        primary.moveTo(owBase.getX() + 0.5, owBase.getY(), owBase.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(primary, overworld, ModuleRegistry.get(MagnetChickenModule.ID));

        BotHandle botA = IsDeathTestHelper.spawnBot(overworld, "magnet_player_a",
                new Vec3(owBase.getX() - 2.0, owBase.getY(), owBase.getZ() + 0.5), GameType.SURVIVAL, true);
        BotHandle botB = IsDeathTestHelper.spawnBot(overworld, "magnet_player_b",
                new Vec3(owBase.getX() + 2.5, owBase.getY(), owBase.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer playerA = botA.asServerPlayer();
        ServerPlayer playerB = botB.asServerPlayer();
        playerA.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));

        AABB arenaBox = new AABB(owBase).inflate(10.0);
        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(overworld.getEntitiesOfClass(Chicken.class, arenaBox));
            all.addAll(nether.getEntitiesOfClass(Chicken.class, new AABB(netherBase).inflate(10.0)));
            IsDeathTestHelper.cleanupAll(placedByLevel, prevDiff, all, server);
            IsDeathTestHelper.setChunkForceBox(overworld, owBase, 1, false);
            IsDeathTestHelper.setChunkForceBox(nether, netherBase, 1, false);
        };

        helper.runAtTickTime(5, () -> {
            List<Chicken> pair = overworld.getEntitiesOfClass(Chicken.class, arenaBox,
                    MagnetChickenModule::isMagnetChicken);
            IsDeathTestHelper.assertTrueWithCleanup(helper, pair.size() == 2,
                    "Expected Red + Blue pair of 2 Magnet Chickens, got " + pair.size(), doCleanup);

            Chicken red = pair.stream().filter(c -> MagnetChickenModule.getPole(c) == MagnetPole.RED)
                    .findFirst().orElse(null);
            Chicken blue = pair.stream().filter(c -> MagnetChickenModule.getPole(c) == MagnetPole.BLUE)
                    .findFirst().orElse(null);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    red != null && blue != null
                            && MagnetChickenController.getPairId(red) != null
                            && MagnetChickenController.getPairId(red).equals(MagnetChickenController.getPairId(blue))
                            && Math.abs(red.getBbWidth() - 0.2f) < 0.02f
                            && Math.abs(red.getBbHeight() - 0.35f) < 0.02f
                            && Math.abs(red.getMaxHealth() - 20.0f) < 0.01f,
                    "Expected matching pairId, 0.5x hitbox (0.20x0.35), and 20 HP", doCleanup);

            // Seeds must NOT enter love mode; eggTime stays suppressed
            playerA.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT_SEEDS, 4));
            red.interact(playerA, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !red.isInLove() && !MagnetChickenModule.isTamed(red),
                    "Magnet Chicken must ignore seeds and never enter love mode", doCleanup);

            // Tame Red with 1 Iron Ingot by Player A, Blue with 1 Iron Ingot by Player B
            playerA.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 2));
            red.interact(playerA, InteractionHand.MAIN_HAND);
            playerB.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 1));
            blue.interact(playerB, InteractionHand.MAIN_HAND);

            // Heal wounded Red by +2 HP (+1 heart) with 1 Iron Ingot
            red.setHealth(14.0f);
            red.interact(playerA, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    MagnetChickenModule.isTamed(red)
                            && MagnetChickenModule.isTamed(blue)
                            && Math.abs(red.getHealth() - 16.0f) < 0.01f
                            && playerA.getMainHandItem().isEmpty(),
                    "Expected 1-ingot taming + 2 HP healing consuming 2 ingots total", doCleanup);

            // Mount Red onto Player A's head via Shift + Right-Click with empty hand (keeping Netherite Helmet!)
            playerA.setShiftKeyDown(true);
            red.interact(playerA, InteractionHand.MAIN_HAND);
            playerA.setShiftKeyDown(false);

            // Mount Blue onto Player B's head
            playerB.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            playerB.setShiftKeyDown(true);
            blue.interact(playerB, InteractionHand.MAIN_HAND);
            playerB.setShiftKeyDown(false);

            // Verify HUD in same dimension
            IsDeathNetworking.MagnetHudSyncPayload hudSame = MagnetHeadManager.computeHudPayload(playerA);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    MagnetHeadManager.hasHeadMagnet(playerA)
                            && MagnetHeadManager.hasHeadMagnet(playerB)
                            && playerA.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET)
                            && hudSame.active()
                            && hudSame.myPole() == MagnetPole.RED
                            && hudSame.sameDimension()
                            && Math.abs(hudSame.targetX() - playerB.getX()) < 1.5,
                    "Expected both on head with helmet intact and live same-dimension HUD tracking", doCleanup);

            // Move Player B to Nether -> with NO portal built, BOTH players get static mini-portal guidance!
            playerB.teleportTo(nether, netherBase.getX() + 0.5, netherBase.getY(), netherBase.getZ() + 0.5,
                    0.0f, 0.0f);
            IsDeathNetworking.MagnetHudSyncPayload hudOwNoPortal = MagnetHeadManager.computeHudPayload(playerA);
            IsDeathNetworking.MagnetHudSyncPayload hudNetherNoPortal = MagnetHeadManager.computeHudPayload(playerB);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    hudOwNoPortal.active()
                            && !hudOwNoPortal.sameDimension()
                            && hudOwNoPortal.targetDimensionKind() == MagnetChickenMath.DIM_NETHER
                            && !hudOwNoPortal.hasTargetPos()
                            && hudNetherNoPortal.active()
                            && !hudNetherNoPortal.sameDimension()
                            && hudNetherNoPortal.targetDimensionKind() == MagnetChickenMath.DIM_OVERWORLD
                            && !hudNetherNoPortal.hasTargetPos(),
                    "Expected cross-dimension HUD without portals to point statically at mini-portal", doCleanup);

            // Light a real Nether Portal in the Nether & Overworld so PoiManager indexes both
            BlockPos netherPortalPos = netherBase.offset(3, 1, 0);
            BlockPos owPortalPos = owBase.offset(4, 1, 0);
            nether.setBlock(netherPortalPos, Blocks.NETHER_PORTAL.defaultBlockState(), 3);
            overworld.setBlock(owPortalPos, Blocks.NETHER_PORTAL.defaultBlockState(), 3);
            placedByLevel.computeIfAbsent(nether, k -> new ArrayList<>()).add(netherPortalPos);
            placedByLevel.computeIfAbsent(overworld, k -> new ArrayList<>()).add(owPortalPos);
        });

        helper.runAtTickTime(18, () -> {
            BlockPos netherPortalPos = netherBase.offset(3, 1, 0);
            BlockPos owPortalPos = owBase.offset(4, 1, 0);

            // Now BOTH Player B (in Nether) and Player A (in Overworld) must point directly at their real portals!
            IsDeathNetworking.MagnetHudSyncPayload hudNetherPortal = MagnetHeadManager.computeHudPayload(playerB);
            IsDeathNetworking.MagnetHudSyncPayload hudOwPortal = MagnetHeadManager.computeHudPayload(playerA);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    hudNetherPortal.active()
                            && !hudNetherPortal.sameDimension()
                            && hudNetherPortal.targetDimensionKind() == MagnetChickenMath.DIM_OVERWORLD
                            && hudNetherPortal.hasTargetPos()
                            && Math.abs(hudNetherPortal.targetX() - (netherPortalPos.getX() + 0.5)) < 1.0
                            && Math.abs(hudNetherPortal.targetZ() - (netherPortalPos.getZ() + 0.5)) < 1.0
                            && hudOwPortal.active()
                            && !hudOwPortal.sameDimension()
                            && hudOwPortal.targetDimensionKind() == MagnetChickenMath.DIM_NETHER
                            && hudOwPortal.hasTargetPos()
                            && Math.abs(hudOwPortal.targetX() - (owPortalPos.getX() + 0.5)) < 1.0,
                    "Expected Nether & Overworld HUD arrows to lock onto nearest real Nether Portal", doCleanup);

            // Move Player A to the Nether too while Nether Portal is still active -> MUST point to partner, NOT portal!
            playerA.teleportTo(nether, netherBase.getX() - 3.5, netherBase.getY(), netherBase.getZ() + 0.5,
                    0.0f, 0.0f);
            IsDeathNetworking.MagnetHudSyncPayload hudBothInNether = MagnetHeadManager.computeHudPayload(playerA);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    hudBothInNether.active()
                            && hudBothInNether.sameDimension()
                            && hudBothInNether.hasTargetPos()
                            && Math.abs(hudBothInNether.targetX() - playerB.getX()) < 1.5,
                    "When BOTH chickens are in the Nether, arrow MUST point to partner and NOT the Nether Portal",
                    doCleanup);
            playerA.teleportTo(overworld, owBase.getX() - 2.0, owBase.getY(), owBase.getZ() + 0.5, 0.0f, 0.0f);

            // Break the Nether Portal -> instant O(1) live-block invalidation falls back to static mode!
            nether.setBlock(netherPortalPos, Blocks.AIR.defaultBlockState(), 3);
            IsDeathNetworking.MagnetHudSyncPayload hudAfterBreak = MagnetHeadManager.computeHudPayload(playerB);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    hudAfterBreak.active()
                            && !hudAfterBreak.sameDimension()
                            && !hudAfterBreak.hasTargetPos(),
                    "Breaking the portal must immediately fall back to static mini-portal pointer", doCleanup);

            // Dismount rejected when looking straight ahead (pitch = 0), succeeds when looking up (pitch = -70)!
            playerA.setShiftKeyDown(true);
            playerA.setXRot(0.0f);
            boolean dismountFlat = MagnetHeadManager.tryDismountFromHead(playerA);
            playerA.setXRot(-70.0f);
            boolean dismountUp = MagnetHeadManager.tryDismountFromHead(playerA);
            playerA.setShiftKeyDown(false);

            IsDeathNetworking.MagnetHudSyncPayload hudAfter = MagnetHeadManager.computeHudPayload(playerA);
            List<Chicken> afterDismount = overworld.getEntitiesOfClass(Chicken.class, arenaBox,
                    MagnetChickenModule::isMagnetChicken);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !dismountFlat && dismountUp
                            && !MagnetHeadManager.hasHeadMagnet(playerA)
                            && !hudAfter.active()
                            && afterDismount.size() == 1
                            && MagnetChickenModule.getPole(afterDismount.get(0)) == MagnetPole.RED,
                    "Expected look-up dismount to restore Red chicken and hide HUD arrow", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "magnet_resist_lightning_freak_death",
            timeoutTicks = 170)
    public void magnetPhysicalResistPairedLightningInvulnerabilityFreakCatRipKillsBothWithZeroLoot(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 7, -8, 8, Blocks.STONE.defaultBlockState());

        Chicken primary = EntityType.CHICKEN.create(level);
        helper.assertTrue(primary != null, "Failed to create Magnet Chicken");
        primary.moveTo(base.getX() - 3.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(primary, level, ModuleRegistry.get(MagnetChickenModule.ID));

        BotHandle holderBot = IsDeathTestHelper.spawnBot(level, "magnet_bolt_bot",
                new Vec3(base.getX() + 4.0, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer holder = holderBot.asServerPlayer();

        AABB arenaBox = new AABB(base).inflate(12.0);
        List<Entity> extraTracked = new ArrayList<>();
        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Chicken.class, arenaBox));
            all.addAll(extraTracked);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, arenaBox);
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        final Chicken[] redRef = new Chicken[1];
        final UUID[] pairIdRef = new UUID[1];

        helper.runAtTickTime(5, () -> {
            List<Chicken> pair = level.getEntitiesOfClass(Chicken.class, arenaBox,
                    MagnetChickenModule::isMagnetChicken);
            IsDeathTestHelper.assertTrueWithCleanup(helper, pair.size() == 2,
                    "Expected 2 Magnet Chickens in pair", doCleanup);
            Chicken red = pair.stream().filter(c -> MagnetChickenModule.getPole(c) == MagnetPole.RED)
                    .findFirst().orElseThrow();
            Chicken blue = pair.stream().filter(c -> MagnetChickenModule.getPole(c) == MagnetPole.BLUE)
                    .findFirst().orElseThrow();
            redRef[0] = red;
            pairIdRef[0] = MagnetChickenController.getPairId(red);

            // 1. Test absolute fall-damage immunity + -50% physical damage vs 100% magic damage BEFORE lightning
            red.invulnerableTime = 0;
            red.causeFallDamage(40.0f, 1.0f, level.damageSources().fall());
            red.hurt(level.damageSources().fall(), 20.0f);
            float hpAfterFall = red.getHealth(); // Always immune to fall damage -> still 20.0
            red.invulnerableTime = 0;
            red.hurt(level.damageSources().playerAttack(holder), 6.0f);
            float hpAfterPhysical = red.getHealth(); // 20 - (6 * 0.5) = 17.0
            red.invulnerableTime = 0;
            red.hurt(level.damageSources().magic(), 4.0f);
            float hpAfterMagic = red.getHealth(); // 17 - 4 = 13.0
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(hpAfterFall - 20.0f) < 0.05f
                            && Math.abs(hpAfterPhysical - 17.0f) < 0.05f
                            && Math.abs(hpAfterMagic - 13.0f) < 0.05f,
                    "Expected fall immunity (20), -50% physical (20->17), and 100% magic (17->13), got "
                            + hpAfterFall + " / " + hpAfterPhysical + " -> " + hpAfterMagic, doCleanup);

            // 2. Put Blue onto Holder's head, then strike Holder with Lightning -> BOTH Red & Blue charge!
            holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 1));
            blue.interact(holder, InteractionHand.MAIN_HAND);
            holder.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            holder.setShiftKeyDown(true);
            blue.interact(holder, InteractionHand.MAIN_HAND);
            holder.setShiftKeyDown(false);

            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
            helper.assertTrue(bolt != null, "Failed to create lightning");
            holder.thunderHit(level, bolt);

            // 3. Charged Red must be 100% invulnerable to sword, lava, fire, magic, explosion!
            red.invulnerableTime = 0;
            float hpBeforeInvuln = red.getHealth();
            red.hurt(level.damageSources().playerAttack(holder), 500.0f);
            red.hurt(level.damageSources().lava(), 50.0f);
            red.hurt(level.damageSources().magic(), 50.0f);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    MagnetChickenModule.isCharged(red)
                            && MagnetHeadManager.getHeadMagnet(holder) != null
                            && MagnetHeadManager.getHeadMagnet(holder).charged()
                            && red.isAlive()
                            && Math.abs(red.getHealth() - hpBeforeInvuln) < 0.01f,
                    "Lightning on head wearer must charge BOTH halves and make them invulnerable", doCleanup);

            // 4. Spawn Freak Cat beside charged Red -> Freak Cat MUST rip-kill charged Red AND kill Blue on head!
            holder.setGameMode(GameType.CREATIVE);
            red.setNoAi(true);
            Cat freak = EntityType.CAT.create(level);
            helper.assertTrue(freak != null, "Failed to create Freak Cat");
            freak.moveTo(red.getX() + 1.8, red.getY(), red.getZ(), 0.0f, 0.0f);
            MobModuleSpawnService.spawnWithExplicitModule(freak, level, ModuleRegistry.get(FreakCatModule.ID));
            extraTracked.add(freak);
        });

        helper.runAtTickTime(135, () -> {
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, arenaBox);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !redRef[0].isAlive()
                            && !MagnetHeadManager.hasHeadMagnet(holder)
                            && MagnetPairWorldState.get(level).isPairDead(pairIdRef[0])
                            && drops.isEmpty(),
                    "Expected Freak Cat to rip-kill charged Red, cascade paired death to head Blue, and drop 0 loot: "
                            + "redAlive=" + redRef[0].isAlive()
                            + " holderHasHead=" + MagnetHeadManager.hasHeadMagnet(holder)
                            + " pairDead=" + MagnetPairWorldState.get(level).isPairDead(pairIdRef[0])
                            + " drops=" + drops.size(), doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "magnet_phantom_immunity_and_respawn",
            timeoutTicks = 80)
    public void magnetPhantomRulesAndPlayerDeathPreservesHeadChickenForRespawn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 6, -8, 8, Blocks.STONE.defaultBlockState());

        // Pair 1: wild uncharged -> Phantom Chicken MUST convert it (preserving magnet visual module!)
        Chicken wildUncharged = EntityType.CHICKEN.create(level);
        // Pair 2: wild lightning-charged -> IMMUNE to Phantom Chicken!
        Chicken wildCharged = EntityType.CHICKEN.create(level);
        // Pair 3: tamed -> IMMUNE to Phantom Chicken!
        Chicken tamedChicken = EntityType.CHICKEN.create(level);
        helper.assertTrue(wildUncharged != null && wildCharged != null && tamedChicken != null, "Create failed");

        BotHandle ownerBot = IsDeathTestHelper.spawnBot(level, "magnet_ph_owner",
                new Vec3(base.getX() - 4.0, base.getY(), base.getZ()), GameType.SURVIVAL, true);
        ServerPlayer owner = ownerBot.asServerPlayer();

        MagnetChickenController.preConfigureMember(
                wildUncharged, UUID.randomUUID(), MagnetPole.RED, false, null, false);
        wildUncharged.moveTo(base.getX() - 2.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        wildUncharged.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(
                wildUncharged, level, ModuleRegistry.get(MagnetChickenModule.ID));

        MagnetChickenController.preConfigureMember(wildCharged, UUID.randomUUID(), MagnetPole.BLUE, false, null, true);
        wildCharged.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        wildCharged.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(
                wildCharged, level, ModuleRegistry.get(MagnetChickenModule.ID));

        MagnetChickenController.preConfigureMember(
                tamedChicken, UUID.randomUUID(), MagnetPole.RED, true, owner.getUUID(), false);
        tamedChicken.moveTo(base.getX() + 2.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        tamedChicken.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(
                tamedChicken, level, ModuleRegistry.get(MagnetChickenModule.ID));

        Chicken phantomChicken = EntityType.CHICKEN.create(level);
        helper.assertTrue(phantomChicken != null, "Failed to create Phantom Chicken");
        phantomChicken.moveTo(base.getX(), base.getY(), base.getZ(), 0.0f, 0.0f);
        phantomChicken.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(
                phantomChicken, level, ModuleRegistry.get(PhantomChickenModule.ID));

        AABB arenaBox = new AABB(base).inflate(12.0);
        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Chicken.class, arenaBox));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, arenaBox);
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.runAtTickTime(12, () -> {
            List<Chicken> phantomized = level.getEntitiesOfClass(Chicken.class, arenaBox,
                    PhantomChickenManager::isPhantom);
            Chicken replacedWild = phantomized.size() == 1 ? phantomized.get(0) : null;
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    wildUncharged.isRemoved()
                            && replacedWild != null
                            && ModuleRegistry.getVisualModule(replacedWild) instanceof MagnetChickenModule
                            && MagnetChickenModule.getPole(replacedWild) == MagnetPole.RED
                            && Math.abs(replacedWild.getBbWidth() - 0.2f) < 0.02f
                            && wildCharged.isAlive()
                            && !PhantomChickenManager.isPhantom(wildCharged)
                            && tamedChicken.isAlive()
                            && !PhantomChickenManager.isPhantom(tamedChicken),
                    "Wild uncharged Magnet must phantomize (keeping 0.5x Red Magnet visual), "
                            + "while charged & tamed stay immune",
                    doCleanup);

            // Mount tamedChicken on owner's head, simulate death & respawn -> chicken teleports alive!
            UUID tamedUuid = tamedChicken.getUUID();
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            owner.setShiftKeyDown(true);
            tamedChicken.interact(owner, InteractionHand.MAIN_HAND);
            owner.setShiftKeyDown(false);
            IsDeathTestHelper.assertTrueWithCleanup(helper, MagnetHeadManager.hasHeadMagnet(owner),
                    "Expected tamed chicken on owner head", doCleanup);

            MagnetHeadManager.onPlayerDeath(owner);
            MagnetHeadManager.onPlayerCopy(owner, owner, false);
            MagnetHeadManager.onPlayerAfterRespawn(owner, false);

            Entity respawnedChicken = level.getEntity(tamedUuid);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    respawnedChicken instanceof Chicken c
                            && c.isAlive()
                            && MagnetChickenModule.isTamed(c)
                            && c.distanceTo(owner) < 5.0,
                    "Expected head Magnet Chicken to survive player death and teleport alive to respawned owner",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }
}
