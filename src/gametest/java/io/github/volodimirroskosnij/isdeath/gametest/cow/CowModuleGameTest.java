package io.github.volodimirroskosnij.isdeath.gametest.cow;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.effect.TotemBlessingService;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cow.CowStubModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SacredCowTracker;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live Minecraft server GameTests covering the {@code sektant} Cow module:
 * adult-only registration, commands, Sacred Cow immortality &amp; 10-block Totem Blessing aura,
 * permanent sacrilege Totem ban (blocking even vanilla hand-held Totems across reloads),
 * Sacred Cow fleeing &amp; restrictions, Guardian Cow peaceful-vs-zealot 0.5-heart headbutt attack,
 * plain-cow conversion (0% Sacred), 0 loot drops, and NBT persistence of all 10 village skins.
 */
public final class CowModuleGameTest {

    private static Cow spawnPlainCow(ServerLevel level, double x, double y, double z, boolean baby) {
        Cow cow = EntityType.COW.create(level);
        if (cow == null) {
            throw new IllegalStateException("Failed to create Cow");
        }
        cow.moveTo(x, y, z, 0.0f, 0.0f);
        cow.setBaby(baby);
        if (baby) {
            level.addFreshEntity(cow);
        } else {
            MobModuleSpawnService.spawnWithExplicitModule(cow, level, null);
        }
        return cow;
    }

    private static Cow spawnRoleCow(ServerLevel level, double x, double y, double z, boolean sacred, int variant) {
        Cow cow = EntityType.COW.create(level);
        if (cow == null) {
            throw new IllegalStateException("Failed to create Cow");
        }
        cow.moveTo(x, y, z, 0.0f, 0.0f);
        SektantCowController.spawnWithExplicitRole(cow, level, sacred, variant);
        return cow;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_registry_and_commands", timeoutTicks = 80)
    public void cowModulesRegisterAdultOnlyAndCommandsSpawnSacredAndAllGuardianSkins(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow adult = spawnPlainCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, false);
            Cow baby = spawnPlainCow(level, base.getX() + 2.5, base.getY(), base.getZ() + 0.5, true);
            MushroomCow mooshroom = EntityType.MOOSHROOM.create(level);
            if (mooshroom == null) {
                throw new IllegalStateException("Failed to create Mooshroom");
            }
            mooshroom.moveTo(base.getX() - 1.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(mooshroom);

            BotHandle bot = IsDeathTestHelper.spawnBot(level, "cow_cmd_bot",
                    new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 2.5), GameType.SURVIVAL, true);

            Runnable doCleanup = () -> {
                List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Cow.class, new AABB(base).inflate(16.0)));
                all.add(mooshroom);
                IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            List<String> adultIds = ModuleRegistry.getSupportedModules(adult).stream()
                    .map(MobModule::getId).toList();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    adultIds.equals(List.of(SektantCowModule.ID, CowStubModule.STUB_1_ID, CowStubModule.STUB_2_ID))
                            && ModuleRegistry.getSupportedModules(baby).isEmpty()
                            && ModuleRegistry.getSupportedModules(mooshroom).isEmpty(),
                    "Expected [sektant, cow.stub.1, cow.stub.2] strictly for adult vanilla Cow: " + adultIds,
                    doCleanup);

            ServerPlayer player = bot.asServerPlayer();
            CommandSourceStack source = player.createCommandSourceStack();
            ParseResults<CommandSourceStack> parsed = server.getCommands().getDispatcher()
                    .parse("isdeath spawn minecraft:cow ", source);
            Suggestions suggestions = server.getCommands().getDispatcher()
                    .getCompletionSuggestions(parsed).join();
            Set<String> texts = suggestions.getList().stream().map(Suggestion::getText).collect(Collectors.toSet());

            int rSacred = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:cow sektant sacred");
            int rGuard7 = server.getCommands().performPrefixedCommand(
                    source, "isdeath spawn minecraft:cow sektant guardian 7");

            List<Cow> cows = level.getEntitiesOfClass(Cow.class, new AABB(base).inflate(12.0));
            boolean hasSacred = cows.stream().anyMatch(SektantCowModule::isSacredCow);
            boolean hasGuard7 = cows.stream()
                    .anyMatch(c -> SektantCowModule.isGuardianCow(c) && SektantCowModule.getGuardianVariant(c) == 7);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    texts.containsAll(List.of(SektantCowModule.ID, CowStubModule.STUB_1_ID,
                            CowStubModule.STUB_2_ID, "none", "random"))
                            && rSacred == 1 && rGuard7 == 1 && hasSacred && hasGuard7,
                    "Expected cow suggestions + explicit sacred & guardian 7 spawns: texts=" + texts
                            + " hasSacred=" + hasSacred + " hasGuard7=" + hasGuard7,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sacred_immortal_and_zero_loot", timeoutTicks = 80)
    public void sacredCowIsImmortalInCombatKeepsPermanentTotemAndDropsZeroLootOnKill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow sacred = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, true, 0);

            Runnable doCleanup = () -> {
                List<Entity> all = new ArrayList<>();
                all.add(sacred);
                all.addAll(level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(14.0)));
                IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            // Must start with permanent infinite Totem Blessing
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sacred.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                            && sacred.getEffect(IsDeathEffects.TOTEM_BLESSING).isInfiniteDuration(),
                    "Sacred Cow must always hold infinite TOTEM_BLESSING", doCleanup);

            // Fire & lava deal zero harm (required for serene lava-surface walking without Totem spam)
            sacred.invulnerableTime = 0;
            boolean fireIgnored = !sacred.hurt(level.damageSources().inFire(), 500.0f)
                    && sacred.fireImmune()
                    && sacred.isAlive();

            // Repeated massive lethal non-fire strikes (fall, magic, cactus) -> NEVER dies & keeps Totem!
            sacred.invulnerableTime = 0;
            sacred.hurt(level.damageSources().fall(), 500.0f);
            boolean aliveAfterFall = sacred.isAlive()
                    && sacred.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                    && sacred.hasEffect(MobEffects.REGENERATION);

            sacred.invulnerableTime = 0;
            sacred.hurt(level.damageSources().magic(), 500.0f);
            boolean aliveAfterMagic = sacred.isAlive()
                    && sacred.hasEffect(IsDeathEffects.TOTEM_BLESSING);

            // /kill (BYPASSES_INVULNERABILITY) kills her, and drops ZERO loot!
            sacred.kill();
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(10.0));

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    fireIgnored && aliveAfterFall && aliveAfterMagic && !sacred.isAlive() && drops.isEmpty(),
                    "Sacred Cow must ignore fire/lava, survive combat damage with permanent Totem, and drop 0 loot: "
                            + "fireIgnored=" + fireIgnored + " fall=" + aliveAfterFall + " magic=" + aliveAfterMagic
                            + " drops=" + drops.size(),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sacred_aura_and_consumption", timeoutTicks = 120)
    public void sacredCowBlessesAllWithin10BlocksAndBlessingSavesOnceThenDisappears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 18, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow sacred = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, true, 0);
            Pig nearPig = EntityType.PIG.create(level);
            Zombie nearZombie = EntityType.ZOMBIE.create(level);
            Pig farPig = EntityType.PIG.create(level);
            if (nearPig == null || nearZombie == null || farPig == null) {
                throw new IllegalStateException("Failed to create test mobs");
            }
            nearPig.moveTo(base.getX() + 6.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            nearZombie.moveTo(base.getX() + 7.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            nearZombie.setNoAi(true);
            farPig.moveTo(base.getX() + 14.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(nearPig);
            level.addFreshEntity(nearZombie);
            MobModuleSpawnService.preMarkRolled(nearZombie, null);
            level.addFreshEntity(farPig);

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff,
                        List.of(sacred, nearPig, nearZombie, farPig), server, new AABB(base).inflate(24.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
            };

            // First aura broadcast -> blesses nearPig & nearZombie (within 10m), NOT farPig (14m)!
            int firstCount = SektantCowController.broadcastTotemBlessingAura(level, sacred);
            // Second broadcast right away -> everyone already has it, must do NOTHING (0)!
            int secondCount = SektantCowController.broadcastTotemBlessingAura(level, sacred);

            boolean blessedNear = nearPig.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                    && nearZombie.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                    && nearPig.getEffect(IsDeathEffects.TOTEM_BLESSING).isInfiniteDuration();
            boolean farUntouched = !farPig.hasEffect(IsDeathEffects.TOTEM_BLESSING);

            // Lethal hit on nearPig AND nearZombie -> Totem triggers, saves both, and consumes the effect!
            // (Note: Zombies are undead and immune to Regeneration, so check Absorption/FireRes on zombie, Regen on pig!)
            nearPig.hurt(level.damageSources().fall(), 200.0f);
            nearZombie.hurt(level.damageSources().fall(), 200.0f);
            boolean savedAndConsumed = nearPig.isAlive()
                    && !nearPig.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                    && nearPig.hasEffect(MobEffects.REGENERATION)
                    && nearZombie.isAlive()
                    && !nearZombie.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                    && nearZombie.hasEffect(MobEffects.ABSORPTION);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    firstCount == 2 && secondCount == 0 && blessedNear && farUntouched && savedAndConsumed,
                    "Aura/consumption invariant failed: first=" + firstCount + " second=" + secondCount
                            + " blessedNear=" + blessedNear + " farUntouched=" + farUntouched
                            + " savedAndConsumed=" + savedAndConsumed,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sacrilege_permanent_totem_ban", timeoutTicks = 140)
    public void harmingSacredCowPermanentlyBansAttackerFromBlessingsAndVanillaTotems(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        final Cow[] sacredRef = new Cow[1];
        final ServerPlayer[] sinnerRef = new ServerPlayer[1];
        final boolean[] preChecksOk = new boolean[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            if (sacredRef[0] != null) {
                all.add(sacredRef[0]);
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t == 2) {
                Cow sacred = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, true, 0);
                sacredRef[0] = sacred;
                BotHandle sinnerBot = IsDeathTestHelper.spawnBot(level, "cow_sinner",
                        new Vec3(base.getX() + 3.0, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, false);
                ServerPlayer sinner = sinnerBot.asServerPlayer();
                sinnerRef[0] = sinner;

                // 1. Before touching Sacred Cow: receives Totem Blessing cleanly!
                SektantCowController.broadcastTotemBlessingAura(level, sacred);
                boolean hadBlessingBefore = sinner.hasEffect(IsDeathEffects.TOTEM_BLESSING);

                // 2. Player hits Sacred Cow even with a 0-damage Snowball -> PERMANENT Totem ban!
                Snowball sb = new Snowball(level, sinner);
                sacred.hurt(level.damageSources().thrown(sb, sinner), 0.0f);

                boolean bannedNow = TotemBlessingService.isTotemBanned(sinner);
                boolean strippedImmediately = !sinner.hasEffect(IsDeathEffects.TOTEM_BLESSING);
                boolean curseVisualApplied = sinner.hasEffect(MobEffects.DARKNESS);

                // 3. Re-running aura MUST fail on banned entity
                int reblessed = SektantCowController.broadcastTotemBlessingAura(level, sacred);
                boolean cannotRebless = reblessed == 0 && !sinner.hasEffect(IsDeathEffects.TOTEM_BLESSING);

                // 4. Verify NBT persistence of the permanent ban on a regular living mob too!
                Zombie cursedMob = EntityType.ZOMBIE.create(level);
                if (cursedMob == null) {
                    throw new IllegalStateException("Failed to create Zombie");
                }
                cursedMob.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
                sacred.invulnerableTime = 0;
                sacred.hurt(level.damageSources().mobAttack(cursedMob), 2.0f);
                CompoundTag saved = new CompoundTag();
                cursedMob.addAdditionalSaveData(saved);
                Zombie reloadedMob = EntityType.ZOMBIE.create(level);
                reloadedMob.readAdditionalSaveData(saved);
                boolean banPersistsNbt = ((IsDeathLivingData) reloadedMob).isdeath$isTotemBanned();

                preChecksOk[0] = hadBlessingBefore && bannedNow && strippedImmediately
                        && curseVisualApplied && cannotRebless && banPersistsNbt;
                return;
            }

            // Wait past ServerPlayer's 60-tick login spawnInvulnerableTime so lethal fall damage applies cleanly!
            if (t == 66) {
                ServerPlayer sinner = sinnerRef[0];
                sinner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                sinner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                sinner.hurt(level.damageSources().fall(), 200.0f);
                boolean vanillaTotemFailed = !sinner.isAlive();

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        preChecksOk[0] && vanillaTotemFailed,
                        "Sacrilege ban invariant failed: preChecks=" + preChecksOk[0]
                                + " vanillaTotemFailed=" + vanillaTotemFailed
                                + " hp=" + sinner.getHealth(),
                        doCleanup);

                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sacred_flee_and_restrictions", timeoutTicks = 120)
    public void sacredCowFleesPlayerRejectsBreedingMilkingLeashAndStaysPeaceful(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 6, -6, 6, Blocks.STONE.defaultBlockState());

        final Cow[] sacredRef = new Cow[1];
        final ServerPlayer[] playerRef = new ServerPlayer[1];
        final double[] initialDistRef = new double[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            if (sacredRef[0] != null) {
                all.add(sacredRef[0]);
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(18.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t < 2) {
                return;
            }
            if (t == 2) {
                Cow sacred = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, true, 0);
                sacredRef[0] = sacred;
                BotHandle bot = IsDeathTestHelper.spawnBot(level, "cow_chaser",
                        new Vec3(base.getX() - 2.5, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
                ServerPlayer player = bot.asServerPlayer();
                playerRef[0] = player;

                // Reject breeding (wheat), milking (bucket), leashing, and target acquisition!
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
                InteractionResult milkRes = sacred.interact(player, InteractionHand.MAIN_HAND);
                boolean milkBlocked = !milkRes.consumesAction()
                        && player.getItemInHand(InteractionHand.MAIN_HAND).is(Items.BUCKET);

                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT));
                InteractionResult breedRes = sacred.interact(player, InteractionHand.MAIN_HAND);
                boolean breedBlocked = !sacred.isFood(new ItemStack(Items.WHEAT))
                        && !sacred.canFallInLove() && !sacred.isInLove() && !breedRes.consumesAction();

                boolean leashBlocked = !sacred.canBeLeashed(player);

                sacred.setTarget(player);
                boolean peaceful = sacred.getTarget() == null;

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        milkBlocked && breedBlocked && leashBlocked && peaceful,
                        "Sacred Cow restrictions failed: milk=" + milkBlocked + " breed=" + breedBlocked
                                + " leash=" + leashBlocked + " peaceful=" + peaceful,
                        doCleanup);

                initialDistRef[0] = sacred.distanceTo(player);
                return;
            }

            Cow sacred = sacredRef[0];
            ServerPlayer player = playerRef[0];
            double curDist = sacred.distanceTo(player);
            if (curDist >= initialDistRef[0] + 2.5) {
                doCleanup.run();
                helper.succeed();
            } else if (t >= 90) {
                doCleanup.run();
                helper.fail("Sacred Cow did not flee from Survival player! startDist="
                        + initialDistRef[0] + " endDist=" + curDist);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_guardian_peaceful_and_zealot_attack",
            timeoutTicks = 140)
    public void guardianIsPeacefulAloneThenAttacksAllNonCowsForHalfHeartNearSacredCow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 6, -6, 6, Blocks.STONE.defaultBlockState());

        final Cow[] guardianRef = new Cow[1];
        final Cow[] sacredRef = new Cow[1];
        final Pig[] victimPigRef = new Pig[1];
        final Cow[] bystanderCowRef = new Cow[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            if (guardianRef[0] != null) {
                all.add(guardianRef[0]);
            }
            if (sacredRef[0] != null) {
                all.add(sacredRef[0]);
            }
            if (victimPigRef[0] != null) {
                all.add(victimPigRef[0]);
            }
            if (bystanderCowRef[0] != null) {
                all.add(bystanderCowRef[0]);
            }
            all.addAll(level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(14.0)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t < 2) {
                return;
            }
            if (t == 2) {
                Cow guardian = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, false, 2);
                guardianRef[0] = guardian;
                Pig victim = EntityType.PIG.create(level);
                if (victim == null) {
                    throw new IllegalStateException("Failed to create Pig");
                }
                victim.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
                victim.setNoAi(true);
                level.addFreshEntity(victim);
                victimPigRef[0] = victim;

                // Vanilla Cow HP (10.0) & speed (0.20), unbreedable!
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        Math.abs(guardian.getMaxHealth() - 10.0f) < 0.01f
                                && Math.abs(guardian.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.20) < 0.005
                                && !guardian.isFood(new ItemStack(Items.WHEAT)),
                        "Guardian must have vanilla Cow HP=10, speed=0.20, and reject wheat", doCleanup);
                return;
            }

            // Phase 1 (ticks 2..25): NO Sacred Cow -> Guardian MUST stay 100% peaceful!
            if (t == 25) {
                Pig victim = victimPigRef[0];
                Cow guardian = guardianRef[0];
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        victim.getHealth() == victim.getMaxHealth() && guardian.getTarget() == null,
                        "Guardian away from Sacred Cow must stay 100% peaceful! pigHp=" + victim.getHealth(),
                        doCleanup);

                // Phase 2: Spawn Sacred Cow + another bystander Guardian Cow -> Guardian must attack Pig (0.5 heart!)
                // while NEVER harming Sacred Cow or other Cows!
                sacredRef[0] = spawnRoleCow(level, base.getX() - 2.0, base.getY(), base.getZ() + 0.5, true, 0);
                bystanderCowRef[0] = spawnRoleCow(level, base.getX() + 1.5, base.getY(), base.getZ() - 1.5, false, 5);
                return;
            }

            if (t > 25) {
                Pig victim = victimPigRef[0];
                Cow guardian = guardianRef[0];
                Cow bystander = bystanderCowRef[0];
                float damageTaken = victim.getMaxHealth() - victim.getHealth();
                if (damageTaken >= 0.99f) {
                    // Verify first hit was exact 0.5 heart (1.0 HP) or multiple of 1.0, bystander cow unharmed, 0 drops!
                    boolean cowUnharmed = bystander.getHealth() == bystander.getMaxHealth();
                    guardian.kill();
                    List<ItemEntity> drops = level.getEntitiesOfClass(
                            ItemEntity.class, new AABB(base).inflate(12.0));
                    IsDeathTestHelper.assertTrueWithCleanup(helper,
                            damageTaken <= 2.01f && cowUnharmed && drops.isEmpty(),
                            "Expected 0.5-heart headbutt on non-Cow, cows unharmed, 0 drops: dmg="
                                    + damageTaken + " cowUnharmed=" + cowUnharmed + " drops=" + drops.size(),
                            doCleanup);
                    doCleanup.run();
                    helper.succeed();
                } else if (t >= 115) {
                    doCleanup.run();
                    helper.fail("Guardian near Sacred Cow failed to headbutt Pig! target="
                            + guardian.getTarget() + " pigHp=" + victim.getHealth());
                }
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_guardian_conversion_zero_sacred",
            timeoutTicks = 80)
    public void guardianConvertsPlainAdultCowsNeverBabiesAndNeverRollsSacred(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow guardian = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, false, 0);
            Cow plainAdult = spawnPlainCow(level, base.getX() + 2.0, base.getY(), base.getZ() + 0.5, false);
            Cow baby = spawnPlainCow(level, base.getX() - 1.5, base.getY(), base.getZ() + 0.5, true);

            List<Entity> spawned = new ArrayList<>(List.of(guardian, plainAdult, baby));
            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff, spawned, server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            int convertedNear = SektantCowController.tryConvertNearbyPlainCows(level, guardian);
            boolean plainBecameGuardian = SektantCowModule.isGuardianCow(plainAdult)
                    && !SektantCowModule.isSacredCow(plainAdult);
            boolean babyUntouched = !SektantCowModule.isSektantCow(baby);

            // Convert 150 plain adult cows -> ZERO may ever become Sacred Cow!
            int sacredCount = 0;
            int guardianCount = 0;
            for (int i = 0; i < 150; i++) {
                Cow c = EntityType.COW.create(level);
                if (c == null) {
                    throw new IllegalStateException("Failed to create Cow");
                }
                c.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
                if (SektantCowController.convertPlainCowToGuardian(c, level)) {
                    if (SektantCowModule.isSacredCow(c)) {
                        sacredCount++;
                    } else if (SektantCowModule.isGuardianCow(c)) {
                        guardianCount++;
                    }
                }
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    convertedNear == 1 && plainBecameGuardian && babyUntouched
                            && guardianCount == 150 && sacredCount == 0,
                    "Conversion invariant failed: near=" + convertedNear + " plainGuard=" + plainBecameGuardian
                            + " babyUntouched=" + babyUntouched + " g=" + guardianCount + " sacred=" + sacredCount,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_nbt_persistence_all_ten_variants",
            timeoutTicks = 80)
    public void sacredRoleAndAllTenGuardianSkinsPersistCleanlyAcrossNbtReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            List<Entity> spawned = new ArrayList<>();
            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff, spawned, server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            // Sacred Cow NBT round-trip
            Cow sacred = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, true, 0);
            CompoundTag sacredTag = new CompoundTag();
            sacred.saveWithoutId(sacredTag);
            sacred.discard();

            Cow reloadedSacred = EntityType.COW.create(level);
            reloadedSacred.load(sacredTag);
            level.addFreshEntity(reloadedSacred);
            spawned.add(reloadedSacred);
            MobModuleSpawnService.onEntityLoad(reloadedSacred, level);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    SektantCowModule.isSacredCow(reloadedSacred)
                            && reloadedSacred.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                            && SacredCowTracker.countTracked(level) >= 1,
                    "Reloaded Sacred Cow lost sacred role or Totem Blessing", doCleanup);

            // All 10 Guardian village skins (0..9) NBT round-trip
            for (int v = 0; v < SektantCowMath.GUARDIAN_VARIANT_COUNT; v++) {
                Cow g = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, false, v);
                CompoundTag tag = new CompoundTag();
                g.saveWithoutId(tag);
                g.discard();

                Cow reloaded = EntityType.COW.create(level);
                reloaded.load(tag);
                level.addFreshEntity(reloaded);
                spawned.add(reloaded);
                MobModuleSpawnService.onEntityLoad(reloaded, level);

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        SektantCowModule.isGuardianCow(reloaded)
                                && SektantCowModule.getGuardianVariant(reloaded) == v,
                        "Reloaded Guardian Cow lost variant " + v + ", got "
                                + SektantCowModule.getGuardianVariant(reloaded),
                        doCleanup);
            }

            doCleanup.run();
            helper.succeed();
        });
    }
}
