package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Core server gameplay controller for {@link MagnetChickenModule}:
 * manages Red + Blue pair spawning, iron-ingot taming and healing, {@code Shift + Right-Click}
 * head mounting, paired lightning invulnerability, paired death propagation, and O(1) coordinate syncing.
 */
public final class MagnetChickenController {

    public static final String TAG_PAIR_ID = "pairId";
    public static final String TAG_POLE = "pole";
    public static final String TAG_TAMED = "tamed";
    public static final String TAG_OWNER_UUID = "ownerUuid";
    public static final String TAG_CHARGED = "charged";
    public static final String TAG_PENDING_PARTNER = "pendingPartner";

    private static final long TRACK_INTERVAL_TICKS = 5L;

    private MagnetChickenController() {
    }

    public static boolean isMobMagnetChicken(Chicken chicken) {
        return ModuleRegistry.getActiveModule(chicken) instanceof MagnetChickenModule;
    }

    static MagnetRuntimeState getOrCreateRuntimeState(Chicken chicken) {
        if (chicken instanceof IsDeathMobData data) {
            Object existing = data.isdeath$getRuntimeData();
            if (existing instanceof MagnetRuntimeState runtime) {
                return runtime;
            }
            MagnetRuntimeState created = new MagnetRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new MagnetRuntimeState();
    }

    @Nullable
    public static UUID getPairId(Chicken chicken) {
        if (chicken instanceof IsDeathMobData data) {
            MagnetRuntimeState rt = getOrCreateRuntimeState(chicken);
            if (rt.pairId != null) {
                return rt.pairId;
            }
            CompoundTag state = data.isdeath$getModuleState();
            if (state.hasUUID(TAG_PAIR_ID)) {
                rt.pairId = state.getUUID(TAG_PAIR_ID);
                return rt.pairId;
            }
        }
        return null;
    }

    static UUID ensurePairId(Chicken chicken, CompoundTag state, MagnetRuntimeState runtime) {
        if (runtime.pairId != null) {
            return runtime.pairId;
        }
        if (state.hasUUID(TAG_PAIR_ID)) {
            runtime.pairId = state.getUUID(TAG_PAIR_ID);
            return runtime.pairId;
        }
        UUID created = UUID.randomUUID();
        state.putUUID(TAG_PAIR_ID, created);
        runtime.pairId = created;
        return created;
    }

    static MagnetPole getPoleFromTag(CompoundTag state, MagnetRuntimeState runtime) {
        MagnetPole pole = MagnetPole.fromId(state.getByte(TAG_POLE));
        runtime.pole = pole;
        return pole;
    }

    public static boolean isOwner(CompoundTag state, Player player) {
        if (!state.getBoolean(TAG_TAMED)) {
            return false;
        }
        return state.hasUUID(TAG_OWNER_UUID) && state.getUUID(TAG_OWNER_UUID).equals(player.getUUID());
    }

    @Nullable
    public static ServerPlayer findOnlineOwnerInLevel(ServerLevel level, Chicken chicken) {
        if (!(chicken instanceof IsDeathMobData data)) {
            return null;
        }
        CompoundTag state = data.isdeath$getModuleState();
        if (!state.getBoolean(TAG_TAMED) || !state.hasUUID(TAG_OWNER_UUID)) {
            return null;
        }
        UUID ownerUuid = state.getUUID(TAG_OWNER_UUID);
        Player found = level.getPlayerByUUID(ownerUuid);
        if (found instanceof ServerPlayer serverPlayer
                && serverPlayer.isAlive()
                && !serverPlayer.isRemoved()
                && !serverPlayer.isSpectator()) {
            return serverPlayer;
        }
        return null;
    }

    public static boolean isOwnerOffline(ServerLevel level, Chicken chicken) {
        if (!(chicken instanceof IsDeathMobData data)) {
            return false;
        }
        CompoundTag state = data.isdeath$getModuleState();
        if (!state.getBoolean(TAG_TAMED) || !state.hasUUID(TAG_OWNER_UUID)) {
            return false;
        }
        UUID ownerUuid = state.getUUID(TAG_OWNER_UUID);
        return level.getServer().getPlayerList().getPlayer(ownerUuid) == null;
    }

    public static boolean isDyingFromPairLink(Chicken chicken) {
        return chicken instanceof IsDeathMobData data
                && data.isdeath$getRuntimeData() instanceof MagnetRuntimeState rt
                && rt.dyingFromPairLink;
    }

    /**
     * Pre-configures a newly created {@link Chicken} as a specific half of an existing {@code pairId}
     * before attaching {@link MagnetChickenModule} (used for partner spawning and head restoration).
     */
    public static void preConfigureMember(
            Chicken chicken,
            UUID pairId,
            MagnetPole pole,
            boolean tamed,
            @Nullable UUID ownerUuid,
            boolean charged
    ) {
        if (!(chicken instanceof IsDeathMobData data)) {
            return;
        }
        CompoundTag state = data.isdeath$getModuleState();
        state.putUUID(TAG_PAIR_ID, pairId);
        state.putByte(TAG_POLE, (byte) pole.getId());
        state.putBoolean(TAG_TAMED, tamed);
        if (ownerUuid != null) {
            state.putUUID(TAG_OWNER_UUID, ownerUuid);
        }
        state.putBoolean(TAG_CHARGED, charged);
        state.putBoolean(TAG_PENDING_PARTNER, false);
        data.isdeath$setActionFlags(MagnetChickenMath.packActionFlags(pole, tamed, charged, false));
    }

    public static void onAttach(Chicken chicken, CompoundTag state, boolean initialSpawn) {
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        if (!state.hasUUID(TAG_PAIR_ID)) {
            UUID pairId = UUID.randomUUID();
            state.putUUID(TAG_PAIR_ID, pairId);
            state.putByte(TAG_POLE, (byte) MagnetPole.RED.getId());
            if (initialSpawn) {
                state.putBoolean(TAG_PENDING_PARTNER, true);
            }
        }
        runtime.pairId = state.getUUID(TAG_PAIR_ID);
        runtime.pole = MagnetPole.fromId(state.getByte(TAG_POLE));
        runtime.pendingPartnerSpawn = state.getBoolean(TAG_PENDING_PARTNER);
        runtime.mountingToHead = false;
        runtime.dyingFromPairLink = false;

        if (chicken.level() instanceof ServerLevel level) {
            MagnetPairWorldState worldState = MagnetPairWorldState.get(level);
            if (worldState.isPairCharged(runtime.pairId) && !state.getBoolean(TAG_CHARGED)) {
                state.putBoolean(TAG_CHARGED, true);
            }
            if (!worldState.isPairDead(runtime.pairId)) {
                recordWorldPosition(level, chicken, state, runtime);
            }
        }

        chicken.eggTime = MagnetChickenMath.SUPPRESSED_EGG_TIME;
        syncActionFlags(chicken, state, runtime, false);
    }

    public static void tick(Chicken chicken, CompoundTag state) {
        if (!(chicken.level() instanceof ServerLevel level) || !chicken.isAlive()) {
            return;
        }
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        UUID pairId = ensurePairId(chicken, state, runtime);
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);

        // Enforce paired death even if partner died while this chicken's chunk was unloaded
        if (worldState.isPairDead(pairId)) {
            killFromPairLink(level, chicken);
            return;
        }

        // Complete initial pair spawn on first live tick (never during chunk generation)
        if (runtime.pendingPartnerSpawn) {
            runtime.pendingPartnerSpawn = false;
            state.putBoolean(TAG_PENDING_PARTNER, false);
            spawnPairedPartner(level, chicken, pairId, runtime.pole.opposite(), state.getBoolean(TAG_CHARGED));
        }

        // Sync delayed lightning charge if partner was struck while this chunk was unloaded
        if (!state.getBoolean(TAG_CHARGED) && worldState.isPairCharged(pairId)) {
            applyChargedLocally(level, chicken, state);
        }

        // Suppress egg laying unconditionally
        if (chicken.eggTime <= 20) {
            chicken.eggTime = MagnetChickenMath.SUPPRESSED_EGG_TIME;
        }

        // Periodically publish live world coordinates to MagnetPairWorldState for HUD arrow tracking
        long gameTime = level.getGameTime();
        boolean moved = Double.isNaN(runtime.lastTrackedX)
                || chicken.distanceToSqr(runtime.lastTrackedX, runtime.lastTrackedY, runtime.lastTrackedZ) > 0.0625;
        if (moved || gameTime - runtime.lastTrackedTick >= TRACK_INTERVAL_TICKS) {
            runtime.lastTrackedTick = gameTime;
            recordWorldPosition(level, chicken, state, runtime);
        }

        boolean flying = !chicken.onGround() && chicken.getDeltaMovement().y < -0.02;
        syncActionFlags(chicken, state, runtime, flying);
    }

    public static void onBeforeSave(Chicken chicken, CompoundTag state) {
        if (chicken.level() instanceof ServerLevel level && chicken.isAlive()) {
            MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
            if (!runtime.mountingToHead && !runtime.dyingFromPairLink) {
                recordWorldPosition(level, chicken, state, runtime);
            }
        }
    }

    public static void onPermanentRemoval(Chicken chicken, CompoundTag state, @Nullable DamageSource deathSource) {
        if (deathSource == null || !(chicken.level() instanceof ServerLevel level)) {
            return;
        }
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        if (runtime.mountingToHead || runtime.dyingFromPairLink) {
            return;
        }
        UUID pairId = getPairId(chicken);
        if (pairId != null) {
            MagnetHeadManager.propagatePairDeath(level.getServer(), pairId, chicken.getUUID());
        }
    }

    @Nullable
    public static InteractionResult handleInteract(
            Chicken chicken,
            Player player,
            InteractionHand hand,
            CompoundTag state
    ) {
        ItemStack stack = player.getItemInHand(hand);

        // 1. Iron Ingot: 100% taming when wild, or +1 heart (+2 HP) healing when tamed & wounded
        if (stack.is(Items.IRON_INGOT)) {
            if (!state.getBoolean(TAG_TAMED)) {
                if (!chicken.level().isClientSide && chicken.level() instanceof ServerLevel level) {
                    if (!player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                    tameChicken(level, chicken, state, player);
                }
                return InteractionResult.sidedSuccess(chicken.level().isClientSide);
            }
            if (chicken.getHealth() < chicken.getMaxHealth()) {
                if (!chicken.level().isClientSide && chicken.level() instanceof ServerLevel level) {
                    if (!player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                    chicken.heal(MagnetChickenMath.IRON_HEAL_AMOUNT);
                    MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
                    recordWorldPosition(level, chicken, state, runtime);
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                            chicken.getX(), chicken.getY() + 0.35, chicken.getZ(),
                            6, 0.2, 0.15, 0.2, 0.05);
                    level.playSound(null, chicken.getX(), chicken.getY(), chicken.getZ(),
                            SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.7f, 1.35f);
                }
                return InteractionResult.sidedSuccess(chicken.level().isClientSide);
            }
            return InteractionResult.CONSUME;
        }

        // 2. Shift + Right-Click with empty hand on own tamed Magnet Chicken -> mount onto head
        if (player.isShiftKeyDown() && stack.isEmpty() && state.getBoolean(TAG_TAMED)) {
            if (!isOwner(state, player)) {
                return InteractionResult.PASS;
            }
            if (!chicken.level().isClientSide && player instanceof ServerPlayer serverPlayer) {
                return MagnetHeadManager.tryMountOnHead(serverPlayer, chicken, state)
                        ? InteractionResult.CONSUME
                        : InteractionResult.FAIL;
            }
            return InteractionResult.sidedSuccess(chicken.level().isClientSide);
        }

        // 3. Block vanilla seed feeding / breeding
        if (chicken.isFood(stack)) {
            return InteractionResult.PASS;
        }

        return null;
    }

    public static boolean onStruckByLightning(
            Chicken chicken,
            ServerLevel level,
            LightningBolt lightning,
            CompoundTag state
    ) {
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        UUID pairId = ensurePairId(chicken, state, runtime);
        applyChargedLocally(level, chicken, state);
        MagnetHeadManager.propagatePairCharge(level.getServer(), pairId, chicken.getUUID());
        return true;
    }

    static void applyChargedLocally(ServerLevel level, Chicken chicken, CompoundTag state) {
        boolean newlyCharged = !state.getBoolean(TAG_CHARGED);
        state.putBoolean(TAG_CHARGED, true);
        chicken.clearFire();
        chicken.removeAllEffects();
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        syncActionFlags(chicken, state, runtime, !chicken.onGround() && chicken.getDeltaMovement().y < -0.02);
        if (newlyCharged) {
            MagnetHeadManager.playChargeEffects(level, chicken.getX(), chicken.getY() + 0.35, chicken.getZ());
        }
    }

    static void killFromPairLink(ServerLevel level, Chicken chicken) {
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        if (runtime.dyingFromPairLink || !chicken.isAlive()) {
            return;
        }
        runtime.dyingFromPairLink = true;
        level.sendParticles(ParticleTypes.POOF,
                chicken.getX(), chicken.getY() + 0.25, chicken.getZ(),
                8, 0.2, 0.15, 0.2, 0.04);
        chicken.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        if (chicken.isAlive()) {
            chicken.setHealth(0.0f);
            chicken.die(level.damageSources().genericKill());
            chicken.discard();
        }
    }

    @Nullable
    static Chicken spawnRestoredFromHead(ServerLevel level, ServerPlayer owner, MagnetHeadSnapshot head) {
        Chicken chicken = EntityType.CHICKEN.create(level);
        if (chicken == null) {
            return null;
        }
        Vec3 pos = MagnetHeadManager.findSafeDismountPos(level, owner);
        chicken.setUUID(head.chickenUuid());
        chicken.moveTo(pos.x, pos.y, pos.z, owner.getYRot(), 0.0f);
        chicken.resetFallDistance();
        chicken.setDeltaMovement(Vec3.ZERO);
        if (head.customNameJson() != null && !head.customNameJson().isEmpty()) {
            Component name = Component.Serializer.fromJson(head.customNameJson());
            if (name != null) {
                chicken.setCustomName(name);
            }
        }
        preConfigureMember(chicken, head.pairId(), head.pole(), true, owner.getUUID(), head.charged());
        MobModuleSpawnService.spawnWithExplicitModule(chicken, level, ModuleRegistry.get(MagnetChickenModule.ID));
        float clampedHp = Math.max(1.0f, Math.min(head.health(), chicken.getMaxHealth()));
        chicken.setHealth(clampedHp);
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        if (chicken instanceof IsDeathMobData data) {
            recordWorldPosition(level, chicken, data.isdeath$getModuleState(), runtime);
        }
        return chicken;
    }

    private static void tameChicken(ServerLevel level, Chicken chicken, CompoundTag state, Player owner) {
        state.putBoolean(TAG_TAMED, true);
        state.putUUID(TAG_OWNER_UUID, owner.getUUID());
        chicken.setPersistenceRequired();
        MagnetRuntimeState runtime = getOrCreateRuntimeState(chicken);
        recordWorldPosition(level, chicken, state, runtime);
        syncActionFlags(chicken, state, runtime, false);
        level.sendParticles(ParticleTypes.HEART,
                chicken.getX(), chicken.getY() + 0.4, chicken.getZ(),
                7, 0.25, 0.2, 0.25, 0.05);
        level.playSound(null, chicken.getX(), chicken.getY(), chicken.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.85f, 1.35f);
    }

    @Nullable
    private static Chicken spawnPairedPartner(
            ServerLevel level,
            Chicken primary,
            UUID pairId,
            MagnetPole partnerPole,
            boolean charged
    ) {
        Chicken partner = EntityType.CHICKEN.create(level);
        if (partner == null) {
            return null;
        }
        double angle = primary.getRandom().nextDouble() * Math.PI * 2.0;
        double px = primary.getX() + Math.cos(angle) * 1.1;
        double pz = primary.getZ() + Math.sin(angle) * 1.1;
        partner.moveTo(px, primary.getY(), pz, primary.getYRot(), 0.0f);
        preConfigureMember(partner, pairId, partnerPole, false, null, charged);
        MobModuleSpawnService.spawnWithExplicitModule(partner, level, ModuleRegistry.get(MagnetChickenModule.ID));
        return partner;
    }

    private static void recordWorldPosition(
            ServerLevel level,
            Chicken chicken,
            CompoundTag state,
            MagnetRuntimeState runtime
    ) {
        UUID pairId = ensurePairId(chicken, state, runtime);
        MagnetPole pole = getPoleFromTag(state, runtime);
        boolean tamed = state.getBoolean(TAG_TAMED);
        UUID ownerUuid = state.hasUUID(TAG_OWNER_UUID) ? state.getUUID(TAG_OWNER_UUID) : null;
        String customNameJson = chicken.hasCustomName()
                ? Component.Serializer.toJson(chicken.getCustomName())
                : null;
        runtime.lastTrackedX = chicken.getX();
        runtime.lastTrackedY = chicken.getY();
        runtime.lastTrackedZ = chicken.getZ();
        MagnetPairWorldState.get(level).upsertWorldPole(
                pairId,
                pole,
                chicken.getUUID(),
                tamed,
                ownerUuid,
                level.dimension(),
                chicken.getX(),
                chicken.getY() + chicken.getBbHeight() * 0.5,
                chicken.getZ(),
                chicken.getHealth(),
                customNameJson
        );
    }

    private static void syncActionFlags(
            Chicken chicken,
            CompoundTag state,
            MagnetRuntimeState runtime,
            boolean flying
    ) {
        if (chicken instanceof IsDeathMobData data) {
            MagnetPole pole = getPoleFromTag(state, runtime);
            boolean tamed = state.getBoolean(TAG_TAMED);
            boolean charged = state.getBoolean(TAG_CHARGED);
            byte packed = MagnetChickenMath.packActionFlags(pole, tamed, charged, flying);
            if (packed != runtime.lastSyncedFlags) {
                runtime.lastSyncedFlags = packed;
                data.isdeath$setActionFlags(packed);
            }
        }
    }
}
