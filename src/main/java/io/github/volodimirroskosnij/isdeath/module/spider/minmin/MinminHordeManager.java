package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Centralized O(1) per-level horde tracker, shared enemy-scan &amp; centroid coordinator, ultra-fast
 * chunk-section cobweb locator (with negative-result caching), and capped cobweb replenishment
 * manager for {@link MinminSpiderModule}.
 */
public final class MinminHordeManager {

    private static final long SNAPSHOT_INTERVAL_TICKS = 10L;
    private static final long ENEMY_SCAN_INTERVAL_TICKS = 10L;
    private static final long PATROL_RETARGET_INTERVAL_TICKS = 70L;
    private static final double STRAY_CENTROID_DIST_SQR = 64.0;
    private static final int[][] TOUCH_OFFSETS = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final DustParticleOptions HATCH_DUST =
            new DustParticleOptions(new Vector3f(0.28f, 0.96f, 0.52f), 0.40f);

    static final class NestClimbRoute {
        final int entryAirX;
        final int entryAirZ;
        final int wallX;
        final int wallZ;
        final int baseY;
        final int targetY;
        final BlockPos cobwebEntry;

        NestClimbRoute(
                int entryAirX,
                int entryAirZ,
                int wallX,
                int wallZ,
                int baseY,
                int targetY,
                BlockPos cobwebEntry
        ) {
            this.entryAirX = entryAirX;
            this.entryAirZ = entryAirZ;
            this.wallX = wallX;
            this.wallZ = wallZ;
            this.baseY = baseY;
            this.targetY = targetY;
            this.cobwebEntry = cobwebEntry;
        }
    }

    static final class HordeRecord {
        final ServerLevel level;
        final UUID hordeId;
        int targetSize;
        final ArrayList<CaveSpider> members = new ArrayList<>(16);
        boolean active = true;

        long snapshotUpdatedTick = -1L;
        double centroidX;
        double centroidY;
        double centroidZ;
        @Nullable
        CaveSpider leader;

        final ArrayList<LivingEntity> nearbyEnemies = new ArrayList<>(8);
        long enemyScanExpiresTick = -1L;

        @Nullable
        Vec3 patrolTarget;
        long patrolExpiresTick = -1L;

        @Nullable
        BlockPos nestPos;
        @Nullable
        NestClimbRoute cachedClimbRoute;
        long climbRouteExpiresTick = -1L;
        @Nullable
        BlockPos cachedCobwebPos;
        long cobwebCacheExpiresTick = -1L;
        long nextReplenishTick = -1L;
        final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

        HordeRecord(ServerLevel level, UUID hordeId, int targetSize) {
            this.level = level;
            this.hordeId = hordeId;
            this.targetSize = MinminSpiderMath.clampHordeSize(targetSize);
        }
    }

    private static final Map<ServerLevel, Map<UUID, HordeRecord>> HORDES_BY_LEVEL = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<BlockPos, UUID>> NEST_OWNERS_BY_LEVEL = new WeakHashMap<>();
    private static volatile int totalActiveMinmins;

    private MinminHordeManager() {
    }

    public static synchronized void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            NEST_OWNERS_BY_LEVEL.remove(level);
            Map<UUID, HordeRecord> removed = HORDES_BY_LEVEL.remove(level);
            if (removed != null) {
                for (HordeRecord record : removed.values()) {
                    totalActiveMinmins = Math.max(0, totalActiveMinmins - record.members.size());
                    record.members.clear();
                    record.nearbyEnemies.clear();
                    record.leader = null;
                    record.nestPos = null;
                    record.active = false;
                }
            }
        }
        if (HORDES_BY_LEVEL.isEmpty()) {
            totalActiveMinmins = 0;
        }
    }

    public static synchronized HordeRecord register(
            ServerLevel level,
            CaveSpider spider,
            UUID hordeId,
            int targetSize,
            @Nullable BlockPos initialNestPos
    ) {
        Map<UUID, HordeRecord> levelMap = HORDES_BY_LEVEL.computeIfAbsent(level, ignored -> new HashMap<>());
        HordeRecord record = levelMap.computeIfAbsent(hordeId, id -> new HordeRecord(level, id, targetSize));
        record.targetSize = MinminSpiderMath.clampHordeSize(targetSize);
        if (record.nestPos == null && initialNestPos != null) {
            BlockPos immutableNest = initialNestPos.immutable();
            if (tryClaimNestLocked(level, immutableNest, hordeId)) {
                record.nestPos = immutableNest;
            }
        }
        record.active = true;
        for (int i = record.members.size() - 1; i >= 0; i--) {
            if (record.members.get(i) == spider) {
                return record;
            }
        }
        record.members.add(spider);
        record.snapshotUpdatedTick = -1L;
        totalActiveMinmins++;
        return record;
    }

    public static synchronized HordeRecord register(
            ServerLevel level,
            CaveSpider spider,
            UUID hordeId,
            int targetSize
    ) {
        return register(level, spider, hordeId, targetSize, null);
    }

    public static synchronized void unregister(ServerLevel level, CaveSpider spider, @Nullable UUID hordeId) {
        if (hordeId == null) {
            return;
        }
        Map<UUID, HordeRecord> levelMap = HORDES_BY_LEVEL.get(level);
        if (levelMap == null) {
            return;
        }
        HordeRecord record = levelMap.get(hordeId);
        if (record == null) {
            return;
        }
        for (int i = record.members.size() - 1; i >= 0; i--) {
            if (record.members.get(i) == spider) {
                swapRemove(record.members, i);
                totalActiveMinmins = Math.max(0, totalActiveMinmins - 1);
                record.snapshotUpdatedTick = -1L;
                break;
            }
        }
        if (record.members.isEmpty()) {
            releaseNestLocked(level, record);
            record.active = false;
            record.nearbyEnemies.clear();
            levelMap.remove(hordeId);
            if (levelMap.isEmpty()) {
                HORDES_BY_LEVEL.remove(level);
            }
        }
    }

    public static int getAliveHordeCount(ServerLevel level, @Nullable UUID hordeId) {
        if (hordeId == null || totalActiveMinmins == 0) {
            return 0;
        }
        return getAliveHordeCountLocked(level, hordeId);
    }

    private static synchronized int getAliveHordeCountLocked(ServerLevel level, UUID hordeId) {
        Map<UUID, HordeRecord> levelMap = HORDES_BY_LEVEL.get(level);
        if (levelMap == null) {
            return 0;
        }
        HordeRecord record = levelMap.get(hordeId);
        if (record == null) {
            return 0;
        }
        pruneDeadMembers(level, record);
        if (record.members.isEmpty()) {
            releaseNestLocked(level, record);
            record.active = false;
            levelMap.remove(hordeId);
            return 0;
        }
        return record.members.size();
    }

    /**
     * Lock-free fast-path horde lookup using the spider's cached {@link HordeRecord} reference,
     * refreshing centroid &amp; leader at most once every 10 ticks across the entire horde.
     */
    @Nullable
    static HordeRecord getAndRefreshHorde(ServerLevel level, MinminRuntimeState runtime, long gameTime) {
        HordeRecord cached = runtime.hordeRef;
        if (cached != null && cached.active && cached.level == level) {
            if (cached.snapshotUpdatedTick >= 0L && gameTime - cached.snapshotUpdatedTick < SNAPSHOT_INTERVAL_TICKS) {
                return cached;
            }
            return refreshHordeSnapshotLocked(level, cached, gameTime);
        }
        UUID hordeId = runtime.hordeId;
        if (hordeId == null || totalActiveMinmins == 0) {
            return null;
        }
        HordeRecord resolved = lookupAndRefreshHordeLocked(level, hordeId, gameTime);
        runtime.hordeRef = resolved;
        return resolved;
    }

    @Nullable
    private static synchronized HordeRecord lookupAndRefreshHordeLocked(
            ServerLevel level, UUID hordeId, long gameTime
    ) {
        Map<UUID, HordeRecord> levelMap = HORDES_BY_LEVEL.get(level);
        if (levelMap == null) {
            return null;
        }
        HordeRecord record = levelMap.get(hordeId);
        if (record == null) {
            return null;
        }
        return refreshHordeSnapshotLocked(level, record, gameTime);
    }

    @Nullable
    private static synchronized HordeRecord refreshHordeSnapshotLocked(
            ServerLevel level, HordeRecord record, long gameTime
    ) {
        if (record.snapshotUpdatedTick >= 0L && gameTime - record.snapshotUpdatedTick < SNAPSHOT_INTERVAL_TICKS) {
            return record.active ? record : null;
        }
        pruneDeadMembers(level, record);
        if (record.members.isEmpty()) {
            releaseNestLocked(level, record);
            record.active = false;
            record.nearbyEnemies.clear();
            Map<UUID, HordeRecord> levelMap = HORDES_BY_LEVEL.get(level);
            if (levelMap != null) {
                levelMap.remove(record.hordeId);
                if (levelMap.isEmpty()) {
                    HORDES_BY_LEVEL.remove(level);
                }
            }
            return null;
        }
        double sx = 0.0;
        double sy = 0.0;
        double sz = 0.0;
        CaveSpider leader = record.members.get(0);
        for (int i = 0; i < record.members.size(); i++) {
            CaveSpider m = record.members.get(i);
            sx += m.getX();
            sy += m.getY();
            sz += m.getZ();
            if (m.getId() < leader.getId()) {
                leader = m;
            }
        }
        int count = record.members.size();
        record.centroidX = sx / count;
        record.centroidY = sy / count;
        record.centroidZ = sz / count;
        record.leader = leader;
        record.snapshotUpdatedTick = gameTime;
        return record;
    }

    /**
     * Returns the horde's shared list of valid nearby living enemies (refreshed ONCE per horde
     * every 10 ticks instead of 30 redundant AABB chunk lookups), then lets each spider select
     * its own strictly closest enemy within {@value MinminSpiderMath#AGGRO_RADIUS} blocks.
     */
    static List<LivingEntity> getOrRefreshSharedEnemies(
            ServerLevel level,
            CaveSpider requester,
            MinminRuntimeState runtime,
            long gameTime
    ) {
        HordeRecord record = getAndRefreshHorde(level, runtime, gameTime);
        if (record == null
                || requester.distanceToSqr(record.centroidX, record.centroidY, record.centroidZ)
                > STRAY_CENTROID_DIST_SQR) {
            AABB box = requester.getBoundingBox().inflate(MinminSpiderMath.AGGRO_RADIUS);
            return level.getEntitiesOfClass(
                    LivingEntity.class, box, e -> MinminSpiderController.isValidEnemy(requester, e));
        }
        if (gameTime < record.enemyScanExpiresTick) {
            return record.nearbyEnemies;
        }
        double r = MinminSpiderMath.HORDE_ENEMY_SCAN_RADIUS;
        double ry = MinminSpiderMath.AGGRO_RADIUS + 4.0;
        AABB hordeBox = new AABB(
                record.centroidX - r, record.centroidY - ry, record.centroidZ - r,
                record.centroidX + r, record.centroidY + ry, record.centroidZ + r
        );
        List<LivingEntity> scanned = level.getEntitiesOfClass(
                LivingEntity.class,
                hordeBox,
                e -> MinminSpiderController.isValidEnemy(requester, e)
        );
        record.nearbyEnemies.clear();
        record.nearbyEnemies.addAll(scanned);
        record.enemyScanExpiresTick = gameTime + ENEMY_SCAN_INTERVAL_TICKS;
        return record.nearbyEnemies;
    }

    /**
     * Counts how many OTHER live spiders in {@code record} are currently targeting {@code target}.
     * Zero allocations, bounded at {@value MinminSpiderMath#MAX_HORDE_SIZE} iterations.
     */
    static int countOtherHordeAttackers(@Nullable HordeRecord record, CaveSpider self, LivingEntity target) {
        if (record == null) {
            return 0;
        }
        int count = 0;
        ArrayList<CaveSpider> members = record.members;
        for (int i = 0; i < members.size(); i++) {
            CaveSpider member = members.get(i);
            if (member != self && member.isAlive() && member.getTarget() == target) {
                count++;
            }
        }
        return count;
    }

    /**
     * Validates the horde's bound cobweb nest (releasing it immediately if broken/submerged) or
     * exclusively claims the nearest unclaimed existing dry {@link Blocks#COBWEB} within 24 blocks.
     * Strictly enforces 1 horde per cobweb block. Both positive and negative lookups are cached 40 ticks.
     */
    @Nullable
    public static BlockPos getOrAssignNest(
            ServerLevel level,
            HordeRecord record,
            BlockPos searchCenter,
            long gameTime
    ) {
        BlockPos currentNest = record.nestPos;
        if (currentNest != null) {
            if (!level.isLoaded(currentNest)) {
                return currentNest;
            }
            if (level.getBlockState(currentNest).is(Blocks.COBWEB)
                    && level.getFluidState(currentNest).isEmpty()) {
                return currentNest;
            }
            // Nest cobweb was destroyed or flooded -> release claim and allow immediate re-discovery
            synchronized (MinminHordeManager.class) {
                releaseNestLocked(level, record);
            }
            record.cachedCobwebPos = null;
            record.cobwebCacheExpiresTick = -1L;
        }
        BlockPos found = findOrGetCachedHordeCobweb(level, record, searchCenter, gameTime);
        if (found != null) {
            BlockPos immutableFound = found.immutable();
            synchronized (MinminHordeManager.class) {
                if (tryClaimNestLocked(level, immutableFound, record.hordeId)) {
                    record.nestPos = immutableFound;
                } else {
                    // Another horde claimed this cobweb first -> invalidate cache so we find a free one
                    record.cachedCobwebPos = null;
                    record.cobwebCacheExpiresTick = -1L;
                }
            }
        }
        return record.nestPos;
    }

    /**
     * Returns the horde's currently bound cobweb nest if valid (without forcing a 24-block search).
     */
    @Nullable
    public static BlockPos getBoundNest(ServerLevel level, MinminRuntimeState runtime, long gameTime) {
        HordeRecord record = getAndRefreshHorde(level, runtime, gameTime);
        if (record == null || record.nestPos == null) {
            return null;
        }
        BlockPos nest = record.nestPos;
        if (level.isLoaded(nest)
                && (!level.getBlockState(nest).is(Blocks.COBWEB) || !level.getFluidState(nest).isEmpty())) {
            synchronized (MinminHordeManager.class) {
                releaseNestLocked(level, record);
            }
            record.cachedCobwebPos = null;
            record.cobwebCacheExpiresTick = -1L;
            return null;
        }
        return nest;
    }

    /**
     * Returns {@code true} if {@code cobwebPos} is free to be claimed by {@code requesterHordeId}
     * (either unclaimed or already owned by {@code requesterHordeId}; prunes dead owners automatically).
     */
    private static boolean isCobwebAvailableForHorde(
            ServerLevel level,
            BlockPos cobwebPos,
            @Nullable UUID requesterHordeId
    ) {
        if (requesterHordeId == null) {
            return true;
        }
        synchronized (MinminHordeManager.class) {
            Map<BlockPos, UUID> owners = NEST_OWNERS_BY_LEVEL.get(level);
            if (owners == null) {
                return true;
            }
            UUID owner = owners.get(cobwebPos);
            if (owner == null || owner.equals(requesterHordeId)) {
                return true;
            }
            Map<UUID, HordeRecord> levelHordes = HORDES_BY_LEVEL.get(level);
            HordeRecord ownerRecord = levelHordes != null ? levelHordes.get(owner) : null;
            if (ownerRecord == null || !ownerRecord.active) {
                owners.remove(cobwebPos, owner);
                return true;
            }
            pruneDeadMembers(level, ownerRecord);
            if (ownerRecord.members.isEmpty()) {
                releaseNestLocked(level, ownerRecord);
                ownerRecord.active = false;
                levelHordes.remove(owner);
                return true;
            }
            return false;
        }
    }

    private static boolean tryClaimNestLocked(ServerLevel level, BlockPos nestPos, UUID hordeId) {
        Map<BlockPos, UUID> owners = NEST_OWNERS_BY_LEVEL.computeIfAbsent(level, ignored -> new HashMap<>());
        UUID existing = owners.get(nestPos);
        if (existing == null || existing.equals(hordeId)) {
            owners.put(nestPos, hordeId);
            return true;
        }
        Map<UUID, HordeRecord> levelHordes = HORDES_BY_LEVEL.get(level);
        HordeRecord ownerRecord = levelHordes != null ? levelHordes.get(existing) : null;
        if (ownerRecord == null || !ownerRecord.active) {
            owners.put(nestPos, hordeId);
            return true;
        }
        pruneDeadMembers(level, ownerRecord);
        if (ownerRecord.members.isEmpty()) {
            ownerRecord.nestPos = null;
            ownerRecord.active = false;
            levelHordes.remove(existing);
            owners.put(nestPos, hordeId);
            return true;
        }
        return false;
    }

    private static void releaseNestLocked(ServerLevel level, HordeRecord record) {
        BlockPos oldNest = record.nestPos;
        record.nestPos = null;
        record.cachedClimbRoute = null;
        record.climbRouteExpiresTick = -1L;
        if (oldNest == null) {
            return;
        }
        Map<BlockPos, UUID> owners = NEST_OWNERS_BY_LEVEL.get(level);
        if (owners != null) {
            owners.remove(oldNest, record.hordeId);
            if (owners.isEmpty()) {
                NEST_OWNERS_BY_LEVEL.remove(level);
            }
        }
    }

    /**
     * Automatically hatches 1 lost spider directly from the horde's bound cobweb nest every 4 seconds
     * (80 ticks) strictly up to {@code horde.targetSize} — without requiring horde members to climb
     * onto or touch ceiling/hanging cobwebs. Runs at most once per horde via the horde leader.
     */
    static boolean tickAutomaticNestReplenishment(
            ServerLevel level,
            HordeRecord record,
            CaveSpider caller,
            long gameTime
    ) {
        if (record.leader != null && record.leader != caller) {
            return false;
        }
        record.scratchPos.set(
                (int) Math.floor(record.centroidX),
                (int) Math.floor(record.centroidY),
                (int) Math.floor(record.centroidZ)
        );
        BlockPos nest = getOrAssignNest(level, record, record.scratchPos, gameTime);
        if (nest == null || !level.isLoaded(nest)) {
            return false;
        }
        if (!MinminSpiderMath.canReplenishHorde(record.members.size(), record.targetSize)) {
            return false;
        }
        if (record.nextReplenishTick >= 0L && gameTime < record.nextReplenishTick) {
            return false;
        }
        return tryReplenishInCobweb(level, caller, record.hordeId, record.targetSize, nest, gameTime);
    }

    /**
     * Returns the horde's cached nearest existing {@link Blocks#COBWEB} within 24 blocks,
     * caching BOTH positive and negative ({@code null}) results for 40 ticks across the whole horde.
     */
    @Nullable
    public static BlockPos findOrGetCachedHordeCobweb(
            ServerLevel level,
            HordeRecord record,
            BlockPos searchCenter,
            long gameTime
    ) {
        if (gameTime < record.cobwebCacheExpiresTick) {
            BlockPos cached = record.cachedCobwebPos;
            if (cached == null) {
                return null;
            }
            if (level.isLoaded(cached)
                    && level.getBlockState(cached).is(Blocks.COBWEB)
                    && isCobwebAvailableForHorde(level, cached, record.hordeId)) {
                return cached;
            }
        }
        BlockPos found = findNearestCobweb(level, searchCenter, MinminSpiderMath.COBWEB_SEARCH_RADIUS, record.hordeId);
        record.cachedCobwebPos = found;
        record.cobwebCacheExpiresTick = gameTime + MinminSpiderMath.COBWEB_CACHE_TTL_TICKS;
        return found;
    }

    /**
     * Ultra-fast chunk-section-pruned search for the nearest existing dry {@link Blocks#COBWEB}
     * within {@code radius} blocks horizontally and {@code [-8..+12]} vertically.
     */
    @Nullable
    public static BlockPos findNearestCobweb(ServerLevel level, BlockPos center, int radius) {
        return findNearestCobweb(level, center, radius, null);
    }

    @Nullable
    public static BlockPos findNearestCobweb(
            ServerLevel level,
            BlockPos center,
            int radius,
            @Nullable UUID requesterHordeId
    ) {
        int minChunkX = (center.getX() - radius) >> 4;
        int maxChunkX = (center.getX() + radius) >> 4;
        int minChunkZ = (center.getZ() - radius) >> 4;
        int maxChunkZ = (center.getZ() + radius) >> 4;

        int minY = Math.max(level.getMinBuildHeight(), center.getY() - MinminSpiderMath.COBWEB_SEARCH_VERTICAL_DOWN);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + MinminSpiderMath.COBWEB_SEARCH_VERTICAL_UP);
        int minSecIdx = level.getSectionIndex(minY);
        int maxSecIdx = level.getSectionIndex(maxY);

        int radiusSqr = radius * radius;
        double bestDistSqr = Double.POSITIVE_INFINITY;
        int bestX = 0;
        int bestY = 0;
        int bestZ = 0;
        boolean found = false;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                if (!(level.getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                int chunkMinX = cx << 4;
                int chunkMinZ = cz << 4;

                for (int secIdx = minSecIdx; secIdx <= maxSecIdx; secIdx++) {
                    if (secIdx < 0 || secIdx >= sections.length) {
                        continue;
                    }
                    LevelChunkSection section = sections[secIdx];
                    if (section == null || section.hasOnlyAir() || !section.maybeHas(MinminHordeManager::isCobwebState)) {
                        continue;
                    }
                    int secMinY = level.getSectionYFromSectionIndex(secIdx) << 4;
                    int yStart = Math.max(minY, secMinY);
                    int yEnd = Math.min(maxY, secMinY + 15);

                    for (int y = yStart; y <= yEnd; y++) {
                        int dy = y - center.getY();
                        int dySqr = dy * dy;
                        int localY = y & 15;
                        for (int lx = 0; lx < 16; lx++) {
                            int wx = chunkMinX + lx;
                            int dx = wx - center.getX();
                            int dxSqr = dx * dx;
                            if (dxSqr > radiusSqr) {
                                continue;
                            }
                            for (int lz = 0; lz < 16; lz++) {
                                int wz = chunkMinZ + lz;
                                int dz = wz - center.getZ();
                                int horizSqr = dxSqr + dz * dz;
                                if (horizSqr > radiusSqr) {
                                    continue;
                                }
                                double distSqr = horizSqr + dySqr;
                                if (distSqr >= bestDistSqr) {
                                    continue;
                                }
                                BlockState state = section.getBlockState(lx, localY, lz);
                                if (!state.is(Blocks.COBWEB)) {
                                    continue;
                                }
                                cursor.set(wx, y, wz);
                                if (!level.getFluidState(cursor).isEmpty()) {
                                    continue;
                                }
                                if (requesterHordeId != null
                                        && !isCobwebAvailableForHorde(level, cursor, requesterHordeId)) {
                                    continue;
                                }
                                bestDistSqr = distSqr;
                                bestX = wx;
                                bestY = y;
                                bestZ = wz;
                                found = true;
                            }
                        }
                    }
                }
            }
        }
        return found ? new BlockPos(bestX, bestY, bestZ) : null;
    }

    /**
     * Compact 6-block check for whether {@code spider} is inside or directly adjacent to an existing cobweb.
     * Uses caller-owned {@code cursor} so negative checks perform zero heap allocations.
     */
    @Nullable
    public static BlockPos findTouchingCobweb(
            ServerLevel level,
            CaveSpider spider,
            BlockPos.MutableBlockPos cursor
    ) {
        int fx = spider.getBlockX();
        int fy = spider.getBlockY();
        int fz = spider.getBlockZ();
        cursor.set(fx, fy, fz);
        if (level.getBlockState(cursor).is(Blocks.COBWEB)) {
            return cursor.immutable();
        }
        for (int[] off : TOUCH_OFFSETS) {
            cursor.set(fx + off[0], fy + off[1], fz + off[2]);
            if (level.getBlockState(cursor).is(Blocks.COBWEB)) {
                double cx = cursor.getX() + 0.5;
                double cy = cursor.getY() + 0.5;
                double cz = cursor.getZ() + 0.5;
                if (spider.distanceToSqr(cx, cy, cz) <= MinminSpiderMath.COBWEB_BREED_TOUCH_RADIUS_SQR) {
                    return cursor.immutable();
                }
            }
        }
        return null;
    }

    @Nullable
    public static BlockPos findTouchingCobweb(ServerLevel level, CaveSpider spider) {
        return findTouchingCobweb(level, spider, new BlockPos.MutableBlockPos());
    }

    /**
     * Attempts to replenish 1 lost member into an existing cobweb block for an incomplete horde,
     * respecting the strict per-horde {@code targetSize} cap and 4-second (80-tick) cooldown.
     */
    public static boolean tryReplenishInCobweb(
            ServerLevel level,
            CaveSpider breeder,
            UUID hordeId,
            int targetSize,
            BlockPos cobwebPos,
            long gameTime
    ) {
        if (!level.getBlockState(cobwebPos).is(Blocks.COBWEB) || !level.getFluidState(cobwebPos).isEmpty()) {
            return false;
        }
        if (!isPlayerActiveNear(level, cobwebPos)) {
            return false;
        }

        int clampedTarget = MinminSpiderMath.clampHordeSize(targetSize);
        synchronized (MinminHordeManager.class) {
            Map<UUID, HordeRecord> levelMap = HORDES_BY_LEVEL.get(level);
            if (levelMap == null) {
                return false;
            }
            HordeRecord record = levelMap.get(hordeId);
            if (record == null) {
                return false;
            }
            pruneDeadMembers(level, record);
            if (!MinminSpiderMath.canReplenishHorde(record.members.size(), clampedTarget)) {
                return false;
            }
            if (record.nextReplenishTick >= 0L && gameTime < record.nextReplenishTick) {
                return false;
            }
            record.nextReplenishTick = gameTime + MinminSpiderMath.COBWEB_REPLENISH_INTERVAL_TICKS;
        }

        CaveSpider child = spawnHordeMember(
                level,
                cobwebPos.getX() + 0.25 + breeder.getRandom().nextDouble() * 0.5,
                cobwebPos.getY() + 0.15,
                cobwebPos.getZ() + 0.25 + breeder.getRandom().nextDouble() * 0.5,
                hordeId,
                clampedTarget,
                cobwebPos
        );
        if (child == null) {
            return false;
        }

        level.sendParticles(
                HATCH_DUST,
                child.getX(),
                child.getY() + 0.08,
                child.getZ(),
                4,
                0.14,
                0.08,
                0.14,
                0.01
        );
        level.playSound(
                null,
                child.getX(),
                child.getY(),
                child.getZ(),
                SoundEvents.SPIDER_AMBIENT,
                SoundSource.HOSTILE,
                0.16f,
                2.05f + breeder.getRandom().nextFloat() * 0.25f
        );
        return true;
    }

    /**
     * Spawns one additional member belonging to an already-established horde (never triggers recursive horde spawn).
     */
    @Nullable
    public static CaveSpider spawnHordeMember(
            ServerLevel level,
            double x,
            double y,
            double z,
            UUID hordeId,
            int targetSize,
            @Nullable BlockPos nestPos
    ) {
        CaveSpider sibling = EntityType.CAVE_SPIDER.create(level);
        if (sibling == null) {
            return null;
        }
        int clamped = MinminSpiderMath.clampHordeSize(targetSize);
        sibling.moveTo(x, y, z, level.random.nextFloat() * 360.0f, 0.0f);
        if (sibling instanceof IsDeathMobData data) {
            CompoundTag state = data.isdeath$getModuleState();
            state.putUUID(MinminSpiderController.TAG_HORDE_ID, hordeId);
            state.putInt(MinminSpiderController.TAG_HORDE_TARGET_SIZE, clamped);
            state.putBoolean(MinminSpiderController.TAG_PENDING_HORDE_SPAWN, false);
            state.putBoolean(MinminSpiderController.TAG_HORDE_INITIALIZED, true);
            if (nestPos != null) {
                MinminSpiderController.writeNestToTag(state, nestPos);
            }
        }
        MobModuleSpawnService.spawnWithExplicitModule(sibling, level, ModuleRegistry.get(MinminSpiderModule.ID));
        return sibling;
    }

    @Nullable
    public static CaveSpider spawnHordeMember(
            ServerLevel level,
            double x,
            double y,
            double z,
            UUID hordeId,
            int targetSize
    ) {
        return spawnHordeMember(level, x, y, z, hordeId, targetSize, null);
    }

    /**
     * Picks or returns a shared dry, open-air (or cobweb) patrol waypoint for the horde leader:
     * strictly stays inside {@value MinminSpiderMath#NEST_PATROL_MAX_RADIUS} blocks of the bound
     * cobweb nest when one exists, or wanders freely when homeless.
     */
    @Nullable
    static Vec3 getOrPickPatrolTarget(ServerLevel level, HordeRecord record, CaveSpider leader, long gameTime) {
        BlockPos nest = record.nestPos;
        if (record.patrolTarget != null
                && gameTime < record.patrolExpiresTick
                && leader.distanceToSqr(record.patrolTarget) > 2.25
                && (nest == null
                || MinminSpiderMath.isWithinNestTether(
                record.patrolTarget.x, record.patrolTarget.y, record.patrolTarget.z,
                nest.getX(), nest.getY(), nest.getZ()))) {
            return record.patrolTarget;
        }
        RandomSource random = leader.getRandom();
        BlockPos.MutableBlockPos cursor = record.scratchPos;
        double originX = nest != null ? (nest.getX() + 0.5) : leader.getX();
        double originZ = nest != null ? (nest.getZ() + 0.5) : leader.getZ();
        int baseY = leader.getBlockY();
        for (int attempt = 0; attempt < 10; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double dist = nest != null
                    ? (1.5 + random.nextDouble() * (MinminSpiderMath.NEST_PATROL_MAX_RADIUS - 1.5))
                    : (4.0 + random.nextDouble() * 6.0);
            int tx = (int) Math.floor(originX + Math.cos(angle) * dist);
            int tz = (int) Math.floor(originZ + Math.sin(angle) * dist);
            for (int dy = 0; dy <= 2; dy++) {
                int y = baseY + (dy == 2 ? -1 : dy);
                if (nest != null && !MinminSpiderMath.isWithinNestTether(
                        tx + 0.5, y, tz + 0.5, nest.getX(), nest.getY(), nest.getZ())) {
                    continue;
                }
                if (MinminSpiderController.isFluidHazardous(level, tx, y, tz, cursor)) {
                    continue;
                }
                cursor.set(tx, y, tz);
                if (level.isLoaded(cursor)
                        && (level.getBlockState(cursor).is(Blocks.COBWEB)
                        || level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty())) {
                    Vec3 chosen = new Vec3(tx + 0.5, y, tz + 0.5);
                    record.patrolTarget = chosen;
                    record.patrolExpiresTick = gameTime + PATROL_RETARGET_INTERVAL_TICKS;
                    return chosen;
                }
            }
        }
        return null;
    }

    /**
     * Picks a smooth 3D crawl destination strictly inside {@code nest} (or one of its directly
     * connected dry {@link Blocks#COBWEB} neighbor blocks) so calm spiders weave naturally through
     * their cobweb nest without leaving it.
     */
    static void pickCalmNestCrawlTarget(
            ServerLevel level,
            BlockPos nest,
            RandomSource random,
            MinminRuntimeState runtime
    ) {
        int baseX = nest.getX();
        int baseY = nest.getY();
        int baseZ = nest.getZ();
        BlockPos.MutableBlockPos cursor = runtime.scratchPos;

        // 50% chance to explore a directly adjacent connected cobweb block (e.g. mineshaft web cluster)
        if (random.nextBoolean()) {
            int dx = random.nextInt(3) - 1;
            int dy = random.nextInt(3) - 1;
            int dz = random.nextInt(3) - 1;
            if (dx != 0 || dy != 0 || dz != 0) {
                cursor.set(baseX + dx, baseY + dy, baseZ + dz);
                if (level.isLoaded(cursor)
                        && level.getBlockState(cursor).is(Blocks.COBWEB)
                        && level.getFluidState(cursor).isEmpty()) {
                    baseX += dx;
                    baseY += dy;
                    baseZ += dz;
                }
            }
        }
        double tx = baseX + 0.18 + random.nextDouble() * 0.64;
        double ty = baseY + 0.15 + random.nextDouble() * 0.68;
        double tz = baseZ + 0.18 + random.nextDouble() * 0.64;
        runtime.setDesiredMove(tx, ty, tz);
    }

    /**
     * Finds and caches (40 ticks across the horde) a clean pillar/wall-climb route up to an elevated
     * cobweb nest (including cobwebs hanging under overhangs next to pillars or walls), so spiders
     * walk to the pillar base and climb straight up the face instead of jumping uselessly in empty air.
     * Returns {@code null} if the cobweb is pure floating mid-air with no climbable column below it.
     */
    @Nullable
    static NestClimbRoute getOrFindNestClimbRoute(
            ServerLevel level,
            HordeRecord record,
            BlockPos nest,
            long gameTime
    ) {
        if (gameTime < record.climbRouteExpiresTick
                && (record.cachedClimbRoute == null
                || level.getBlockState(record.cachedClimbRoute.cobwebEntry).is(Blocks.COBWEB))) {
            return record.cachedClimbRoute;
        }
        NestClimbRoute found = computeNestClimbRoute(level, nest, record.scratchPos);
        record.cachedClimbRoute = found;
        record.climbRouteExpiresTick = gameTime + MinminSpiderMath.COBWEB_CACHE_TTL_TICKS;
        return found;
    }

    @Nullable
    private static NestClimbRoute computeNestClimbRoute(
            ServerLevel level,
            BlockPos nest,
            BlockPos.MutableBlockPos scratch
    ) {
        // Check nest itself first, then any adjacent connected dry cobwebs (lowest first if hanging chain)
        BlockPos[] candidates = new BlockPos[6];
        int candCount = 0;
        // Prefer a connected cobweb directly below nest first (e.g. hanging web column)
        scratch.set(nest.getX(), nest.getY() - 1, nest.getZ());
        if (level.isLoaded(scratch)
                && level.getBlockState(scratch).is(Blocks.COBWEB)
                && level.getFluidState(scratch).isEmpty()) {
            candidates[candCount++] = scratch.immutable();
        }
        candidates[candCount++] = nest;
        for (int[] off : TOUCH_OFFSETS) {
            if (off[1] != 0) {
                continue;
            }
            scratch.set(nest.getX() + off[0], nest.getY(), nest.getZ() + off[2]);
            if (level.isLoaded(scratch)
                    && level.getBlockState(scratch).is(Blocks.COBWEB)
                    && level.getFluidState(scratch).isEmpty()) {
                candidates[candCount++] = scratch.immutable();
            }
        }

        int minBuildY = level.getMinBuildHeight();
        // Pass 1: direct clear shaft under candidate cobweb with a continuous solid pillar/wall alongside it
        for (int c = 0; c < candCount; c++) {
            BlockPos cw = candidates[c];
            int cx = cw.getX();
            int cy = cw.getY();
            int cz = cw.getZ();

            int floorY = findOpenShaftFloorY(level, cx, cy, cz, minBuildY, scratch);
            if (floorY == Integer.MIN_VALUE || floorY >= cy) {
                continue;
            }
            // Check 4 cardinal pillar/wall columns right beside shaft (cx, floorY..cy-1, cz)
            for (int[] off : TOUCH_OFFSETS) {
                if (off[1] != 0) {
                    continue;
                }
                int wx = cx + off[0];
                int wz = cz + off[2];
                if (hasContinuousClimbableWall(level, wx, wz, floorY, cy - 1, scratch)) {
                    return new NestClimbRoute(cx, cz, wx, wz, floorY, cy, cw.immutable());
                }
            }
        }

        // Pass 2: pillar/wall standing 1 block out from the cobweb whose top is at cy - 1 (walk off top into web!)
        for (int c = 0; c < candCount; c++) {
            BlockPos cw = candidates[c];
            int cx = cw.getX();
            int cy = cw.getY();
            int cz = cw.getZ();
            for (int[] off : TOUCH_OFFSETS) {
                if (off[1] != 0) {
                    continue;
                }
                int px = cx + off[0];
                int pz = cz + off[2];
                // Must have open space at (px, cy, pz) so spider can step from pillar top straight into cw
                scratch.set(px, cy, pz);
                if (!level.isLoaded(scratch)
                        || !level.getFluidState(scratch).isEmpty()
                        || !level.getBlockState(scratch).getCollisionShape(level, scratch).isEmpty()) {
                    continue;
                }
                // Check the 4 sides around pillar (px, *, pz) for a climb shaft up to cy
                for (int[] side : TOUCH_OFFSETS) {
                    if (side[1] != 0) {
                        continue;
                    }
                    int ax = px + side[0];
                    int az = pz + side[2];
                    int floorY = findOpenShaftFloorY(level, ax, cy + 1, az, minBuildY, scratch);
                    if (floorY != Integer.MIN_VALUE
                            && floorY < cy
                            && hasContinuousClimbableWall(level, px, pz, floorY, cy - 1, scratch)) {
                        return new NestClimbRoute(ax, az, px, pz, floorY, cy, cw.immutable());
                    }
                }
            }
        }
        return null;
    }

    private static int findOpenShaftFloorY(
            ServerLevel level,
            int x,
            int topExclusiveY,
            int z,
            int minBuildY,
            BlockPos.MutableBlockPos scratch
    ) {
        int lowestCheck = Math.max(minBuildY, topExclusiveY - 10);
        for (int y = topExclusiveY - 1; y >= lowestCheck; y--) {
            scratch.set(x, y, z);
            if (!level.isLoaded(scratch) || !level.getFluidState(scratch).isEmpty()) {
                return Integer.MIN_VALUE;
            }
            BlockState state = level.getBlockState(scratch);
            if (!state.is(Blocks.COBWEB) && !state.getCollisionShape(level, scratch).isEmpty()) {
                // Solid dry floor block found at y -> walkable air sits at y + 1
                return y + 1;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean hasContinuousClimbableWall(
            ServerLevel level,
            int wallX,
            int wallZ,
            int fromY,
            int toY,
            BlockPos.MutableBlockPos scratch
    ) {
        for (int y = fromY; y <= toY; y++) {
            scratch.set(wallX, y, wallZ);
            if (!level.isLoaded(scratch)) {
                return false;
            }
            BlockState state = level.getBlockState(scratch);
            if (!state.is(Blocks.COBWEB) && state.getCollisionShape(level, scratch).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public static synchronized void resetReplenishCooldownForTests(ServerLevel level, UUID hordeId) {
        Map<UUID, HordeRecord> levelMap = HORDES_BY_LEVEL.get(level);
        if (levelMap != null) {
            HordeRecord record = levelMap.get(hordeId);
            if (record != null) {
                record.nextReplenishTick = -1L;
                record.cobwebCacheExpiresTick = -1L;
                record.enemyScanExpiresTick = -1L;
            }
        }
    }

    private static boolean isCobwebState(BlockState state) {
        return state.is(Blocks.COBWEB);
    }

    private static boolean isPlayerActiveNear(ServerLevel level, BlockPos pos) {
        if (level.players().isEmpty()) {
            return true;
        }
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        for (Player player : level.players()) {
            if (player.distanceToSqr(cx, cy, cz) <= MinminSpiderMath.PLAYER_BREED_ACTIVE_RADIUS_SQR) {
                return true;
            }
        }
        return false;
    }

    private static void pruneDeadMembers(ServerLevel level, HordeRecord record) {
        for (int i = record.members.size() - 1; i >= 0; i--) {
            CaveSpider member = record.members.get(i);
            if (member.isRemoved()
                    || !member.isAlive()
                    || member.level() != level
                    || !MinminSpiderModule.isMinminSpider(member)) {
                swapRemove(record.members, i);
                totalActiveMinmins = Math.max(0, totalActiveMinmins - 1);
            }
        }
    }

    private static void swapRemove(ArrayList<CaveSpider> list, int index) {
        int last = list.size() - 1;
        if (index != last) {
            list.set(index, list.get(last));
        }
        list.remove(last);
    }
}
