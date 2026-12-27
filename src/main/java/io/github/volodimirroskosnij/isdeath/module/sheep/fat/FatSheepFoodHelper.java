package io.github.volodimirroskosnij.isdeath.module.sheep.fat;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.AzaleaBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.CaveVinesPlantBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.MelonBlock;
import net.minecraft.world.level.block.MossBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
import net.minecraft.world.level.block.PumpkinBlock;
import net.minecraft.world.level.block.SeagrassBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Classifies edible blocks (grassy dirt, farmland, crops, leaves, hay bales, plants) and edible items
 * for the Fat Sheep ("Жирич"), plus wool-by-color mapping for shearing drops.
 */
public final class FatSheepFoodHelper {

    public enum BlockFoodKind {
        NONE(0, 0.0),
        TURF_TO_DIRT(1, FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN),
        LEAVES(2, FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN),
        FOLIAGE_OR_CROP(3, FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN),
        HAY_BALE(4, FatSheepGrowthMath.HAY_MEAL_HEALTH_GAIN);

        private final int priority;
        private final double healthGain;

        BlockFoodKind(int priority, double healthGain) {
            this.priority = priority;
            this.healthGain = healthGain;
        }

        public int getPriority() {
            return this.priority;
        }

        public double getHealthGain() {
            return this.healthGain;
        }
    }

    private FatSheepFoodHelper() {
    }

    /**
     * Classifies a world block for consumption.
     * Notice that plain {@link Blocks#DIRT} returns {@link BlockFoodKind#NONE}: only grassy / tilled /
     * mossy turf blocks are grazed down into plain {@link Blocks#DIRT}, leaving the dirt base intact.
     */
    public static BlockFoodKind classifyBlock(BlockState state) {
        if (state == null || state.isAir()) {
            return BlockFoodKind.NONE;
        }
        Block block = state.getBlock();
        // Fast-reject the most abundant non-edible world blocks before running tag lookups
        if (block == Blocks.DIRT
                || block == Blocks.STONE
                || block == Blocks.DEEPSLATE
                || block == Blocks.WATER
                || block == Blocks.LAVA
                || block == Blocks.SAND
                || block == Blocks.GRAVEL
                || block == Blocks.COARSE_DIRT
                || block == Blocks.COBBLESTONE
                || block == Blocks.BEDROCK) {
            return BlockFoodKind.NONE;
        }
        if (block == Blocks.HAY_BLOCK) {
            return BlockFoodKind.HAY_BALE;
        }
        if (block == Blocks.GRASS_BLOCK
                || block == Blocks.FARMLAND
                || block == Blocks.PODZOL
                || block == Blocks.MYCELIUM
                || block == Blocks.DIRT_PATH) {
            return BlockFoodKind.TURF_TO_DIRT;
        }
        if (isLeafBlock(state)) {
            return BlockFoodKind.LEAVES;
        }
        if (block instanceof CropBlock
                || block instanceof StemBlock
                || block instanceof AttachedStemBlock
                || block instanceof MelonBlock
                || block instanceof PumpkinBlock
                || block instanceof CarvedPumpkinBlock
                || block instanceof SweetBerryBushBlock
                || block instanceof SugarCaneBlock
                || block instanceof BambooStalkBlock
                || block instanceof TallGrassBlock
                || block instanceof DoublePlantBlock
                || block instanceof FlowerBlock
                || block instanceof CakeBlock
                || block instanceof MossBlock
                || block instanceof PinkPetalsBlock
                || block instanceof AzaleaBlock
                || block instanceof VineBlock
                || block instanceof GlowLichenBlock
                || block instanceof CaveVinesBlock
                || block instanceof CaveVinesPlantBlock
                || block instanceof NetherWartBlock
                || block instanceof SeagrassBlock
                || block instanceof TallSeagrassBlock
                || block == Blocks.MOSS_CARPET
                || block == Blocks.DEAD_BUSH) {
            return BlockFoodKind.FOLIAGE_OR_CROP;
        }
        return BlockFoodKind.NONE;
    }

    public static int getEffectiveBlockPriority(BlockState state, BlockFoodKind kind) {
        if (kind == BlockFoodKind.NONE) {
            return 0;
        }
        return state != null && state.is(Blocks.FARMLAND) ? 2 : kind.getPriority();
    }

    public static boolean isEdibleBlock(BlockState state) {
        return classifyBlock(state) != BlockFoodKind.NONE;
    }

    public static boolean isBlockPriorityAtLeast(BlockState state, int minPriority) {
        BlockFoodKind kind = classifyBlock(state);
        return getEffectiveBlockPriority(state, kind) >= minPriority;
    }

    private static boolean isLeafBlock(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof net.minecraft.world.level.block.LeavesBlock) {
            return true;
        }
        try {
            return state.is(BlockTags.LEAVES);
        } catch (IllegalStateException ignored) {
            // Tags are unbound in plain JUnit without a loaded world registry
            return false;
        }
    }

    public static boolean isEdibleItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item == Items.HAY_BLOCK
                || item == Items.WHEAT
                || item == Items.WHEAT_SEEDS
                || item == Items.BEETROOT_SEEDS
                || item == Items.MELON_SEEDS
                || item == Items.PUMPKIN_SEEDS
                || item == Items.TORCHFLOWER_SEEDS
                || item == Items.PITCHER_POD
                || item == Items.SUGAR_CANE
                || item == Items.KELP
                || item == Items.BAMBOO
                || item == Items.CAKE
                || item == Items.MELON
                || item == Items.PUMPKIN
                || item == Items.CARVED_PUMPKIN
                || item == Items.COCOA_BEANS
                || item == Items.BROWN_MUSHROOM
                || item == Items.RED_MUSHROOM
                || item == Items.GRASS
                || item == Items.TALL_GRASS
                || item == Items.FERN
                || item == Items.LARGE_FERN
                || item == Items.MOSS_BLOCK
                || item == Items.MOSS_CARPET
                || item == Items.AZALEA
                || item == Items.FLOWERING_AZALEA) {
            return true;
        }
        if (stack.isEdible()) {
            return true;
        }
        try {
            return stack.is(ItemTags.FLOWERS) || stack.is(ItemTags.LEAVES);
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public static double getItemHealthGain(ItemStack stack) {
        if (!isEdibleItem(stack)) {
            return 0.0;
        }
        if (stack.is(Items.HAY_BLOCK)) {
            return FatSheepGrowthMath.HAY_MEAL_HEALTH_GAIN;
        }
        return FatSheepGrowthMath.REGULAR_MEAL_HEALTH_GAIN;
    }

    public static Item getWoolItem(DyeColor color) {
        if (color == null) {
            return Items.WHITE_WOOL;
        }
        return switch (color) {
            case WHITE -> Items.WHITE_WOOL;
            case ORANGE -> Items.ORANGE_WOOL;
            case MAGENTA -> Items.MAGENTA_WOOL;
            case LIGHT_BLUE -> Items.LIGHT_BLUE_WOOL;
            case YELLOW -> Items.YELLOW_WOOL;
            case LIME -> Items.LIME_WOOL;
            case PINK -> Items.PINK_WOOL;
            case GRAY -> Items.GRAY_WOOL;
            case LIGHT_GRAY -> Items.LIGHT_GRAY_WOOL;
            case CYAN -> Items.CYAN_WOOL;
            case PURPLE -> Items.PURPLE_WOOL;
            case BLUE -> Items.BLUE_WOOL;
            case BROWN -> Items.BROWN_WOOL;
            case GREEN -> Items.GREEN_WOOL;
            case RED -> Items.RED_WOOL;
            case BLACK -> Items.BLACK_WOOL;
        };
    }
}
