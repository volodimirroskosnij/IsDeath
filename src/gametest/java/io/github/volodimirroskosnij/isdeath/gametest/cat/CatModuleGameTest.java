package io.github.volodimirroskosnij.isdeath.gametest.cat;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.CatStubModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatMath;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.commands.CommandSourceStack;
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
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live Minecraft server GameTests covering the adult Cat {@code freak_cat} module and its 2 stubs:
 * adult-only registration &amp; commands, peaceful untameable/unbreedable/fleeing behavior,
 * full 1-scene execution cutscene on Creeper (silencing fuse, paw hoist, instant kill, cooldown),
 * 100% cutscene invulnerability &amp; anti-interruption, universal targeting (Warden, Iron Golem,
 * Cat, Survival Player) vs Creative/Spectator immunity, safe abort cleanup without softlock,
 * and NBT save/load persistence.
 */
public final class CatModuleGameTest {

    private static Cat spawnCat(ServerLevel level, double x, double y, double z, String moduleId, boolean baby) {
        Cat cat = EntityType.CAT.create(level);
        if (cat == null) {
            throw new IllegalStateException("Failed to create Cat");
        }
        cat.moveTo(x, y, z, 0.0f, 0.0f);
        cat.setBaby(baby);
        if (baby) {
            level.addFreshEntity(cat);
        } else {
            MobModule module = moduleId == null ? null : ModuleRegistry.get(moduleId);
            MobModuleSpawnService.spawnWithExplicitModule(cat, level, module);
        }
        return cat;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cat_registry_and_commands", timeoutTicks = 80)
    public void catModulesRegisterAdultOnlyAndCommandSpawnsFreakAndStubs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cat adult = spawnCat(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, null, false);
            Cat kitten = spawnCat(level, base.getX() + 2.5, base.getY(), base.getZ() + 0.5, null, true);
            Ocelot ocelot = EntityType.OCELOT.create(level);
            if (ocelot == null) {
                throw new IllegalStateException("Failed to create Ocelot");
            }
            ocelot.moveTo(base.getX() - 1.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(ocelot);

            BotHandle bot = IsDeathTestHelper.spawnBot(level, "cat_cmd_bot",
                    new Vec3(base.getX() + 5.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);
            ServerPlayer player = bot.asServerPlayer();
            player.setYRot(90.0f);
            player.setXRot(0.0f);

            Runnable doCleanup = () -> {
                List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Cat.class, new AABB(base).inflate(16.0)));
                all.add(ocelot);
                IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            List<String> adultIds = ModuleRegistry.getSupportedModules(adult).stream()
                    .map(MobModule::getId).toList();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    adultIds.equals(List.of(FreakCatModule.ID, CatStubModule.STUB_1_ID, CatStubModule.STUB_2_ID))
                            && ModuleRegistry.getSupportedModules(kitten).isEmpty()
                            && ModuleRegistry.getSupportedModules(ocelot).isEmpty(),
                    "Expected [freak_cat, cat.stub.1, cat.stub.2] strictly for adult vanilla Cat: " + adultIds,
                    doCleanup);

            CommandSourceStack source = player.createCommandSourceStack();
            ParseResults<CommandSourceStack> parsed = server.getCommands().getDispatcher()
                    .parse("isdeath spawn minecraft:cat ", source);
            Suggestions suggestions = server.getCommands().getDispatcher()
                    .getCompletionSuggestions(parsed).join();
            Set<String> texts = suggestions.getList().stream().map(Suggestion::getText).collect(Collectors.toSet());

            int rFreak = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:cat freak_cat");
            int rStub1 = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:cat cat.stub.1");
            int rStub2 = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:cat cat.stub.2");

            List<Cat> cats = level.getEntitiesOfClass(Cat.class, new AABB(base).inflate(14.0));
            Cat spawnedFreak = cats.stream().filter(FreakCatModule::isFreakCat).findFirst().orElse(null);
            boolean hasStub1 = cats.stream().anyMatch(c -> {
                MobModule m = ModuleRegistry.getActiveModule(c);
                return m != null && CatStubModule.STUB_1_ID.equals(m.getId());
            });
            boolean hasStub2 = cats.stream().anyMatch(c -> {
                MobModule m = ModuleRegistry.getActiveModule(c);
                return m != null && CatStubModule.STUB_2_ID.equals(m.getId());
            });

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    texts.containsAll(List.of(FreakCatModule.ID, CatStubModule.STUB_1_ID,
                            CatStubModule.STUB_2_ID, "none", "random"))
                            && rFreak == 1 && rStub1 == 1 && rStub2 == 1
                            && spawnedFreak != null
                            && Math.abs(spawnedFreak.getMaxHealth() - FreakCatMath.VANILLA_CAT_MAX_HEALTH) < 0.01f
                            && hasStub1 && hasStub2,
                    "Expected cat command suggestions and spawns: texts=" + texts
                            + " freak=" + (spawnedFreak != null) + " stub1=" + hasStub1 + " stub2=" + hasStub2,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cat_peaceful_and_flee", timeoutTicks = 120)
    public void freakCatRejectsTamingBreedingLeashingAndFleesFromMidRangeMobs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 14, -1, 6, -8, 8, Blocks.STONE.defaultBlockState());

        Cat freak = spawnCat(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, FreakCatModule.ID, false);
        Pig threat = EntityType.PIG.create(level);
        if (threat == null) {
            throw new IllegalStateException("Failed to create Pig");
        }
        threat.moveTo(base.getX() - 4.8, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        threat.setNoAi(true);
        level.addFreshEntity(threat);

        BotHandle bot = IsDeathTestHelper.spawnBot(level, "cat_tame_bot",
                new Vec3(base.getX() + 8.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);
        ServerPlayer player = bot.asServerPlayer();

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(freak, threat), server,
                    new AABB(base).inflate(20.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        // Test untameable, unbreedable, unleashable, peaceful target blocking
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COD, 8));
        InteractionResult codRes = freak.interact(player, InteractionHand.MAIN_HAND);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SALMON, 8));
        InteractionResult salmonRes = freak.interact(player, InteractionHand.MAIN_HAND);
        freak.setTarget(threat);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !freak.isTame() && !freak.isInLove() && !freak.canBeLeashed(player)
                        && freak.getTarget() == null
                        && codRes == InteractionResult.PASS && salmonRes == InteractionResult.PASS,
                "Freak Cat must reject taming, breeding, leashing, and hostile targeting: tame=" + freak.isTame()
                        + " love=" + freak.isInLove() + " leash=" + freak.canBeLeashed(player)
                        + " target=" + freak.getTarget() + " cod=" + codRes + " salmon=" + salmonRes,
                doCleanup);

        double startDist = freak.distanceTo(threat);
        helper.runAfterDelay(55, () -> {
            double endDist = freak.distanceTo(threat);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !FreakCatModule.isInCutscene(freak)
                            && threat.isAlive()
                            && endDist > startDist + 1.5,
                    "Expected Freak Cat to flee from mid-range Pig (4.8b) without triggering cutscene: startDist="
                            + startDist + " endDist=" + endDist + " phase=" + FreakCatModule.getSyncedPhase(freak),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cat_creeper_one_scene", timeoutTicks = 220)
    public void freakCatExecutesFullOneSceneCutsceneOnCreeperSilencesFuseKillsAndEnforcesCooldown(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 6, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        Cat freak = spawnCat(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, FreakCatModule.ID, false);
        Creeper creeper = EntityType.CREEPER.create(level);
        if (creeper == null) {
            throw new IllegalStateException("Failed to create Creeper");
        }
        creeper.moveTo(base.getX() + 2.9, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(creeper, level, null);

        List<Entity> tracked = new ArrayList<>(List.of(freak, creeper));
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        Vec3 catInitialPos = freak.position();
        Vec3 creeperInitialPos = creeper.position();

        // Tick 8: RISING — Freak Cat grows tall at its starting spot while Creeper stays frozen on ground
        helper.runAfterDelay(8, () -> {
            FreakCatPhase phase = FreakCatModule.getSyncedPhase(freak);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phase == FreakCatPhase.RISING
                            && FreakCatVictimTracker.isVictimGrabbed(creeper)
                            && FreakCatModule.getSyncedVictimId(freak) == creeper.getId()
                            && creeper.getSwellDir() <= 0
                            && freak.getBbHeight() > 1.5f
                            && Math.abs(creeper.getY() - creeperInitialPos.y) < 0.15,
                    "Expected RISING phase with tall hitbox and Creeper still on ground: phase=" + phase
                            + " grabbed=" + FreakCatVictimTracker.isVictimGrabbed(creeper)
                            + " height=" + freak.getBbHeight() + " creeperY=" + creeper.getY(),
                    doCleanup);
        });

        // Tick 36: APPROACHING — Freak Cat has run forward closer to the Creeper and starts hoisting it
        helper.runAfterDelay(36, () -> {
            FreakCatPhase phase = FreakCatModule.getSyncedPhase(freak);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phase == FreakCatPhase.APPROACHING
                            && creeper.isAlive()
                            && freak.position().distanceTo(catInitialPos) > 0.5,
                    "Expected APPROACHING phase with cat sprinting up to Creeper: phase=" + phase
                            + " moved=" + freak.position().distanceTo(catInitialPos),
                    doCleanup);
        });

        // Tick 55: FLIPPING — Creeper hoisted to paw height and turning sideways
        helper.runAfterDelay(55, () -> {
            FreakCatPhase phase = FreakCatModule.getSyncedPhase(freak);
            double liftDelta = creeper.getY() - freak.getY();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phase == FreakCatPhase.FLIPPING
                            && creeper.isAlive()
                            && liftDelta >= FreakCatMath.GRAB_PAWS_HEIGHT - 0.15,
                    "Expected FLIPPING phase with Creeper held at paw height: phase=" + phase
                            + " liftDelta=" + liftDelta,
                    doCleanup);
        });

        // Tick 76: RIPPING — Tension & snap before kill
        helper.runAfterDelay(76, () -> {
            FreakCatPhase phase = FreakCatModule.getSyncedPhase(freak);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phase == FreakCatPhase.RIPPING && creeper.isAlive(),
                    "Expected RIPPING phase while stretching/splitting Creeper: phase=" + phase
                            + " alive=" + creeper.isAlive(),
                    doCleanup);
        });

        // Tick 104: RETURNING — Creeper dead and cat folding smoothly back to normal
        helper.runAfterDelay(104, () -> {
            FreakCatPhase phase = FreakCatModule.getSyncedPhase(freak);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !creeper.isAlive()
                            && !FreakCatVictimTracker.isVictimGrabbed(creeper)
                            && phase == FreakCatPhase.RETURNING,
                    "Expected Creeper dead and cat in RETURNING: alive=" + creeper.isAlive()
                            + " phase=" + phase,
                    doCleanup);
        });

        // Tick 126: DISGUISED — Back to vanilla cat hitbox AND 60-tick cooldown active against a fresh Pig
        helper.runAfterDelay(126, () -> {
            FreakCatPhase phase = FreakCatModule.getSyncedPhase(freak);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phase == FreakCatPhase.DISGUISED && freak.getBbHeight() < 1.0f,
                    "Expected DISGUISED phase with vanilla hitbox restored: phase=" + phase
                            + " height=" + freak.getBbHeight(),
                    doCleanup);

            Pig secondPig = EntityType.PIG.create(level);
            if (secondPig == null) {
                throw new IllegalStateException("Failed to create cooldown test Pig");
            }
            secondPig.moveTo(freak.getX() + 1.2, freak.getY(), freak.getZ(), 0.0f, 0.0f);
            secondPig.setNoAi(true);
            level.addFreshEntity(secondPig);
            tracked.add(secondPig);

            helper.runAfterDelay(8, () -> {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        !FreakCatModule.isInCutscene(freak) && secondPig.isAlive(),
                        "Expected 60-tick post-scene cooldown to prevent immediate second grab: phase="
                                + FreakCatModule.getSyncedPhase(freak),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            });
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cat_cutscene_invulnerability", timeoutTicks = 200)
    public void freakCatIsFullyInvulnerableAndUninterruptibleThroughoutCutscene(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        Cat freak = spawnCat(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, FreakCatModule.ID, false);
        Pig victim = EntityType.PIG.create(level);
        if (victim == null) {
            throw new IllegalStateException("Failed to create Pig");
        }
        victim.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(victim);

        List<Entity> tracked = new ArrayList<>(List.of(freak, victim));
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server,
                    new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.runAfterDelay(6, () -> {
            Boat boat = new Boat(level, freak.getX(), freak.getY(), freak.getZ() + 1.0);
            level.addFreshEntity(boat);
            tracked.add(boat);

            Vec3 anchorBefore = freak.position();
            boolean meleeHit = freak.hurt(level.damageSources().generic(), 100.0f);
            boolean fireHit = freak.hurt(level.damageSources().lava(), 100.0f);
            boolean explosionHit = freak.hurt(level.damageSources().explosion(null), 100.0f);
            freak.knockback(5.0, 1.0, 0.0);
            boolean boardedBoat = freak.startRiding(boat, true);
            boolean externalVictimHit = victim.hurt(level.damageSources().generic(), 50.0f);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    FreakCatModule.isInCutscene(freak)
                            && !meleeHit && !fireHit && !explosionHit
                            && !boardedBoat && !freak.isPassenger()
                            && !externalVictimHit
                            && Math.abs(freak.getHealth() - (float) FreakCatMath.VANILLA_CAT_MAX_HEALTH) < 0.01f
                            && freak.position().distanceTo(anchorBefore) < 0.05,
                    "Freak Cat and grabbed victim must be 100% immune & uninterruptible mid-cutscene: inScene="
                            + FreakCatModule.isInCutscene(freak) + " melee=" + meleeHit
                            + " fire=" + fireHit + " explosion=" + explosionHit
                            + " boat=" + boardedBoat + " passenger=" + freak.isPassenger()
                            + " victimHit=" + externalVictimHit + " hp=" + freak.getHealth()
                            + " moved=" + freak.position().distanceTo(anchorBefore),
                    doCleanup);
        });

        helper.runAfterDelay(126, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    freak.isAlive()
                            && !victim.isAlive()
                            && FreakCatModule.getSyncedPhase(freak) == FreakCatPhase.DISGUISED,
                    "Expected Freak Cat to survive unharmed and complete rip kill: catAlive=" + freak.isAlive()
                            + " victimAlive=" + victim.isAlive(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cat_universal_targets_and_creative", timeoutTicks = 200)
    public void freakCatInstantKillsWardenIronGolemAndSurvivalPlayerWhileIgnoringCreativeAndSpectator(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos baseA = helper.absolutePos(new BlockPos(4, 15, 4));
        BlockPos baseB = helper.absolutePos(new BlockPos(18, 15, 4));
        BlockPos baseC = helper.absolutePos(new BlockPos(32, 15, 4));
        BlockPos baseD = helper.absolutePos(new BlockPos(46, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        for (BlockPos b : List.of(baseA, baseB, baseC, baseD)) {
            IsDeathTestHelper.setChunkForceBox(level, b, 1, true);
            IsDeathTestHelper.buildSealedArena(level, placed, b, -4, 4, -1, 7, -4, 4, Blocks.STONE.defaultBlockState());
        }

        // Arena A: Creative & Spectator players must NEVER trigger Freak Cat
        Cat catCreative = spawnCat(level, baseA.getX() + 0.5, baseA.getY(), baseA.getZ() + 0.5, FreakCatModule.ID, false);
        BotHandle creativeBot = IsDeathTestHelper.spawnBot(level, "cat_crea_bot",
                new Vec3(baseA.getX() + 1.5, baseA.getY(), baseA.getZ() + 0.5), GameType.CREATIVE, true);
        BotHandle specBot = IsDeathTestHelper.spawnBot(level, "cat_spec_bot",
                new Vec3(baseA.getX() - 0.5, baseA.getY(), baseA.getZ() + 0.5), GameType.SPECTATOR, true);

        // Arena B: 500 HP Warden must be instant-killed
        Cat catWarden = spawnCat(level, baseB.getX() + 0.5, baseB.getY(), baseB.getZ() + 0.5, FreakCatModule.ID, false);
        Warden warden = EntityType.WARDEN.create(level);
        if (warden == null) {
            throw new IllegalStateException("Failed to create Warden");
        }
        warden.moveTo(baseB.getX() + 2.0, baseB.getY(), baseB.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(warden);

        // Arena C: Iron Golem (100 HP) must be instant-killed
        Cat catGolem = spawnCat(level, baseC.getX() + 0.5, baseC.getY(), baseC.getZ() + 0.5, FreakCatModule.ID, false);
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        if (golem == null) {
            throw new IllegalStateException("Failed to create IronGolem");
        }
        golem.moveTo(baseC.getX() + 2.0, baseC.getY(), baseC.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(golem);

        // Arena D: Survival Player holding a Totem of Undying must still be instant-killed
        Cat catPlayer = spawnCat(level, baseD.getX() + 0.5, baseD.getY(), baseD.getZ() + 0.5, FreakCatModule.ID, false);
        BotHandle survivalBot = IsDeathTestHelper.spawnBot(level, "cat_surv_bot",
                new Vec3(baseD.getX() + 2.0, baseD.getY(), baseD.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer initialSurvPlayer = survivalBot.asServerPlayer();
        initialSurvPlayer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));

        List<Entity> tracked = List.of(catCreative, catWarden, warden, catGolem, golem, catPlayer);
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server,
                    new AABB(baseA).minmax(new AABB(baseD)).inflate(12.0));
            for (BlockPos b : List.of(baseA, baseB, baseC, baseD)) {
                IsDeathTestHelper.setChunkForceBox(level, b, 1, false);
            }
        };

        helper.runAfterDelay(126, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !FreakCatModule.isInCutscene(catCreative)
                            && creativeBot.asServerPlayer().isAlive()
                            && specBot.asServerPlayer().isAlive()
                            && !warden.isAlive()
                            && !golem.isAlive()
                            && !initialSurvPlayer.isAlive(),
                    "Expected Creative/Spectator untouched and Warden, IronGolem, Survival Player all instant-killed: "
                            + "creaCutscene=" + FreakCatModule.isInCutscene(catCreative)
                            + " wardenAlive=" + warden.isAlive()
                            + " golemAlive=" + golem.isAlive()
                            + " survAlive=" + initialSurvPlayer.isAlive(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cat_abort_and_persistence", timeoutTicks = 150)
    public void freakCatAbortsSafelyOnMidSceneRemovalAndPersistsAcrossNbtReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos baseA = helper.absolutePos(new BlockPos(4, 15, 4));
        BlockPos baseB = helper.absolutePos(new BlockPos(18, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        for (BlockPos b : List.of(baseA, baseB)) {
            IsDeathTestHelper.setChunkForceBox(level, b, 1, true);
            IsDeathTestHelper.buildSealedArena(level, placed, b, -4, 4, -1, 7, -4, 4, Blocks.STONE.defaultBlockState());
        }

        // Case A: Victim discarded mid-cutscene -> Cat returns cleanly to DISGUISED (no softlock)
        Cat catA = spawnCat(level, baseA.getX() + 0.5, baseA.getY(), baseA.getZ() + 0.5, FreakCatModule.ID, false);
        Pig victimA = EntityType.PIG.create(level);
        if (victimA == null) {
            throw new IllegalStateException("Failed to create Pig A");
        }
        victimA.moveTo(baseA.getX() + 2.0, baseA.getY(), baseA.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(victimA);

        // Case B: Cat discarded mid-cutscene -> Victim AI/gravity restored cleanly
        Cat catB = spawnCat(level, baseB.getX() + 0.5, baseB.getY(), baseB.getZ() + 0.5, FreakCatModule.ID, false);
        Pig victimB = EntityType.PIG.create(level);
        if (victimB == null) {
            throw new IllegalStateException("Failed to create Pig B");
        }
        victimB.moveTo(baseB.getX() + 2.0, baseB.getY(), baseB.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(victimB);

        List<Entity> tracked = new ArrayList<>(List.of(catA, victimA, catB, victimB));
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, tracked, server,
                    new AABB(baseA).minmax(new AABB(baseB)).inflate(12.0));
            for (BlockPos b : List.of(baseA, baseB)) {
                IsDeathTestHelper.setChunkForceBox(level, b, 1, false);
            }
        };

        helper.runAfterDelay(6, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    FreakCatModule.isInCutscene(catA) && FreakCatModule.isInCutscene(catB)
                            && victimB.isNoAi() && victimB.isNoGravity(),
                    "Expected both arenas in active cutscene before abort test",
                    doCleanup);

            victimA.discard();
            catB.discard();

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !victimB.isNoAi() && !victimB.isNoGravity()
                            && !FreakCatVictimTracker.isVictimGrabbed(victimB),
                    "Expected victim B AI/gravity immediately restored when Freak Cat discarded",
                    doCleanup);
        });

        helper.runAfterDelay(36, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    FreakCatModule.getSyncedPhase(catA) == FreakCatPhase.DISGUISED
                            && !FreakCatModule.isInCutscene(catA),
                    "Expected Cat A to fold back cleanly to DISGUISED after victim disappeared: phase="
                            + FreakCatModule.getSyncedPhase(catA),
                    doCleanup);

            // NBT save/load roundtrip check
            CompoundTag nbt = new CompoundTag();
            catA.saveWithoutId(nbt);
            Cat reloaded = EntityType.CAT.create(level);
            if (reloaded == null) {
                throw new IllegalStateException("Failed to create reloaded Cat");
            }
            reloaded.load(nbt);
            reloaded.setPos(baseA.getX() - 1.5, baseA.getY(), baseA.getZ() + 0.5);
            level.addFreshEntity(reloaded);
            tracked.add(reloaded);

            // Stub vanilla parity check (can be leashed)
            Cat stub = spawnCat(level, baseB.getX() - 1.5, baseB.getY(), baseB.getZ() + 0.5,
                    CatStubModule.STUB_1_ID, false);
            tracked.add(stub);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    FreakCatModule.isFreakCat(reloaded)
                            && !FreakCatModule.isInCutscene(reloaded)
                            && Math.abs(reloaded.getMaxHealth() - FreakCatMath.VANILLA_CAT_MAX_HEALTH) < 0.01f
                            && ModuleRegistry.getActiveModule(stub) instanceof CatStubModule
                            && !stub.isTame(),
                    "Expected NBT reload to preserve freak_cat and cat.stub.1 to load cleanly",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }
}
