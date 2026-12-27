package io.github.volodimirroskosnij.isdeath.module.sheep;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepFoodHelper;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.random.ModuleGridRandomizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive physics, diet/shearing Markov walk, block/item food registry audit,
 * shear-shattering Monte Carlo distribution, stage-continuity, and 16x16 grid randomizer tests
 * for Fat Sheep ("Жирич") and adult Sheep stubs.
 */
class FatSheepPhysicsAndExhaustiveMatrixTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> exhaustiveTurfLeavesCropsAndNonFoodBlockMatrix() {
        List<DynamicTest> tests = new ArrayList<>();

        List<Block> turfBlocks = List.of(
                Blocks.GRASS_BLOCK, Blocks.FARMLAND, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.DIRT_PATH
        );
        for (Block b : turfBlocks) {
            tests.add(DynamicTest.dynamicTest("turf_" + b.getDescriptionId(), () -> {
                FatSheepFoodHelper.BlockFoodKind kind = FatSheepFoodHelper.classifyBlock(b.defaultBlockState());
                assertEquals(FatSheepFoodHelper.BlockFoodKind.TURF_TO_DIRT, kind);
                assertEquals(FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN, kind.getHealthGain(), 1e-6);
            }));
        }

        List<Block> leafBlocks = List.of(
                Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.BIRCH_LEAVES, Blocks.JUNGLE_LEAVES,
                Blocks.ACACIA_LEAVES, Blocks.DARK_OAK_LEAVES, Blocks.MANGROVE_LEAVES,
                Blocks.CHERRY_LEAVES, Blocks.AZALEA_LEAVES, Blocks.FLOWERING_AZALEA_LEAVES
        );
        for (Block b : leafBlocks) {
            tests.add(DynamicTest.dynamicTest("leaves_" + b.getDescriptionId(), () -> {
                FatSheepFoodHelper.BlockFoodKind kind = FatSheepFoodHelper.classifyBlock(b.defaultBlockState());
                assertEquals(FatSheepFoodHelper.BlockFoodKind.LEAVES, kind);
                assertEquals(FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN, kind.getHealthGain(), 1e-6);
            }));
        }

        List<Block> foliageAndCrops = List.of(
                Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS,
                Blocks.MELON, Blocks.PUMPKIN, Blocks.CARVED_PUMPKIN, Blocks.MELON_STEM, Blocks.PUMPKIN_STEM,
                Blocks.SWEET_BERRY_BUSH, Blocks.SUGAR_CANE, Blocks.BAMBOO,
                Blocks.GRASS, Blocks.FERN, Blocks.TALL_GRASS, Blocks.LARGE_FERN,
                Blocks.DANDELION, Blocks.POPPY, Blocks.BLUE_ORCHID, Blocks.ALLIUM, Blocks.AZURE_BLUET,
                Blocks.RED_TULIP, Blocks.OXEYE_DAISY, Blocks.CORNFLOWER, Blocks.LILY_OF_THE_VALLEY,
                Blocks.SUNFLOWER, Blocks.LILAC, Blocks.ROSE_BUSH, Blocks.PEONY,
                Blocks.MOSS_BLOCK, Blocks.MOSS_CARPET, Blocks.PINK_PETALS,
                Blocks.AZALEA, Blocks.FLOWERING_AZALEA, Blocks.VINE, Blocks.GLOW_LICHEN,
                Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT, Blocks.CAKE, Blocks.NETHER_WART, Blocks.DEAD_BUSH
        );
        for (Block b : foliageAndCrops) {
            tests.add(DynamicTest.dynamicTest("crop_or_plant_" + b.getDescriptionId(), () -> {
                FatSheepFoodHelper.BlockFoodKind kind = FatSheepFoodHelper.classifyBlock(b.defaultBlockState());
                assertEquals(FatSheepFoodHelper.BlockFoodKind.FOLIAGE_OR_CROP, kind);
                assertEquals(FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN, kind.getHealthGain(), 1e-6);
            }));
        }

        List<Block> nonEdibleBlocks = List.of(
                Blocks.AIR, Blocks.CAVE_AIR, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT,
                Blocks.MUD, Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.CLAY,
                Blocks.STONE, Blocks.DEEPSLATE, Blocks.COBBLESTONE, Blocks.GRANITE, Blocks.ANDESITE,
                Blocks.BEDROCK, Blocks.OBSIDIAN, Blocks.WATER, Blocks.LAVA, Blocks.CACTUS,
                Blocks.OAK_LOG, Blocks.OAK_PLANKS, Blocks.OAK_FENCE, Blocks.CHEST, Blocks.CRAFTING_TABLE,
                Blocks.FURNACE, Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.DIAMOND_ORE, Blocks.GLASS,
                Blocks.WHITE_WOOL, Blocks.TORCH, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE
        );
        for (Block b : nonEdibleBlocks) {
            tests.add(DynamicTest.dynamicTest("non_edible_" + b.getDescriptionId(), () -> {
                assertEquals(FatSheepFoodHelper.BlockFoodKind.NONE,
                        FatSheepFoodHelper.classifyBlock(b.defaultBlockState()));
            }));
        }

        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> exhaustiveEdibleAndNonEdibleItemMatrix() {
        List<DynamicTest> tests = new ArrayList<>();

        tests.add(DynamicTest.dynamicTest("item_hay_block_full_heart", () -> {
            ItemStack hay = new ItemStack(Items.HAY_BLOCK);
            assertTrue(FatSheepFoodHelper.isEdibleItem(hay));
            assertEquals(FatSheepGrowthMath.HAY_MEAL_HEALTH_GAIN, FatSheepFoodHelper.getItemHealthGain(hay), 1e-6);
        }));

        List<Item> regularEdibles = List.of(
                Items.WHEAT, Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS,
                Items.TORCHFLOWER_SEEDS, Items.PITCHER_POD, Items.SUGAR_CANE, Items.KELP, Items.BAMBOO,
                Items.CAKE, Items.MELON, Items.PUMPKIN, Items.CARVED_PUMPKIN, Items.COCOA_BEANS,
                Items.BROWN_MUSHROOM, Items.RED_MUSHROOM, Items.GRASS, Items.TALL_GRASS, Items.FERN,
                Items.LARGE_FERN, Items.MOSS_BLOCK, Items.MOSS_CARPET, Items.AZALEA, Items.FLOWERING_AZALEA,
                Items.APPLE, Items.GOLDEN_APPLE, Items.BREAD, Items.CARROT, Items.GOLDEN_CARROT,
                Items.POTATO, Items.BAKED_POTATO, Items.BEETROOT, Items.MELON_SLICE, Items.SWEET_BERRIES,
                Items.GLOW_BERRIES, Items.COOKIE, Items.PUMPKIN_PIE, Items.COOKED_BEEF, Items.COOKED_MUTTON,
                Items.DRIED_KELP, Items.HONEY_BOTTLE, Items.ROTTEN_FLESH
        );
        for (Item item : regularEdibles) {
            tests.add(DynamicTest.dynamicTest("edible_item_" + item.getDescriptionId(), () -> {
                ItemStack stack = new ItemStack(item);
                assertTrue(FatSheepFoodHelper.isEdibleItem(stack));
                assertEquals(FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN,
                        FatSheepFoodHelper.getItemHealthGain(stack), 1e-6);
            }));
        }

        List<Item> nonEdibles = List.of(
                Items.AIR, Items.SHEARS, Items.FLINT_AND_STEEL, Items.DIAMOND_SWORD, Items.IRON_PICKAXE,
                Items.DIRT, Items.STONE, Items.COBBLESTONE, Items.OAK_LOG, Items.WHITE_WOOL, Items.PINK_WOOL,
                Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND, Items.BONE, Items.STICK, Items.BUCKET,
                Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.LEAD, Items.NAME_TAG, Items.SADDLE, Items.WHITE_DYE
        );
        for (Item item : nonEdibles) {
            tests.add(DynamicTest.dynamicTest("non_edible_item_" + item.getDescriptionId(), () -> {
                ItemStack stack = new ItemStack(item);
                assertFalse(FatSheepFoodHelper.isEdibleItem(stack));
                assertEquals(0.0, FatSheepFoodHelper.getItemHealthGain(stack), 1e-6);
            }));
        }

        return tests.stream();
    }

    @Test
    void thousandStepRandomEatAndShearMarkovWalkPreservesAllGrowthHealthSpeedAndKbInvariants() {
        Random rng = new Random(20261227L);
        int eatCount = 0;
        double maxHp = FatSheepGrowthMath.BASE_MAX_HEALTH;

        for (int step = 0; step < 1000; step++) {
            boolean doEat = eatCount == 0 || (eatCount < FatSheepGrowthMath.MAX_MEALS && rng.nextDouble() < 0.56);
            if (doEat) {
                double gain = rng.nextDouble() < 0.25
                        ? FatSheepGrowthMath.HAY_MEAL_HEALTH_GAIN
                        : FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN;
                if (eatCount < FatSheepGrowthMath.MAX_MEALS) {
                    eatCount++;
                    maxHp += gain;
                }
            } else if (eatCount > 0) {
                maxHp = FatSheepGrowthMath.computeMaxHealthAfterShear(eatCount, maxHp);
                eatCount--;
            }

            assertTrue(eatCount >= 0 && eatCount <= FatSheepGrowthMath.MAX_MEALS);
            assertTrue(maxHp >= FatSheepGrowthMath.BASE_MAX_HEALTH - 1e-6);
            assertTrue(maxHp <= FatSheepGrowthMath.BASE_MAX_HEALTH
                    + FatSheepGrowthMath.MAX_MEALS * FatSheepGrowthMath.HAY_MEAL_HEALTH_GAIN + 1e-6);

            float w = FatSheepGrowthMath.computeHitboxWidth(eatCount);
            float h = FatSheepGrowthMath.computeHitboxHeight(eatCount);
            double spd = FatSheepGrowthMath.computeMovementSpeed(eatCount);
            double kb = FatSheepGrowthMath.computeKnockbackResistance(eatCount);
            assertTrue(w >= 0.9f && w <= 5.0f);
            assertTrue(h >= 1.3f && h <= 3.5f);
            assertEquals(eatCount == FatSheepGrowthMath.MAX_MEALS, spd == 0.0);
            assertEquals(eatCount == FatSheepGrowthMath.MAX_MEALS, kb == 1.0);
            assertEquals(eatCount == 0, kb == 0.0);
        }

        // Now shear all the way down to 0 and verify exact landing on 20.0 HP (10 hearts)
        while (eatCount > 0) {
            maxHp = FatSheepGrowthMath.computeMaxHealthAfterShear(eatCount, maxHp);
            eatCount--;
        }
        assertEquals(FatSheepGrowthMath.BASE_MAX_HEALTH, maxHp, 1e-6);
    }

    @Test
    void stageBoundaryTransitionsHaveZeroWidthOrHeightDropAndSmoothMorphScaling() {
        // Stage 1 -> Stage 2 boundary (24 -> 25)
        assertEquals(1, FatSheepGrowthMath.resolveStage(24));
        assertEquals(2, FatSheepGrowthMath.resolveStage(25));
        assertTrue(FatSheepGrowthMath.computeHitboxWidth(25) > FatSheepGrowthMath.computeHitboxWidth(24));
        assertTrue(FatSheepGrowthMath.computeHitboxHeight(25) > FatSheepGrowthMath.computeHitboxHeight(24));
        assertTrue(FatSheepGrowthMath.computeHitboxWidth(25) - FatSheepGrowthMath.computeHitboxWidth(24) < 0.15f);
        assertTrue(FatSheepGrowthMath.computeHitboxHeight(25) - FatSheepGrowthMath.computeHitboxHeight(24) < 0.15f);

        // Stage 2 -> Stage 3 boundary (59 -> 60)
        assertEquals(2, FatSheepGrowthMath.resolveStage(59));
        assertEquals(3, FatSheepGrowthMath.resolveStage(60));
        assertTrue(FatSheepGrowthMath.computeHitboxWidth(60) > FatSheepGrowthMath.computeHitboxWidth(59));
        assertTrue(FatSheepGrowthMath.computeHitboxHeight(60) > FatSheepGrowthMath.computeHitboxHeight(59));
        assertTrue(FatSheepGrowthMath.computeHitboxWidth(60) - FatSheepGrowthMath.computeHitboxWidth(59) < 0.15f);
        assertTrue(FatSheepGrowthMath.computeHitboxHeight(60) - FatSheepGrowthMath.computeHitboxHeight(59) < 0.15f);

        // Real quadratic speed ratio (s^2 / 0.23^2) smoothly decreases linearly from 100% to ~19% at 79, then 0 at 80
        double prevRealSpeed = Double.MAX_VALUE;
        for (int i = 0; i <= FatSheepGrowthMath.MAX_MEALS; i++) {
            double s = FatSheepGrowthMath.computeMovementSpeed(i);
            double realAccel = s * s;
            assertTrue(realAccel < prevRealSpeed, "Real ground acceleration must strictly decrease at eatCount=" + i);
            prevRealSpeed = realAccel;
        }
        assertEquals(0.0, prevRealSpeed, 1e-9);
    }

    @Test
    void shearBreakProbabilityMonteCarloMatchesEscalating5To60PercentCurve() {
        Random rng = new Random(99887766L);
        int[] checkpoints = {0, 20, 40, 60, 80};
        double prevRate = -1.0;

        for (int eatCount : checkpoints) {
            float expected = FatSheepGrowthMath.computeShearBreakChance(eatCount);
            int trials = 10_000;
            int breaks = 0;
            for (int t = 0; t < trials; t++) {
                if (rng.nextFloat() < expected) {
                    breaks++;
                }
            }
            double empirical = breaks / (double) trials;
            assertTrue(Math.abs(empirical - expected) < 0.02,
                    "Monte Carlo shear break rate mismatch at eatCount=" + eatCount
                            + ": expected=" + expected + " empirical=" + empirical);
            assertTrue(empirical > prevRate, "Break rate must increase with size");
            prevRate = empirical;
        }
    }

    @Test
    void starvationDamageKillsMaxSizeSheepWithin20SecondsOfActiveStarvationAcrossAllDiets() {
        double[] maxHps = {20.0, 60.0, 100.0, 140.0, 180.0, 240.0};
        for (double hp : maxHps) {
            float dps = FatSheepGrowthMath.computeStarvationDamage(hp);
            assertTrue(dps >= FatSheepGrowthMath.MIN_STARVATION_DAMAGE);
            double secondsToDie = hp / dps;
            assertTrue(secondsToDie <= 20.0,
                    "Starvation at maxHp=" + hp + " took too long: " + secondsToDie + "s");
        }
    }

    @Test
    void sheep16x16RandomizerBalancesFatSheepAndBothStubsFairlyOverTenThousandRolls() {
        List<MobModule> sheepModules = List.of(
                new FatSheepModule(),
                new SheepStubModule(SheepStubModule.STUB_1_ID),
                new SheepStubModule(SheepStubModule.STUB_2_ID)
        );
        Map<String, Integer> wins = new HashMap<>();
        int ties = 0;
        for (int i = 0; i < 10_000; i++) {
            ModuleGridRandomizer.RollDetails<MobModule> details = ModuleGridRandomizer.drawAndSelectDetailed(
                    1_700_000_000_000L + i * 37L,
                    new UUID(i * 131L + 7L, i * 977L + 19L),
                    (i % 200) - 100.0,
                    64.0,
                    (i / 200) - 25.0,
                    sheepModules
            );
            var outcome = details.outcome();
            if (outcome.luckyTieFailure()) {
                ties++;
            } else {
                assertNotNull(outcome.winner());
                wins.merge(outcome.winner().getId(), 1, Integer::sum);
            }
        }
        assertTrue(ties < 500, "Too many tie failures: " + ties);
        for (MobModule module : sheepModules) {
            int count = wins.getOrDefault(module.getId(), 0);
            assertTrue(count > 2600 && count < 4100,
                    "Unbalanced 16x16 roll share for " + module.getId() + ": " + count);
        }

        // Verify null dye fallback
        assertEquals(Items.WHITE_WOOL, FatSheepFoodHelper.getWoolItem(null));
        assertEquals(Items.BLACK_WOOL, FatSheepFoodHelper.getWoolItem(DyeColor.BLACK));
        assertEquals(Items.PINK_WOOL, FatSheepFoodHelper.getWoolItem(DyeColor.PINK));
    }
}
