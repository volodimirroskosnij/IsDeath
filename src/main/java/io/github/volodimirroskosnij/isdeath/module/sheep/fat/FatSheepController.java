package io.github.volodimirroskosnij.isdeath.module.sheep.fat;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Runtime state, growth/shrink synchronization, hand-feeding, shearing, and max-size starvation controller
 * for the Fat Sheep ("Жирич") adult sheep module.
 */
public final class FatSheepController {

    public static final String NBT_EAT_COUNT = "eat_count";
    public static final String NBT_MAX_HEALTH = "max_health";
    public static final String NBT_STARVATION_TICKS = "starvation_ticks";
    public static final String NBT_EAT_ANIM_TICKS = "eat_anim_ticks";

    private static final int EAT_ANIMATION_DURATION_TICKS = 10;
    private static final double FEEDBACK_PLAYER_RANGE = 32.0;

    private static final class RuntimeState {
        int eatAnimTicks;
        boolean animLoaded;
    }

    private FatSheepController() {
    }

    private static RuntimeState getOrCreateRuntime(Sheep sheep, CompoundTag state) {
        if (sheep instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof RuntimeState existing) {
                if (!existing.animLoaded) {
                    existing.eatAnimTicks = Math.max(0, state.getInt(NBT_EAT_ANIM_TICKS));
                    existing.animLoaded = true;
                }
                return existing;
            }
            RuntimeState created = new RuntimeState();
            created.eatAnimTicks = Math.max(0, state.getInt(NBT_EAT_ANIM_TICKS));
            created.animLoaded = true;
            data.isdeath$setRuntimeData(created);
            return created;
        }
        RuntimeState fallback = new RuntimeState();
        fallback.eatAnimTicks = Math.max(0, state.getInt(NBT_EAT_ANIM_TICKS));
        fallback.animLoaded = true;
        return fallback;
    }

    public static boolean isMobFatSheep(@Nullable Sheep sheep) {
        return sheep != null && ModuleRegistry.getActiveModule(sheep) instanceof FatSheepModule;
    }

    public static int getEatCount(CompoundTag state) {
        return FatSheepGrowthMath.clampEatCount(state.getInt(NBT_EAT_COUNT));
    }

    public static int getSyncedEatCount(@Nullable Sheep sheep) {
        if (sheep instanceof IsDeathMobData data) {
            return FatSheepGrowthMath.clampEatCount(data.isdeath$getModuleInt());
        }
        return 0;
    }

    public static double getStoredMaxHealth(CompoundTag state) {
        if (!state.contains(NBT_MAX_HEALTH)) {
            return FatSheepGrowthMath.BASE_MAX_HEALTH;
        }
        return Math.max(FatSheepGrowthMath.BASE_MAX_HEALTH, state.getDouble(NBT_MAX_HEALTH));
    }

    public static int getStarvationTicks(CompoundTag state) {
        return Math.max(0, state.getInt(NBT_STARVATION_TICKS));
    }

    public static void setEatCountForTests(Sheep sheep, int eatCount, double maxHealth) {
        if (!(sheep instanceof IsDeathMobData data)) {
            return;
        }
        CompoundTag state = data.isdeath$getModuleState();
        int clamped = FatSheepGrowthMath.clampEatCount(eatCount);
        double clampedHealth = Math.max(FatSheepGrowthMath.BASE_MAX_HEALTH, maxHealth);
        state.putInt(NBT_EAT_COUNT, clamped);
        state.putDouble(NBT_MAX_HEALTH, clampedHealth);
        state.putInt(NBT_STARVATION_TICKS, 0);
        applyStatsAndSync(sheep, state, false);
        sheep.setHealth((float) clampedHealth);
    }

    public static void onAttach(Sheep sheep, CompoundTag state, boolean initialSpawn) {
        if (initialSpawn || !state.contains(NBT_MAX_HEALTH)) {
            int count = initialSpawn ? 0 : getEatCount(state);
            state.putInt(NBT_EAT_COUNT, count);
            state.putDouble(NBT_MAX_HEALTH, FatSheepGrowthMath.BASE_MAX_HEALTH);
            state.putInt(NBT_STARVATION_TICKS, 0);
            state.putInt(NBT_EAT_ANIM_TICKS, 0);
        }
        applyStatsAndSync(sheep, state, initialSpawn);
        sheep.refreshDimensions();
    }

    public static void applyStatsAndSync(Sheep sheep, CompoundTag state, boolean healToFull) {
        int eatCount = getEatCount(state);
        double maxHealth = getStoredMaxHealth(state);
        double speed = FatSheepGrowthMath.computeMovementSpeed(eatCount);

        AttributeInstance healthAttr = sheep.getAttribute(Attributes.MAX_HEALTH);
        if (healthAttr != null && Math.abs(healthAttr.getBaseValue() - maxHealth) > 1.0E-4) {
            healthAttr.setBaseValue(maxHealth);
        }
        if (healToFull || sheep.getHealth() > (float) maxHealth) {
            sheep.setHealth((float) maxHealth);
        }

        AttributeInstance speedAttr = sheep.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speedAttr != null && Math.abs(speedAttr.getBaseValue() - speed) > 1.0E-5) {
            speedAttr.setBaseValue(speed);
        }

        double kbResistance = FatSheepGrowthMath.computeKnockbackResistance(eatCount);
        AttributeInstance kbAttr = sheep.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kbAttr != null && Math.abs(kbAttr.getBaseValue() - kbResistance) > 1.0E-5) {
            kbAttr.setBaseValue(kbResistance);
        }

        if (sheep instanceof IsDeathMobData data) {
            int prevSynced = data.isdeath$getModuleInt();
            data.isdeath$setModuleInt(eatCount);
            if (prevSynced != eatCount) {
                sheep.refreshDimensions();
            }
        }
        syncActionFlags(sheep, state);
    }

    /**
     * Records one consumed meal (block or item): resets starvation, heals, grows size + hitbox + max HP
     * (up to 80 meals / 5x5 max), slows movement, and spawns crunch feedback.
     */
    public static void onMealConsumed(
            Sheep sheep,
            CompoundTag state,
            double healthGain,
            @Nullable Vec3 foodPos,
            @Nullable BlockState eatenBlock,
            @Nullable ItemStack eatenItem
    ) {
        int prevEatCount = getEatCount(state);
        double prevMaxHealth = getStoredMaxHealth(state);
        double safeGain = Math.max(0.0, healthGain);

        state.putInt(NBT_STARVATION_TICKS, 0);
        RuntimeState rt = getOrCreateRuntime(sheep, state);
        rt.eatAnimTicks = EAT_ANIMATION_DURATION_TICKS;

        if (sheep.isSheared()) {
            sheep.setSheared(false);
        }

        if (prevEatCount < FatSheepGrowthMath.MAX_MEALS) {
            int nextEatCount = prevEatCount + 1;
            double nextMaxHealth = prevMaxHealth + safeGain;
            state.putInt(NBT_EAT_COUNT, nextEatCount);
            state.putDouble(NBT_MAX_HEALTH, nextMaxHealth);
            applyStatsAndSync(sheep, state, false);
            if (FatSheepGrowthMath.resolveStage(prevEatCount) != FatSheepGrowthMath.resolveStage(nextEatCount)) {
                playStageTransitionFx(sheep);
            }
        } else {
            syncActionFlags(sheep, state);
        }

        if (safeGain > 0.0) {
            sheep.heal((float) safeGain);
        }

        if (sheep.level() instanceof ServerLevel level
                && (level.players().isEmpty()
                        || level.hasNearbyAlivePlayer(
                                sheep.getX(), sheep.getY(), sheep.getZ(), FEEDBACK_PLAYER_RANGE))) {
            Vec3 fxPos = foodPos != null ? foodPos : sheep.getEyePosition();
            level.playSound(
                    null,
                    sheep.getX(),
                    sheep.getY(),
                    sheep.getZ(),
                    SoundEvents.GENERIC_EAT,
                    SoundSource.NEUTRAL,
                    0.85f,
                    0.85f + sheep.getRandom().nextFloat() * 0.35f
            );
            if (eatenBlock != null && !eatenBlock.isAir()) {
                level.sendParticles(
                        new BlockParticleOption(ParticleTypes.BLOCK, eatenBlock),
                        fxPos.x, fxPos.y, fxPos.z,
                        8, 0.25, 0.2, 0.25, 0.08
                );
            } else if (eatenItem != null && !eatenItem.isEmpty()) {
                level.sendParticles(
                        new ItemParticleOption(ParticleTypes.ITEM, eatenItem),
                        fxPos.x, fxPos.y, fxPos.z,
                        8, 0.25, 0.2, 0.25, 0.08
                );
            }
        }
    }

    /**
     * Handles shearing (shrinks model + hitbox + max HP, restores movement speed, drops 1-2 wool,
     * escalating chance to shatter shears) and hand-feeding any edible item.
     */
    @Nullable
    public static InteractionResult handlePlayerInteract(Sheep sheep, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.getItem() instanceof DyeItem) {
            return null;
        }

        if (stack.getItem() instanceof ShearsItem) {
            return handleShearInteract(sheep, player, hand, stack);
        }

        if (FatSheepFoodHelper.isEdibleItem(stack)) {
            if (sheep.level().isClientSide) {
                return InteractionResult.SUCCESS;
            }
            if (!(sheep instanceof IsDeathMobData data)) {
                return InteractionResult.PASS;
            }
            double healthGain = FatSheepFoodHelper.getItemHealthGain(stack);
            ItemStack particleCopy = stack.copyWithCount(1);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            onMealConsumed(sheep, data.isdeath$getModuleState(), healthGain, sheep.getEyePosition(), null, particleCopy);
            return InteractionResult.CONSUME;
        }

        return null;
    }

    private static InteractionResult handleShearInteract(
            Sheep sheep,
            Player player,
            InteractionHand hand,
            ItemStack shears
    ) {
        int currentEatCount = getSyncedEatCount(sheep);
        if (currentEatCount <= 0 && sheep.isSheared()) {
            return InteractionResult.PASS;
        }
        if (sheep.level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(sheep instanceof IsDeathMobData data)) {
            return InteractionResult.PASS;
        }

        CompoundTag state = data.isdeath$getModuleState();
        int prevEatCount = getEatCount(state);
        if (prevEatCount <= 0 && sheep.isSheared()) {
            return InteractionResult.PASS;
        }

        if (prevEatCount > 0) {
            int nextEatCount = prevEatCount - 1;
            double nextMaxHealth = FatSheepGrowthMath.computeMaxHealthAfterShear(
                    prevEatCount, getStoredMaxHealth(state));
            state.putInt(NBT_EAT_COUNT, nextEatCount);
            state.putDouble(NBT_MAX_HEALTH, nextMaxHealth);
            state.putInt(NBT_STARVATION_TICKS, 0);
            sheep.setSheared(false);
            sheep.setNoActionTime(0);
            sheep.getNavigation().stop();
            applyStatsAndSync(sheep, state, false);
            if (FatSheepGrowthMath.resolveStage(prevEatCount) != FatSheepGrowthMath.resolveStage(nextEatCount)) {
                playStageTransitionFx(sheep);
            }
        } else {
            sheep.setSheared(true);
            syncActionFlags(sheep, state);
        }

        // Drop 1-2 wool blocks matching live jeb_ rainbow color when named "jeb_", else dyed sheep color
        int woolDrops = 1 + sheep.getRandom().nextInt(2);
        DyeColor dropColor = resolveShearWoolColor(sheep);
        ItemStack woolStack = new ItemStack(FatSheepFoodHelper.getWoolItem(dropColor), woolDrops);
        ItemEntity drop = sheep.spawnAtLocation(woolStack, 0.8f);
        if (drop != null) {
            drop.setDeltaMovement(drop.getDeltaMovement().add(
                    (sheep.getRandom().nextFloat() - sheep.getRandom().nextFloat()) * 0.1,
                    sheep.getRandom().nextFloat() * 0.08,
                    (sheep.getRandom().nextFloat() - sheep.getRandom().nextFloat()) * 0.1
            ));
        }

        sheep.level().playSound(null, sheep, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.0f, 1.0f);

        // Escalating chance to shatter shears instantly (5% at start -> 60% at max 5x5)
        if (!player.getAbilities().instabuild) {
            float breakChance = FatSheepGrowthMath.computeShearBreakChance(prevEatCount);
            if (sheep.getRandom().nextFloat() < breakChance) {
                int remaining = Math.max(1, shears.getMaxDamage() - shears.getDamageValue());
                shears.hurtAndBreak(remaining, player, p -> p.broadcastBreakEvent(hand));
            } else {
                shears.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
            }
        }
        return InteractionResult.SUCCESS;
    }

    public static void tick(Sheep sheep, CompoundTag state) {
        if (sheep.level().isClientSide || !sheep.isAlive()) {
            return;
        }

        RuntimeState rt = getOrCreateRuntime(sheep, state);
        if (rt.eatAnimTicks > 0) {
            rt.eatAnimTicks--;
        }

        int eatCount = sheep instanceof IsDeathMobData data ? data.isdeath$getModuleInt() : getEatCount(state);
        boolean immobile = FatSheepGrowthMath.isImmobile(eatCount);
        int starvationTicks = 0;

        if (immobile) {
            // Completely immobile at 5x5 max size: halt navigation and zero horizontal velocity
            sheep.getNavigation().stop();
            Vec3 vel = sheep.getDeltaMovement();
            if (vel.x != 0.0 || vel.z != 0.0 || vel.y > 0.0) {
                sheep.setDeltaMovement(0.0, Math.min(vel.y, 0.0), 0.0);
            }

            starvationTicks = getStarvationTicks(state) + 1;
            state.putInt(NBT_STARVATION_TICKS, starvationTicks);

            if (starvationTicks >= FatSheepGrowthMath.STARVATION_GRACE_TICKS) {
                int overtime = starvationTicks - FatSheepGrowthMath.STARVATION_GRACE_TICKS;
                if (overtime % FatSheepGrowthMath.STARVATION_DAMAGE_INTERVAL_TICKS == 0) {
                    float dmg = FatSheepGrowthMath.computeStarvationDamage(sheep.getMaxHealth());
                    sheep.hurt(sheep.damageSources().starve(), dmg);
                    if (sheep.level() instanceof ServerLevel level
                            && (level.players().isEmpty()
                                    || level.hasNearbyAlivePlayer(
                                            sheep.getX(), sheep.getY(), sheep.getZ(), FEEDBACK_PLAYER_RANGE))) {
                        level.sendParticles(
                                ParticleTypes.SMOKE,
                                sheep.getX(),
                                sheep.getY() + sheep.getBbHeight() * 0.7,
                                sheep.getZ(),
                                8,
                                sheep.getBbWidth() * 0.25,
                                0.3,
                                sheep.getBbWidth() * 0.25,
                                0.02
                        );
                    }
                }
            }
        }

        syncActionFlagsFast(sheep, rt.eatAnimTicks > 0, immobile,
                immobile && starvationTicks >= FatSheepGrowthMath.STARVATION_GRACE_TICKS);
    }

    private static void syncActionFlags(Sheep sheep, CompoundTag state) {
        int eatCount = getEatCount(state);
        boolean immobile = FatSheepGrowthMath.isImmobile(eatCount);
        RuntimeState rt = getOrCreateRuntime(sheep, state);
        syncActionFlagsFast(sheep, rt.eatAnimTicks > 0, immobile,
                immobile && getStarvationTicks(state) >= FatSheepGrowthMath.STARVATION_GRACE_TICKS);
    }

    private static void syncActionFlagsFast(Sheep sheep, boolean eating, boolean immobile, boolean starving) {
        if (!(sheep instanceof IsDeathMobData data)) {
            return;
        }
        int flags = 0;
        if (eating) {
            flags |= FatSheepModule.ACTION_FLAG_EATING;
        }
        if (immobile) {
            flags |= FatSheepModule.ACTION_FLAG_IMMOBILE;
            if (starving) {
                flags |= FatSheepModule.ACTION_FLAG_STARVING;
            }
        }
        data.isdeath$setActionFlags((byte) Mth.clamp(flags, 0, 127));
    }

    /**
     * Resolves the wool {@link DyeColor} dropped when shearing a Fat Sheep:
     * when named {@code jeb_}, matches the live rainbow cycle across all 16 dye colors
     * (synchronized with {@code FatSheepRendererSupport.fillWoolRgb}); otherwise uses {@link Sheep#getColor()}.
     */
    public static DyeColor resolveShearWoolColor(Sheep sheep) {
        if (sheep.hasCustomName() && "jeb_".equals(sheep.getName().getString())) {
            return resolveJebRainbowColor(sheep.getId(), sheep.tickCount);
        }
        return sheep.getColor();
    }

    public static DyeColor resolveJebRainbowColor(int entityId, int tickCount) {
        DyeColor[] colors = DyeColor.values();
        int idx = Math.floorMod(Math.floorDiv(tickCount, 25) + entityId, colors.length);
        return colors[idx];
    }

    private static void playStageTransitionFx(Sheep sheep) {
        if (!(sheep.level() instanceof ServerLevel level)) {
            return;
        }
        level.playSound(
                null,
                sheep.getX(),
                sheep.getY(),
                sheep.getZ(),
                SoundEvents.WOOL_PLACE,
                SoundSource.NEUTRAL,
                1.0f,
                0.75f
        );
        level.sendParticles(
                ParticleTypes.CLOUD,
                sheep.getX(),
                sheep.getY() + sheep.getBbHeight() * 0.5,
                sheep.getZ(),
                18,
                sheep.getBbWidth() * 0.35,
                sheep.getBbHeight() * 0.25,
                sheep.getBbWidth() * 0.35,
                0.04
        );
    }
}
