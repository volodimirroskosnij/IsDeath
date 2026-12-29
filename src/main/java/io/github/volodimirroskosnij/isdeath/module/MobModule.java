package io.github.volodimirroskosnij.isdeath.module;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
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

    /**
     * Called once when this mob permanently dies ({@link LivingEntity#die}) or is permanently
     * removed ({@link Entity.RemovalReason#shouldDestroy()}), and NOT on temporary chunk/player unloads.
     */
    default void onPermanentRemoval(Mob mob, CompoundTag state, @Nullable DamageSource deathSource) {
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
     * Returns {@code true} when this mob is completely immune to melee, projectile, and push knockback.
     */
    default boolean isImmuneToKnockback(Mob mob) {
        return false;
    }

    /**
     * Controls whether other entities can physically push or shove this mob on collision.
     */
    default boolean isPushableByEntities(Mob mob) {
        return true;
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
     * Called inside {@link LivingEntity#checkTotemDeathProtection(DamageSource)} right when incoming
     * damage reduces this mob to {@code <= 0} HP (after armor, enchantments, and difficulty scaling).
     * Return {@code true} to intercept death and execute custom final-act logic (e.g., Freak Cat revenge).
     */
    default boolean onInterceptLethalDamage(Mob mob, DamageSource source) {
        return false;
    }

    /**
     * Adjusts incoming damage after vanilla armor &amp; magic/potion absorption (e.g. passive resistance without
     * a visible status effect).
     */
    default float adjustIncomingDamageAfterMagic(Mob mob, DamageSource source, float damage) {
        return damage;
    }

    /**
     * Controls whether this mob may accept riding passengers. Return {@code false} to block riding completely.
     */
    default boolean canAcceptPassenger(Mob mob, Entity passenger) {
        return true;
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
     * Returns {@code true} when this mob can walk directly on top of ANY liquid surface (water, lava, etc.).
     */
    default boolean canWalkOnAnyFluid(Mob mob) {
        return false;
    }

    /**
     * Plays a custom ambient sound for this mob; return {@code true} to suppress the vanilla ambient sound.
     */
    default boolean playCustomAmbientSound(Mob mob) {
        return false;
    }

    /**
     * Plays a custom hurt sound for this mob; return {@code true} to suppress the vanilla hurt sound.
     */
    default boolean playCustomHurtSound(Mob mob, DamageSource source) {
        return false;
    }

    /**
     * Returns {@code true} to completely suppress footstep/movement sounds ({@code playStepSound}).
     */
    default boolean preventsStepSound(Mob mob) {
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

    /**
     * Called from {@link net.minecraft.world.entity.LivingEntity#dropEquipment()} on death, even when
     * {@code gamerule doMobLoot} is {@code false} (matching vanilla donkeys/llamas dropping player gear &amp; cargo).
     */
    default void onDropEquipment(Mob mob) {
    }

    /**
     * Returns {@code true} when this mob must drop zero items and zero experience on death.
     */
    default boolean preventsAllDrops(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when this animal cannot be fed breeding food or enter love mode.
     */
    default boolean preventsBreeding(Mob mob) {
        return false;
    }

    /**
     * Horizontal bounding-box and visual render scale multiplier for this mob.
     */
    default float getWidthScale(Mob mob) {
        return 1.0f;
    }

    /**
     * Vertical bounding-box, eye-height, and visual render scale multiplier for this mob.
     */
    default float getHeightScale(Mob mob) {
        return 1.0f;
    }

    /**
     * Client shadow-radius multiplier for this mob (defaults to {@link #getWidthScale(Mob)}).
     */
    default float getShadowScale(Mob mob) {
        return getWidthScale(mob);
    }

    /**
     * Minimum client render distance (in blocks, before {@code Entity.getViewScale()}) so heavily
     * downscaled mobs do not get culled after a few blocks by vanilla's bounding-box size heuristic.
     * Return {@code 0.0} for vanilla behavior.
     */
    default double getMinRenderDistance(Mob mob) {
        return 0.0;
    }

    /**
     * Adjusts passenger seat height above the mob's feet.
     */
    default double adjustPassengersRidingOffset(Mob mob, double vanillaOffset) {
        return vanillaOffset;
    }

    /**
     * Returns {@code true} when this mob is permanently peaceful and must reject combat targets and anger.
     */
    default boolean blocksTargetAcquisition(Mob mob) {
        return false;
    }

    /**
     * Handles custom player right-click interaction on this mob; return {@code null} for vanilla behavior.
     */
    @Nullable
    default InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        return null;
    }

    /**
     * Handles location-aware player right-click interaction ({@code Entity#interactAt}) with the exact
     * entity-relative hit offset; return {@code null} to fall through to vanilla / {@link #onPlayerInteract}.
     */
    @Nullable
    default InteractionResult onPlayerInteractAt(Mob mob, Player player, Vec3 hitPos, InteractionHand hand) {
        return null;
    }

    /**
     * Returns a custom controlling passenger (e.g. for rideable non-horse flying mounts), or {@code null} for vanilla.
     */
    @Nullable
    default LivingEntity getCustomControllingPassenger(Mob mob) {
        return null;
    }

    /**
     * Runs each tick while ridden by a controlling player (rotation sync, no-gravity, fall-damage reset).
     */
    default void tickRiddenMount(Mob mob, Player rider, Vec3 travelVector) {
    }

    /**
     * Executes custom ridden travel physics (e.g. 3D flight). Return {@code true} to cancel vanilla travel.
     */
    default boolean handleRiddenTravel(Mob mob, Player rider, Vec3 travelVector) {
        return false;
    }

    /**
     * Returns {@code true} to prevent a Bee from losing its stinger and dying after stinging.
     */
    default boolean preventsBeeStingLoss(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} to prevent a Bee from trying to enter beehives.
     */
    default boolean preventsBeeHiveEntry(Mob mob) {
        return false;
    }

    /**
     * Intercepts {@code Bee.doHurtTarget}; return {@code null} for vanilla sting, or the attack result boolean.
     */
    @Nullable
    default Boolean handleCustomBeeAttack(Mob mob, Entity target) {
        return null;
    }

    /**
     * Returns {@code true} when this mob cannot be converted into a Tiny Bee by the Tiny Bee swarm aura.
     */
    default boolean isImmuneToTinyBeeConversion(Mob mob) {
        return false;
    }

    /**
     * Handles impact when a {@link LlamaSpit} fired by this mob hits an entity.
     * Return {@code true} to cancel vanilla spit hit processing.
     */
    default boolean onLlamaSpitHitEntity(Mob owner, LlamaSpit spit, Entity target) {
        return false;
    }

    /**
     * Intercepts {@code CaveSpider.doHurtTarget}; return {@code null} for vanilla bite, or the attack result boolean.
     */
    @Nullable
    default Boolean handleCustomCaveSpiderAttack(Mob mob, Entity target) {
        return null;
    }

    /**
     * Called each tick while a {@link LlamaSpit} fired by this mob is airborne.
     */
    default void onLlamaSpitTick(Mob owner, LlamaSpit spit) {
    }

    /**
     * Returns {@code true} when this mob is permanently silent across all entity sounds
     * (footsteps, ambient, hurt, swim, splash, fall, death, and fuse sounds).
     */
    default boolean isCompletelySilent(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when this mob must have zero visible presence on client and server
     * (model, shadow, name tag, fire animation, glowing outline, sprint/splash particles, stuck arrows/stingers).
     */
    default boolean hidesVisualPresence(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when all projectiles (arrows, spectral arrows, tridents, thrown potions,
     * fireballs, snowballs, etc.) must pass straight through this mob without colliding.
     */
    default boolean passesThroughProjectiles(Mob mob) {
        return false;
    }

    /**
     * Returns {@code true} when this mob is completely unaffected by all status effects and potions
     * (splash potions, lingering clouds, tipped arrows, and direct effect applications).
     */
    default boolean isImmuneToAllEffects(Mob mob) {
        return false;
    }

    /**
     * Pure side-effect-free invulnerability check for {@link Entity#isInvulnerableTo(DamageSource)}.
     */
    default boolean isInvulnerableToDamageSource(Mob mob, DamageSource source) {
        return false;
    }

    /**
     * Called from {@link Entity#thunderHit(ServerLevel, LightningBolt)}; return {@code true} to
     * consume the lightning strike and suppress vanilla fire/damage.
     */
    default boolean onStruckByLightning(Mob mob, ServerLevel level, LightningBolt lightning) {
        return false;
    }

    /**
     * Returns {@code true} when this mob must be protected from {@code phantom} Chicken
     * phantomization (for example, a custom-tamed modular pet/mount or the Phantom Chicken herself).
     */
    default boolean isProtectedFromPhantomization(Mob mob) {
        return false;
    }

    /**
     * Initializes synced visual fields ({@code moduleInt} / {@code actionFlags}) when a newly
     * spawned phantom takes this module's 3D model, variant, scale, and hitbox as a pure visual
     * disguise without running {@link #onAttach} or any server-side gameplay logic.
     */
    default void initPhantomVisualState(Mob mob) {
    }

    /**
     * Sanitizes {@code actionFlags} when converting an already-existing modular mob into a phantom,
     * clearing transient combat/eating/cutscene animation flags while preserving static visual bits
     * (such as remaining flasks, saddle, or immobile fat posture).
     */
    default byte sanitizePhantomVisualActionFlags(Mob mob, byte currentFlags) {
        return 0;
    }

    /**
     * Sanitizes {@code moduleInt} when converting an already-existing modular mob into a phantom,
     * preserving visual payload (growth eat count, cow role/variant, chest counts) while allowing
     * modules with transient entity-ID payloads (e.g. active cutscene victim ID) to clear them.
     */
    default int sanitizePhantomVisualModuleInt(Mob mob, int currentModuleInt) {
        return currentModuleInt;
    }
}
