package io.github.volodimirroskosnij.isdeath.gametest.llama;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaStubModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.HashSet;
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
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Live Minecraft server GameTests for Llama modules ({@code minigun}, {@code surprise}, {@code llama.stub.1}):
 * regular-Llama-only eligibility (excluding Trader Llama and babies), relentless Minigun spinup &amp; rapid
 * spit barrage until provocateur death, i-frame shortening, Surprise full-chaos random potion impacts across
 * levels I-IV, stub pass-through, /isdeath spawn autocomplete &amp; spawning, and NBT persistence.
 */
public final class LlamaModuleGameTest {

    private static Llama spawnLlama(ServerLevel level, double x, double y, double z, @Nullable MobModule module) {
        Llama llama = EntityType.LLAMA.create(level);
        if (llama == null) {
            throw new IllegalStateException("Failed to create Llama");
        }
        llama.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(llama, level, module);
        return llama;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_eligibility_matrix", timeoutTicks = 80)
    public void llamaModulesSupportOnlyAdultRegularLlamaAndRejectTraderAndBabyLlamas(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama adultLlama = spawnLlama(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, null);
        Llama babyLlama = EntityType.LLAMA.create(level);
        TraderLlama traderLlama = EntityType.TRADER_LLAMA.create(level);
        if (babyLlama == null || traderLlama == null) {
            throw new IllegalStateException("Failed to create Baby/Trader Llama");
        }
        babyLlama.setBaby(true);
        babyLlama.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        traderLlama.moveTo(base.getX() - 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(babyLlama);
        level.addFreshEntity(traderLlama);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(adultLlama, babyLlama, traderLlama),
                server, new AABB(base).inflate(14.0));

        List<String> adultIds = ModuleRegistry.getSupportedModules(adultLlama).stream()
                .map(MobModule::getId).toList();
        List<MobModule> babySupported = ModuleRegistry.getSupportedModules(babyLlama);
        List<MobModule> traderSupported = ModuleRegistry.getSupportedModules(traderLlama);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                adultIds.equals(List.of(MinigunLlamaModule.ID, SurpriseLlamaModule.ID, LlamaStubModule.STUB_1_ID))
                        && babySupported.isEmpty()
                        && traderSupported.isEmpty(),
                "Expected [minigun, surprise, llama.stub.1] ONLY for adult LLAMA: adult=" + adultIds
                        + " baby=" + babySupported.size() + " trader=" + traderSupported.size(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_minigun_barrage_kill", timeoutTicks = 180)
    public void minigunLlamaSpinsUpFiresUltraRapidBarrageAndKillsProvocateurRelentlessly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 12, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Zombie provocateur = EntityType.ZOMBIE.create(level);
        if (provocateur == null) {
            throw new IllegalStateException("Failed to create provocateur Zombie");
        }
        provocateur.moveTo(base.getX() + 8.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        provocateur.setNoAi(true);
        provocateur.setHealth(12.0f);
        MobModuleSpawnService.spawnWithExplicitModule(provocateur, level, null);

        Runnable doCleanup = () -> {
            List<LlamaSpit> spits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(20.0));
            List<net.minecraft.world.entity.Entity> all = new ArrayList<>();
            all.add(minigun);
            all.add(provocateur);
            all.addAll(spits);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(20.0));
        };

        // Provoke Minigun Llama once -> must spin up, enter firing barrage, and shred provocateur to death!
        minigun.hurt(level.damageSources().mobAttack(provocateur), 1.0f);

        final int[] ticks = new int[1];
        final int[] postKillTicks = new int[1];
        final boolean[] sawSpinup = new boolean[1];
        final boolean[] sawFiring = new boolean[1];
        final int[] peakSpitsSeen = new int[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (MinigunLlamaModule.isSpinningUp(minigun)) {
                sawSpinup[0] = true;
            }
            if (MinigunLlamaModule.isFiring(minigun)) {
                sawFiring[0] = true;
            }
            int liveSpits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(16.0)).size();
            peakSpitsSeen[0] = Math.max(peakSpitsSeen[0], liveSpits);

            if (!provocateur.isAlive() && ++postKillTicks[0] >= 3) {
                // Once provocateur is dead, Minigun Llama must stand down cleanly
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        sawSpinup[0] && sawFiring[0] && peakSpitsSeen[0] >= 2
                                && !MinigunLlamaModule.isFiring(minigun)
                                && !MinigunLlamaModule.isSpinningUp(minigun)
                                && minigun.getTarget() == null,
                        "Expected spinup, firing, rapid multi-spit barrage, and clean stand-down after kill: spinup="
                                + sawSpinup[0] + " firing=" + sawFiring[0] + " peakSpits=" + peakSpitsSeen[0]
                                + " stillFiring=" + MinigunLlamaModule.isFiring(minigun)
                                + " target=" + minigun.getTarget(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 165) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Minigun Llama failed to kill provocateur in time: hp=" + provocateur.getHealth()
                                + " spinup=" + sawSpinup[0] + " firing=" + sawFiring[0]
                                + " target=" + minigun.getTarget(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_minigun_iframe_bypass", timeoutTicks = 80)
    public void minigunSpitShortensInvulnerabilityFramesAndDiscardsAfterOneHit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Zombie victim = EntityType.ZOMBIE.create(level);
        if (victim == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        victim.moveTo(base.getX() + 3.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        victim.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(victim, level, null);

        LlamaSpit spit = MinigunLlamaController.fireMinigunSpit(level, minigun, victim, 0);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(minigun, victim, spit), server, new AABB(base).inflate(14.0));

        // Simulate victim currently locked in vanilla 20-tick hurt invulnerability -> minigun spit MUST still hurt
        float beforeHp = victim.getHealth();
        victim.invulnerableTime = 20;
        boolean handled = MinigunLlamaController.handleSpitImpact(minigun, spit, victim);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                handled
                        && victim.getHealth() < beforeHp
                        && victim.invulnerableTime == MinigunLlamaController.POST_HIT_IFRAME_TICKS
                        && spit.isRemoved(),
                "Minigun spit must pierce vanilla i-frames, set 2-tick i-frames, and discard cleanly: hp="
                        + victim.getHealth() + "/" + beforeHp + " iframes=" + victim.invulnerableTime
                        + " removed=" + spit.isRemoved(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_surprise_chaos_potions", timeoutTicks = 80)
    public void surpriseLlamaSpitAppliesDiverseRandomPotionEffectsAndLevelsToVictims(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama surprise = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new SurpriseLlamaModule());
        BotHandle victimBot = IsDeathTestHelper.spawnBot(
                level, "SurpriseVictim", new Vec3(base.getX() + 3.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer victim = victimBot.asServerPlayer();

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(surprise), server, new AABB(base).inflate(14.0));

        Set<MobEffect> appliedEffects = new HashSet<>();
        Set<Integer> appliedLevels = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            victim.removeAllEffects();
            victim.setHealth(victim.getMaxHealth());
            LlamaSpit spit = SurpriseLlamaController.fireSurpriseSpit(level, surprise, victim);
            SurpriseLlamaController.handleSpitImpact(surprise, spit, victim);
            IsDeathTestHelper.assertTrueWithCleanup(helper, spit.isRemoved(),
                    "Surprise spit must discard after hitting victim", doCleanup);
            for (MobEffectInstance inst : victim.getActiveEffects()) {
                appliedEffects.add(inst.getEffect());
                appliedLevels.add(inst.getAmplifier());
            }
        }

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                appliedEffects.size() >= 6 && appliedLevels.size() >= 2,
                "Surprise Llama must inflict diverse random potion effects and levels: effects="
                        + appliedEffects.size() + " levels=" + appliedLevels,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_surprise_live_combat", timeoutTicks = 120)
    public void surpriseLlamaRetaliatesWithChargedSpitAndAppliesEffectInLiveCombat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 10, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama surprise = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new SurpriseLlamaModule());
        BotHandle victimBot = IsDeathTestHelper.spawnBot(
                level, "SurpriseCombatBot", new Vec3(base.getX() + 6.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, false);
        ServerPlayer provocateur = victimBot.asServerPlayer();
        provocateur.removeAllEffects();

        Runnable doCleanup = () -> {
            List<LlamaSpit> spits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(20.0));
            List<net.minecraft.world.entity.Entity> all = new ArrayList<>();
            all.add(surprise);
            all.addAll(spits);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(20.0));
        };

        // Provoke Surprise Llama -> must charge spit, fire, and hit provocateur with a random potion effect
        surprise.hurt(level.damageSources().playerAttack(provocateur), 1.0f);

        final int[] ticks = new int[1];
        final boolean[] sawCharge = new boolean[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (SurpriseLlamaModule.isChargingSpit(surprise)) {
                sawCharge[0] = true;
            }
            if (!provocateur.getActiveEffects().isEmpty()) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        sawCharge[0],
                        "Expected Surprise Llama to enter charge animation before firing potion spit",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 105) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Surprise Llama failed to hit provocateur with a random potion effect in time: sawCharge="
                                + sawCharge[0] + " target=" + surprise.getTarget(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_command_and_nbt", timeoutTicks = 80)
    public void isDeathCommandSpawnsAllLlamaModulesAndNbtReloadPreservesModuleAndVendetta(
            GameTestHelper helper
    ) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "LlamaCmdBot", new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer player = bot.asServerPlayer();

        Runnable doCleanup = () -> {
            List<Llama> llamas = level.getEntitiesOfClass(Llama.class, new AABB(base).inflate(20.0));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(llamas),
                    server, new AABB(base).inflate(20.0));
        };

        CommandSourceStack source = player.createCommandSourceStack();
        var dispatcher = server.getCommands().getDispatcher();

        // 1. Autocomplete must list minigun, surprise, llama.stub.1, none, random (no cross-mob modules)
        ParseResults<CommandSourceStack> parsed = dispatcher.parse("isdeath spawn minecraft:llama ", source);
        Suggestions suggestions = dispatcher.getCompletionSuggestions(parsed).join();
        Set<String> suggested = suggestions.getList().stream()
                .map(Suggestion::getText)
                .collect(Collectors.toSet());
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                suggested.contains(MinigunLlamaModule.ID)
                        && suggested.contains(SurpriseLlamaModule.ID)
                        && suggested.contains(LlamaStubModule.STUB_1_ID)
                        && suggested.contains("none")
                        && suggested.contains("random")
                        && !suggested.contains("tiny")
                        && !suggested.contains("mole"),
                "Llama command autocomplete must filter exclusively to Llama modules: " + suggested, doCleanup);

        // 2. Spawn minigun, surprise, stub via command and reject invalid cross-mob module
        int r1 = dispatcher.execute("isdeath spawn minecraft:llama minigun", source);
        int r2 = dispatcher.execute("isdeath spawn minecraft:llama surprise", source);
        int r3 = dispatcher.execute("isdeath spawn minecraft:llama llama.stub.1", source);
        int rBad = dispatcher.execute("isdeath spawn minecraft:llama pufik", source);

        List<Llama> llamas = level.getEntitiesOfClass(Llama.class, new AABB(base).inflate(15.0));
        Llama spawnedMinigun = llamas.stream().filter(MinigunLlamaModule::isMinigunLlama).findFirst().orElse(null);
        Llama spawnedSurprise = llamas.stream().filter(SurpriseLlamaModule::isSurpriseLlama).findFirst().orElse(null);
        Llama spawnedStub = llamas.stream()
                .filter(l -> l instanceof IsDeathMobData d && LlamaStubModule.STUB_1_ID.equals(d.isdeath$getModuleId()))
                .findFirst().orElse(null);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                r1 == 1 && r2 == 1 && r3 == 1 && rBad == 0
                        && spawnedMinigun != null && spawnedSurprise != null && spawnedStub != null,
                "Expected minigun, surprise, and stub llamas from /isdeath spawn", doCleanup);

        // 3. Verify NBT save/load preserves minigun + vendettaUuid AND surprise module cleanly
        ((IsDeathMobData) spawnedMinigun).isdeath$getModuleState().putUUID("vendettaUuid", player.getUUID());
        CompoundTag minTag = new CompoundTag();
        spawnedMinigun.saveWithoutId(minTag);
        CompoundTag surTag = new CompoundTag();
        spawnedSurprise.saveWithoutId(surTag);

        spawnedMinigun.discard();
        spawnedSurprise.discard();

        Llama reloadedMin = EntityType.LLAMA.create(level);
        Llama reloadedSur = EntityType.LLAMA.create(level);
        if (reloadedMin == null || reloadedSur == null) {
            throw new IllegalStateException("Failed to create reloaded Llamas");
        }
        reloadedMin.load(minTag);
        reloadedSur.load(surTag);
        level.addFreshEntity(reloadedMin);
        level.addFreshEntity(reloadedSur);
        MobModuleSpawnService.onEntityLoad(reloadedMin, level);
        MobModuleSpawnService.onEntityLoad(reloadedSur, level);

        CompoundTag reloadedMinState = ((IsDeathMobData) reloadedMin).isdeath$getModuleState();
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                MinigunLlamaModule.isMinigunLlama(reloadedMin)
                        && reloadedMinState.hasUUID("vendettaUuid")
                        && player.getUUID().equals(reloadedMinState.getUUID("vendettaUuid"))
                        && SurpriseLlamaModule.isSurpriseLlama(reloadedSur),
                "Reloaded Minigun & Surprise llamas must restore module IDs and vendetta state", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_block_riding", timeoutTicks = 80)
    public void minigunAndSurpriseLlamasBlockRidingWhileStubRemainsRideable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 7, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() - 2.0, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Llama surprise = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new SurpriseLlamaModule());
        Llama stub = spawnLlama(
                level, base.getX() + 3.0, base.getY(), base.getZ() + 0.5,
                new LlamaStubModule(LlamaStubModule.STUB_1_ID));

        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "LlamaRideBot", new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 2.5),
                GameType.SURVIVAL, true);
        ServerPlayer player = bot.asServerPlayer();

        Runnable doCleanup = () -> {
            player.stopRiding();
            IsDeathTestHelper.cleanup(
                    level, placed, prevDiff, List.of(minigun, surprise, stub), server, new AABB(base).inflate(16.0));
        };

        minigun.interact(player, InteractionHand.MAIN_HAND);
        boolean rodeMinigunByInteract = player.isPassenger();
        boolean rodeMinigunDirect = player.startRiding(minigun, false);

        surprise.interact(player, InteractionHand.MAIN_HAND);
        boolean rodeSurpriseByInteract = player.isPassenger();
        boolean rodeSurpriseDirect = player.startRiding(surprise, false);

        boolean rodeStubDirect = player.startRiding(stub, false);
        player.stopRiding();

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !rodeMinigunByInteract && !rodeMinigunDirect
                        && !rodeSurpriseByInteract && !rodeSurpriseDirect
                        && rodeStubDirect,
                "Minigun and Surprise llamas must reject riding while stub llama remains rideable: min="
                        + rodeMinigunByInteract + "/" + rodeMinigunDirect
                        + " sur=" + rodeSurpriseByInteract + "/" + rodeSurpriseDirect
                        + " stub=" + rodeStubDirect,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_minigun_tank_resist", timeoutTicks = 80)
    public void minigunLlamaHas50HeartsAndPassiveResistanceIIWithoutPotionEffect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Zombie attacker = EntityType.ZOMBIE.create(level);
        if (attacker == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        attacker.moveTo(base.getX() + 3.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        attacker.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(attacker, level, null);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(minigun, attacker), server, new AABB(base).inflate(14.0));

        float initialMax = minigun.getMaxHealth();
        float initialHp = minigun.getHealth();
        minigun.hurt(level.damageSources().mobAttack(attacker), 10.0f);
        float hpAfterHit = minigun.getHealth();
        boolean noPotionEffects = minigun.getActiveEffects().isEmpty();

        // /kill (genericKill) must still bypass passive resistance cleanly
        minigun.hurt(level.damageSources().genericKill(), 1000.0f);
        boolean diedToGenericKill = !minigun.isAlive();

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(initialMax - 100.0f) < 1e-4f
                        && Math.abs(initialHp - 100.0f) < 1e-4f
                        && Math.abs(hpAfterHit - 94.0f) < 0.05f
                        && noPotionEffects
                        && diedToGenericKill,
                "Expected 100 HP (50 hearts), exact -40% Resistance II (10->6 dmg, hp=94), zero potion effects, "
                        + "and /kill bypass: max=" + initialMax + " hpAfter=" + hpAfterHit
                        + " noEffects=" + noPotionEffects + " killed=" + diedToGenericKill,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_minigun_100shot_exhaustion", timeoutTicks = 80)
    public void minigunLlamaCollapsesExhaustedFor10SecondsAfter100ShotsAndPersistsInNbt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        CompoundTag state = ((IsDeathMobData) minigun).isdeath$getModuleState();

        List<net.minecraft.world.entity.Entity> tracked = new ArrayList<>();
        tracked.add(minigun);
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, tracked, server, new AABB(base).inflate(14.0));

        // Shots 1..99 must NOT trigger exhaustion
        for (int i = 0; i < 99; i++) {
            boolean exhausted = MinigunLlamaController.recordShotAndCheckExhaustion(level, minigun, state);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !exhausted && !MinigunLlamaModule.isExhausted(minigun),
                    "Unexpected early exhaustion at shot " + (i + 1), doCleanup);
        }
        // Shot 100 MUST trigger 200-tick (10s) collapsed exhaustion and reset shot counter to 0
        boolean triggeredAt100 = MinigunLlamaController.recordShotAndCheckExhaustion(level, minigun, state);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                triggeredAt100
                        && MinigunLlamaModule.isExhausted(minigun)
                        && MinigunLlamaController.getShotsFired(state) == 0
                        && MinigunLlamaController.getExhaustedTicks(state) == 200,
                "100th shot must trigger 200-tick collapsed exhaustion", doCleanup);

        // NBT save/load mid-exhaustion preserves exhausted state
        CompoundTag saved = new CompoundTag();
        minigun.saveWithoutId(saved);
        minigun.discard();

        Llama reloaded = EntityType.LLAMA.create(level);
        if (reloaded == null) {
            throw new IllegalStateException("Failed to create reloaded Minigun Llama");
        }
        reloaded.load(saved);
        level.addFreshEntity(reloaded);
        MobModuleSpawnService.onEntityLoad(reloaded, level);
        tracked.add(reloaded);

        CompoundTag reloadedState = ((IsDeathMobData) reloaded).isdeath$getModuleState();
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                MinigunLlamaModule.isExhausted(reloaded)
                        && MinigunLlamaController.getExhaustedTicks(reloadedState) == 200,
                "Reloaded Minigun Llama must remain exhausted with 200 ticks", doCleanup);

        // Simulate 200 ticks of recovery -> stands back up cleanly!
        for (int t = 0; t < 200; t++) {
            MinigunLlamaController.tick(reloaded, reloadedState);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !MinigunLlamaModule.isExhausted(reloaded)
                        && MinigunLlamaController.getExhaustedTicks(reloadedState) == 0,
                "Minigun Llama must recover cleanly after 200 exhaustion ticks", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_minigun_gear_shred", timeoutTicks = 100)
    public void minigunSpitShredsRaisedShieldAndWornArmorWithoutDamagingHeldWeapon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        BotHandle victimBot = IsDeathTestHelper.spawnBot(
                level, "MinigunGearBot", new Vec3(base.getX() + 3.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, false);
        ServerPlayer player = victimBot.asServerPlayer();

        Runnable doCleanup = () -> {
            List<LlamaSpit> spits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(16.0));
            List<net.minecraft.world.entity.Entity> all = new ArrayList<>();
            all.add(minigun);
            all.addAll(spits);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
        };

        // Equip iron armor + diamond sword in main hand + shield in offhand
        ItemStack helmet = new ItemStack(Items.IRON_HELMET);
        ItemStack chest = new ItemStack(Items.IRON_CHESTPLATE);
        ItemStack legs = new ItemStack(Items.IRON_LEGGINGS);
        ItemStack boots = new ItemStack(Items.IRON_BOOTS);
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        ItemStack shield = new ItemStack(Items.SHIELD);
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        player.setItemSlot(EquipmentSlot.CHEST, chest);
        player.setItemSlot(EquipmentSlot.LEGS, legs);
        player.setItemSlot(EquipmentSlot.FEET, boots);
        player.setItemSlot(EquipmentSlot.MAINHAND, sword);
        player.setItemSlot(EquipmentSlot.OFFHAND, shield);

        // During 60-tick login spawnInvulnerableTime, unblocked spit must NOT damage armor when hurt() fails
        LlamaSpit protectedSpit = MinigunLlamaController.fireMinigunSpit(level, minigun, player, 0);
        MinigunLlamaController.handleSpitImpact(minigun, protectedSpit, player);
        boolean armorSafeDuringSpawnProtection = helmet.getDamageValue() == 0
                && chest.getDamageValue() == 0
                && legs.getDamageValue() == 0
                && boots.getDamageValue() == 0;

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] < 65) {
                return;
            }
            // Past ServerPlayer's 60-tick login spawnInvulnerableTime: face Minigun Llama (-X -> yaw +90 deg)
            player.setPos(base.getX() + 3.5, base.getY(), base.getZ() + 0.5);
            player.setYRot(90.0f);
            player.setYHeadRot(90.0f);
            player.startUsingItem(InteractionHand.OFF_HAND);
            for (int i = 0; i < 6; i++) {
                player.doTick();
            }
            boolean blocking = player.isBlocking();

            // Hit #1 while blocking -> shield MUST lose durability (vanilla ignores dmg < 3.0!), HP untouched
            float hpBeforeBlock = player.getHealth();
            LlamaSpit blockedSpit = MinigunLlamaController.fireMinigunSpit(level, minigun, player, 1);
            blockedSpit.setPos(base.getX() + 2.0, base.getY() + 1.0, base.getZ() + 0.5);
            MinigunLlamaController.handleSpitImpact(minigun, blockedSpit, player);
            int shieldDmgAfterBlock = shield.getDamageValue();
            float hpAfterBlock = player.getHealth();

            // Drop shield -> Hit #2 hits body -> HP drops, ALL 4 armor pieces lose durability, held sword untouched
            player.stopUsingItem();
            LlamaSpit bodySpit = MinigunLlamaController.fireMinigunSpit(level, minigun, player, 2);
            MinigunLlamaController.handleSpitImpact(minigun, bodySpit, player);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    armorSafeDuringSpawnProtection
                            && blocking
                            && shieldDmgAfterBlock >= MinigunLlamaController.SHIELD_DURABILITY_DAMAGE
                            && Math.abs(hpAfterBlock - hpBeforeBlock) < 1e-4f
                            && player.getHealth() < hpAfterBlock
                            && helmet.getDamageValue() >= MinigunLlamaController.ARMOR_EXTRA_DURABILITY_DAMAGE
                            && chest.getDamageValue() >= MinigunLlamaController.ARMOR_EXTRA_DURABILITY_DAMAGE
                            && legs.getDamageValue() >= MinigunLlamaController.ARMOR_EXTRA_DURABILITY_DAMAGE
                            && boots.getDamageValue() >= MinigunLlamaController.ARMOR_EXTRA_DURABILITY_DAMAGE
                            && sword.getDamageValue() == 0,
                    "Expected raised shield & all 4 armor slots shredded without touching held weapon: spawnSafe="
                            + armorSafeDuringSpawnProtection + " blocking=" + blocking
                            + " hp=" + player.getHealth() + "/" + hpAfterBlock + " shieldDmg=" + shieldDmgAfterBlock
                            + " armor=[" + helmet.getDamageValue() + "," + chest.getDamageValue() + ","
                            + legs.getDamageValue() + "," + boots.getDamageValue() + "]"
                            + " swordDmg=" + sword.getDamageValue(),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_surprise_flask_selfbuff", timeoutTicks = 80)
    public void surpriseLlamaDrops4SideFlasksOnlyInCombatSelfBuffsOnlyAndRestocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama surprise = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new SurpriseLlamaModule());
        BotHandle nearbyBot = IsDeathTestHelper.spawnBot(
                level, "FlaskWatcherBot", new Vec3(base.getX() + 2.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, false);
        ServerPlayer nearbyPlayer = nearbyBot.asServerPlayer();
        nearbyPlayer.removeAllEffects();

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(surprise), server, new AABB(base).inflate(14.0));

        CompoundTag state = ((IsDeathMobData) surprise).isdeath$getModuleState();
        surprise.setOnGround(true);
        surprise.setDeltaMovement(Vec3.ZERO);
        surprise.getNavigation().stop();

        // 1. Out of combat with cooldown=0 -> MUST NOT drop any flask!
        state.putInt("flaskCooldown", 0);
        for (int t = 0; t < 15; t++) {
            SurpriseLlamaController.tick(surprise, state);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                SurpriseLlamaModule.getFlasksRemaining(surprise) == 4
                        && !SurpriseLlamaModule.isDroppingFlask(surprise)
                        && surprise.getActiveEffects().isEmpty(),
                "Surprise Llama must NEVER drop flasks outside combat", doCleanup);

        // 2. Enter combat (provoked) -> standing still drops all 4 flasks sequentially 4 -> 3 -> 2 -> 1 -> 0!
        surprise.hurt(level.damageSources().playerAttack(nearbyPlayer), 1.0f);
        for (int expectedIdx = 0; expectedIdx < 4; expectedIdx++) {
            int expectedBefore = 4 - expectedIdx;
            surprise.removeAllEffects();
            nearbyPlayer.removeAllEffects();
            state.putInt("flaskCooldown", 0);
            surprise.setOnGround(true);
            surprise.setDeltaMovement(Vec3.ZERO);
            surprise.getNavigation().stop();

            // Tick 1 starts the falling animation for flask #expectedIdx
            SurpriseLlamaController.tick(surprise, state);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    SurpriseLlamaModule.isDroppingFlask(surprise)
                            && SurpriseLlamaModule.getFlasksRemaining(surprise) == expectedBefore
                            && SurpriseLlamaModule.getDroppingFlaskIndex(surprise) == expectedIdx,
                    "Expected flask " + expectedIdx + " dropping animation to start cleanly", doCleanup);

            // Finish the 10-tick fall -> shatters, hides flask on model, buffs ONLY the llama (NOT nearby player!)
            for (int f = 0; f < SurpriseLlamaController.FLASK_FALL_DURATION_TICKS; f++) {
                SurpriseLlamaController.tick(surprise, state);
            }
            boolean llamaGotBeneficial = !surprise.getActiveEffects().isEmpty()
                    && surprise.getActiveEffects().stream().allMatch(inst -> inst.getEffect().isBeneficial());
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !SurpriseLlamaModule.isDroppingFlask(surprise)
                            && SurpriseLlamaModule.getFlasksRemaining(surprise) == expectedBefore - 1
                            && llamaGotBeneficial
                            && nearbyPlayer.getActiveEffects().isEmpty(),
                    "Flask " + expectedIdx + " shatter must decrement count to " + (expectedBefore - 1)
                            + ", buff ONLY llama with beneficial potion, and leave nearby player untouched",
                    doCleanup);
        }

        // 3. All 4 used (0 remaining) -> wait out restock delay -> all 4 flasks reappear on model!
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                SurpriseLlamaModule.getFlasksRemaining(surprise) == 0,
                "Expected 0 flasks remaining after 4th shatter", doCleanup);
        for (int t = 0; t < SurpriseLlamaController.FLASK_REFILL_DELAY_TICKS; t++) {
            SurpriseLlamaController.tick(surprise, state);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                SurpriseLlamaModule.getFlasksRemaining(surprise) == 4
                        && !SurpriseLlamaModule.isDroppingFlask(surprise),
                "All 4 flasks must reappear on model after restock delay", doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
