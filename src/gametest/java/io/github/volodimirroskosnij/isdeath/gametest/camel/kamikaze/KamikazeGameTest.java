package io.github.volodimirroskosnij.isdeath.gametest.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeController;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeExplosionHelper;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live server GameTests for Kamikaze Camel:
 * 1 HP, sleeping state, vanilla Brain & interaction suppression, full non-player immunity,
 * /kill & void bypass without detonation, 5x TNT sleeping detonation on player hit/snowball/egg,
 * 20m LOS wake-up, ballistic leap, and 10x End Crystal active detonation.
 */
public final class KamikazeGameTest {

    private static Camel spawnKamikaze(ServerLevel level, double x, double y, double z) {
        Camel camel = EntityType.CAMEL.create(level);
        if (camel == null) {
            throw new IllegalStateException("Failed to create Camel");
        }
        camel.moveTo(x, y, z, 0.0f, 0.0f);
        camel.setBaby(false);
        MobModuleSpawnService.spawnWithExplicitModule(camel, level, new KamikazeModule());
        return camel;
    }

    private static void setTrackedBlock(ServerLevel level, List<BlockPos> placed, BlockPos pos, BlockState state) {
        placed.add(pos.immutable());
        level.setBlockAndUpdate(pos, state);
    }

    private static void cleanupBlocksAndDrops(ServerLevel level, List<BlockPos> placed, BlockPos center) {
        for (int i = placed.size() - 1; i >= 0; i--) {
            level.setBlockAndUpdate(placed.get(i), Blocks.AIR.defaultBlockState());
        }
        level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(28.0)).forEach(ItemEntity::discard);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_kamikaze_immunity")
    public void kamikazeHas1HpSleepsBlocksInteractionsIgnoresNonPlayerDamageAndAllowsKillAndVoid(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos base = helper.absolutePos(new BlockPos(4, 16, 4));
        List<BlockPos> placed = new ArrayList<>();

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.BEDROCK.defaultBlockState());
            }
        }

        AtomicReference<KamikazeExplosionHelper.DetonationSummary> observedDetonation = new AtomicReference<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> observedDetonation.set(summary));

        Camel camel = spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        Zombie attacker = EntityType.ZOMBIE.create(level);
        Camel voidCamel = spawnKamikaze(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5);
        try {
            helper.assertTrue(attacker != null, "Failed to create Zombie");
            attacker.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(attacker);

            // Creative bot so it does not trigger sleeping wake-up while testing interactions
            BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("KamiInteractBot",
                            new Vec3(base.getX() - 1.5, base.getY(), base.getZ() + 0.5))
                    .gameMode(GameType.CREATIVE)
                    .ephemeral(true)
                    .build());
            ServerPlayer player = bot.asServerPlayer();

            // 1. 1 HP + sleeping pose
            helper.assertTrue(Math.abs(camel.getMaxHealth() - 1.0f) < 0.01f,
                    "Kamikaze max health must be 1.0, got " + camel.getMaxHealth());
            helper.assertTrue(Math.abs(camel.getHealth() - 1.0f) < 0.01f,
                    "Kamikaze health must be 1.0, got " + camel.getHealth());
            helper.assertTrue(camel.isCamelSitting() && camel.getPose() == Pose.SITTING,
                    "Kamikaze must start sleeping in SITTING pose");

            // 2. Vanilla camel interactions fully blocked
            helper.assertFalse(camel.isSaddleable(), "Kamikaze must not be saddleable");
            helper.assertFalse(camel.canBeLeashed(player), "Kamikaze must not be leashable");
            helper.assertFalse(camel.isFood(new ItemStack(Items.CACTUS)), "Kamikaze must reject cactus");
            helper.assertTrue(camel.mobInteract(player, InteractionHand.MAIN_HAND) == InteractionResult.PASS,
                    "Empty-hand interact must be blocked");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE));
            helper.assertTrue(camel.mobInteract(player, InteractionHand.MAIN_HAND) == InteractionResult.PASS,
                    "Saddle interact must be blocked");
            helper.assertFalse(camel.isSaddled(), "Kamikaze must remain unsaddled");
            helper.assertFalse(camel.isVehicle(), "Player must not mount Kamikaze");

            // 3. Full immunity to non-player damage sources (no damage, no explosion)
            helper.assertFalse(camel.hurt(camel.damageSources().inFire(), 5.0f), "Must ignore fire");
            helper.assertFalse(camel.hurt(camel.damageSources().lava(), 10.0f), "Must ignore lava");
            helper.assertFalse(camel.hurt(camel.damageSources().cactus(), 5.0f), "Must ignore cactus");
            helper.assertFalse(camel.hurt(camel.damageSources().drown(), 5.0f), "Must ignore drowning");
            helper.assertFalse(camel.hurt(camel.damageSources().fall(), 50.0f), "Must ignore fall damage");
            helper.assertFalse(camel.hurt(camel.damageSources().mobAttack(attacker), 10.0f), "Must ignore mob attack");
            helper.assertFalse(camel.hurt(camel.damageSources().explosion(null), 50.0f), "Must ignore external explosion");

            // Ownerless (dispenser) snowball and egg must NOT trigger Kamikaze
            Snowball dispenserSnowball = new Snowball(level, camel.getX(), camel.getY() + 1.0, camel.getZ());
            ThrownEgg dispenserEgg = new ThrownEgg(level, camel.getX(), camel.getY() + 1.0, camel.getZ());
            helper.assertFalse(camel.hurt(camel.damageSources().thrown(dispenserSnowball, null), 0.0f),
                    "Dispenser snowball must not trigger Kamikaze");
            helper.assertFalse(camel.hurt(camel.damageSources().thrown(dispenserEgg, null), 0.0f),
                    "Dispenser egg must not trigger Kamikaze");

            helper.assertTrue(camel.isAlive() && camel.getHealth() == 1.0f, "Kamikaze must survive all non-player hits");
            helper.assertTrue(observedDetonation.get() == null, "Non-player hits must trigger 0 explosions");

            // 4. /kill and void bypass immunity cleanly WITHOUT exploding
            camel.kill();
            helper.assertFalse(camel.isAlive(), "/kill must kill Kamikaze");
            helper.assertTrue(observedDetonation.get() == null, "/kill must NOT detonate Kamikaze");

            voidCamel.hurt(voidCamel.damageSources().fellOutOfWorld(), 10.0f);
            helper.assertFalse(voidCamel.isAlive(), "Void damage must kill Kamikaze");
            helper.assertTrue(observedDetonation.get() == null, "Void damage must NOT detonate Kamikaze");

            helper.succeed();
        } finally {
            KamikazeExplosionHelper.setDetonationObserverForTests(null);
            if (!camel.isRemoved()) {
                camel.discard();
            }
            if (!voidCamel.isRemoved()) {
                voidCamel.discard();
            }
            if (attacker != null && !attacker.isRemoved()) {
                attacker.discard();
            }
            PlayerSimApi.despawnAll(server);
            cleanupBlocksAndDrops(level, placed, base);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_kamikaze_sleep_triggers", timeoutTicks = 120)
    public void kamikazeSleepsBehindWallAndDetonatesWith5TntOnPlayerSnowballEggAndMelee(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 20, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Bedrock floor + solid stone wall at dx=3 blocking LOS between Camel (dx=0) and Bot (dx=6)
        for (int dx = -4; dx <= 8; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.BEDROCK.defaultBlockState());
            }
        }
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = -3; dz <= 3; dz++) {
                setTrackedBlock(level, placed, base.offset(3, dy, dz), Blocks.STONE.defaultBlockState());
            }
        }

        List<KamikazeExplosionHelper.DetonationSummary> detonations = new ArrayList<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonations.add(summary));

        Camel snowballCamel = spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("KamiWallBot",
                        new Vec3(base.getX() + 6.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        ServerPlayer player = bot.asServerPlayer();
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2400, 4, false, false));

        List<Camel> camels = new ArrayList<>();
        camels.add(snowballCamel);
        Runnable doCleanup = () -> {
            KamikazeExplosionHelper.setDetonationObserverForTests(null);
            camels.forEach(c -> {
                if (!c.isRemoved()) {
                    c.discard();
                }
            });
            PlayerSimApi.despawnAll(server);
            cleanupBlocksAndDrops(level, placed, base);
            server.setDifficulty(prevDiff, true);
        };

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] < 20) {
                return;
            }
            if (ticks[0] == 20) {
                if (!KamikazeController.isSleeping(snowballCamel) || !snowballCamel.isCamelSitting()
                        || !detonations.isEmpty()) {
                    doCleanup.run();
                    helper.assertTrue(false, "Kamikaze must remain asleep behind solid wall");
                    return;
                }

                // 1. Player-thrown Snowball (0 damage) -> 5x TNT sleeping detonation
                Snowball sb = new Snowball(level, player);
                boolean hitSb = snowballCamel.hurt(snowballCamel.damageSources().thrown(sb, player), 0.0f);
                if (!hitSb || !snowballCamel.isRemoved() || detonations.size() != 1
                        || detonations.get(0).activeState()
                        || detonations.get(0).explosionCount() != 5
                        || detonations.get(0).powerPerExplosion() != 4.0f) {
                    doCleanup.run();
                    helper.assertTrue(false, "Player snowball must trigger sleeping 5x TNT detonation: " + detonations);
                    return;
                }

                // 2. Player-thrown Egg (0 damage) -> 5x TNT sleeping detonation
                Camel eggCamel = spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
                camels.add(eggCamel);
                ThrownEgg egg = new ThrownEgg(level, player);
                boolean hitEgg = eggCamel.hurt(eggCamel.damageSources().thrown(egg, player), 0.0f);
                if (!hitEgg || !eggCamel.isRemoved() || detonations.size() != 2
                        || detonations.get(1).activeState()
                        || detonations.get(1).explosionCount() != 5
                        || detonations.get(1).powerPerExplosion() != 4.0f) {
                    doCleanup.run();
                    helper.assertTrue(false, "Player egg must trigger sleeping 5x TNT detonation: " + detonations);
                    return;
                }

                // 3. Player melee attack -> 5x TNT sleeping detonation
                Camel meleeCamel = spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
                camels.add(meleeCamel);
                boolean hitMelee = meleeCamel.hurt(meleeCamel.damageSources().playerAttack(player), 1.0f);
                if (!hitMelee || !meleeCamel.isRemoved() || detonations.size() != 3
                        || detonations.get(2).activeState()
                        || detonations.get(2).explosionCount() != 5
                        || detonations.get(2).powerPerExplosion() != 4.0f) {
                    doCleanup.run();
                    helper.assertTrue(false, "Player melee hit must trigger sleeping 5x TNT detonation: " + detonations);
                    return;
                }

                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_kamikaze_leap_10crystals", timeoutTicks = 120)
    public void kamikazeWakesIn20mLosLeapsToPlayerAndDetonatesWith10EndCrystals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 24, 4));
        List<BlockPos> placed = new ArrayList<>();

        // Solid bedrock floor + stone test layer under target so crater creation is verifiable
        for (int dx = -4; dx <= 18; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                setTrackedBlock(level, placed, base.offset(dx, -2, dz), Blocks.BEDROCK.defaultBlockState());
                setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }

        AtomicReference<KamikazeExplosionHelper.DetonationSummary> observed = new AtomicReference<>();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> observed.set(summary));

        Camel camel = spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("KamiTargetBot",
                        new Vec3(base.getX() + 12.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        bot.asServerPlayer().addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2400, 4, false, false));
        bot.asServerPlayer().addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2400, 4, false, false));

        Runnable doCleanup = () -> {
            KamikazeExplosionHelper.setDetonationObserverForTests(null);
            if (!camel.isRemoved()) {
                camel.discard();
            }
            PlayerSimApi.despawnAll(server);
            cleanupBlocksAndDrops(level, placed, base);
            server.setDifficulty(prevDiff, true);
        };

        final boolean[] sawLeap = new boolean[1];
        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (!camel.isRemoved() && KamikazeController.isLeaping(camel)) {
                sawLeap[0] = true;
            }
            KamikazeExplosionHelper.DetonationSummary summary = observed.get();
            if (summary != null) {
                boolean leapedForward = summary.origin().x >= base.getX() + 7.0;
                boolean validSummary = sawLeap[0]
                        && summary.activeState()
                        && summary.explosionCount() == 10
                        && summary.powerPerExplosion() == 6.0f
                        && camel.isRemoved()
                        && leapedForward;
                if (!validSummary) {
                    doCleanup.run();
                    helper.assertTrue(false, "Invalid active leap detonation: sawLeap=" + sawLeap[0]
                            + " summary=" + summary + " startX=" + base.getX());
                    return;
                }
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 100) {
                doCleanup.run();
                helper.assertTrue(false, "Kamikaze did not leap and detonate within 100 ticks: pos="
                        + camel.position() + " leaping=" + KamikazeController.isLeaping(camel));
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "camel_kamikaze_out_of_range", timeoutTicks = 60)
    public void kamikazeStaysAsleepWhenPlayerIsBeyond20BlockDetectionRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 24, 4));
        List<BlockPos> placed = new ArrayList<>();
        for (int dx = -2; dx <= 28; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                setTrackedBlock(level, placed, base.offset(dx, -1, dz), Blocks.BEDROCK.defaultBlockState());
            }
        }

        Camel camel = spawnKamikaze(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        PlayerSimApi.spawn(level, BotSpawnConfig.builder("KamiFarBot",
                        new Vec3(base.getX() + 25.5, base.getY(), base.getZ() + 0.5))
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());

        Runnable doCleanup = () -> {
            if (!camel.isRemoved()) {
                camel.discard();
            }
            PlayerSimApi.despawnAll(server);
            cleanupBlocksAndDrops(level, placed, base);
            server.setDifficulty(prevDiff, true);
        };

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 25) {
                boolean ok = camel.isAlive() && KamikazeController.isSleeping(camel) && camel.isCamelSitting();
                doCleanup.run();
                helper.assertTrue(ok, "Kamikaze must remain asleep when player is 25 blocks away");
                helper.succeed();
            }
        });
    }
}
