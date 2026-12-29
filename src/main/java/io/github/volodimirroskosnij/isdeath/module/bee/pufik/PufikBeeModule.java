package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Giant Peaceful Bee module ({@code pufik}, "Пуфик"):
 * 4.0x scale & hitbox, 300 HP (150 hearts), liquid-avoiding, peaceful & tiny-immune,
 * migrates in high-altitude wild sky flocks to flower meadows, tameable with 1-10 flowers,
 * rideable once tamed with visible saddle required for 3D flight control, synchronized rider
 * bobbing matching {@code BeeModel}, flower healing, and tamed follow-owner behavior.
 */
public final class PufikBeeModule extends BeeModule {

    public static final String ID = "pufik";

    public static final float SCALE = 4.0f;
    public static final double MAX_HEALTH = 300.0;

    public static final byte ACTION_FLAG_TAMED = 1 << 0;
    public static final byte ACTION_FLAG_SADDLED = 1 << 1;
    public static final byte ACTION_FLAG_STAYING = 1 << 2;
    public static final byte ACTION_FLAG_LEFT_CHEST_OPEN = 1 << 3;
    public static final byte ACTION_FLAG_RIGHT_CHEST_OPEN = 1 << 4;

    public PufikBeeModule() {
        super(ID);
    }

    public static boolean isPufikBee(@Nullable Entity entity) {
        return entity instanceof Bee bee && PufikBeeController.isMobPufikBee(bee);
    }

    public static boolean isTamed(@Nullable Entity entity) {
        return entity instanceof Bee bee
                && isPufikBee(bee)
                && bee instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_TAMED) != 0;
    }

    public static boolean isSaddled(@Nullable Entity entity) {
        return entity instanceof Bee bee
                && isPufikBee(bee)
                && bee instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_SADDLED) != 0;
    }

    public static boolean isStaying(@Nullable Entity entity) {
        return entity instanceof Bee bee
                && isPufikBee(bee)
                && bee instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_STAYING) != 0;
    }

    public static boolean isLeftChestOpen(@Nullable Entity entity) {
        return entity instanceof Bee bee
                && isPufikBee(bee)
                && bee instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_LEFT_CHEST_OPEN) != 0;
    }

    public static boolean isRightChestOpen(@Nullable Entity entity) {
        return entity instanceof Bee bee
                && isPufikBee(bee)
                && bee instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_RIGHT_CHEST_OPEN) != 0;
    }

    public static int getLeftChestCount(@Nullable Entity entity) {
        if (entity instanceof Bee bee && isPufikBee(bee) && bee instanceof IsDeathMobData data) {
            return PufikCargoHelper.unpackLeftChests(data.isdeath$getModuleInt());
        }
        return 0;
    }

    public static int getRightChestCount(@Nullable Entity entity) {
        if (entity instanceof Bee bee && isPufikBee(bee) && bee instanceof IsDeathMobData data) {
            return PufikCargoHelper.unpackRightChests(data.isdeath$getModuleInt());
        }
        return 0;
    }

    public static int getSideChestCount(@Nullable Entity entity, PufikChestSide side) {
        return side == PufikChestSide.LEFT ? getLeftChestCount(entity) : getRightChestCount(entity);
    }

    public static int getTotalChestCount(@Nullable Entity entity) {
        return getLeftChestCount(entity) + getRightChestCount(entity);
    }

    public static double getChestSpeedMultiplier(@Nullable Entity entity) {
        return PufikCargoHelper.computeChestSpeedMultiplier(getTotalChestCount(entity));
    }

    @Override
    public float getWidthScale(Mob mob) {
        return SCALE;
    }

    @Override
    public float getHeightScale(Mob mob) {
        return SCALE;
    }

    @Override
    public double adjustPassengersRidingOffset(Mob mob, double vanillaOffset) {
        boolean groundedAndStill = mob.onGround() && mob.getDeltaMovement().lengthSqr() < 1.0E-7;
        return PufikBeeController.getBaseSeatOffsetBlocks(isSaddled(mob))
                + PufikBeeController.computeModelBobOffsetBlocks(mob.tickCount, groundedAndStill);
    }

    @Override
    public boolean blocksTargetAcquisition(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsBeeHiveEntry(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsFallDamage(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToTinyBeeConversion(Mob mob) {
        return true;
    }

    @Override
    public boolean isProtectedFromPhantomization(Mob mob) {
        if (isTamed(mob)) {
            return true;
        }
        return mob instanceof IsDeathMobData data
                && data.isdeath$getModuleState().getBoolean("tamed");
    }

    @Override
    public byte sanitizePhantomVisualActionFlags(Mob mob, byte currentFlags) {
        return (byte) (currentFlags & ACTION_FLAG_SADDLED);
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        applyStats(mob, initialSpawn);
        BeeModule.applyLiquidAvoidanceMaluses(mob);
        mob.setTarget(null);
        mob.setNoGravity(true);
        mob.refreshDimensions();
        if (mob instanceof Bee bee) {
            bee.setRemainingPersistentAngerTime(0);
            PufikBeeController.onAttach(bee, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Bee bee) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(bee));
        goals.addGoal(1, new PufikFleeTinyBeesGoal(bee));
        goals.addGoal(2, new PufikFollowOwnerGoal(bee));
        goals.addGoal(3, new PufikFlockGoal(bee));
        goals.addGoal(4, new PufikBeeWanderGoal(bee));
        goals.addGoal(5, new LookAtPlayerGoal(bee, Player.class, 12.0f));
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Bee bee) {
            PufikBeeController.tick(bee, state);
        }
    }

    @Override
    public void onBeforeSave(Mob mob, CompoundTag state) {
        if (mob instanceof Bee bee) {
            PufikBeeController.flushCargoInventoriesToNbt(bee, state);
            PufikBeeController.flushFlockStateToNbt(bee, state);
            if (bee.level() instanceof ServerLevel serverLevel) {
                PufikTamedRecallManager.syncTamedRecord(serverLevel, bee, state);
            }
        }
    }

    @Override
    public void onCleanup(Mob mob, CompoundTag state) {
        if (mob instanceof Bee bee
                && bee.level() instanceof ServerLevel serverLevel
                && !PufikBeeController.isTransferringDimension(bee)
                && bee.getRemovalReason() != Entity.RemovalReason.CHANGED_DIMENSION) {
            PufikTamedRecallManager.syncTamedRecord(serverLevel, bee, state);
        }
    }

    @Override
    public void onPermanentRemoval(Mob mob, CompoundTag state, @Nullable DamageSource deathSource) {
        if (mob instanceof Bee bee && bee.level() instanceof ServerLevel serverLevel) {
            PufikTamedRecallManager.removeTamedRecord(serverLevel, bee);
        }
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        if (mob instanceof Bee bee && mob instanceof IsDeathMobData data) {
            return PufikBeeController.handleInteract(bee, player, hand, data.isdeath$getModuleState(), null);
        }
        return null;
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteractAt(Mob mob, Player player, Vec3 hitPos, InteractionHand hand) {
        if (mob instanceof Bee bee && mob instanceof IsDeathMobData data) {
            return PufikBeeController.handleInteract(bee, player, hand, data.isdeath$getModuleState(), hitPos);
        }
        return null;
    }

    @Override
    @Nullable
    public LivingEntity getCustomControllingPassenger(Mob mob) {
        return mob.getFirstPassenger() instanceof Player player && isSaddled(mob) ? player : null;
    }

    @Override
    public void tickRiddenMount(Mob mob, Player rider, Vec3 travelVector) {
        PufikBeeController.tickRidden(mob, rider);
    }

    @Override
    public boolean handleRiddenTravel(Mob mob, Player rider, Vec3 travelVector) {
        return PufikBeeController.handleRiddenTravel(mob, rider);
    }

    @Override
    public void onDropEquipment(Mob mob) {
        if (mob instanceof Bee bee && mob instanceof IsDeathMobData data) {
            CompoundTag state = data.isdeath$getModuleState();
            if (isSaddled(bee) || state.getBoolean(PufikBeeController.TAG_SADDLED)) {
                state.putBoolean(PufikBeeController.TAG_SADDLED, false);
                bee.spawnAtLocation(new ItemStack(Items.SADDLE));
                PufikBeeController.syncActionFlags(bee, state);
            }
            PufikBeeController.dropCargoOnDeath(bee, state);
        }
    }

    private static void applyStats(Mob mob, boolean initialSpawn) {
        AttributeInstance maxHealth = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(MAX_HEALTH);
        }
        if (initialSpawn || mob.getHealth() > (float) MAX_HEALTH) {
            mob.setHealth((float) MAX_HEALTH);
        }
    }
}
