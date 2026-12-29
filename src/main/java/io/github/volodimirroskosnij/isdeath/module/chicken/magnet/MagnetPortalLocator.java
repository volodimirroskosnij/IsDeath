package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TheEndPortalBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

/**
 * Lightweight, cached server-side portal locator for cross-dimension {@link MagnetChickenModule}
 * HUD arrow guidance:
 * <ul>
 *   <li>Uses Minecraft's spatial {@link PoiManager} index ({@link PoiTypes#NETHER_PORTAL}) for
 *       Nether Portals within {@value #NETHER_PORTAL_SEARCH_RADIUS} blocks (zero block scanning);</li>
 *   <li>Uses loaded chunk {@link TheEndPortalBlockEntity} maps for End Portals within
 *       {@value #END_PORTAL_SEARCH_CHUNK_RADIUS} chunks (plus the loaded End fountain around {@code (0, 0)});</li>
 *   <li>Caches per-player lookups with instant {@code O(1)} live-block invalidation when a portal breaks.</li>
 * </ul>
 */
public final class MagnetPortalLocator {

    public static final int NETHER_PORTAL_SEARCH_RADIUS = 128;
    public static final int END_PORTAL_SEARCH_CHUNK_RADIUS = 8;
    private static final long FOUND_CACHE_TTL_TICKS = 20L;
    private static final long MISS_CACHE_TTL_TICKS = 10L;

    private record CachedPortal(
            ResourceKey<Level> dimension,
            byte portalType,
            @Nullable BlockPos portalPos,
            BlockPos searchOrigin,
            long searchTick
    ) {
    }

    private static final Map<UUID, CachedPortal> CACHE = new ConcurrentHashMap<>();

    private MagnetPortalLocator() {
    }

    /**
     * Resolves the nearest active portal leading from {@code player}'s current dimension toward
     * {@code partnerDimKind}, or {@code null} if no matching portal exists in range.
     */
    @Nullable
    public static BlockPos findNearestPortalForPlayer(ServerPlayer player, byte partnerDimKind) {
        ServerLevel level = player.serverLevel();
        byte currentDimKind = MagnetChickenMath.encodeDimensionKind(level.dimension());
        byte portalType = MagnetChickenMath.resolveCrossDimensionPortalType(currentDimKind, partnerDimKind);
        if (portalType == MagnetChickenMath.PORTAL_SEARCH_NONE) {
            return null;
        }

        UUID playerUuid = player.getUUID();
        BlockPos origin = player.blockPosition();
        long gameTime = level.getGameTime();

        CachedPortal cached = CACHE.get(playerUuid);
        if (cached != null
                && cached.dimension().equals(level.dimension())
                && cached.portalType() == portalType) {
            if (cached.portalPos() != null) {
                boolean stillValid = isExpectedPortalBlock(level, cached.portalPos(), portalType);
                if (stillValid
                        && gameTime - cached.searchTick() < FOUND_CACHE_TTL_TICKS
                        && origin.distSqr(cached.searchOrigin()) < 16.0) {
                    return cached.portalPos();
                }
            } else if (gameTime - cached.searchTick() < MISS_CACHE_TTL_TICKS
                    && origin.distSqr(cached.searchOrigin()) < 9.0) {
                return null;
            }
        }

        BlockPos located = findNearestPortalDirect(level, origin, portalType);
        CACHE.put(playerUuid, new CachedPortal(level.dimension(), portalType, located, origin, gameTime));
        return located;
    }

    @Nullable
    public static BlockPos findNearestPortalDirect(ServerLevel level, BlockPos origin, byte portalType) {
        if (portalType == MagnetChickenMath.PORTAL_SEARCH_NETHER) {
            return findNearestNetherPortal(level, origin);
        }
        if (portalType == MagnetChickenMath.PORTAL_SEARCH_END) {
            return findNearestEndPortal(level, origin);
        }
        return null;
    }

    public static void invalidatePlayer(UUID playerUuid) {
        CACHE.remove(playerUuid);
    }

    public static void onServerStopping() {
        CACHE.clear();
    }

    @Nullable
    private static BlockPos findNearestNetherPortal(ServerLevel level, BlockPos origin) {
        Optional<BlockPos> found = level.getPoiManager().findClosest(
                holder -> holder.is(PoiTypes.NETHER_PORTAL),
                pos -> level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.NETHER_PORTAL),
                origin,
                NETHER_PORTAL_SEARCH_RADIUS,
                PoiManager.Occupancy.ANY
        );
        return found.orElse(null);
    }

    @Nullable
    private static BlockPos findNearestEndPortal(ServerLevel level, BlockPos origin) {
        int centerCx = origin.getX() >> 4;
        int centerCz = origin.getZ() >> 4;
        BlockPos bestPos = null;
        double bestDistSqr = Double.POSITIVE_INFINITY;

        for (int dx = -END_PORTAL_SEARCH_CHUNK_RADIUS; dx <= END_PORTAL_SEARCH_CHUNK_RADIUS; dx++) {
            for (int dz = -END_PORTAL_SEARCH_CHUNK_RADIUS; dz <= END_PORTAL_SEARCH_CHUNK_RADIUS; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(centerCx + dx, centerCz + dz);
                if (chunk == null) {
                    continue;
                }
                BlockPos candidate = findClosestEndPortalInChunk(level, chunk, origin);
                if (candidate != null) {
                    double distSqr = candidate.distSqr(origin);
                    if (distSqr < bestDistSqr) {
                        bestDistSqr = distSqr;
                        bestPos = candidate;
                    }
                }
            }
        }

        // In the End dimension, also check the loaded center exit fountain chunks around (0, 0)
        if (bestPos == null && Level.END.equals(level.dimension())) {
            for (int cx = -1; cx <= 0; cx++) {
                for (int cz = -1; cz <= 0; cz++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) {
                        continue;
                    }
                    BlockPos candidate = findClosestEndPortalInChunk(level, chunk, origin);
                    if (candidate != null) {
                        double distSqr = candidate.distSqr(origin);
                        if (distSqr < bestDistSqr) {
                            bestDistSqr = distSqr;
                            bestPos = candidate;
                        }
                    }
                }
            }
        }

        return bestPos;
    }

    @Nullable
    private static BlockPos findClosestEndPortalInChunk(ServerLevel level, LevelChunk chunk, BlockPos origin) {
        BlockPos best = null;
        double bestDistSqr = Double.POSITIVE_INFINITY;
        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            if (blockEntity instanceof TheEndPortalBlockEntity) {
                BlockPos pos = blockEntity.getBlockPos();
                if (level.getBlockState(pos).is(Blocks.END_PORTAL)) {
                    double distSqr = pos.distSqr(origin);
                    if (distSqr < bestDistSqr) {
                        bestDistSqr = distSqr;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    private static boolean isExpectedPortalBlock(ServerLevel level, BlockPos pos, byte portalType) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        if (portalType == MagnetChickenMath.PORTAL_SEARCH_NETHER) {
            return level.getBlockState(pos).is(Blocks.NETHER_PORTAL);
        }
        if (portalType == MagnetChickenMath.PORTAL_SEARCH_END) {
            return level.getBlockState(pos).is(Blocks.END_PORTAL);
        }
        return false;
    }
}
