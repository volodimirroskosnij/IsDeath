package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieModule;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreakDoorGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveThroughVillageGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import org.jetbrains.annotations.Nullable;

/**
 * Zombie Miner module ({@code mole}) — stats, immunities (sun, fall, drowned, water/lava/powder snow),
 * no armor, boat destroy, custom loot, 96m AI & navigation.
 */
public final class MoleModule extends ZombieModule {

    public static final String ID = "mole";
    public static final byte ACTION_FLAG_MINING = 1;

    public static final double SPEED_BOOST_TOTAL_MULTIPLIER = 0.20;
    public static final double BASE_ATTACK_BONUS = 3.0;
    public static final float BASE_NORMAL_UNARMED_DAMAGE = 6.0f;
    public static final float PICKAXE_DAMAGE_BONUS = 3.0f;
    public static final double FOLLOW_RANGE_BONUS = 61.0;
    public static final int MAX_FALL_DISTANCE = 256;
    public static final float PATH_VISITED_NODES_MULTIPLIER = 1.15f;

    public static final double PICKAXE_BASE_CHANCE = 0.01;
    public static final double COAL_BLOCK_BASE_CHANCE = 0.05;
    public static final double DRIED_KELP_STACK_BASE_CHANCE = 0.05;
    public static final double LOOTING_BONUS_PER_LEVEL = 0.01;
    public static final int DRIED_KELP_STACK_SIZE = 64;

    private static final EquipmentSlot[] FORBIDDEN_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
    };

    private static final UUID SPEED_MOD_UUID = UUID.fromString("8a3e1d60-4f7c-4b78-9d2a-112233440001");
    private static final UUID ATTACK_MOD_UUID = UUID.fromString("8a3e1d60-4f7c-4b78-9d2a-112233440002");
    private static final UUID FOLLOW_RANGE_MOD_UUID = UUID.fromString("8a3e1d60-4f7c-4b78-9d2a-112233440003");

    @Nullable
    private static double[] fixedDropRollsForTests;

    public static void setDropRollsForTests(@Nullable double[] rolls) {
        fixedDropRollsForTests = rolls;
    }

    public MoleModule() {
        super(ID);
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        applyAttributeModifiers(mob);
        applyMoleAiAndNavigation(mob);
        mob.setCanPickUpLoot(false);
        clearArmorAndOffhandSlots(mob);
        if (initialSpawn || !mob.getMainHandItem().is(Items.IRON_PICKAXE)) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            mob.setDropChance(slot, 0.0f);
        }
    }

    @Override
    public int getMaxFallDistance(Mob mob, int vanillaMaxFallDistance) {
        return MAX_FALL_DISTANCE;
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob.getVehicle() instanceof Boat boat) {
            mob.stopRiding();
            destroyBoatWithoutBoatDrop(boat);
        }
        clearArmorAndOffhandSlots(mob);
        MoleMiningController.tick(mob, state);
    }

    @Override
    public void onBeforeSave(Mob mob, CompoundTag state) {
        MoleMiningController.flushStateToNbt(mob, state);
    }

    @Override
    public void onCleanup(Mob mob, CompoundTag state) {
        MoleMiningController.cleanup(mob);
    }

    @Override
    public boolean preventsSunBurn(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsFallDamage(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsDrownedConversion(Mob mob) {
        return true;
    }

    @Override
    public boolean canPickUpOrEquipItem(Mob mob, ItemStack stack) {
        return false;
    }

    @Override
    public boolean ignoresFluidMovementAndPush(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToFireAndLava(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToPowderSnowFreezeAndSlow(Mob mob) {
        return true;
    }

    @Override
    public boolean canWalkOnPowderSnow(Mob mob) {
        LivingEntity target = mob.getTarget();
        return target == null || target.getY() >= mob.getY() - 0.5;
    }

    @Override
    public boolean canJumpFromGround(Mob mob) {
        return false;
    }

    @Override
    public boolean canSwimInLiquid(Mob mob) {
        return false;
    }

    @Override
    public float adjustMaxUpStep(Mob mob, float vanillaStepHeight) {
        return MoleMiningController.isCarvedStepWalkUpAllowed(mob) ? 1.01f : vanillaStepHeight;
    }

    @Override
    public boolean onStartRidingVehicle(Mob mob, Entity vehicle) {
        if (vehicle instanceof Boat boat) {
            if (!mob.level().isClientSide) {
                destroyBoatWithoutBoatDrop(boat);
            }
            return false;
        }
        return true;
    }

    @Override
    public float adjustMeleeDamageToPlayer(Mob attacker, Player player, DamageSource source, float amount) {
        if (source.getDirectEntity() != attacker || !source.scalesWithDifficulty()) {
            return amount;
        }
        ItemStack mainHand = attacker.getMainHandItem();
        boolean hasIronPickaxe = mainHand.is(Items.IRON_PICKAXE);
        double missingPickaxeBonus = 0.0;
        AttributeInstance attackAttr = attacker.getAttribute(Attributes.ATTACK_DAMAGE);
        if (hasIronPickaxe && attackAttr != null) {
            for (AttributeModifier mod : mainHand.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)) {
                if (!attackAttr.hasModifier(mod)) {
                    missingPickaxeBonus += mod.getAmount();
                }
            }
        }
        float effectiveIncoming = amount <= 0.0f ? 0.0f : (float) (amount + missingPickaxeBonus);
        return computePlayerDamagePreScale(player.level().getDifficulty(), hasIronPickaxe, effectiveIncoming);
    }

    @Override
    public void onCustomDeathLoot(Mob mob, DamageSource source, int lootingLevel, boolean hitByPlayer) {
        double[] override = fixedDropRollsForTests;
        double pickRoll;
        double coalRoll;
        double kelpRoll;
        if (override != null && override.length >= 3) {
            pickRoll = override[0];
            coalRoll = override[1];
            kelpRoll = override[2];
        } else {
            RandomSource random = mob.getRandom();
            pickRoll = random.nextDouble();
            coalRoll = random.nextDouble();
            kelpRoll = random.nextDouble();
        }
        List<ItemStack> drops = rollExtraDrops(pickRoll, coalRoll, kelpRoll, lootingLevel);
        for (ItemStack drop : drops) {
            mob.spawnAtLocation(drop);
        }
    }

    public static float computeExpectedFinalDamageToPlayer(Difficulty difficulty, boolean hasIronPickaxe) {
        float vanillaZombieDamage = switch (difficulty) {
            case PEACEFUL -> 0.0f;
            case EASY -> 2.5f;
            case NORMAL -> 3.0f;
            case HARD -> 4.5f;
        };
        if (vanillaZombieDamage == 0.0f) {
            return 0.0f;
        }
        return (vanillaZombieDamage * 2.0f) + (hasIronPickaxe ? PICKAXE_DAMAGE_BONUS : 0.0f);
    }

    public static float computeExpectedFinalDamageToPlayer(
            Difficulty difficulty,
            boolean hasIronPickaxe,
            float incomingAmount
    ) {
        if (difficulty == Difficulty.PEACEFUL || incomingAmount <= 0.0f) {
            return 0.0f;
        }
        float baseFinal = computeExpectedFinalDamageToPlayer(difficulty, hasIronPickaxe);
        float baseline = BASE_NORMAL_UNARMED_DAMAGE + (hasIronPickaxe ? PICKAXE_DAMAGE_BONUS : 0.0f);
        return baseFinal * (incomingAmount / baseline);
    }

    public static float invertPlayerDifficultyScale(Difficulty difficulty, float desiredFinal) {
        if (desiredFinal <= 0.0f || difficulty == Difficulty.PEACEFUL) {
            return 0.0f;
        }
        return switch (difficulty) {
            case PEACEFUL -> 0.0f;
            case EASY -> desiredFinal <= 2.0f ? desiredFinal : (desiredFinal - 1.0f) * 2.0f;
            case NORMAL -> desiredFinal;
            case HARD -> desiredFinal / 1.5f;
        };
    }

    public static float computePlayerDamagePreScale(Difficulty difficulty, boolean hasIronPickaxe) {
        return invertPlayerDifficultyScale(
                difficulty,
                computeExpectedFinalDamageToPlayer(difficulty, hasIronPickaxe)
        );
    }

    public static float computePlayerDamagePreScale(
            Difficulty difficulty,
            boolean hasIronPickaxe,
            float incomingAmount
    ) {
        return invertPlayerDifficultyScale(
                difficulty,
                computeExpectedFinalDamageToPlayer(difficulty, hasIronPickaxe, incomingAmount)
        );
    }

    public record DropRollResult(boolean ironPickaxe, boolean coalBlock, boolean driedKelpStack) {
    }

    public static DropRollResult rollExtraDropFlags(
            double pickaxeRoll,
            double coalRoll,
            double kelpRoll,
            int lootingLevel
    ) {
        int clampedLooting = Math.max(0, lootingLevel);
        double bonus = clampedLooting * LOOTING_BONUS_PER_LEVEL;
        return new DropRollResult(
                pickaxeRoll < PICKAXE_BASE_CHANCE + bonus,
                coalRoll < COAL_BLOCK_BASE_CHANCE + bonus,
                kelpRoll < DRIED_KELP_STACK_BASE_CHANCE + bonus
        );
    }

    public static List<ItemStack> rollExtraDrops(
            double pickaxeRoll,
            double coalRoll,
            double kelpRoll,
            int lootingLevel
    ) {
        DropRollResult flags = rollExtraDropFlags(pickaxeRoll, coalRoll, kelpRoll, lootingLevel);
        List<ItemStack> result = new ArrayList<>(3);
        if (flags.ironPickaxe()) {
            result.add(new ItemStack(Items.IRON_PICKAXE));
        }
        if (flags.coalBlock()) {
            result.add(new ItemStack(Items.COAL_BLOCK, 1));
        }
        if (flags.driedKelpStack()) {
            result.add(new ItemStack(Items.DRIED_KELP, DRIED_KELP_STACK_SIZE));
        }
        return result;
    }

    private static void applyAttributeModifiers(Mob mob) {
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SPEED_MOD_UUID) == null) {
            speed.addPermanentModifier(new AttributeModifier(
                    SPEED_MOD_UUID,
                    "Is Death Mole Speed",
                    SPEED_BOOST_TOTAL_MULTIPLIER,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            ));
        }
        AttributeInstance attack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null && attack.getModifier(ATTACK_MOD_UUID) == null) {
            attack.addPermanentModifier(new AttributeModifier(
                    ATTACK_MOD_UUID,
                    "Is Death Mole Attack Bonus",
                    BASE_ATTACK_BONUS,
                    AttributeModifier.Operation.ADDITION
            ));
        }
        AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getModifier(FOLLOW_RANGE_MOD_UUID) == null) {
            followRange.addPermanentModifier(new AttributeModifier(
                    FOLLOW_RANGE_MOD_UUID,
                    "Is Death Mole Follow Range",
                    FOLLOW_RANGE_BONUS,
                    AttributeModifier.Operation.ADDITION
            ));
        }
    }

    private static void applyMoleAiAndNavigation(Mob mob) {
        mob.getNavigation().setMaxVisitedNodesMultiplier(PATH_VISITED_NODES_MULTIPLIER);
        mob.setPathfindingMalus(BlockPathTypes.WATER, 0.0f);
        mob.setPathfindingMalus(BlockPathTypes.WATER_BORDER, 0.0f);
        mob.setPathfindingMalus(BlockPathTypes.LAVA, 0.0f);
        mob.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 0.0f);
        mob.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, 0.0f);
        mob.setPathfindingMalus(BlockPathTypes.POWDER_SNOW, 0.0f);
        mob.setPathfindingMalus(BlockPathTypes.DANGER_POWDER_SNOW, 0.0f);
        if (!(mob instanceof IsDeathMobData data) || !(mob instanceof Zombie zombie)) {
            return;
        }
        GoalSelector goalSelector = data.isdeath$getGoalSelector();
        goalSelector.removeAllGoals(goal ->
                goal instanceof MeleeAttackGoal
                        || goal instanceof BreakDoorGoal
                        || goal instanceof MoveThroughVillageGoal
                        || goal instanceof RandomStrollGoal);
        goalSelector.addGoal(2, new MoleAttackGoal(zombie, 1.0));
        goalSelector.addGoal(7, new MoleWanderGoal(zombie, 1.0));

        GoalSelector targetSelector = data.isdeath$getTargetSelector();
        targetSelector.removeAllGoals(goal -> true);
        targetSelector.addGoal(1, new MoleHurtByTargetGoal(zombie));
        targetSelector.addGoal(2, new MoleTargetGoal(zombie));
    }

    private static void destroyBoatWithoutBoatDrop(Boat boat) {
        if (!boat.level().isClientSide && boat instanceof Container container) {
            Containers.dropContents(boat.level(), boat, container);
            container.clearContent();
        }
        boat.discard();
    }

    private static void clearArmorAndOffhandSlots(Mob mob) {
        for (EquipmentSlot slot : FORBIDDEN_SLOTS) {
            if (!mob.getItemBySlot(slot).isEmpty()) {
                mob.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
    }
}
