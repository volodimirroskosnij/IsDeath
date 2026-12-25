package io.github.volodimirroskosnij.isdeath.module;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Contract for a single modular mob behavior in Is Death.
 */
public interface MobModule {

    String getId();

    default String getTranslationKey() {
        return "module.isdeath." + getId();
    }

    boolean supports(Mob mob);

    default boolean supportsEntityType(EntityType<?> entityType) {
        return false;
    }

    default boolean shouldResetVanillaAi() {
        return false;
    }

    default void applyAi(Mob mob, CompoundTag state) {
    }

    default void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        if (shouldResetVanillaAi() && mob instanceof IsDeathMobData data) {
            data.isdeath$resetAi();
            applyAi(mob, state);
        }
    }

    default void onTick(Mob mob, CompoundTag state) {
    }

    default void onBeforeSave(Mob mob, CompoundTag state) {
    }

    default void onCleanup(Mob mob, CompoundTag state) {
    }

    default boolean preventsSunBurn(Mob mob) {
        return false;
    }

    default boolean preventsFallDamage(Mob mob) {
        return false;
    }

    default boolean preventsDrownedConversion(Mob mob) {
        return false;
    }

    /**
     * Controls whether this mob may pick up or equip items (including dispenser armor).
     */
    default boolean canPickUpOrEquipItem(Mob mob, ItemStack stack) {
        return true;
    }

    /**
     * Returns {@code true} when water and lava currents/drag should be ignored so movement stays land-like.
     */
    default boolean ignoresFluidMovementAndPush(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when the mob takes no fire or lava burn damage.
     */
    default boolean isImmuneToFireAndLava(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when this mob cannot drown underwater.
     */
    default boolean isImmuneToDrowning(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when explosions should apply zero knockback to this mob.
     */
    default boolean ignoresExplosionKnockback(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when vanilla Brain ticking (e.g. {@code CamelAi}) should be completely disabled.
     */
    default boolean overridesVanillaBrain(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when player interactions (riding, feeding, mating, saddling, leashing, inventory) are disabled.
     */
    default boolean blocksPlayerInteraction(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} to prevent a sitting camel from auto-standing in water.
     */
    default boolean preventsWaterStandUp(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} to override {@code Camel.refuseToMove()} to {@code false} (e.g. during active leap).
     */
    default boolean overridesRefuseToMove(Mob mob) {
        return false;
    }

    /**
     * Intercepts {@link net.minecraft.world.entity.LivingEntity#hurt} at HEAD on server side.
     * Return {@code null} for vanilla processing, {@code false} for full immunity, or {@code true} if handled customly.
     */
    @Nullable
    default Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        return null;
    }

    /**
     * Returns {@code true} when powder snow neither slows nor freezes this mob.
     */
    default boolean isImmuneToPowderSnowFreezeAndSlow(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when this mob can walk on top of powder snow blocks.
     */
    default boolean canWalkOnPowderSnow(Mob mob) {
        return false;
    }

    /**
     * Controls whether the mob can execute a regular ground jump.
     */
    default boolean canJumpFromGround(Mob mob) {
        return true;
    }

    /**
     * Controls whether the mob can swim/bob upward in fluids.
     */
    default boolean canSwimInLiquid(Mob mob) {
        return true;
    }

    /**
     * Adjusts vertical step-up height for this mob.
     */
    default float adjustMaxUpStep(Mob mob, float vanillaStepHeight) {
        return vanillaStepHeight;
    }

    /**
     * Returns max safe fall distance considered by pathfinding for this mob.
     */
    default int getMaxFallDistance(Mob mob, int vanillaMaxFallDistance) {
        return vanillaMaxFallDistance;
    }

    /**
     * Called when the mob attempts to ride a vehicle; return {@code false} to cancel mounting.
     */
    default boolean onStartRidingVehicle(Mob mob, Entity vehicle) {
        return true;
    }

    /**
     * Adjusts outgoing melee damage before {@link Player#hurt} applies world difficulty scaling.
     */
    default float adjustMeleeDamageToPlayer(Mob attacker, Player player, DamageSource source, float amount) {
        return amount;
    }

    default void onCustomDeathLoot(Mob mob, DamageSource source, int lootingLevel, boolean hitByPlayer) {
    }
}
