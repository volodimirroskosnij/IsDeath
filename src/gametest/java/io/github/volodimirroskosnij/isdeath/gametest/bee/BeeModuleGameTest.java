package io.github.volodimirroskosnij.isdeath.gametest.bee;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikFlockGoal;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live Minecraft server GameTests for {@link TinyBeeModule} ("Малютка") and {@link PufikBeeModule} ("Пуфик"):
 * scaled hitboxes, liquid avoidance, undead-piercing poison, 25-bee hive swarm replenishment,
 * broken-hive homeless packs &amp; re-settling, swarm contagion sparing Pufik, wild sky flocks &amp; flower meadows,
 * 1-10 flower taming, saddle equipping &amp; drop, flower healing, synced rider bobbing, follow/stay, and NBT reload.
 */
public final class BeeModuleGameTest {

    private static Bee spawnBee(ServerLevel level, double x, double y, double z, MobModule module, boolean baby) {
        Bee bee = EntityType.BEE.create(level);
        if (bee == null) {
            throw new IllegalStateException("Failed to create Bee");
        }
        bee.moveTo(x, y, z, 0.0f, 0.0f);
        bee.setBaby(baby);
        if (baby) {
            level.addFreshEntity(bee);
        } else {
            MobModuleSpawnService.spawnWithExplicitModule(bee, level, module);
        }
        return bee;
    }

    private static void tamePufikWithFlowers(Bee pufik, ServerPlayer player) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY, 16));
        for (int i = 0; i < PufikBeeController.MAX_TAMING_FLOWERS && !PufikBeeModule.isTamed(pufik); i++) {
            pufik.interact(player, InteractionHand.MAIN_HAND);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_tiny_stats_scale", timeoutTicks = 80)
    public void tinyBeeAppliesTinyHitboxLowHpHighSpeedAndPermanentAnger(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Bee vanilla = spawnBee(level, base.getX() - 1.5, base.getY() + 1.5, base.getZ() + 0.5, null, false);
        Bee tiny = spawnBee(level, base.getX() + 1.5, base.getY() + 1.5, base.getZ() + 0.5, new TinyBeeModule(), false);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(vanilla, tiny), server, new AABB(base).inflate(10.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(tiny.getBbWidth() - vanilla.getBbWidth() * TinyBeeModule.SCALE) < 0.02f,
                "Tiny Bee width must be 0.35x vanilla", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(tiny.getBbHeight() - vanilla.getBbHeight() * TinyBeeModule.SCALE) < 0.02f,
                "Tiny Bee height must be 0.35x vanilla", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(tiny.getEyeHeight() - vanilla.getEyeHeight() * TinyBeeModule.SCALE) < 0.02f,
                "Tiny Bee eye height must scale proportionally", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(tiny.getMaxHealth() - TinyBeeModule.MAX_HEALTH) < 0.01f
                        && Math.abs(tiny.getHealth() - TinyBeeModule.MAX_HEALTH) < 0.01f,
                "Tiny Bee must have 2 HP", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                tiny.getAttributeValue(Attributes.FLYING_SPEED)
                        > vanilla.getAttributeValue(Attributes.FLYING_SPEED) * 1.9,
                "Tiny Bee flying speed must be ~2x vanilla", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper, tiny.isAngry() && !tiny.hasStung(),
                "Tiny Bee must spawn angry with stinger intact", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_tiny_poison_undead", timeoutTicks = 180)
    public void tinyBeePoisonsBothPlayerAndUndeadZombieAndDealsPoisonDamageToUndead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -2, 6, -1, 5, -2, 2, Blocks.STONE.defaultBlockState());
        BlockPos mobOrigin = base.offset(0, 0, 8);
        IsDeathTestHelper.buildSealedArena(
                level, placed, mobOrigin, -2, 6, -1, 5, -2, 2, Blocks.STONE.defaultBlockState());

        Bee playerBee = spawnBee(
                level, base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5, new TinyBeeModule(), false);
        BotHandle victimBot = IsDeathTestHelper.spawnBot(
                level, "TinyBeeVictim", new Vec3(base.getX() + 3.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, false);

        Bee undeadBee = spawnBee(
                level, mobOrigin.getX() + 0.5, mobOrigin.getY() + 1.0, mobOrigin.getZ() + 0.5,
                new TinyBeeModule(), false);
        Zombie undeadVictim = EntityType.ZOMBIE.create(level);
        if (undeadVictim == null) {
            throw new IllegalStateException("Failed to create Zombie victim");
        }
        undeadVictim.moveTo(mobOrigin.getX() + 3.5, mobOrigin.getY(), mobOrigin.getZ() + 0.5, 0.0f, 0.0f);
        undeadVictim.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(undeadVictim, level, null);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(playerBee, undeadBee, undeadVictim),
                server, new AABB(base).inflate(18.0));

        final int[] ticks = new int[1];
        final boolean[] botPoisoned = new boolean[1];
        final boolean[] undeadPoisoned = new boolean[1];
        final float[] undeadHpAfterFirstPoison = new float[]{-1.0f};
        final boolean[] undeadPoisonTickDamaged = new boolean[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            ServerPlayer player = victimBot.asServerPlayer();
            if (player != null && player.hasEffect(MobEffects.POISON)) {
                botPoisoned[0] = true;
            }
            if (undeadVictim.hasEffect(MobEffects.POISON)) {
                if (!undeadPoisoned[0]) {
                    undeadPoisoned[0] = true;
                    undeadHpAfterFirstPoison[0] = undeadVictim.getHealth();
                    // Remove attacker after first poison sting so we prove POISON itself ticks damage on undead
                    undeadBee.discard();
                } else if (undeadVictim.getHealth() < undeadHpAfterFirstPoison[0] - 0.5f) {
                    undeadPoisonTickDamaged[0] = true;
                }
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper, !playerBee.hasStung(),
                    "Tiny Bee must never lose stinger after attacking", doCleanup);

            if (botPoisoned[0] && undeadPoisoned[0] && undeadPoisonTickDamaged[0] && ticks[0] >= 85) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, playerBee.isAlive() && playerBee.isAngry(),
                        "Tiny Bee must remain alive and permanently angry", doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 170) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Undead/player poison test failed: botPoisoned=" + botPoisoned[0]
                                + " undeadPoisoned=" + undeadPoisoned[0]
                                + " undeadPoisonTickDamaged=" + undeadPoisonTickDamaged[0]
                                + " undeadHp=" + undeadVictim.getHealth(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_liquid_avoidance", timeoutTicks = 80)
    public void beesAvoidWaterEvenWhenTargetIsInWaterAndEscapeSubmersion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        // Fill a 3x2x3 water basin inside the arena
        for (int dx = 2; dx <= 4; dx++) {
            for (int dy = 0; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos waterPos = base.offset(dx, dy, dz);
                    level.setBlock(waterPos, Blocks.WATER.defaultBlockState(), 3);
                    placed.add(waterPos);
                }
            }
        }

        Bee tiny = spawnBee(level, base.getX() - 1.5, base.getY() + 1.5, base.getZ() + 0.5, new TinyBeeModule(), false);
        Bee pufik = spawnBee(level, base.getX() + 3.5, base.getY() + 0.5, base.getZ() + 0.5,
                new PufikBeeModule(), false);
        Zombie wetZombie = EntityType.ZOMBIE.create(level);
        if (wetZombie == null) {
            throw new IllegalStateException("Failed to create wet Zombie");
        }
        wetZombie.moveTo(base.getX() + 3.5, base.getY() + 0.2, base.getZ() + 0.5, 0.0f, 0.0f);
        wetZombie.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(wetZombie, level, null);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(tiny, pufik, wetZombie), server, new AABB(base).inflate(14.0));

        // Tiny Bee must reject target standing in water
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !TinyBeeController.isValidAttackTarget(tiny, wetZombie),
                "Tiny Bee must refuse to target enemies standing in water", doCleanup);

        // Submerged Pufik must immediately receive upward escape boost out of water
        boolean escaped = BeeModule.escapeFluidHazardIfSubmerged(pufik);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                escaped && pufik.getDeltaMovement().y >= 0.35,
                "Bee submerged in water must boost upward out of water: escaped=" + escaped
                        + " vy=" + pufik.getDeltaMovement().y,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_tiny_hive_ecology", timeoutTicks = 120)
    public void tinyBeeBindsToHiveEnforcesLeashReplenishesUpTo25RoamsHomelessAndResettles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 12, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        BlockPos hiveA = base.offset(0, 1, 0);
        level.setBlock(hiveA, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(hiveA);

        List<Entity> tracked = new ArrayList<>();
        Bee founder = spawnBee(level, hiveA.getX() + 1.5, hiveA.getY() + 0.5, hiveA.getZ() + 0.5,
                new TinyBeeModule(), false);
        tracked.add(founder);

        // Out-of-leash target 34 blocks away (> 28 leash radius)
        Zombie farZombie = EntityType.ZOMBIE.create(level);
        if (farZombie == null) {
            throw new IllegalStateException("Failed to create far Zombie");
        }
        farZombie.moveTo(hiveA.getX() + 34.0, hiveA.getY(), hiveA.getZ() + 0.5, 0.0f, 0.0f);
        farZombie.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(farZombie, level, null);
        tracked.add(farZombie);

        Runnable doCleanup = () -> {
            List<Bee> extraBees = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(40.0));
            List<Entity> all = new ArrayList<>(tracked);
            all.addAll(extraBees);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(42.0));
        };

        CompoundTag founderState = ((IsDeathMobData) founder).isdeath$getModuleState();
        BlockPos bound = TinySwarmHiveManager.getBoundHivePos(founderState);
        IsDeathTestHelper.assertTrueWithCleanup(helper, hiveA.equals(bound),
                "Tiny Bee spawned near Beehive must bind to it: bound=" + bound + " expected=" + hiveA, doCleanup);
        UUID originalSwarmId = TinySwarmHiveManager.ensureSwarmId(founderState, founder.getRandom());

        // Verify leash rejects targets beyond 28 blocks from bound hive
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !TinyBeeController.isValidAttackTarget(founder, farZombie),
                "Bound Tiny Bee must reject targets outside 28-block hive leash radius", doCleanup);

        // Verify replenishment spawns reinforcement bees up to MAX_SWARM_SIZE (25) and stops strictly at 25
        int spawnedCount = 1;
        for (int attempt = 0; attempt < 30; attempt++) {
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hiveA);
            if (TinySwarmHiveManager.tryReplenishAtHive(level, founder, hiveA, founderState)) {
                spawnedCount++;
            }
        }
        int liveForHiveA = TinySwarmHiveManager.countLiveBeesForHive(level, hiveA);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                liveForHiveA == TinySwarmHiveManager.MAX_SWARM_SIZE
                        && spawnedCount == TinySwarmHiveManager.MAX_SWARM_SIZE,
                "Hive swarm must replenish up to exact cap 25 and never exceed it: live=" + liveForHiveA
                        + " spawned=" + spawnedCount,
                doCleanup);

        // Break Hive A -> founder becomes homeless (keeps swarmId) and can now target far mobs without leash
        level.setBlock(hiveA, Blocks.AIR.defaultBlockState(), 3);
        TinyBeeController.tick(founder, founderState);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                TinySwarmHiveManager.getBoundHivePos(founderState) == null
                        && originalSwarmId.equals(
                                TinySwarmHiveManager.ensureSwarmId(founderState, founder.getRandom())),
                "Breaking hive must clear home tether while preserving pack swarmId", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                TinyBeeController.isValidAttackTarget(founder, farZombie),
                "Homeless Tiny Bee pack must no longer be restricted by broken hive leash", doCleanup);

        // Place Hive B nearby & settle after hive-loss cooldown -> founder re-settles into Hive B
        BlockPos hiveB = base.offset(4, 1, 0);
        level.setBlock(hiveB, Blocks.BEE_NEST.defaultBlockState(), 3);
        placed.add(hiveB);
        founderState.putLong("hiveLostTick", level.getGameTime() - TinySwarmHiveManager.HIVE_LOST_SETTLE_COOLDOWN_TICKS);
        BlockPos foundNew = TinySwarmHiveManager.findNearestAvailableHive(
                level, founder.blockPosition(), TinySwarmHiveManager.HOMELESS_SETTLE_SEARCH_RADIUS);
        IsDeathTestHelper.assertTrueWithCleanup(helper, hiveB.equals(foundNew),
                "Homeless Tiny Bee must discover new intact Hive B: found=" + foundNew, doCleanup);
        TinySwarmHiveManager.bindToHive(founder, founderState, foundNew, originalSwarmId);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                hiveB.equals(TinySwarmHiveManager.getBoundHivePos(founderState)),
                "Homeless Tiny Bee must cleanly re-settle into new intact hive", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_tiny_contagion_vs_pufik", timeoutTicks = 120)
    public void tinyBeeConvertsRegularBeesPermanentlyAndNeverConvertsOrAttacksPufik(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 7, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        Bee alphaTiny = spawnBee(
                level, base.getX() + 0.5, base.getY() + 1.5, base.getZ() + 0.5, new TinyBeeModule(), false);
        Bee normalAdult = spawnBee(
                level, base.getX() + 3.0, base.getY() + 1.5, base.getZ() + 0.5, null, false);
        Bee normalBaby = spawnBee(
                level, base.getX() - 2.0, base.getY() + 1.5, base.getZ() + 0.5, null, true);
        Bee pufik = spawnBee(
                level, base.getX() + 0.5, base.getY() + 1.5, base.getZ() + 3.0, new PufikBeeModule(), false);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(alphaTiny, normalAdult, normalBaby, pufik),
                server, new AABB(base).inflate(14.0));

        final int[] ticks = new int[1];
        final boolean[] alphaDiscarded = new boolean[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PufikBeeModule.ID.equals(((IsDeathMobData) pufik).isdeath$getModuleId())
                            && pufik.getBbWidth() > 2.5f
                            && pufik.getHealth() == (float) PufikBeeModule.MAX_HEALTH,
                    "Pufik must be immune to Tiny conversion and Tiny attacks", doCleanup);

            boolean bothConverted = TinyBeeModule.isTinyBee(normalAdult) && TinyBeeModule.isTinyBee(normalBaby);
            if (bothConverted && !alphaDiscarded[0]) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        normalAdult.getBbWidth() < 0.30f && normalBaby.getBbWidth() < 0.30f
                                && normalAdult.getMaxHealth() == (float) TinyBeeModule.MAX_HEALTH
                                && normalBaby.getMaxHealth() == (float) TinyBeeModule.MAX_HEALTH,
                        "Converted bees must shrink to Tiny hitbox and 2 HP", doCleanup);
                alphaTiny.discard();
                alphaDiscarded[0] = true;
            }

            if (alphaDiscarded[0] && ticks[0] >= 55) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        TinyBeeModule.isTinyBee(normalAdult) && TinyBeeModule.isTinyBee(normalBaby)
                                && normalAdult.getTarget() != normalBaby
                                && normalAdult.getTarget() != pufik,
                        "Converted bees must stay permanently Tiny and never attack each other or Pufik", doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Contagion failed: adultTiny=" + TinyBeeModule.isTinyBee(normalAdult)
                                + " babyTiny=" + TinyBeeModule.isTinyBee(normalBaby),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_pufik_tame_saddle_heal", timeoutTicks = 120)
    public void pufikRequiresFlowerTamingSaddleForFlightHealsWithFlowersBobsWithRiderAndDropsSaddle(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 10, -6, 6, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Bee vanilla = spawnBee(level, base.getX() - 3.5, base.getY() + 1.5, base.getZ() + 0.5, null, false);
            Bee pufik = spawnBee(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5,
                    new PufikBeeModule(), false);
            BotHandle riderBot = IsDeathTestHelper.spawnBot(
                    level, "PufikTamerBot", new Vec3(base.getX() + 2.5, base.getY(), base.getZ() + 0.5),
                    GameType.SURVIVAL, true);

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(
                        level, placed, prevDiff, List.of(vanilla, pufik), server, new AABB(base).inflate(18.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            ServerPlayer player = riderBot.asServerPlayer();
            IsDeathTestHelper.assertTrueWithCleanup(helper, player != null, "Expected rider bot", doCleanup);

            // 1. Giant 4.0x hitbox, 300 HP, peaceful when provoked
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(pufik.getBbWidth() - vanilla.getBbWidth() * PufikBeeModule.SCALE) < 0.05f
                            && Math.abs(pufik.getMaxHealth() - PufikBeeModule.MAX_HEALTH) < 0.01f,
                    "Pufik must be 4.0x scale with 300 HP", doCleanup);
            pufik.hurt(level.damageSources().playerAttack(player), 4.0f);
            pufik.setTarget(player);
            pufik.setRemainingPersistentAngerTime(400);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    pufik.getTarget() == null && !pufik.isAngry(),
                    "Pufik must stay 100% peaceful", doCleanup);

            // 2. Wild Pufik cannot be mounted before taming
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            pufik.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PufikBeeModule.isTamed(pufik) && player.getVehicle() == null,
                    "Wild untamed Pufik must reject empty-hand mounting", doCleanup);

            // 3. Tame with 1-10 flowers
            tamePufikWithFlowers(pufik, player);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PufikBeeModule.isTamed(pufik) && !PufikBeeModule.isSaddled(pufik),
                    "Feeding 1-10 flowers must tame Pufik without auto-saddling it", doCleanup);

            // 4. Mount tamed unsaddled Pufik -> rider sits with synced bobbing, but cannot steer flight yet
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            InteractionResult mountUnsaddled = pufik.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    mountUnsaddled.consumesAction()
                            && player.getVehicle() == pufik
                            && pufik.getControllingPassenger() == null,
                    "Tamed unsaddled Pufik must allow riding without flight control", doCleanup);

            // Verify synchronized rider bobbing matches BeeModel formula across ticks
            pufik.tickCount = 0;
            double offsetT0 = pufik.getPassengersRidingOffset();
            pufik.tickCount = 17;
            double offsetT17 = pufik.getPassengersRidingOffset();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(offsetT0 - offsetT17) > 0.35,
                    "Pufik riding offset must dynamically bob with BeeModel: t0=" + offsetT0 + " t17=" + offsetT17,
                    doCleanup);

            // 5. Dismount, equip saddle, remount -> controlling passenger + 3D flight enabled
            player.stopRiding();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE));
            InteractionResult saddleRes = pufik.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    saddleRes.consumesAction() && PufikBeeModule.isSaddled(pufik),
                    "Right-clicking tamed Pufik with Saddle must equip it", doCleanup);

            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            pufik.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    pufik.getControllingPassenger() == player,
                    "Saddled Pufik must grant rider full flight control", doCleanup);
            player.stopRiding();

            // 6. Hand-feeding flowers heals damaged Pufik + nearby meadow flower grazing heals too
            pufik.setHealth(180.0f);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DANDELION, 2));
            pufik.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(pufik.getHealth() - 210.0f) < 0.5f,
                    "Hand-feeding flower must heal Pufik +30 HP: hp=" + pufik.getHealth(), doCleanup);

            BlockPos grassPos = base.offset(0, -1, 0);
            BlockPos flowerPos = base.offset(0, 0, 0);
            level.setBlock(grassPos, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
            level.setBlock(flowerPos, Blocks.OXEYE_DAISY.defaultBlockState(), 3);
            placed.add(grassPos);
            placed.add(flowerPos);
            boolean grazed = PufikBeeController.tryGrazeNearbyFlower(level, pufik);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    grazed && Math.abs(pufik.getHealth() - 225.0f) < 0.5f,
                    "Grazing flower meadow must heal Pufik +15 HP: grazed=" + grazed + " hp=" + pufik.getHealth(),
                    doCleanup);

            // 7. Killing saddled Pufik drops Saddle item
            pufik.kill();
            List<ItemEntity> droppedSaddles = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(base).inflate(10.0),
                    item -> item.getItem().is(Items.SADDLE)
            );
            IsDeathTestHelper.assertTrueWithCleanup(helper, !droppedSaddles.isEmpty(),
                    "Saddled Pufik must drop Saddle on death", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_pufik_follow_and_stay", timeoutTicks = 120)
    public void tamedPufikFollowsOwnerAndTeleportsWhenFarAndRespectsStayToggle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 20, 4));
        List<BlockPos> placed = new ArrayList<>();
        // Floor pads at base and at +34 blocks so owner stands cleanly in open air
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos padA = base.offset(dx, -1, dz);
                BlockPos padB = base.offset(34 + dx, -1, dz);
                level.setBlock(padA, Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(padB, Blocks.STONE.defaultBlockState(), 3);
                placed.add(padA);
                placed.add(padB);
            }
        }

        Bee pufik = spawnBee(level, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5,
                new PufikBeeModule(), false);
        BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                level, "PufikOwnerBot", new Vec3(base.getX() + 2.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(pufik), server, new AABB(base).inflate(45.0));

        ServerPlayer owner = ownerBot.asServerPlayer();
        IsDeathTestHelper.assertTrueWithCleanup(helper, owner != null, "Expected owner bot", doCleanup);
        tamePufikWithFlowers(pufik, owner);

        // Move owner 34 blocks away (> 28 teleport threshold) -> Pufik must teleport close to owner
        owner.teleportTo(base.getX() + 34.5, base.getY(), base.getZ() + 0.5);

        final int[] ticks = new int[1];
        final boolean[] teleported = new boolean[1];
        final Vec3[] stayAnchor = new Vec3[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (!teleported[0] && pufik.distanceTo(owner) < 10.0) {
                teleported[0] = true;
                // Now toggle STAY with Shift + empty-hand right-click and move owner back 34 blocks
                owner.setShiftKeyDown(true);
                owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                pufik.interact(owner, InteractionHand.MAIN_HAND);
                owner.setShiftKeyDown(false);
                IsDeathTestHelper.assertTrueWithCleanup(helper, PufikBeeModule.isStaying(pufik),
                        "Shift+right-click must toggle Pufik into staying mode", doCleanup);
                stayAnchor[0] = pufik.position();
                owner.teleportTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
                return;
            }
            if (teleported[0] && ticks[0] >= 50) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        pufik.distanceTo(owner) > 20.0 && pufik.position().distanceTo(stayAnchor[0]) < 4.0,
                        "Staying Pufik must remain at anchor instead of following owner: distOwner="
                                + pufik.distanceTo(owner) + " distAnchor="
                                + pufik.position().distanceTo(stayAnchor[0]),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 110) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Tamed Pufik failed to follow/teleport to owner: dist=" + pufik.distanceTo(owner),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_pufik_wild_flock_meadow", timeoutTicks = 120)
    public void wildPufikFlockClimbsDuringMigrationAndDetectsFlowerMeadows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Build a synthetic 5x5 grass flower meadow with 7 flowers at base
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos grass = base.offset(dx, 0, dz);
                level.setBlock(grass, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                placed.add(grass);
            }
        }
        int[][] flowerOffsets = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}};
        for (int[] off : flowerOffsets) {
            BlockPos flower = base.offset(off[0], 1, off[1]);
            level.setBlock(flower, Blocks.POPPY.defaultBlockState(), 3);
            placed.add(flower);
        }

        // Verify flower meadow detector finds the 7-flower patch
        BlockPos detected = PufikFlockGoal.findFlowerMeadowBelow(level, base.getX(), base.getZ());

        // Spawn a wild Pufik away from flowers (offset +24 X) at low altitude and verify it climbs toward sky cruise
        BlockPos skyBase = base.offset(24, 0, 0);
        Bee wildSkyPufik = spawnBee(level, skyBase.getX() + 0.5, 40.0, skyBase.getZ() + 0.5,
                new PufikBeeModule(), false);
        double startY = wildSkyPufik.getY();

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(wildSkyPufik), server, new AABB(base).inflate(40.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper, detected != null,
                "PufikFlockGoal must detect a meadow with >= 5 flowers", doCleanup);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 35) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        wildSkyPufik.getY() > startY + 1.5,
                        "Migrating wild Pufik must climb toward high sky altitude: startY=" + startY
                                + " nowY=" + wildSkyPufik.getY(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_nbt_reload", timeoutTicks = 80)
    public void beeModulesRegisterCleanlyAndRestoreStateAndHitboxesAfterNbtReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 10, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());
        BlockPos hivePos = base.offset(0, 1, 0);
        level.setBlock(hivePos, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(hivePos);

        List<MobModule> beeModules = ModuleRegistry.getSupportedModulesForType(EntityType.BEE);
        List<String> ids = beeModules.stream().map(MobModule::getId).toList();

        Bee origTiny = spawnBee(level, base.getX() + 1.5, base.getY() + 1.5, base.getZ() + 0.5,
                new TinyBeeModule(), false);
        Bee origPufik = spawnBee(level, base.getX() + 3.5, base.getY() + 1.5, base.getZ() + 0.5,
                new PufikBeeModule(), false);
        BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                level, "PufikNbtBot", new Vec3(base.getX() + 3.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer owner = ownerBot.asServerPlayer();
        tamePufikWithFlowers(origPufik, owner);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE));
        origPufik.interact(owner, InteractionHand.MAIN_HAND);
        origPufik.setHealth(220.0f);

        CompoundTag tinyTag = new CompoundTag();
        origTiny.saveWithoutId(tinyTag);
        CompoundTag pufikTag = new CompoundTag();
        origPufik.saveWithoutId(pufikTag);

        origTiny.discard();
        origPufik.discard();

        Bee reloadedTiny = EntityType.BEE.create(level);
        Bee reloadedPufik = EntityType.BEE.create(level);
        if (reloadedTiny == null || reloadedPufik == null) {
            throw new IllegalStateException("Failed to create reloaded Bees");
        }
        reloadedTiny.load(tinyTag);
        reloadedPufik.load(pufikTag);
        level.addFreshEntity(reloadedTiny);
        level.addFreshEntity(reloadedPufik);
        MobModuleSpawnService.onEntityLoad(reloadedTiny, level);
        MobModuleSpawnService.onEntityLoad(reloadedPufik, level);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(reloadedTiny, reloadedPufik), server, new AABB(base).inflate(12.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                ids.equals(List.of(TinyBeeModule.ID, PufikBeeModule.ID)),
                "Expected Bee modules [tiny, pufik], got " + ids, doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                TinyBeeModule.isTinyBee(reloadedTiny)
                        && reloadedTiny.getBbWidth() < 0.30f
                        && reloadedTiny.getMaxHealth() == (float) TinyBeeModule.MAX_HEALTH
                        && hivePos.equals(TinySwarmHiveManager.getBoundHivePos(
                                ((IsDeathMobData) reloadedTiny).isdeath$getModuleState())),
                "Reloaded Tiny Bee must restore 0.35x hitbox, 2 HP, and bound hive", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PufikBeeModule.isPufikBee(reloadedPufik)
                        && PufikBeeModule.isTamed(reloadedPufik)
                        && PufikBeeModule.isSaddled(reloadedPufik)
                        && reloadedPufik.getBbWidth() > 2.5f
                        && Math.abs(reloadedPufik.getMaxHealth() - PufikBeeModule.MAX_HEALTH) < 0.01f
                        && Math.abs(reloadedPufik.getHealth() - 220.0f) < 0.5f,
                "Reloaded Pufik must restore 4.0x hitbox, tamed+saddled flags, 300 maxHP, and 220 HP", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bee_command_spawn_and_suggest", timeoutTicks = 80)
    public void isDeathCommandSuggestsAndSpawnsTinyAndPufikBeesCleanly(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            BotHandle bot = IsDeathTestHelper.spawnBot(
                    level, "BeeCmdBot", new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                    GameType.SURVIVAL, true);
            ServerPlayer player = bot.asServerPlayer();

            Runnable doCleanup = () -> {
                List<Bee> spawned = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(20.0));
                IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(spawned),
                        server, new AABB(base).inflate(20.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            try {
                CommandSourceStack source = player.createCommandSourceStack();
                var dispatcher = server.getCommands().getDispatcher();

                // 1. Autocomplete for /isdeath spawn minecraft:bee <module> must include tiny, pufik, random, none
                ParseResults<CommandSourceStack> parsed = dispatcher.parse("isdeath spawn minecraft:bee ", source);
                Suggestions suggestions = dispatcher.getCompletionSuggestions(parsed).join();
                Set<String> suggested = suggestions.getList().stream()
                        .map(Suggestion::getText)
                        .collect(Collectors.toSet());
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        suggested.contains(TinyBeeModule.ID)
                                && suggested.contains(PufikBeeModule.ID)
                                && suggested.contains("random")
                                && suggested.contains("none")
                                && !suggested.contains("mole")
                                && !suggested.contains("kamikaze"),
                        "Bee command autocomplete must filter exclusively to Bee modules: " + suggested, doCleanup);

                // 2. Spawn 2 Tiny Bees, 1 Pufik, and 1 plain Bee via /isdeath spawn (and reject cross-mob module)
                int resTiny1 = dispatcher.execute("isdeath spawn minecraft:bee tiny", source);
                int resTiny2 = dispatcher.execute("isdeath spawn minecraft:bee tiny", source);
                int resPufik = dispatcher.execute("isdeath spawn minecraft:bee pufik", source);
                int resNone = dispatcher.execute("isdeath spawn minecraft:bee none", source);
                int resInvalid = dispatcher.execute("isdeath spawn minecraft:bee mole", source);

                List<Bee> nearbyBees = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(15.0));
                long tinyCount = nearbyBees.stream().filter(TinyBeeModule::isTinyBee).count();
                long pufikCount = nearbyBees.stream().filter(PufikBeeModule::isPufikBee).count();
                long plainCount = nearbyBees.stream()
                        .filter(b -> !TinyBeeModule.isTinyBee(b) && !PufikBeeModule.isPufikBee(b))
                        .count();

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        resTiny1 == 1 && resTiny2 == 1 && resPufik == 1 && resNone == 1 && resInvalid == 0
                                && tinyCount == 2 && pufikCount == 1 && plainCount == 1,
                        "Expected 2 Tiny, 1 Pufik, 1 plain Bee and rejected mole: tiny=" + tinyCount
                                + " pufik=" + pufikCount + " plain=" + plainCount + " invalid=" + resInvalid,
                        doCleanup);

                doCleanup.run();
                helper.succeed();
            } catch (Exception e) {
                doCleanup.run();
                helper.fail("Command execution failed: " + e.getMessage());
            }
        });
    }
}
