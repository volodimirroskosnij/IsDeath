package io.github.volodimirroskosnij.isdeath.module.chicken.phantom;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.VariantHolder;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Server-side lifecycle controller for {@link PhantomChickenModule}:
 * smart 3-tier scanning (initial, movement-threshold, cluster-deduplicated periodic LOD)
 * and atomic modular-to-phantom replacement preserving vanilla appearance.
 */
public final class PhantomChickenController {

    private PhantomChickenController() {
    }

    static PhantomRuntimeState getOrCreateRuntimeState(Chicken chicken) {
        if (chicken instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof PhantomRuntimeState existing) {
                return existing;
            }
            PhantomRuntimeState created = new PhantomRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new PhantomRuntimeState();
    }

    public static void onAttach(Chicken chicken, CompoundTag state, boolean initialSpawn) {
        if (!(chicken.level() instanceof ServerLevel level)) {
            return;
        }
        // Phantom Chickens themselves can never be phantoms
        if (chicken instanceof IsDeathMobData data && data.isdeath$isPhantom()) {
            data.isdeath$setPhantomOwner(null);
        }
        PhantomChickenManager.registerPhantomChicken(level, chicken);
        PhantomRuntimeState runtime = getOrCreateRuntimeState(chicken);
        runtime.initialScanDone = false;
        runtime.lastScanTick = -1L;
        runtime.nextPeriodicScanTick = -1L;
        runtime.lastScanX = chicken.getX();
        runtime.lastScanY = chicken.getY();
        runtime.lastScanZ = chicken.getZ();
    }

    public static void tick(Chicken chicken, CompoundTag state) {
        if (!(chicken.level() instanceof ServerLevel level) || !chicken.isAlive() || chicken.isRemoved()) {
            return;
        }
        long gameTime = level.getGameTime();
        PhantomRuntimeState runtime = getOrCreateRuntimeState(chicken);

        // Tier 1: guaranteed one-time initial sweep on the first tick after spawn/load
        if (!runtime.initialScanDone) {
            runtime.initialScanDone = true;
            runtime.lastScanTick = gameTime;
            runtime.lastScanX = chicken.getX();
            runtime.lastScanY = chicken.getY();
            runtime.lastScanZ = chicken.getZ();
            runtime.nextPeriodicScanTick = gameTime
                    + PhantomChickenMath.PERIODIC_SCAN_INTERVAL_TICKS
                    + PhantomChickenMath.computeInitialScanStagger(chicken.getId());
            if (PhantomChickenManager.tryClaimClusterScan(
                    level, chicken.getId(), chicken.getX(), chicken.getY(), chicken.getZ(), gameTime, true)) {
                sweepExistingAnimals(level, chicken);
            }
            return;
        }

        // Tier 2: movement-triggered rescan when chicken has walked >= 16 blocks (rate-limited)
        double dx = chicken.getX() - runtime.lastScanX;
        double dy = chicken.getY() - runtime.lastScanY;
        double dz = chicken.getZ() - runtime.lastScanZ;
        boolean movedEnough = PhantomChickenMath.hasMovedEnoughForRescan(dx, dy, dz)
                && gameTime - runtime.lastScanTick >= PhantomChickenMath.MOVE_RESCAN_COOLDOWN_TICKS;

        boolean periodicDue = gameTime >= runtime.nextPeriodicScanTick;
        if (!movedEnough && !periodicDue) {
            return;
        }

        if (periodicDue) {
            runtime.nextPeriodicScanTick = gameTime + PhantomChickenMath.PERIODIC_SCAN_INTERVAL_TICKS;
            // LOD sleep: skip periodic 200x200 sweep if players are online and none is within 132 blocks
            if (!isAnyPlayerNearOrHeadless(level, chicken)) {
                return;
            }
        }

        runtime.lastScanTick = gameTime;
        runtime.lastScanX = chicken.getX();
        runtime.lastScanY = chicken.getY();
        runtime.lastScanZ = chicken.getZ();

        // Cluster deduplication: if another Phantom Chicken within 24 blocks just scanned, skip
        if (PhantomChickenManager.tryClaimClusterScan(
                level, chicken.getId(), chicken.getX(), chicken.getY(), chicken.getZ(), gameTime, movedEnough)) {
            sweepExistingAnimals(level, chicken);
        }
    }

    public static void onCleanup(Chicken chicken, CompoundTag state) {
        if (chicken.level() instanceof ServerLevel level) {
            PhantomChickenManager.onPhantomChickenUnloaded(level, chicken);
        }
    }

    public static void onPermanentRemoval(
            Chicken chicken,
            CompoundTag state,
            @Nullable DamageSource deathSource
    ) {
        if (chicken.level() instanceof ServerLevel level) {
            PhantomChickenManager.onPhantomChickenKilledOrDiscarded(level, chicken);
        }
    }

    private static boolean isAnyPlayerNearOrHeadless(ServerLevel level, Chicken chicken) {
        List<ServerPlayer> players = level.players();
        int size = players.size();
        if (size == 0) {
            return true;
        }
        double cx = chicken.getX();
        double cy = chicken.getY();
        double cz = chicken.getZ();
        for (int i = 0; i < size; i++) {
            ServerPlayer player = players.get(i);
            if (!player.isAlive() || player.isRemoved()) {
                continue;
            }
            double dx = player.getX() - cx;
            double dy = player.getY() - cy;
            double dz = player.getZ() - cz;
            if (PhantomChickenMath.isWithinPlayerWakeSqr(dx * dx + dy * dy + dz * dz)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code true} when a player right-click interaction on a phantom mob attempts to farm,
     * capture, feed/breed, tame, dye, saddle, leash, name-tag, or mount it, causing the illusion
     * to dispel silently without consuming the player's item or dropping loot.
     */
    public static boolean shouldVanishOnPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.is(Items.SHEARS)
                || stack.is(Items.BUCKET)
                || stack.is(Items.WATER_BUCKET)
                || stack.is(Items.MILK_BUCKET)
                || stack.is(Items.BOWL)
                || stack.is(Items.LEAD)
                || stack.is(Items.NAME_TAG)
                || stack.is(Items.SADDLE)
                || stack.getItem() instanceof DyeItem) {
            return true;
        }
        if (mob instanceof Animal animal && animal.isFood(stack)) {
            MobModule visual = ModuleRegistry.getVisualModule(mob);
            if (visual == null || !visual.preventsBreeding(mob)) {
                return true;
            }
        }
        if (mob instanceof TamableAnimal
                && (stack.is(Items.BONE)
                || stack.is(Items.COD)
                || stack.is(Items.SALMON)
                || stack.is(Items.WHEAT_SEEDS)
                || stack.is(Items.MELON_SEEDS)
                || stack.is(Items.PUMPKIN_SEEDS)
                || stack.is(Items.BEETROOT_SEEDS)
                || stack.is(Items.TORCHFLOWER_SEEDS)
                || stack.is(Items.PITCHER_POD)
                || stack.is(Items.COOKIE))) {
            return true;
        }
        if (mob instanceof Dolphin && (stack.is(Items.COD) || stack.is(Items.SALMON))) {
            return true;
        }
        if (mob instanceof AbstractHorse
                && (stack.isEmpty()
                || stack.is(Items.WHEAT)
                || stack.is(Items.SUGAR)
                || stack.is(Items.HAY_BLOCK)
                || stack.is(Items.APPLE)
                || stack.is(Items.GOLDEN_CARROT)
                || stack.is(Items.GOLDEN_APPLE)
                || stack.is(Items.ENCHANTED_GOLDEN_APPLE))) {
            return true;
        }
        if (mob instanceof Bee && stack.is(Items.CHEST)) {
            return true;
        }
        return mob instanceof Saddleable && stack.isEmpty();
    }

    private static void sweepExistingAnimals(ServerLevel level, Chicken scanner) {
        double cx = scanner.getX();
        double cy = scanner.getY();
        double cz = scanner.getZ();
        double searchRadius = PhantomChickenManager.hasClusterNeighbor(level, scanner)
                ? PhantomChickenMath.EFFECT_RADIUS + PhantomChickenMath.CLUSTER_DEDUP_RADIUS
                : PhantomChickenMath.EFFECT_RADIUS;
        double minY = Math.max(level.getMinBuildHeight(), cy - searchRadius);
        double maxY = Math.min(level.getMaxBuildHeight(), cy + searchRadius);
        AABB box = new AABB(
                cx - searchRadius, minY, cz - searchRadius,
                cx + searchRadius, maxY, cz + searchRadius
        );

        List<Mob> candidates = level.getEntitiesOfClass(
                Mob.class,
                box,
                mob -> !PhantomChickenManager.isPhantom(mob)
                        && PhantomChickenMath.isEligibleForPhantomization(mob)
        );

        for (int i = 0, size = candidates.size(); i < size; i++) {
            Mob candidate = candidates.get(i);
            if (PhantomChickenManager.isPhantom(candidate)) {
                continue;
            }
            // Assign deterministically to the closest live Phantom Chicken in range (prevents cluster conflicts)
            UUID ownerUuid = PhantomChickenManager.findNearestOwner(
                    level, candidate.getX(), candidate.getY(), candidate.getZ(), candidate
            );
            if (ownerUuid == null) {
                continue;
            }
            if (PhantomChickenManager.hasActiveNonStubModule(candidate)) {
                PhantomChickenManager.queueModularReplacement(level, candidate, ownerUuid);
            } else {
                if (candidate instanceof IsDeathMobData data) {
                    data.isdeath$setRolled(true);
                    data.isdeath$setModuleId(null);
                    data.isdeath$setAiApplied(true);
                }
                PhantomChickenManager.attachPhantomInPlace(level, candidate, ownerUuid);
            }
        }
    }

    /**
     * Atomically replaces an existing modular animal with a clean phantom of the same
     * {@link net.minecraft.world.entity.EntityType}, stripping all modular abilities, attributes,
     * custom AI, and status effects while preserving its exact 3D model, variant, growth stage,
     * and hitbox dimensions as a pure visual disguise.
     */
    static void replaceModularAnimalWithPhantom(ServerLevel level, Mob oldMob, UUID ownerUuid) {
        Entity created = oldMob.getType().create(level);
        if (!(created instanceof Mob fresh)) {
            if (created != null) {
                created.discard();
            }
            return;
        }

        String visualId = null;
        int visualInt = 0;
        byte visualFlags = 0;
        if (oldMob instanceof IsDeathMobData oldData) {
            MobModule oldModule = ModuleRegistry.getActiveModule(oldMob);
            if (oldModule != null && !oldModule.getId().contains(".stub.")) {
                visualId = oldModule.getId();
                visualInt = oldModule.sanitizePhantomVisualModuleInt(oldMob, oldData.isdeath$getModuleInt());
                visualFlags = oldModule.sanitizePhantomVisualActionFlags(oldMob, oldData.isdeath$getActionFlags());
            }
            if (oldModule != null) {
                oldModule.onCleanup(oldMob, oldData.isdeath$getModuleState());
            }
        }

        fresh.moveTo(oldMob.getX(), oldMob.getY(), oldMob.getZ(), oldMob.getYRot(), oldMob.getXRot());
        fresh.setYHeadRot(oldMob.getYHeadRot());
        fresh.setYBodyRot(oldMob.yBodyRot);
        fresh.setDeltaMovement(oldMob.getDeltaMovement());
        copyVanillaAppearance(oldMob, fresh);

        if (fresh instanceof IsDeathMobData freshData) {
            freshData.isdeath$setRolled(true);
            freshData.isdeath$setModuleId(null);
            freshData.isdeath$setAiApplied(true);
            freshData.isdeath$setPhantomOwner(ownerUuid);
            if (visualId != null) {
                freshData.isdeath$setPhantomVisualDisguise(visualId, visualInt, visualFlags);
            }
        }

        if (oldMob.isVehicle()) {
            oldMob.ejectPassengers();
        }
        if (oldMob.isPassenger()) {
            oldMob.stopRiding();
        }
        oldMob.discard();
        level.addFreshEntity(fresh);
    }

    /**
     * Applies a pure visual disguise (3D model, variant, scale, hitbox) from {@code visualModule}
     * onto a newly spawned phantom without executing {@link MobModule#onAttach} or any modular gameplay logic.
     */
    static void applyNewPhantomVisualDisguise(Mob mob, @Nullable MobModule visualModule) {
        if (visualModule == null
                || visualModule.getId().contains(".stub.")
                || !visualModule.supports(mob)
                || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        visualModule.initPhantomVisualState(mob);
        int visualInt = visualModule.sanitizePhantomVisualModuleInt(mob, data.isdeath$getModuleInt());
        byte visualFlags = visualModule.sanitizePhantomVisualActionFlags(mob, data.isdeath$getActionFlags());
        data.isdeath$getModuleState().getAllKeys().clear();
        data.isdeath$setRuntimeData(null);
        data.isdeath$setPhantomVisualDisguise(visualModule.getId(), visualInt, visualFlags);
    }

    private static void copyVanillaAppearance(Mob oldMob, Mob fresh) {
        if (oldMob instanceof AgeableMob oldAge && fresh instanceof AgeableMob freshAge) {
            freshAge.setAge(oldAge.getAge());
        }
        if (oldMob instanceof Sheep oldSheep && fresh instanceof Sheep freshSheep) {
            freshSheep.setColor(oldSheep.getColor());
            freshSheep.setSheared(oldSheep.isSheared());
        }
        copyVariantIfSupported(oldMob, fresh);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void copyVariantIfSupported(Mob oldMob, Mob fresh) {
        if (oldMob instanceof VariantHolder oldHolder
                && fresh instanceof VariantHolder freshHolder
                && oldMob.getClass() == fresh.getClass()) {
            Object variant = oldHolder.getVariant();
            if (variant != null) {
                freshHolder.setVariant(variant);
            }
        }
    }
}
