package io.github.volodimirroskosnij.isdeath.module.bee.tiny;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Hive binding, 25-bee swarm cap, reinforcement breeding, broken-hive pack cohesion,
 * and re-settling logic for {@link TinyBeeModule}.
 */
public final class TinySwarmHiveManager {

    public static final int MAX_SWARM_SIZE = 25;
    public static final int HIVE_SEARCH_RADIUS = 32;
    public static final int HOMELESS_SETTLE_SEARCH_RADIUS = 24;
    public static final double HIVE_LEASH_RADIUS = 28.0;
    public static final double HIVE_PATROL_RADIUS = 16.0;
    public static final double HIVE_INTERACT_DISTANCE = 2.6;
    public static final double SWARM_COUNT_SCAN_RADIUS = 48.0;
    public static final long REPLENISH_COOLDOWN_TICKS = 60L;
    public static final long HIVE_LOST_SETTLE_COOLDOWN_TICKS = 40L;
    public static final long HIVE_COUNT_CACHE_TTL_TICKS = 20L;
    public static final double PACK_COHESION_SCAN_RADIUS = 24.0;

    static final String TAG_HAS_HIVE = "hasHive";
    static final String TAG_HIVE_X = "hiveX";
    static final String TAG_HIVE_Y = "hiveY";
    static final String TAG_HIVE_Z = "hiveZ";
    static final String TAG_SWARM_ID = "swarmId";
    static final String TAG_HIVE_LOST_TICK = "hiveLostTick";

    private record CachedHiveCount(int count, long expiresAtTick) {
    }

    private static final int MAX_CACHED_HIVE_ENTRIES = 256;

    private static final Map<ServerLevel, Map<BlockPos, Long>> HIVE_REPLENISH_COOLDOWNS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<ServerLevel, Map<BlockPos, CachedHiveCount>> HIVE_COUNT_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<ServerLevel, ArrayList<Bee>> ACTIVE_TINY_BEES = new WeakHashMap<>();
    private static volatile int totalActiveTinyBees;

    private TinySwarmHiveManager() {
    }

    public static synchronized void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            HIVE_REPLENISH_COOLDOWNS.remove(level);
            HIVE_COUNT_CACHE.remove(level);
            ArrayList<Bee> removed = ACTIVE_TINY_BEES.remove(level);
            if (removed != null) {
                totalActiveTinyBees = Math.max(0, totalActiveTinyBees - removed.size());
                removed.clear();
            }
        }
        if (ACTIVE_TINY_BEES.isEmpty()) {
            totalActiveTinyBees = 0;
        }
    }

    public static synchronized void registerActiveTinyBee(ServerLevel level, Bee bee) {
        ArrayList<Bee> list = ACTIVE_TINY_BEES.computeIfAbsent(level, ignored -> new ArrayList<>(16));
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) == bee) {
                return;
            }
        }
        list.add(bee);
        totalActiveTinyBees++;
    }

    public static synchronized void unregisterActiveTinyBee(ServerLevel level, Bee bee) {
        ArrayList<Bee> list = ACTIVE_TINY_BEES.get(level);
        if (list == null) {
            return;
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) == bee) {
                int last = list.size() - 1;
                if (i != last) {
                    list.set(i, list.get(last));
                }
                list.remove(last);
                totalActiveTinyBees = Math.max(0, totalActiveTinyBees - 1);
                break;
            }
        }
        if (list.isEmpty()) {
            ACTIVE_TINY_BEES.remove(level);
        }
    }

    /**
     * Returns all alive Tiny Bees in {@code level} within {@code radius} blocks of {@code origin}
     * (excluding {@code origin}), with a lock-free O(1) fast path when zero Tiny Bees exist.
     */
    public static List<Bee> findTinyBeesWithin(ServerLevel level, Bee origin, double radius) {
        if (totalActiveTinyBees == 0) {
            return List.of();
        }
        return findTinyBeesWithinLocked(level, origin, radius * radius);
    }

    /**
     * Lock-free O(1) fast-path check whether any alive Tiny Bee exists within {@code radius} blocks
     * of {@code center} (used by wild Pufik flocks to avoid settling on Tiny-Bee-infested flower meadows).
     */
    public static boolean hasTinyBeesNear(ServerLevel level, BlockPos center, double radius) {
        if (totalActiveTinyBees == 0 || center == null) {
            return false;
        }
        return hasTinyBeesNearLocked(
                level,
                center.getX() + 0.5,
                center.getY() + 0.5,
                center.getZ() + 0.5,
                radius * radius
        );
    }

    private static synchronized boolean hasTinyBeesNearLocked(
            ServerLevel level,
            double cx,
            double cy,
            double cz,
            double radiusSqr
    ) {
        ArrayList<Bee> list = ACTIVE_TINY_BEES.get(level);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            Bee candidate = list.get(i);
            if (candidate.isRemoved() || !candidate.isAlive() || candidate.level() != level
                    || !TinyBeeModule.isTinyBee(candidate)) {
                int last = list.size() - 1;
                if (i != last) {
                    list.set(i, list.get(last));
                }
                list.remove(last);
                totalActiveTinyBees = Math.max(0, totalActiveTinyBees - 1);
                continue;
            }
            if (candidate.distanceToSqr(cx, cy, cz) <= radiusSqr) {
                return true;
            }
        }
        if (list.isEmpty()) {
            ACTIVE_TINY_BEES.remove(level);
        }
        return false;
    }

    private static synchronized List<Bee> findTinyBeesWithinLocked(
            ServerLevel level,
            Bee origin,
            double radiusSqr
    ) {
        ArrayList<Bee> list = ACTIVE_TINY_BEES.get(level);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        List<Bee> found = null;
        for (int i = list.size() - 1; i >= 0; i--) {
            Bee candidate = list.get(i);
            if (candidate.isRemoved() || !candidate.isAlive() || candidate.level() != level
                    || !TinyBeeModule.isTinyBee(candidate)) {
                int last = list.size() - 1;
                if (i != last) {
                    list.set(i, list.get(last));
                }
                list.remove(last);
                totalActiveTinyBees = Math.max(0, totalActiveTinyBees - 1);
                continue;
            }
            if (candidate != origin && candidate.distanceToSqr(origin) <= radiusSqr) {
                if (found == null) {
                    found = new ArrayList<>(4);
                }
                found.add(candidate);
            }
        }
        if (list.isEmpty()) {
            ACTIVE_TINY_BEES.remove(level);
        }
        return found != null ? found : List.of();
    }

    public static boolean isHiveIntactCached(Level level, Bee bee, @Nullable BlockPos hivePos) {
        if (hivePos == null) {
            return false;
        }
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        long now = level.getGameTime();
        if (runtime != null && runtime.nextHiveCheckTick == now) {
            return runtime.hiveIntactCached;
        }
        boolean intact = isIntactHive(level, hivePos);
        if (runtime != null) {
            runtime.hiveIntactCached = intact;
            runtime.nextHiveCheckTick = now;
        }
        return intact;
    }

    static boolean refreshAndCheckHiveIntact(Level level, Bee bee, @Nullable BlockPos hivePos) {
        boolean intact = isIntactHive(level, hivePos);
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        if (runtime != null) {
            runtime.hiveIntactCached = intact;
            runtime.nextHiveCheckTick = level.getGameTime();
        }
        return intact;
    }

    static void ensureActiveRegistered(ServerLevel level, Bee bee) {
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        if (runtime != null && runtime.activeRegistered) {
            return;
        }
        registerActiveTinyBee(level, bee);
        if (runtime != null) {
            runtime.activeRegistered = true;
        }
    }

    @Nullable
    private static TinyBeeRuntimeState getOrCreateRuntimeState(@Nullable Bee bee) {
        if (!(bee instanceof IsDeathMobData data)) {
            return null;
        }
        if (data.isdeath$getRuntimeData() instanceof TinyBeeRuntimeState existing) {
            return existing;
        }
        TinyBeeRuntimeState created = new TinyBeeRuntimeState();
        data.isdeath$setRuntimeData(created);
        return created;
    }

    public static UUID ensureSwarmId(Bee bee, CompoundTag state) {
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        if (runtime != null && runtime.swarmId != null) {
            return runtime.swarmId;
        }
        UUID id = ensureSwarmId(state, bee.getRandom());
        if (runtime != null) {
            runtime.swarmId = id;
        }
        return id;
    }

    public static UUID ensureSwarmId(CompoundTag state, RandomSource random) {
        if (state.hasUUID(TAG_SWARM_ID)) {
            return state.getUUID(TAG_SWARM_ID);
        }
        UUID id = new UUID(random.nextLong(), random.nextLong());
        state.putUUID(TAG_SWARM_ID, id);
        return id;
    }

    @Nullable
    public static BlockPos getBoundHivePos(Bee bee, CompoundTag state) {
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        if (runtime != null && runtime.hivePosCached) {
            return runtime.boundHivePos;
        }
        BlockPos pos = getBoundHivePos(state);
        if (runtime != null) {
            runtime.boundHivePos = pos;
            runtime.hivePosCached = true;
        }
        return pos;
    }

    @Nullable
    public static BlockPos getBoundHivePos(CompoundTag state) {
        if (!state.getBoolean(TAG_HAS_HIVE)) {
            return null;
        }
        return new BlockPos(state.getInt(TAG_HIVE_X), state.getInt(TAG_HIVE_Y), state.getInt(TAG_HIVE_Z));
    }

    public static void bindToHive(Bee bee, CompoundTag state, BlockPos hivePos, @Nullable UUID swarmId) {
        BlockPos immutableHive = hivePos.immutable();
        state.putBoolean(TAG_HAS_HIVE, true);
        state.putInt(TAG_HIVE_X, immutableHive.getX());
        state.putInt(TAG_HIVE_Y, immutableHive.getY());
        state.putInt(TAG_HIVE_Z, immutableHive.getZ());
        UUID effectiveSwarm;
        if (swarmId != null) {
            state.putUUID(TAG_SWARM_ID, swarmId);
            effectiveSwarm = swarmId;
        } else {
            effectiveSwarm = ensureSwarmId(state, bee.getRandom());
        }
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        if (runtime != null) {
            runtime.boundHivePos = immutableHive;
            runtime.hivePosCached = true;
            runtime.swarmId = effectiveSwarm;
            runtime.hiveIntactCached = true;
            runtime.nextHiveCheckTick = -1L;
        }
        if (bee.level() instanceof ServerLevel serverLevel) {
            invalidateHiveCountCache(serverLevel, immutableHive);
        }
    }

    public static void clearBoundHive(Bee bee, CompoundTag state, long gameTime) {
        BlockPos prev = getBoundHivePos(bee, state);
        state.putBoolean(TAG_HAS_HIVE, false);
        state.remove(TAG_HIVE_X);
        state.remove(TAG_HIVE_Y);
        state.remove(TAG_HIVE_Z);
        state.putLong(TAG_HIVE_LOST_TICK, gameTime);
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        if (runtime != null) {
            runtime.boundHivePos = null;
            runtime.hivePosCached = true;
            runtime.hiveIntactCached = false;
            runtime.nextHiveCheckTick = -1L;
        }
        if (prev != null && bee.level() instanceof ServerLevel serverLevel) {
            invalidateHiveCountCache(serverLevel, prev);
        }
    }

    static void updateCachedSwarmId(Bee bee, UUID swarmId) {
        TinyBeeRuntimeState runtime = getOrCreateRuntimeState(bee);
        if (runtime != null) {
            runtime.swarmId = swarmId;
        }
    }

    public static void invalidateHiveCountCache(ServerLevel level, BlockPos hivePos) {
        Map<BlockPos, CachedHiveCount> map = HIVE_COUNT_CACHE.get(level);
        if (map != null) {
            map.remove(hivePos);
        }
    }

    public static int getCachedLiveBeeCount(ServerLevel level, BlockPos hivePos) {
        long now = level.getGameTime();
        Map<BlockPos, CachedHiveCount> map = HIVE_COUNT_CACHE.computeIfAbsent(
                level,
                ignored -> Collections.synchronizedMap(new HashMap<>())
        );
        CachedHiveCount cached = map.get(hivePos);
        if (cached != null && now < cached.expiresAtTick) {
            return cached.count;
        }
        int live = countLiveBeesForHive(level, hivePos);
        synchronized (map) {
            if (map.size() >= MAX_CACHED_HIVE_ENTRIES) {
                map.entrySet().removeIf(entry -> now >= entry.getValue().expiresAtTick);
                if (map.size() >= MAX_CACHED_HIVE_ENTRIES) {
                    map.clear();
                }
            }
            map.put(hivePos.immutable(), new CachedHiveCount(live, now + HIVE_COUNT_CACHE_TTL_TICKS));
        }
        return live;
    }

    public static boolean isIntactHive(Level level, @Nullable BlockPos hivePos) {
        return hivePos != null && level.isLoaded(hivePos) && level.getBlockState(hivePos).is(BlockTags.BEEHIVES);
    }

    public static boolean canSettleAfterHiveLoss(CompoundTag state, long gameTime) {
        if (!state.contains(TAG_HIVE_LOST_TICK)) {
            return true;
        }
        return gameTime - state.getLong(TAG_HIVE_LOST_TICK) >= HIVE_LOST_SETTLE_COOLDOWN_TICKS;
    }

    public static int countLiveBeesForHive(ServerLevel level, BlockPos hivePos) {
        AABB box = AABB.ofSize(
                Vec3.atCenterOf(hivePos),
                SWARM_COUNT_SCAN_RADIUS * 2.0,
                SWARM_COUNT_SCAN_RADIUS * 2.0,
                SWARM_COUNT_SCAN_RADIUS * 2.0
        );
        List<Bee> bees = level.getEntitiesOfClass(Bee.class, box, bee -> {
            if (!bee.isAlive() || !TinyBeeModule.isTinyBee(bee) || !(bee instanceof IsDeathMobData data)) {
                return false;
            }
            BlockPos bound = getBoundHivePos(bee, data.isdeath$getModuleState());
            return hivePos.equals(bound);
        });
        return bees.size();
    }

    @Nullable
    public static UUID findSwarmIdForHive(ServerLevel level, BlockPos hivePos) {
        AABB box = AABB.ofSize(
                Vec3.atCenterOf(hivePos),
                SWARM_COUNT_SCAN_RADIUS * 2.0,
                SWARM_COUNT_SCAN_RADIUS * 2.0,
                SWARM_COUNT_SCAN_RADIUS * 2.0
        );
        List<Bee> bees = level.getEntitiesOfClass(Bee.class, box, bee -> {
            if (!bee.isAlive() || !TinyBeeModule.isTinyBee(bee) || !(bee instanceof IsDeathMobData data)) {
                return false;
            }
            return hivePos.equals(getBoundHivePos(bee, data.isdeath$getModuleState()));
        });
        for (Bee member : bees) {
            CompoundTag memberState = ((IsDeathMobData) member).isdeath$getModuleState();
            if (memberState.hasUUID(TAG_SWARM_ID)) {
                return ensureSwarmId(member, memberState);
            }
        }
        return null;
    }

    @Nullable
    public static BlockPos findNearestAvailableHive(ServerLevel level, BlockPos origin, int radius) {
        BlockPos best = level.getPoiManager()
                .getInRange(
                        holder -> holder.is(PoiTypes.BEEHIVE) || holder.is(PoiTypes.BEE_NEST),
                        origin,
                        radius,
                        PoiManager.Occupancy.ANY
                )
                .map(record -> record.getPos())
                .filter(pos -> isIntactHive(level, pos) && getCachedLiveBeeCount(level, pos) < MAX_SWARM_SIZE)
                .min(Comparator.comparingDouble(pos -> pos.distSqr(origin)))
                .orElse(null);

        if (best != null) {
            return best;
        }

        // Compact local fallback scan (handles freshly placed hives before POI synchronization)
        int localRadius = Math.min(radius, 5);
        int localY = Math.min(radius, 2);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        double bestDistSqr = Double.MAX_VALUE;
        for (int dx = -localRadius; dx <= localRadius; dx++) {
            for (int dy = -localY; dy <= localY; dy++) {
                for (int dz = -localRadius; dz <= localRadius; dz++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!isIntactHive(level, cursor)) {
                        continue;
                    }
                    double distSqr = cursor.distSqr(origin);
                    if (distSqr < bestDistSqr && getCachedLiveBeeCount(level, cursor) < MAX_SWARM_SIZE) {
                        bestDistSqr = distSqr;
                        best = cursor.immutable();
                    }
                }
            }
        }
        return best;
    }

    public static boolean tryBindInitialHive(ServerLevel level, Bee bee, CompoundTag state) {
        BlockPos existing = getBoundHivePos(bee, state);
        if (existing != null) {
            if (isIntactHive(level, existing)) {
                return true;
            }
            clearBoundHive(bee, state, level.getGameTime());
            return false;
        }

        // Prefer vanilla hive if the bee already belonged to one and it still has room
        BlockPos vanillaHive = bee.getHivePos();
        if (vanillaHive != null && isIntactHive(level, vanillaHive)
                && getCachedLiveBeeCount(level, vanillaHive) < MAX_SWARM_SIZE) {
            UUID existingSwarm = findSwarmIdForHive(level, vanillaHive);
            bindToHive(bee, state, vanillaHive, existingSwarm);
            return true;
        }

        BlockPos nearest = findNearestAvailableHive(level, bee.blockPosition(), HIVE_SEARCH_RADIUS);
        if (nearest != null) {
            UUID existingSwarm = findSwarmIdForHive(level, nearest);
            bindToHive(bee, state, nearest, existingSwarm);
            return true;
        }
        return false;
    }

    public static boolean tryReplenishAtHive(
            ServerLevel level,
            Bee parent,
            BlockPos hivePos,
            CompoundTag parentState
    ) {
        if (!isIntactHive(level, hivePos)) {
            return false;
        }
        long now = level.getGameTime();
        Map<BlockPos, Long> cooldowns = HIVE_REPLENISH_COOLDOWNS.computeIfAbsent(
                level,
                ignored -> Collections.synchronizedMap(new HashMap<>())
        );
        Long lastBreed = cooldowns.get(hivePos);
        if (lastBreed != null && now - lastBreed < REPLENISH_COOLDOWN_TICKS) {
            return false;
        }
        if (getCachedLiveBeeCount(level, hivePos) >= MAX_SWARM_SIZE) {
            // Put full hive on cooldown so hovering bees do not rescan 36 chunks every single tick
            cooldowns.put(hivePos.immutable(), now);
            return false;
        }

        Vec3 spawnPos = findDrySpawnNearHive(level, hivePos, parent);
        if (PhantomChickenManager.findNearestOwner(level, spawnPos.x, spawnPos.y, spawnPos.z, null) != null) {
            putHiveCooldownBounded(cooldowns, hivePos.immutable(), now);
            return false;
        }
        Bee child = EntityType.BEE.create(level);
        if (child == null || !(child instanceof IsDeathMobData childData)) {
            return false;
        }

        MobModule registered = ModuleRegistry.get(TinyBeeModule.ID);
        MobModule tinyModule = registered != null ? registered : new TinyBeeModule();

        child.setAge(0);
        child.setBaby(false);
        child.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, parent.getRandom().nextFloat() * 360.0f, 0.0f);
        UUID swarmId = ensureSwarmId(parent, parentState);

        childData.isdeath$setRolled(true);
        childData.isdeath$setModuleId(TinyBeeModule.ID);
        CompoundTag childState = childData.isdeath$getModuleState();
        bindToHive(child, childState, hivePos, swarmId);
        tinyModule.onAttach(child, childState, true);
        childData.isdeath$setAiApplied(true);
        child.refreshDimensions();

        if (!level.addFreshEntity(child)) {
            return false;
        }
        // Re-sync module ID after adding to world so clients always receive the 0.35x scale cleanly
        childData.isdeath$setModuleId(TinyBeeModule.ID);
        child.refreshDimensions();

        putHiveCooldownBounded(cooldowns, hivePos.immutable(), now);
        invalidateHiveCountCache(level, hivePos);
        level.playSound(null, hivePos, SoundEvents.BEEHIVE_EXIT, SoundSource.HOSTILE, 0.8f, 1.65f);
        level.sendParticles(
                ParticleTypes.HEART,
                spawnPos.x, spawnPos.y + 0.2, spawnPos.z,
                3, 0.25, 0.25, 0.25, 0.02
        );
        level.sendParticles(
                ParticleTypes.FALLING_HONEY,
                hivePos.getX() + 0.5, hivePos.getY() + 0.5, hivePos.getZ() + 0.5,
                6, 0.4, 0.4, 0.4, 0.02
        );
        return true;
    }

    public static void resetHiveCooldownForTests(ServerLevel level, BlockPos hivePos) {
        Map<BlockPos, Long> cooldowns = HIVE_REPLENISH_COOLDOWNS.get(level);
        if (cooldowns != null) {
            cooldowns.remove(hivePos);
        }
        invalidateHiveCountCache(level, hivePos);
    }

    @Nullable
    public static Vec3 computeHomelessPackCenter(ServerLevel level, Bee self, CompoundTag selfState) {
        UUID swarmId = ensureSwarmId(self, selfState);
        AABB box = self.getBoundingBox().inflate(PACK_COHESION_SCAN_RADIUS);
        List<Bee> allies = level.getEntitiesOfClass(Bee.class, box, other -> {
            if (other == self || !other.isAlive() || !TinyBeeModule.isTinyBee(other)) {
                return false;
            }
            if (!(other instanceof IsDeathMobData data)) {
                return false;
            }
            CompoundTag otherState = data.isdeath$getModuleState();
            return getBoundHivePos(other, otherState) == null
                    && swarmId.equals(ensureSwarmId(other, otherState));
        });

        if (allies.isEmpty()) {
            // Merge with any nearby stray homeless Tiny Bees so broken packs coalesce naturally
            List<Bee> strayHomeless = level.getEntitiesOfClass(Bee.class, self.getBoundingBox().inflate(16.0), other ->
                    other != self
                            && other.isAlive()
                            && TinyBeeModule.isTinyBee(other)
                            && other instanceof IsDeathMobData data
                            && getBoundHivePos(other, data.isdeath$getModuleState()) == null
            );
            if (strayHomeless.isEmpty()) {
                return null;
            }
            Bee firstBee = strayHomeless.get(0);
            CompoundTag firstState = ((IsDeathMobData) firstBee).isdeath$getModuleState();
            UUID sharedId = ensureSwarmId(firstBee, firstState);
            selfState.putUUID(TAG_SWARM_ID, sharedId);
            updateCachedSwarmId(self, sharedId);
            allies = strayHomeless;
        }

        double sumX = self.getX();
        double sumY = self.getY();
        double sumZ = self.getZ();
        for (Bee ally : allies) {
            sumX += ally.getX();
            sumY += ally.getY();
            sumZ += ally.getZ();
        }
        int count = allies.size() + 1;
        return new Vec3(sumX / count, sumY / count, sumZ / count);
    }

    public static Vec3 computePackDriftDirection(UUID swarmId, long gameTime) {
        long phase = gameTime / 140L;
        long mixed = swarmId.getLeastSignificantBits() ^ (phase * 0x9E3779B97F4A7C15L);
        double angle = ((mixed & 0xFFFFL) / 65536.0) * Math.PI * 2.0;
        return new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
    }

    private static Vec3 findDrySpawnNearHive(ServerLevel level, BlockPos hivePos, Bee parent) {
        int[][] offsets = {
                {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
                {0, 1, 0}, {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1}
        };
        for (int[] off : offsets) {
            BlockPos candidate = hivePos.offset(off[0], off[1], off[2]);
            if (level.getBlockState(candidate).isAir() && !BeeModule.isFluidHazardAt(level, candidate)) {
                return Vec3.atCenterOf(candidate);
            }
        }
        return new Vec3(parent.getX(), parent.getY(), parent.getZ());
    }

    private static void putHiveCooldownBounded(Map<BlockPos, Long> cooldowns, BlockPos hivePos, long now) {
        synchronized (cooldowns) {
            if (cooldowns.size() >= MAX_CACHED_HIVE_ENTRIES) {
                cooldowns.entrySet().removeIf(entry -> now - entry.getValue() >= REPLENISH_COOLDOWN_TICKS);
                if (cooldowns.size() >= MAX_CACHED_HIVE_ENTRIES) {
                    cooldowns.clear();
                }
            }
            cooldowns.put(hivePos, now);
        }
    }
}
