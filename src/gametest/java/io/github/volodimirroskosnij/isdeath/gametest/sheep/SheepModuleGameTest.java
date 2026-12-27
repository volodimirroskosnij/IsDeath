package io.github.volodimirroskosnij.isdeath.gametest.sheep;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.sheep.SheepStubModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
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
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Live Minecraft server GameTests for adult Sheep modules ({@code fat_sheep}, {@code sheep.stub.1},
 * {@code sheep.stub.2}): adult-only eligibility, 10-heart start, rapid eating of grass/farmland (leaving dirt),
 * crops, leaves, hay bales (+1 heart) &amp; dropped food, growth up to 5x5 immobile max size, starvation death
 * and rescue by front food or shearing, shearing shrink + wool drops + escalating shear shattering,
 * knockback immunity, 4x fire damage, /isdeath spawn integration, and NBT persistence.
 */
public final class SheepModuleGameTest {

    private static Sheep spawnSheep(ServerLevel level, double x, double y, double z, @Nullable MobModule module) {
        Sheep sheep = EntityType.SHEEP.create(level);
        if (sheep == null) {
            throw new IllegalStateException("Failed to create Sheep");
        }
        sheep.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(sheep, level, module);
        return sheep;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_eligibility_and_command", timeoutTicks = 80)
    public void sheepModulesSupportOnlyAdultSheepAndSpawnCommandWorks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        helper.runAfterDelay(2, () -> {
            Sheep adult = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, null);
            Sheep baby = EntityType.SHEEP.create(level);
            if (baby == null) {
                throw new IllegalStateException("Failed to create baby sheep");
            }
            baby.setBaby(true);
            baby.moveTo(base.getX() + 2.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(baby);

            BotHandle bot = IsDeathTestHelper.spawnBot(level, "sheep_cmd_bot",
                    new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 2.5), GameType.SURVIVAL, true);

            Runnable doCleanup = () -> {
                List<Sheep> sheep = level.getEntitiesOfClass(Sheep.class, new AABB(base).inflate(14.0));
                IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(sheep),
                        server, new AABB(base).inflate(14.0));
                IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
            };

            List<String> adultIds = ModuleRegistry.getSupportedModules(adult).stream()
                    .map(MobModule::getId).toList();
            List<MobModule> babySupported = ModuleRegistry.getSupportedModules(baby);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    adultIds.equals(List.of(FatSheepModule.ID, SheepStubModule.STUB_1_ID, SheepStubModule.STUB_2_ID))
                            && babySupported.isEmpty(),
                    "Expected [fat_sheep, sheep.stub.1, sheep.stub.2] for adult Sheep ONLY: adult="
                            + adultIds + " baby=" + babySupported.size(),
                    doCleanup);

            // Verify /isdeath spawn minecraft:sheep autocomplete suggestions + explicit spawn
            ServerPlayer player = bot.asServerPlayer();
            CommandSourceStack source = player.createCommandSourceStack();
            ParseResults<CommandSourceStack> parsed = server.getCommands().getDispatcher()
                    .parse("isdeath spawn minecraft:sheep ", source);
            Suggestions suggestions = server.getCommands().getDispatcher()
                    .getCompletionSuggestions(parsed).join();
            Set<String> suggestionTexts = suggestions.getList().stream()
                    .map(Suggestion::getText)
                    .collect(Collectors.toSet());

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    suggestionTexts.containsAll(List.of(
                            FatSheepModule.ID, SheepStubModule.STUB_1_ID, SheepStubModule.STUB_2_ID, "none", "random"
                    )),
                    "Missing /isdeath spawn sheep suggestions: " + suggestionTexts,
                    doCleanup);

            int spawned = server.getCommands().performPrefixedCommand(source, "isdeath spawn minecraft:sheep fat_sheep");
            List<Sheep> spawnedFat = level.getEntitiesOfClass(
                    Sheep.class, new AABB(base).inflate(10.0), FatSheepModule::isFatSheep);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    spawned == 1 && !spawnedFat.isEmpty() && spawnedFat.get(0).getMaxHealth() == 20.0f,
                    "Expected /isdeath spawn minecraft:sheep fat_sheep to spawn 10-heart Fat Sheep",
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_fast_eating_and_turf", timeoutTicks = 160)
    public void fatSheepEatsGrassFarmlandLeavesHayAndDroppedFoodFastLeavingDirtIntact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        // Set up diverse food buffet right around the Fat Sheep!
        BlockPos grassPos = base.offset(1, -1, 0);
        BlockPos farmPos = base.offset(-1, -1, 0);
        BlockPos cropPos = base.offset(-1, 0, 0);
        BlockPos hayPos = base.offset(0, 0, 1);
        BlockPos leafPos = base.offset(1, 1, 0);
        level.setBlock(grassPos, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
        level.setBlock(farmPos, Blocks.FARMLAND.defaultBlockState(), 3);
        level.setBlock(cropPos, Blocks.WHEAT.defaultBlockState(), 3);
        level.setBlock(hayPos, Blocks.HAY_BLOCK.defaultBlockState(), 3);
        level.setBlock(leafPos, Blocks.OAK_LEAVES.defaultBlockState(), 3);
        placed.addAll(List.of(grassPos, farmPos, cropPos, hayPos, leafPos));

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        ItemEntity droppedApple = new ItemEntity(
                level, base.getX() + 0.5, base.getY() + 0.2, base.getZ() - 0.8, new ItemStack(Items.APPLE, 1));
        level.addFreshEntity(droppedApple);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep, droppedApple), server, new AABB(base).inflate(14.0));

        // Verify initial 10 hearts (20 HP), speed, and vanilla Stage 1 width
        double initialSpeed = sheep.getAttributeValue(Attributes.MOVEMENT_SPEED);
        float initialWidth = sheep.getBbWidth();
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(sheep.getMaxHealth() - 20.0f) < 0.01f
                        && Math.abs(sheep.getHealth() - 20.0f) < 0.01f
                        && Math.abs(initialWidth - 0.9f) < 0.05f,
                "Fat Sheep must start with 20 HP (10 hearts) and 0.9 width: hp=" + sheep.getMaxHealth()
                        + " w=" + initialWidth,
                doCleanup);

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            boolean allEaten = level.getBlockState(grassPos).is(Blocks.DIRT)
                    && level.getBlockState(farmPos).is(Blocks.DIRT)
                    && level.getBlockState(cropPos).isAir()
                    && level.getBlockState(hayPos).isAir()
                    && level.getBlockState(leafPos).isAir()
                    && !droppedApple.isAlive();

            if (allEaten) {
                int meals = FatSheepController.getSyncedEatCount(sheep);
                // 1 hay (+2 HP) + 5 regular (+1 HP each) = +7 HP -> 27.0 HP!
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        meals == 6
                                && Math.abs(sheep.getMaxHealth() - 27.0f) < 0.05f
                                && sheep.getBbWidth() > initialWidth
                                && sheep.getAttributeValue(Attributes.MOVEMENT_SPEED) < initialSpeed,
                        "Expected 6 meals (+2 hay + 5*1 = 27 HP), larger hitbox, slower speed: meals=" + meals
                                + " maxHp=" + sheep.getMaxHealth()
                                + " w=" + sheep.getBbWidth()
                                + " speed=" + sheep.getAttributeValue(Attributes.MOVEMENT_SPEED),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            } else if (ticks[0] >= 120) {
                doCleanup.run();
                helper.fail("Fat Sheep failed to devour all buffet items rapidly: grass="
                        + level.getBlockState(grassPos) + " farm=" + level.getBlockState(farmPos)
                        + " crop=" + level.getBlockState(cropPos) + " hay=" + level.getBlockState(hayPos)
                        + " leaf=" + level.getBlockState(leafPos) + " appleAlive=" + droppedApple.isAlive());
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_kb_and_4x_fire", timeoutTicks = 80)
    public void fatSheepHasFullKnockbackImmunityAndTakes4xFireDamage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        BotHandle attackerBot = IsDeathTestHelper.spawnBot(level, "sheep_kb_bot",
                new Vec3(base.getX() - 1.5, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(14.0));

        // 1. Progressive knockback: at eatCount=0 -> 0.0 KB resistance (takes knockback!),
        //    at eatCount=40 -> 0.5 KB resistance, at eatCount=80 (MAX 5x5) -> 1.0 FULL KB & explosion immunity!
        double kbAt0 = sheep.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        sheep.knockback(1.2, 1.0, 0.0);
        double kbVelAt0Sq = sheep.getDeltaMovement().x * sheep.getDeltaMovement().x
                + sheep.getDeltaMovement().z * sheep.getDeltaMovement().z;

        FatSheepController.setEatCountForTests(sheep, 40, 60.0);
        double kbAt40 = sheep.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);

        FatSheepController.setEatCountForTests(sheep, FatSheepGrowthMath.MAX_MEALS, 100.0);
        double kbAt80 = sheep.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        sheep.setDeltaMovement(Vec3.ZERO);

        ItemStack kbSword = new ItemStack(Items.WOODEN_SWORD);
        kbSword.enchant(Enchantments.KNOCKBACK, 2);
        attackerBot.asServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, kbSword);

        Vec3 beforeHitPos = sheep.position();
        sheep.hurt(level.damageSources().playerAttack(attackerBot.asServerPlayer()), 1.0f);
        sheep.knockback(2.0, 1.0, 0.0);
        level.explode(null, base.getX() - 1.5, base.getY() + 0.5, base.getZ() + 0.5,
                1.5f, false, Level.ExplosionInteraction.NONE);

        double horizVelAtMaxSq = sheep.getDeltaMovement().x * sheep.getDeltaMovement().x
                + sheep.getDeltaMovement().z * sheep.getDeltaMovement().z;
        double movedAtMax = sheep.position().distanceTo(beforeHitPos);
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(kbAt0) < 1.0E-4
                        && kbVelAt0Sq > 0.01
                        && Math.abs(kbAt40 - 0.5) < 1.0E-4
                        && Math.abs(kbAt80 - 1.0) < 1.0E-4
                        && horizVelAtMaxSq < 1.0E-5
                        && movedAtMax < 0.05,
                "Expected progressive KB resistance (0 -> 0.5 -> 1.0 full immunity at max): kb0=" + kbAt0
                        + " vel0Sq=" + kbVelAt0Sq + " kb40=" + kbAt40 + " kb80=" + kbAt80
                        + " maxVelSq=" + horizVelAtMaxSq + " moved=" + movedAtMax,
                doCleanup);

        // 2. Fire damage must deal exact 4x damage!
        sheep.setHealth(sheep.getMaxHealth());
        sheep.invulnerableTime = 0;
        float hpBeforeFire = sheep.getHealth();
        sheep.hurt(level.damageSources().onFire(), 1.0f);
        float fireDamageTaken = hpBeforeFire - sheep.getHealth();

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(fireDamageTaken - 4.0f) < 0.05f,
                "Expected exact 4.0x fire damage (1.0 -> 4.0), got " + fireDamageTaken,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_max_size_immobile_starve", timeoutTicks = 260)
    public void fatSheepMaxSize5x5IsImmobileEatsFrontFoodToResetStarvationAndStarvesWithoutFood(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(5, 15, 5));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 8, -6, 6, Blocks.STONE.defaultBlockState());

        Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        // Set directly to MAX_MEALS (80) with modest HP (20.0) so starvation kills briskly within timeout
        FatSheepController.setEatCountForTests(sheep, FatSheepGrowthMath.MAX_MEALS, 20.0);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(sheep), server, new AABB(base).inflate(16.0));

        // Verify exact 5x5 hitbox, stage 3, zero speed, immobile flag
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                Math.abs(sheep.getBbWidth() - 5.0f) < 0.05f
                        && FatSheepGrowthMath.resolveStage(FatSheepController.getSyncedEatCount(sheep)) == 3
                        && sheep.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0.0
                        && FatSheepModule.isImmobile(sheep),
                "Expected 5.0 width, stage 3, 0 speed, immobile: w=" + sheep.getBbWidth()
                        + " speed=" + sheep.getAttributeValue(Attributes.MOVEMENT_SPEED),
                doCleanup);

        // Pre-advance starvation ticks right near grace threshold (390) and drop hay right in front -> must eat & reset!
        CompoundTag state = ((IsDeathMobData) sheep).isdeath$getModuleState();
        state.putInt(FatSheepController.NBT_STARVATION_TICKS, FatSheepGrowthMath.STARVATION_GRACE_TICKS - 10);
        BlockPos frontHay = base.offset(3, 0, 0);
        level.setBlock(frontHay, Blocks.HAY_BLOCK.defaultBlockState(), 3);
        placed.add(frontHay);

        Vec3 anchor = sheep.position();
        final int[] ticks = new int[1];
        final boolean[] fedAtMax = new boolean[1];
        final boolean[] sawStarvingFlag = new boolean[1];

        helper.onEachTick(() -> {
            ticks[0]++;
            // Must remain completely immobile horizontally
            double horizDx = sheep.getX() - anchor.x;
            double horizDz = sheep.getZ() - anchor.z;
            if (sheep.isAlive() && (horizDx * horizDx + horizDz * horizDz) > 0.04) {
                doCleanup.run();
                helper.fail("Immobile 5x5 Fat Sheep moved horizontally: " + sheep.position());
                return;
            }
            if (!fedAtMax[0] && level.getBlockState(frontHay).isAir()) {
                int afterFeedStarve = FatSheepController.getStarvationTicks(state);
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        afterFeedStarve < 15,
                        "Eating front hay at 5x5 must reset starvation ticks, got " + afterFeedStarve,
                        doCleanup);
                fedAtMax[0] = true;
                // Now jump starvation right to grace threshold with ZERO food left -> must starve to death!
                state.putInt(FatSheepController.NBT_STARVATION_TICKS, FatSheepGrowthMath.STARVATION_GRACE_TICKS - 1);
            }
            if (fedAtMax[0] && FatSheepModule.isStarving(sheep)) {
                sawStarvingFlag[0] = true;
            }
            if (fedAtMax[0] && !sheep.isAlive()) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        sawStarvingFlag[0],
                        "Expected ACTION_FLAG_STARVING before starvation death",
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            } else if (ticks[0] >= 250) {
                doCleanup.run();
                helper.fail("5x5 Fat Sheep did not finish front-feed + starvation death cycle: fed="
                        + fedAtMax[0] + " alive=" + sheep.isAlive() + " hp=" + sheep.getHealth());
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_shearing_shrink_and_break", timeoutTicks = 180)
    public void shearingFatSheepShrinksSizeHpRestoresSpeedDropsDyedWoolAndBreaksShears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(5, 15, 5));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 8, -6, 6, Blocks.STONE.defaultBlockState());

        final Sheep[] sheepRef = new Sheep[1];
        final Vec3[] postShearPosRef = new Vec3[1];
        final int[] tickCounter = new int[1];

        Runnable doCleanup = () -> {
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(14.0));
            List<net.minecraft.world.entity.Entity> all = new ArrayList<>();
            if (sheepRef[0] != null) {
                all.add(sheepRef[0]);
            }
            all.addAll(drops);
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(14.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        helper.onEachTick(() -> {
            int tick = tickCounter[0]++;
            if (tick < 2) {
                return;
            }
            if (tick == 2) {
                Sheep sheep = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
                sheepRef[0] = sheep;
                sheep.setColor(DyeColor.PINK);
                FatSheepController.setEatCountForTests(sheep, FatSheepGrowthMath.MAX_MEALS, 100.0);

                BotHandle shearer = IsDeathTestHelper.spawnBot(level, "sheep_shearer",
                        new Vec3(base.getX() - 3.0, base.getY(), base.getZ() + 0.5), GameType.SURVIVAL, true);

                ServerPlayer player = shearer.asServerPlayer();
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));

                float widthBefore = sheep.getBbWidth();
                float maxHpBefore = sheep.getMaxHealth();

                // First shear on immobile 5x5 pink Fat Sheep!
                InteractionResult res = sheep.interact(player, InteractionHand.MAIN_HAND);
                int countAfter1 = FatSheepController.getSyncedEatCount(sheep);
                float widthAfter1 = sheep.getBbWidth();
                float maxHpAfter1 = sheep.getMaxHealth();
                double speedAfter1 = sheep.getAttributeValue(Attributes.MOVEMENT_SPEED);

                List<ItemEntity> pinkWoolDrops = level.getEntitiesOfClass(
                        ItemEntity.class, new AABB(base).inflate(10.0),
                        e -> e.getItem().is(Items.PINK_WOOL));
                int droppedWoolCount = pinkWoolDrops.stream().mapToInt(e -> e.getItem().getCount()).sum();

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        res.consumesAction()
                                && countAfter1 == FatSheepGrowthMath.MAX_MEALS - 1
                                && widthAfter1 < widthBefore
                                && maxHpAfter1 < maxHpBefore
                                && speedAfter1 >= FatSheepGrowthMath.MIN_MOBILE_SPEED - 1.0E-5
                                && !sheep.isSheared()
                                && droppedWoolCount >= 1 && droppedWoolCount <= 2,
                        "First shear must shrink size & HP, immediately restore real mobility (>=0.035), "
                                + "keep wool coat, drop 1-2 pink wool: count=" + countAfter1 + " w=" + widthAfter1
                                + "/" + widthBefore + " hp=" + maxHpAfter1 + "/" + maxHpBefore
                                + " speed=" + speedAfter1 + " wool=" + droppedWoolCount,
                        doCleanup);

                // Repeat shears at high size (60% chance) -> must shatter at least one pair of shears instantly!
                int brokenShearsCount = 0;
                for (int attempt = 0; attempt < 25; attempt++) {
                    FatSheepController.setEatCountForTests(sheep, FatSheepGrowthMath.MAX_MEALS, 100.0);
                    ItemStack freshShears = new ItemStack(Items.SHEARS);
                    player.setItemInHand(InteractionHand.MAIN_HAND, freshShears);
                    sheep.interact(player, InteractionHand.MAIN_HAND);
                    if (player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty()) {
                        brokenShearsCount++;
                    }
                }

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        brokenShearsCount > 0 && brokenShearsCount < 25,
                        "Expected probabilistic instant shear shattering at max size (60% chance over 25 tries), got "
                                + brokenShearsCount,
                        doCleanup);

                // Now shear once from max size on barren stone (ZERO food!) -> sheep MUST wake up and wander on its own!
                FatSheepController.setEatCountForTests(sheep, FatSheepGrowthMath.MAX_MEALS, 100.0);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
                sheep.interact(player, InteractionHand.MAIN_HAND);
                postShearPosRef[0] = sheep.position();
                return;
            }

            Sheep sheep = sheepRef[0];
            Vec3 postShearPos = postShearPosRef[0];
            double dx = sheep.getX() - postShearPos.x;
            double dz = sheep.getZ() - postShearPos.z;
            if ((dx * dx + dz * dz) > 0.05) {
                doCleanup.run();
                helper.succeed();
            } else if (tick >= 102) {
                doCleanup.run();
                helper.fail("Fat Sheep stayed frozen after shearing on barren floor without being fed! pos="
                        + sheep.position() + " speed=" + sheep.getAttributeValue(Attributes.MOVEMENT_SPEED));
            }
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "sheep_stubs_and_nbt_persistence", timeoutTicks = 80)
    public void sheepStubsKeepVanillaBehaviorAndFatSheepPersistsAcrossNbtReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 6, -1, 6, -4, 4, Blocks.STONE.defaultBlockState());

        Sheep stub1 = spawnSheep(level, base.getX() - 1.5, base.getY(), base.getZ() + 0.5,
                new SheepStubModule(SheepStubModule.STUB_1_ID));
        Sheep stub2 = spawnSheep(level, base.getX() + 2.0, base.getY(), base.getZ() + 0.5,
                new SheepStubModule(SheepStubModule.STUB_2_ID));
        Sheep fat = spawnSheep(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, new FatSheepModule());
        FatSheepController.setEatCountForTests(fat, 42, 68.0);

        // Save Fat Sheep to NBT and load into a brand-new Sheep instance
        CompoundTag saved = new CompoundTag();
        fat.saveWithoutId(saved);
        Sheep reloaded = EntityType.SHEEP.create(level);
        if (reloaded == null) {
            throw new IllegalStateException("Failed to create reloaded Sheep");
        }
        reloaded.load(saved);
        level.addFreshEntity(reloaded);
        MobModuleSpawnService.onEntityLoad(reloaded, level);

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, List.of(stub1, stub2, fat, reloaded),
                server, new AABB(base).inflate(14.0));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                stub1.getMaxHealth() == 8.0f && stub2.getMaxHealth() == 8.0f
                        && !FatSheepModule.isFatSheep(stub1) && !FatSheepModule.isFatSheep(stub2),
                "Stub sheep must remain vanilla 8 HP sheep",
                doCleanup);

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                FatSheepModule.isFatSheep(reloaded)
                        && FatSheepController.getSyncedEatCount(reloaded) == 42
                        && Math.abs(reloaded.getMaxHealth() - 68.0f) < 0.05f
                        && Math.abs(reloaded.getBbWidth() - fat.getBbWidth()) < 0.05f,
                "Reloaded Fat Sheep lost persisted growth state: eatCount="
                        + FatSheepController.getSyncedEatCount(reloaded)
                        + " maxHp=" + reloaded.getMaxHealth()
                        + " w=" + reloaded.getBbWidth() + " vs " + fat.getBbWidth(),
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
