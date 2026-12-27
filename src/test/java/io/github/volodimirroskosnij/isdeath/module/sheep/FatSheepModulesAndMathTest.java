package io.github.volodimirroskosnij.isdeath.module.sheep;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepFoodHelper;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive unit tests covering Fat Sheep ("Жирич") growth curves across all 81 meals (0..80),
 * 3-stage geometry transitions, hitbox &amp; speed invariants, shearing HP/break-chance math,
 * block/item food classification, and module eligibility contracts.
 */
class FatSheepModulesAndMathTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    List<DynamicTest> all81GrowthStepsObeyStrictMonotonicityAndBounds() {
        List<DynamicTest> tests = new ArrayList<>();
        for (int meals = 0; meals <= FatSheepGrowthMath.MAX_MEALS; meals++) {
            final int eatCount = meals;
            tests.add(DynamicTest.dynamicTest("eatCount=" + eatCount, () -> {
                int stage = FatSheepGrowthMath.resolveStage(eatCount);
                if (eatCount < FatSheepGrowthMath.STAGE_2_THRESHOLD) {
                    assertEquals(1, stage);
                } else if (eatCount < FatSheepGrowthMath.STAGE_3_THRESHOLD) {
                    assertEquals(2, stage);
                } else {
                    assertEquals(3, stage);
                }

                float width = FatSheepGrowthMath.computeHitboxWidth(eatCount);
                float height = FatSheepGrowthMath.computeHitboxHeight(eatCount);
                float renderScale = FatSheepGrowthMath.computeRenderScale(eatCount);
                double speed = FatSheepGrowthMath.computeMovementSpeed(eatCount);
                double kbRes = FatSheepGrowthMath.computeKnockbackResistance(eatCount);
                float breakChance = FatSheepGrowthMath.computeShearBreakChance(eatCount);
                double reach = FatSheepGrowthMath.computeEatReachBlocks(eatCount);
                float morphSx = FatSheepGrowthMath.computeWoolCoatMorphScaleX(eatCount);
                float morphSy = FatSheepGrowthMath.computeWoolCoatMorphScaleY(eatCount);
                float morphSz = FatSheepGrowthMath.computeWoolCoatMorphScaleZ(eatCount);
                float sagY = FatSheepGrowthMath.computeWoolCoatSagOffsetY(eatCount);

                assertTrue(width >= FatSheepGrowthMath.VANILLA_SHEEP_WIDTH - 1e-5f
                        && width <= FatSheepGrowthMath.MAX_HITBOX_WIDTH + 1e-5f,
                        "Hitbox width out of [0.9, 5.0]: " + width);
                assertTrue(height >= FatSheepGrowthMath.VANILLA_SHEEP_HEIGHT - 1e-5f
                        && height <= FatSheepGrowthMath.MAX_HITBOX_HEIGHT + 1e-5f,
                        "Hitbox height out of [1.3, 3.5]: " + height);
                assertTrue(renderScale >= 1.0f - 1e-5f && renderScale <= 2.1f, "Render scale invalid: " + renderScale);
                assertTrue(morphSx >= 1.0f && morphSx <= 2.0f);
                assertTrue(morphSy >= 1.0f && morphSy <= 2.0f);
                assertTrue(morphSz >= 1.0f && morphSz <= 2.0f);
                assertTrue(sagY <= 0.0f && sagY >= -5.0f);
                assertTrue(kbRes >= 0.0 && kbRes <= 1.0);
                assertTrue(breakChance >= FatSheepGrowthMath.MIN_SHEAR_BREAK_CHANCE - 1e-5f
                        && breakChance <= FatSheepGrowthMath.MAX_SHEAR_BREAK_CHANCE + 1e-5f);
                assertTrue(reach > width * 0.5 + 1.0,
                        "Eat reach must always extend cleanly beyond the wool wall: reach=" + reach + " halfW=" + (width * 0.5));

                if (eatCount == 0) {
                    assertEquals(0.0, kbRes, 1e-9);
                }
                if (eatCount == FatSheepGrowthMath.MAX_MEALS) {
                    assertTrue(FatSheepGrowthMath.isImmobile(eatCount));
                    assertEquals(0.0, speed, 1e-9);
                    assertEquals(1.0, kbRes, 1e-9);
                    assertEquals(FatSheepGrowthMath.MAX_HITBOX_WIDTH, width, 1e-5f);
                    assertEquals(FatSheepGrowthMath.MAX_HITBOX_HEIGHT, height, 1e-5f);
                    assertEquals(FatSheepGrowthMath.MAX_SHEAR_BREAK_CHANCE, breakChance, 1e-5f);
                } else {
                    assertFalse(FatSheepGrowthMath.isImmobile(eatCount));
                    assertTrue(speed >= FatSheepGrowthMath.MIN_MOBILE_SPEED - 1e-9,
                            "Mobile speed must stay >= MIN_MOBILE_SPEED so shearing restores movement immediately: " + speed);
                    assertTrue(kbRes < 1.0, "Full KB immunity only at max size");
                }

                if (eatCount > 0) {
                    assertTrue(width > FatSheepGrowthMath.computeHitboxWidth(eatCount - 1),
                            "Hitbox width must strictly increase on every meal");
                    assertTrue(height > FatSheepGrowthMath.computeHitboxHeight(eatCount - 1),
                            "Hitbox height must strictly increase across all meals and stage transitions");
                    assertTrue(speed < FatSheepGrowthMath.computeMovementSpeed(eatCount - 1),
                            "Speed must strictly decrease on every meal");
                    assertTrue(kbRes > FatSheepGrowthMath.computeKnockbackResistance(eatCount - 1),
                            "Knockback resistance must strictly increase on every meal");
                    assertTrue(breakChance > FatSheepGrowthMath.computeShearBreakChance(eatCount - 1),
                            "Shear break chance must strictly increase on every meal");
                }
            }));
        }
        return tests;
    }

    @Test
    void shearingReversesBonusMaxHealthBackToExact10HeartsForRegularHayAndMixedDiets() {
        // Pure regular diet: 80 * +1.0 HP = 100.0 HP
        double regularHp = FatSheepGrowthMath.BASE_MAX_HEALTH
                + FatSheepGrowthMath.MAX_MEALS * FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN;
        for (int c = FatSheepGrowthMath.MAX_MEALS; c >= 1; c--) {
            double next = FatSheepGrowthMath.computeMaxHealthAfterShear(c, regularHp);
            assertTrue(next < regularHp, "HP must decrease when shearing at eatCount=" + c);
            assertTrue(next >= FatSheepGrowthMath.BASE_MAX_HEALTH);
            regularHp = next;
        }
        assertEquals(FatSheepGrowthMath.BASE_MAX_HEALTH, regularHp, 1e-6);

        // Pure hay diet: 80 * +2.0 HP = 180.0 HP
        double hayHp = FatSheepGrowthMath.BASE_MAX_HEALTH
                + FatSheepGrowthMath.MAX_MEALS * FatSheepGrowthMath.HAY_MEAL_HEALTH_GAIN;
        for (int c = FatSheepGrowthMath.MAX_MEALS; c >= 1; c--) {
            double next = FatSheepGrowthMath.computeMaxHealthAfterShear(c, hayHp);
            assertTrue(next < hayHp);
            hayHp = next;
        }
        assertEquals(FatSheepGrowthMath.BASE_MAX_HEALTH, hayHp, 1e-6);

        // Clamping edge cases
        assertEquals(0, FatSheepGrowthMath.clampEatCount(-10));
        assertEquals(FatSheepGrowthMath.MAX_MEALS, FatSheepGrowthMath.clampEatCount(999));
        assertEquals(FatSheepGrowthMath.BASE_MAX_HEALTH, FatSheepGrowthMath.computeMaxHealthAfterShear(0, 20.0), 1e-6);
        assertTrue(FatSheepGrowthMath.computeStarvationDamage(20.0) >= 2.0f);
        assertTrue(FatSheepGrowthMath.computeStarvationDamage(120.0) >= 6.0f);
    }

    @Test
    void foodHelperClassifiesGrassyTurfHayLeavesCropsAndItemsWhileKeepingPlainDirtIntact() {
        // Hay bale = +1 heart (2.0 HP)
        assertEquals(FatSheepFoodHelper.BlockFoodKind.HAY_BALE,
                FatSheepFoodHelper.classifyBlock(Blocks.HAY_BLOCK.defaultBlockState()));
        assertEquals(2.0, FatSheepFoodHelper.BlockFoodKind.HAY_BALE.getHealthGain(), 1e-6);

        // Grassy / tilled turf = converts to plain dirt (+0.5 heart = 1.0 HP)
        assertEquals(FatSheepFoodHelper.BlockFoodKind.TURF_TO_DIRT,
                FatSheepFoodHelper.classifyBlock(Blocks.GRASS_BLOCK.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.TURF_TO_DIRT,
                FatSheepFoodHelper.classifyBlock(Blocks.FARMLAND.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.TURF_TO_DIRT,
                FatSheepFoodHelper.classifyBlock(Blocks.PODZOL.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.TURF_TO_DIRT,
                FatSheepFoodHelper.classifyBlock(Blocks.MYCELIUM.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.TURF_TO_DIRT,
                FatSheepFoodHelper.classifyBlock(Blocks.DIRT_PATH.defaultBlockState()));

        // Plain dirt and non-food terrain MUST remain untouched!
        assertEquals(FatSheepFoodHelper.BlockFoodKind.NONE,
                FatSheepFoodHelper.classifyBlock(Blocks.DIRT.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.NONE,
                FatSheepFoodHelper.classifyBlock(Blocks.COARSE_DIRT.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.NONE,
                FatSheepFoodHelper.classifyBlock(Blocks.STONE.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.NONE,
                FatSheepFoodHelper.classifyBlock(Blocks.OAK_LOG.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.NONE,
                FatSheepFoodHelper.classifyBlock(Blocks.AIR.defaultBlockState()));

        // Leaves = eaten (+0.5 heart)
        assertEquals(FatSheepFoodHelper.BlockFoodKind.LEAVES,
                FatSheepFoodHelper.classifyBlock(Blocks.OAK_LEAVES.defaultBlockState()));
        assertEquals(FatSheepFoodHelper.BlockFoodKind.LEAVES,
                FatSheepFoodHelper.classifyBlock(Blocks.SPRUCE_LEAVES.defaultBlockState()));

        // Crops & plants = eaten (+0.5 heart)
        for (var block : List.of(
                Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS,
                Blocks.MELON, Blocks.PUMPKIN, Blocks.GRASS, Blocks.TALL_GRASS,
                Blocks.POPPY, Blocks.DANDELION, Blocks.CAKE, Blocks.SUGAR_CANE,
                Blocks.SWEET_BERRY_BUSH, Blocks.MOSS_BLOCK
        )) {
            assertEquals(FatSheepFoodHelper.BlockFoodKind.FOLIAGE_OR_CROP,
                    FatSheepFoodHelper.classifyBlock(block.defaultBlockState()),
                    "Expected edible foliage/crop for " + block);
        }

        // Item checks
        assertTrue(FatSheepFoodHelper.isEdibleItem(new ItemStack(Items.HAY_BLOCK)));
        assertEquals(2.0, FatSheepFoodHelper.getItemHealthGain(new ItemStack(Items.HAY_BLOCK)), 1e-6);
        for (Item edible : List.of(
                Items.WHEAT, Items.APPLE, Items.BREAD, Items.CARROT,
                Items.WHEAT_SEEDS, Items.GOLDEN_APPLE, Items.COOKED_BEEF, Items.CAKE
        )) {
            assertTrue(FatSheepFoodHelper.isEdibleItem(new ItemStack(edible)), "Expected edible item: " + edible);
            assertEquals(1.0, FatSheepFoodHelper.getItemHealthGain(new ItemStack(edible)), 1e-6);
        }
        for (Item nonEdible : List.of(Items.STONE, Items.SHEARS, Items.DIAMOND_SWORD, Items.DIRT, Items.WHITE_WOOL)) {
            assertFalse(FatSheepFoodHelper.isEdibleItem(new ItemStack(nonEdible)),
                    "Expected non-edible item: " + nonEdible);
            assertEquals(0.0, FatSheepFoodHelper.getItemHealthGain(new ItemStack(nonEdible)), 1e-6);
        }

        // All 16 DyeColors map to distinct wool items
        Set<Item> woolItems = new HashSet<>();
        for (DyeColor color : DyeColor.values()) {
            assertTrue(woolItems.add(FatSheepFoodHelper.getWoolItem(color)),
                    "Duplicate wool item mapping for " + color);
        }
        assertEquals(16, woolItems.size());
    }

    @Test
    void fatSheepModuleAndStubContractsMatchSpec() {
        FatSheepModule fatSheep = new FatSheepModule();
        assertEquals(FatSheepModule.ID, fatSheep.getId());
        assertEquals("module.isdeath.fat_sheep", fatSheep.getTranslationKey());
        assertTrue(fatSheep.supportsEntityType(EntityType.SHEEP));
        assertFalse(fatSheep.supportsEntityType(EntityType.COW));
        assertFalse(fatSheep.supports(null));
        assertTrue(fatSheep.shouldResetVanillaAi());
        assertFalse(fatSheep.isImmuneToKnockback(null));
        assertFalse(fatSheep.ignoresExplosionKnockback(null));

        SheepStubModule stub1 = new SheepStubModule(SheepStubModule.STUB_1_ID);
        SheepStubModule stub2 = new SheepStubModule(SheepStubModule.STUB_2_ID);
        assertTrue(stub1.supportsEntityType(EntityType.SHEEP));
        assertTrue(stub2.supportsEntityType(EntityType.SHEEP));
        assertFalse(stub1.shouldResetVanillaAi());
        assertFalse(stub2.shouldResetVanillaAi());
    }
}
