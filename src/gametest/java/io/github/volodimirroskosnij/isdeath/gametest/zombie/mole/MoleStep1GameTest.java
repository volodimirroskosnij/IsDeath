package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Live server GameTests for Mole Step 1 (equipment, immunities, boat destruction, 2x+3 damage, custom loot).
 */
public final class MoleStep1GameTest {

    private static Zombie spawnMoleAt(ServerLevel level, BlockPos pos) {
        Zombie mole = EntityType.ZOMBIE.create(level);
        if (mole == null) {
            throw new IllegalStateException("Failed to create Zombie");
        }
        mole.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
        mole.setBaby(false);
        // Put vanilla random armor on before attach to verify Mole strips armor slots cleanly
        mole.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        MobModuleSpawnService.spawnWithExplicitModule(mole, level, new MoleModule());
        return mole;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void moleHoldsIronPickaxeWithoutArmorHasSpeedBoostAndZeroImmunitiesDamage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));
        long prevDayTime = level.getDayTime();

        Zombie mole = spawnMoleAt(level, pos);
        try {
            helper.assertTrue(mole.getMainHandItem().is(Items.IRON_PICKAXE),
                    "Mole must hold Iron Pickaxe in main hand");
            helper.assertTrue(mole.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "Mole must wear no helmet armor");
            helper.assertTrue(mole.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "Mole must wear no chest armor");
            helper.assertTrue(mole.getItemBySlot(EquipmentSlot.LEGS).isEmpty(), "Mole must wear no legs armor");
            helper.assertTrue(mole.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "Mole must wear no boots armor");
            helper.assertTrue(mole.getActiveEffects().isEmpty(), "Speed boost must not add potion particles/effects");

            // Check +20% total speed boost vs vanilla adult zombie
            Zombie vanilla = EntityType.ZOMBIE.create(level);
            helper.assertTrue(vanilla != null, "Failed to create vanilla comparison zombie");
            double vanillaMoveAttr = vanilla.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            double moleMoveAttr = mole.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            helper.assertTrue(moleMoveAttr >= vanillaMoveAttr * 1.19 && moleMoveAttr <= vanillaMoveAttr * 1.21,
                    "Expected ~1.20x movement speed, vanilla=" + vanillaMoveAttr + ", mole=" + moleMoveAttr);
            vanilla.discard();

            // Sun immunity during bright noon without helmet
            level.setDayTime(6000L);
            for (int i = 0; i < 10; i++) {
                mole.tick();
            }
            helper.assertFalse(mole.isOnFire(), "Mole must not catch fire in daylight even without armor");

            // Fall damage immunity
            float startHp = mole.getHealth();
            mole.causeFallDamage(30.0f, 1.0f, mole.damageSources().fall());
            helper.assertTrue(mole.getHealth() == startHp, "Mole must take zero fall damage");

            // Drowned conversion immunity while submerged in water (sealed pool with floor at pos.below())
            BlockPos[] walls = {
                pos.below(),
                pos.north(), pos.south(), pos.east(), pos.west(),
                pos.north().above(), pos.south().above(), pos.east().above(), pos.west().above()
            };
            for (BlockPos w : walls) {
                level.setBlockAndUpdate(w, Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.WATER.defaultBlockState());
            mole.setDeltaMovement(Vec3.ZERO);
            mole.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
            for (int i = 0; i < 10; i++) {
                mole.tick();
            }
            helper.assertTrue(mole.isEyeInFluid(FluidTags.WATER), "Mole test setup must be submerged in water");
            helper.assertFalse(mole.isUnderWaterConverting(), "Mole must never start converting into Drowned");
            CompoundTag waterNbt = new CompoundTag();
            mole.saveWithoutId(waterNbt);
            helper.assertTrue(waterNbt.getInt("InWaterTime") <= 0,
                    "InWaterTime must never increment underwater, got " + waterNbt.getInt("InWaterTime"));

            helper.succeed();
        } finally {
            BlockPos[] resetPositions = {
                pos, pos.above(), pos.below(),
                pos.north(), pos.south(), pos.east(), pos.west(),
                pos.north().above(), pos.south().above(), pos.east().above(), pos.west().above()
            };
            for (BlockPos p : resetPositions) {
                level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            }
            level.setDayTime(prevDayTime);
            mole.discard();
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void moleDestroysNormalAndChestBoatsInstantlyWithoutDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));
        Zombie mole = spawnMoleAt(level, pos);
        AABB box = new AABB(pos).inflate(6.0);

        Boat oakBoat = new Boat(level, pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5);
        level.addFreshEntity(oakBoat);

        ChestBoat chestBoat = new ChestBoat(level, pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        chestBoat.setItem(0, new ItemStack(Items.DIAMOND, 3));
        level.addFreshEntity(chestBoat);

        try {
            boolean mounted1 = mole.startRiding(oakBoat, true);
            helper.assertFalse(mounted1, "Mole riding boat must fail and break boat");
            helper.assertFalse(mole.isPassenger(), "Mole must not stay inside boat");
            helper.assertTrue(oakBoat.isRemoved(), "Normal boat must be discarded instantly");

            boolean mounted2 = mole.startRiding(chestBoat, true);
            helper.assertFalse(mounted2, "Mole riding chest boat must fail and break boat");
            helper.assertTrue(chestBoat.isRemoved(), "Chest boat must be discarded instantly");

            List<ItemEntity> droppedBoats = level.getEntitiesOfClass(ItemEntity.class, box,
                    e -> e.getItem().is(Items.OAK_BOAT) || e.getItem().is(Items.OAK_CHEST_BOAT));
            helper.assertTrue(droppedBoats.isEmpty(), "Destroyed boats must leave zero boat item drops");

            int droppedDiamonds = level.getEntitiesOfClass(ItemEntity.class, box,
                            e -> e.getItem().is(Items.DIAMOND))
                    .stream()
                    .mapToInt(e -> e.getItem().getCount())
                    .sum();
            helper.assertTrue(droppedDiamonds == 3,
                    "Chest boat contents must spill into world, expected 3 diamonds, got " + droppedDiamonds);

            helper.succeed();
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, box).forEach(ItemEntity::discard);
            mole.discard();
            oakBoat.discard();
            chestBoat.discard();
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void moleDeals2xZombieBasePlus3DamageAcrossDifficulties(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty originalDiff = server.getWorldData().getDifficulty();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));
        Vec3 botPos = new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);

        Zombie mole = spawnMoleAt(level, pos.east());
        try {
            BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("DamageBot", botPos)
                    .gameMode(GameType.SURVIVAL)
                    .ephemeral(true)
                    .build());
            ServerPlayer player = bot.asServerPlayer();
            // Advance past ServerPlayer's initial 60-tick post-join spawn invulnerability
            for (int t = 0; t < 65; t++) {
                player.tick();
            }

            for (Difficulty difficulty : List.of(Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD)) {
                server.setDifficulty(difficulty, true);
                player.setHealth(player.getMaxHealth());
                player.invulnerableTime = 0;

                float beforeHp = player.getHealth();
                boolean hit = mole.doHurtTarget(player);
                helper.assertTrue(hit, "Mole melee attack failed on " + difficulty);
                float dealt = beforeHp - player.getHealth();
                float expected = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true);
                helper.assertTrue(Math.abs(dealt - expected) < 0.05f,
                        "Expected " + expected + " damage on " + difficulty + ", got " + dealt);
            }

            // Strength I (+3 -> 12 incoming) increases damage; Weakness I (-4 -> 5 incoming) reduces it; Weakness III -> 0
            server.setDifficulty(Difficulty.NORMAL, true);
            mole.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 0));
            player.setHealth(player.getMaxHealth());
            player.invulnerableTime = 0;
            float beforeStr = player.getHealth();
            helper.assertTrue(mole.doHurtTarget(player), "Mole with Strength I must hit player");
            float dealtStr = beforeStr - player.getHealth();
            helper.assertTrue(Math.abs(dealtStr - 12.0f) < 0.05f,
                    "Expected 12.0 damage on NORMAL with Strength I, got " + dealtStr);

            mole.removeAllEffects();
            mole.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 0));
            player.setHealth(player.getMaxHealth());
            player.invulnerableTime = 0;
            float beforeWeak1 = player.getHealth();
            helper.assertTrue(mole.doHurtTarget(player), "Mole with Weakness I must still hit player");
            float dealtWeak1 = beforeWeak1 - player.getHealth();
            helper.assertTrue(Math.abs(dealtWeak1 - 5.0f) < 0.05f,
                    "Expected 5.0 damage on NORMAL with Weakness I, got " + dealtWeak1);

            mole.removeAllEffects();
            mole.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 2));
            player.setHealth(player.getMaxHealth());
            player.invulnerableTime = 0;
            float beforeWeak3 = player.getHealth();
            mole.doHurtTarget(player);
            helper.assertTrue(Math.abs(beforeWeak3 - player.getHealth()) < 0.05f,
                    "Expected 0 damage with Weakness III, lost " + (beforeWeak3 - player.getHealth()));

            helper.succeed();
        } finally {
            server.setDifficulty(originalDiff, true);
            PlayerSimApi.despawnAll(server);
            mole.discard();
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void moleCustomDeathLootDropsPickaxeCoalBlockAnd64KelpWithLooting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));
        AABB box = new AABB(pos).inflate(6.0);

        Zombie mole = spawnMoleAt(level, pos);
        try {
            // 1. Non-player death with winning rolls (< 1%, < 5%, < 5%) must drop all 3 custom items
            MoleModule.setDropRollsForTests(new double[] {0.005, 0.04, 0.04});
            mole.kill();

            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box);
            long pickaxes = drops.stream().filter(d -> d.getItem().is(Items.IRON_PICKAXE)).mapToInt(d -> d.getItem().getCount()).sum();
            long coalBlocks = drops.stream().filter(d -> d.getItem().is(Items.COAL_BLOCK)).mapToInt(d -> d.getItem().getCount()).sum();
            long driedKelp = drops.stream().filter(d -> d.getItem().is(Items.DRIED_KELP)).mapToInt(d -> d.getItem().getCount()).sum();

            helper.assertTrue(pickaxes == 1, "Expected 1 custom Iron Pickaxe drop, got " + pickaxes);
            helper.assertTrue(coalBlocks == 1, "Expected 1 Coal Block drop, got " + coalBlocks);
            helper.assertTrue(driedKelp == 64, "Expected 64 Dried Kelp drop, got " + driedKelp);
            drops.forEach(ItemEntity::discard);

            // 2. Band rolls (2%, 6%, 6%): must NOT drop at Looting 0 (also proves 0% mainhand vanilla leak!)
            MoleModule.setDropRollsForTests(new double[] {0.02, 0.06, 0.06});
            Zombie moleNoLooting = spawnMoleAt(level, pos);
            moleNoLooting.kill();
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, box,
                    d -> d.getItem().is(Items.IRON_PICKAXE)
                            || d.getItem().is(Items.COAL_BLOCK)
                            || d.getItem().is(Items.DRIED_KELP)).isEmpty(),
                    "Held Iron Pickaxe and >base rolls must not drop at Looting 0");
            level.getEntitiesOfClass(ItemEntity.class, box).forEach(ItemEntity::discard);

            // 3. Same band rolls (2%, 6%, 6%) MUST all drop when killed by a bot with Looting III (+3% -> 4%, 8%, 8%)
            BotHandle killerBot = PlayerSimApi.spawn(level, BotSpawnConfig.builder("LootBot",
                    new Vec3(pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5))
                    .gameMode(GameType.SURVIVAL)
                    .ephemeral(true)
                    .build());
            ItemStack lootingSword = new ItemStack(Items.NETHERITE_SWORD);
            lootingSword.enchant(Enchantments.MOB_LOOTING, 3);
            killerBot.asServerPlayer().setItemSlot(EquipmentSlot.MAINHAND, lootingSword);

            Zombie moleLooting = spawnMoleAt(level, pos);
            moleLooting.setHealth(1.0f);
            moleLooting.hurt(moleLooting.damageSources().playerAttack(killerBot.asServerPlayer()), 50.0f);

            List<ItemEntity> looted = level.getEntitiesOfClass(ItemEntity.class, box);
            long lPick = looted.stream().filter(d -> d.getItem().is(Items.IRON_PICKAXE)).mapToInt(d -> d.getItem().getCount()).sum();
            long lCoal = looted.stream().filter(d -> d.getItem().is(Items.COAL_BLOCK)).mapToInt(d -> d.getItem().getCount()).sum();
            long lKelp = looted.stream().filter(d -> d.getItem().is(Items.DRIED_KELP)).mapToInt(d -> d.getItem().getCount()).sum();

            helper.assertTrue(lPick == 1, "Expected Looting III Iron Pickaxe drop, got " + lPick);
            helper.assertTrue(lCoal == 1, "Expected Looting III Coal Block drop, got " + lCoal);
            helper.assertTrue(lKelp == 64, "Expected Looting III 64 Dried Kelp drop, got " + lKelp);

            helper.succeed();
        } finally {
            MoleModule.setDropRollsForTests(null);
            PlayerSimApi.despawnAll(level.getServer());
            level.getEntitiesOfClass(ItemEntity.class, box).forEach(ItemEntity::discard);
            if (!mole.isRemoved()) {
                mole.discard();
            }
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void moleSyncsModuleIdViaSynchedEntityDataOnSpawnAndReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));
        Zombie mole = spawnMoleAt(level, pos);
        Zombie reloaded = null;
        Zombie plainNone = null;
        try {
            var nonDefaults = mole.getEntityData().getNonDefaultValues();
            boolean hasSyncedMole = nonDefaults != null
                    && nonDefaults.stream().anyMatch(entry -> MoleModule.ID.equals(entry.value()));
            helper.assertTrue(hasSyncedMole, "SynchedEntityData must sync 'mole' ID to clients");

            CompoundTag nbt = new CompoundTag();
            mole.saveWithoutId(nbt);
            reloaded = EntityType.ZOMBIE.create(level);
            helper.assertTrue(reloaded != null, "Failed to create reloaded zombie");
            reloaded.load(nbt);
            var reloadedNonDefaults = reloaded.getEntityData().getNonDefaultValues();
            boolean reloadedHasSyncedMole = reloadedNonDefaults != null
                    && reloadedNonDefaults.stream().anyMatch(entry -> MoleModule.ID.equals(entry.value()));
            helper.assertTrue(reloadedHasSyncedMole, "Reloaded zombie must restore synced 'mole' ID");

            plainNone = EntityType.ZOMBIE.create(level);
            helper.assertTrue(plainNone != null, "Failed to create plain zombie");
            plainNone.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
            plainNone.setBaby(false);
            MobModuleSpawnService.spawnWithExplicitModule(plainNone, level, null);
            var plainNonDefaults = plainNone.getEntityData().getNonDefaultValues();
            boolean plainHasMole = plainNonDefaults != null
                    && plainNonDefaults.stream().anyMatch(entry -> MoleModule.ID.equals(entry.value()));
            helper.assertFalse(plainHasMole, "Plain none zombie must not sync 'mole' ID");

            helper.succeed();
        } finally {
            mole.discard();
            if (reloaded != null) {
                reloaded.discard();
            }
            if (plainNone != null) {
                plainNone.discard();
            }
        }
    }
}
