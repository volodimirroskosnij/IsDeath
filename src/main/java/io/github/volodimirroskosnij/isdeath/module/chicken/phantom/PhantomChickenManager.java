package io.github.volodimirroskosnij.isdeath.module.chicken.phantom;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Chicken;
import org.jetbrains.annotations.Nullable;

/**
 * High-performance per-level registry and coordinator for {@code phantom} Chickens and their
 * bound phantom animals:
 * <ul>
 *   <li>{@code O(1)} volatile fast-path exit when no Phantom Chickens are loaded</li>
 *   <li>{@code O(1)} swap-remove {@link OwnerBucket} tracking (zero {@code O(K^2)} fish/bat despawn overhead)</li>
 *   <li>{@code O(C)} zero-allocation new-spawn interception in {@code ENTITY_LOAD}</li>
 *   <li>24-block cluster scan deduplication so stacked Phantom Chickens share a single sweep</li>
 *   <li>Budgeted ({@value PhantomChickenMath#MAX_MODULAR_REPLACEMENTS_PER_TICK}/tick) modular replacement queue</li>
 *   <li>Cached {@link PhantomWorldState} for instant unloaded-chunk orphan cleanup on reload</li>
 * </ul>
 */
public final class PhantomChickenManager {

    private static final int MAX_SCAN_STAMPS = 24;

    private static final class OwnerBucket {
        final ArrayList<Mob> phantoms = new ArrayList<>(16);
        final Reference2IntOpenHashMap<Mob> indexByMob = new Reference2IntOpenHashMap<>(16);

        OwnerBucket() {
            this.indexByMob.defaultReturnValue(-1);
        }

        void add(Mob mob) {
            if (this.indexByMob.containsKey(mob)) {
                return;
            }
            this.indexByMob.put(mob, this.phantoms.size());
            this.phantoms.add(mob);
        }

        boolean remove(Mob mob) {
            int idx = this.indexByMob.removeInt(mob);
            if (idx < 0) {
                return false;
            }
            int lastIdx = this.phantoms.size() - 1;
            Mob last = this.phantoms.remove(lastIdx);
            if (idx < lastIdx) {
                this.phantoms.set(idx, last);
                this.indexByMob.put(last, idx);
            }
            return true;
        }

        int size() {
            return this.phantoms.size();
        }

        boolean isEmpty() {
            return this.phantoms.isEmpty();
        }

        void clearAndDiscardAll() {
            if (this.phantoms.isEmpty()) {
                return;
            }
            List<Mob> snapshot = new ArrayList<>(this.phantoms);
            this.phantoms.clear();
            this.indexByMob.clear();
            for (int i = snapshot.size() - 1; i >= 0; i--) {
                Mob phantom = snapshot.get(i);
                if (phantom != null && !phantom.isRemoved()) {
                    clearPhantomMarker(phantom);
                    if (phantom.isVehicle()) {
                        phantom.ejectPassengers();
                    }
                    if (phantom.isPassenger()) {
                        phantom.stopRiding();
                    }
                    phantom.discard();
                }
            }
        }
    }

    private static final class ScanStamp {
        final int scannerId;
        final double x;
        final double y;
        final double z;
        final long tick;

        ScanStamp(int scannerId, double x, double y, double z, long tick) {
            this.scannerId = scannerId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.tick = tick;
        }
    }

    private record PendingModularReplacement(Mob mob, UUID ownerUuid) {
    }

    static final class LevelPhantomState {
        final ServerLevel level;
        final PhantomWorldState savedState;
        final ArrayList<Chicken> loadedChickens = new ArrayList<>(4);
        final Object2ObjectOpenHashMap<UUID, OwnerBucket> phantomsByOwner = new Object2ObjectOpenHashMap<>();
        final ArrayDeque<PendingModularReplacement> pendingReplacements = new ArrayDeque<>();
        final ReferenceOpenHashSet<Mob> queuedReplacements = new ReferenceOpenHashSet<>();
        final ArrayList<ScanStamp> recentScans = new ArrayList<>(8);

        LevelPhantomState(ServerLevel level) {
            this.level = level;
            this.savedState = PhantomWorldState.get(level);
        }
    }

    private static final Map<ServerLevel, LevelPhantomState> STATES = new WeakHashMap<>();
    private static volatile int globalLoadedChickenCount;

    private PhantomChickenManager() {
    }

    public static boolean isPhantom(@Nullable Entity entity) {
        return entity instanceof Mob mob
                && mob instanceof IsDeathMobData data
                && data.isdeath$isPhantom();
    }

    @Nullable
    public static UUID getPhantomOwner(@Nullable Entity entity) {
        if (entity instanceof Mob mob && mob instanceof IsDeathMobData data && data.isdeath$isPhantom()) {
            return data.isdeath$getPhantomOwner();
        }
        return null;
    }

    public static synchronized int getLoadedPhantomCount(ServerLevel level, @Nullable UUID ownerUuid) {
        if (ownerUuid == null) {
            return 0;
        }
        LevelPhantomState state = STATES.get(level);
        if (state == null) {
            return 0;
        }
        OwnerBucket bucket = state.phantomsByOwner.get(ownerUuid);
        return bucket == null ? 0 : bucket.size();
    }

    public static synchronized int getTotalLoadedPhantomCount(ServerLevel level) {
        LevelPhantomState state = STATES.get(level);
        if (state == null) {
            return 0;
        }
        int total = 0;
        for (OwnerBucket bucket : state.phantomsByOwner.values()) {
            total += bucket.size();
        }
        return total;
    }

    public static synchronized boolean isOwnerAliveInWorldState(ServerLevel level, @Nullable UUID ownerUuid) {
        if (ownerUuid == null) {
            return false;
        }
        return getOrCreateStateLocked(level).savedState.isAlive(ownerUuid);
    }

    public static synchronized void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            LevelPhantomState removed = STATES.remove(level);
            if (removed != null) {
                globalLoadedChickenCount = Math.max(0, globalLoadedChickenCount - removed.loadedChickens.size());
                removed.loadedChickens.clear();
                removed.phantomsByOwner.clear();
                removed.pendingReplacements.clear();
                removed.queuedReplacements.clear();
                removed.recentScans.clear();
            }
        }
        if (STATES.isEmpty()) {
            globalLoadedChickenCount = 0;
        }
    }

    static synchronized void registerPhantomChicken(ServerLevel level, Chicken chicken) {
        LevelPhantomState state = getOrCreateStateLocked(level);
        state.savedState.markAlive(chicken.getUUID());
        for (int i = state.loadedChickens.size() - 1; i >= 0; i--) {
            if (state.loadedChickens.get(i) == chicken) {
                return;
            }
        }
        state.loadedChickens.add(chicken);
        globalLoadedChickenCount++;
    }

    static synchronized void onPhantomChickenUnloaded(ServerLevel level, Chicken chicken) {
        LevelPhantomState state = STATES.get(level);
        if (state == null) {
            return;
        }
        removeLoadedChickenLocked(state, chicken);
    }

    static void onPhantomChickenKilledOrDiscarded(ServerLevel level, Chicken chicken) {
        UUID ownerUuid = chicken.getUUID();
        OwnerBucket bucketToDiscard;
        synchronized (PhantomChickenManager.class) {
            LevelPhantomState state = getOrCreateStateLocked(level);
            removeLoadedChickenLocked(state, chicken);
            state.savedState.markDead(ownerUuid);
            bucketToDiscard = state.phantomsByOwner.remove(ownerUuid);
            if (!state.pendingReplacements.isEmpty()) {
                state.pendingReplacements.removeIf(entry -> {
                    if (entry.ownerUuid().equals(ownerUuid)) {
                        state.queuedReplacements.remove(entry.mob());
                        return true;
                    }
                    return false;
                });
            }
        }
        if (bucketToDiscard != null) {
            bucketToDiscard.clearAndDiscardAll();
        }
    }

    /**
     * Handles {@code ENTITY_LOAD} for both returning phantoms (auto-discarding orphans whose owner
     * died while their chunk was unloaded) and newly spawning eligible animals within 100 blocks
     * of a live Phantom Chicken.
     *
     * @return {@code true} if the entity was fully handled as a phantom (or discarded orphan) and
     *         must skip normal module rolling/attaching.
     */
    public static boolean tryHandleEntityLoad(ServerLevel level, Mob mob) {
        if (!(mob instanceof IsDeathMobData data)) {
            return false;
        }

        // Fast path 1 (~0.5 ns): already marked phantom (chunk reload, restart, or fresh replacement)
        if (data.isdeath$isPhantom()) {
            UUID ownerUuid = data.isdeath$getPhantomOwner();
            boolean alive;
            synchronized (PhantomChickenManager.class) {
                LevelPhantomState state = getOrCreateStateLocked(level);
                alive = state.savedState.isAlive(ownerUuid);
                if (alive && ownerUuid != null) {
                    registerPhantomMobLocked(state, ownerUuid, mob);
                }
            }
            if (!alive) {
                clearPhantomMarker(mob);
                mob.discard();
            }
            return true;
        }

        // Fast path 2 (~1 ns): zero live Phantom Chickens anywhere -> zero overhead for all normal mobs
        if (globalLoadedChickenCount == 0) {
            return false;
        }

        // Phantom Chickens themselves are never turned into phantoms
        if (PhantomChickenModule.isPhantomChicken(mob)) {
            return false;
        }

        // Unrolled animals with registered modules (Cow, Sheep, Bee, Llama, Camel, Cat, Chicken,
        // and any future modular animals) run the normal module roll first so natural Phantom Chickens
        // can still spawn and newly spawned phantoms inherit their rolled 3D model, variant, and hitbox
        if (!data.isdeath$isRolled() && !ModuleRegistry.getSupportedModules(mob).isEmpty()) {
            return false;
        }

        if (!PhantomChickenMath.isEligibleForPhantomization(mob)) {
            return false;
        }

        UUID ownerUuid = findNearestOwner(level, mob.getX(), mob.getY(), mob.getZ(), mob);
        if (ownerUuid == null) {
            return false;
        }

        // Brand-new module-less animal (Pig, Squid, Bat, etc.) or already-rolled vanilla/stub animal:
        // flip in-place immediately with zero extra allocation
        if (!hasActiveNonStubModule(mob)) {
            data.isdeath$setRolled(true);
            data.isdeath$setModuleId(null);
            data.isdeath$setAiApplied(true);
            attachPhantomInPlace(level, mob, ownerUuid);
            return true;
        }

        // Restored already-modular animal loading into an active zone: defer replacement to END_WORLD_TICK
        queueModularReplacement(level, mob, ownerUuid);
        return false;
    }

    /**
     * Called right after a newly spawning animal rolls {@code none} in {@code MobModuleSpawnService}:
     * if it sits within 100 blocks of a live Phantom Chicken, convert it into a pure vanilla phantom
     * immediately.
     */
    public static void tryConvertPostRollAnimalIfInZone(ServerLevel level, Mob mob) {
        if (globalLoadedChickenCount == 0
                || !(mob instanceof IsDeathMobData data)
                || data.isdeath$isPhantom()
                || PhantomChickenModule.isPhantomChicken(mob)) {
            return;
        }
        if (!PhantomChickenMath.isEligibleForPhantomization(mob)) {
            return;
        }
        UUID ownerUuid = findNearestOwner(level, mob.getX(), mob.getY(), mob.getZ(), mob);
        if (ownerUuid != null) {
            data.isdeath$setModuleId(null);
            attachPhantomInPlace(level, mob, ownerUuid);
        }
    }

    /**
     * Intercepts a newly rolled {@link MobModule} winner in {@code MobModuleSpawnService} BEFORE
     * {@link MobModule#onAttach} executes: if the mob is an eligible animal within 100 blocks of a
     * live Phantom Chicken (and did NOT roll {@link PhantomChickenModule} itself), converts it into a
     * phantom carrying the winner's exact 3D model, variant, and hitbox with zero modular abilities.
     *
     * @return {@code true} if the mob was converted into a phantom and must skip {@code winner.onAttach}.
     */
    public static boolean tryConvertRolledWinnerToPhantom(
            ServerLevel level,
            Mob mob,
            MobModule winner
    ) {
        if (globalLoadedChickenCount == 0
                || winner instanceof PhantomChickenModule
                || !(mob instanceof IsDeathMobData data)
                || data.isdeath$isPhantom()) {
            return false;
        }
        if (!PhantomChickenMath.isEligibleForPhantomization(mob)) {
            return false;
        }
        UUID ownerUuid = findNearestOwner(level, mob.getX(), mob.getY(), mob.getZ(), mob);
        if (ownerUuid == null) {
            return false;
        }
        data.isdeath$setRolled(true);
        data.isdeath$setModuleId(null);
        data.isdeath$setAiApplied(true);
        attachPhantomInPlace(level, mob, ownerUuid);
        PhantomChickenController.applyNewPhantomVisualDisguise(mob, winner);
        return true;
    }

    /**
     * Intercepts {@link io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService#spawnWithExplicitModule}
     * so even explicitly spawned modular animals (e.g. {@code /isdeath spawn sheep fat_sheep}) inside an
     * active Phantom Chicken's 100-block radius spawn directly as phantoms preserving the requested
     * module's 3D model, variant, and hitbox while having zero modular abilities.
     *
     * @return {@code true} if the spawn was intercepted and converted into a phantom (and added to {@code level}).
     */
    public static boolean tryInterceptExplicitSpawn(
            ServerLevel level,
            Mob mob,
            @Nullable MobModule requestedModule
    ) {
        if (globalLoadedChickenCount == 0 || !(mob instanceof IsDeathMobData data)) {
            return false;
        }
        if (requestedModule instanceof PhantomChickenModule) {
            return false;
        }
        if (requestedModule != null && requestedModule.isProtectedFromPhantomization(mob)) {
            return false;
        }
        if (!PhantomChickenMath.isEligibleForPhantomization(mob)) {
            return false;
        }
        UUID ownerUuid = findNearestOwner(level, mob.getX(), mob.getY(), mob.getZ(), mob);
        if (ownerUuid == null) {
            return false;
        }
        data.isdeath$setRolled(true);
        data.isdeath$setModuleId(null);
        data.isdeath$setAiApplied(true);
        data.isdeath$setPhantomOwner(ownerUuid);
        PhantomChickenController.applyNewPhantomVisualDisguise(mob, requestedModule);
        level.addFreshEntity(mob);
        return true;
    }

    /**
     * Instantly and silently vanishes a phantom mob with zero sound, particles, knockback, loot, or XP.
     */
    public static boolean vanishPhantom(@Nullable Mob mob) {
        if (mob == null || mob.level().isClientSide || mob.isRemoved()) {
            return false;
        }
        if (!(mob instanceof IsDeathMobData data) || !data.isdeath$isPhantom()) {
            return false;
        }
        UUID ownerUuid = data.isdeath$getPhantomOwner();
        if (mob.level() instanceof ServerLevel serverLevel && ownerUuid != null) {
            unregisterPhantomMob(serverLevel, ownerUuid, mob);
        }
        clearPhantomMarker(mob);
        if (mob.isVehicle()) {
            mob.ejectPassengers();
        }
        if (mob.isPassenger()) {
            mob.stopRiding();
        }
        mob.discard();
        return true;
    }

    public static void onEntityUnload(ServerLevel level, Entity entity) {
        if (entity instanceof Chicken chicken && PhantomChickenModule.isPhantomChicken(chicken)) {
            onPhantomChickenUnloaded(level, chicken);
            return;
        }
        if (entity instanceof Mob mob && mob instanceof IsDeathMobData data && data.isdeath$isPhantom()) {
            UUID ownerUuid = data.isdeath$getPhantomOwner();
            if (ownerUuid != null) {
                unregisterPhantomMob(level, ownerUuid, mob);
            }
        }
    }

    /**
     * Processes at most {@value PhantomChickenMath#MAX_MODULAR_REPLACEMENTS_PER_TICK} queued
     * modular-to-phantom replacements per server tick so huge modular farms never cause MSPT spikes.
     */
    public static void onEndWorldTick(ServerLevel level) {
        List<PendingModularReplacement> batch = null;
        synchronized (PhantomChickenManager.class) {
            LevelPhantomState state = STATES.get(level);
            if (state == null || state.pendingReplacements.isEmpty()) {
                return;
            }
            batch = new ArrayList<>(Math.min(
                    PhantomChickenMath.MAX_MODULAR_REPLACEMENTS_PER_TICK,
                    state.pendingReplacements.size()
            ));
            while (batch.size() < PhantomChickenMath.MAX_MODULAR_REPLACEMENTS_PER_TICK
                    && !state.pendingReplacements.isEmpty()) {
                PendingModularReplacement next = state.pendingReplacements.pollFirst();
                state.queuedReplacements.remove(next.mob());
                if (state.savedState.isAlive(next.ownerUuid())) {
                    batch.add(next);
                }
            }
        }
        for (int i = 0; i < batch.size(); i++) {
            PendingModularReplacement entry = batch.get(i);
            Mob mob = entry.mob();
            if (!mob.isAlive() || mob.isRemoved() || isPhantom(mob)) {
                continue;
            }
            if (!PhantomChickenMath.isEligibleForPhantomization(mob)) {
                continue;
            }
            PhantomChickenController.replaceModularAnimalWithPhantom(level, mob, entry.ownerUuid());
        }
    }

    @Nullable
    public static UUID findNearestOwner(
            ServerLevel level,
            double x,
            double y,
            double z,
            @Nullable Mob excludeMob
    ) {
        if (globalLoadedChickenCount == 0) {
            return null;
        }
        synchronized (PhantomChickenManager.class) {
            LevelPhantomState state = STATES.get(level);
            if (state == null || state.loadedChickens.isEmpty()) {
                return null;
            }
            UUID bestUuid = null;
            double bestDistSqr = Double.POSITIVE_INFINITY;
            for (int i = state.loadedChickens.size() - 1; i >= 0; i--) {
                Chicken chicken = state.loadedChickens.get(i);
                if (!chicken.isAlive() || chicken.isRemoved() || !PhantomChickenModule.isPhantomChicken(chicken)) {
                    swapRemoveChickenLocked(state, i);
                    continue;
                }
                if (chicken == excludeMob) {
                    continue;
                }
                double dx = chicken.getX() - x;
                double dy = chicken.getY() - y;
                double dz = chicken.getZ() - z;
                double distSqr = dx * dx + dy * dy + dz * dz;
                UUID candidateUuid = chicken.getUUID();
                if (PhantomChickenMath.isBetterOwnerCandidate(distSqr, candidateUuid, bestDistSqr, bestUuid)) {
                    bestDistSqr = distSqr;
                    bestUuid = candidateUuid;
                }
            }
            return bestUuid;
        }
    }

    static synchronized boolean tryClaimClusterScan(
            ServerLevel level,
            int scannerId,
            double x,
            double y,
            double z,
            long gameTime,
            boolean forceBypassClusterDedup
    ) {
        LevelPhantomState state = getOrCreateStateLocked(level);
        ArrayList<ScanStamp> stamps = state.recentScans;
        for (int i = stamps.size() - 1; i >= 0; i--) {
            ScanStamp stamp = stamps.get(i);
            if (gameTime - stamp.tick >= PhantomChickenMath.PERIODIC_SCAN_INTERVAL_TICKS) {
                int last = stamps.size() - 1;
                if (i < last) {
                    stamps.set(i, stamps.get(last));
                }
                stamps.remove(last);
                continue;
            }
            if (!forceBypassClusterDedup && stamp.scannerId != scannerId) {
                double dx = stamp.x - x;
                double dy = stamp.y - y;
                double dz = stamp.z - z;
                if (PhantomChickenMath.isWithinClusterDedupSqr(dx * dx + dy * dy + dz * dz)) {
                    return false;
                }
            }
        }
        if (stamps.size() >= MAX_SCAN_STAMPS) {
            stamps.remove(0);
        }
        stamps.add(new ScanStamp(scannerId, x, y, z, gameTime));
        return true;
    }

    static synchronized boolean hasClusterNeighbor(ServerLevel level, Chicken scanner) {
        LevelPhantomState state = STATES.get(level);
        if (state == null || state.loadedChickens.size() <= 1) {
            return false;
        }
        double sx = scanner.getX();
        double sy = scanner.getY();
        double sz = scanner.getZ();
        for (int i = state.loadedChickens.size() - 1; i >= 0; i--) {
            Chicken other = state.loadedChickens.get(i);
            if (other == scanner || !other.isAlive() || other.isRemoved()) {
                continue;
            }
            double dx = other.getX() - sx;
            double dy = other.getY() - sy;
            double dz = other.getZ() - sz;
            if (PhantomChickenMath.isWithinClusterDedupSqr(dx * dx + dy * dy + dz * dz)) {
                return true;
            }
        }
        return false;
    }

    static void attachPhantomInPlace(ServerLevel level, Mob mob, UUID ownerUuid) {
        if (!(mob instanceof IsDeathMobData data)) {
            return;
        }
        data.isdeath$setPhantomOwner(ownerUuid);
        mob.removeEffect(IsDeathEffects.TOTEM_BLESSING);
        synchronized (PhantomChickenManager.class) {
            LevelPhantomState state = getOrCreateStateLocked(level);
            registerPhantomMobLocked(state, ownerUuid, mob);
        }
    }

    static synchronized void queueModularReplacement(ServerLevel level, Mob mob, UUID ownerUuid) {
        LevelPhantomState state = getOrCreateStateLocked(level);
        if (state.queuedReplacements.add(mob)) {
            state.pendingReplacements.addLast(new PendingModularReplacement(mob, ownerUuid));
        }
    }

    static boolean hasActiveNonStubModule(Mob mob) {
        MobModule active = ModuleRegistry.getActiveModule(mob);
        if (active == null) {
            return false;
        }
        return !active.getId().contains(".stub.");
    }

    private static void unregisterPhantomMob(ServerLevel level, UUID ownerUuid, Mob mob) {
        synchronized (PhantomChickenManager.class) {
            LevelPhantomState state = STATES.get(level);
            if (state == null) {
                return;
            }
            OwnerBucket bucket = state.phantomsByOwner.get(ownerUuid);
            if (bucket != null) {
                bucket.remove(mob);
                if (bucket.isEmpty()) {
                    state.phantomsByOwner.remove(ownerUuid);
                }
            }
        }
    }

    private static void registerPhantomMobLocked(LevelPhantomState state, UUID ownerUuid, Mob mob) {
        OwnerBucket bucket = state.phantomsByOwner.computeIfAbsent(ownerUuid, ignored -> new OwnerBucket());
        bucket.add(mob);
    }

    private static LevelPhantomState getOrCreateStateLocked(ServerLevel level) {
        return STATES.computeIfAbsent(level, LevelPhantomState::new);
    }

    private static void removeLoadedChickenLocked(LevelPhantomState state, Chicken chicken) {
        for (int i = state.loadedChickens.size() - 1; i >= 0; i--) {
            if (state.loadedChickens.get(i) == chicken) {
                swapRemoveChickenLocked(state, i);
                return;
            }
        }
    }

    private static void swapRemoveChickenLocked(LevelPhantomState state, int index) {
        int last = state.loadedChickens.size() - 1;
        if (index < last) {
            state.loadedChickens.set(index, state.loadedChickens.get(last));
        }
        state.loadedChickens.remove(last);
        globalLoadedChickenCount = Math.max(0, globalLoadedChickenCount - 1);
    }

    private static void clearPhantomMarker(Mob mob) {
        if (mob instanceof IsDeathMobData data) {
            data.isdeath$setPhantomOwner(null);
        }
    }
}
