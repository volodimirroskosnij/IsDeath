package io.github.volodimirroskosnij.isdeath.gametest.bee;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Exhaustive live server GameTests for {@link TinyBeeModule} ("Малютка"):
 * undead-piercing poison across multiple undead types (while preserving vanilla poison immunity),
 * target filtering (Creative/Spectator/ArmorStand/allies/Pufik), water/lava/powder-snow avoidance,
 * hive leash pullback, cooldown-throttled replenishment up to 25, multi-hive overflow routing,
 * broken-hive cohesive pack formation, hive-inheriting contagion, and difficulty poison scaling.
 */
public final class TinyBeeEcologyGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_undead_poison_matrix", timeoutTicks = 120)
    public void tinyBeePoisonsZombieSkeletonAndDrownedWhileVanillaImmunityStaysIntact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 12, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        Bee tiny = BeeTestHelper.spawnTiny(level, base.getX() + 0.5, base.getY() + 1.5, base.getZ() + 0.5);
        Zombie zombie = BeeTestHelper.spawnStationaryMob(
                level, EntityType.ZOMBIE, base.getX() + 2.5, base.getY(), base.getZ() - 1.5);
        Skeleton skeleton = BeeTestHelper.spawnStationaryMob(
                level, EntityType.SKELETON, base.getX() + 2.5, base.getY(), base.getZ() + 0.5);
        Drowned drowned = BeeTestHelper.spawnStationaryMob(
                level, EntityType.DROWNED, base.getX() + 2.5, base.getY(), base.getZ() + 2.5);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(tiny, zombie, skeleton, drowned),
                server, new AABB(base).inflate(14.0));

        // 1. Vanilla poison outside Tiny Bee sting MUST still be rejected by undead
        boolean vanillaAccepted = skeleton.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0));
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !vanillaAccepted && !skeleton.hasEffect(MobEffects.POISON),
                "Vanilla non-Tiny poison must remain blocked on Undead", doCleanup);

        // 2. Tiny Bee sting poisons ALL three undead types
        boolean hitZ = TinyBeeController.performEndlessPoisonSting(tiny, zombie);
        boolean hitS = TinyBeeController.performEndlessPoisonSting(tiny, skeleton);
        boolean hitD = TinyBeeController.performEndlessPoisonSting(tiny, drowned);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                hitZ && hitS && hitD
                        && zombie.hasEffect(MobEffects.POISON)
                        && skeleton.hasEffect(MobEffects.POISON)
                        && drowned.hasEffect(MobEffects.POISON)
                        && !TinyBeeController.isBypassingUndeadPoisonImmunity(),
                "Tiny Bee sting must poison Zombie, Skeleton, and Drowned and clean up thread-local flag",
                doCleanup);

        float hpZ = zombie.getHealth();
        float hpS = skeleton.getHealth();
        float hpD = drowned.getHealth();
        tiny.discard();

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 55) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        zombie.getHealth() < hpZ - 0.5f
                                && skeleton.getHealth() < hpS - 0.5f
                                && drowned.getHealth() < hpD - 0.5f,
                        "All 3 undead mobs must lose HP from active POISON ticks: z="
                                + zombie.getHealth() + "/" + hpZ
                                + " s=" + skeleton.getHealth() + "/" + hpS
                                + " d=" + drowned.getHealth() + "/" + hpD,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_target_exclusions", timeoutTicks = 80)
    public void tinyBeeIgnoresCreativeSpectatorArmorStandOtherTinyBeesAndPufik(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 12, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        Bee tinyA = BeeTestHelper.spawnTiny(level, base.getX() + 0.5, base.getY() + 1.5, base.getZ() + 0.5);
        Bee tinyB = BeeTestHelper.spawnTiny(level, base.getX() + 2.0, base.getY() + 1.5, base.getZ() + 0.5);
        Bee pufik = BeeTestHelper.spawnPufik(level, base.getX() + 0.5, base.getY() + 1.5, base.getZ() + 2.5);
        Bee vanillaBee = BeeTestHelper.spawnBee(
                level, base.getX() + 1.5, base.getY() + 1.5, base.getZ() + 2.0, null, false);
        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        if (stand == null) {
            throw new IllegalStateException("Failed to create ArmorStand");
        }
        stand.moveTo(base.getX() - 1.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(stand);

        BotHandle creativeBot = IsDeathTestHelper.spawnBot(
                level, "TinyCreativeBot", new Vec3(base.getX() + 3.0, base.getY(), base.getZ() + 1.5),
                GameType.CREATIVE, true);
        BotHandle spectatorBot = IsDeathTestHelper.spawnBot(
                level, "TinySpectatorBot", new Vec3(base.getX() + 3.0, base.getY(), base.getZ() - 1.5),
                GameType.SPECTATOR, true);
        BotHandle survivalBot = IsDeathTestHelper.spawnBot(
                level, "TinySurvivalBot", new Vec3(base.getX() - 2.0, base.getY(), base.getZ() - 1.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(tinyA, tinyB, pufik, vanillaBee, stand),
                server, new AABB(base).inflate(14.0));

        ServerPlayer creative = creativeBot.asServerPlayer();
        ServerPlayer spectator = spectatorBot.asServerPlayer();
        ServerPlayer survival = survivalBot.asServerPlayer();

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !TinyBeeController.isValidAttackTarget(tinyA, tinyA)
                        && !TinyBeeController.isValidAttackTarget(tinyA, tinyB)
                        && !TinyBeeController.isValidAttackTarget(tinyA, pufik)
                        && !TinyBeeController.isValidAttackTarget(tinyA, vanillaBee)
                        && !TinyBeeController.isValidAttackTarget(tinyA, stand)
                        && !TinyBeeController.isValidAttackTarget(tinyA, creative)
                        && !TinyBeeController.isValidAttackTarget(tinyA, spectator)
                        && TinyBeeController.isValidAttackTarget(tinyA, survival),
                "Tiny Bee target filter must exclude self/bees/ArmorStand/Creative/Spectator and accept Survival",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_all_fluid_hazards", timeoutTicks = 80)
    public void tinyBeeRejectsTargetsInWaterLavaAndPowderSnowAndEscapesAllThree(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 12, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 11, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        // 3 separate hazard pits: Water (x=2), Lava (x=6), Powder Snow (x=9)
        BeeTestHelper.fillBox(level, placed, base, 1, 3, 0, 1, -1, 1, Blocks.WATER.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, base, 5, 7, 0, 1, -1, 1, Blocks.LAVA.defaultBlockState());
        BeeTestHelper.fillBox(level, placed, base, 9, 10, 0, 1, -1, 1, Blocks.POWDER_SNOW.defaultBlockState());

        Bee dryTiny = BeeTestHelper.spawnTiny(level, base.getX() - 2.5, base.getY() + 2.0, base.getZ() + 0.5);
        Zombie inWater = BeeTestHelper.spawnStationaryMob(
                level, EntityType.ZOMBIE, base.getX() + 2.5, base.getY() + 0.2, base.getZ() + 0.5);
        Zombie inLava = BeeTestHelper.spawnStationaryMob(
                level, EntityType.ZOMBIE, base.getX() + 6.5, base.getY() + 0.2, base.getZ() + 0.5);
        Zombie inSnow = BeeTestHelper.spawnStationaryMob(
                level, EntityType.ZOMBIE, base.getX() + 9.5, base.getY() + 0.2, base.getZ() + 0.5);

        Bee waterBee = BeeTestHelper.spawnTiny(level, base.getX() + 2.5, base.getY() + 0.5, base.getZ() + 0.5);
        Bee lavaBee = BeeTestHelper.spawnTiny(level, base.getX() + 6.5, base.getY() + 0.5, base.getZ() + 0.5);
        Bee snowBee = BeeTestHelper.spawnTiny(level, base.getX() + 9.5, base.getY() + 0.5, base.getZ() + 0.5);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff,
                List.of(dryTiny, inWater, inLava, inSnow, waterBee, lavaBee, snowBee),
                server, new AABB(base).inflate(18.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !TinyBeeController.isValidAttackTarget(dryTiny, inWater)
                        && !TinyBeeController.isValidAttackTarget(dryTiny, inLava)
                        && !TinyBeeController.isValidAttackTarget(dryTiny, inSnow),
                "Tiny Bee must reject targets in Water, Lava, and Powder Snow", doCleanup);

        boolean escW = BeeModule.escapeFluidHazardIfSubmerged(waterBee);
        boolean escL = BeeModule.escapeFluidHazardIfSubmerged(lavaBee);
        boolean escS = BeeModule.escapeFluidHazardIfSubmerged(snowBee);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                escW && escL && escS
                        && waterBee.getDeltaMovement().y >= 0.35
                        && lavaBee.getDeltaMovement().y >= 0.35
                        && snowBee.getDeltaMovement().y >= 0.35,
                "Submerged bees must immediately boost upward out of Water, Lava, and Powder Snow", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_hive_leash_pullback", timeoutTicks = 80)
    public void tinyBeeBeyondHiveLeashDropsTargetAndSteersBackHome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        BlockPos hive = base.offset(0, 1, 0);
        level.setBlock(hive, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(hive);

        Bee boundBee = BeeTestHelper.spawnTiny(level, hive.getX() + 1.5, hive.getY() + 0.5, hive.getZ() + 0.5);
        Zombie nearHiveTarget = BeeTestHelper.spawnStationaryMob(
                level, EntityType.ZOMBIE, hive.getX() + 5.0, hive.getY(), hive.getZ() + 0.5);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(boundBee, nearHiveTarget), server, new AABB(base).inflate(45.0));

        CompoundTag state = ((IsDeathMobData) boundBee).isdeath$getModuleState();
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                hive.equals(TinySwarmHiveManager.getBoundHivePos(state)),
                "Tiny Bee must bind to Hive", doCleanup);

        // Teleport bound bee 33 blocks away (> 28 leash) with an active target -> tick must drop target and pull home
        boundBee.setTarget(nearHiveTarget);
        boundBee.moveTo(hive.getX() + 33.0, hive.getY() + 1.0, hive.getZ() + 0.5, 0.0f, 0.0f);
        TinyBeeController.tick(boundBee, state);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                boundBee.getTarget() == null
                        && boundBee.getMoveControl().hasWanted()
                        && boundBee.getMoveControl().getWantedX() < boundBee.getX(),
                "Out-of-leash Tiny Bee must drop combat target and steer back toward its bound hive", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_replenish_cooldown_rebuild", timeoutTicks = 100)
    public void tinyBeeHiveCooldownThrottlesBreedingAndRebuildsExact25AfterCasualties(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());
        BlockPos hive = base.offset(0, 1, 0);
        level.setBlock(hive, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(hive);

        Bee founder = BeeTestHelper.spawnTiny(level, hive.getX() + 1.5, hive.getY() + 0.5, hive.getZ() + 0.5);
        CompoundTag founderState = ((IsDeathMobData) founder).isdeath$getModuleState();

        Runnable doCleanup = () -> {
            List<Bee> allBees = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(30.0));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(allBees),
                    server, new AABB(base).inflate(30.0));
        };

        // 1. Immediate back-to-back call within cooldown MUST be throttled
        TinySwarmHiveManager.resetHiveCooldownForTests(level, hive);
        boolean first = TinySwarmHiveManager.tryReplenishAtHive(level, founder, hive, founderState);
        boolean secondImmediate = TinySwarmHiveManager.tryReplenishAtHive(level, founder, hive, founderState);
        IsDeathTestHelper.assertTrueWithCleanup(helper, first && !secondImmediate,
                "Hive replenishment cooldown must prevent spawning multiple bees in the same tick", doCleanup);

        // 2. Fill up to 25
        for (int i = 0; i < 30; i++) {
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hive);
            TinySwarmHiveManager.tryReplenishAtHive(level, founder, hive, founderState);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                TinySwarmHiveManager.countLiveBeesForHive(level, hive) == TinySwarmHiveManager.MAX_SWARM_SIZE,
                "Hive must reach exactly 25 live Tiny Bees", doCleanup);

        // 3. Kill 4 bees (25 -> 21), verify survivors rebuild back to exact 25 and stop
        List<Bee> members = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(20.0),
                b -> b != founder && TinyBeeModule.isTinyBee(b));
        for (int i = 0; i < 4 && i < members.size(); i++) {
            members.get(i).kill();
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                TinySwarmHiveManager.countLiveBeesForHive(level, hive) == 21,
                "Killing 4 members must drop swarm count to 21", doCleanup);

        int rebuilt = 0;
        for (int i = 0; i < 10; i++) {
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hive);
            if (TinySwarmHiveManager.tryReplenishAtHive(level, founder, hive, founderState)) {
                rebuilt++;
            }
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                rebuilt == 4 && TinySwarmHiveManager.countLiveBeesForHive(level, hive) == 25,
                "Returning Tiny Bees must rebuild exact 4 fallen members back to 25: rebuilt=" + rebuilt,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_two_hives_overflow", timeoutTicks = 100)
    public void tinyBee26thMemberRoutesToSecondAdjacentHiveWithoutOverflowingFirst(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 10, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        BlockPos hiveA = base.offset(0, 1, 0);
        BlockPos hiveB = base.offset(6, 1, 0);
        level.setBlock(hiveA, Blocks.BEEHIVE.defaultBlockState(), 3);
        level.setBlock(hiveB, Blocks.BEE_NEST.defaultBlockState(), 3);
        placed.add(hiveA);
        placed.add(hiveB);

        Bee founderA = BeeTestHelper.spawnTiny(level, hiveA.getX() + 1.0, hiveA.getY() + 0.5, hiveA.getZ() + 0.5);
        CompoundTag stateA = ((IsDeathMobData) founderA).isdeath$getModuleState();

        Runnable doCleanup = () -> {
            List<Bee> allBees = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(30.0));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(allBees),
                    server, new AABB(base).inflate(30.0));
        };

        // Fill Hive A to exact cap 25
        for (int i = 0; i < 30; i++) {
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hiveA);
            TinySwarmHiveManager.tryReplenishAtHive(level, founderA, hiveA, stateA);
        }

        // Spawn 26th Tiny Bee RIGHT NEXT to full Hive A -> must skip full Hive A and bind to Hive B!
        Bee overflowBee = BeeTestHelper.spawnTiny(level, hiveA.getX() + 1.5, hiveA.getY() + 1.0, hiveA.getZ() + 0.5);
        BlockPos bound26 = TinySwarmHiveManager.getBoundHivePos(
                ((IsDeathMobData) overflowBee).isdeath$getModuleState());

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                hiveB.equals(bound26)
                        && TinySwarmHiveManager.countLiveBeesForHive(level, hiveA) == 25
                        && TinySwarmHiveManager.countLiveBeesForHive(level, hiveB) == 1,
                "26th Tiny Bee must bind to Hive B instead of overflowing Hive A: bound26=" + bound26,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_homeless_pack_cohesion", timeoutTicks = 80)
    public void brokenHiveFormsCohesiveHomelessPackSharingSwarmIdAndCentroid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());
        BlockPos hive = base.offset(0, 1, 0);
        level.setBlock(hive, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(hive);

        List<Bee> pack = new ArrayList<>();
        Bee founder = BeeTestHelper.spawnTiny(level, hive.getX() + 1.5, hive.getY() + 0.5, hive.getZ() + 0.5);
        pack.add(founder);
        CompoundTag founderState = ((IsDeathMobData) founder).isdeath$getModuleState();
        for (int i = 0; i < 4; i++) {
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hive);
            TinySwarmHiveManager.tryReplenishAtHive(level, founder, hive, founderState);
        }
        pack = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(15.0), TinyBeeModule::isTinyBee);

        List<Bee> finalPack = pack;
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, new ArrayList<>(finalPack), server, new AABB(base).inflate(25.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper, finalPack.size() == 5,
                "Expected 5 bees in swarm before hive destruction, got " + finalPack.size(), doCleanup);
        UUID sharedSwarmId = TinySwarmHiveManager.ensureSwarmId(founderState, founder.getRandom());

        // Destroy the hive and tick every member -> all 5 become homeless sharing exact same swarmId
        level.setBlock(hive, Blocks.AIR.defaultBlockState(), 3);
        for (Bee member : finalPack) {
            CompoundTag st = ((IsDeathMobData) member).isdeath$getModuleState();
            TinyBeeController.tick(member, st);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    TinySwarmHiveManager.getBoundHivePos(st) == null
                            && sharedSwarmId.equals(TinySwarmHiveManager.ensureSwarmId(st, member.getRandom())),
                    "Every former hive member must become homeless while keeping identical swarmId", doCleanup);
        }

        Vec3 centroid = TinySwarmHiveManager.computeHomelessPackCenter(level, founder, founderState);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                centroid != null && centroid.distanceTo(Vec3.atCenterOf(hive)) < 8.0,
                "Homeless pack must compute a cohesive centroid around packmates: " + centroid, doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_contagion_hive_inherit", timeoutTicks = 80)
    public void tinyContagionInheritsBoundHiveAndSwarmIdWithoutExceedingCap25(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());
        BlockPos hive = base.offset(0, 1, 0);
        level.setBlock(hive, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(hive);

        Bee alpha = BeeTestHelper.spawnTiny(level, hive.getX() + 1.5, hive.getY() + 0.5, hive.getZ() + 0.5);
        Bee vanillaClose = BeeTestHelper.spawnBee(
                level, hive.getX() + 3.5, hive.getY() + 0.5, hive.getZ() + 0.5, null, false);
        CompoundTag alphaState = ((IsDeathMobData) alpha).isdeath$getModuleState();
        UUID alphaSwarm = TinySwarmHiveManager.ensureSwarmId(alphaState, alpha.getRandom());

        Runnable doCleanup = () -> {
            List<Bee> allBees = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(25.0));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(allBees),
                    server, new AABB(base).inflate(25.0));
        };

        int converted = TinyBeeController.spreadContagion(level, alpha, alphaState);
        CompoundTag convertedState = ((IsDeathMobData) vanillaClose).isdeath$getModuleState();
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                converted == 1
                        && TinyBeeModule.isTinyBee(vanillaClose)
                        && hive.equals(TinySwarmHiveManager.getBoundHivePos(convertedState))
                        && alphaSwarm.equals(TinySwarmHiveManager.ensureSwarmId(convertedState, alpha.getRandom())),
                "Converted bee must inherit source Tiny Bee's hive and swarmId", doCleanup);

        // Fill hive to 25, then convert one more regular bee -> converts to Tiny Bee WITHOUT pushing hive to 26
        for (int i = 0; i < 30; i++) {
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hive);
            TinySwarmHiveManager.tryReplenishAtHive(level, alpha, hive, alphaState);
        }
        Bee extraVanilla = BeeTestHelper.spawnBee(
                level, hive.getX() + 3.0, hive.getY() + 1.5, hive.getZ() + 0.5, null, false);
        TinyBeeController.spreadContagion(level, alpha, alphaState);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                TinyBeeModule.isTinyBee(extraVanilla)
                        && TinySwarmHiveManager.countLiveBeesForHive(level, hive) == 25,
                "Converting extra bee when hive is at 25 must not push hive count above 25", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_difficulty_poison_scaling", timeoutTicks = 80)
    public void tinyBeeStingAppliesZeroPoisonInPeacefulAnd160TickPoisonInHard(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 5, -4, 4, Blocks.STONE.defaultBlockState());

        Bee tiny = BeeTestHelper.spawnTiny(level, base.getX() + 0.5, base.getY() + 1.5, base.getZ() + 0.5);
        Cow peacefulCow = BeeTestHelper.spawnStationaryMob(
                level, EntityType.COW, base.getX() + 2.5, base.getY(), base.getZ() - 1.0);
        Cow hardCow = BeeTestHelper.spawnStationaryMob(
                level, EntityType.COW, base.getX() + 2.5, base.getY(), base.getZ() + 1.5);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(tiny, peacefulCow, hardCow), server, new AABB(base).inflate(14.0));

        server.setDifficulty(Difficulty.PEACEFUL, true);
        TinyBeeController.performEndlessPoisonSting(tiny, peacefulCow);
        boolean poisonedInPeaceful = peacefulCow.hasEffect(MobEffects.POISON);

        server.setDifficulty(Difficulty.HARD, true);
        TinyBeeController.performEndlessPoisonSting(tiny, hardCow);
        MobEffectInstance hardPoison = hardCow.getEffect(MobEffects.POISON);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !poisonedInPeaceful
                        && hardPoison != null
                        && hardPoison.getDuration() == TinyBeeController.POISON_DURATION_TICKS_HARD,
                "Peaceful must apply no poison and Hard must apply 160-tick poison: peaceful="
                        + poisonedInPeaceful + " hard=" + hardPoison,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tiny_hive_replenish_and_baby_scale_sync",
            timeoutTicks = 80)
    public void hiveReplenishedAndBabyConvertedTinyBeesAlwaysKeep035ScaleAndSyncedModule(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());
        BlockPos hive = base.offset(0, 1, 0);
        level.setBlock(hive, Blocks.BEEHIVE.defaultBlockState(), 3);
        placed.add(hive);

        Bee founder = BeeTestHelper.spawnTiny(level, hive.getX() + 1.5, hive.getY() + 0.5, hive.getZ() + 0.5);
        CompoundTag founderState = ((IsDeathMobData) founder).isdeath$getModuleState();

        // Spawn a baby bee right next to the hive (reproduces Spawn Egg click on existing bee)
        Bee babyBee = EntityType.BEE.create(level);
        if (babyBee == null) {
            throw new IllegalStateException("Failed to create Baby Bee");
        }
        babyBee.setBaby(true);
        babyBee.moveTo(hive.getX() + 2.5, hive.getY() + 0.5, hive.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(babyBee);

        Runnable doCleanup = () -> {
            List<Bee> allBees = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(24.0));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(allBees),
                    server, new AABB(base).inflate(24.0));
        };

        // 1. Hive replenishment spawns a non-baby Tiny Bee at exact 0.35x dimensions (~0.245 x 0.21)
        TinySwarmHiveManager.resetHiveCooldownForTests(level, hive);
        boolean replenished = TinySwarmHiveManager.tryReplenishAtHive(level, founder, hive, founderState);
        List<Bee> children = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(12.0),
                b -> b != founder && b != babyBee && TinyBeeModule.isTinyBee(b));
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                replenished && children.size() == 1,
                "Expected hive replenishment to spawn 1 Tiny Bee child, got " + children.size(),
                doCleanup);

        Bee child = children.get(0);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !child.isBaby()
                        && ModuleRegistry.getActiveModule(child) instanceof TinyBeeModule
                        && TinyBeeModule.ID.equals(((IsDeathMobData) child).isdeath$getModuleId())
                        && Math.abs(child.getBbWidth() - 0.7f * TinyBeeModule.SCALE) < 0.02f
                        && Math.abs(child.getBbHeight() - 0.6f * TinyBeeModule.SCALE) < 0.02f,
                "Hive-replenished Tiny Bee must be adult 0.35x scale: baby=" + child.isBaby()
                        + " w=" + child.getBbWidth() + " h=" + child.getBbHeight(),
                doCleanup);

        // 2. Contagion converts the baby bee into an adult 0.35x Tiny Bee (never stuck at 1.0x!)
        int converted = TinyBeeController.spreadContagion(level, founder, founderState);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                converted == 1
                        && !babyBee.isBaby()
                        && ModuleRegistry.getActiveModule(babyBee) instanceof TinyBeeModule
                        && TinyBeeModule.ID.equals(((IsDeathMobData) babyBee).isdeath$getModuleId())
                        && Math.abs(babyBee.getBbWidth() - 0.7f * TinyBeeModule.SCALE) < 0.02f
                        && Math.abs(babyBee.getBbHeight() - 0.6f * TinyBeeModule.SCALE) < 0.02f,
                "Baby bee converted by contagion must mature and scale to 0.35x: conv=" + converted
                        + " baby=" + babyBee.isBaby() + " w=" + babyBee.getBbWidth() + " h=" + babyBee.getBbHeight(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
