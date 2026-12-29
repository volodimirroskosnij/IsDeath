package io.github.volodimirroskosnij.isdeath.module.bee.tiny;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Tiny Bee module ({@code tiny}, "Малютка"):
 * 0.35x scale & hitbox, 2 HP, ~2x flying speed, liquid-avoiding hive swarm (max 25 per hive,
 * home-leashed with automatic reinforcement breeding, cohesive homeless pack when hive breaks,
 * and re-settling into intact hives), permanent aggression with undead-piercing endless poison sting,
 * and swarm contagion converting nearby regular bees.
 */
public final class TinyBeeModule extends BeeModule {

    public static final String ID = "tiny";

    public static final float SCALE = 0.35f;
    public static final double MAX_HEALTH = 2.0;
    public static final double SPEED_MULTIPLIER_BONUS = 1.0;
    public static final double BASE_ATTACK_DAMAGE = 2.0;
    public static final double FOLLOW_RANGE = 24.0;

    private static final UUID FLYING_SPEED_MOD_UUID = UUID.fromString("8a3e1d60-4f7c-4b78-9d2a-220011000001");
    private static final UUID MOVE_SPEED_MOD_UUID = UUID.fromString("8a3e1d60-4f7c-4b78-9d2a-220011000002");

    public TinyBeeModule() {
        super(ID);
    }

    public static boolean isTinyBee(@Nullable Entity entity) {
        return entity instanceof Bee bee && TinyBeeController.isMobTinyBee(bee);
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
    public boolean preventsBeeStingLoss(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsBeeHiveEntry(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsBreeding(Mob mob) {
        return true;
    }

    @Override
    public boolean blocksPlayerInteraction(Mob mob) {
        return true;
    }

    @Override
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        // Tiny Bees are feral swarm predators — never accept flower feeding or player breeding
        return InteractionResult.PASS;
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        applyStats(mob);
        BeeModule.applyLiquidAvoidanceMaluses(mob);
        mob.refreshDimensions();
        if (mob instanceof Bee bee) {
            bee.setRemainingPersistentAngerTime(TinyBeeController.PERMANENT_ANGER_REFRESH_TICKS);
            bee.setNoGravity(true);
            TinyBeeController.onAttach(bee, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Bee bee) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(bee));
        goals.addGoal(1, new TinyBeeAttackGoal(bee, 1.35));
        goals.addGoal(2, new TinyBeeWanderGoal(bee, 1.15));

        GoalSelector targets = data.isdeath$getTargetSelector();
        targets.addGoal(1, new HurtByTargetGoal(bee));
        targets.addGoal(2, new NearestAttackableTargetGoal<>(
                bee,
                LivingEntity.class,
                20,
                false,
                false,
                candidate -> TinyBeeController.isValidAttackTarget(bee, candidate)
        ));
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Bee bee) {
            TinyBeeController.tick(bee, state);
        }
    }

    @Override
    public void onCleanup(Mob mob, CompoundTag state) {
        if (mob instanceof Bee bee && mob.level() instanceof ServerLevel level) {
            TinySwarmHiveManager.unregisterActiveTinyBee(level, bee);
            BlockPos hivePos = TinySwarmHiveManager.getBoundHivePos(bee, state);
            if (hivePos != null) {
                TinySwarmHiveManager.invalidateHiveCountCache(level, hivePos);
            }
        }
    }

    @Override
    @Nullable
    public Boolean handleCustomBeeAttack(Mob mob, Entity target) {
        if (mob instanceof Bee bee) {
            return TinyBeeController.performEndlessPoisonSting(bee, target);
        }
        return null;
    }

    private static void applyStats(Mob mob) {
        AttributeInstance maxHealth = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(MAX_HEALTH);
        }
        if (mob.getHealth() > (float) MAX_HEALTH || mob.getHealth() <= 0.0f) {
            mob.setHealth((float) MAX_HEALTH);
        }

        AttributeInstance flyingSpeed = mob.getAttribute(Attributes.FLYING_SPEED);
        if (flyingSpeed != null && flyingSpeed.getModifier(FLYING_SPEED_MOD_UUID) == null) {
            flyingSpeed.addPermanentModifier(new AttributeModifier(
                    FLYING_SPEED_MOD_UUID,
                    "Is Death Tiny Bee Flying Speed",
                    SPEED_MULTIPLIER_BONUS,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            ));
        }

        AttributeInstance moveSpeed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (moveSpeed != null && moveSpeed.getModifier(MOVE_SPEED_MOD_UUID) == null) {
            moveSpeed.addPermanentModifier(new AttributeModifier(
                    MOVE_SPEED_MOD_UUID,
                    "Is Death Tiny Bee Move Speed",
                    SPEED_MULTIPLIER_BONUS,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            ));
        }

        AttributeInstance attackDamage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attackDamage != null) {
            attackDamage.setBaseValue(BASE_ATTACK_DAMAGE);
        }

        AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getBaseValue() < FOLLOW_RANGE) {
            followRange.setBaseValue(FOLLOW_RANGE);
        }
    }
}
