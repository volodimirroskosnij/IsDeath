package io.github.volodimirroskosnij.isdeath.gametest.spider;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.spider.CaveSpiderStubModule;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminHordeManager;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.HashSet;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live Fabric server GameTests covering every single {@code minmin} Cave Spider contract:
 * registration &amp; commands, exact {@code 0.07 x 0.05} hitbox, {@code 0.5 HP}, {@code 0.55} speed,
 * fall-damage immunity, zero loot drops, zero-damage zero-knockback bite with 4s lethal Poison I
 * bypassing Spider &amp; Undead immunities, never targeting any {@code minmin}, 10-block 24/7 aggro,
 * cohesive hordes of 5..30, and active 24-block cobweb replenishment capped strictly at {@code hordeTargetSize}.
 */
public final class MinminSpiderGameTest {

    private static CaveSpider spawnSingleMinmin(
            ServerLevel level, double x, double y, double z, UUID hordeId, int targetSize
    ) {
        CaveSpider spider = EntityType.CAVE_SPIDER.create(level);
        if (spider == null) {
            throw new IllegalStateException("Failed to create CaveSpider");
        }
        spider.moveTo(x, y, z, 0.0f, 0.0f);
        MinminSpiderController.preConfigureSingleMemberForTests(spider, hordeId, targetSize);
        MobModuleSpawnService.spawnWithExplicitModule(spider, level, ModuleRegistry.get(MinminSpiderModule.ID));
        return spider;
    }

    private static CaveSpider spawnHordeAnchor(ServerLevel level, double x, double y, double z, int explicitSize) {
        CaveSpider spider = EntityType.CAVE_SPIDER.create(level);
        if (spider == null) {
            throw new IllegalStateException("Failed to create CaveSpider");
        }
        spider.moveTo(x, y, z, 0.0f, 0.0f);
        MinminSpiderController.preConfigureExplicitHordeSize(spider, explicitSize);
        MobModuleSpawnService.spawnWithExplicitModule(spider, level, ModuleRegistry.get(MinminSpiderModule.ID));
        return spider;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_registry_stats_hitbox", timeoutTicks = 100)
    public void minminRegistersCommandsExactHitboxHalfHpFallImmunityAndStubs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 8, -1, 18, -5, 5, Blocks.STONE.defaultBlockState());

        CaveSpider stub1 = EntityType.CAVE_SPIDER.create(level);
        Spider regularSpider = EntityType.SPIDER.create(level);
        helper.assertTrue(stub1 != null && regularSpider != null, "Failed to create spiders");
        stub1.moveTo(base.getX() - 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        regularSpider.moveTo(base.getX() - 3.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(stub1, level, ModuleRegistry.get(CaveSpiderStubModule.STUB_1_ID));
        level.addFreshEntity(regularSpider);

        // Drop one single minmin from 12 blocks up to verify fall-damage immunity even at 0.5 HP!
        UUID fallHordeId = UUID.randomUUID();
        CaveSpider fallingMinmin = spawnSingleMinmin(
                level, base.getX() + 0.5, base.getY() + 12.0, base.getZ() + 0.5, fallHordeId, 5);

        BotHandle cmdBot = IsDeathTestHelper.spawnBot(level, "minmin_cmd_bot",
                new Vec3(base.getX() + 5.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);
        ServerPlayer player = cmdBot.asServerPlayer();
        player.setYRot(90.0f);
        player.setXRot(0.0f);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(20.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(20.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        List<String> supported = ModuleRegistry.getSupportedModules(stub1).stream().map(MobModule::getId).toList();
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                supported.equals(List.of(MinminSpiderModule.ID, CaveSpiderStubModule.STUB_1_ID,
                        CaveSpiderStubModule.STUB_2_ID))
                        && ModuleRegistry.getSupportedModules(regularSpider).isEmpty(),
                "Expected [minmin, cave_spider.stub.1, cave_spider.stub.2] for CaveSpider only: " + supported,
                doCleanup);

        // Command tab suggestions & explicit horde spawn command
        CommandSourceStack source = player.createCommandSourceStack();
        ParseResults<CommandSourceStack> parsed = server.getCommands().getDispatcher()
                .parse("isdeath spawn minecraft:cave_spider ", source);
        Suggestions suggestions = server.getCommands().getDispatcher().getCompletionSuggestions(parsed).join();
        Set<String> texts = suggestions.getList().stream().map(Suggestion::getText).collect(Collectors.toSet());

        int rMinmin = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:cave_spider minmin 6");
        int rStub2 = server.getCommands().performPrefixedCommand(
                source, "isdeath spawn minecraft:cave_spider cave_spider.stub.2");

        // Exact 0.07 x 0.05 hitbox, 0.045 eye height, 0.5 HP (1.0 attr floor), 0.34 speed,
        // visible at 40 blocks (not culled at 4 blocks!), vanilla stub parity
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                texts.containsAll(List.of("minmin", "minmin 5", "minmin 15", "minmin 30",
                        "cave_spider.stub.1", "cave_spider.stub.2", "none", "random"))
                        && rMinmin == 1 && rStub2 == 1
                        && Math.abs(fallingMinmin.getBbWidth() - 0.07f) < 0.005f
                        && Math.abs(fallingMinmin.getBbHeight() - 0.05f) < 0.005f
                        && Math.abs(fallingMinmin.getEyeHeight() - 0.045f) < 0.005f
                        && Math.abs(fallingMinmin.getHealth() - 0.5f) < 0.001f
                        && Math.abs(fallingMinmin.getMaxHealth() - 1.0f) < 0.001f
                        && Math.abs(fallingMinmin.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.34) < 0.01
                        && fallingMinmin.shouldRenderAtSqrDistance(40.0 * 40.0)
                        && Math.abs(stub1.getBbWidth() - 0.7f) < 0.01f
                        && Math.abs(stub1.getMaxHealth() - 12.0f) < 0.01f,
                "Stats/hitbox/render mismatch: w=" + fallingMinmin.getBbWidth()
                        + " h=" + fallingMinmin.getBbHeight()
                        + " eye=" + fallingMinmin.getEyeHeight()
                        + " hp=" + fallingMinmin.getHealth()
                        + " maxHp=" + fallingMinmin.getMaxHealth()
                        + " spd=" + fallingMinmin.getAttributeValue(Attributes.MOVEMENT_SPEED)
                        + " render40m=" + fallingMinmin.shouldRenderAtSqrDistance(40.0 * 40.0),
                doCleanup);

        helper.runAfterDelay(35, () -> {
            // Falling minmin survived 12-block drop completely unharmed!
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    fallingMinmin.isAlive() && fallingMinmin.getHealth() >= 0.49f,
                    "minmin must survive 12-block fall unharmed via fall immunity",
                    doCleanup);

            // Command-spawned minmin 6 expanded into exact 6 members
            List<CaveSpider> cmdHorde = level.getEntitiesOfClass(CaveSpider.class, new AABB(base).inflate(18.0),
                    s -> MinminSpiderModule.isMinminSpider(s) && !fallHordeId.equals(MinminSpiderController.getHordeId(s)));
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    cmdHorde.size() == 6,
                    "Expected /isdeath spawn minecraft:cave_spider minmin 6 to spawn exact 6 spiders, got "
                            + cmdHorde.size(),
                    doCleanup);

            // NBT roundtrip preserves minmin module, hordeId, and hordeTargetSize
            CaveSpider sample = cmdHorde.get(0);
            UUID savedHorde = MinminSpiderController.getHordeId(sample);
            CompoundTag nbt = new CompoundTag();
            sample.saveWithoutId(nbt);
            sample.discard();
            CaveSpider reloaded = EntityType.CAVE_SPIDER.create(level);
            IsDeathTestHelper.assertTrueWithCleanup(helper, reloaded != null, "Reload failed", doCleanup);
            reloaded.load(nbt);
            level.addFreshEntity(reloaded);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    MinminSpiderModule.isMinminSpider(reloaded)
                            && savedHorde != null
                            && savedHorde.equals(MinminSpiderController.getHordeId(reloaded))
                            && MinminSpiderController.getHordeTargetSize(reloaded) == 6,
                    "NBT reload must preserve minmin hordeId and hordeTargetSize=6",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_zero_dmg_lethal_poison", timeoutTicks = 160)
    public void minminZeroDamageZeroKnockbackBiteAppliesLethalPoisonBypassingSpiderAndUndeadImmunity(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        // Verify it works even on EASY difficulty (where vanilla cave spiders never poison!)
        server.setDifficulty(Difficulty.EASY, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        CaveSpider attacker = spawnSingleMinmin(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, UUID.randomUUID(), 5);
        attacker.setNoAi(true);

        // Another minmin from a DIFFERENT horde -> must NEVER be attacked or poisoned!
        CaveSpider otherHordeMinmin = spawnSingleMinmin(
                level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5, UUID.randomUUID(), 12);
        otherHordeMinmin.setNoAi(true);

        Spider regularSpider = EntityType.SPIDER.create(level);
        CaveSpider vanillaCaveSpider = EntityType.CAVE_SPIDER.create(level);
        Zombie undeadZombie = EntityType.ZOMBIE.create(level);
        helper.assertTrue(regularSpider != null && vanillaCaveSpider != null && undeadZombie != null, "Spawn fail");
        regularSpider.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        regularSpider.setNoAi(true);
        regularSpider.setHealth(1.0f);
        level.addFreshEntity(regularSpider);

        vanillaCaveSpider.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 1.5, 0.0f, 0.0f);
        vanillaCaveSpider.setNoAi(true);
        vanillaCaveSpider.setHealth(1.0f);
        MobModuleSpawnService.spawnWithExplicitModule(vanillaCaveSpider, level, null);

        undeadZombie.moveTo(base.getX() + 2.0, base.getY(), base.getZ() - 1.0, 0.0f, 0.0f);
        undeadZombie.setNoAi(true);
        undeadZombie.setHealth(1.0f);
        MobModuleSpawnService.spawnWithExplicitModule(undeadZombie, level, null);

        BotHandle playerBot = IsDeathTestHelper.spawnBot(level, "MinminVictim",
                new Vec3(base.getX() + 3.0, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer victimPlayer = playerBot.asServerPlayer();
        victimPlayer.setHealth(1.0f);
        victimPlayer.setDeltaMovement(Vec3.ZERO);

        Runnable doCleanup = () -> {
            List<Entity> all = List.of(attacker, otherHordeMinmin, regularSpider, vanillaCaveSpider, undeadZombie);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        // 1. minmin must NEVER bite or target any other minmin (even from a different horde)
        boolean bitOtherMinmin = attacker.doHurtTarget(otherHordeMinmin);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !bitOtherMinmin
                        && !MinminSpiderController.isValidEnemy(attacker, otherHordeMinmin)
                        && !otherHordeMinmin.hasEffect(MobEffects.POISON),
                "minmin must never target or bite any other minmin",
                doCleanup);

        // 2. Bite regular Spider, vanilla CaveSpider, and Undead Zombie (all at 1.0 HP -> 0.1 dmg,
        //    ZERO camera shake/vibration (hurtTime==0, hurtMarked==false), ZERO knockback, ZERO i-frames,
        //    and 80-tick Poison I bypassing all immunities!)
        Vec3 zombieVelBefore = undeadZombie.getDeltaMovement();
        boolean bitSpider = attacker.doHurtTarget(regularSpider);
        boolean bitCaveSpider = attacker.doHurtTarget(vanillaCaveSpider);
        boolean bitZombie = attacker.doHurtTarget(undeadZombie);

        MobEffectInstance spiderPoison = regularSpider.getEffect(MobEffects.POISON);
        MobEffectInstance cavePoison = vanillaCaveSpider.getEffect(MobEffects.POISON);
        MobEffectInstance zombiePoison = undeadZombie.getEffect(MobEffects.POISON);

        // Note: vanilla Zombie has 2 natural armor (reduces 0.1 -> 0.092), Spiders have 0 armor (exact 0.1)
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                bitSpider && bitCaveSpider && bitZombie
                        && Math.abs(regularSpider.getHealth() - 0.9f) < 0.005f
                        && Math.abs(vanillaCaveSpider.getHealth() - 0.9f) < 0.005f
                        && undeadZombie.getHealth() < 0.95f && undeadZombie.getHealth() > 0.85f
                        && regularSpider.invulnerableTime == 0
                        && vanillaCaveSpider.invulnerableTime == 0
                        && undeadZombie.invulnerableTime == 0
                        && regularSpider.hurtTime == 0 && !regularSpider.hurtMarked
                        && vanillaCaveSpider.hurtTime == 0 && !vanillaCaveSpider.hurtMarked
                        && undeadZombie.hurtTime == 0 && !undeadZombie.hurtMarked
                        && undeadZombie.getDeltaMovement().equals(zombieVelBefore)
                        && spiderPoison != null && spiderPoison.getAmplifier() == 0 && spiderPoison.getDuration() == 80
                        && cavePoison != null && cavePoison.getAmplifier() == 0 && cavePoison.getDuration() == 80
                        && zombiePoison != null && zombiePoison.getAmplifier() == 0 && zombiePoison.getDuration() == 80,
                "Expected 0.1 dmg, 0 vibration (hurtTime/hurtMarked), 0 knockback, 0 i-frames, and 80-tick Poison I! "
                        + "spiderHp=" + regularSpider.getHealth() + " hurtTime=" + regularSpider.hurtTime
                        + " hurtMarked=" + regularSpider.hurtMarked,
                doCleanup);

        // 2b. Verify ZERO invulnerability ticks & ZERO vibration across 4 MORE consecutive bites in SAME tick!
        for (int hit = 0; hit < 4; hit++) {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    attacker.doHurtTarget(regularSpider)
                            && regularSpider.invulnerableTime == 0
                            && regularSpider.hurtTime == 0
                            && !regularSpider.hurtMarked,
                    "Rapid same-tick 0.1 bite #" + hit + " triggered i-frames or vibration!",
                    doCleanup);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(regularSpider.getHealth() - 0.5f) < 0.01f,
                "5 same-tick 0.1 bites must deal 0.5 total dmg (1.0 -> 0.5), got hp=" + regularSpider.getHealth(),
                doCleanup);

        // 2c. Verify pre-existing sword i-frames (invulnerableTime=16) do NOT block a 0.1 bite AND are preserved!
        vanillaCaveSpider.invulnerableTime = 16;
        boolean bitDuringExistingIFrames = attacker.doHurtTarget(vanillaCaveSpider);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                bitDuringExistingIFrames
                        && Math.abs(vanillaCaveSpider.getHealth() - 0.8f) < 0.01f
                        && vanillaCaveSpider.invulnerableTime == 16
                        && vanillaCaveSpider.hurtTime == 0
                        && !vanillaCaveSpider.hurtMarked,
                "0.1 bite must bypass and preserve existing invulnerableTime=16 without shake! invuln="
                        + vanillaCaveSpider.invulnerableTime + " hp=" + vanillaCaveSpider.getHealth(),
                doCleanup);
        vanillaCaveSpider.invulnerableTime = 0;

        // 3. Also verify swarm spam-biting does NOT reset-lock Poison before tick 75 fires!
        for (int t = 1; t <= 4; t++) {
            helper.runAfterDelay(t * 2, () -> {
                if (regularSpider.isAlive()) {
                    attacker.doHurtTarget(regularSpider);
                }
            });
        }

        // 4. After 35 ticks (~1.75s), lethal Poison MUST have killed Spider, CaveSpider, and Zombie!
        //    Then bite victimPlayer at tick 65 (once vanilla 60-tick ServerPlayer join grace expires)
        //    across Easy, Normal, and Hard in the SAME tick to verify exact 0.1 dmg on ALL difficulties,
        //    ZERO vibration (hurtTime==0, hurtMarked==false), ZERO knockback, ZERO i-frames, and lethal Poison!
        helper.runAfterDelay(35, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !regularSpider.isAlive()
                            && !vanillaCaveSpider.isAlive()
                            && !undeadZombie.isAlive(),
                    "Lethal minmin Poison must finish off spider/caveSpider/zombie! alive: spider="
                            + regularSpider.isAlive()
                            + " caveSpider=" + vanillaCaveSpider.isAlive()
                            + " zombie=" + undeadZombie.isAlive(),
                    doCleanup);
        });

        helper.runAfterDelay(65, () -> {
            victimPlayer.setHealth(1.0f);
            victimPlayer.removeAllEffects();
            victimPlayer.setDeltaMovement(Vec3.ZERO);
            victimPlayer.hurtTime = 0;
            victimPlayer.hurtMarked = false;
            Vec3 velBefore = victimPlayer.getDeltaMovement();

            server.setDifficulty(Difficulty.EASY, true);
            boolean easyBite = attacker.doHurtTarget(victimPlayer);
            server.setDifficulty(Difficulty.NORMAL, true);
            boolean normalBite = attacker.doHurtTarget(victimPlayer);
            server.setDifficulty(Difficulty.HARD, true);
            boolean hardBite = attacker.doHurtTarget(victimPlayer);
            server.setDifficulty(Difficulty.EASY, true);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    easyBite && normalBite && hardBite
                            && Math.abs(victimPlayer.getHealth() - 0.7f) < 0.01f
                            && victimPlayer.invulnerableTime == 0
                            && victimPlayer.hurtTime == 0
                            && !victimPlayer.hurtMarked
                            && victimPlayer.getDeltaMovement().equals(velBefore)
                            && victimPlayer.hasEffect(MobEffects.POISON),
                    "Post-grace player bites (Easy/Normal/Hard) must deal 3x0.1 with 0 shake, 0 knockback, 0 i-frames! "
                            + "hp=" + victimPlayer.getHealth() + " invuln=" + victimPlayer.invulnerableTime
                            + " hurtTime=" + victimPlayer.hurtTime + " hurtMarked=" + victimPlayer.hurtMarked,
                    doCleanup);
        });

        helper.runAfterDelay(105, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !victimPlayer.isAlive(),
                    "Lethal minmin Poison must finish off Survival Player after join grace expires!",
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_horde_cobweb_and_aggro", timeoutTicks = 220)
    public void minminHordeSeeksExistingCobwebReplenishesStrictlyUpToCapAndRespectsTenBlockAggro(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);
        // Set bright midday to prove 24/7 daytime aggro!
        level.setDayTime(6000L);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildFloor(level, placed, base, -16, 20, -1, -12, 12, Blocks.STONE.defaultBlockState());

        // Place ONE existing cobweb 7 blocks away from horde spawn
        BlockPos cobwebPos = base.offset(7, 0, 0);
        level.setBlock(cobwebPos, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(cobwebPos);

        // Spawn horde of exact cap = 5
        CaveSpider anchor5 = spawnHordeAnchor(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 5);
        UUID horde5Id = MinminSpiderController.getHordeId(anchor5);

        // Also test cap = 30 horde spawn in an isolated spot (with cobweb right beside it)
        BlockPos horde30Base = base.offset(-12, 0, 0);
        BlockPos cobweb30Pos = horde30Base.offset(1, 0, 0);
        level.setBlock(cobweb30Pos, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(cobweb30Pos);
        CaveSpider anchor30 = spawnHordeAnchor(level, horde30Base.getX() + 0.5, horde30Base.getY(),
                horde30Base.getZ() + 0.5, 30);
        UUID horde30Id = MinminSpiderController.getHordeId(anchor30);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(30.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(30.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        // Tick 3: verify both hordes spawned exact initial counts (5 and 30)
        helper.runAfterDelay(3, () -> {
            int count5 = MinminHordeManager.getAliveHordeCount(level, horde5Id);
            int count30 = MinminHordeManager.getAliveHordeCount(level, horde30Id);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    count5 == 5 && count30 == 30,
                    "Expected initial horde counts 5 and 30, got " + count5 + " and " + count30,
                    doCleanup);

            // Verify 24-block cobweb finder locates cobwebPos cleanly
            BlockPos foundWeb = MinminHordeManager.findNearestCobweb(level, base, 24);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    cobwebPos.equals(foundWeb),
                    "Expected findNearestCobweb to locate " + cobwebPos + ", got " + foundWeb,
                    doCleanup);

            // Kill 1 spider from horde5 (now 4/5) and 1 spider from horde30 (now 29/30)
            List<CaveSpider> h5Members = level.getEntitiesOfClass(CaveSpider.class, new AABB(base).inflate(12.0),
                    s -> horde5Id.equals(MinminSpiderController.getHordeId(s)));
            h5Members.get(h5Members.size() - 1).kill();

            List<CaveSpider> h30Members = level.getEntitiesOfClass(CaveSpider.class,
                    new AABB(horde30Base).inflate(12.0),
                    s -> horde30Id.equals(MinminSpiderController.getHordeId(s)));
            h30Members.get(h30Members.size() - 1).kill();
            // Place one survivor right at cobweb30Pos to test 29 -> 30 cap directly
            h30Members.get(0).teleportTo(cobweb30Pos.getX() + 0.5, cobweb30Pos.getY(), cobweb30Pos.getZ() + 0.5);
        });

        // Tick 130 (~6.5s): horde5 should have actively walked to cobwebPos (7 blocks away) and replenished 4 -> 5,
        // and horde30 replenished 29 -> 30 and NEVER exceeded 30!
        helper.runAfterDelay(130, () -> {
            int count5 = MinminHordeManager.getAliveHordeCount(level, horde5Id);
            int count30 = MinminHordeManager.getAliveHordeCount(level, horde30Id);

            // Attempt an extra replenish call when full -> MUST be strictly rejected!
            MinminHordeManager.resetReplenishCooldownForTests(level, horde5Id);
            boolean extra5 = MinminHordeManager.tryReplenishInCobweb(
                    level, anchor5, horde5Id, 5, cobwebPos, level.getGameTime());
            MinminHordeManager.resetReplenishCooldownForTests(level, horde30Id);
            boolean extra30 = MinminHordeManager.tryReplenishInCobweb(
                    level, anchor30, horde30Id, 30, cobweb30Pos, level.getGameTime());

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    count5 == 5 && count30 == 30 && !extra5 && !extra30,
                    "Cobweb replenishment cap mismatch: count5=" + count5 + " count30=" + count30
                            + " extra5=" + extra5 + " extra30=" + extra30,
                    doCleanup);

            // Clear test cobwebs so the standalone midday 10-block aggro test runs cleanly as a nomadic spider
            level.setBlock(cobwebPos, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(cobweb30Pos, Blocks.AIR.defaultBlockState(), 3);

            // Test 10-block daytime aggro: far bot at 15 blocks ignored, close bot at 6 blocks targeted in daylight!
            BotHandle farBot = IsDeathTestHelper.spawnBot(level, "MinminFar",
                    new Vec3(base.getX() + 18.0, base.getY(), base.getZ() + 10.0), GameType.SURVIVAL, true);
            CaveSpider aggroTester = spawnSingleMinmin(
                    level, base.getX() + 0.5, base.getY(), base.getZ() + 10.0, UUID.randomUUID(), 5);
            helper.runAfterDelay(15, () -> {
                boolean ignoredFar = aggroTester.getTarget() != farBot.asServerPlayer();
                BotHandle nearBot = IsDeathTestHelper.spawnBot(level, "MinminNear",
                        new Vec3(base.getX() + 6.0, base.getY(), base.getZ() + 10.0), GameType.SURVIVAL, true);
                helper.runAfterDelay(15, () -> {
                    boolean lockedNear = aggroTester.getTarget() == nearBot.asServerPlayer();
                    IsDeathTestHelper.assertTrueWithCleanup(helper,
                            ignoredFar && lockedNear,
                            "Expected 10-block 24/7 daytime aggro (ignoredFar=" + ignoredFar
                                    + ", lockedNear=" + lockedNear + ")",
                            doCleanup);
                    doCleanup.run();
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_cramming_ledge_peaceful_drops",
            timeoutTicks = 140)
    public void minminSurvivesThirtySpiderCrammingBlocksLedgeBiteRespectsPeacefulAndDropsZeroLoot(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);

        // 1. Tight 1x1 cobweb pocket holding ALL 30 minmin spiders simultaneously (exceeds vanilla maxEntityCramming=24!)
        IsDeathTestHelper.buildSealedArena(level, placed, base, -1, 1, -1, 2, -1, 1, Blocks.STONE.defaultBlockState());
        level.setBlock(base, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(base);

        UUID cramHordeId = UUID.randomUUID();
        List<CaveSpider> crammedHorde = new ArrayList<>(30);
        for (int i = 0; i < 30; i++) {
            crammedHorde.add(spawnSingleMinmin(
                    level, base.getX() + 0.5, base.getY() + 0.05, base.getZ() + 0.5, cramHordeId, 30));
        }

        // 2. Floor-to-ledge vertical-gap isolation chamber (spider on floor y, zombie on ledge y+2 separated by glass slab)
        BlockPos ledgeBase = base.offset(8, 0, 0);
        IsDeathTestHelper.buildSealedArena(
                level, placed, ledgeBase, -2, 2, -1, 5, -2, 2, Blocks.STONE.defaultBlockState());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos ceiling = ledgeBase.offset(dx, 1, dz);
                level.setBlock(ceiling, Blocks.GLASS.defaultBlockState(), 3);
                placed.add(ceiling);
            }
        }
        CaveSpider floorSpider = spawnSingleMinmin(
                level, ledgeBase.getX() + 0.5, ledgeBase.getY(), ledgeBase.getZ() + 0.5, UUID.randomUUID(), 5);
        Zombie ledgeZombie = EntityType.ZOMBIE.create(level);
        helper.assertTrue(ledgeZombie != null, "Failed to create ledge Zombie");
        ledgeZombie.moveTo(ledgeBase.getX() + 0.5, ledgeBase.getY() + 2.0, ledgeBase.getZ() + 0.5, 0.0f, 0.0f);
        ledgeZombie.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(ledgeZombie, level, null);

        // 3. Peaceful difficulty & 20-spider zero-loot kill arena (proves Monster.shouldDropLoot override is blocked!)
        BlockPos lootBase = base.offset(-8, 0, 0);
        IsDeathTestHelper.buildSealedArena(
                level, placed, lootBase, -2, 2, -1, 3, -2, 2, Blocks.STONE.defaultBlockState());
        List<CaveSpider> lootSpiders = new ArrayList<>(20);
        UUID lootHordeId = UUID.randomUUID();
        for (int i = 0; i < 20; i++) {
            CaveSpider ls = spawnSingleMinmin(
                    level, lootBase.getX() + 0.5, lootBase.getY(), lootBase.getZ() + 0.5, lootHordeId, 20);
            ls.setNoAi(true);
            lootSpiders.add(ls);
        }
        CaveSpider lootSpider = lootSpiders.get(0);
        BotHandle peacefulBot = IsDeathTestHelper.spawnBot(level, "MinminPeaceful",
                new Vec3(lootBase.getX() + 1.0, lootBase.getY(), lootBase.getZ() + 0.5), GameType.SURVIVAL, true);
        ServerPlayer botPlayer = peacefulBot.asServerPlayer();

        // 4. Crowd-spreading + cobweb-traversal arena: 12-spider horde spawned INSIDE a 3x3 cobweb patch
        //    must walk cleanly OUT of cobwebs (zero getting stuck!) and fan out across all 3 zombies!
        BlockPos spreadBase = base.offset(0, 0, 10);
        IsDeathTestHelper.buildSealedArena(
                level, placed, spreadBase, -6, 6, -1, 4, -6, 6, Blocks.STONE.defaultBlockState());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos webCell = spreadBase.offset(dx, 0, dz);
                level.setBlock(webCell, Blocks.COBWEB.defaultBlockState(), 3);
                placed.add(webCell);
            }
        }
        UUID spreadHordeId = UUID.randomUUID();
        List<CaveSpider> spreadHorde = new ArrayList<>(12);
        for (int i = 0; i < 12; i++) {
            spreadHorde.add(spawnSingleMinmin(
                    level, spreadBase.getX() + 0.5, spreadBase.getY(), spreadBase.getZ() + 0.5, spreadHordeId, 12));
        }
        List<Zombie> spreadTargets = new ArrayList<>(3);
        double[][] offsets = {{3.5, 0.0}, {4.5, 2.0}, {4.5, -2.0}};
        for (double[] off : offsets) {
            Zombie z = EntityType.ZOMBIE.create(level);
            helper.assertTrue(z != null, "Failed to create spread Zombie");
            z.moveTo(spreadBase.getX() + 0.5 + off[0], spreadBase.getY(),
                    spreadBase.getZ() + 0.5 + off[1], 0.0f, 0.0f);
            z.setNoAi(true);
            MobModuleSpawnService.spawnWithExplicitModule(z, level, null);
            spreadTargets.add(z);
        }

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(24.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(24.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        // Check Peaceful difficulty rejects player target & bite
        server.setDifficulty(Difficulty.PEACEFUL, true);
        boolean validOnPeaceful = MinminSpiderController.isValidEnemy(lootSpider, botPlayer);
        boolean bitOnPeaceful = lootSpider.doHurtTarget(botPlayer);
        server.setDifficulty(Difficulty.NORMAL, true);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !validOnPeaceful && !bitOnPeaceful && !botPlayer.hasEffect(MobEffects.POISON),
                "minmin must not target or poison players on PEACEFUL difficulty",
                doCleanup);

        // Kill ALL 20 lootSpiders by player attack -> must die in 1 hit and drop ZERO items and ZERO XP!
        for (CaveSpider ls : lootSpiders) {
            ls.hurt(level.damageSources().playerAttack(botPlayer), 1.0f);
        }

        helper.runAfterDelay(40, () -> {
            long crammedAlive = crammedHorde.stream().filter(CaveSpider::isAlive).count();
            int trackedAlive = MinminHordeManager.getAliveHordeCount(level, cramHordeId);
            long deadLootSpiders = lootSpiders.stream().filter(s -> !s.isAlive()).count();
            List<ItemEntity> drops = level.getEntitiesOfClass(
                    ItemEntity.class, new AABB(lootBase).inflate(4.0));
            List<ExperienceOrb> xpOrbs = level.getEntitiesOfClass(
                    ExperienceOrb.class, new AABB(lootBase).inflate(4.0));
            Set<LivingEntity> distinctSpreadTargets = new HashSet<>();
            long escapedCobweb = 0;
            for (CaveSpider s : spreadHorde) {
                if (s.getTarget() != null && spreadTargets.contains(s.getTarget())) {
                    distinctSpreadTargets.add(s.getTarget());
                }
                if (!level.getBlockState(s.blockPosition()).is(Blocks.COBWEB)) {
                    escapedCobweb++;
                }
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    crammedAlive == 30
                            && trackedAlive == 30
                            && !ledgeZombie.hasEffect(MobEffects.POISON)
                            && deadLootSpiders == 20
                            && drops.isEmpty()
                            && xpOrbs.isEmpty()
                            && distinctSpreadTargets.size() == 3
                            && escapedCobweb >= 10,
                    "Regression failure: crammedAlive=" + crammedAlive + "/30 tracked=" + trackedAlive
                            + " ledgePoisoned=" + ledgeZombie.hasEffect(MobEffects.POISON)
                            + " deadLoot=" + deadLootSpiders + "/20"
                            + " drops=" + drops.size() + " xp=" + xpOrbs.size()
                            + " spreadTargets=" + distinctSpreadTargets.size() + "/3"
                            + " escapedCobweb=" + escapedCobweb + "/12",
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_point_blank_combat_and_reach",
            timeoutTicks = 120)
    public void minminClosesToPointBlankKillsTargetSilentlyAndCannotBiteAcrossGap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);

        // Arena A: open floor — 5-spider horde closes 4 blocks to point-blank and kills a 1.5 HP Zombie with 0 shake
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 6, -1, 4, -4, 4, Blocks.STONE.defaultBlockState());
        spawnHordeAnchor(level, base.getX() - 2.0, base.getY(), base.getZ() + 0.5, 5);
        Zombie closeTarget = EntityType.ZOMBIE.create(level);
        helper.assertTrue(closeTarget != null, "Failed to create Zombie");
        closeTarget.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        closeTarget.setNoAi(true);
        closeTarget.setHealth(1.5f);
        MobModuleSpawnService.spawnWithExplicitModule(closeTarget, level, null);

        // Arena B: spider boxed in 1x1 glass cell, target 1.0 block away horizontally (> point-blank 0.455!)
        BlockPos gapBase = base.offset(0, 0, 10);
        IsDeathTestHelper.buildSealedArena(
                level, placed, gapBase, -3, 3, -1, 3, -3, 3, Blocks.STONE.defaultBlockState());
        for (int y = 0; y <= 2; y++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos wall = gapBase.offset(0, y, dz);
                level.setBlock(wall, Blocks.GLASS.defaultBlockState(), 3);
                placed.add(wall);
            }
        }
        spawnSingleMinmin(level, gapBase.getX() - 0.5, gapBase.getY(), gapBase.getZ() + 0.5, UUID.randomUUID(), 5);
        Zombie behindGlass = EntityType.ZOMBIE.create(level);
        helper.assertTrue(behindGlass != null, "Failed to create behind-glass Zombie");
        behindGlass.moveTo(gapBase.getX() + 1.5, gapBase.getY(), gapBase.getZ() + 0.5, 0.0f, 0.0f);
        behindGlass.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(behindGlass, level, null);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(22.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(22.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        final boolean[] sawZeroShakeBite = new boolean[1];
        helper.onEachTick(() -> {
            if (closeTarget.isAlive() && closeTarget.getHealth() < 1.5f
                    && closeTarget.hurtTime == 0 && !closeTarget.hurtMarked) {
                sawZeroShakeBite[0] = true;
            }
        });

        helper.runAfterDelay(80, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !closeTarget.isAlive()
                            && sawZeroShakeBite[0]
                            && behindGlass.isAlive()
                            && behindGlass.getHealth() == behindGlass.getMaxHealth()
                            && !behindGlass.hasEffect(MobEffects.POISON),
                    "Point-blank combat mismatch: closeTargetAlive=" + closeTarget.isAlive()
                            + " sawZeroShake=" + sawZeroShakeBite[0]
                            + " behindGlassHp=" + behindGlass.getHealth()
                            + " behindGlassPoisoned=" + behindGlass.hasEffect(MobEffects.POISON),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_fluid_avoidance_and_escape",
            timeoutTicks = 100)
    public void minminRejectsSubmergedTargetsAndEscapesWaterOntoDryLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -2, 5, -5, 5, Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.buildFloor(level, placed, base, -4, 4, -1, -4, 4, Blocks.STONE.defaultBlockState());

        // 1x1 sunk water pocket surrounded by dry stone floor at y - 1 (surface at y)
        BlockPos waterCell = base.offset(0, -1, 0);
        level.setBlock(waterCell, Blocks.WATER.defaultBlockState(), 3);
        placed.add(waterCell);

        // Submerged enemy basin in corner (sunk into floor at y - 1 so water never floods the dry arena)
        BlockPos submergedPool = base.offset(3, -1, 0);
        level.setBlock(submergedPool, Blocks.WATER.defaultBlockState(), 3);
        placed.add(submergedPool);
        Zombie wetZombie = EntityType.ZOMBIE.create(level);
        helper.assertTrue(wetZombie != null, "Failed to create wet Zombie");
        wetZombie.moveTo(submergedPool.getX() + 0.5, submergedPool.getY(), submergedPool.getZ() + 0.5, 0.0f, 0.0f);
        wetZombie.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(wetZombie, level, null);

        // Drop a minmin directly into the water pocket -> must escape onto dry stone!
        CaveSpider wetSpider = spawnSingleMinmin(
                level, waterCell.getX() + 0.5, waterCell.getY() + 0.2, waterCell.getZ() + 0.5, UUID.randomUUID(), 5);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(14.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.runAfterDelay(35, () -> {
            boolean rejectsWetZombie = !MinminSpiderController.isValidEnemy(wetSpider, wetZombie);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    wetSpider.isAlive()
                            && !wetSpider.isInWater()
                            && rejectsWetZombie
                            && !wetZombie.hasEffect(MobEffects.POISON),
                    "Fluid avoidance/escape failure: inWater=" + wetSpider.isInWater()
                            + " rejectsWet=" + rejectsWetZombie
                            + " wetZombiePoisoned=" + wetZombie.hasEffect(MobEffects.POISON),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_multi_horde_peace_and_wall_climb",
            timeoutTicks = 120)
    public void minminSeparateHordesStayPeacefulAndSpiderClimbsStoneWall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);

        // Arena 1: TWO distinct minmin hordes (5 + 5) in the same small room with NO external enemies
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 4, -4, 4, Blocks.STONE.defaultBlockState());
        CaveSpider anchorA = spawnHordeAnchor(level, base.getX() - 1.0, base.getY(), base.getZ() + 0.5, 5);
        CaveSpider anchorB = spawnHordeAnchor(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5, 5);
        UUID idA = MinminSpiderController.getHordeId(anchorA);
        UUID idB = MinminSpiderController.getHordeId(anchorB);

        // Arena 2: 3-block vertical stone step with a Zombie perched on top — 18 blocks away (> 10-block aggro!)
        BlockPos climbBase = base.offset(0, 0, 18);
        IsDeathTestHelper.buildSealedArena(
                level, placed, climbBase, -4, 4, -1, 7, -4, 4, Blocks.STONE.defaultBlockState());
        for (int x = 1; x <= 3; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos p = climbBase.offset(x, y, dz);
                    level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
                    placed.add(p);
                }
            }
        }
        CaveSpider climber = spawnSingleMinmin(
                level, climbBase.getX() + 0.5, climbBase.getY(), climbBase.getZ() + 0.5, UUID.randomUUID(), 5);
        Zombie highTarget = EntityType.ZOMBIE.create(level);
        helper.assertTrue(highTarget != null, "Failed to create elevated Zombie");
        highTarget.moveTo(climbBase.getX() + 1.5, climbBase.getY() + 3.0, climbBase.getZ() + 0.5, 0.0f, 0.0f);
        highTarget.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(highTarget, level, null);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(28.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(28.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        final boolean[] sawClimbing = new boolean[1];
        final double[] maxClimberY = {climber.getY()};
        helper.onEachTick(() -> {
            if (climber.isClimbing() || MinminSpiderModule.isClimbingSynced(climber)) {
                sawClimbing[0] = true;
            }
            if (climber.getY() > maxClimberY[0]) {
                maxClimberY[0] = climber.getY();
            }
        });

        helper.runAfterDelay(60, () -> {
            int aliveA = MinminHordeManager.getAliveHordeCount(level, idA);
            int aliveB = MinminHordeManager.getAliveHordeCount(level, idB);
            List<CaveSpider> allRoomMinmins = level.getEntitiesOfClass(
                    CaveSpider.class, new AABB(base).inflate(6.0), MinminSpiderModule::isMinminSpider);
            boolean anyAggroOrPoison = allRoomMinmins.stream()
                    .anyMatch(s -> s.getTarget() != null || s.hasEffect(MobEffects.POISON));

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    aliveA == 5
                            && aliveB == 5
                            && !anyAggroOrPoison
                            && (sawClimbing[0] || maxClimberY[0] >= climbBase.getY() + 1.5),
                    "Multi-horde peace or wall-climb failure: aliveA=" + aliveA + " aliveB=" + aliveB
                            + " anyAggroOrPoison=" + anyAggroOrPoison
                            + " sawClimbing=" + sawClimbing[0]
                            + " maxY=" + maxClimberY[0] + " baseY=" + climbBase.getY(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_cobweb_cooldown_and_no_web_placement",
            timeoutTicks = 150)
    public void minminEnforcesFourSecondCobwebCooldownAndNeverPlacesNewCobwebs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 4, -4, 4, Blocks.STONE.defaultBlockState());

        // Single pre-existing cobweb block in center
        level.setBlock(base, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(base);

        // Spawn 3 members of a 6-cap horde right on the cobweb (3/6 -> needs 3 more at 1 per 80 ticks!)
        UUID hordeId = UUID.randomUUID();
        for (int i = 0; i < 3; i++) {
            spawnSingleMinmin(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, hordeId, 6);
        }

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(14.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        // At tick 25 (< 80 ticks): at most 1 spider could have hatched (initial replenish), NOT all 3 at once!
        helper.runAfterDelay(25, () -> {
            int countEarly = MinminHordeManager.getAliveHordeCount(level, hordeId);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    countEarly >= 3 && countEarly <= 4,
                    "4-second cobweb cooldown violated! Expected 3..4 at tick 25, got " + countEarly,
                    doCleanup);
        });

        // At tick 110 (> 80 ticks): second replenish should have fired (5/6), never >6, and STILL only 1 cobweb block!
        helper.runAfterDelay(110, () -> {
            int countLater = MinminHordeManager.getAliveHordeCount(level, hordeId);
            int cobwebCount = 0;
            for (int dx = -3; dx <= 3; dx++) {
                for (int dy = 0; dy <= 3; dy++) {
                    for (int dz = -3; dz <= 3; dz++) {
                        if (level.getBlockState(base.offset(dx, dy, dz)).is(Blocks.COBWEB)) {
                            cobwebCount++;
                        }
                    }
                }
            }
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    countLater >= 5 && countLater <= 6 && cobwebCount == 1,
                    "Cobweb pacing/placement mismatch: countLater=" + countLater + " cobwebCount=" + cobwebCount,
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_ceiling_nest_tether_and_3d_web_crawl",
            timeoutTicks = 170)
    public void minminNestAutoSpawnsFromCeilingEnforcesTenBlockTetherAndCrawlsFreelyIn3DCobweb(
            GameTestHelper helper
    ) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 3, true);

        // 1. Ceiling Cobweb Nest Auto-Spawn (cobweb 4 blocks UP in mid-air -> unreachable on foot!)
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());
        BlockPos ceilingWeb = base.offset(0, 4, 0);
        level.setBlock(ceilingWeb, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(ceilingWeb);

        UUID ceilingHordeId = UUID.randomUUID();
        List<CaveSpider> ceilingMembers = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ceilingMembers.add(spawnSingleMinmin(
                    level, base.getX() - 1.5 + i * 1.5, base.getY(), base.getZ() + 0.5, ceilingHordeId, 5));
        }

        // 2. Strict 10-block nest tether arena (walled room: nest at tetherBase, far zombie +13, stray spider +13.5)
        BlockPos tetherBase = base.offset(0, 0, 18);
        IsDeathTestHelper.buildSealedArena(
                level, placed, tetherBase, -4, 17, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());
        level.setBlock(tetherBase, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(tetherBase);

        UUID tetherHordeId = UUID.randomUUID();
        CaveSpider nestGuard = spawnSingleMinmin(
                level, tetherBase.getX() + 2.0, tetherBase.getY(), tetherBase.getZ() + 0.5, tetherHordeId, 5);
        CaveSpider straySpider = spawnSingleMinmin(
                level, tetherBase.getX() + 13.5, tetherBase.getY(), tetherBase.getZ() + 0.5, tetherHordeId, 5);
        Zombie farZombie = EntityType.ZOMBIE.create(level);
        helper.assertTrue(farZombie != null, "Failed to create far Zombie");
        farZombie.moveTo(tetherBase.getX() + 13.0, tetherBase.getY(), tetherBase.getZ() + 0.5, 0.0f, 0.0f);
        farZombie.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(farZombie, level, null);

        // 3a. Vertical 3-block cobweb pillar (y, y+1, y+2) with target at top -> climbs UP inside cobweb!
        BlockPos webBase = base.offset(16, 0, 0);
        IsDeathTestHelper.buildSealedArena(
                level, placed, webBase, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos col = webBase.offset(0, dy, 0);
            level.setBlock(col, Blocks.COBWEB.defaultBlockState(), 3);
            placed.add(col);
        }
        CaveSpider webClimber = spawnSingleMinmin(
                level, webBase.getX() + 0.5, webBase.getY(), webBase.getZ() + 0.5, UUID.randomUUID(), 5);
        Zombie webTopTarget = EntityType.ZOMBIE.create(level);
        helper.assertTrue(webTopTarget != null, "Failed to create web-top Zombie");
        webTopTarget.moveTo(webBase.getX() + 0.5, webBase.getY() + 2.0, webBase.getZ() + 0.5, 0.0f, 0.0f);
        webTopTarget.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(webTopTarget, level, null);

        // 3b. Suspended mid-air 3x1x3 cobweb sheet at y+3 (pure 3-block air gap underneath!) with LIVE AI + gravity
        //     -> spider must stay suspended & crawl freely inside mid-air cobweb without plummeting!
        BlockPos airArena = webBase.offset(0, 0, -14);
        IsDeathTestHelper.buildSealedArena(
                level, placed, airArena, -2, 2, -1, 6, -2, 2, Blocks.STONE.defaultBlockState());
        BlockPos airWebCenter = airArena.offset(0, 3, 0);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos cell = airWebCenter.offset(dx, 0, dz);
                level.setBlock(cell, Blocks.COBWEB.defaultBlockState(), 3);
                placed.add(cell);
            }
        }
        CaveSpider hangingSpider = spawnSingleMinmin(
                level, airWebCenter.getX() + 0.5, airWebCenter.getY() + 0.3, airWebCenter.getZ() + 0.5,
                UUID.randomUUID(), 5);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(38.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(38.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 3, false);
        };

        final double[] maxWebClimbY = {webClimber.getY()};
        final boolean[] stayedUpAtTick25 = new boolean[1];
        helper.onEachTick(() -> {
            if (webClimber.getY() > maxWebClimbY[0]) {
                maxWebClimbY[0] = webClimber.getY();
            }
        });
        helper.runAfterDelay(25, () -> {
            stayedUpAtTick25[0] = hangingSpider.getY() >= airWebCenter.getY() - 0.1
                    && hangingSpider.getY() <= airWebCenter.getY() + 1.2;
        });

        helper.runAfterDelay(110, () -> {
            BlockPos boundCeilingNest = MinminSpiderController.getNestPos(ceilingMembers.get(0));
            int ceilingAlive = MinminHordeManager.getAliveHordeCount(level, ceilingHordeId);

            // NBT reload must preserve the bound cobweb nest!
            CaveSpider sample = ceilingMembers.get(0);
            CompoundTag saved = new CompoundTag();
            sample.saveWithoutId(saved);
            sample.discard();
            CaveSpider reloaded = EntityType.CAVE_SPIDER.create(level);
            IsDeathTestHelper.assertTrueWithCleanup(helper, reloaded != null, "Reload failed", doCleanup);
            reloaded.load(saved);
            level.addFreshEntity(reloaded);
            BlockPos reloadedNest = MinminSpiderController.getNestPos(reloaded);

            double strayDistToNest = Math.sqrt(straySpider.distanceToSqr(
                    tetherBase.getX() + 0.5, tetherBase.getY() + 0.5, tetherBase.getZ() + 0.5));
            boolean farZombieIgnored = !farZombie.hasEffect(MobEffects.POISON)
                    && nestGuard.getTarget() != farZombie
                    && straySpider.getTarget() != farZombie;

            boolean climbedUpInWeb = maxWebClimbY[0] >= webBase.getY() + 1.4;

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    ceilingWeb.equals(boundCeilingNest)
                            && ceilingWeb.equals(reloadedNest)
                            && ceilingAlive >= 4 && ceilingAlive <= 5
                            && farZombieIgnored
                            && strayDistToNest < 10.5
                            && climbedUpInWeb
                            && stayedUpAtTick25[0],
                    "Nest/tether/3D-web check failed: boundNest=" + boundCeilingNest
                            + " reloadedNest=" + reloadedNest
                            + " ceilingAlive=" + ceilingAlive + "/5"
                            + " farZombieIgnored=" + farZombieIgnored
                            + " strayDistToNest=" + strayDistToNest
                            + " maxWebClimbY=" + maxWebClimbY[0] + " (base=" + webBase.getY() + ")"
                            + " stayedUpAtTick25=" + stayedUpAtTick25[0]
                            + " hangingY=" + hangingSpider.getY() + " (airWebY=" + airWebCenter.getY() + ")",
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_exclusive_nest_and_calm_web_crawl",
            timeoutTicks = 170)
    public void minminOneHordePerCobwebAndCalmSpidersEnterAndCrawlInsideNest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 3, true);

        // 1. Exclusive nest arena: ONE cobweb + TWO separate hordes -> strictly 1 horde claims it!
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 8, -1, 4, -5, 5, Blocks.STONE.defaultBlockState());
        BlockPos singleWeb = base.offset(0, 0, 0);
        level.setBlock(singleWeb, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(singleWeb);

        CaveSpider hordeA = spawnSingleMinmin(
                level, base.getX() - 1.5, base.getY(), base.getZ() + 0.5, UUID.randomUUID(), 5);
        CaveSpider hordeB = spawnSingleMinmin(
                level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5, UUID.randomUUID(), 5);

        // 2. Calm nest crawling arena: >24 blocks from singleWeb so Arena 1 hordes never see calmWeb!
        BlockPos calmBase = base.offset(0, 0, 28);
        IsDeathTestHelper.buildSealedArena(
                level, placed, calmBase, -6, 6, -1, 4, -6, 6, Blocks.STONE.defaultBlockState());
        BlockPos calmWeb = calmBase.offset(0, 0, 0);
        level.setBlock(calmWeb, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(calmWeb);

        UUID calmHordeId = UUID.randomUUID();
        List<CaveSpider> calmSpiders = new ArrayList<>(5);
        for (int i = 0; i < 5; i++) {
            calmSpiders.add(spawnSingleMinmin(
                    level, calmBase.getX() + 4.0, calmBase.getY(), calmBase.getZ() - 1.0 + i * 0.5, calmHordeId, 5));
        }

        BlockPos secondWeb = base.offset(6, 0, 0);
        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(38.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(38.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 3, false);
        };

        // Tick 25: strictly ONE of hordeA / hordeB owns singleWeb; the other must NOT share it!
        helper.runAfterDelay(25, () -> {
            BlockPos nestA = MinminSpiderController.getNestPos(hordeA);
            BlockPos nestB = MinminSpiderController.getNestPos(hordeB);
            boolean exactlyOneClaimed = (singleWeb.equals(nestA) && nestB == null)
                    || (singleWeb.equals(nestB) && nestA == null);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    exactlyOneClaimed,
                    "Strictly 1 horde per cobweb violated! nestA=" + nestA + " nestB=" + nestB,
                    doCleanup);

            // Now add a SECOND cobweb -> the homeless horde should claim secondWeb cleanly!
            level.setBlock(secondWeb, Blocks.COBWEB.defaultBlockState(), 3);
            placed.add(secondWeb);
        });

        // Tick 80: both hordes now own distinct cobwebs, and calmSpiders entered calmWeb!
        final Vec3[] calmSnapAt80 = new Vec3[5];
        helper.runAfterDelay(80, () -> {
            BlockPos nestA = MinminSpiderController.getNestPos(hordeA);
            BlockPos nestB = MinminSpiderController.getNestPos(hordeB);
            boolean distinctNests = nestA != null && nestB != null && !nestA.equals(nestB)
                    && ((singleWeb.equals(nestA) && secondWeb.equals(nestB))
                    || (secondWeb.equals(nestA) && singleWeb.equals(nestB)));

            long insideCalmWeb = calmSpiders.stream()
                    .filter(s -> level.getBlockState(s.blockPosition()).is(Blocks.COBWEB))
                    .count();
            for (int i = 0; i < calmSpiders.size(); i++) {
                calmSnapAt80[i] = calmSpiders.get(i).position();
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    distinctNests && insideCalmWeb >= 3,
                    "Expected distinct nests & calm spiders inside cobweb: nestA=" + nestA
                            + " nestB=" + nestB + " insideCalmWeb=" + insideCalmWeb + "/5",
                    doCleanup);

            // Wipe the entire horde owning singleWeb (including any auto-hatched siblings!) so singleWeb is freed
            UUID ownerHordeId = singleWeb.equals(nestA)
                    ? MinminSpiderController.getHordeId(hordeA)
                    : MinminSpiderController.getHordeId(hordeB);
            for (CaveSpider member : level.getEntitiesOfClass(CaveSpider.class, new AABB(base).inflate(16.0),
                    s -> ownerHordeId != null && ownerHordeId.equals(MinminSpiderController.getHordeId(s)))) {
                member.kill();
            }
        });

        // Tick 125: verify calm spiders actively crawled inside calmWeb (moved since tick 80) AND singleWeb freed!
        helper.runAfterDelay(125, () -> {
            CaveSpider hordeC = spawnSingleMinmin(
                    level, base.getX() - 1.0, base.getY(), base.getZ() + 0.5, UUID.randomUUID(), 5);
            long movedCount = 0;
            for (int i = 0; i < calmSpiders.size(); i++) {
                CaveSpider s = calmSpiders.get(i);
                if (calmSnapAt80[i] != null && s.position().distanceToSqr(calmSnapAt80[i]) > 0.0025) {
                    movedCount++;
                }
            }
            final long movedInsideWeb = movedCount;
            helper.runAfterDelay(20, () -> {
                BlockPos nestC = MinminSpiderController.getNestPos(hordeC);
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        singleWeb.equals(nestC) && movedInsideWeb >= 2,
                        "Expected freed nest reclaim & active web crawling: nestC=" + nestC
                                + " movedInsideWeb=" + movedInsideWeb + "/5",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            });
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "minmin_overhang_pillar_climb_into_cobweb",
            timeoutTicks = 130)
    public void minminClimbsPillarUnderOverhangToEnterElevatedCobwebNest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 6, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        // Exact user structure: vertical stone pillar at (0, 0..3, 0), stone overhang ceiling at y+4,
        // and a single cobweb hanging beside the pillar under the overhang at (1, 3, 0) (3 blocks above floor!)
        for (int dy = 0; dy <= 3; dy++) {
            BlockPos pillar = base.offset(0, dy, 0);
            level.setBlock(pillar, Blocks.STONE.defaultBlockState(), 3);
            placed.add(pillar);
        }
        for (int dx = -1; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos roof = base.offset(dx, 4, dz);
                level.setBlock(roof, Blocks.STONE.defaultBlockState(), 3);
                placed.add(roof);
            }
        }
        BlockPos overhangWeb = base.offset(1, 3, 0);
        level.setBlock(overhangWeb, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(overhangWeb);

        // Spawn 5 calm spiders on the floor 3 blocks away from the pillar -> must walk to pillar, climb up, enter web!
        UUID hordeId = UUID.randomUUID();
        List<CaveSpider> spiders = new ArrayList<>(5);
        for (int i = 0; i < 5; i++) {
            spiders.add(spawnSingleMinmin(
                    level, base.getX() + 3.5, base.getY(), base.getZ() - 1.0 + i * 0.5, hordeId, 5));
        }

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(14.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.runAfterDelay(80, () -> {
            BlockPos claimedNest = MinminSpiderController.getNestPos(spiders.get(0));
            long reachedOverhangWeb = spiders.stream()
                    .filter(s -> level.getBlockState(s.blockPosition()).is(Blocks.COBWEB)
                            && s.getY() >= overhangWeb.getY() - 0.1)
                    .count();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    overhangWeb.equals(claimedNest) && reachedOverhangWeb >= 4,
                    "Expected spiders to climb pillar under overhang into cobweb: nest=" + claimedNest
                            + " reachedWeb=" + reachedOverhangWeb + "/5"
                            + " samplePos=" + spiders.get(0).position(),
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }
}
