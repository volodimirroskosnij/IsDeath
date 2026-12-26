package io.github.volodimirroskosnij.isdeath.gametest.llama;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaStubModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ProtectionEnchantment;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Exhaustive live Minecraft server simulation GameTests for Minigun Llama, Surprise Llama,
 * edge cases (ranged provocation, tunnel-vision vendetta, shield shatter, Creative immunity,
 * point-blank &amp; 8-direction ballistics, stray spit age cap, moving vs standing flask drop,
 * crowd-isolated self-buff), and cross-mob regression checks ensuring Mole, Kamikaze, Tiny Bee,
 * Pufik Bee, Trader Llama, and Baby Llama remain completely intact.
 */
public final class LlamaSimulationGameTest {

    private static Llama spawnLlama(ServerLevel level, double x, double y, double z, @Nullable MobModule module) {
        Llama llama = EntityType.LLAMA.create(level);
        if (llama == null) {
            throw new IllegalStateException("Failed to create Llama");
        }
        llama.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(llama, level, module);
        return llama;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_live_100shot_cycle", timeoutTicks = 480)
    public void minigunLive100ShotBarrageCollapsesExhaustedRests10SecondsAndResumesFire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 10, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Zombie tank = EntityType.ZOMBIE.create(level);
        if (tank == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        tank.moveTo(base.getX() + 6.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        tank.setNoAi(true);
        if (tank.getAttribute(Attributes.MAX_HEALTH) != null) {
            tank.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0);
        }
        tank.setHealth(400.0f);
        MobModuleSpawnService.spawnWithExplicitModule(tank, level, null);

        Runnable doCleanup = () -> {
            List<LlamaSpit> spits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(20.0));
            List<Entity> all = new ArrayList<>();
            all.add(minigun);
            all.add(tank);
            all.addAll(spits);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(20.0));
        };

        // Pre-load shotsFired to 94 so live combat crosses 100 in ~25 ticks, rests full 200 ticks, and resumes firing!
        CompoundTag state = ((IsDeathMobData) minigun).isdeath$getModuleState();
        state.putInt("shotsFired", 94);
        minigun.hurt(level.damageSources().mobAttack(tank), 1.0f);

        final int[] ticks = new int[1];
        final int[] exhaustedObservedTicks = new int[1];
        final int[] fallDownObservedTicks = new int[1];
        final int[] standUpObservedTicks = new int[1];
        final boolean[] sawMiddleExhausted = new boolean[1];
        final boolean[] sawFullBodyTurn = new boolean[1];
        final boolean[] sawExhaustion = new boolean[1];
        final boolean[] sawRecovery = new boolean[1];
        final boolean[] firedWhileExhausted = new boolean[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            boolean exhausted = MinigunLlamaModule.isExhausted(minigun);
            boolean fallingDown = MinigunLlamaModule.isFallingDown(minigun);
            boolean standingUp = MinigunLlamaModule.isStandingUp(minigun);
            boolean firing = MinigunLlamaModule.isFiring(minigun);
            if (firing && Math.abs(net.minecraft.util.Mth.degreesDifference(minigun.getYRot(), -90.0f)) < 25.0f
                    && Math.abs(net.minecraft.util.Mth.degreesDifference(minigun.yBodyRot, -90.0f)) < 25.0f) {
                sawFullBodyTurn[0] = true;
            }
            if (exhausted) {
                sawExhaustion[0] = true;
                exhaustedObservedTicks[0]++;
                if (fallingDown) {
                    fallDownObservedTicks[0]++;
                } else if (standingUp) {
                    standUpObservedTicks[0]++;
                } else {
                    sawMiddleExhausted[0] = true;
                }
                if (firing) {
                    firedWhileExhausted[0] = true;
                }
            } else if (sawExhaustion[0]) {
                sawRecovery[0] = true;
                if (firing) {
                    IsDeathTestHelper.assertTrueWithCleanup(helper,
                            !firedWhileExhausted[0]
                                    && fallDownObservedTicks[0] >= MinigunLlamaController.FALL_DOWN_TICKS - 2
                                    && sawMiddleExhausted[0]
                                    && standUpObservedTicks[0] >= MinigunLlamaController.STAND_UP_TICKS - 2
                                    && sawFullBodyTurn[0]
                                    && exhaustedObservedTicks[0] >= 195
                                    && exhaustedObservedTicks[0] <= 205
                                    && tank.getHealth() < 400.0f,
                            "Expected full fall_down -> exhausted -> stand_up cycle + full-body turn: fallTicks="
                                    + fallDownObservedTicks[0] + " mid=" + sawMiddleExhausted[0]
                                    + " upTicks=" + standUpObservedTicks[0]
                                    + " bodyTurn=" + sawFullBodyTurn[0] + " restTicks=" + exhaustedObservedTicks[0]
                                    + " firedWhileExh=" + firedWhileExhausted[0] + " tankHp=" + tank.getHealth(),
                            doCleanup);
                    doCleanup.run();
                    helper.succeed();
                    return;
                }
            }
            if (ticks[0] == 460) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Minigun live 100-shot collapse/recovery cycle timed out: sawExh=" + sawExhaustion[0]
                                + " exhTicks=" + exhaustedObservedTicks[0] + " sawRec=" + sawRecovery[0]
                                + " firing=" + firing + " shots=" + MinigunLlamaController.getShotsFired(state),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_shield_shatter", timeoutTicks = 80)
    public void minigunShieldFullDestructionBreaksShieldOutOfHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "ShieldBreakBot", new Vec3(base.getX() + 3.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, false);
        ServerPlayer player = bot.asServerPlayer();

        Runnable doCleanup = () -> {
            List<LlamaSpit> spits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(16.0));
            List<Entity> all = new ArrayList<>();
            all.add(minigun);
            all.addAll(spits);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
        };

        // Shield with only 12 durability left -> 3 minigun spits (3 * 4 = 12) must shatter it completely!
        ItemStack shield = new ItemStack(Items.SHIELD);
        shield.setDamageValue(shield.getMaxDamage() - 12);
        player.setItemSlot(EquipmentSlot.OFFHAND, shield);
        player.setYRot(90.0f);
        player.setYHeadRot(90.0f);
        player.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 6; i++) {
            player.doTick();
        }
        float hpBefore = player.getHealth();

        for (int s = 0; s < 3; s++) {
            LlamaSpit spit = MinigunLlamaController.fireMinigunSpit(level, minigun, player, s);
            spit.setPos(base.getX() + 2.0, base.getY() + 1.0, base.getZ() + 0.5);
            MinigunLlamaController.handleSpitImpact(minigun, spit, player);
        }

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                player.getOffhandItem().isEmpty()
                        && !player.isUsingItem()
                        && Math.abs(player.getHealth() - hpBefore) < 1e-4f,
                "Expected 3 blocked minigun spits to shatter low-durability shield completely out of hand: offhand="
                        + player.getOffhandItem() + " using=" + player.isUsingItem()
                        + " hp=" + player.getHealth() + "/" + hpBefore,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_creative_immune", timeoutTicks = 80)
    public void minigunIgnoresCreativeProvocationAndPreservesCreativeGear(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "CreativeGearBot", new Vec3(base.getX() + 3.5, base.getY(), base.getZ() + 0.5),
                GameType.CREATIVE, false);
        ServerPlayer creative = bot.asServerPlayer();

        Runnable doCleanup = () -> {
            List<LlamaSpit> spits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(16.0));
            List<Entity> all = new ArrayList<>();
            all.add(minigun);
            all.addAll(spits);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
        };

        ItemStack chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
        ItemStack shield = new ItemStack(Items.SHIELD);
        creative.setItemSlot(EquipmentSlot.CHEST, chest);
        creative.setItemSlot(EquipmentSlot.OFFHAND, shield);

        minigun.hurt(level.damageSources().playerAttack(creative), 1.0f);
        LlamaSpit spit = MinigunLlamaController.fireMinigunSpit(level, minigun, creative, 0);
        MinigunLlamaController.handleSpitImpact(minigun, spit, creative);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                minigun.getTarget() == null
                        && chest.getDamageValue() == 0
                        && shield.getDamageValue() == 0,
                "Minigun must ignore Creative players as targets and never shred Creative gear",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_ranged_provoke", timeoutTicks = 80)
    public void minigunProvokedByRangedArrowAndZeroDamageSnowballLocksVendetta(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama arrowTarget = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() - 1.5, new MinigunLlamaModule());
        Llama snowTarget = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 2.5, new MinigunLlamaModule());
        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "RangedProvoker", new Vec3(base.getX() + 5.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer shooter = bot.asServerPlayer();

        Arrow arrow = new Arrow(level, shooter);
        Snowball snowball = new Snowball(level, shooter);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(arrowTarget, snowTarget, arrow, snowball),
                server, new AABB(base).inflate(16.0));

        arrowTarget.hurt(level.damageSources().arrow(arrow, shooter), 2.0f);
        snowTarget.hurt(level.damageSources().thrown(snowball, shooter), 0.0f);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                arrowTarget.getTarget() == shooter && snowTarget.getTarget() == shooter,
                "Both arrow and 0-damage snowball provocations must immediately lock Minigun vendetta: arrow="
                        + arrowTarget.getTarget() + " snow=" + snowTarget.getTarget(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_vendetta_tunnel", timeoutTicks = 80)
    public void minigunKeepsTunnelVisionOnFirstProvocateurThenSwitchesToSecondAfterKill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Zombie first = EntityType.ZOMBIE.create(level);
        Zombie second = EntityType.ZOMBIE.create(level);
        if (first == null || second == null) {
            throw new IllegalStateException("Failed to create Zombies");
        }
        first.moveTo(base.getX() + 4.5, base.getY(), base.getZ() - 1.0, 0.0f, 0.0f);
        second.moveTo(base.getX() + 4.5, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        first.setNoAi(true);
        second.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(first, level, null);
        MobModuleSpawnService.spawnWithExplicitModule(second, level, null);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(minigun, first, second), server, new AABB(base).inflate(16.0));

        CompoundTag state = ((IsDeathMobData) minigun).isdeath$getModuleState();
        // First zombie provokes -> locked! Second zombie hits while first is alive -> stays tunnel-locked on first!
        minigun.hurt(level.damageSources().mobAttack(first), 1.0f);
        minigun.invulnerableTime = 0;
        minigun.hurt(level.damageSources().mobAttack(second), 1.0f);
        boolean stayedOnFirst = minigun.getTarget() == first;

        // First zombie dies -> on tick, Minigun clears dead first target and picks up second attacker!
        first.kill();
        MinigunLlamaController.tick(minigun, state);
        MinigunLlamaController.tick(minigun, state);
        boolean switchedToSecond = minigun.getTarget() == second;

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                stayedOnFirst && switchedToSecond,
                "Expected tunnel vision on first provocateur until death, then switch to second: stayed="
                        + stayedOnFirst + " switched=" + switchedToSecond + " target=" + minigun.getTarget(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_8dir_pointblank", timeoutTicks = 80)
    public void minigunPointBlankClampAnd8DirectionMuzzleGeometryStayAccurate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -15, 15, -1, 6, -15, 15, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Zombie dummy = EntityType.ZOMBIE.create(level);
        if (dummy == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        dummy.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(dummy, level, null);

        List<Entity> cleanupList = new ArrayList<>();
        cleanupList.add(minigun);
        cleanupList.add(dummy);
        Runnable doCleanup = () -> {
            cleanupList.addAll(level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(22.0)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanupList, server, new AABB(base).inflate(22.0));
        };

        // 1. Point-blank (1.0 block away) -> spit must spawn BEFORE dummy, never behind dummy!
        dummy.moveTo(base.getX() + 1.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        minigun.setYHeadRot(-90.0f); // facing +X
        LlamaSpit closeSpit = MinigunLlamaController.fireMinigunSpit(level, minigun, dummy, 0);
        boolean spawnedInFront = closeSpit.getX() > minigun.getX() && closeSpit.getX() < dummy.getX();
        closeSpit.discard();

        // 2. 8 compass directions at 12 blocks -> every spit launches outward toward target with high velocity!
        boolean all8Valid = true;
        for (int i = 0; i < 8; i++) {
            double rad = i * (Math.PI / 4.0);
            double tx = minigun.getX() + Math.cos(rad) * 12.0;
            double tz = minigun.getZ() + Math.sin(rad) * 12.0;
            dummy.moveTo(tx, base.getY(), tz, 0.0f, 0.0f);
            float yaw = (float) (Math.atan2(tz - minigun.getZ(), tx - minigun.getX()) * (180.0 / Math.PI)) - 90.0f;
            minigun.setYHeadRot(yaw);
            LlamaSpit spit = MinigunLlamaController.fireMinigunSpit(level, minigun, dummy, i);
            Vec3 vel = spit.getDeltaMovement();
            double towardDot = vel.x * Math.cos(rad) + vel.z * Math.sin(rad);
            if (towardDot <= 1.2 || !Double.isFinite(vel.y)) {
                all8Valid = false;
            }
            spit.discard();
        }

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                spawnedInFront && all8Valid,
                "Expected accurate point-blank clamp & 8-dir muzzle ballistics: closeInFront="
                        + spawnedInFront + " all8=" + all8Valid,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_spit_age_cap", timeoutTicks = 90)
    public void strayMinigunAndSurpriseSpitsAutoDiscardAtMaxAgeCap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildFloor(level, placed, base, -3, 3, -1, -3, 3, Blocks.STONE.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Llama surprise = spawnLlama(
                level, base.getX() - 1.5, base.getY(), base.getZ() + 0.5, new SurpriseLlamaModule());

        LlamaSpit minSpit = new LlamaSpit(level, minigun);
        minSpit.setPos(base.getX() + 0.5, base.getY() + 4.0, base.getZ() + 0.5);
        minSpit.setNoGravity(true);
        minSpit.setDeltaMovement(0.0, 0.01, 0.0);
        level.addFreshEntity(minSpit);

        LlamaSpit surSpit = new LlamaSpit(level, surprise);
        surSpit.setPos(base.getX() - 1.5, base.getY() + 4.0, base.getZ() + 0.5);
        surSpit.setNoGravity(true);
        surSpit.setDeltaMovement(0.0, 0.01, 0.0);
        level.addFreshEntity(surSpit);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(minigun, surprise, minSpit, surSpit),
                server, new AABB(base).inflate(16.0));

        final int[] ticks = new int[1];
        final int[] minDiscardTick = {-1};
        final int[] surDiscardTick = {-1};

        helper.onEachTick(() -> {
            ticks[0]++;
            if (minSpit.isRemoved() && minDiscardTick[0] < 0) {
                minDiscardTick[0] = ticks[0];
            }
            if (surSpit.isRemoved() && surDiscardTick[0] < 0) {
                surDiscardTick[0] = ticks[0];
            }
            if (minDiscardTick[0] > 0 && surDiscardTick[0] > 0) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        minDiscardTick[0] <= MinigunLlamaController.MAX_SPIT_AGE_TICKS + 2
                                && surDiscardTick[0] <= SurpriseLlamaController.MAX_SPIT_AGE_TICKS + 2,
                        "Expected bounded spit auto-discard ages: min=" + minDiscardTick[0]
                                + " sur=" + surDiscardTick[0],
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (ticks[0] == 75) {
                IsDeathTestHelper.assertTrueWithCleanup(helper, false,
                        "Stray spits failed to auto-discard: minRemoved=" + minSpit.isRemoved()
                                + " surRemoved=" + surSpit.isRemoved(),
                        doCleanup);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_surprise_move_vs_stand", timeoutTicks = 80)
    public void surpriseLlamaDoesNotDropFlaskWhileMovingInCombatAndDropsOnceStanding(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama surprise = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new SurpriseLlamaModule());
        Zombie foe = EntityType.ZOMBIE.create(level);
        if (foe == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        foe.moveTo(base.getX() + 5.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        foe.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(foe, level, null);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(surprise, foe), server, new AABB(base).inflate(14.0));

        CompoundTag state = ((IsDeathMobData) surprise).isdeath$getModuleState();
        surprise.hurt(level.damageSources().mobAttack(foe), 1.0f);
        state.putInt("flaskCooldown", 0);

        // 1. Moving horizontally -> MUST NOT drop flask even though in combat & cooldown == 0!
        surprise.setOnGround(true);
        surprise.setDeltaMovement(0.25, 0.0, 0.0);
        SurpriseLlamaController.tick(surprise, state);
        boolean droppedWhileMoving = SurpriseLlamaModule.isDroppingFlask(surprise);

        // 2. Airborne -> MUST NOT drop flask!
        surprise.setOnGround(false);
        surprise.setDeltaMovement(Vec3.ZERO);
        SurpriseLlamaController.tick(surprise, state);
        boolean droppedWhileAirborne = SurpriseLlamaModule.isDroppingFlask(surprise);

        // 3. Standing still on ground -> IMMEDIATELY starts drop animation!
        surprise.setOnGround(true);
        surprise.setDeltaMovement(Vec3.ZERO);
        surprise.getNavigation().stop();
        SurpriseLlamaController.tick(surprise, state);
        boolean droppedWhenStanding = SurpriseLlamaModule.isDroppingFlask(surprise);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !droppedWhileMoving && !droppedWhileAirborne && droppedWhenStanding,
                "Flask drop must trigger ONLY when standing still on ground in combat: move="
                        + droppedWhileMoving + " air=" + droppedWhileAirborne + " stand=" + droppedWhenStanding,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_surprise_crowd_selfonly", timeoutTicks = 80)
    public void surpriseFlaskSelfBuffNeverAffectsAnyNearbyPlayersOrMobsInTightCrowd(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Llama surprise = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new SurpriseLlamaModule());
        List<ServerPlayer> bots = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            BotHandle bh = IsDeathTestHelper.spawnBot(
                    level, "CrowdBot" + i, new Vec3(base.getX() + 1.2 + i * 0.4, base.getY(), base.getZ() + 0.5),
                    GameType.SURVIVAL, false);
            bh.asServerPlayer().removeAllEffects();
            bots.add(bh.asServerPlayer());
        }
        List<Zombie> mobs = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Zombie z = EntityType.ZOMBIE.create(level);
            if (z == null) {
                throw new IllegalStateException("Failed to create Zombie");
            }
            z.moveTo(base.getX() - 0.5 - i * 0.4, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            z.setNoAi(true);
            MobModuleSpawnService.spawnWithExplicitModule(z, level, null);
            mobs.add(z);
        }

        List<Entity> cleanup = new ArrayList<>();
        cleanup.add(surprise);
        cleanup.addAll(mobs);
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanup, server, new AABB(base).inflate(14.0));

        CompoundTag state = ((IsDeathMobData) surprise).isdeath$getModuleState();
        Set<Object> llamaBuffs = new HashSet<>();
        for (int i = 0; i < 4; i++) {
            SurpriseLlamaController.shatterDroppedFlask(level, surprise, state);
            surprise.getActiveEffects().forEach(inst -> llamaBuffs.add(inst.getEffect()));
        }

        boolean allOthersClean = bots.stream().allMatch(b -> b.getActiveEffects().isEmpty())
                && mobs.stream().allMatch(m -> m.getActiveEffects().isEmpty());
        boolean allLlamaBuffsBeneficial = !llamaBuffs.isEmpty()
                && surprise.getActiveEffects().stream().allMatch(inst -> inst.getEffect().isBeneficial());

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                allOthersClean && allLlamaBuffsBeneficial && SurpriseLlamaModule.getFlasksRemaining(surprise) == 0,
                "All 4 flask shatters must buff ONLY the Surprise Llama, leaving 5 adjacent crowd entities untouched",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_crossmob_regression", timeoutTicks = 80)
    public void crossMobRegressionCheckPufikRidingMoleCamelTinyBeeAndVanillaLlamasRemainIntact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 8, -1, 8, -6, 6, Blocks.STONE.defaultBlockState());

        // Spawn representatives of EVERY other mob module in Is Death alongside Llamas!
        Bee pufik = EntityType.BEE.create(level);
        Bee tiny = EntityType.BEE.create(level);
        Camel kamikaze = EntityType.CAMEL.create(level);
        Zombie mole = EntityType.ZOMBIE.create(level);
        Llama vanillaLlama = EntityType.LLAMA.create(level);
        TraderLlama traderLlama = EntityType.TRADER_LLAMA.create(level);
        if (pufik == null || tiny == null || kamikaze == null || mole == null
                || vanillaLlama == null || traderLlama == null) {
            throw new IllegalStateException("Failed to create cross-mob regression entities");
        }
        pufik.moveTo(base.getX() - 3.0, base.getY() + 1.0, base.getZ() + 0.5, 0.0f, 0.0f);
        tiny.moveTo(base.getX() - 1.0, base.getY() + 1.0, base.getZ() - 2.0, 0.0f, 0.0f);
        kamikaze.moveTo(base.getX() + 1.5, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        mole.moveTo(base.getX() + 4.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        vanillaLlama.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 2.5, 0.0f, 0.0f);
        traderLlama.moveTo(base.getX() - 1.0, base.getY(), base.getZ() + 2.5, 0.0f, 0.0f);
        mole.setNoAi(true);

        MobModuleSpawnService.spawnWithExplicitModule(pufik, level, new PufikBeeModule());
        MobModuleSpawnService.spawnWithExplicitModule(tiny, level, new TinyBeeModule());
        MobModuleSpawnService.spawnWithExplicitModule(kamikaze, level, new KamikazeModule());
        MobModuleSpawnService.spawnWithExplicitModule(mole, level, new MoleModule());
        MobModuleSpawnService.spawnWithExplicitModule(vanillaLlama, level, null);
        level.addFreshEntity(traderLlama);

        BotHandle riderBot = IsDeathTestHelper.spawnBot(
                level, "RegressRider", new Vec3(base.getX() - 3.0, base.getY(), base.getZ() + 2.5),
                GameType.SURVIVAL, true);
        ServerPlayer rider = riderBot.asServerPlayer();

        Runnable doCleanup = () -> {
            rider.stopRiding();
            IsDeathTestHelper.cleanup(
                    level, placed, prevDiff,
                    List.of(pufik, tiny, kamikaze, mole, vanillaLlama, traderLlama),
                    server, new AABB(base).inflate(20.0));
        };

        // 1. Pufik Bee MUST still accept player riding cleanly (EntityMixin.canAddPassenger didn't break Pufik!)
        CompoundTag pufikState = ((IsDeathMobData) pufik).isdeath$getModuleState();
        pufikState.putBoolean("tamed", true);
        pufikState.putUUID("ownerUuid", rider.getUUID());
        ((IsDeathMobData) pufik).isdeath$setActionFlags(PufikBeeController.packActionFlags(true, false, false));
        pufik.interact(rider, InteractionHand.MAIN_HAND);
        boolean pufikAcceptsRider = rider.getVehicle() == pufik;
        rider.stopRiding();

        // 2. Vanilla Llama & Trader Llama MUST still accept player riding and take unreduced normal damage
        boolean vanillaLlamaRideable = rider.startRiding(vanillaLlama, false);
        rider.stopRiding();
        float vanillaLlamaHpBefore = vanillaLlama.getHealth();
        vanillaLlama.hurt(level.damageSources().mobAttack(mole), 4.0f);
        float vanillaLlamaDmg = vanillaLlamaHpBefore - vanillaLlama.getHealth();

        // 3. Mole Zombie takes exact unreduced vanilla damage (LivingEntityMixin.getDamageAfterMagicAbsorb untouched!)
        float moleHpBefore = mole.getHealth();
        mole.hurt(level.damageSources().generic(), 6.0f);
        float moleDmg = moleHpBefore - mole.getHealth();

        // 4. Kamikaze Camel still has 1 HP and mob-attack immunity intact
        boolean kamikazeIntact = Math.abs(kamikaze.getMaxHealth() - 1.0f) < 1e-4f
                && !kamikaze.hurt(level.damageSources().mobAttack(mole), 5.0f)
                && kamikaze.isAlive();

        // 5. Tiny Bee still has 2 HP and Pufik still has 300 HP
        boolean beesIntact = Math.abs(tiny.getMaxHealth() - 2.0f) < 1e-4f
                && Math.abs(pufik.getMaxHealth() - 300.0f) < 1e-4f;

        // 6. Trader Llama has zero active module & LlamaModule rejects it
        boolean traderUntouched = ModuleRegistry.getActiveModule(traderLlama) == null
                && !new LlamaStubModule(LlamaStubModule.STUB_1_ID).supports(traderLlama)
                && LlamaModule.isValidRetaliationTarget(vanillaLlama, mole);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                pufikAcceptsRider
                        && vanillaLlamaRideable
                        && Math.abs(vanillaLlamaDmg - 4.0f) < 0.05f
                        && Math.abs(moleDmg - 6.0f) < 0.05f
                        && kamikazeIntact
                        && beesIntact
                        && traderUntouched,
                "Cross-mob regression failure: pufikRide=" + pufikAcceptsRider
                        + " vanillaLlamaRide=" + vanillaLlamaRideable
                        + " vanillaLlamaDmg=" + vanillaLlamaDmg
                        + " moleDmg=" + moleDmg
                        + " kamikaze=" + kamikazeIntact
                        + " bees=" + beesIntact
                        + " trader=" + traderUntouched,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "llama_sim_minigun_full_kb_immunity",
            timeoutTicks = 80)
    public void minigunHasFullKnockbackAndPushImmunityBothStandingAndCollapsedOnFloor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 9, -1, 6, -5, 5, Blocks.OBSIDIAN.defaultBlockState());

        Llama minigun = spawnLlama(
                level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new MinigunLlamaModule());
        Llama vanilla = spawnLlama(
                level, base.getX() + 4.5, base.getY(), base.getZ() + 0.5, null);
        BotHandle attackerBot = IsDeathTestHelper.spawnBot(
                level, "KbTesterBot", new Vec3(base.getX() - 1.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer player = attackerBot.asServerPlayer();

        ItemStack kbSword = new ItemStack(Items.NETHERITE_SWORD);
        kbSword.enchant(Enchantments.KNOCKBACK, 2);
        player.setItemSlot(EquipmentSlot.MAINHAND, kbSword);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(minigun, vanilla), server, new AABB(base).inflate(18.0));

        // 1. Standing state: full KB resistance attribute, non-pushable, zero knockback/push/explosion impulse
        minigun.setDeltaMovement(Vec3.ZERO);
        minigun.knockback(2.5, 1.0, 0.0);
        minigun.push(1.5, 0.5, -1.5);
        minigun.push(player);
        double standingVelAfterCalls = minigun.getDeltaMovement().length();
        double standingExplosionKb = ProtectionEnchantment.getExplosionKnockbackAfterDampener(minigun, 2.0);
        boolean standingImmune = Math.abs(minigun.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) - 1.0) < 1e-4
                && !minigun.isPushable()
                && standingVelAfterCalls < 1e-6
                && Math.abs(standingExplosionKb) < 1e-6;

        // 2. Standing Knockback II sword hit -> zero knockback velocity added
        player.attack(minigun);
        boolean standingSwordZeroKb = minigun.getDeltaMovement().horizontalDistance() < 1e-6;

        // 3. Collapsed / exhausted state on floor: Knockback II sword + player push + TNT-strength explosion!
        CompoundTag state = ((IsDeathMobData) minigun).isdeath$getModuleState();
        state.putInt("shotsFired", MinigunLlamaController.SHOTS_BEFORE_EXHAUSTION - 1);
        MinigunLlamaController.recordShotAndCheckExhaustion(level, minigun, state);
        minigun.invulnerableTime = 0;
        minigun.setDeltaMovement(Vec3.ZERO);
        Vec3 collapsedOrigin = minigun.position();

        player.attack(minigun);
        minigun.knockback(3.0, 1.0, 0.0);
        minigun.push(2.0, 0.8, 0.0);
        minigun.push(player);
        level.explode(
                null,
                collapsedOrigin.x - 1.2,
                collapsedOrigin.y + 0.5,
                collapsedOrigin.z,
                3.0f,
                Level.ExplosionInteraction.NONE
        );
        MinigunLlamaController.tick(minigun, state);

        boolean collapsedZeroKb = MinigunLlamaModule.isExhausted(minigun)
                && minigun.getDeltaMovement().horizontalDistance() < 1e-6
                && minigun.getDeltaMovement().y <= 0.0
                && minigun.position().distanceTo(collapsedOrigin) < 0.05;

        // 4. Control check: vanilla llama STILL receives normal knockback & push!
        vanilla.setDeltaMovement(Vec3.ZERO);
        vanilla.knockback(1.0, 1.0, 0.0);
        boolean vanillaStillKnockedBack = vanilla.isPushable()
                && vanilla.getDeltaMovement().horizontalDistance() > 0.1;

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                standingImmune && standingSwordZeroKb && collapsedZeroKb && vanillaStillKnockedBack,
                "Expected full standing + collapsed KB immunity on Minigun while vanilla llama stays normal: "
                        + "standImm=" + standingImmune + " standSword=" + standingSwordZeroKb
                        + " collapsedZeroKb=" + collapsedZeroKb + " vanillaKb=" + vanillaStillKnockedBack
                        + " vel=" + minigun.getDeltaMovement(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
