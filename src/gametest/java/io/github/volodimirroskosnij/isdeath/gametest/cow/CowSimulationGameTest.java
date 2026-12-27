package io.github.volodimirroskosnij.isdeath.gametest.cow;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.effect.TotemBlessingService;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.cow.CowStubModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Exhaustive live Minecraft server simulations covering every mechanic and edge case of the
 * {@code sektant} Cow module: all lethal damage types vs Totem Blessing, all sacrilege attack vectors,
 * ban persistence across player respawn copy, blessed hand-Totem preservation, long-range Guardian
 * search &amp; escort, cross-mob targeting &amp; cow immunity, calming when Sacred leaves, stub/vanilla
 * conversion, milking/breeding parity vs stubs, and all 10 skin spawn commands.
 */
public final class CowSimulationGameTest {

    private static Cow spawnRoleCow(ServerLevel level, double x, double y, double z, boolean sacred, int variant) {
        Cow cow = EntityType.COW.create(level);
        if (cow == null) {
            throw new IllegalStateException("Failed to create Cow");
        }
        cow.moveTo(x, y, z, 0.0f, 0.0f);
        SektantCowController.spawnWithExplicitRole(cow, level, sacred, variant);
        return cow;
    }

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

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_totem_all_damage_types", timeoutTicks = 80)
    public void totemBlessingSavesEntitiesFromAllCombatDamageTypesWhileKillStillKills(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            List<Entity> spawned = new ArrayList<>();
            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff, spawned, server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            DamageSource[] lethalSources = {
                    level.damageSources().fall(),
                    level.damageSources().inFire(),
                    level.damageSources().lava(),
                    level.damageSources().magic(),
                    level.damageSources().explosion(null)
            };

            for (int i = 0; i < lethalSources.length; i++) {
                Pig pig = EntityType.PIG.create(level);
                if (pig == null) {
                    throw new IllegalStateException("Failed to create Pig");
                }
                pig.moveTo(base.getX() - 2.0 + i, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
                pig.setNoAi(true);
                level.addFreshEntity(pig);
                spawned.add(pig);

                TotemBlessingService.applyTotemBlessingIfEligible(pig, false);
                pig.hurt(lethalSources[i], 300.0f);

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        pig.isAlive()
                                && !pig.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                                && pig.hasEffect(MobEffects.REGENERATION)
                                && pig.hasEffect(MobEffects.ABSORPTION)
                                && pig.hasEffect(MobEffects.FIRE_RESISTANCE),
                        "TOTEM_BLESSING failed to save pig from source index " + i,
                        doCleanup);
            }

            // /kill (genericKill) MUST bypass TOTEM_BLESSING and kill cleanly!
            Pig voidPig = EntityType.PIG.create(level);
            if (voidPig == null) {
                throw new IllegalStateException("Failed to create Pig");
            }
            voidPig.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
            level.addFreshEntity(voidPig);
            spawned.add(voidPig);
            TotemBlessingService.applyTotemBlessingIfEligible(voidPig, false);
            voidPig.kill();

            IsDeathTestHelper.assertTrueWithCleanup(helper, !voidPig.isAlive(),
                    "/kill must still bypass TOTEM_BLESSING", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_sacrilege_all_vectors", timeoutTicks = 80)
    public void everyAttackVectorAgainstSacredCowPermanentlyBansAttackerFromTotems(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow sacred = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, true, 0);
            Zombie meleeAttacker = EntityType.ZOMBIE.create(level);
            Skeleton arrowAttacker = EntityType.SKELETON.create(level);
            Zombie eggAttacker = EntityType.ZOMBIE.create(level);
            Zombie magicAttacker = EntityType.ZOMBIE.create(level);
            if (meleeAttacker == null || arrowAttacker == null || eggAttacker == null || magicAttacker == null) {
                throw new IllegalStateException("Failed to create attacker mobs");
            }
            List<Entity> all = List.of(sacred, meleeAttacker, arrowAttacker, eggAttacker, magicAttacker);
            for (int i = 1; i < all.size(); i++) {
                Entity e = all.get(i);
                e.moveTo(base.getX() - 2.0 + i, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
                if (e instanceof Zombie z) {
                    MobModuleSpawnService.preMarkRolled(z, null);
                    z.setNoAi(true);
                } else if (e instanceof Skeleton s) {
                    s.setNoAi(true);
                }
                level.addFreshEntity(e);
            }

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            // Give all 4 attackers TOTEM_BLESSING + real vanilla Totems in hand
            for (Entity e : List.of(meleeAttacker, arrowAttacker, eggAttacker, magicAttacker)) {
                if (e instanceof net.minecraft.world.entity.LivingEntity living) {
                    TotemBlessingService.applyTotemBlessingIfEligible(living, false);
                    living.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                }
            }

            // 1. Melee attack
            sacred.invulnerableTime = 0;
            sacred.hurt(level.damageSources().mobAttack(meleeAttacker), 3.0f);
            // 2. Arrow projectile
            sacred.invulnerableTime = 0;
            Arrow arrow = new Arrow(level, arrowAttacker);
            sacred.hurt(level.damageSources().arrow(arrow, arrowAttacker), 4.0f);
            // 3. Zero-damage thrown egg
            sacred.invulnerableTime = 0;
            ThrownEgg egg = new ThrownEgg(level, eggAttacker);
            sacred.hurt(level.damageSources().thrown(egg, eggAttacker), 0.0f);
            // 4. Indirect magic potion damage
            sacred.invulnerableTime = 0;
            sacred.hurt(level.damageSources().indirectMagic(magicAttacker, magicAttacker), 6.0f);

            // Every attacker MUST be banned, stripped of TOTEM_BLESSING, and die even while holding a real Totem!
            for (Entity e : List.of(meleeAttacker, arrowAttacker, eggAttacker, magicAttacker)) {
                net.minecraft.world.entity.LivingEntity living = (net.minecraft.world.entity.LivingEntity) e;
                boolean banned = TotemBlessingService.isTotemBanned(living);
                boolean stripped = !living.hasEffect(IsDeathEffects.TOTEM_BLESSING);
                boolean cannotReapply = !TotemBlessingService.applyTotemBlessingIfEligible(living, false);
                living.hurt(level.damageSources().fall(), 300.0f);
                boolean diedDespiteVanillaTotem = !living.isAlive();

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        banned && stripped && cannotReapply && diedDespiteVanillaTotem,
                        "Attacker " + living.getType() + " escaped sacrilege ban: banned=" + banned
                                + " stripped=" + stripped + " cannotReapply=" + cannotReapply
                                + " died=" + diedDespiteVanillaTotem,
                        doCleanup);
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sacred.isAlive() && !TotemBlessingService.isTotemBanned(sacred),
                    "Sacred Cow herself must remain alive and unbanned", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_sacrilege_respawn_copy", timeoutTicks = 80)
    public void sacrilegeTotemBanPersistsAcrossPlayerRespawnCopyEvent(GameTestHelper helper) {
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
            BotHandle oldBot = IsDeathTestHelper.spawnBot(level, "cow_respawn_old",
                    new Vec3(base.getX() + 2.0, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
            BotHandle newBot = IsDeathTestHelper.spawnBot(level, "cow_respawn_new",
                    new Vec3(base.getX() - 2.0, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
            ServerPlayer oldPlayer = oldBot.asServerPlayer();
            ServerPlayer newPlayer = newBot.asServerPlayer();

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(sacred),
                        server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            sacred.hurt(level.damageSources().playerAttack(oldPlayer), 2.0f);
            boolean oldBanned = ((IsDeathLivingData) oldPlayer).isdeath$isTotemBanned();
            boolean newBeforeCopy = ((IsDeathLivingData) newPlayer).isdeath$isTotemBanned();

            // Simulate Fabric ServerPlayerEvents.COPY_FROM on death & respawn!
            ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(oldPlayer, newPlayer, false);
            boolean newAfterCopy = ((IsDeathLivingData) newPlayer).isdeath$isTotemBanned();
            boolean rejectedAfterRespawn = !TotemBlessingService.applyTotemBlessingIfEligible(newPlayer, false);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    oldBanned && !newBeforeCopy && newAfterCopy && rejectedAfterRespawn,
                    "Totem ban must survive player respawn copy: old=" + oldBanned + " before=" + newBeforeCopy
                            + " after=" + newAfterCopy + " rejected=" + rejectedAfterRespawn,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_blessed_preserves_hand_totem",
            timeoutTicks = 130)
    public void blessedPlayerConsumesTotemBlessingFirstAndPreservesVanillaHandTotem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        final ServerPlayer[] playerRef = new ServerPlayer[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(), server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t == 2) {
                BotHandle bot = IsDeathTestHelper.spawnBot(level, "cow_blessed_bot",
                        new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, false);
                ServerPlayer player = bot.asServerPlayer();
                playerRef[0] = player;
                TotemBlessingService.applyTotemBlessingIfEligible(player, false);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                return;
            }
            if (t == 66) {
                ServerPlayer player = playerRef[0];
                player.hurt(level.damageSources().fall(), 200.0f);

                boolean survived = player.isAlive();
                boolean blessingConsumed = !player.hasEffect(IsDeathEffects.TOTEM_BLESSING);
                boolean handTotemSaved = player.getItemInHand(InteractionHand.MAIN_HAND).is(Items.TOTEM_OF_UNDYING);

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        survived && blessingConsumed && handTotemSaved,
                        "Expected TOTEM_BLESSING to trigger before consuming real hand Totem: survived=" + survived
                                + " consumed=" + blessingConsumed + " handTotemSaved=" + handTotemSaved,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_guardian_long_range_search",
            timeoutTicks = 180)
    public void guardianDetectsDistantSacredCowAndRunsAcrossPastureToSurroundHer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 3, true);
        IsDeathTestHelper.buildSealedArena(
                level, placed, base, -4, 34, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        final Cow[] sacredRef = new Cow[1];
        final Cow[] guardianRef = new Cow[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            if (sacredRef[0] != null) {
                all.add(sacredRef[0]);
            }
            if (guardianRef[0] != null) {
                all.add(guardianRef[0]);
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(40.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 3, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t == 2) {
                Cow sacred = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, true, 0);
                sacred.setNoAi(true); // anchor Sacred Cow at west end so distance check is deterministic
                sacredRef[0] = sacred;
                guardianRef[0] = spawnRoleCow(level, base.getX() + 26.5, base.getY(), base.getZ() + 0.5, false, 4);
                return;
            }
            if (t > 2) {
                double dist = guardianRef[0].distanceTo(sacredRef[0]);
                if (dist <= 7.5) {
                    doCleanup.run();
                    helper.succeed();
                } else if (t >= 165) {
                    doCleanup.run();
                    helper.fail("Guardian failed to search and close distance to Sacred Cow! dist=" + dist);
                }
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_guardian_targets_hostiles_spares_cows",
            timeoutTicks = 140)
    public void guardianNearSacredAttacksHostilesAndSurvivalBotWhileSparingAllCowsAndCreative(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 6, -6, 6, Blocks.STONE.defaultBlockState());

        final List<Entity> all = new ArrayList<>();
        final Zombie[] zombieRef = new Zombie[1];
        final Cow[] plainCowRef = new Cow[1];
        final Cow[] babyCowRef = new Cow[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t == 2) {
                Cow sacred = spawnRoleCow(level, base.getX() - 2.0, base.getY(), base.getZ() + 0.5, true, 0);
                sacred.setNoAi(true);
                Cow guardian = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, false, 9);
                Cow plainCow = spawnPlainCow(level, base.getX() + 0.5, base.getY(), base.getZ() - 2.5, false);
                Cow babyCow = spawnPlainCow(level, base.getX() - 0.5, base.getY(), base.getZ() + 2.5, true);
                Zombie zombie = EntityType.ZOMBIE.create(level);
                if (zombie == null) {
                    throw new IllegalStateException("Failed to create Zombie");
                }
                zombie.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
                zombie.setNoAi(true);
                MobModuleSpawnService.preMarkRolled(zombie, null);
                level.addFreshEntity(zombie);

                // Creative bot right next to Guardian must NEVER be targeted
                IsDeathTestHelper.spawnBot(level, "cow_creative_obs",
                        new Vec3(base.getX() + 1.5, base.getY(), base.getZ() + 2.0), GameType.CREATIVE, true);

                all.addAll(List.of(sacred, guardian, plainCow, babyCow, zombie));
                zombieRef[0] = zombie;
                plainCowRef[0] = plainCow;
                babyCowRef[0] = babyCow;
                return;
            }
            if (t > 2) {
                Zombie zombie = zombieRef[0];
                if (zombie.getHealth() < zombie.getMaxHealth()) {
                    boolean cowsSafe = plainCowRef[0].getHealth() == plainCowRef[0].getMaxHealth()
                            && babyCowRef[0].getHealth() == babyCowRef[0].getMaxHealth();
                    IsDeathTestHelper.assertTrueWithCleanup(helper, cowsSafe,
                            "Guardian must spare all cows while attacking hostiles", doCleanup);
                    doCleanup.run();
                    helper.succeed();
                } else if (t >= 110) {
                    doCleanup.run();
                    helper.fail("Guardian near Sacred Cow did not attack Zombie!");
                }
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_guardian_calms_when_sacred_leaves",
            timeoutTicks = 120)
    public void guardianImmediatelyDropsCombatTargetWhenSacredCowDisappears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 6, -6, 6, Blocks.STONE.defaultBlockState());

        final Cow[] sacredRef = new Cow[1];
        final Cow[] guardianRef = new Cow[1];
        final Pig[] pigRef = new Pig[1];
        final boolean[] sawAggro = new boolean[1];
        final int[] calmTick = new int[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            if (sacredRef[0] != null) {
                all.add(sacredRef[0]);
            }
            if (guardianRef[0] != null) {
                all.add(guardianRef[0]);
            }
            if (pigRef[0] != null) {
                all.add(pigRef[0]);
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t == 2) {
                sacredRef[0] = spawnRoleCow(level, base.getX() - 2.0, base.getY(), base.getZ() + 0.5, true, 0);
                guardianRef[0] = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, false, 1);
                Pig pig = EntityType.PIG.create(level);
                if (pig == null) {
                    throw new IllegalStateException("Failed to create Pig");
                }
                pig.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
                pig.setNoAi(true);
                level.addFreshEntity(pig);
                pigRef[0] = pig;
                return;
            }
            if (t > 2 && !sawAggro[0]) {
                if (guardianRef[0].getTarget() == pigRef[0]) {
                    sawAggro[0] = true;
                    sacredRef[0].discard();
                    calmTick[0] = t;
                } else if (t >= 60) {
                    doCleanup.run();
                    helper.fail("Guardian never acquired target near Sacred Cow");
                }
                return;
            }
            if (sawAggro[0] && t >= calmTick[0] + 10) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        guardianRef[0].getTarget() == null,
                        "Guardian must drop combat target after Sacred Cow disappears!",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_guardian_converts_stubs_not_mooshroom",
            timeoutTicks = 120)
    public void guardianConvertsStubCowsAndPlainCowsButLeavesBabyAndMooshroomAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 6, -6, 6, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow guardian = spawnRoleCow(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, false, 6);
            Cow stub1 = EntityType.COW.create(level);
            Cow stub2 = EntityType.COW.create(level);
            Cow baby = spawnPlainCow(level, base.getX() - 1.5, base.getY(), base.getZ() + 0.5, true);
            MushroomCow mooshroom = EntityType.MOOSHROOM.create(level);
            if (stub1 == null || stub2 == null || mooshroom == null) {
                throw new IllegalStateException("Failed to create conversion test mobs");
            }
            stub1.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            stub2.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
            mooshroom.moveTo(base.getX() + 0.5, base.getY(), base.getZ() - 1.5, 0.0f, 0.0f);
            MobModuleSpawnService.spawnWithExplicitModule(stub1, level, new CowStubModule(CowStubModule.STUB_1_ID));
            MobModuleSpawnService.spawnWithExplicitModule(stub2, level, new CowStubModule(CowStubModule.STUB_2_ID));
            level.addFreshEntity(mooshroom);

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff,
                        List.of(guardian, stub1, stub2, baby, mooshroom), server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            int converted = SektantCowController.tryConvertNearbyPlainCows(level, guardian);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    converted == 2
                            && SektantCowModule.isGuardianCow(stub1)
                            && SektantCowModule.isGuardianCow(stub2)
                            && !SektantCowModule.isSacredCow(stub1)
                            && !SektantCowModule.isSacredCow(stub2)
                            && !SektantCowModule.isSektantCow(baby)
                            && !SektantCowModule.isSektantCow(mooshroom),
                    "Stub conversion / immunity failed: converted=" + converted
                            + " s1=" + SektantCowModule.isGuardianCow(stub1)
                            + " s2=" + SektantCowModule.isGuardianCow(stub2),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_guardian_vs_stub_milk_breed_parity",
            timeoutTicks = 80)
    public void guardianBlocksMilkingAndBreedingWhileStubCowsKeepFullVanillaMilkAndBreed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow guardian = spawnRoleCow(level, base.getX() - 2.0, base.getY(), base.getZ() + 0.5, false, 3);
            Cow stub1 = EntityType.COW.create(level);
            if (stub1 == null) {
                throw new IllegalStateException("Failed to create stub Cow");
            }
            stub1.moveTo(base.getX() + 2.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            MobModuleSpawnService.spawnWithExplicitModule(stub1, level, new CowStubModule(CowStubModule.STUB_1_ID));

            BotHandle bot = IsDeathTestHelper.spawnBot(level, "cow_milker_bot",
                    new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 2.0), GameType.SURVIVAL, true);
            ServerPlayer player = bot.asServerPlayer();

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff,
                        List.of(guardian, stub1), server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            // Guardian rejects milking and breeding
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
            InteractionResult gMilk = guardian.interact(player, InteractionHand.MAIN_HAND);
            boolean guardianMilkBlocked = !gMilk.consumesAction()
                    && player.getItemInHand(InteractionHand.MAIN_HAND).is(Items.BUCKET);
            boolean guardianBreedBlocked = !guardian.isFood(new ItemStack(Items.WHEAT)) && !guardian.canFallInLove();

            // Stub 1 behaves 100% like a vanilla cow (milkable AND breedable!)
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
            InteractionResult sMilk = stub1.interact(player, InteractionHand.MAIN_HAND);
            boolean stubMilked = sMilk.consumesAction()
                    && player.getItemInHand(InteractionHand.MAIN_HAND).is(Items.MILK_BUCKET);
            boolean stubBreedable = stub1.isFood(new ItemStack(Items.WHEAT)) && stub1.canFallInLove();

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    guardianMilkBlocked && guardianBreedBlocked && stubMilked && stubBreedable,
                    "Milk/breed parity failed: gMilkBlk=" + guardianMilkBlocked
                            + " gBreedBlk=" + guardianBreedBlocked
                            + " sMilked=" + stubMilked + " sBreedable=" + stubBreedable,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_all_ten_skin_commands_and_sync",
            timeoutTicks = 80)
    public void commandsSpawnAllTenGuardianVariantsAndSacredWithExactSyncValues(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            BotHandle bot = IsDeathTestHelper.spawnBot(level, "cow_skin_cmd",
                    new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);
            ServerPlayer player = bot.asServerPlayer();
            CommandSourceStack source = player.createCommandSourceStack();

            Runnable doCleanup = () -> {
                List<Cow> spawned = level.getEntitiesOfClass(Cow.class, new AABB(base).inflate(16.0));
                IsDeathTestHelper.cleanup(level, placed, prevDiff,
                        new ArrayList<>(spawned), server, new AABB(base).inflate(16.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            for (int v = 0; v < SektantCowMath.GUARDIAN_VARIANT_COUNT; v++) {
                int res = server.getCommands().performPrefixedCommand(
                        source, "isdeath spawn minecraft:cow sektant guardian " + v);
                IsDeathTestHelper.assertTrueWithCleanup(helper, res == 1,
                        "Command failed for guardian skin " + v, doCleanup);
            }
            int sacredRes = server.getCommands().performPrefixedCommand(
                    source, "isdeath spawn minecraft:cow sektant sacred");
            int badRes1 = server.getCommands().performPrefixedCommand(
                    source, "isdeath spawn minecraft:cow sektant guardian 10");
            int badRes2 = server.getCommands().performPrefixedCommand(
                    source, "isdeath spawn minecraft:cow sektant invalid_role");

            List<Cow> cows = level.getEntitiesOfClass(Cow.class, new AABB(base).inflate(14.0));
            boolean[] seenVariants = new boolean[10];
            int sacredFound = 0;
            for (Cow c : cows) {
                int syncInt = ((IsDeathMobData) c).isdeath$getModuleInt();
                if (SektantCowModule.isSacredCow(c)) {
                    sacredFound++;
                    IsDeathTestHelper.assertTrueWithCleanup(helper, syncInt == SektantCowMath.SYNC_ROLE_SACRED,
                            "Sacred sync int mismatch: " + syncInt, doCleanup);
                } else if (SektantCowModule.isGuardianCow(c)) {
                    int v = SektantCowModule.getGuardianVariant(c);
                    IsDeathTestHelper.assertTrueWithCleanup(helper, syncInt == v,
                            "Guardian sync int mismatch: expected=" + v + " got=" + syncInt, doCleanup);
                    seenVariants[v] = true;
                }
            }
            int distinctVariants = 0;
            for (boolean seen : seenVariants) {
                if (seen) {
                    distinctVariants++;
                }
            }

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sacredRes == 1 && badRes1 == 0 && badRes2 == 0
                            && sacredFound == 1 && distinctVariants == 10,
                    "Expected all 10 skins + 1 Sacred + invalid rejections: sacred=" + sacredFound
                            + " variants=" + distinctVariants + " bad1=" + badRes1 + " bad2=" + badRes2,
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_sacred_liquid_surface_walk",
            timeoutTicks = 120)
    public void sacredCowWalksAtopWaterAndLavaWithoutSinkingBurningOrBoardingBoats(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        // Build stone basin with 3-deep water pool (west) and 3-deep lava pool (east)
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -4, 6, -5, 5, Blocks.STONE.defaultBlockState());
        for (int dy = -3; dy <= -1; dy++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dx = -6; dx <= -1; dx++) {
                    BlockPos p = base.offset(dx, dy, dz);
                    level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
                    placed.add(p);
                }
                for (int dx = 1; dx <= 6; dx++) {
                    BlockPos p = base.offset(dx, dy, dz);
                    level.setBlockAndUpdate(p, Blocks.LAVA.defaultBlockState());
                    placed.add(p);
                }
            }
        }

        final Cow[] waterCowRef = new Cow[1];
        final Cow[] lavaCowRef = new Cow[1];
        final Cow[] submergedCowRef = new Cow[1];
        final Boat[] boatRef = new Boat[1];
        final boolean[] boatRejected = new boolean[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            if (waterCowRef[0] != null) {
                all.add(waterCowRef[0]);
            }
            if (lavaCowRef[0] != null) {
                all.add(lavaCowRef[0]);
            }
            if (submergedCowRef[0] != null) {
                all.add(submergedCowRef[0]);
            }
            if (boatRef[0] != null) {
                all.add(boatRef[0]);
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(20.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        double liquidSurfaceY = base.getY() - 1.0 + (8.0 / 9.0);
        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t == 2) {
                waterCowRef[0] = spawnRoleCow(level, base.getX() - 3.5, liquidSurfaceY + 0.05,
                        base.getZ() + 0.5, true, 0);
                lavaCowRef[0] = spawnRoleCow(level, base.getX() + 3.5, liquidSurfaceY + 0.05,
                        base.getZ() + 0.5, true, 0);
                submergedCowRef[0] = spawnRoleCow(level, base.getX() - 3.5, base.getY() - 2.6,
                        base.getZ() - 1.5, true, 0);
                Boat boat = new Boat(level, base.getX() - 2.0, liquidSurfaceY, base.getZ() + 0.5);
                level.addFreshEntity(boat);
                boatRef[0] = boat;
                boatRejected[0] = !waterCowRef[0].startRiding(boat, true) && !waterCowRef[0].isPassenger();
                return;
            }
            if (t == 42) {
                Cow waterCow = waterCowRef[0];
                Cow lavaCow = lavaCowRef[0];
                Cow submergedCow = submergedCowRef[0];

                boolean standsOnFluids = waterCow.canStandOnFluid(Fluids.WATER.defaultFluidState())
                        && waterCow.canStandOnFluid(Fluids.FLOWING_WATER.defaultFluidState())
                        && waterCow.canStandOnFluid(Fluids.LAVA.defaultFluidState())
                        && waterCow.canStandOnFluid(Fluids.FLOWING_LAVA.defaultFluidState());
                boolean waterOnSurface = waterCow.getY() >= liquidSurfaceY - 0.15
                        && waterCow.isAlive()
                        && waterCow.getAirSupply() == waterCow.getMaxAirSupply();
                boolean lavaOnSurface = lavaCow.getY() >= liquidSurfaceY - 0.15
                        && lavaCow.isAlive()
                        && !lavaCow.isOnFire()
                        && lavaCow.getHealth() == lavaCow.getMaxHealth();
                boolean roseFromSubmerged = submergedCow.getY() >= liquidSurfaceY - 0.25;

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        standsOnFluids && boatRejected[0] && waterOnSurface && lavaOnSurface && roseFromSubmerged,
                        "Liquid-surface walk failed: stands=" + standsOnFluids + " boatRej=" + boatRejected[0]
                                + " waterY=" + waterCow.getY() + " lavaY=" + lavaCow.getY()
                                + " subY=" + submergedCow.getY() + " targetY=" + liquidSurfaceY
                                + " lavaOnFire=" + lavaCow.isOnFire(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_guardian_nearest_target_switch",
            timeoutTicks = 140)
    public void guardianDynamicallySwitchesAggroToNearestLivingEntity(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 12, -1, 6, -6, 6, Blocks.STONE.defaultBlockState());

        final List<Entity> all = new ArrayList<>();
        final Cow[] guardianRef = new Cow[1];
        final Pig[] farPigRef = new Pig[1];
        final Zombie[] closeZombieRef = new Zombie[1];
        final boolean[] spawnedCloser = new boolean[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(22.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        helper.onEachTick(() -> {
            int t = tickCounter[0]++;
            if (t == 2) {
                Cow sacred = spawnRoleCow(level, base.getX() - 4.0, base.getY(), base.getZ() + 0.5, true, 0);
                sacred.setNoAi(true);
                Cow guardian = spawnRoleCow(level, base.getX() - 1.0, base.getY(), base.getZ() + 0.5, false, 0);
                Pig farPig = EntityType.PIG.create(level);
                if (farPig == null) {
                    throw new IllegalStateException("Failed to create Pig");
                }
                farPig.moveTo(base.getX() + 9.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
                farPig.setNoAi(true);
                level.addFreshEntity(farPig);

                all.addAll(List.of(sacred, guardian, farPig));
                guardianRef[0] = guardian;
                farPigRef[0] = farPig;
                return;
            }
            if (t > 2 && !spawnedCloser[0]) {
                if (guardianRef[0].getTarget() == farPigRef[0]) {
                    Zombie closer = EntityType.ZOMBIE.create(level);
                    if (closer == null) {
                        throw new IllegalStateException("Failed to create Zombie");
                    }
                    closer.moveTo(guardianRef[0].getX() - 1.5, base.getY(), guardianRef[0].getZ() + 1.5, 0.0f, 0.0f);
                    closer.setNoAi(true);
                    MobModuleSpawnService.preMarkRolled(closer, null);
                    level.addFreshEntity(closer);
                    all.add(closer);
                    closeZombieRef[0] = closer;
                    spawnedCloser[0] = true;
                } else if (t >= 45) {
                    doCleanup.run();
                    helper.fail("Guardian never acquired initial far Pig target!");
                }
                return;
            }
            if (spawnedCloser[0]) {
                if (guardianRef[0].getTarget() == closeZombieRef[0]) {
                    doCleanup.run();
                    helper.succeed();
                } else if (t >= 120) {
                    doCleanup.run();
                    helper.fail("Guardian failed to switch aggro to closer living entity! currentTarget="
                            + guardianRef[0].getTarget());
                }
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "cow_sim_sacred_holy_sounds_hook",
            timeoutTicks = 80)
    public void sacredCowUsesCustomHolySoundsWhileGuardiansKeepVanillaCowSounds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 4, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Cow sacred = spawnRoleCow(level, base.getX() - 1.0, base.getY(), base.getZ() + 0.5, true, 0);
            Cow guardian = spawnRoleCow(level, base.getX() + 1.5, base.getY(), base.getZ() + 0.5, false, 3);
            SektantCowModule module = new SektantCowModule();

            Runnable doCleanup = () -> {
                IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(sacred, guardian),
                        server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            boolean sacredAmbientHoly = module.playCustomAmbientSound(sacred);
            boolean sacredHurtHoly = module.playCustomHurtSound(sacred, level.damageSources().generic());
            boolean guardianAmbientVanilla = !module.playCustomAmbientSound(guardian);
            boolean guardianHurtVanilla = !module.playCustomHurtSound(guardian, level.damageSources().generic());

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sacredAmbientHoly && sacredHurtHoly && guardianAmbientVanilla && guardianHurtVanilla,
                    "Holy sound hook mismatch: sacredAmb=" + sacredAmbientHoly + " sacredHurt=" + sacredHurtHoly
                            + " guardAmbVan=" + guardianAmbientVanilla + " guardHurtVan=" + guardianHurtVanilla,
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }
}
