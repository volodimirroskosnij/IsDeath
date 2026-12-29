package io.github.volodimirroskosnij.isdeath.gametest.creeper;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.CreeperStubModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperMath;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Comprehensive live server GameTests covering every mechanic of the {@code silence} Creeper module
 * and its two vanilla pass-through stubs ({@code creeper.stub.1}, {@code creeper.stub.2}).
 */
public final class SilenceCreeperGameTest {

    private static Creeper spawnSilence(ServerLevel level, double x, double y, double z) {
        Creeper creeper = EntityType.CREEPER.create(level);
        if (creeper == null) {
            throw new IllegalStateException("Failed to create Creeper");
        }
        creeper.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(creeper, level, ModuleRegistry.get(SilenceCreeperModule.ID));
        return creeper;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_hitbox_silence_door", timeoutTicks = 200)
    public void silenceCreeperHasExactDoorHitboxCompleteSilenceAndWalksThroughDoorway(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        // Partition wall at x=0 with a 1-block-wide x 2-block-tall open doorway at (0, 0..1, 0)
        for (int z = -3; z <= 3; z++) {
            for (int y = 0; y <= 4; y++) {
                if (z == 0 && (y == 0 || y == 1)) {
                    continue;
                }
                BlockPos wallPos = base.offset(0, y, z);
                level.setBlock(wallPos, Blocks.STONE.defaultBlockState(), 3);
                placed.add(wallPos);
            }
        }

        // Spawn bot first and let 60-tick login spawn-invulnerability expire before spawning Silence
        BotHandle victim = IsDeathTestHelper.spawnBot(
                level, "SilenceDoorBot",
                new Vec3(base.getX() + 3.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, false);

        List<Entity> cleanupEntities = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(14.0));

        Creeper[] silenceRef = new Creeper[1];
        double[] maxXReached = {Double.NEGATIVE_INFINITY};
        float[] minBotHp = {Float.MAX_VALUE};
        boolean[] botDied = {false};

        helper.runAtTickTime(65, () -> {
            Creeper silence = spawnSilence(level, base.getX() - 3.5, base.getY(), base.getZ() + 0.5);
            silenceRef[0] = silence;
            cleanupEntities.add(silence);

            // Exact 0.6 x 1.99 (2-block door-passable) hitbox and total silence / hidden flags
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(silence.getBbWidth() - SilenceCreeperMath.TARGET_WIDTH) < 1e-4f
                            && Math.abs(silence.getBbHeight() - SilenceCreeperMath.TARGET_HEIGHT) < 1e-4f,
                    "Expected 0.6 x 1.99 hitbox, got " + silence.getBbWidth() + " x " + silence.getBbHeight(),
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, silence.isSilent(),
                    "Silence creeper must be completely silent", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, !silence.displayFireAnimation(),
                    "Silence creeper must never display fire animation", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, !silence.isCurrentlyGlowing(),
                    "Silence creeper must never glow", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, !silence.canSpawnSprintParticle(),
                    "Silence creeper must not spawn sprint particles", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, !silence.isAffectedByPotions(),
                    "Silence creeper must ignore potions", doCleanup);

            // Vanilla swell / ignite must stay permanently blocked
            silence.setSwellDir(1);
            silence.ignite();
            IsDeathTestHelper.assertTrueWithCleanup(helper, !silence.isIgnited() && silence.getSwellDir() <= 0,
                    "Vanilla swell/ignite must be blocked on Silence creeper", doCleanup);
        });

        for (int t = 66; t <= 174; t++) {
            helper.runAtTickTime(t, () -> {
                Creeper silence = silenceRef[0];
                if (silence != null && silence.getX() > maxXReached[0]) {
                    maxXReached[0] = silence.getX();
                }
                ServerPlayer player = victim.asServerPlayer();
                if (!player.isAlive()) {
                    botDied[0] = true;
                } else if (player.getHealth() < minBotHp[0]) {
                    minBotHp[0] = player.getHealth();
                }
            });
        }

        // Must walk right through the 1x2 doorway and detonate on the survival bot!
        helper.runAtTickTime(175, () -> {
            Creeper silence = silenceRef[0];
            ServerPlayer player = victim.asServerPlayer();
            IsDeathTestHelper.assertTrueWithCleanup(helper, silence != null && silence.isRemoved(),
                    "Expected Silence creeper to walk through the 1x2 doorway and detonate; still at "
                            + (silence == null ? "null" : silence.position()),
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, maxXReached[0] >= base.getX() + 0.5,
                    "Expected Silence creeper to physically pass through doorway x=" + (base.getX() + 0.5)
                            + ", maxX=" + maxXReached[0],
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    botDied[0] || minBotHp[0] < player.getMaxHealth(),
                    "Expected survival bot behind doorway to take blast damage (minHp=" + minBotHp[0] + ")",
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_projectiles_pass_through", timeoutTicks = 90)
    public void silenceCreeperPassesAllProjectilesAndSpectralArrowsStraightThrough(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 8, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        Creeper silence = spawnSilence(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        silence.setNoAi(true);
        Vec3 startPos = silence.position();

        // Non-undead target mob positioned directly behind Silence along +X to prove projectiles pass straight through!
        Zombie backstop = EntityType.ZOMBIE.create(level);
        helper.assertTrue(backstop != null, "Failed to create backstop Zombie");
        backstop.moveTo(base.getX() + 4.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        backstop.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(backstop, level, null);
        float backstopStartHp = backstop.getHealth();

        List<Entity> cleanupEntities = new ArrayList<>(List.of(silence, backstop));
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(14.0));

        // 1. Spectral Arrow fired FIRST straight through Silence (must NOT glow Silence, MUST glow & hit backstop!)
        SpectralArrow spectral = new SpectralArrow(level, base.getX() - 3.5, base.getY() + 1.15, base.getZ() + 0.5);
        spectral.shoot(1.0, 0.0, 0.0, 2.4f, 0.0f);
        level.addFreshEntity(spectral);
        cleanupEntities.add(spectral);

        // 2-5. Regular Arrow, Tipped Poison Arrow, Trident, and Thrown Splash Potion staggered cleanly
        helper.runAtTickTime(6, () -> {
            Arrow arrow = new Arrow(level, base.getX() - 3.5, base.getY() + 1.0, base.getZ() + 0.5);
            arrow.shoot(1.0, 0.0, 0.0, 2.4f, 0.0f);
            level.addFreshEntity(arrow);
            cleanupEntities.add(arrow);

            Arrow tipped = new Arrow(level, base.getX() - 3.5, base.getY() + 0.85, base.getZ() + 0.5);
            tipped.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
            tipped.shoot(1.0, 0.0, 0.0, 2.4f, 0.0f);
            level.addFreshEntity(tipped);
            cleanupEntities.add(tipped);

            ThrownTrident trident = new ThrownTrident(EntityType.TRIDENT, level);
            trident.setPos(base.getX() - 3.5, base.getY() + 1.3, base.getZ() + 0.5);
            trident.shoot(1.0, 0.0, 0.0, 2.2f, 0.0f);
            level.addFreshEntity(trident);
            cleanupEntities.add(trident);

            // Healing splash hurts undead backstop while sailing straight through Silence!
            ThrownPotion thrownPotion = new ThrownPotion(EntityType.POTION, level);
            thrownPotion.setPos(base.getX() - 2.5, base.getY() + 1.1, base.getZ() + 0.5);
            thrownPotion.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.STRONG_HEALING));
            thrownPotion.shoot(1.0, 0.0, 0.0, 1.5f, 0.0f);
            level.addFreshEntity(thrownPotion);
            cleanupEntities.add(thrownPotion);
        });

        helper.runAtTickTime(35, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silence.isAlive() && silence.getHealth() == silence.getMaxHealth(),
                    "Silence creeper must take zero damage from projectiles", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !silence.isCurrentlyGlowing() && !silence.hasEffect(MobEffects.GLOWING),
                    "Spectral arrow must pass through without applying Glowing", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silence.getActiveEffects().isEmpty(),
                    "No tipped arrow or potion effects may apply to Silence: " + silence.getActiveEffects(),
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silence.getArrowCount() == 0,
                    "No arrows may stick to Silence creeper", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silence.position().distanceTo(startPos) < 0.01,
                    "Projectiles must cause zero knockback to Silence creeper", doCleanup);
            // Prove Spectral Arrow & follow-up projectiles passed THROUGH Silence and struck backstop!
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    backstop.hasEffect(MobEffects.GLOWING)
                            && (backstop.getHealth() < backstopStartHp || !backstop.isAlive()),
                    "Expected Spectral Arrow and projectiles to pass through Silence and hit backstop zombie",
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_potion_immunity", timeoutTicks = 60)
    public void silenceCreeperReactsZeroToSplashAndLingeringPotions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 4, -4, 4, Blocks.STONE.defaultBlockState());

        Creeper silence = spawnSilence(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        silence.setNoAi(true);

        List<Entity> cleanupEntities = new ArrayList<>(List.of(silence));
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(10.0));

        // Smash Splash Potions of Harming, Poison, and Slowness on the floor directly at Silence's feet
        for (var potion : List.of(Potions.STRONG_HARMING, Potions.STRONG_POISON, Potions.SLOWNESS)) {
            ThrownPotion splash = new ThrownPotion(EntityType.POTION, level);
            splash.setPos(base.getX() + 0.5, base.getY() + 0.25, base.getZ() + 0.5);
            splash.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), potion));
            splash.setDeltaMovement(0.0, -0.8, 0.0);
            level.addFreshEntity(splash);
            cleanupEntities.add(splash);
        }

        // Lingering AreaEffectCloud with Glowing + Wither + Harming directly overlapping Silence
        AreaEffectCloud cloud = new AreaEffectCloud(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        cloud.setRadius(3.0f);
        cloud.setDuration(100);
        cloud.setWaitTime(0);
        cloud.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0));
        cloud.addEffect(new MobEffectInstance(MobEffects.WITHER, 120, 2));
        cloud.addEffect(new MobEffectInstance(MobEffects.HARM, 1, 2));
        level.addFreshEntity(cloud);
        cleanupEntities.add(cloud);

        // Direct and forced effect calls must also be blocked
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0)),
                "Direct addEffect must return false on Silence", doCleanup);
        silence.forceAddEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1), null);

        helper.runAtTickTime(20, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silence.isAlive() && silence.getHealth() == silence.getMaxHealth(),
                    "Silence creeper must take zero damage from splash/lingering potions", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silence.getActiveEffects().isEmpty() && !silence.isCurrentlyGlowing(),
                    "Silence creeper must have zero status effects from potions/clouds: " + silence.getActiveEffects(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_invulnerability_void_kill", timeoutTicks = 90)
    public void silenceCreeperIsInvulnerableToEverythingExceptVoidAndKillCommand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 5, -5, 5, Blocks.STONE.defaultBlockState());

        Creeper silence = spawnSilence(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        silence.setNoAi(true);
        Vec3 startPos = silence.position();

        BotHandle creativeTester = IsDeathTestHelper.spawnBot(
                level, "SilenceInvulnBot",
                new Vec3(base.getX() + 2.5, base.getY(), base.getZ() + 0.5),
                GameType.CREATIVE, true);

        List<Entity> cleanupEntities = new ArrayList<>(List.of(silence));
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        // 1. All gameplay damage types must fail with 0 HP loss & 0 knockback
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.hurt(level.damageSources().playerAttack(creativeTester.asServerPlayer()), 500.0f),
                "Melee player attack must deal 0 damage", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.hurt(level.damageSources().lava(), 100.0f),
                "Lava damage must be blocked", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.hurt(level.damageSources().fall(), 100.0f),
                "Fall damage must be blocked", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.hurt(level.damageSources().drown(), 100.0f),
                "Drown damage must be blocked", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.hurt(level.damageSources().inWall(), 100.0f),
                "Suffocation damage must be blocked", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.hurt(level.damageSources().magic(), 100.0f),
                "Magic damage must be blocked", doCleanup);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !silence.hurt(level.damageSources().explosion(null, null), 100.0f),
                "External explosion damage must be blocked", doCleanup);

        // External knockback and entity pushing must have zero effect
        silence.knockback(2.0, 1.0, 0.0);
        silence.push(2.0, 1.0, 0.0);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                silence.getDeltaMovement().horizontalDistanceSqr() < 1e-6
                        && silence.position().distanceTo(startPos) < 0.01,
                "Silence creeper must receive zero knockback/push velocity", doCleanup);

        // Lightning bolt must NOT charge or hurt it
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        helper.assertTrue(bolt != null, "Failed to create LightningBolt");
        silence.thunderHit(level, bolt);
        IsDeathTestHelper.assertTrueWithCleanup(helper, !silence.isPowered() && silence.isAlive(),
                "Lightning must not charge or harm Silence creeper", doCleanup);

        // Boat riding and flint-and-steel interaction must be blocked
        Boat boat = new Boat(level, silence.getX(), silence.getY(), silence.getZ());
        level.addFreshEntity(boat);
        cleanupEntities.add(boat);
        IsDeathTestHelper.assertTrueWithCleanup(helper, !silence.startRiding(boat, true),
                "Silence creeper must refuse riding boats", doCleanup);

        ServerPlayer tester = creativeTester.asServerPlayer();
        tester.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
        InteractionResult interactRes = silence.interact(tester, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !interactRes.consumesAction() && !silence.isIgnited(),
                "Flint and steel must not ignite Silence creeper", doCleanup);

        // Real TNT-like external Explosion right beside it leaves it completely unharmed & unmoved
        Explosion externalBlast = new Explosion(
                level, null, null, null,
                base.getX() + 1.5, base.getY() + 0.5, base.getZ() + 0.5,
                4.0f, false, Explosion.BlockInteraction.KEEP);
        externalBlast.explode();
        externalBlast.finalizeExplosion(false);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                silence.isAlive() && silence.getHealth() == silence.getMaxHealth(),
                "External explosion must not harm Silence creeper", doCleanup);

        // 2. Void (FELL_OUT_OF_WORLD) MUST kill it
        Creeper voidCreeper = spawnSilence(level, base.getX() - 2.5, base.getY(), base.getZ() + 0.5);
        voidCreeper.setNoAi(true);
        cleanupEntities.add(voidCreeper);
        boolean voidHurt = voidCreeper.hurt(level.damageSources().fellOutOfWorld(), 100.0f);
        IsDeathTestHelper.assertTrueWithCleanup(helper, voidHurt && !voidCreeper.isAlive(),
                "Void (fellOutOfWorld) must kill Silence creeper", doCleanup);

        // 3. /kill (GENERIC_KILL) MUST kill it
        boolean killHurt = silence.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        IsDeathTestHelper.assertTrueWithCleanup(helper, killHurt && !silence.isAlive(),
                "/kill (genericKill) must kill Silence creeper", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_instant_silent_blast", timeoutTicks = 120)
    public void silenceCreeperDetonatesInstantlyOnApproachWithCraterDamageAndZeroDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 5, -5, 5, Blocks.DIRT.defaultBlockState());

        BlockPos targetBlock = base.offset(0, 0, 1);
        level.setBlock(targetBlock, Blocks.DIRT.defaultBlockState(), 3);
        placed.add(targetBlock);

        // Spawn bot without Resistance V, wait past 60-tick join spawn-invulnerability, then spawn Silence at 1.5 blocks
        BotHandle victim = IsDeathTestHelper.spawnBot(
                level, "SilenceBlastBot",
                new Vec3(base.getX() + 2.0, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, false);

        List<Entity> cleanupEntities = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(14.0));

        Creeper[] spawnedRef = new Creeper[1];
        helper.runAtTickTime(65, () -> {
            Creeper silence = spawnSilence(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
            spawnedRef[0] = silence;
            cleanupEntities.add(silence);
        });

        // Detonation must happen IMMEDIATELY within 3 ticks of spawning (zero 30-tick vanilla fuse delay!)
        helper.runAtTickTime(69, () -> {
            Creeper silence = spawnedRef[0];
            ServerPlayer player = victim.asServerPlayer();
            IsDeathTestHelper.assertTrueWithCleanup(helper, silence != null && silence.isRemoved(),
                    "Silence creeper must detonate immediately within 2.2 blocks and discard", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    player.getHealth() < player.getMaxHealth() || !player.isAlive(),
                    "Survival player must take blast damage from silent explosion", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    level.getBlockState(targetBlock).isAir(),
                    "Silent 3.0f explosion must destroy nearby dirt block", doCleanup);
            AABB scan = new AABB(base).inflate(8.0);
            List<ItemEntity> gunpowderDrops = level.getEntitiesOfClass(ItemEntity.class, scan,
                    item -> item.getItem().is(Items.GUNPOWDER));
            List<ExperienceOrb> xpOrbs = level.getEntitiesOfClass(ExperienceOrb.class, scan);
            List<AreaEffectCloud> clouds = level.getEntitiesOfClass(AreaEffectCloud.class, scan);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    gunpowderDrops.isEmpty() && xpOrbs.isEmpty() && clouds.isEmpty(),
                    "Must leave zero gunpowder drops, XP orbs, and effect clouds", doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_through_wall_and_gamemodes", timeoutTicks = 80)
    public void silenceCreeperDetonatesThroughSolidWallAndIgnoresCreativeAndSpectator(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 5, -5, 5, Blocks.STONE.defaultBlockState());

        // Solid 1-block-thick cobblestone wall separating x=0 and x=2
        for (int z = -3; z <= 3; z++) {
            for (int y = 0; y <= 3; y++) {
                BlockPos wp = base.offset(1, y, z);
                level.setBlock(wp, Blocks.COBBLESTONE.defaultBlockState(), 3);
                placed.add(wp);
            }
        }

        Creeper silence = spawnSilence(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        silence.setNoAi(true);
        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "SilenceWallBot",
                new Vec3(base.getX() + 2.4, base.getY(), base.getZ() + 0.5),
                GameType.CREATIVE, true);

        List<Entity> cleanupEntities = new ArrayList<>(List.of(silence));
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        // 1. Creative player 1.9 blocks away through wall: MUST NOT detonate
        helper.runAtTickTime(10, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper, silence.isAlive() && !silence.isRemoved(),
                    "Silence must NOT detonate for Creative player", doCleanup);
            bot.asServerPlayer().setGameMode(GameType.SPECTATOR);
        });

        // 2. Spectator player 1.9 blocks away through wall: MUST NOT detonate
        helper.runAtTickTime(20, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper, silence.isAlive() && !silence.isRemoved(),
                    "Silence must NOT detonate for Spectator player", doCleanup);
            ServerPlayer sp = bot.asServerPlayer();
            sp.setGameMode(GameType.SURVIVAL);
            // Re-anchor behind the wall on the stone floor in case Spectator noPhysics drifted downward
            sp.setDeltaMovement(Vec3.ZERO);
            sp.teleportTo(base.getX() + 2.4, base.getY(), base.getZ() + 0.5);
        });

        // 3. Survival player right behind the solid wall (distance = 1.9 <= 2.2): MUST detonate through wall!
        helper.runAtTickTime(40, () -> {
            ServerPlayer sp = bot.asServerPlayer();
            IsDeathTestHelper.assertTrueWithCleanup(helper, silence.isRemoved(),
                    "Silence MUST detonate immediately through a solid wall for Survival player"
                            + " (id=" + silence.getId()
                            + ", tickCount=" + silence.tickCount
                            + ", silencePos=" + silence.position()
                            + ", botPos=" + sp.position()
                            + ", mode=" + sp.gameMode.getGameModeForPlayer()
                            + ", alive=" + sp.isAlive() + ")",
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    level.getBlockState(base.offset(1, 0, 0)).isAir()
                            || level.getBlockState(base.offset(1, 1, 0)).isAir(),
                    "Explosion through wall must blast cobblestone wall open", doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_cross_mob_and_stubs", timeoutTicks = 90)
    public void silenceCreeperResistsFreakCatAndTinyBeeWhileCreeperStubsStayVanilla(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 5, -5, 5, Blocks.STONE.defaultBlockState());

        // Partition wall at x=0 separating FreakCat chamber (x > 0) from TinyBee & stubs chamber (x < 0)
        for (int z = -4; z <= 4; z++) {
            for (int y = 0; y <= 4; y++) {
                BlockPos wp = base.offset(0, y, z);
                level.setBlock(wp, Blocks.STONE.defaultBlockState(), 3);
                placed.add(wp);
            }
        }

        // Chamber A (x > 0): ONLY Silence + FreakCat (so FreakCat cannot target any other mob!)
        Creeper silenceForCat = spawnSilence(level, base.getX() + 4.5, base.getY(), base.getZ() + 0.5);
        silenceForCat.setNoAi(true);
        Cat freakCat = EntityType.CAT.create(level);
        helper.assertTrue(freakCat != null, "Failed to create Cat");
        freakCat.moveTo(base.getX() + 5.4, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(freakCat, level, ModuleRegistry.get(FreakCatModule.ID));

        // Chamber B (x < 0): Silence + TinyBee + Creeper stubs
        Creeper silenceForBee = spawnSilence(level, base.getX() - 3.5, base.getY(), base.getZ() + 0.5);
        silenceForBee.setNoAi(true);
        Bee tinyBee = EntityType.BEE.create(level);
        helper.assertTrue(tinyBee != null, "Failed to create Bee");
        tinyBee.moveTo(base.getX() - 4.3, base.getY() + 0.5, base.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(tinyBee, level, ModuleRegistry.get(TinyBeeModule.ID));

        // Creeper stubs must remain 100% vanilla
        Creeper stub1 = EntityType.CREEPER.create(level);
        Creeper stub2 = EntityType.CREEPER.create(level);
        helper.assertTrue(stub1 != null && stub2 != null, "Failed to create Creeper stubs");
        stub1.moveTo(base.getX() - 7.5, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        stub2.moveTo(base.getX() - 7.5, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        stub1.setNoAi(true);
        stub2.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(stub1, level, ModuleRegistry.get(CreeperStubModule.STUB_1_ID));
        MobModuleSpawnService.spawnWithExplicitModule(stub2, level, ModuleRegistry.get(CreeperStubModule.STUB_2_ID));

        List<Entity> cleanupEntities = new ArrayList<>(
                List.of(silenceForCat, silenceForBee, freakCat, tinyBee, stub1, stub2));
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(16.0));

        for (Creeper stub : List.of(stub1, stub2)) {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(stub.getBbWidth() - 0.6f) < 1e-4f && Math.abs(stub.getBbHeight() - 1.7f) < 1e-4f,
                    "Creeper stub must retain vanilla 0.6 x 1.7 hitbox", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, !stub.isSilent() && stub.isAffectedByPotions(),
                    "Creeper stub must remain audible and potion-affected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    stub.hurt(level.damageSources().magic(), 2.0f) && stub.getHealth() < stub.getMaxHealth(),
                    "Creeper stub must take normal damage", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    stub.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0)) && stub.isCurrentlyGlowing(),
                    "Creeper stub must accept normal potion effects and glow", doCleanup);
        }

        helper.runAtTickTime(40, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silenceForCat.isAlive() && !FreakCatModule.isInCutscene(freakCat),
                    "FreakCat must not grab/kill Silence creeper", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    silenceForBee.isAlive()
                            && silenceForBee.getActiveEffects().isEmpty()
                            && silenceForBee.getHealth() == silenceForBee.getMaxHealth(),
                    "TinyBee must not harm or poison Silence creeper", doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "silence_command_and_nbt", timeoutTicks = 60)
    public void silenceCreeperCommandSpawnAndNbtRoundtripPreserveAllState(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "SilenceCmdBot",
                new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                GameType.CREATIVE, true);
        ServerPlayer player = bot.asServerPlayer();
        player.setYRot(-90.0f);
        player.setXRot(0.0f);

        List<Entity> cleanupEntities = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanupEntities, server, new AABB(base).inflate(14.0));

        CommandSourceStack source = player.createCommandSourceStack().withPermission(0);
        AABB scan = new AABB(base).inflate(10.0);

        for (String modId : List.of(
                SilenceCreeperModule.ID,
                CreeperStubModule.STUB_1_ID,
                CreeperStubModule.STUB_2_ID
        )) {
            int res = server.getCommands().performPrefixedCommand(
                    source, "isdeath spawn minecraft:creeper " + modId);
            List<Creeper> found = level.getEntitiesOfClass(Creeper.class, scan, Entity::isAlive);
            IsDeathTestHelper.assertTrueWithCleanup(helper, res == 1 && found.size() == 1,
                    "Command /isdeath spawn minecraft:creeper " + modId + " failed: res=" + res
                            + " count=" + found.size(),
                    doCleanup);
            Creeper spawned = found.get(0);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    spawned instanceof IsDeathMobData data && modId.equals(data.isdeath$getModuleId()),
                    "Spawned creeper module mismatch for " + modId, doCleanup);

            if (SilenceCreeperModule.ID.equals(modId)) {
                CompoundTag saved = new CompoundTag();
                spawned.saveWithoutId(saved);
                spawned.discard();

                Creeper reloaded = EntityType.CREEPER.create(level);
                helper.assertTrue(reloaded != null, "Failed to create reloaded Creeper");
                reloaded.load(saved);
                level.addFreshEntity(reloaded);
                cleanupEntities.add(reloaded);

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        SilenceCreeperModule.isSilenceCreeper(reloaded)
                                && reloaded.isSilent()
                                && Math.abs(reloaded.getBbHeight() - SilenceCreeperMath.TARGET_HEIGHT) < 1e-4f
                                && !reloaded.hurt(level.damageSources().magic(), 50.0f),
                        "Reloaded Silence creeper must keep module, silence, 0.6x2.0 hitbox, and invulnerability",
                        doCleanup);
                reloaded.discard();
            } else {
                spawned.discard();
            }
        }

        doCleanup.run();
        helper.succeed();
    }
}
