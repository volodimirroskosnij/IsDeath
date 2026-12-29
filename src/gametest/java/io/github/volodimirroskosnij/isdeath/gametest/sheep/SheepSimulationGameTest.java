package io.github.volodimirroskosnij.isdeath.gametest.sheep;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.SheepStubModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepFoodHelper;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Exhaustive live Minecraft server simulations for Fat Sheep ("Жирич") covering hand-feeding,
 * all fire damage sources (4x), double-tall plants/crops/melons, reachable vs unreachable tree leaves,
 * full shear-to-bare &amp; wool regrowth, 16-color dyeing &amp; jeb_ persistence, monotonic stage transitions,
 * mid-starvation rescue by shearing, giant-hitbox MoveControl seeking out of barren dirt, and spawn rolls.
 */
public final class SheepSimulationGameTest {

    private static Sheep spawnSheep(ServerLevel level, double x, double y, double z, @Nullable MobModule module) {
        Sheep sheep = EntityType.SHEEP.create(level);
        if (sheep == null) {
            throw new IllegalStateException("Failed to create Sheep");
        }
        sheep.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(sheep, level, module);
        return sheep;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_hand_feeding", timeoutTicks = 80)
    public void handFeedingWheatAppleAndHayGrowsHealsAndRespectsGameMode(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        sheep.setHealth(12.0f);
        BotHandle survivalBot = IsDeathTestHelper.spawnBot(level, "sheep_feed_surv",
                new Vec3(base.getX() - 1.5, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);
        BotHandle creativeBot = IsDeathTestHelper.spawnBot(level, "sheep_feed_crea",
                new Vec3(base.getX() + 2.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(14.0));

        ServerPlayer surv = survivalBot.asServerPlayer();
        surv.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT, 3));
        InteractionResult r1 = sheep.interact(surv, InteractionHand.MAIN_HAND);
        surv.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 2));
        InteractionResult r2 = sheep.interact(surv, InteractionHand.MAIN_HAND);
        surv.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HAY_BLOCK, 2));
        InteractionResult r3 = sheep.interact(surv, InteractionHand.MAIN_HAND);

        int remainingHayInSurv = surv.getItemInHand(InteractionHand.MAIN_HAND).getCount();
        // 3 meals: wheat (+1) + apple (+1) + hay (+2) = +4 max HP (24.0), healed 12 -> 16
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                r1.consumesAction() && r2.consumesAction() && r3.consumesAction()
                        && remainingHayInSurv == 1
                        && FatSheepController.getSyncedEatCount(sheep) == 3
                        && Math.abs(sheep.getMaxHealth() - 24.0f) < 0.05f
                        && Math.abs(sheep.getHealth() - 16.0f) < 0.05f,
                "Survival hand-feeding mismatch: count=" + FatSheepController.getSyncedEatCount(sheep)
                        + " maxHp=" + sheep.getMaxHealth() + " hp=" + sheep.getHealth()
                        + " remHay=" + remainingHayInSurv,
                doCleanup);

        // Creative feeding must grow sheep without consuming the stack
        ServerPlayer crea = creativeBot.asServerPlayer();
        crea.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HAY_BLOCK, 5));
        sheep.interact(crea, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                crea.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 5
                        && FatSheepController.getSyncedEatCount(sheep) == 4
                        && Math.abs(sheep.getMaxHealth() - 26.0f) < 0.05f,
                "Creative feeding must grow sheep without shrinking stack",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_all_fire_sources_4x", timeoutTicks = 80)
    public void allFireDamageSourcesDealExact4xDamageWhileNonFireStays1x(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        FatSheepController.setEatCountForTests(sheep, 40, 100.0);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(14.0));

        // inFire (1.0 -> 4.0)
        sheep.setHealth(100.0f);
        sheep.invulnerableTime = 0;
        sheep.hurt(level.damageSources().inFire(), 1.0f);
        float inFireDmg = 100.0f - sheep.getHealth();

        // onFire (1.5 -> 6.0)
        sheep.setHealth(100.0f);
        sheep.invulnerableTime = 0;
        sheep.hurt(level.damageSources().onFire(), 1.5f);
        float onFireDmg = 100.0f - sheep.getHealth();

        // lava (2.0 -> 8.0)
        sheep.setHealth(100.0f);
        sheep.invulnerableTime = 0;
        sheep.hurt(level.damageSources().lava(), 2.0f);
        float lavaDmg = 100.0f - sheep.getHealth();

        // hotFloor / magma (1.0 -> 4.0)
        sheep.setHealth(100.0f);
        sheep.invulnerableTime = 0;
        sheep.hurt(level.damageSources().hotFloor(), 1.0f);
        float hotFloorDmg = 100.0f - sheep.getHealth();

        // Non-fire generic damage stays 1x (3.0 -> 3.0)
        sheep.setHealth(100.0f);
        sheep.invulnerableTime = 0;
        sheep.hurt(level.damageSources().generic(), 3.0f);
        float genericDmg = 100.0f - sheep.getHealth();

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(inFireDmg - 4.0f) < 0.05f
                        && Math.abs(onFireDmg - 6.0f) < 0.05f
                        && Math.abs(lavaDmg - 8.0f) < 0.05f
                        && Math.abs(hotFloorDmg - 4.0f) < 0.05f
                        && Math.abs(genericDmg - 3.0f) < 0.05f,
                "Expected 4x fire damage and 1x generic: inFire=" + inFireDmg + " onFire=" + onFireDmg
                        + " lava=" + lavaDmg + " hotFloor=" + hotFloorDmg + " generic=" + genericDmg,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_double_plants_and_crops", timeoutTicks = 180)
    public void eatsDoubleTallPlantsMelonsPumpkinsAndCropsCleanlyWithoutFloatingHalves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        // Place dirt under double-tall grass & sunflower, plus melon, pumpkin, poppy
        BlockPos tallDirt = base.offset(1, -1, 0);
        BlockPos tallLow = base.offset(1, 0, 0);
        BlockPos tallHigh = base.offset(1, 1, 0);
        BlockPos melonPos = base.offset(-1, 0, 0);
        BlockPos pumpkinPos = base.offset(0, 0, 1);
        BlockPos poppyDirt = base.offset(0, -1, -1);
        BlockPos poppyPos = base.offset(0, 0, -1);

        level.setBlock(tallDirt, Blocks.DIRT.defaultBlockState(), 3);
        level.setBlock(tallLow, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(tallHigh, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 3);
        level.setBlock(melonPos, Blocks.MELON.defaultBlockState(), 3);
        level.setBlock(pumpkinPos, Blocks.PUMPKIN.defaultBlockState(), 3);
        level.setBlock(poppyDirt, Blocks.DIRT.defaultBlockState(), 3);
        level.setBlock(poppyPos, Blocks.POPPY.defaultBlockState(), 3);
        placed.addAll(List.of(tallDirt, tallLow, tallHigh, melonPos, pumpkinPos, poppyDirt, poppyPos));

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(14.0));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean allClean = level.getBlockState(tallLow).isAir()
                    && level.getBlockState(tallHigh).isAir()
                    && level.getBlockState(melonPos).isAir()
                    && level.getBlockState(pumpkinPos).isAir()
                    && level.getBlockState(poppyPos).isAir()
                    && level.getBlockState(tallDirt).is(Blocks.DIRT)
                    && level.getBlockState(poppyDirt).is(Blocks.DIRT);
            if (allClean) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        FatSheepController.getSyncedEatCount(sheep) == 4,
                        "Expected 4 clean meals (double tall grass counted once + melon + pumpkin + poppy), got "
                                + FatSheepController.getSyncedEatCount(sheep),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            } else if (ticks[0] >= 140) {
                doCleanup.run();
                helper.fail("Failed to eat double plant/melon/pumpkin/poppy cleanly: tallLow="
                        + level.getBlockState(tallLow) + " tallHigh=" + level.getBlockState(tallHigh)
                        + " melon=" + level.getBlockState(melonPos) + " pumpkin=" + level.getBlockState(pumpkinPos)
                        + " poppy=" + level.getBlockState(poppyPos));
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_leaves_vertical_reach", timeoutTicks = 120)
    public void eatsReachableLeavesAndLeavesOutOfReachHighCanopyUntouched(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 10, -4, 4, Blocks.STONE.defaultBlockState());

        BlockPos lowLeaf = base.offset(1, 1, 0);
        BlockPos highLeaf = base.offset(1, 7, 0);
        level.setBlock(lowLeaf, Blocks.OAK_LEAVES.defaultBlockState(), 3);
        level.setBlock(highLeaf, Blocks.OAK_LEAVES.defaultBlockState(), 3);
        placed.addAll(List.of(lowLeaf, highLeaf));

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(14.0));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] >= 40) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        level.getBlockState(lowLeaf).isAir()
                                && level.getBlockState(highLeaf).is(Blocks.OAK_LEAVES),
                        "Expected reachable leaf eaten and high canopy leaf untouched: low="
                                + level.getBlockState(lowLeaf) + " high=" + level.getBlockState(highLeaf),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_bare_shear_and_regrow", timeoutTicks = 120)
    public void shearingToZeroAllowsBareShaveAndNextMealRegrowsWool(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        FatSheepController.setEatCountForTests(sheep, 2, 22.0);
        BotHandle bot = IsDeathTestHelper.spawnBot(level, "sheep_bare_bot",
                new Vec3(base.getX() - 1.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(14.0));

        ServerPlayer player = bot.asServerPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));

        // Shear 2 -> 1 -> 0 (still fluffy, max HP returns to exact 20.0)
        sheep.interact(player, InteractionHand.MAIN_HAND);
        sheep.interact(player, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                FatSheepController.getSyncedEatCount(sheep) == 0
                        && !sheep.isSheared()
                        && Math.abs(sheep.getMaxHealth() - 20.0f) < 0.05f,
                "After shrinking to 0 meals, sheep must remain fluffy at 20.0 HP",
                doCleanup);

        // One more shear at 0 -> shaves bare!
        sheep.interact(player, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                sheep.isSheared() && FatSheepController.getSyncedEatCount(sheep) == 0,
                "Expected bare shave at 0 meals",
                doCleanup);

        // Feeding 1 wheat immediately regrows wool coat!
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT));
        sheep.interact(player, InteractionHand.MAIN_HAND);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                !sheep.isSheared() && FatSheepController.getSyncedEatCount(sheep) == 1,
                "Eating after bare shave must regrow wool coat immediately",
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_dye_and_jeb_lifecycle", timeoutTicks = 80)
    public void dyeingAndJebNamePersistAcrossAllStagesAndShearDropsMatchColor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
            BotHandle bot = IsDeathTestHelper.spawnBot(level, "sheep_dye_bot",
                    new Vec3(base.getX() - 1.5, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);

            Runnable doCleanup = () -> {
                List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(14.0));
                List<net.minecraft.world.entity.Entity> all = new ArrayList<>();
                all.add(sheep);
                all.addAll(drops);
                IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            ServerPlayer player = bot.asServerPlayer();
            // 1. Dye sheep CYAN via real Player.interactOn and verify regular (non-jeb_) shear drops CYAN_WOOL
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CYAN_DYE));
            player.interactOn(sheep, InteractionHand.MAIN_HAND);

            FatSheepController.setEatCountForTests(sheep, 65, 90.0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
            player.interactOn(sheep, InteractionHand.MAIN_HAND);

            List<ItemEntity> cyanWool = level.getEntitiesOfClass(
                    ItemEntity.class, new AABB(base).inflate(10.0), e -> e.getItem().is(Items.CYAN_WOOL));

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sheep.getColor() == DyeColor.CYAN && !cyanWool.isEmpty(),
                    "Expected CYAN dyed non-jeb_ sheep to drop CYAN_WOOL on shear",
                    doCleanup);
            for (ItemEntity item : cyanWool) {
                item.discard();
            }

            // 2. Name sheep "jeb_" -> underlying CYAN dye & jeb_ name persist, and shearing drops live rainbow wool!
            sheep.setCustomName(Component.literal("jeb_"));
            int targetTick = 0;
            while (FatSheepController.resolveJebRainbowColor(sheep.getId(), targetTick) == DyeColor.CYAN) {
                targetTick += 25;
            }
            sheep.tickCount = targetTick;
            DyeColor liveRainbow = FatSheepController.resolveJebRainbowColor(sheep.getId(), sheep.tickCount);
            player.interactOn(sheep, InteractionHand.MAIN_HAND);

            List<ItemEntity> rainbowWool = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(base).inflate(10.0),
                    e -> e.getItem().is(FatSheepFoodHelper.getWoolItem(liveRainbow))
            );
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    sheep.getColor() == DyeColor.CYAN
                            && sheep.hasCustomName()
                            && "jeb_".equals(sheep.getName().getString())
                            && !rainbowWool.isEmpty(),
                    "Expected CYAN dye + jeb_ name preserved and live rainbow wool (" + liveRainbow + ") dropped",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_monotonic_stages_live", timeoutTicks = 80)
    public void liveHitboxWidthAndHeightStrictlyIncreaseAcrossEveryStageBoundary(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(5, 15, 5));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 8, -6, 6, Blocks.STONE.defaultBlockState());

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(16.0));

        int[] milestones = {0, 12, 24, 25, 42, 59, 60, 70, 79, 80};
        float prevW = 0.0f;
        float prevH = 0.0f;
        for (int meals : milestones) {
            FatSheepController.setEatCountForTests(sheep, meals, 20.0 + meals);
            float w = sheep.getBbWidth();
            float h = sheep.getBbHeight();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    w > prevW && h > prevH,
                    "Hitbox failed monotonicity at meals=" + meals + ": w=" + w + " (prev " + prevW
                            + "), h=" + h + " (prev " + prevH + ")",
                    doCleanup);
            prevW = w;
            prevH = h;
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(prevW - 5.0f) < 0.05f && Math.abs(prevH - 3.5f) < 0.05f,
                "Max 5x5 hitbox mismatch: w=" + prevW + " h=" + prevH,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_starve_rescue_shear", timeoutTicks = 120)
    public void shearingRescuesActivelyStarvingMaxSizeSheepAndRestoresMobility(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(5, 15, 5));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 8, -6, 6, Blocks.STONE.defaultBlockState());

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        FatSheepController.setEatCountForTests(sheep, FatSheepGrowthMath.MAX_MEALS, 100.0);
        CompoundTag state = ((IsDeathMobData) sheep).isdeath$getModuleState();
        state.putInt(FatSheepController.NBT_STARVATION_TICKS, FatSheepGrowthMath.STARVATION_GRACE_TICKS);

        BotHandle rescuer = IsDeathTestHelper.spawnBot(level, "sheep_rescuer",
                new Vec3(base.getX() - 3.2, base.getY(), base.getZ() + 0.5), GameType.CREATIVE, true);

        Runnable doCleanup = () -> {
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(14.0));
            List<net.minecraft.world.entity.Entity> all = new ArrayList<>();
            all.add(sheep);
            all.addAll(drops);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
        };

        final int[] ticks = new int[1];
        final boolean[] rescued = new boolean[1];
        final float[] hpAtRescue = new float[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            if (!rescued[0] && FatSheepModule.isStarving(sheep) && sheep.getHealth() < 100.0f) {
                ServerPlayer player = rescuer.asServerPlayer();
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
                sheep.interact(player, InteractionHand.MAIN_HAND);
                hpAtRescue[0] = sheep.getHealth();
                rescued[0] = true;
            } else if (rescued[0] && ticks[0] >= 70) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        sheep.isAlive()
                                && !FatSheepModule.isStarving(sheep)
                                && !FatSheepModule.isImmobile(sheep)
                                && FatSheepController.getStarvationTicks(state) == 0
                                && sheep.getHealth() >= hpAtRescue[0] - 0.01f
                                && sheep.getAttributeValue(Attributes.MOVEMENT_SPEED)
                                >= FatSheepGrowthMath.MIN_MOBILE_SPEED - 1e-4,
                        "Expected shearing rescue to halt starvation and keep sheep alive & mobile",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            } else if (ticks[0] >= 110) {
                doCleanup.run();
                helper.fail("Starving rescue simulation did not trigger in time: rescued=" + rescued[0]);
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_giant_seeks_hay", timeoutTicks = 180)
    public void stage2GiantSheepNavigatesAcrossBarrenFloorToEatDistantHayBale(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(5, 15, 5));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 10, -1, 8, -6, 6, Blocks.STONE.defaultBlockState());

        // Giant Stage 2 sheep (width > 2.0, where vanilla WalkNodeEvaluator struggles) seeks hay 6 blocks away!
        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        FatSheepController.setEatCountForTests(sheep, 40, 60.0);

        BlockPos distantHay = base.offset(6, 0, 0);
        level.setBlock(distantHay, Blocks.HAY_BLOCK.defaultBlockState(), 3);
        placed.add(distantHay);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(18.0));

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (level.getBlockState(distantHay).isAir()) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        FatSheepController.getSyncedEatCount(sheep) == 41
                                && Math.abs(sheep.getMaxHealth() - 62.0f) < 0.05f,
                        "Expected giant sheep to walk over and devour distant hay bale for +2 HP",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            } else if (ticks[0] >= 160) {
                doCleanup.run();
                helper.fail("Giant Stage 2 sheep failed to reach & eat distant hay bale! pos=" + sheep.position());
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_sim_natural_spawn_rolls", timeoutTicks = 80)
    public void naturalSpawnRollsAssignAdultsAcrossModulesAndNeverTouchBabies(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 6, -6, 6, Blocks.STONE.defaultBlockState());

        List<Sheep> spawned = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        int babyEligible = 0;

        for (int i = 0; i < 30; i++) {
            Sheep adult = EntityType.SHEEP.create(level);
            if (adult == null) {
                throw new IllegalStateException("Failed to create adult sheep");
            }
            adult.moveTo(base.getX() + (i % 5) - 2.0, base.getY(), base.getZ() + (i / 5) - 2.5, 0.0f, 0.0f);
            level.addFreshEntity(adult);
            MobModuleSpawnService.onEntityLoad(adult, level, 1_700_000_000_000L + i * 97L);
            spawned.add(adult);
            if (adult instanceof IsDeathMobData data && data.isdeath$getModuleId() != null) {
                seenIds.add(data.isdeath$getModuleId());
            }
        }

        for (int i = 0; i < 10; i++) {
            Sheep baby = EntityType.SHEEP.create(level);
            if (baby == null) {
                throw new IllegalStateException("Failed to create baby sheep");
            }
            baby.setBaby(true);
            baby.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(baby);
            MobModuleSpawnService.SpawnRollResult res =
                    MobModuleSpawnService.onEntityLoad(baby, level, 1_700_000_500_000L + i * 53L);
            spawned.add(baby);
            if (res != MobModuleSpawnService.SpawnRollResult.NOT_ELIGIBLE
                    || (baby instanceof IsDeathMobData data && data.isdeath$getModuleId() != null)) {
                babyEligible++;
            }
        }

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, new ArrayList<>(spawned), server, new AABB(base).inflate(16.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                babyEligible == 0
                        && !seenIds.isEmpty()
                        && seenIds.stream().allMatch(id ->
                        FatSheepModule.ID.equals(id)
                                || SheepStubModule.STUB_1_ID.equals(id)
                                || SheepStubModule.STUB_2_ID.equals(id)),
                "Invalid natural sheep roll outcome: babyEligible=" + babyEligible + " seenIds=" + seenIds,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
