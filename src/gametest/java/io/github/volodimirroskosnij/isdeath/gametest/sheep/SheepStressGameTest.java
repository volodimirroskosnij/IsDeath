package io.github.volodimirroskosnij.isdeath.gametest.sheep;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.sheep.SheepStubModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Heavy load &amp; MSPT stress simulations for Fat Sheep ("Жирич") executed via {@code ./scripts/stress.sh}
 * when {@code -Disdeath.stress=true} is active.
 */
public final class SheepStressGameTest {

    public SheepStressGameTest() {
    }

    @GameTestGenerator
    public Collection<TestFunction> generateSheepStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "sheep_stress_20_grazing_meadow",
                        "sheepstressgametest.twenty_fat_sheeps_devouring_meadow_and_hay_buffet_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        160,
                        0L,
                        true,
                        this::run20FatSheepDevouringMeadowStress
                ),
                new TestFunction(
                        "sheep_stress_15_mixed_stages",
                        "sheepstressgametest.fifteen_mixed_stage_shearing_starving_and_wandering_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        160,
                        0L,
                        true,
                        this::run15MixedStagesStress
                ),
                new TestFunction(
                        "sheep_stress_20_nbt_reload",
                        "sheepstressgametest.twenty_fat_sheeps_all_stages_and_colors_nbt_reload_stress",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        100,
                        0L,
                        true,
                        this::run20NbtReloadAcrossAllStagesStress
                ),
                new TestFunction(
                        "sheep_stress_100_spawn_rolls",
                        "sheepstressgametest.hundred_random_sheep_spawn_rolls_adult_and_baby_isolation",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        100,
                        0L,
                        true,
                        this::run100RandomSheepSpawnRollsStress
                )
        );
    }

    private void run20FatSheepDevouringMeadowStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -11, 11, -1, 7, -11, 11, Blocks.STONE.defaultBlockState());

        // Populate 18x18 meadow with grass, farmland + wheat, hay bales, and leaves
        List<BlockPos> turfPositions = new ArrayList<>();
        for (int dx = -9; dx <= 9; dx++) {
            for (int dz = -9; dz <= 9; dz++) {
                BlockPos floorPos = base.offset(dx, -1, dz);
                if ((dx + dz) % 5 == 0) {
                    level.setBlock(floorPos, Blocks.FARMLAND.defaultBlockState(), 3);
                    BlockPos cropPos = base.offset(dx, 0, dz);
                    level.setBlock(cropPos, Blocks.WHEAT.defaultBlockState(), 3);
                    placed.add(cropPos);
                } else {
                    level.setBlock(floorPos, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                }
                turfPositions.add(floorPos);
                if (dx % 4 == 0 && dz % 4 == 0) {
                    BlockPos hayPos = base.offset(dx, 0, dz);
                    level.setBlock(hayPos, Blocks.HAY_BLOCK.defaultBlockState(), 3);
                    placed.add(hayPos);
                }
            }
        }

        List<Sheep> flock = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Sheep sheep = EntityType.SHEEP.create(level);
            if (sheep == null) {
                throw new IllegalStateException("Failed to create stress Fat Sheep");
            }
            sheep.moveTo(base.getX() + ((i % 5) - 2) * 3.0, base.getY(),
                    base.getZ() + ((i / 5) - 1.5) * 3.0, 0.0f, 0.0f);
            sheep.setColor(DyeColor.byId(i % DyeColor.values().length));
            MobModuleSpawnService.spawnWithExplicitModule(sheep, level, new FatSheepModule());
            flock.add(sheep);
        }

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, new ArrayList<>(flock), server, new AABB(base).inflate(24.0));

        long[] tickNanos = new long[100];
        final int[] sampleCount = new int[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            if (ticks[0] > 0 && sampleCount[0] < tickNanos.length) {
                tickNanos[sampleCount[0]++] = IsDeathTestHelper.latestServerTickNanos(server);
            }
            ticks[0]++;

            if (ticks[0] >= 90) {
                int totalMeals = 0;
                int intactDirtBases = 0;
                for (Sheep s : flock) {
                    totalMeals += FatSheepController.getSyncedEatCount(s);
                }
                for (BlockPos p : turfPositions) {
                    if (!level.getBlockState(p).isAir()) {
                        intactDirtBases++;
                    }
                }
                IsDeathTestHelper.StressTickMetrics metrics =
                        IsDeathTestHelper.computeTickMetrics(tickNanos, sampleCount[0]);
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        totalMeals >= 80
                                && intactDirtBases == turfPositions.size()
                                && metrics.avgMspt() < 35.0,
                        "20 Fat Sheep meadow stress failed: totalMeals=" + totalMeals
                                + " intactDirt=" + intactDirtBases + "/" + turfPositions.size()
                                + " avgMspt=" + metrics.avgMspt(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void run15MixedStagesStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -12, 12, -1, 9, -12, 12, Blocks.STONE.defaultBlockState());

        List<Sheep> sheepList = new ArrayList<>();
        int[] presetCounts = {0, 10, 24, 25, 35, 48, 59, 60, 70, 79, 80, 80, 80, 50, 20};
        for (int i = 0; i < 15; i++) {
            Sheep sheep = EntityType.SHEEP.create(level);
            if (sheep == null) {
                throw new IllegalStateException("Failed to create mixed-stage Fat Sheep");
            }
            sheep.moveTo(base.getX() + ((i % 5) - 2) * 3.5, base.getY(),
                    base.getZ() + ((i / 5) - 1) * 4.5, 0.0f, 0.0f);
            MobModuleSpawnService.spawnWithExplicitModule(sheep, level, new FatSheepModule());
            FatSheepController.setEatCountForTests(sheep, presetCounts[i], 20.0 + presetCounts[i]);
            sheepList.add(sheep);
        }

        BotHandle shearBot = IsDeathTestHelper.spawnBot(level, "sheep_stress_shear",
                new Vec3(base.getX(), base.getY(), base.getZ()), GameType.CREATIVE, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, new ArrayList<>(sheepList), server, new AABB(base).inflate(24.0));

        // Shear one of the max-size sheep (index 10) down from 80 -> 79 and keep indices 11 & 12 at 80
        ServerPlayer player = shearBot.asServerPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        sheepList.get(10).interact(player, InteractionHand.MAIN_HAND);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] >= 60) {
                boolean shearedResumed = FatSheepController.getSyncedEatCount(sheepList.get(10)) == 79
                        && !FatSheepModule.isImmobile(sheepList.get(10))
                        && sheepList.get(10).getAttributeValue(Attributes.MOVEMENT_SPEED)
                        >= FatSheepGrowthMath.MIN_MOBILE_SPEED - 1e-4;
                boolean maxStillImmobile = FatSheepModule.isImmobile(sheepList.get(11))
                        && FatSheepModule.isImmobile(sheepList.get(12))
                        && sheepList.get(11).getAttributeValue(Attributes.MOVEMENT_SPEED) == 0.0;

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        shearedResumed && maxStillImmobile,
                        "Mixed-stage stress invariant failed: shearedResumed=" + shearedResumed
                                + " maxStillImmobile=" + maxStillImmobile,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void run20NbtReloadAcrossAllStagesStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 8, -8, 8, Blocks.STONE.defaultBlockState());

        List<Entity> all = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            int meals = Math.min(FatSheepGrowthMath.MAX_MEALS, i * 4 + (i == 19 ? 4 : 0));
            double hp = FatSheepGrowthMath.BASE_MAX_HEALTH + meals * 1.5;
            DyeColor color = DyeColor.byId(i % DyeColor.values().length);

            Sheep orig = EntityType.SHEEP.create(level);
            if (orig == null) {
                throw new IllegalStateException("Failed to create orig Fat Sheep");
            }
            orig.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            orig.setColor(color);
            MobModuleSpawnService.spawnWithExplicitModule(orig, level, new FatSheepModule());
            FatSheepController.setEatCountForTests(orig, meals, hp);
            all.add(orig);

            CompoundTag tag = new CompoundTag();
            orig.saveWithoutId(tag);
            float origW = orig.getBbWidth();
            float origH = orig.getBbHeight();
            double origSpeed = orig.getAttributeValue(Attributes.MOVEMENT_SPEED);
            double origKb = orig.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            orig.discard();
            Sheep reloaded = EntityType.SHEEP.create(level);
            if (reloaded == null) {
                throw new IllegalStateException("Failed to create reloaded Fat Sheep");
            }
            reloaded.load(tag);
            level.addFreshEntity(reloaded);
            MobModuleSpawnService.onEntityLoad(reloaded, level);
            all.add(reloaded);

            boolean match = FatSheepModule.isFatSheep(reloaded)
                    && FatSheepController.getSyncedEatCount(reloaded) == meals
                    && Math.abs(reloaded.getMaxHealth() - (float) hp) < 0.05f
                    && Math.abs(reloaded.getBbWidth() - origW) < 0.05f
                    && Math.abs(reloaded.getBbHeight() - origH) < 0.05f
                    && Math.abs(reloaded.getAttributeValue(Attributes.MOVEMENT_SPEED) - origSpeed) < 1e-4
                    && Math.abs(reloaded.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) - origKb) < 1e-4
                    && reloaded.getColor() == color;
            if (!match) {
                IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(18.0));
                helper.fail("NBT reload mismatch at i=" + i + " meals=" + meals);
                return;
            }
        }

        IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(18.0));
        helper.succeed();
    }

    private void run100RandomSheepSpawnRollsStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 6, -8, 8, Blocks.STONE.defaultBlockState());

        List<Entity> created = new ArrayList<>();
        Set<String> observedModules = new HashSet<>();
        int babyLeak = 0;

        for (int i = 0; i < 100; i++) {
            Sheep adult = EntityType.SHEEP.create(level);
            if (adult == null) {
                throw new IllegalStateException("Failed to create adult sheep");
            }
            adult.moveTo(base.getX() + (i % 10) - 4.5, base.getY(), base.getZ() + (i / 10) - 4.5, 0.0f, 0.0f);
            level.addFreshEntity(adult);
            MobModuleSpawnService.onEntityLoad(adult, level, 1_700_100_000_000L + i * 71L);
            created.add(adult);
            if (adult instanceof IsDeathMobData data && data.isdeath$getModuleId() != null) {
                observedModules.add(data.isdeath$getModuleId());
            }
        }

        for (int i = 0; i < 20; i++) {
            Sheep baby = EntityType.SHEEP.create(level);
            if (baby == null) {
                throw new IllegalStateException("Failed to create baby sheep");
            }
            baby.setBaby(true);
            baby.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(baby);
            MobModuleSpawnService.SpawnRollResult res =
                    MobModuleSpawnService.onEntityLoad(baby, level, 1_700_200_000_000L + i * 43L);
            created.add(baby);
            if (res != MobModuleSpawnService.SpawnRollResult.NOT_ELIGIBLE) {
                babyLeak++;
            }
        }

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, created, server, new AABB(base).inflate(18.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                babyLeak == 0
                        && observedModules.containsAll(List.of(
                        FatSheepModule.ID, SheepStubModule.STUB_1_ID, SheepStubModule.STUB_2_ID
                )),
                "Expected all 3 adult sheep modules seen and 0 baby leaks: babyLeak=" + babyLeak
                        + " seen=" + observedModules,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
