package io.github.volodimirroskosnij.isdeath.gametest.chicken;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.ChickenStubModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cod;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Comprehensive live server GameTests covering every mechanic of the {@code phantom} Chicken
 * module, its 2 vanilla stubs ({@code chicken.stub.1}, {@code chicken.stub.2}), animal/water/bat
 * coverage, modular animal stripping, pet/aquarium protection, silent vanishes, multi-chicken
 * independence, unloaded-chunk orphan cleanup, and commands.
 */
public final class PhantomChickenGameTest {

    private static Chicken spawnPhantomChicken(ServerLevel level, double x, double y, double z) {
        Chicken chicken = EntityType.CHICKEN.create(level);
        if (chicken == null) {
            throw new IllegalStateException("Failed to create Chicken");
        }
        chicken.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(chicken, level, ModuleRegistry.get(PhantomChickenModule.ID));
        return chicken;
    }

    private static <T extends Mob> T spawnRawMob(ServerLevel level, EntityType<T> type, double x, double y, double z) {
        T mob = type.create(level);
        if (mob == null) {
            throw new IllegalStateException("Failed to create " + type);
        }
        mob.moveTo(x, y, z, 0.0f, 0.0f);
        level.addFreshEntity(mob);
        return mob;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_self_immunity", timeoutTicks = 100)
    public void phantomChickenIsVanillaAndNeverTurnsSelfOrPeerIntoPhantom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 5, -6, 6, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanup, server, new AABB(base).inflate(14.0));

        Chicken phantom1 = spawnPhantomChicken(level, base.getX() - 2.0, base.getY(), base.getZ());
        Chicken phantom2 = spawnPhantomChicken(level, base.getX() + 2.0, base.getY(), base.getZ());
        Chicken normalChicken = EntityType.CHICKEN.create(level);
        if (normalChicken == null) {
            doCleanup.run();
            helper.fail("Failed to create normal Chicken");
            return;
        }
        normalChicken.moveTo(base.getX(), base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(normalChicken, level, ModuleRegistry.get(ChickenStubModule.STUB_1_ID));

        Chicken babyChicken = EntityType.CHICKEN.create(level);
        if (babyChicken == null) {
            doCleanup.run();
            helper.fail("Failed to create baby Chicken");
            return;
        }
        babyChicken.setAge(-24000);
        babyChicken.moveTo(base.getX(), base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        level.addFreshEntity(babyChicken);

        cleanup.add(phantom1);
        cleanup.add(phantom2);
        cleanup.add(normalChicken);
        cleanup.add(babyChicken);

        helper.runAfterDelay(5, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenModule.isPhantomChicken(phantom1)
                            && !PhantomChickenManager.isPhantom(phantom1),
                    "Phantom Chicken 1 must stay a real Phantom Chicken and never become a phantom", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenModule.isPhantomChicken(phantom2)
                            && !PhantomChickenManager.isPhantom(phantom2),
                    "Phantom Chicken 2 must stay a real Phantom Chicken and never become a phantom", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    Math.abs(phantom1.getBbWidth() - 0.4f) < 0.02f
                            && Math.abs(phantom1.getBbHeight() - 0.7f) < 0.02f,
                    "Phantom Chicken must keep vanilla 0.4x0.7 dimensions", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(normalChicken)
                            && !PhantomChickenModule.isPhantomChicken(normalChicken),
                    "Non-phantom stub chicken near Phantom Chicken must become a phantom", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(babyChicken)
                            && !PhantomChickenModule.isPhantomChicken(babyChicken),
                    "Baby chicken near Phantom Chicken must become a phantom and never hold phantom module", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_animal_water_bat_100", timeoutTicks = 120)
    public void phantomConvertsAnimalsWaterAnimalsAndBatsWithin100BlocksOnly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        BlockPos farBase = base.offset(108, 0, 0);
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 6, -8, 8, Blocks.STONE.defaultBlockState());
        // Walled water pool inside arena so water does not flood out and aquatic mobs stay inside
        for (int dx = 1; dx <= 6; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                boolean rim = dx == 1 || dx == 6 || dz == -3 || dz == 3;
                IsDeathTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, dz),
                        rim ? Blocks.STONE.defaultBlockState() : Blocks.WATER.defaultBlockState());
                IsDeathTestHelper.setTrackedBlock(level, placed, base.offset(dx, 1, dz),
                        rim ? Blocks.STONE.defaultBlockState() : Blocks.WATER.defaultBlockState());
            }
        }
        level.setChunkForced(farBase.getX() >> 4, farBase.getZ() >> 4, true);
        IsDeathTestHelper.buildSealedArena(level, placed, farBase, -3, 3, -1, 4, -3, 3, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, new AABB(base).inflate(16.0));
            level.setChunkForced(farBase.getX() >> 4, farBase.getZ() >> 4, false);
        };

        // Existing vanilla animals spawned BEFORE Phantom Chicken arrives (NoAi so Axolotl does not hunt Squid/Cod)
        Pig existingPig = spawnRawMob(level, EntityType.PIG, base.getX() - 4.0, base.getY(), base.getZ());
        existingPig.setNoAi(true);
        Squid existingSquid = spawnRawMob(level, EntityType.SQUID, base.getX() + 3.5, base.getY() + 0.5, base.getZ());
        existingSquid.setNoAi(true);
        Bat existingBat = spawnRawMob(level, EntityType.BAT, base.getX() - 3.0, base.getY() + 3.0, base.getZ() - 2.0);
        existingBat.setNoAi(true);
        Pig farPig = spawnRawMob(level, EntityType.PIG, farBase.getX() + 0.5, farBase.getY(), farBase.getZ() + 0.5);
        farPig.setNoAi(true);

        cleanup.add(existingPig);
        cleanup.add(existingSquid);
        cleanup.add(existingBat);
        cleanup.add(farPig);

        // Spawn Phantom Chicken -> triggers initial sweep + intercepts subsequent new spawns
        Chicken phantomChicken = spawnPhantomChicken(level, base.getX() - 1.0, base.getY(), base.getZ());
        phantomChicken.setNoAi(true);
        cleanup.add(phantomChicken);

        // New spawns AFTER Phantom Chicken is alive
        Cow newCow = spawnRawMob(level, EntityType.COW, base.getX() - 2.0, base.getY(), base.getZ() + 3.0);
        newCow.setNoAi(true);
        Cod newCod = spawnRawMob(level, EntityType.COD, base.getX() + 3.5, base.getY() + 0.5, base.getZ() + 1.5);
        newCod.setNoAi(true);
        Dolphin newDolphin = spawnRawMob(level, EntityType.DOLPHIN, base.getX() + 4.5, base.getY() + 0.5, base.getZ() - 1.5);
        newDolphin.setNoAi(true);
        Axolotl newAxolotl = spawnRawMob(level, EntityType.AXOLOTL, base.getX() + 2.5, base.getY() + 0.5, base.getZ() - 1.5);
        newAxolotl.setNoAi(true);
        Bat newBat = spawnRawMob(level, EntityType.BAT, base.getX() - 1.0, base.getY() + 3.0, base.getZ() + 2.0);
        newBat.setNoAi(true);
        Pig farNewPig = spawnRawMob(level, EntityType.PIG, farBase.getX() - 0.5, farBase.getY(), farBase.getZ() + 0.5);
        farNewPig.setNoAi(true);

        cleanup.add(newCow);
        cleanup.add(newCod);
        cleanup.add(newDolphin);
        cleanup.add(newAxolotl);
        cleanup.add(newBat);
        cleanup.add(farNewPig);

        helper.runAfterDelay(8, () -> {
            UUID ownerId = phantomChicken.getUUID();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    ownerId.equals(PhantomChickenManager.getPhantomOwner(existingPig))
                            && ownerId.equals(PhantomChickenManager.getPhantomOwner(existingSquid))
                            && ownerId.equals(PhantomChickenManager.getPhantomOwner(existingBat)),
                    "Pre-existing Pig, Squid, and Bat within 100 blocks must be converted in-place", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    ownerId.equals(PhantomChickenManager.getPhantomOwner(newCow))
                            && ownerId.equals(PhantomChickenManager.getPhantomOwner(newCod))
                            && ownerId.equals(PhantomChickenManager.getPhantomOwner(newDolphin))
                            && ownerId.equals(PhantomChickenManager.getPhantomOwner(newAxolotl))
                            && ownerId.equals(PhantomChickenManager.getPhantomOwner(newBat)),
                    "Newly spawned Cow, Cod, Dolphin, Axolotl, and Bat within 100 blocks must become phantoms",
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(farPig) && !PhantomChickenManager.isPhantom(farNewPig),
                    "Animals at 108 blocks (>100 radius) must NOT become phantoms", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_strips_modular", timeoutTicks = 120)
    public void phantomReplacesExistingAndNewModularAnimalsWithPureVanillaPhantoms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -14, 14, -1, 10, -14, 14, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(16.0);
        Runnable doCleanup = () -> {
            for (Mob mob : level.getEntitiesOfClass(Mob.class, arenaBox)) {
                mob.discard();
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);
        };

        // 1. Spawn EXISTING modular animals BEFORE any Phantom Chicken exists
        Sheep fatSheep = EntityType.SHEEP.create(level);
        Cow sacredCow = EntityType.COW.create(level);
        Cow guardianCow = EntityType.COW.create(level);
        Cat freakCat = EntityType.CAT.create(level);
        Bee tinyBee = EntityType.BEE.create(level);
        Bee wildPufik = EntityType.BEE.create(level);
        Llama minigunLlama = EntityType.LLAMA.create(level);
        Llama surpriseLlama = EntityType.LLAMA.create(level);
        Camel kamikazeCamel = EntityType.CAMEL.create(level);
        if (fatSheep == null || sacredCow == null || guardianCow == null || freakCat == null
                || tinyBee == null || wildPufik == null || minigunLlama == null
                || surpriseLlama == null || kamikazeCamel == null) {
            doCleanup.run();
            helper.fail("Failed to instantiate modular animals");
            return;
        }
        fatSheep.setColor(DyeColor.BLUE);
        fatSheep.setNoAi(true);
        fatSheep.moveTo(base.getX() - 6.0, base.getY(), base.getZ() - 6.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(fatSheep, level, ModuleRegistry.get(FatSheepModule.ID));
        FatSheepController.setEatCountForTests(fatSheep, 80, 60.0);

        sacredCow.setNoAi(true);
        sacredCow.moveTo(base.getX() - 8.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        SektantCowController.preConfigureExplicitRole(sacredCow, true, 0);
        MobModuleSpawnService.spawnWithExplicitModule(sacredCow, level, ModuleRegistry.get(SektantCowModule.ID));

        guardianCow.setNoAi(true);
        guardianCow.moveTo(base.getX() - 8.0, base.getY(), base.getZ() + 8.0, 0.0f, 0.0f);
        SektantCowController.preConfigureExplicitRole(guardianCow, false, 3);
        MobModuleSpawnService.spawnWithExplicitModule(guardianCow, level, ModuleRegistry.get(SektantCowModule.ID));

        freakCat.setNoAi(true);
        freakCat.moveTo(base.getX() + 8.0, base.getY(), base.getZ() - 8.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(freakCat, level, ModuleRegistry.get(FreakCatModule.ID));

        tinyBee.setNoAi(true);
        tinyBee.moveTo(base.getX() + 6.0, base.getY() + 2.0, base.getZ() + 6.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(tinyBee, level, ModuleRegistry.get(TinyBeeModule.ID));

        wildPufik.setNoAi(true);
        wildPufik.moveTo(base.getX(), base.getY() + 2.0, base.getZ() - 6.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(wildPufik, level, ModuleRegistry.get(PufikBeeModule.ID));

        minigunLlama.setNoAi(true);
        minigunLlama.moveTo(base.getX(), base.getY(), base.getZ() + 8.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(minigunLlama, level, ModuleRegistry.get(MinigunLlamaModule.ID));

        surpriseLlama.setNoAi(true);
        surpriseLlama.moveTo(base.getX() - 4.0, base.getY(), base.getZ() + 8.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(surpriseLlama, level, ModuleRegistry.get(SurpriseLlamaModule.ID));
        ((IsDeathMobData) surpriseLlama).isdeath$getModuleState().putInt("flasksRemaining", 2);
        ((IsDeathMobData) surpriseLlama).isdeath$setActionFlags(SurpriseLlamaModule.packActionFlags(true, 2, true));

        kamikazeCamel.setNoAi(true);
        kamikazeCamel.moveTo(base.getX() + 8.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(kamikazeCamel, level, ModuleRegistry.get(KamikazeModule.ID));

        // Sanity check: before Phantom Chicken arrives, modular animals genuinely have their modules & hitboxes
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                FatSheepModule.ID.equals(((IsDeathMobData) fatSheep).isdeath$getModuleId())
                        && Math.abs(fatSheep.getBbWidth() - FatSheepGrowthMath.MAX_HITBOX_WIDTH) < 0.1f
                        && Math.abs(fatSheep.getBbHeight() - FatSheepGrowthMath.MAX_HITBOX_HEIGHT) < 0.1f
                        && SektantCowModule.ID.equals(((IsDeathMobData) sacredCow).isdeath$getModuleId())
                        && PufikBeeModule.isPufikBee(wildPufik),
                "Modular animals must have active modules before Phantom Chicken spawns", doCleanup);

        // 2. Spawn Phantom Chicken -> queues budgeted replacements (9 modular mobs = 3 ticks at 4/tick)
        Chicken phantomChicken = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        cleanup.add(phantomChicken);

        // 3. Spawn NEW explicit modular animals AFTER Phantom Chicken is alive -> intercepted with visual disguise!
        Sheep newFatSheep = EntityType.SHEEP.create(level);
        Cow newSacredCow = EntityType.COW.create(level);
        Cow newGuardianCow = EntityType.COW.create(level);
        Llama newSurpriseLlama = EntityType.LLAMA.create(level);
        Bee newPufikBee = EntityType.BEE.create(level);
        if (newFatSheep == null || newSacredCow == null || newGuardianCow == null
                || newSurpriseLlama == null || newPufikBee == null) {
            doCleanup.run();
            helper.fail("Failed to create new modular animals");
            return;
        }
        newFatSheep.moveTo(base.getX() - 1.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(newFatSheep, level, ModuleRegistry.get(FatSheepModule.ID));
        newSacredCow.moveTo(base.getX() + 1.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        SektantCowController.preConfigureExplicitRole(newSacredCow, true, 0);
        MobModuleSpawnService.spawnWithExplicitModule(newSacredCow, level, ModuleRegistry.get(SektantCowModule.ID));
        newGuardianCow.moveTo(base.getX() + 3.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        SektantCowController.preConfigureExplicitRole(newGuardianCow, false, 9);
        MobModuleSpawnService.spawnWithExplicitModule(newGuardianCow, level, ModuleRegistry.get(SektantCowModule.ID));
        newSurpriseLlama.moveTo(base.getX() - 3.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(
                newSurpriseLlama, level, ModuleRegistry.get(SurpriseLlamaModule.ID));
        newPufikBee.moveTo(base.getX(), base.getY() + 2.0, base.getZ() + 4.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(newPufikBee, level, ModuleRegistry.get(PufikBeeModule.ID));

        helper.runAfterDelay(12, () -> {
            // Newly spawned explicit modular animals were intercepted pre-attach WITH visual disguise + hitbox
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(newFatSheep)
                            && ModuleRegistry.getActiveModule(newFatSheep) == null
                            && ModuleRegistry.getVisualModule(newFatSheep) instanceof FatSheepModule,
                    "Newly explicitly spawned FatSheep in range must keep FatSheep visual disguise with zero abilities",
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(newSacredCow)
                            && ModuleRegistry.getActiveModule(newSacredCow) == null
                            && !newSacredCow.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                            && !SektantCowModule.isSacredCow(newSacredCow)
                            && ModuleRegistry.getVisualModule(newSacredCow) instanceof SektantCowModule
                            && SektantCowModule.isVisualSacredCow(newSacredCow),
                    "Newly explicitly spawned SacredCow must keep Sacred visual disguise with no Totem or abilities",
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(newGuardianCow)
                            && ModuleRegistry.getActiveModule(newGuardianCow) == null
                            && ModuleRegistry.getVisualModule(newGuardianCow) instanceof SektantCowModule
                            && !SektantCowModule.isVisualSacredCow(newGuardianCow)
                            && SektantCowModule.getVisualGuardianVariant(newGuardianCow) == 9,
                    "Newly explicitly spawned Guardian Cow #9 must keep variant 9 visual disguise", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(newSurpriseLlama)
                            && ModuleRegistry.getActiveModule(newSurpriseLlama) == null
                            && ModuleRegistry.getVisualModule(newSurpriseLlama) instanceof SurpriseLlamaModule
                            && ((IsDeathMobData) newSurpriseLlama).isdeath$getActionFlags()
                            == SurpriseLlamaModule.packActionFlags(false, SurpriseLlamaModule.MAX_SIDE_FLASKS, false),
                    "Newly spawned SurpriseLlama phantom must keep 4 visual flasks with zero abilities", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(newPufikBee)
                            && ModuleRegistry.getActiveModule(newPufikBee) == null
                            && ModuleRegistry.getVisualModule(newPufikBee) instanceof PufikBeeModule
                            && newPufikBee.getMaxHealth() <= 10.5f
                            && Math.abs(newPufikBee.getBbWidth() - 0.7f * PufikBeeModule.SCALE) < 0.1f
                            && Math.abs(newPufikBee.getBbHeight() - 0.6f * PufikBeeModule.SCALE) < 0.1f,
                    "Newly spawned PufikBee phantom must keep 4.0x visual/hitbox with vanilla 10 HP", doCleanup);

            // All 9 original modular instances were discarded and replaced by disguised module-free phantoms
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    fatSheep.isRemoved() && sacredCow.isRemoved() && guardianCow.isRemoved()
                            && freakCat.isRemoved() && tinyBee.isRemoved() && wildPufik.isRemoved()
                            && minigunLlama.isRemoved() && surpriseLlama.isRemoved() && kamikazeCamel.isRemoved(),
                    "All 9 pre-existing modular animals must have been replaced cleanly", doCleanup);

            List<Mob> survivors = level.getEntitiesOfClass(Mob.class, arenaBox, m -> m != phantomChicken);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    survivors.size() == 14,
                    "Expected 14 replacement/intercepted phantom animals, found " + survivors.size(), doCleanup);

            boolean foundStage3BlueFatSheep = false;
            boolean foundReplacedSacred = false;
            boolean foundReplacedGuardian3 = false;
            boolean foundReplacedTinyBee = false;
            boolean foundReplacedPufikBee = false;
            boolean foundReplacedMinigun = false;
            boolean foundReplacedSurprise2Flasks = false;
            boolean foundReplacedKamikaze = false;
            boolean foundReplacedFreakCat = false;

            for (Mob mob : survivors) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        PhantomChickenManager.isPhantom(mob) && ModuleRegistry.getActiveModule(mob) == null,
                        "Every replaced animal must be a module-free phantom: " + mob.getType(), doCleanup);
                if (mob instanceof Sheep sheep && sheep != newFatSheep) {
                    if (sheep.getColor() == DyeColor.BLUE
                            && ModuleRegistry.getVisualModule(sheep) instanceof FatSheepModule
                            && FatSheepController.getSyncedEatCount(sheep) == 80
                            && Math.abs(sheep.getBbWidth() - FatSheepGrowthMath.MAX_HITBOX_WIDTH) < 0.1f
                            && Math.abs(sheep.getBbHeight() - FatSheepGrowthMath.MAX_HITBOX_HEIGHT) < 0.1f
                            && (((IsDeathMobData) sheep).isdeath$getActionFlags()
                            & FatSheepModule.ACTION_FLAG_IMMOBILE) != 0) {
                        foundStage3BlueFatSheep = true;
                    }
                } else if (mob instanceof Cow cow && cow != newSacredCow && cow != newGuardianCow) {
                    IsDeathTestHelper.assertTrueWithCleanup(helper,
                            !cow.hasEffect(IsDeathEffects.TOTEM_BLESSING),
                            "Replaced SacredCow must not retain TotemBlessing", doCleanup);
                    if (ModuleRegistry.getVisualModule(cow) instanceof SektantCowModule) {
                        if (SektantCowModule.isVisualSacredCow(cow)) {
                            foundReplacedSacred = true;
                        } else if (SektantCowModule.getVisualGuardianVariant(cow) == 3) {
                            foundReplacedGuardian3 = true;
                        }
                    }
                } else if (mob instanceof Bee bee && bee != newPufikBee) {
                    IsDeathTestHelper.assertTrueWithCleanup(helper,
                            bee.getMaxHealth() <= 10.5f,
                            "Replaced Pufik/Tiny bee must have vanilla 10 max HP, got " + bee.getMaxHealth(), doCleanup);
                    if (ModuleRegistry.getVisualModule(bee) instanceof TinyBeeModule
                            && Math.abs(bee.getBbWidth() - 0.7f * TinyBeeModule.SCALE) < 0.05f
                            && Math.abs(bee.getBbHeight() - 0.6f * TinyBeeModule.SCALE) < 0.05f) {
                        foundReplacedTinyBee = true;
                    } else if (ModuleRegistry.getVisualModule(bee) instanceof PufikBeeModule
                            && Math.abs(bee.getBbWidth() - 0.7f * PufikBeeModule.SCALE) < 0.1f
                            && Math.abs(bee.getBbHeight() - 0.6f * PufikBeeModule.SCALE) < 0.1f) {
                        foundReplacedPufikBee = true;
                    }
                } else if (mob instanceof Llama llama && llama != newSurpriseLlama) {
                    if (ModuleRegistry.getVisualModule(llama) instanceof MinigunLlamaModule) {
                        foundReplacedMinigun = true;
                    } else if (ModuleRegistry.getVisualModule(llama) instanceof SurpriseLlamaModule
                            && ((IsDeathMobData) llama).isdeath$getActionFlags()
                            == SurpriseLlamaModule.packActionFlags(false, 2, false)) {
                        foundReplacedSurprise2Flasks = true;
                    }
                } else if (mob instanceof Camel camel
                        && ModuleRegistry.getVisualModule(camel) instanceof KamikazeModule) {
                    foundReplacedKamikaze = true;
                } else if (mob instanceof Cat cat
                        && ModuleRegistry.getVisualModule(cat) instanceof FreakCatModule
                        && ((IsDeathMobData) cat).isdeath$getModuleInt() == 0
                        && ((IsDeathMobData) cat).isdeath$getActionFlags() == 0) {
                    foundReplacedFreakCat = true;
                }
            }
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    foundStage3BlueFatSheep && foundReplacedSacred && foundReplacedGuardian3
                            && foundReplacedTinyBee && foundReplacedPufikBee
                            && foundReplacedMinigun && foundReplacedSurprise2Flasks
                            && foundReplacedKamikaze && foundReplacedFreakCat,
                    "All 9 replaced modular phantoms must preserve exact 3D model, variant/stage, and hitbox "
                            + "(fat=" + foundStage3BlueFatSheep
                            + ", sacred=" + foundReplacedSacred
                            + ", guardian3=" + foundReplacedGuardian3
                            + ", tiny=" + foundReplacedTinyBee
                            + ", pufik=" + foundReplacedPufikBee
                            + ", minigun=" + foundReplacedMinigun
                            + ", surprise2=" + foundReplacedSurprise2Flasks
                            + ", kamikaze=" + foundReplacedKamikaze
                            + ", freakCat=" + foundReplacedFreakCat + ")",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_protects_pets", timeoutTicks = 120)
    public void phantomProtectsNamedTamedPufikBucketLeashedAndRiddenAnimals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 6, -8, 8, Blocks.STONE.defaultBlockState());
        for (int dx = 3; dx <= 5; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                IsDeathTestHelper.setTrackedBlock(level, placed, base.offset(dx, 0, dz), Blocks.WATER.defaultBlockState());
            }
        }

        BotHandle ownerBot = IsDeathTestHelper.spawnBot(
                level, "PhantomOwnerBot",
                new Vec3(base.getX() - 5.0, base.getY(), base.getZ()),
                GameType.SURVIVAL, true);
        ServerPlayer ownerPlayer = ownerBot.asServerPlayer();

        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanup, server, new AABB(base).inflate(14.0));

        // 1. Named Sheep
        Sheep namedSheep = EntityType.SHEEP.create(level);
        // 2. Tamed Wolf
        Wolf tamedWolf = EntityType.WOLF.create(level);
        // 3. Tamed Horse
        Horse tamedHorse = EntityType.HORSE.create(level);
        // 4. Bucket-released Axolotl & Cod
        Axolotl bucketAxolotl = EntityType.AXOLOTL.create(level);
        Cod bucketCod = EntityType.COD.create(level);
        // 5. Leashed Cow
        Cow leashedCow = EntityType.COW.create(level);
        // 6. Player-ridden untamed Horse
        Horse riddenHorse = EntityType.HORSE.create(level);
        // 7. Saddled Camel (player-owned)
        Camel saddledCamel = EntityType.CAMEL.create(level);
        // 8. Tamed Pufik Bee
        Bee tamedPufik = EntityType.BEE.create(level);

        if (namedSheep == null || tamedWolf == null || tamedHorse == null || bucketAxolotl == null
                || bucketCod == null || leashedCow == null || riddenHorse == null || saddledCamel == null
                || tamedPufik == null) {
            doCleanup.run();
            helper.fail("Failed to create protected test animals");
            return;
        }

        namedSheep.setCustomName(Component.literal("Fluffy"));
        namedSheep.moveTo(base.getX() - 3.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(namedSheep, level, null);

        tamedWolf.tame(ownerPlayer);
        tamedWolf.moveTo(base.getX() - 2.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        tamedWolf.setNoAi(true);
        level.addFreshEntity(tamedWolf);

        tamedHorse.setTamed(true);
        tamedHorse.moveTo(base.getX() - 1.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        level.addFreshEntity(tamedHorse);

        bucketAxolotl.setFromBucket(true);
        bucketAxolotl.setNoAi(true);
        bucketAxolotl.moveTo(base.getX() + 4.0, base.getY() + 0.3, base.getZ(), 0.0f, 0.0f);
        level.addFreshEntity(bucketAxolotl);

        bucketCod.setFromBucket(true);
        bucketCod.setNoAi(true);
        bucketCod.moveTo(base.getX() + 4.5, base.getY() + 0.3, base.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(bucketCod);

        leashedCow.moveTo(base.getX() - 4.0, base.getY(), base.getZ() + 1.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(leashedCow, level, null);
        leashedCow.setLeashedTo(ownerPlayer, true);

        riddenHorse.moveTo(base.getX() - 5.0, base.getY(), base.getZ() + 1.0, 0.0f, 0.0f);
        riddenHorse.setNoAi(true);
        level.addFreshEntity(riddenHorse);
        ownerPlayer.startRiding(riddenHorse, true);

        saddledCamel.moveTo(base.getX() - 2.0, base.getY(), base.getZ() + 3.0, 0.0f, 0.0f);
        saddledCamel.equipSaddle(null);
        MobModuleSpawnService.spawnWithExplicitModule(saddledCamel, level, null);

        tamedPufik.moveTo(base.getX() - 4.0, base.getY() + 1.5, base.getZ() - 3.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(tamedPufik, level, ModuleRegistry.get(PufikBeeModule.ID));
        ownerPlayer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY, 16));
        for (int i = 0; i < 12 && !PufikBeeModule.isTamed(tamedPufik); i++) {
            tamedPufik.interact(ownerPlayer, InteractionHand.MAIN_HAND);
        }

        // Control: wild unprotected pig MUST become phantom
        Pig wildPig = spawnRawMob(level, EntityType.PIG, base.getX() + 1.0, base.getY(), base.getZ() + 2.0);

        cleanup.addAll(List.of(
                namedSheep, tamedWolf, tamedHorse, bucketAxolotl, bucketCod,
                leashedCow, riddenHorse, saddledCamel, tamedPufik, wildPig
        ));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PufikBeeModule.isTamed(tamedPufik),
                "Test setup: PufikBee must be tamed before spawning Phantom Chicken", doCleanup);

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        cleanup.add(phantomChicken);

        helper.runAfterDelay(10, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(wildPig),
                    "Unprotected wild pig must become a phantom", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(namedSheep) && namedSheep.isAlive(),
                    "Name-Tagged sheep must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(tamedWolf) && tamedWolf.isAlive(),
                    "Tamed wolf must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(tamedHorse) && tamedHorse.isAlive(),
                    "Tamed horse must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(bucketAxolotl) && bucketAxolotl.isAlive(),
                    "Bucket-released Axolotl must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(bucketCod) && bucketCod.isAlive(),
                    "Bucket-released Cod must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(leashedCow) && leashedCow.isAlive(),
                    "Leashed cow must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(riddenHorse) && riddenHorse.isAlive(),
                    "Player-ridden horse must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(saddledCamel) && saddledCamel.isAlive(),
                    "Saddled player-owned camel must be protected", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(tamedPufik)
                            && tamedPufik.isAlive()
                            && PufikBeeModule.isTamed(tamedPufik),
                    "Tamed PufikBee must be protected and keep its module", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_ignores_non_animals", timeoutTicks = 100)
    public void phantomIgnoresMonstersVillagersAndIronGolems(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 5, -8, 8, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanup, server, new AABB(base).inflate(14.0));

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        cleanup.add(phantomChicken);

        Zombie mole = EntityType.ZOMBIE.create(level);
        Creeper silence = EntityType.CREEPER.create(level);
        CaveSpider minmin = EntityType.CAVE_SPIDER.create(level);
        Villager villager = spawnRawMob(level, EntityType.VILLAGER, base.getX() + 4.0, base.getY(), base.getZ() + 4.0);
        IronGolem golem = spawnRawMob(level, EntityType.IRON_GOLEM, base.getX() - 4.0, base.getY(), base.getZ() + 4.0);
        if (mole == null || silence == null || minmin == null) {
            doCleanup.run();
            helper.fail("Failed to create non-animal mobs");
            return;
        }
        mole.moveTo(base.getX() - 4.0, base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(mole, level, ModuleRegistry.get(MoleModule.ID));
        silence.moveTo(base.getX() + 4.0, base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(silence, level, ModuleRegistry.get(SilenceCreeperModule.ID));
        minmin.moveTo(base.getX(), base.getY(), base.getZ() - 5.0, 0.0f, 0.0f);
        MinminSpiderController.preConfigureExplicitHordeSize(minmin, 5);
        MobModuleSpawnService.spawnWithExplicitModule(minmin, level, ModuleRegistry.get(MinminSpiderModule.ID));

        cleanup.addAll(List.of(mole, silence, minmin, villager, golem));

        helper.runAfterDelay(8, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(mole) && MoleModule.ID.equals(((IsDeathMobData) mole).isdeath$getModuleId()),
                    "Zombie Mole must never be affected by Phantom Chicken", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(silence) && SilenceCreeperModule.isSilenceCreeper(silence),
                    "Silence Creeper must never be affected by Phantom Chicken", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(minmin) && MinminSpiderModule.isMinminSpider(minmin),
                    "Minmin Cave Spider must never be affected by Phantom Chicken", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(villager) && !PhantomChickenManager.isPhantom(golem),
                    "Villager and IronGolem must never become phantoms", doCleanup);

            for (CaveSpider extra : level.getEntitiesOfClass(CaveSpider.class, new AABB(base).inflate(14.0))) {
                extra.discard();
            }
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_melee_silent_vanish", timeoutTicks = 100)
    public void phantomVanishesSilentlyOnMeleeHitWithZeroDropsXpAndZeroDurabilityLoss(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 5, -6, 6, Blocks.STONE.defaultBlockState());

        BotHandle attackerBot = IsDeathTestHelper.spawnBot(
                level, "PhantomMeleeBot",
                new Vec3(base.getX() - 1.5, base.getY(), base.getZ()),
                GameType.SURVIVAL, true);
        ServerPlayer attacker = attackerBot.asServerPlayer();
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        attacker.setItemInHand(InteractionHand.MAIN_HAND, sword);

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(10.0);
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX() - 4.0, base.getY(), base.getZ());
        Cow phantomCow = spawnRawMob(level, EntityType.COW, base.getX(), base.getY(), base.getZ());
        Sheep phantomSheep = spawnRawMob(level, EntityType.SHEEP, base.getX() + 0.5, base.getY(), base.getZ() + 1.0);
        cleanup.addAll(List.of(phantomChicken, phantomCow, phantomSheep));

        helper.runAfterDelay(5, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(phantomCow) && PhantomChickenManager.isPhantom(phantomSheep),
                    "Cow and Sheep must be phantoms before melee attack", doCleanup);

            attacker.attack(phantomCow);
            attacker.attack(phantomSheep);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phantomCow.isRemoved() && phantomSheep.isRemoved(),
                    "Both phantoms must vanish immediately upon melee hit", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    attacker.getMainHandItem().getDamageValue() == 0,
                    "Hitting phantoms must consume zero weapon durability, got "
                            + attacker.getMainHandItem().getDamageValue(), doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    level.getEntitiesOfClass(ItemEntity.class, arenaBox).isEmpty()
                            && level.getEntitiesOfClass(ExperienceOrb.class, arenaBox).isEmpty(),
                    "Vanished phantoms must drop zero items and zero XP", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.getLoadedPhantomCount(level, phantomChicken.getUUID()) == 0,
                    "Owner bucket count must drop to 0 after phantoms vanish", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_projectile_env_vanish", timeoutTicks = 100)
    public void phantomVanishesOnArrowPassThroughAndEnvironmentalDamage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 5, -6, 6, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(12.0);
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX() - 5.0, base.getY(), base.getZ() - 3.0);
        Pig arrowTarget = spawnRawMob(level, EntityType.PIG, base.getX(), base.getY(), base.getZ());
        arrowTarget.setNoAi(true);
        Squid fireTarget = spawnRawMob(level, EntityType.SQUID, base.getX() - 2.0, base.getY() + 1.0, base.getZ() + 2.0);
        fireTarget.setNoAi(true);
        cleanup.addAll(List.of(phantomChicken, arrowTarget, fireTarget));

        // Fire an arrow straight through the phantom pig along +X
        Arrow arrow = new Arrow(level, base.getX() - 3.0, base.getY() + 0.5, base.getZ());
        arrow.shoot(1.0, 0.0, 0.0, 2.0f, 0.0f);
        level.addFreshEntity(arrow);
        cleanup.add(arrow);

        // Environmental damage (lava/cactus/fall) on phantom squid
        fireTarget.hurt(level.damageSources().onFire(), 1.0f);

        helper.runAfterDelay(10, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    fireTarget.isRemoved(),
                    "Phantom squid must vanish immediately on environmental damage", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    arrowTarget.isRemoved(),
                    "Phantom pig must vanish immediately when struck by arrow", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    arrow.getX() > base.getX() + 0.5,
                    "Arrow must continue flying past the vanished phantom without bouncing (arrowX="
                            + arrow.getX() + ", targetX=" + base.getX() + ")", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    level.getEntitiesOfClass(ItemEntity.class, arenaBox).isEmpty()
                            && level.getEntitiesOfClass(ExperienceOrb.class, arenaBox).isEmpty(),
                    "No items or XP may drop from arrow/env vanished phantoms", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_noncombat_interactions", timeoutTicks = 100)
    public void phantomDispelsOnNonCombatFarmInteractionsAndPhantomChickensLayNoEggs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 5, -8, 8, Blocks.STONE.defaultBlockState());

        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "PhantomFarmBot",
                new Vec3(base.getX(), base.getY(), base.getZ()),
                GameType.SURVIVAL, true);
        ServerPlayer player = bot.asServerPlayer();

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(12.0);
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX() - 5.0, base.getY(), base.getZ());
        Sheep phantomSheep = spawnRawMob(level, EntityType.SHEEP, base.getX() + 1.0, base.getY(), base.getZ());
        Cow phantomCow = spawnRawMob(level, EntityType.COW, base.getX() + 1.0, base.getY(), base.getZ() + 1.0);
        Cod phantomCod = spawnRawMob(level, EntityType.COD, base.getX() + 1.0, base.getY(), base.getZ() - 1.0);
        Pig phantomPig = spawnRawMob(level, EntityType.PIG, base.getX() - 1.0, base.getY(), base.getZ() + 1.0);
        Chicken illusionChicken = EntityType.CHICKEN.create(level);
        if (illusionChicken == null) {
            doCleanup.run();
            helper.fail("Failed to create illusion chicken");
            return;
        }
        illusionChicken.moveTo(base.getX() - 2.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(illusionChicken, level, null);
        illusionChicken.eggTime = 1;

        cleanup.addAll(List.of(phantomChicken, phantomSheep, phantomCow, phantomCod, phantomPig, illusionChicken));

        helper.runAfterDelay(5, () -> {
            // 1. Shears on phantom sheep -> vanishes, 0 shears durability loss, 0 wool dropped
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
            InteractionResult shearRes = phantomSheep.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    shearRes.consumesAction()
                            && phantomSheep.isRemoved()
                            && player.getMainHandItem().getDamageValue() == 0,
                    "Shearing phantom sheep must dispel it with zero shears wear", doCleanup);

            // 2. Bucket on phantom cow -> vanishes, bucket stays empty
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
            InteractionResult milkRes = phantomCow.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    milkRes.consumesAction()
                            && phantomCow.isRemoved()
                            && player.getMainHandItem().is(Items.BUCKET),
                    "Milking phantom cow must dispel it without filling bucket", doCleanup);

            // 3. Water bucket on phantom cod -> vanishes, bucket stays plain water bucket
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
            InteractionResult bucketRes = phantomCod.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    bucketRes.consumesAction()
                            && phantomCod.isRemoved()
                            && player.getMainHandItem().is(Items.WATER_BUCKET),
                    "Bucketing phantom cod must dispel it without capturing fish", doCleanup);

            // 4. Carrot on phantom pig -> vanishes, carrot count untouched
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARROT, 4));
            InteractionResult feedRes = phantomPig.interact(player, InteractionHand.MAIN_HAND);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    feedRes.consumesAction()
                            && phantomPig.isRemoved()
                            && player.getMainHandItem().getCount() == 4,
                    "Feeding phantom pig must dispel it without consuming carrot", doCleanup);

            // 5. Phantom chicken did NOT lay an egg despite eggTime = 1
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    illusionChicken.isAlive()
                            && illusionChicken.eggTime > 100
                            && level.getEntitiesOfClass(ItemEntity.class, arenaBox).isEmpty(),
                    "Phantom chicken must never lay eggs and zero items may have dropped", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_death_and_orphan", timeoutTicks = 100)
    public void phantomChickenDeathVanishesAllHerPhantomsAndOrphanAutoDiscardsOnLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 5, -8, 8, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(12.0);
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        UUID ownerUuid = phantomChicken.getUUID();
        Pig pig1 = spawnRawMob(level, EntityType.PIG, base.getX() + 2.0, base.getY(), base.getZ());
        Cow cow1 = spawnRawMob(level, EntityType.COW, base.getX() - 2.0, base.getY(), base.getZ());
        Squid squid1 = spawnRawMob(level, EntityType.SQUID, base.getX(), base.getY() + 1.0, base.getZ() + 2.0);
        Bat bat1 = spawnRawMob(level, EntityType.BAT, base.getX(), base.getY() + 2.0, base.getZ() - 2.0);
        cleanup.addAll(List.of(phantomChicken, pig1, cow1, squid1, bat1));

        // Capture NBT of pig1 as if its chunk unloaded before the Phantom Chicken died
        CompoundTag savedPhantomNbt = new CompoundTag();
        pig1.saveWithoutId(savedPhantomNbt);

        helper.runAfterDelay(4, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 4
                            && PhantomChickenManager.isOwnerAliveInWorldState(level, ownerUuid),
                    "All 4 phantoms must be tracked and owner alive before death", doCleanup);

            // Kill Phantom Chicken -> all 4 loaded phantoms must vanish IMMEDIATELY
            phantomChicken.hurt(level.damageSources().genericKill(), 100.0f);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    pig1.isRemoved() && cow1.isRemoved() && squid1.isRemoved() && bat1.isRemoved(),
                    "All loaded phantoms must vanish immediately when Phantom Chicken dies", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 0
                            && !PhantomChickenManager.isOwnerAliveInWorldState(level, ownerUuid),
                    "Owner UUID must be marked dead in SavedData and bucket cleared", doCleanup);

            // Simulate reloading an unloaded chunk containing an orphaned phantom from NBT
            Pig reloadedOrphan = EntityType.PIG.create(level);
            if (reloadedOrphan == null) {
                doCleanup.run();
                helper.fail("Failed to create reloaded orphan pig");
                return;
            }
            reloadedOrphan.load(savedPhantomNbt);
            reloadedOrphan.setUUID(UUID.randomUUID());
            reloadedOrphan.moveTo(base.getX() + 3.0, base.getY(), base.getZ(), 0.0f, 0.0f);
            level.addFreshEntity(reloadedOrphan);
            cleanup.add(reloadedOrphan);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    reloadedOrphan.isRemoved(),
                    "Orphaned phantom reloaded from NBT after owner death must auto-discard on ENTITY_LOAD",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_multi_chicken_no_conflict", timeoutTicks = 120)
    public void multiplePhantomChickensInSamePlaceDoNotConflictAndHaveIndependentPhantoms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 5, -6, 6, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanup, server, new AABB(base).inflate(14.0));

        // Two Phantom Chickens 12 blocks apart (heavily overlapping 100-block radii)
        Chicken chickenA = spawnPhantomChicken(level, base.getX() - 6.0, base.getY(), base.getZ());
        chickenA.setNoAi(true);
        Chicken chickenB = spawnPhantomChicken(level, base.getX() + 6.0, base.getY(), base.getZ());
        chickenB.setNoAi(true);

        // Two pigs near A, two cows near B
        Pig nearA1 = spawnRawMob(level, EntityType.PIG, base.getX() - 5.0, base.getY(), base.getZ() + 1.0);
        Pig nearA2 = spawnRawMob(level, EntityType.PIG, base.getX() - 4.0, base.getY(), base.getZ() - 1.0);
        Cow nearB1 = spawnRawMob(level, EntityType.COW, base.getX() + 5.0, base.getY(), base.getZ() + 1.0);
        Cow nearB2 = spawnRawMob(level, EntityType.COW, base.getX() + 4.0, base.getY(), base.getZ() - 1.0);

        cleanup.addAll(List.of(chickenA, chickenB, nearA1, nearA2, nearB1, nearB2));

        helper.runAfterDelay(5, () -> {
            UUID idA = chickenA.getUUID();
            UUID idB = chickenB.getUUID();

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !PhantomChickenManager.isPhantom(chickenA) && !PhantomChickenManager.isPhantom(chickenB),
                    "Overlapping Phantom Chickens must never phantomize each other", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    idA.equals(PhantomChickenManager.getPhantomOwner(nearA1))
                            && idA.equals(PhantomChickenManager.getPhantomOwner(nearA2)),
                    "Animals closer to A must bind strictly to A", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    idB.equals(PhantomChickenManager.getPhantomOwner(nearB1))
                            && idB.equals(PhantomChickenManager.getPhantomOwner(nearB2)),
                    "Animals closer to B must bind strictly to B", doCleanup);

            // Kill A -> ONLY A's phantoms vanish; B and B's phantoms survive
            chickenA.hurt(level.damageSources().genericKill(), 100.0f);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    nearA1.isRemoved() && nearA2.isRemoved(),
                    "Killing Chicken A must vanish all phantoms bound to A", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    chickenB.isAlive() && nearB1.isAlive() && nearB2.isAlive()
                            && idB.equals(PhantomChickenManager.getPhantomOwner(nearB1))
                            && idB.equals(PhantomChickenManager.getPhantomOwner(nearB2)),
                    "Killing Chicken A must NOT affect Chicken B or B's phantoms", doCleanup);

            // New animal spawned right where A died must now bind cleanly to B
            Sheep afterADied = spawnRawMob(level, EntityType.SHEEP, base.getX() - 5.0, base.getY(), base.getZ());
            cleanup.add(afterADied);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    idB.equals(PhantomChickenManager.getPhantomOwner(afterADied)),
                    "New animal spawned after A dies must bind to remaining live Chicken B", doCleanup);

            // Now kill B -> B's remaining phantoms + newly bound sheep all vanish
            chickenB.hurt(level.damageSources().genericKill(), 100.0f);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    nearB1.isRemoved() && nearB2.isRemoved() && afterADied.isRemoved(),
                    "Killing Chicken B must vanish all phantoms bound to B", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_chunk_unload_keeps_alive", timeoutTicks = 100)
    public void phantomChickenChunkUnloadPreservesOwnerAliveStateAndPhantoms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 5, -6, 6, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanup, server, new AABB(base).inflate(12.0));

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        UUID ownerUuid = phantomChicken.getUUID();
        Pig boundPig = spawnRawMob(level, EntityType.PIG, base.getX() + 2.0, base.getY(), base.getZ());
        cleanup.addAll(List.of(phantomChicken, boundPig));

        helper.runAfterDelay(4, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    ownerUuid.equals(PhantomChickenManager.getPhantomOwner(boundPig)),
                    "Pig must be bound to Phantom Chicken", doCleanup);

            // Simulate chunk unload (NOT death!)
            phantomChicken.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isOwnerAliveInWorldState(level, ownerUuid),
                    "Chunk unload must keep owner UUID alive in PhantomWorldState", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    boundPig.isAlive() && !boundPig.isRemoved()
                            && ownerUuid.equals(PhantomChickenManager.getPhantomOwner(boundPig)),
                    "Chunk unload of Phantom Chicken must NOT kill her phantoms", doCleanup);

            // Clean up saved state via a clean simulated discard on reload
            Chicken reloaded = EntityType.CHICKEN.create(level);
            if (reloaded != null) {
                reloaded.setUUID(ownerUuid);
                reloaded.moveTo(base.getX(), base.getY(), base.getZ(), 0.0f, 0.0f);
                MobModuleSpawnService.spawnWithExplicitModule(reloaded, level, ModuleRegistry.get(PhantomChickenModule.ID));
                reloaded.discard();
            }
            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_commands", timeoutTicks = 100)
    public void isdeathSpawnCommandSupportsChickenPhantomStubsNoneAndRandom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 5, -8, 8, Blocks.STONE.defaultBlockState());

        BotHandle cmdBot = IsDeathTestHelper.spawnBot(
                level, "PhantomCmdBot",
                new Vec3(base.getX(), base.getY(), base.getZ()),
                GameType.CREATIVE, true);
        ServerPlayer player = cmdBot.asServerPlayer();
        player.setYRot(0.0f);
        player.setXRot(0.0f);

        AABB searchBox = new AABB(base).inflate(10.0);
        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> {
            for (Chicken c : level.getEntitiesOfClass(Chicken.class, searchBox)) {
                c.discard();
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, searchBox);
        };

        CommandSourceStack source = player.createCommandSourceStack();
        int rStub1 = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:chicken chicken.stub.1");
        int rMagnet = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:chicken magnet");
        int rNone = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:chicken none");
        int rPhantom = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:chicken phantom");

        helper.runAfterDelay(4, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    rStub1 > 0 && rMagnet > 0 && rNone > 0 && rPhantom > 0,
                    "All /isdeath spawn chicken commands must succeed", doCleanup);

            List<Chicken> chickens = level.getEntitiesOfClass(Chicken.class, searchBox);
            long phantomOwners = chickens.stream().filter(PhantomChickenModule::isPhantomChicken).count();
            long convertedIllusions = chickens.stream().filter(PhantomChickenManager::isPhantom).count();

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phantomOwners == 1 && convertedIllusions >= 3,
                    "Expected 1 Phantom Chicken owner and >= 3 non-phantom chickens converted into phantoms, got owners="
                            + phantomOwners + ", illusions=" + convertedIllusions, doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_universal_hooks", timeoutTicks = 100)
    public void phantomEnforcesStructuralImmutabilityAndGenericVariantHolderPreservation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 5, -10, 10, Blocks.STONE.defaultBlockState());

        AABB arenaBox = new AABB(base).inflate(12.0);
        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> {
            for (Mob mob : level.getEntitiesOfClass(Mob.class, arenaBox)) {
                mob.discard();
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);
        };

        // Pre-existing modular animals with specific VariantHolder variants + Sheep color
        CatVariant expectedCatVariant = BuiltInRegistries.CAT_VARIANT.get(CatVariant.ALL_BLACK);
        Cat freakCat = EntityType.CAT.create(level);
        Llama minigunLlama = EntityType.LLAMA.create(level);
        Sheep fatSheep = EntityType.SHEEP.create(level);
        if (freakCat == null || minigunLlama == null || fatSheep == null || expectedCatVariant == null) {
            doCleanup.run();
            helper.fail("Failed to create VariantHolder test mobs");
            return;
        }
        freakCat.setVariant(expectedCatVariant);
        freakCat.setNoAi(true);
        freakCat.moveTo(base.getX() - 6.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(freakCat, level, ModuleRegistry.get(FreakCatModule.ID));

        minigunLlama.setVariant(Llama.Variant.GRAY);
        minigunLlama.setNoAi(true);
        minigunLlama.moveTo(base.getX() + 6.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(minigunLlama, level, ModuleRegistry.get(MinigunLlamaModule.ID));

        fatSheep.setColor(DyeColor.MAGENTA);
        fatSheep.setNoAi(true);
        fatSheep.moveTo(base.getX(), base.getY(), base.getZ() - 6.0, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(fatSheep, level, ModuleRegistry.get(FatSheepModule.ID));

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        phantomChicken.setNoAi(true);
        cleanup.add(phantomChicken);

        // Spawn a phantom cow and verify structural immutability against direct setModuleId + Guardian conversion
        Cow phantomCow = spawnRawMob(level, EntityType.COW, base.getX(), base.getY(), base.getZ() + 4.0);
        phantomCow.setNoAi(true);
        cleanup.add(phantomCow);

        helper.runAfterDelay(8, () -> {
            // 1. Structural immutability in MobMixin: attempting to assign ANY module to a phantom is silently ignored
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.isPhantom(phantomCow)
                            && ModuleRegistry.getActiveModule(phantomCow) == null,
                    "Cow must be a module-free phantom", doCleanup);
            ((IsDeathMobData) phantomCow).isdeath$setModuleId(SektantCowModule.ID);
            boolean converted = SektantCowController.convertPlainCowToGuardian(phantomCow, level);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    !converted
                            && PhantomChickenManager.isPhantom(phantomCow)
                            && ((IsDeathMobData) phantomCow).isdeath$getModuleId() == null
                            && ModuleRegistry.getActiveModule(phantomCow) == null,
                    "Phantom mob must structurally reject any direct setModuleId or Guardian conversion", doCleanup);

            // 2. Generic VariantHolder<T> + Sheep dye preservation after atomic modular replacement
            List<Cat> cats = level.getEntitiesOfClass(Cat.class, arenaBox);
            List<Llama> llamas = level.getEntitiesOfClass(Llama.class, arenaBox);
            List<Sheep> sheep = level.getEntitiesOfClass(Sheep.class, arenaBox);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    cats.size() == 1
                            && PhantomChickenManager.isPhantom(cats.get(0))
                            && cats.get(0).getVariant() == expectedCatVariant,
                    "Replaced phantom Cat must preserve ALL_BLACK VariantHolder variant", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    llamas.size() == 1
                            && PhantomChickenManager.isPhantom(llamas.get(0))
                            && llamas.get(0).getVariant() == Llama.Variant.GRAY,
                    "Replaced phantom Llama must preserve GRAY VariantHolder variant", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sheep.size() == 1
                            && PhantomChickenManager.isPhantom(sheep.get(0))
                            && sheep.get(0).getColor() == DyeColor.MAGENTA,
                    "Replaced phantom Sheep must preserve MAGENTA wool color", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "phantom_visual_nbt_and_vanish", timeoutTicks = 120)
    public void phantomPreservesVisualDisguiseAndHitboxAcrossNbtReloadAndOneHitVanish(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 8, -10, 10, Blocks.STONE.defaultBlockState());

        AABB arenaBox = new AABB(base).inflate(14.0);
        List<Entity> cleanup = new ArrayList<>();
        Runnable doCleanup = () -> {
            for (Mob mob : level.getEntitiesOfClass(Mob.class, arenaBox)) {
                mob.discard();
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);
        };

        // Pre-existing Stage-3 5x5 FatSheep and Guardian #7 Cow before Phantom Chicken arrives
        Sheep fatSheep = EntityType.SHEEP.create(level);
        Cow guardian7 = EntityType.COW.create(level);
        if (fatSheep == null || guardian7 == null) {
            doCleanup.run();
            helper.fail("Failed to create FatSheep or Guardian Cow");
            return;
        }
        fatSheep.setColor(DyeColor.RED);
        fatSheep.moveTo(base.getX() - 4.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(fatSheep, level, ModuleRegistry.get(FatSheepModule.ID));
        FatSheepController.setEatCountForTests(fatSheep, 80, 60.0);

        guardian7.moveTo(base.getX() + 4.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        SektantCowController.preConfigureExplicitRole(guardian7, false, 7);
        MobModuleSpawnService.spawnWithExplicitModule(guardian7, level, ModuleRegistry.get(SektantCowModule.ID));

        Chicken phantomChicken = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ() + 4.0);
        phantomChicken.setNoAi(true);
        cleanup.add(phantomChicken);

        // Also spawn a new Sacred Cow phantom directly inside the live zone
        Cow sacredPhantom = EntityType.COW.create(level);
        if (sacredPhantom == null) {
            doCleanup.run();
            helper.fail("Failed to create Sacred Cow phantom");
            return;
        }
        sacredPhantom.moveTo(base.getX(), base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
        SektantCowController.preConfigureExplicitRole(sacredPhantom, true, 0);
        MobModuleSpawnService.spawnWithExplicitModule(sacredPhantom, level, ModuleRegistry.get(SektantCowModule.ID));

        helper.runAfterDelay(8, () -> {
            List<Sheep> sheepList = level.getEntitiesOfClass(Sheep.class, arenaBox);
            List<Cow> guardianList = level.getEntitiesOfClass(Cow.class, arenaBox, c -> c != sacredPhantom);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sheepList.size() == 1 && guardianList.size() == 1,
                    "Expected 1 replaced FatSheep and 1 replaced Guardian Cow", doCleanup);

            Sheep phantomFat = sheepList.get(0);
            Cow phantomGuardian7 = guardianList.get(0);

            // 1. Save both disguised phantoms to NBT and reload into fresh entities while owner is alive
            CompoundTag sheepTag = new CompoundTag();
            phantomFat.saveWithoutId(sheepTag);
            CompoundTag cowTag = new CompoundTag();
            phantomGuardian7.saveWithoutId(cowTag);

            Sheep reloadedFat = EntityType.SHEEP.create(level);
            Cow reloadedGuardian = EntityType.COW.create(level);
            if (reloadedFat == null || reloadedGuardian == null) {
                doCleanup.run();
                helper.fail("Failed to instantiate reloaded phantom entities");
                return;
            }
            reloadedFat.load(sheepTag);
            reloadedFat.setUUID(UUID.randomUUID());
            reloadedFat.moveTo(base.getX() - 4.0, base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
            level.addFreshEntity(reloadedFat);

            reloadedGuardian.load(cowTag);
            reloadedGuardian.setUUID(UUID.randomUUID());
            reloadedGuardian.moveTo(base.getX() + 4.0, base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
            level.addFreshEntity(reloadedGuardian);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    reloadedFat.isAlive()
                            && PhantomChickenManager.isPhantom(reloadedFat)
                            && ModuleRegistry.getActiveModule(reloadedFat) == null
                            && ModuleRegistry.getVisualModule(reloadedFat) instanceof FatSheepModule
                            && FatSheepController.getSyncedEatCount(reloadedFat) == 80
                            && Math.abs(reloadedFat.getBbWidth() - FatSheepGrowthMath.MAX_HITBOX_WIDTH) < 0.1f
                            && Math.abs(reloadedFat.getBbHeight() - FatSheepGrowthMath.MAX_HITBOX_HEIGHT) < 0.1f,
                    "Reloaded phantom FatSheep must preserve Stage-3 5x3.5 hitbox and visual disguise "
                            + "(w=" + reloadedFat.getBbWidth() + ", h=" + reloadedFat.getBbHeight()
                            + ", eat=" + FatSheepController.getSyncedEatCount(reloadedFat)
                            + ", visual=" + ModuleRegistry.getVisualModule(reloadedFat) + ")",
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    reloadedGuardian.isAlive()
                            && PhantomChickenManager.isPhantom(reloadedGuardian)
                            && ModuleRegistry.getActiveModule(reloadedGuardian) == null
                            && ModuleRegistry.getVisualModule(reloadedGuardian) instanceof SektantCowModule
                            && !SektantCowModule.isVisualSacredCow(reloadedGuardian)
                            && SektantCowModule.getVisualGuardianVariant(reloadedGuardian) == 7,
                    "Reloaded phantom Guardian Cow must preserve variant 7 visual disguise with zero abilities",
                    doCleanup);

            // 2. One-hit silent vanish on 5x5 FatSheep phantom and Sacred Cow phantom (0 drops, 0 XP)
            phantomFat.hurt(level.damageSources().generic(), 1.0f);
            sacredPhantom.hurt(level.damageSources().generic(), 1.0f);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    phantomFat.isRemoved()
                            && sacredPhantom.isRemoved()
                            && level.getEntitiesOfClass(ItemEntity.class, arenaBox).isEmpty()
                            && level.getEntitiesOfClass(ExperienceOrb.class, arenaBox).isEmpty(),
                    "Disguised 5x5 FatSheep and Sacred Cow phantoms must vanish silently on 1 hit with 0 drops/XP",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }
}
