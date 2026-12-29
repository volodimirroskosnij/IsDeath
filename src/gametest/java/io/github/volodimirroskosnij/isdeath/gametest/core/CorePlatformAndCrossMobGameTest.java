package io.github.volodimirroskosnij.isdeath.gametest.core;

import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikCargoHelper;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikChestSide;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.camel.CamelStubModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeController;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeExplosionHelper;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatController;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.GuardianZealotAttackGoal;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaStubModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleSharedBreakPool;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * End-to-end live server GameTests covering the shared Is Death platform infrastructure:
 * full `/isdeath spawn` matrix across registered modules, look-raycast wall backstep,
 * player none-chance NBT &amp; dimension-copy lifecycle, natural-load eligibility/restore,
 * simultaneous full NBT save/load roundtrip across active modules, stub vanilla parity,
 * registry cache invalidation / cleanup idempotency, live cross-mob ecosystem interactions,
 * anti-dupe cargo safety, and {@code mobGriefing} / Shulker Box protection.
 */
public final class CorePlatformAndCrossMobGameTest {

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_command_spawn_matrix", timeoutTicks = 80)
    public void commandSpawnMatrixCoversEveryRegisteredModuleAcrossAllFourMobFamilies(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 10, -1, 7, -4, 4, Blocks.STONE.defaultBlockState());

        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "CmdMatrixBot", new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                GameType.CREATIVE, true);
        ServerPlayer player = bot.asServerPlayer();
        player.setYRot(-90.0f); // look toward +X open arena interior
        player.setXRot(0.0f);

        List<Entity> spawnedAll = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, spawnedAll, server, new AABB(base).inflate(18.0));

        List<String[]> cases = List.of(
                new String[] {"minecraft:zombie", MoleModule.ID},
                new String[] {"minecraft:zombie", ZombieStubModule.STUB_1_ID},
                new String[] {"minecraft:zombie", ZombieStubModule.STUB_2_ID},
                new String[] {"minecraft:zombie", IsDeathCommand.MODULE_NONE},
                new String[] {"minecraft:camel", KamikazeModule.ID},
                new String[] {"minecraft:camel", CamelStubModule.STUB_1_ID},
                new String[] {"minecraft:camel", CamelStubModule.STUB_2_ID},
                new String[] {"minecraft:camel", IsDeathCommand.MODULE_NONE},
                new String[] {"minecraft:bee", TinyBeeModule.ID},
                new String[] {"minecraft:bee", PufikBeeModule.ID},
                new String[] {"minecraft:bee", IsDeathCommand.MODULE_NONE},
                new String[] {"minecraft:llama", MinigunLlamaModule.ID},
                new String[] {"minecraft:llama", SurpriseLlamaModule.ID},
                new String[] {"minecraft:llama", LlamaStubModule.STUB_1_ID},
                new String[] {"minecraft:llama", IsDeathCommand.MODULE_NONE}
        );

        AABB scanBox = new AABB(base).inflate(12.0);
        CommandSourceStack source = player.createCommandSourceStack().withPermission(0);

        for (String[] entry : cases) {
            String mobArg = entry[0];
            String modArg = entry[1];
            int res = server.getCommands().performPrefixedCommand(
                    source, "isdeath spawn " + mobArg + " " + modArg);
            List<Mob> found = level.getEntitiesOfClass(Mob.class, scanBox, Entity::isAlive);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    res == 1 && found.size() == 1,
                    "Expected /isdeath spawn " + mobArg + " " + modArg + " to spawn 1 mob: res="
                            + res + " count=" + found.size(),
                    doCleanup);

            Mob mob = found.get(0);
            spawnedAll.add(mob);
            IsDeathMobData data = (IsDeathMobData) mob;
            boolean expectNone = IsDeathCommand.MODULE_NONE.equals(modArg);
            boolean moduleMatch = expectNone
                    ? (data.isdeath$getModuleId() == null && ModuleRegistry.getActiveModule(mob) == null)
                    : (modArg.equals(data.isdeath$getModuleId()) && ModuleRegistry.getActiveModule(mob) != null);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    data.isdeath$isRolled() && !mob.isBaby() && moduleMatch,
                    "Module mismatch for /isdeath spawn " + mobArg + " " + modArg
                            + ": id=" + data.isdeath$getModuleId() + " baby=" + mob.isBaby(),
                    doCleanup);
            mob.discard();
        }

        // Cross-mob invalid module pairing must fail cleanly (return 0, spawn nothing)
        int badCross = server.getCommands().performPrefixedCommand(
                source, "isdeath spawn minecraft:llama " + MoleModule.ID);
        int badMob = server.getCommands().performPrefixedCommand(
                source, "isdeath spawn minecraft:cow " + TinyBeeModule.ID);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                badCross == 0 && badMob == 0 && level.getEntitiesOfClass(Mob.class, scanBox).isEmpty(),
                "Cross-mob or unsupported mob spawn commands must fail with 0 and spawn nothing",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_command_look_raycast", timeoutTicks = 80)
    public void commandLookRaycastBackstepsBeforeWallAndSpawnsInOpenAir(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildFloor(level, placed, base, -6, 8, -1, -4, 4, Blocks.STONE.defaultBlockState());
        // Build solid stone wall at dx = +3 (2.5 blocks from player standing at base.x + 0.5)
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
                IsDeathTestHelper.setTrackedBlock(level, placed, base.offset(3, dy, dz), Blocks.STONE.defaultBlockState());
            }
        }

        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "RaycastBot", new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer player = bot.asServerPlayer();

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(), server, new AABB(base).inflate(14.0));

        // 1. Looking directly at +X wall -> must backstep cleanly BEFORE x = base.x + 3.0!
        player.setYRot(-90.0f);
        player.setXRot(0.0f);
        Vec3 wallHitPos = IsDeathCommand.computeLookSpawnPosition(level, player);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                wallHitPos.x > base.getX() + 1.0 && wallHitPos.x < base.getX() + 2.85,
                "Wall raycast must backstep before solid block at x=" + (base.getX() + 3) + ", got " + wallHitPos.x,
                doCleanup);

        // 2. Looking into open air toward -X -> must spawn at exact 4.0 blocks in front!
        player.setYRot(90.0f);
        player.setXRot(0.0f);
        Vec3 openAirPos = IsDeathCommand.computeLookSpawnPosition(level, player);
        double openDist = openAirPos.distanceTo(player.getEyePosition());
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(openDist - 4.0) < 0.05,
                "Open-air raycast must spawn at 4.0 blocks, got dist=" + openDist,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_player_none_lifecycle", timeoutTicks = 80)
    public void playerNonePercentPersistsThroughNbtAndAliveDimensionCopyWhileDeathResets(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildFloor(level, placed, base, -2, 2, -1, -2, 2, Blocks.STONE.defaultBlockState());

        BotHandle oldBot = IsDeathTestHelper.spawnBot(
                level, "NoneLifeOld", new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        BotHandle newBot = IsDeathTestHelper.spawnBot(
                level, "NoneLifeNew", new Vec3(base.getX() + 1.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(), server, new AABB(base).inflate(10.0));

        ServerPlayer oldPlayer = oldBot.asServerPlayer();
        ServerPlayer newPlayer = newBot.asServerPlayer();
        IsDeathPlayerData oldData = (IsDeathPlayerData) oldPlayer;
        IsDeathPlayerData newData = (IsDeathPlayerData) newPlayer;

        // 1. Increment up to cap 10 and verify clamping
        for (int i = 0; i < 15; i++) {
            oldData.isdeath$incrementNonePercent();
        }
        int capped = oldData.isdeath$getNonePercent();

        // 2. NBT save/load roundtrip preserves custom value (7%)
        oldData.isdeath$setNonePercent(7);
        CompoundTag saved = new CompoundTag();
        oldPlayer.saveWithoutId(saved);
        oldData.isdeath$resetNonePercent();
        oldPlayer.load(saved);
        int afterNbt = oldData.isdeath$getNonePercent();

        // 3. Alive copy (e.g. End portal return) preserves 7%; dead copy resets to 1%
        NoneChanceService.onPlayerCopy(oldPlayer, newPlayer, true);
        int afterAliveCopy = newData.isdeath$getNonePercent();

        NoneChanceService.onPlayerCopy(oldPlayer, newPlayer, false);
        int afterDeadCopy = newData.isdeath$getNonePercent();

        // 4. Death resets old player from 7% back to 1%
        NoneChanceService.onPlayerDeath(oldPlayer);
        int afterDeath = oldData.isdeath$getNonePercent();

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                capped == NoneChanceService.MAX_PERCENT
                        && afterNbt == 7
                        && afterAliveCopy == 7
                        && afterDeadCopy == NoneChanceService.BASE_PERCENT
                        && afterDeath == NoneChanceService.BASE_PERCENT,
                "Unexpected nonePercent lifecycle: cap=" + capped + " nbt=" + afterNbt
                        + " aliveCopy=" + afterAliveCopy + " deadCopy=" + afterDeadCopy + " death=" + afterDeath,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_load_ineligible_and_restore", timeoutTicks = 80)
    public void naturalLoadSkipsAlreadyRolledMobsRestoresAiAndIgnoresIneligibleMobs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Pig pig = EntityType.PIG.create(level);
        Skeleton skeleton = EntityType.SKELETON.create(level);
        Husk husk = EntityType.HUSK.create(level);
        TraderLlama traderLlama = EntityType.TRADER_LLAMA.create(level);
        Zombie babyZombie = EntityType.ZOMBIE.create(level);
        Zombie preRolledNone = EntityType.ZOMBIE.create(level);
        Llama preRolledRestore = EntityType.LLAMA.create(level);
        if (pig == null || skeleton == null || husk == null || traderLlama == null
                || babyZombie == null || preRolledNone == null || preRolledRestore == null) {
            throw new IllegalStateException("Failed to create load test mobs");
        }
        babyZombie.setBaby(true);

        List<Mob> all = List.of(pig, skeleton, husk, traderLlama, babyZombie, preRolledNone, preRolledRestore);
        for (int i = 0; i < all.size(); i++) {
            all.get(i).moveTo(base.getX() - 2.0 + i, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        }

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));

        // 1. Ineligible mobs must stay NOT_ELIGIBLE & unrolled
        for (Mob ineligible : List.of(pig, skeleton, husk, traderLlama, babyZombie)) {
            MobModuleSpawnService.SpawnRollResult r = MobModuleSpawnService.onEntityLoad(ineligible, level, 1000L);
            IsDeathMobData data = (IsDeathMobData) ineligible;
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    r == MobModuleSpawnService.SpawnRollResult.NOT_ELIGIBLE
                            && !data.isdeath$isRolled()
                            && ModuleRegistry.getActiveModule(ineligible) == null,
                    "Ineligible mob must stay unrolled: " + ineligible.getType() + " res=" + r,
                    doCleanup);
        }

        // 2. Pre-rolled NONE mob must NEVER be re-rolled on load
        MobModuleSpawnService.preMarkRolled(preRolledNone, null);
        MobModuleSpawnService.SpawnRollResult noneRes =
                MobModuleSpawnService.onEntityLoad(preRolledNone, level, 2000L);
        IsDeathMobData noneData = (IsDeathMobData) preRolledNone;
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                noneRes == MobModuleSpawnService.SpawnRollResult.RESTORED_OR_ATTACHED
                        && noneData.isdeath$getModuleId() == null
                        && noneData.isdeath$isAiApplied(),
                "Pre-rolled NONE mob must not be re-rolled",
                doCleanup);

        // 3. Pre-rolled module with aiApplied == false must restore AI & stats on load
        MobModuleSpawnService.preMarkRolled(preRolledRestore, MinigunLlamaModule.ID);
        MobModuleSpawnService.SpawnRollResult restoreRes =
                MobModuleSpawnService.onEntityLoad(preRolledRestore, level, 3000L);
        IsDeathMobData restoreData = (IsDeathMobData) preRolledRestore;
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                restoreRes == MobModuleSpawnService.SpawnRollResult.RESTORED_OR_ATTACHED
                        && restoreData.isdeath$isAiApplied()
                        && Math.abs(preRolledRestore.getMaxHealth() - MinigunLlamaModule.MAX_HEALTH) < 1e-4,
                "Saved Minigun Llama must restore AI and 100 HP on chunk reload: hp="
                        + preRolledRestore.getMaxHealth(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_all_modules_nbt_roundtrip", timeoutTicks = 80)
    public void allSixActiveModulesSurviveFullNbtSaveLoadRoundtripSimultaneously(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        List<Entity> cleanupList = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, cleanupList, server, new AABB(base).inflate(16.0));

        // 1. Mole Zombie
        Zombie mole = EntityType.ZOMBIE.create(level);
        // 2. Kamikaze Camel
        Camel kami = EntityType.CAMEL.create(level);
        // 3. Tiny Bee
        Bee tiny = EntityType.BEE.create(level);
        // 4. Tamed & saddled Pufik Bee
        Bee pufik = EntityType.BEE.create(level);
        // 5. Minigun Llama with 42 shots fired
        Llama minigun = EntityType.LLAMA.create(level);
        // 6. Surprise Llama with 2 flasks remaining
        Llama surprise = EntityType.LLAMA.create(level);
        if (mole == null || kami == null || tiny == null || pufik == null || minigun == null || surprise == null) {
            throw new IllegalStateException("Failed to create NBT roundtrip mobs");
        }

        double x = base.getX() + 0.5;
        double y = base.getY();
        double z = base.getZ() + 0.5;
        mole.moveTo(x, y, z, 0, 0);
        kami.moveTo(x + 1, y, z, 0, 0);
        tiny.moveTo(x + 2, y + 1, z, 0, 0);
        pufik.moveTo(x + 3, y + 1, z, 0, 0);
        minigun.moveTo(x + 4, y, z, 0, 0);
        surprise.moveTo(x + 5, y, z, 0, 0);

        MobModuleSpawnService.spawnWithExplicitModule(mole, level, new MoleModule());
        MobModuleSpawnService.spawnWithExplicitModule(kami, level, new KamikazeModule());
        MobModuleSpawnService.spawnWithExplicitModule(tiny, level, new TinyBeeModule());
        MobModuleSpawnService.spawnWithExplicitModule(pufik, level, new PufikBeeModule());
        MobModuleSpawnService.spawnWithExplicitModule(minigun, level, new MinigunLlamaModule());
        MobModuleSpawnService.spawnWithExplicitModule(surprise, level, new SurpriseLlamaModule());

        CompoundTag pufikState = ((IsDeathMobData) pufik).isdeath$getModuleState();
        pufikState.putBoolean("tamed", true);
        pufikState.putBoolean("saddled", true);
        PufikBeeController.syncActionFlags(pufik, pufikState);

        CompoundTag minState = ((IsDeathMobData) minigun).isdeath$getModuleState();
        minState.putInt("shotsFired", 42);

        CompoundTag surState = ((IsDeathMobData) surprise).isdeath$getModuleState();
        surState.putInt("flasksRemaining", 2);
        SurpriseLlamaController.syncFlaskState(surprise, 2, false);

        // Save all 6 into NBT tags and discard originals
        CompoundTag moleTag = new CompoundTag();
        CompoundTag kamiTag = new CompoundTag();
        CompoundTag tinyTag = new CompoundTag();
        CompoundTag pufikTag = new CompoundTag();
        CompoundTag minTag = new CompoundTag();
        CompoundTag surTag = new CompoundTag();
        mole.saveWithoutId(moleTag);
        kami.saveWithoutId(kamiTag);
        tiny.saveWithoutId(tinyTag);
        pufik.saveWithoutId(pufikTag);
        minigun.saveWithoutId(minTag);
        surprise.saveWithoutId(surTag);
        for (Entity e : List.of(mole, kami, tiny, pufik, minigun, surprise)) {
            e.discard();
        }

        // Reload into fresh entities + run onEntityLoad
        Zombie mole2 = reloadMob(level, EntityType.ZOMBIE, moleTag, cleanupList);
        Camel kami2 = reloadMob(level, EntityType.CAMEL, kamiTag, cleanupList);
        Bee tiny2 = reloadMob(level, EntityType.BEE, tinyTag, cleanupList);
        Bee pufik2 = reloadMob(level, EntityType.BEE, pufikTag, cleanupList);
        Llama min2 = reloadMob(level, EntityType.LLAMA, minTag, cleanupList);
        Llama sur2 = reloadMob(level, EntityType.LLAMA, surTag, cleanupList);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                ModuleRegistry.getActiveModule(mole2) instanceof MoleModule
                        && ModuleRegistry.getActiveModule(kami2) instanceof KamikazeModule
                        && Math.abs(kami2.getMaxHealth() - KamikazeController.KAMIKAZE_MAX_HEALTH) < 1e-4
                        && ModuleRegistry.getActiveModule(tiny2) instanceof TinyBeeModule
                        && Math.abs(tiny2.getBbWidth() - 0.7f * TinyBeeModule.SCALE) < 0.02f
                        && ModuleRegistry.getActiveModule(pufik2) instanceof PufikBeeModule
                        && PufikBeeModule.isTamed(pufik2)
                        && PufikBeeModule.isSaddled(pufik2)
                        && Math.abs(pufik2.getBbWidth() - 0.7f * PufikBeeModule.SCALE) < 0.05f
                        && ModuleRegistry.getActiveModule(min2) instanceof MinigunLlamaModule
                        && MinigunLlamaController.getShotsFired(((IsDeathMobData) min2).isdeath$getModuleState()) == 42
                        && ModuleRegistry.getActiveModule(sur2) instanceof SurpriseLlamaModule
                        && SurpriseLlamaModule.getFlasksRemaining(sur2) == 2,
                "All 6 active modules must preserve identity, hitbox scale, stats, and custom state across NBT reload",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_cross_mob_ecosystem_battle", timeoutTicks = 120)
    public void crossMobEcosystemInteractionsWorkHarmoniouslyWithoutConflicts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 10, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        Zombie mole = EntityType.ZOMBIE.create(level);
        Camel kamikaze = EntityType.CAMEL.create(level);
        Bee tiny = EntityType.BEE.create(level);
        Bee pufik = EntityType.BEE.create(level);
        Llama minigun = EntityType.LLAMA.create(level);
        Llama surprise = EntityType.LLAMA.create(level);
        if (mole == null || kamikaze == null || tiny == null || pufik == null
                || minigun == null || surprise == null) {
            throw new IllegalStateException("Failed to create cross-mob ecosystem entities");
        }
        mole.setNoAi(true);
        mole.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 0);
        kamikaze.moveTo(base.getX() + 5.5, base.getY(), base.getZ() - 2.5, 0, 0);
        tiny.moveTo(base.getX() - 2.5, base.getY() + 1.5, base.getZ() + 2.5, 0, 0);
        pufik.moveTo(base.getX() - 2.5, base.getY() + 1.5, base.getZ() - 2.5, 0, 0);
        minigun.moveTo(base.getX() + 4.5, base.getY(), base.getZ() + 0.5, 0, 0);
        surprise.moveTo(base.getX() + 4.5, base.getY(), base.getZ() + 2.5, 0, 0);

        MobModuleSpawnService.spawnWithExplicitModule(mole, level, new MoleModule());
        MobModuleSpawnService.spawnWithExplicitModule(kamikaze, level, new KamikazeModule());
        MobModuleSpawnService.spawnWithExplicitModule(tiny, level, new TinyBeeModule());
        MobModuleSpawnService.spawnWithExplicitModule(pufik, level, new PufikBeeModule());
        MobModuleSpawnService.spawnWithExplicitModule(minigun, level, new MinigunLlamaModule());
        MobModuleSpawnService.spawnWithExplicitModule(surprise, level, new SurpriseLlamaModule());

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(List.of(mole, kamikaze, tiny, pufik, minigun, surprise));
            all.addAll(level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(20.0)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(20.0));
        };

        // 1. Undead Mole rejects vanilla poison, yet Tiny Bee sting poisons undead Mole!
        boolean vanillaRejected = !mole.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 0));
        boolean tinyPoisonsMole = TinyBeeController.performEndlessPoisonSting(tiny, mole)
                && mole.hasEffect(MobEffects.POISON);

        // 2. Pufik stays immune to Tiny Bee contagion & target acquisition
        boolean pufikImmune = !TinyBeeController.canConvertBee(tiny, pufik)
                && !TinyBeeController.isValidAttackTarget(tiny, pufik);
        pufik.setTarget(mole);
        boolean pufikPeaceful = pufik.getTarget() == null;

        // 3. Kamikaze Camel ignores mob attacks (even Minigun spit / Mole melee) and remains asleep!
        boolean kamikazeImmuneToMob = !kamikaze.hurt(level.damageSources().mobAttack(mole), 10.0f)
                && kamikaze.isAlive()
                && KamikazeController.isSleeping(kamikaze);

        // 4. Minigun Llama provoked by Mole locks vendetta; Surprise spit applies chaos effect to living Pufik
        // while Pufik remains strictly peaceful (never retaliates against Surprise Llama)
        minigun.hurt(level.damageSources().mobAttack(mole), 1.0f);
        boolean minigunLockedOnMole = minigun.getTarget() == mole;
        pufik.removeAllEffects();
        LlamaSpit surSpit = SurpriseLlamaController.fireSurpriseSpit(level, surprise, pufik);
        SurpriseLlamaController.handleSpitImpact(surprise, surSpit, pufik);
        boolean surpriseAppliedChaos = !pufik.getActiveEffects().isEmpty() && pufik.getTarget() == null;

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                vanillaRejected
                        && tinyPoisonsMole
                        && pufikImmune
                        && pufikPeaceful
                        && kamikazeImmuneToMob
                        && minigunLockedOnMole
                        && surpriseAppliedChaos,
                "Cross-mob ecosystem failure: vanRej=" + vanillaRejected
                        + " tinyPoison=" + tinyPoisonsMole + " pufikImm=" + pufikImmune
                        + " pufikPeace=" + pufikPeaceful + " kamiImm=" + kamikazeImmuneToMob
                        + " minLock=" + minigunLockedOnMole + " surChaos=" + surpriseAppliedChaos,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_all_stubs_vanilla_parity", timeoutTicks = 80)
    public void allFiveStubModulesPreserveExactVanillaStatsDimensionsAndInteractions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 8, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Zombie vanillaZ = EntityType.ZOMBIE.create(level);
        Zombie stubZ1 = EntityType.ZOMBIE.create(level);
        Zombie stubZ2 = EntityType.ZOMBIE.create(level);
        Camel vanillaC = EntityType.CAMEL.create(level);
        Camel stubC1 = EntityType.CAMEL.create(level);
        Camel stubC2 = EntityType.CAMEL.create(level);
        Llama vanillaL = EntityType.LLAMA.create(level);
        Llama stubL1 = EntityType.LLAMA.create(level);
        if (vanillaZ == null || stubZ1 == null || stubZ2 == null || vanillaC == null
                || stubC1 == null || stubC2 == null || vanillaL == null || stubL1 == null) {
            throw new IllegalStateException("Failed to create stub parity mobs");
        }

        List<Mob> all = List.of(vanillaZ, stubZ1, stubZ2, vanillaC, stubC1, stubC2, vanillaL, stubL1);
        for (int i = 0; i < all.size(); i++) {
            all.get(i).moveTo(base.getX() - 2.0 + i, base.getY(), base.getZ() + 0.5, 0, 0);
        }
        MobModuleSpawnService.spawnWithExplicitModule(vanillaZ, level, null);
        MobModuleSpawnService.spawnWithExplicitModule(stubZ1, level, new ZombieStubModule(ZombieStubModule.STUB_1_ID));
        MobModuleSpawnService.spawnWithExplicitModule(stubZ2, level, new ZombieStubModule(ZombieStubModule.STUB_2_ID));
        MobModuleSpawnService.spawnWithExplicitModule(vanillaC, level, null);
        MobModuleSpawnService.spawnWithExplicitModule(stubC1, level, new CamelStubModule(CamelStubModule.STUB_1_ID));
        MobModuleSpawnService.spawnWithExplicitModule(stubC2, level, new CamelStubModule(CamelStubModule.STUB_2_ID));
        MobModuleSpawnService.spawnWithExplicitModule(vanillaL, level, null);
        MobModuleSpawnService.spawnWithExplicitModule(stubL1, level, new LlamaStubModule(LlamaStubModule.STUB_1_ID));

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(stubZ1.getMaxHealth() - vanillaZ.getMaxHealth()) < 1e-4
                        && Math.abs(stubZ2.getMaxHealth() - vanillaZ.getMaxHealth()) < 1e-4
                        && Math.abs(stubZ1.getBbWidth() - vanillaZ.getBbWidth()) < 1e-4
                        && Math.abs(stubC1.getMaxHealth() - vanillaC.getMaxHealth()) < 1e-4
                        && Math.abs(stubC2.getMaxHealth() - vanillaC.getMaxHealth()) < 1e-4
                        && Math.abs(stubC1.getBbWidth() - vanillaC.getBbWidth()) < 1e-4
                        && Math.abs(stubL1.getBbWidth() - vanillaL.getBbWidth()) < 1e-4
                        && Math.abs(stubL1.getBbHeight() - vanillaL.getBbHeight()) < 1e-4
                        && stubL1.getMaxHealth() < MinigunLlamaModule.MAX_HEALTH,
                "All 5 stub modules must preserve exact vanilla stats and bounding boxes",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_cache_invalidation_and_cleanup", timeoutTicks = 80)
    public void moduleCacheInvalidatesOnRegistryUpdateAndCleanupFiresExactlyOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -3, 3, -1, 5, -3, 3, Blocks.STONE.defaultBlockState());

        AtomicInteger cleanupCount = new AtomicInteger();
        String tempModuleId = "test.cleanup.probe";
        MobModule probe = new MobModule() {
            @Override
            public String getId() {
                return tempModuleId;
            }

            @Override
            public boolean supportsEntityType(EntityType<?> entityType) {
                return entityType == EntityType.ZOMBIE;
            }

            @Override
            public boolean supports(Mob mob) {
                return mob != null && mob.getType() == EntityType.ZOMBIE && !mob.isBaby();
            }

            @Override
            public void onCleanup(Mob mob, CompoundTag state) {
                cleanupCount.incrementAndGet();
            }
        };

        Zombie zombie = EntityType.ZOMBIE.create(level);
        if (zombie == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        zombie.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 0);

        Runnable doCleanup = () -> {
            ModuleRegistry.clearForTests();
            ModuleRegistry.registerDefaultModules();
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(zombie), server, new AABB(base).inflate(12.0));
        };

        // 1. Register probe module -> resolves cleanly -> clear & re-register defaults -> cache invalidates immediately!
        ModuleRegistry.register(probe);
        MobModuleSpawnService.spawnWithExplicitModule(zombie, level, probe);
        boolean resolvedProbe = ModuleRegistry.getActiveModule(zombie) == probe;

        // Trigger die + discard -> onCleanup must fire EXACTLY ONCE (never double-cleaned!)
        zombie.kill();
        zombie.discard();
        int cleanupsAfterKillAndDiscard = cleanupCount.get();

        // Restore default registry and verify cache invalidates stale reference
        ModuleRegistry.clearForTests();
        ModuleRegistry.registerDefaultModules();
        boolean clearedAfterGenBump = ModuleRegistry.getActiveModule(zombie) == null;

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                resolvedProbe && cleanupsAfterKillAndDiscard == 1 && clearedAfterGenBump,
                "Expected probe resolve, exactly-once cleanup, and generation cache invalidation: "
                        + "resolved=" + resolvedProbe + " cleanups=" + cleanupsAfterKillAndDiscard
                        + " cleared=" + clearedAfterGenBump,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_audit_security_and_cross_module", timeoutTicks = 100)
    public void auditSecurityPufikChestUpgradeAntiDupeAndCrossModuleGuards(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 7, -8, 8, Blocks.STONE.defaultBlockState());

        BotHandle bot = IsDeathTestHelper.spawnBot(
                level, "AuditSecBot", new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);
        ServerPlayer player = bot.asServerPlayer();

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(14.0);
        Runnable doCleanup = () -> {
            for (Mob m : level.getEntitiesOfClass(Mob.class, arenaBox)) {
                m.discard();
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);
        };

        // 1. Pufik Bee chest 1->2 upgrade anti-dupe & anti-overwrite regression
        Bee pufik = EntityType.BEE.create(level);
        if (pufik == null) {
            doCleanup.run();
            helper.fail("Failed to create Pufik Bee");
            return;
        }
        pufik.moveTo(base.getX() + 2.0, base.getY() + 1.0, base.getZ() + 0.5, 0.0f, 0.0f);
        pufik.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(pufik, level, ModuleRegistry.get(PufikBeeModule.ID));
        cleanup.add(pufik);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY, 16));
        for (int i = 0; i < 12 && !PufikBeeModule.isTamed(pufik); i++) {
            pufik.interact(player, InteractionHand.MAIN_HAND);
        }
        CompoundTag pufikState = ((IsDeathMobData) pufik).isdeath$getModuleState();
        boolean attached1 = PufikBeeController.attachChestToSide(level, pufik, pufikState, PufikChestSide.LEFT);
        SimpleContainer oldContainer = PufikBeeController.getOrCreateCargoContainer(
                pufik, pufikState, PufikChestSide.LEFT);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                attached1 && oldContainer != null,
                "Expected 1st left chest to attach cleanly", doCleanup);
        oldContainer.setItem(0, new ItemStack(Items.DIAMOND, 10));
        PufikBeeController.openSideChestMenu(pufik, player, pufikState, PufikChestSide.LEFT);

        // Upgrade 1 -> 2 chests while player has oldContainer open!
        boolean attached2 = PufikBeeController.attachChestToSide(level, pufik, pufikState, PufikChestSide.LEFT);
        SimpleContainer newContainer = PufikBeeController.getOrCreateCargoContainer(
                pufik, pufikState, PufikChestSide.LEFT);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                attached2 && newContainer != null && newContainer != oldContainer
                        && !oldContainer.stillValid(player)
                        && oldContainer.isEmpty()
                        && player.containerMenu == player.inventoryMenu
                        && newContainer.getContainerSize() == PufikCargoHelper.DOUBLE_CHEST_SLOTS
                        && newContainer.getItem(0).is(Items.DIAMOND)
                        && newContainer.getItem(0).getCount() == 10,
                "Upgrading Pufik chest must immediately close/invalidate/empty old container with zero dupe",
                doCleanup);

        // Putting items in slot 40 of new 54-slot container and triggering stale oldContainer.stopOpen
        // must NEVER clobber NBT!
        newContainer.setItem(40, new ItemStack(Items.EMERALD, 5));
        oldContainer.stopOpen(player);
        SimpleContainer reloadedCheck = new PufikCargoHelper.PufikCargoContainer(pufik, PufikChestSide.LEFT, 2, pufikState);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                reloadedCheck.getItem(0).is(Items.DIAMOND) && reloadedCheck.getItem(0).getCount() == 10
                        && reloadedCheck.getItem(40).is(Items.EMERALD) && reloadedCheck.getItem(40).getCount() == 5,
                "Stale oldContainer.stopOpen must never overwrite upgraded 54-slot NBT", doCleanup);

        // 2. Cross-module guards: FreakCat protects SacredCow/EnderDragon/Invulnerable;
        //    Minmin, GuardianCow, and TinyBee ignore invisible invulnerable SilenceCreeper;
        //    MinigunLlama spit does not shred armor when hurt() fails on invulnerable target;
        //    Phantom TamableAnimal (Wolf) cannot be leashed.
        Cat freakCat = EntityType.CAT.create(level);
        Cow sacredCow = EntityType.COW.create(level);
        Creeper silence = EntityType.CREEPER.create(level);
        CaveSpider minmin = EntityType.CAVE_SPIDER.create(level);
        Bee tinyBee = EntityType.BEE.create(level);
        Llama minigun = EntityType.LLAMA.create(level);
        Zombie invulnArmored = EntityType.ZOMBIE.create(level);
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(level);
        if (freakCat == null || sacredCow == null || silence == null || minmin == null
                || tinyBee == null || minigun == null || invulnArmored == null || dragon == null) {
            doCleanup.run();
            helper.fail("Failed to create cross-module security test mobs");
            return;
        }
        freakCat.moveTo(base.getX() - 4.0, base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
        freakCat.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(freakCat, level, ModuleRegistry.get(FreakCatModule.ID));

        sacredCow.moveTo(base.getX() - 4.0, base.getY(), base.getZ() + 4.0, 0.0f, 0.0f);
        sacredCow.setNoAi(true);
        SektantCowController.preConfigureExplicitRole(sacredCow, true, 0);
        MobModuleSpawnService.spawnWithExplicitModule(sacredCow, level, ModuleRegistry.get(SektantCowModule.ID));

        silence.moveTo(base.getX() + 4.0, base.getY(), base.getZ() + 4.0, 0.0f, 0.0f);
        silence.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(silence, level, ModuleRegistry.get(SilenceCreeperModule.ID));

        minmin.moveTo(base.getX() + 4.0, base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
        minmin.setNoAi(true);
        MinminSpiderController.preConfigureSingleMemberForTests(minmin, UUID.randomUUID(), 5);
        MobModuleSpawnService.spawnWithExplicitModule(minmin, level, ModuleRegistry.get(MinminSpiderModule.ID));

        tinyBee.moveTo(base.getX(), base.getY() + 2.0, base.getZ() - 4.0, 0.0f, 0.0f);
        tinyBee.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(tinyBee, level, ModuleRegistry.get(TinyBeeModule.ID));

        minigun.moveTo(base.getX() - 2.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        minigun.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(minigun, level, ModuleRegistry.get(MinigunLlamaModule.ID));

        invulnArmored.moveTo(base.getX() + 2.0, base.getY(), base.getZ() - 2.0, 0.0f, 0.0f);
        invulnArmored.setNoAi(true);
        invulnArmored.setInvulnerable(true);
        invulnArmored.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        level.addFreshEntity(invulnArmored);

        LlamaSpit spit = new LlamaSpit(level, minigun);
        MinigunLlamaController.handleSpitImpact(minigun, spit, invulnArmored);

        Chicken phantomChicken = EntityType.CHICKEN.create(level);
        Wolf phantomWolf = EntityType.WOLF.create(level);
        if (phantomChicken == null || phantomWolf == null) {
            doCleanup.run();
            helper.fail("Failed to create Phantom Chicken / Wolf");
            return;
        }
        phantomChicken.moveTo(base.getX(), base.getY(), base.getZ() + 5.0, 0.0f, 0.0f);
        phantomChicken.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(
                phantomChicken, level, ModuleRegistry.get(PhantomChickenModule.ID));
        phantomWolf.moveTo(base.getX() + 1.0, base.getY(), base.getZ() + 5.0, 0.0f, 0.0f);
        phantomWolf.setNoAi(true);
        level.addFreshEntity(phantomWolf);

        cleanup.addAll(List.of(
                freakCat, sacredCow, silence, minmin, tinyBee, minigun,
                invulnArmored, phantomChicken, phantomWolf
        ));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                FreakCatController.isValidVictim(freakCat, sacredCow)
                        && !FreakCatController.isValidVictim(freakCat, invulnArmored)
                        && !FreakCatController.isValidVictim(freakCat, dragon)
                        && !MinminSpiderController.isValidEnemy(minmin, silence)
                        && !GuardianZealotAttackGoal.isValidTarget(silence)
                        && !TinyBeeController.isValidAttackTarget(tinyBee, silence)
                        && invulnArmored.getItemBySlot(EquipmentSlot.HEAD).getDamageValue() == 0
                        && !phantomWolf.canBeLeashed(player),
                "All cross-module security guards (FreakCat can kill SacredCow but not EnderDragon/Invulnerable), "
                        + "Silence invisibility filters, armor-shred guard, and phantom TamableAnimal leash guard",
                doCleanup);

        dragon.discard();
        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_audit_mob_griefing_and_shulker", timeoutTicks = 100)
    public void auditMobGriefingEnforcementAndMoleShulkerPreservation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        boolean prevMobGriefing = level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -7, 7, -1, 7, -7, 7, Blocks.STONE.defaultBlockState());

        BlockPos kamikazeStonePos = base.offset(-4, 0, 0);
        BlockPos hayPos = base.offset(0, 0, 4);
        BlockPos leavesPos = base.offset(4, 2, 0);
        BlockPos shulkerPos = base.offset(0, 0, -4);
        IsDeathTestHelper.setTrackedBlock(level, placed, kamikazeStonePos, Blocks.STONE.defaultBlockState());
        IsDeathTestHelper.setTrackedBlock(level, placed, hayPos, Blocks.HAY_BLOCK.defaultBlockState());
        IsDeathTestHelper.setTrackedBlock(level, placed, leavesPos, Blocks.OAK_LEAVES.defaultBlockState());
        IsDeathTestHelper.setTrackedBlock(level, placed, shulkerPos, Blocks.SHULKER_BOX.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(14.0);
        Runnable doCleanup = () -> {
            level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(prevMobGriefing, server);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);
        };

        // 1. Disable mobGriefing -> Kamikaze explosion, FatSheep block-eating, and Pufik leaf-breaking must preserve blocks!
        level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(false, server);

        Camel kamikaze = EntityType.CAMEL.create(level);
        Sheep fatSheep = EntityType.SHEEP.create(level);
        Bee pufik = EntityType.BEE.create(level);
        Zombie mole = EntityType.ZOMBIE.create(level);
        if (kamikaze == null || fatSheep == null || pufik == null || mole == null) {
            doCleanup.run();
            helper.fail("Failed to create mobGriefing test mobs");
            return;
        }
        kamikaze.moveTo(kamikazeStonePos.getX() + 0.5, kamikazeStonePos.getY() + 1.0, kamikazeStonePos.getZ() + 0.5, 0, 0);
        MobModuleSpawnService.spawnWithExplicitModule(kamikaze, level, ModuleRegistry.get(KamikazeModule.ID));
        KamikazeExplosionHelper.detonateCluster(level, kamikaze, false);

        fatSheep.moveTo(hayPos.getX() + 0.5, hayPos.getY(), hayPos.getZ() - 1.0, 0, 0);
        MobModuleSpawnService.spawnWithExplicitModule(fatSheep, level, ModuleRegistry.get(FatSheepModule.ID));

        pufik.moveTo(leavesPos.getX() + 0.5, leavesPos.getY(), leavesPos.getZ() + 0.5, 0, 0);
        pufik.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(pufik, level, ModuleRegistry.get(PufikBeeModule.ID));
        int leavesBroken = PufikBeeController.breakIntersectingLeaves(level, pufik);

        mole.moveTo(shulkerPos.getX() + 0.5, shulkerPos.getY(), shulkerPos.getZ() + 1.5, 0, 0);
        mole.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(mole, level, ModuleRegistry.get(MoleModule.ID));

        cleanup.addAll(List.of(kamikaze, fatSheep, pufik, mole));

        helper.runAfterDelay(15, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    level.getBlockState(kamikazeStonePos).is(Blocks.STONE)
                            && level.getBlockState(hayPos).is(Blocks.HAY_BLOCK)
                            && leavesBroken == 0
                            && level.getBlockState(leavesPos).is(Blocks.OAK_LEAVES),
                    "mobGriefing=false must prevent Kamikaze, FatSheep, and Pufik from destroying world blocks",
                    doCleanup);

            // 2. Re-enable mobGriefing and verify Mole breaking a Shulker Box drops it intact instead of deleting it!
            level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true, server);
            MoleSharedBreakPool.contributeAndAdvance(level, mole, shulkerPos, 0.6f);
            helper.runAfterDelay(3, () -> {
                MoleSharedBreakPool.BreakOutcome out =
                        MoleSharedBreakPool.contributeAndAdvance(level, mole, shulkerPos, 0.6f);
                List<ItemEntity> droppedShulkers = level.getEntitiesOfClass(
                        ItemEntity.class,
                        new AABB(shulkerPos).inflate(3.0),
                        e -> e.getItem().is(Items.SHULKER_BOX)
                );
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        out == MoleSharedBreakPool.BreakOutcome.BROKEN
                                && level.getBlockState(shulkerPos).isAir()
                                && !droppedShulkers.isEmpty(),
                        "Mole breaking a Shulker Box must drop the Shulker Box intact instead of deleting it",
                        doCleanup);

                doCleanup.run();
                helper.succeed();
            });
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "core_audit_pufik_drop_equipment", timeoutTicks = 60)
    public void auditPufikDropsSaddleAndCargoWhenDoMobLootDisabled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        boolean prevDoMobLoot = level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT);
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(6, 15, 6));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 7, -6, 6, Blocks.STONE.defaultBlockState());

        List<Entity> cleanup = new ArrayList<>();
        AABB arenaBox = new AABB(base).inflate(12.0);
        Runnable doCleanup = () -> {
            level.getGameRules().getRule(GameRules.RULE_DOMOBLOOT).set(prevDoMobLoot, server);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, cleanup, server, arenaBox);
        };

        // Disable doMobLoot: Pufik's saddle, chests, and player cargo must STILL drop via dropEquipment()!
        level.getGameRules().getRule(GameRules.RULE_DOMOBLOOT).set(false, server);

        Bee pufik = EntityType.BEE.create(level);
        if (pufik == null) {
            doCleanup.run();
            helper.fail("Failed to create Pufik Bee");
            return;
        }
        pufik.moveTo(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5, 0.0f, 0.0f);
        pufik.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(pufik, level, ModuleRegistry.get(PufikBeeModule.ID));
        cleanup.add(pufik);

        CompoundTag state = ((IsDeathMobData) pufik).isdeath$getModuleState();
        state.putBoolean("tamed", true);
        state.putBoolean("saddled", true);
        PufikBeeController.syncActionFlags(pufik, state);

        PufikBeeController.attachChestToSide(level, pufik, state, PufikChestSide.LEFT);
        PufikBeeController.attachChestToSide(level, pufik, state, PufikChestSide.LEFT);
        PufikBeeController.attachChestToSide(level, pufik, state, PufikChestSide.RIGHT);

        SimpleContainer leftInv = PufikBeeController.getOrCreateCargoContainer(pufik, state, PufikChestSide.LEFT);
        SimpleContainer rightInv = PufikBeeController.getOrCreateCargoContainer(pufik, state, PufikChestSide.RIGHT);
        if (leftInv == null || rightInv == null) {
            doCleanup.run();
            helper.fail("Failed to initialize Pufik cargo containers");
            return;
        }
        leftInv.setItem(0, new ItemStack(Items.DIAMOND, 12));
        rightInv.setItem(0, new ItemStack(Items.EMERALD, 7));

        pufik.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);

        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, arenaBox);
        int saddles = drops.stream().filter(e -> e.getItem().is(Items.SADDLE))
                .mapToInt(e -> e.getItem().getCount()).sum();
        int chests = drops.stream().filter(e -> e.getItem().is(Items.CHEST))
                .mapToInt(e -> e.getItem().getCount()).sum();
        int diamonds = drops.stream().filter(e -> e.getItem().is(Items.DIAMOND))
                .mapToInt(e -> e.getItem().getCount()).sum();
        int emeralds = drops.stream().filter(e -> e.getItem().is(Items.EMERALD))
                .mapToInt(e -> e.getItem().getCount()).sum();

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !pufik.isAlive()
                        && !PufikBeeModule.isSaddled(pufik)
                        && PufikBeeModule.getTotalChestCount(pufik) == 0
                        && saddles == 1
                        && chests == 3
                        && diamonds == 12
                        && emeralds == 7,
                "Expected Pufik saddle & cargo to drop via dropEquipment() even with doMobLoot=false: saddles="
                        + saddles + " chests=" + chests + " diamonds=" + diamonds + " emeralds=" + emeralds,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    private static <T extends Mob> T reloadMob(
            ServerLevel level,
            EntityType<T> type,
            CompoundTag saved,
            List<Entity> cleanupList
    ) {
        T fresh = type.create(level);
        if (fresh == null) {
            throw new IllegalStateException("Failed to create reloaded mob: " + type);
        }
        fresh.load(saved);
        MobModuleSpawnService.onEntityLoad(fresh, level, 5000L);
        cleanupList.add(fresh);
        return fresh;
    }
}
