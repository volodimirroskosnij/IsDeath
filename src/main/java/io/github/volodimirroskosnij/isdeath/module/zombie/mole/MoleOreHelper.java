package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;

/**
 * Detects natural ores around an idle Mole zombie by strict shortest 3D Euclidean distance
 * (bounding concentric shells by best found radius) and locks onto the complete 26-connected vein.
 */
public final class MoleOreHelper {

    public static final int ORE_SCAN_HORIZONTAL_RADIUS = 16;
    public static final int ORE_SCAN_VERTICAL_RADIUS = 8;
    public static final int ORE_SCAN_INTERVAL_TICKS = 40;
    public static final int ORE_UNREACHABLE_TIMEOUT_TICKS = 80;
    public static final int ORE_HARD_NO_PROGRESS_TIMEOUT_TICKS = 200;
    public static final int ORE_COOLDOWN_MIN_TICKS = 400;
    public static final int ORE_COOLDOWN_MAX_TICKS = 800;
    public static final int ORE_IGNORE_DURATION_TICKS = 600;
    public static final int MAX_VEIN_BLOCKS = 32;

    private static final class OreRegistryHolder {
        private static final TagKey<Block> CONVENTIONAL_ORES =
                TagKey.create(Registries.BLOCK, new ResourceLocation("c", "ores"));

        private static final Set<Block> VANILLA_ORES = Set.of(
                Blocks.COAL_ORE,
                Blocks.DEEPSLATE_COAL_ORE,
                Blocks.IRON_ORE,
                Blocks.DEEPSLATE_IRON_ORE,
                Blocks.COPPER_ORE,
                Blocks.DEEPSLATE_COPPER_ORE,
                Blocks.GOLD_ORE,
                Blocks.DEEPSLATE_GOLD_ORE,
                Blocks.REDSTONE_ORE,
                Blocks.DEEPSLATE_REDSTONE_ORE,
                Blocks.LAPIS_ORE,
                Blocks.DEEPSLATE_LAPIS_ORE,
                Blocks.DIAMOND_ORE,
                Blocks.DEEPSLATE_DIAMOND_ORE,
                Blocks.EMERALD_ORE,
                Blocks.DEEPSLATE_EMERALD_ORE,
                Blocks.NETHER_GOLD_ORE,
                Blocks.NETHER_QUARTZ_ORE,
                Blocks.ANCIENT_DEBRIS
        );
    }

    private MoleOreHelper() {
    }

    public static boolean isOreBlock(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        // Fast-reject the most common underground blocks before touching HashSet or tag lookups
        if (block == Blocks.STONE
                || block == Blocks.DEEPSLATE
                || block == Blocks.DIRT
                || block == Blocks.GRAVEL
                || block == Blocks.GRANITE
                || block == Blocks.DIORITE
                || block == Blocks.ANDESITE
                || block == Blocks.TUFF
                || block == Blocks.WATER
                || block == Blocks.LAVA
                || block == Blocks.BEDROCK
                || block == Blocks.GRASS_BLOCK
                || block == Blocks.COBBLESTONE
                || block == Blocks.SAND
                || block == Blocks.SANDSTONE
                || block == Blocks.CLAY
                || block == Blocks.CALCITE
                || block == Blocks.DRIPSTONE_BLOCK
                || block == Blocks.NETHERRACK
                || block == Blocks.BLACKSTONE
                || block == Blocks.BASALT
                || block == Blocks.SNOW
                || block == Blocks.GRASS) {
            return false;
        }
        return OreRegistryHolder.VANILLA_ORES.contains(block)
                || state.is(OreRegistryHolder.CONVENTIONAL_ORES);
    }

    public static boolean isOreScanTick(int tickCount, int entityId) {
        return Math.floorMod(tickCount + entityId, ORE_SCAN_INTERVAL_TICKS) == 0;
    }

    public static int computeMaxShellBound(double bestDistSqr, int maxHorizontalRadius) {
        if (!Double.isFinite(bestDistSqr) || bestDistSqr <= 0.0) {
            return maxHorizontalRadius;
        }
        return Math.min(maxHorizontalRadius, (int) Math.floor(Math.sqrt(bestDistSqr)));
    }

    /**
     * Computes a randomized post-vein rest cooldown in {@code [400, 800]} ticks (20-40 seconds).
     */
    public static int computePostVeinCooldownTicks(RandomSource random) {
        return ORE_COOLDOWN_MIN_TICKS + random.nextInt(ORE_COOLDOWN_MAX_TICKS - ORE_COOLDOWN_MIN_TICKS + 1);
    }

    /**
     * Flood-fills the complete 26-connected ore vein around {@code seed} up to {@code maxBlocks}.
     */
    public static List<BlockPos> collectConnectedVein(ServerLevel level, BlockPos seed, int maxBlocks) {
        int cap = Math.max(1, maxBlocks);
        List<BlockPos> vein = new ArrayList<>();
        if (!level.isLoaded(seed)) {
            return vein;
        }
        BlockState seedState = level.getBlockState(seed);
        if (!isOreBlock(seedState) || seedState.getDestroySpeed(level, seed) < 0.0f) {
            return vein;
        }

        BlockPos immutableSeed = seed.immutable();
        LongOpenHashSet visited = new LongOpenHashSet();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(immutableSeed.asLong());
        queue.add(immutableSeed);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty() && vein.size() < cap) {
            BlockPos current = queue.poll();
            vein.add(current);
            for (int dy = -1; dy <= 1; dy++) {
                int y = current.getY() + dy;
                if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
                    continue;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        cursor.set(current.getX() + dx, y, current.getZ() + dz);
                        long key = cursor.asLong();
                        if (visited.contains(key) || !level.isLoaded(cursor)) {
                            continue;
                        }
                        BlockState neighborState = level.getBlockState(cursor);
                        if (isOreBlock(neighborState) && neighborState.getDestroySpeed(level, cursor) >= 0.0f) {
                            visited.add(key);
                            queue.add(cursor.immutable());
                        }
                    }
                }
            }
        }
        return vein;
    }

    /**
     * Prunes already-broken/unloaded entries from {@code veinBlocks} and returns the closest remaining block.
     */
    @Nullable
    public static BlockPos selectNearestRemainingVeinBlock(
            ServerLevel level,
            Mob mob,
            List<BlockPos> veinBlocks
    ) {
        BlockPos best = null;
        double bestDistSqr = Double.MAX_VALUE;
        Iterator<BlockPos> iterator = veinBlocks.iterator();
        while (iterator.hasNext()) {
            BlockPos pos = iterator.next();
            if (!level.isLoaded(pos)) {
                iterator.remove();
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!isOreBlock(state) || state.getDestroySpeed(level, pos) < 0.0f) {
                iterator.remove();
                continue;
            }
            double distSqr = mob.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (distSqr < bestDistSqr) {
                bestDistSqr = distSqr;
                best = pos;
            }
        }
        return best;
    }

    @Nullable
    public static BlockPos findNearestOre(ServerLevel level, BlockPos origin) {
        return findNearestOre(level, origin, null, 0L);
    }

    @Nullable
    public static BlockPos findNearestOre(
            ServerLevel level,
            BlockPos origin,
            @Nullable Long2LongOpenHashMap ignoredUntilTick,
            long currentTick
    ) {
        if (ignoredUntilTick != null && !ignoredUntilTick.isEmpty()) {
            ObjectIterator<Long2LongMap.Entry> it = ignoredUntilTick.long2LongEntrySet().fastIterator();
            while (it.hasNext()) {
                if (currentTick >= it.next().getLongValue()) {
                    it.remove();
                }
            }
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int ox = origin.getX();
        int oy = origin.getY();
        int oz = origin.getZ();
        int minY = Math.max(level.getMinBuildHeight(), oy - ORE_SCAN_VERTICAL_RADIUS);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, oy + ORE_SCAN_VERTICAL_RADIUS);
        if (minY > maxY) {
            return null;
        }

        int minChunkX = SectionPos.blockToSectionCoord(ox - ORE_SCAN_HORIZONTAL_RADIUS);
        int maxChunkX = SectionPos.blockToSectionCoord(ox + ORE_SCAN_HORIZONTAL_RADIUS);
        int minChunkZ = SectionPos.blockToSectionCoord(oz - ORE_SCAN_HORIZONTAL_RADIUS);
        int maxChunkZ = SectionPos.blockToSectionCoord(oz + ORE_SCAN_HORIZONTAL_RADIUS);
        int minSecY = SectionPos.blockToSectionCoord(minY);
        int maxSecY = SectionPos.blockToSectionCoord(maxY);

        int spanChunkX = maxChunkX - minChunkX + 1;
        int spanChunkZ = maxChunkZ - minChunkZ + 1;
        int spanSecY = maxSecY - minSecY + 1;
        LevelChunkSection[] oreSections = new LevelChunkSection[spanChunkX * spanChunkZ * spanSecY];
        boolean[] chunkHasOre = new boolean[spanChunkX * spanChunkZ];
        boolean anyOreSection = false;

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            int cxOff = cx - minChunkX;
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                int czOff = cz - minChunkZ;
                int colIdx = cxOff * spanChunkZ + czOff;
                LevelChunkSection[] sections = chunk.getSections();
                for (int sy = minSecY; sy <= maxSecY; sy++) {
                    int secIdx = chunk.getSectionIndexFromSectionY(sy);
                    if (secIdx < 0 || secIdx >= sections.length) {
                        continue;
                    }
                    LevelChunkSection section = sections[secIdx];
                    if (section != null && !section.hasOnlyAir() && section.maybeHas(MoleOreHelper::isOreBlock)) {
                        oreSections[(colIdx * spanSecY) + (sy - minSecY)] = section;
                        chunkHasOre[colIdx] = true;
                        anyOreSection = true;
                    }
                }
            }
        }
        if (!anyOreSection) {
            return null;
        }

        BlockPos bestPos = null;
        double bestDistSqr = (double) ORE_SCAN_HORIZONTAL_RADIUS * ORE_SCAN_HORIZONTAL_RADIUS + 0.01;
        int maxShell = ORE_SCAN_HORIZONTAL_RADIUS;

        for (int radius = 1; radius <= maxShell; radius++) {
            int minDy = Math.max(minY - oy, -radius);
            int maxDy = Math.min(maxY - oy, radius);

            for (int dx = -radius; dx <= radius; dx++) {
                double dxSqr = (double) dx * dx;
                if (dxSqr >= bestDistSqr) {
                    continue;
                }
                int wx = ox + dx;
                int cxOff = SectionPos.blockToSectionCoord(wx) - minChunkX;
                for (int dz = -radius; dz <= radius; dz++) {
                    double horizSqr = dxSqr + (double) dz * dz;
                    if (horizSqr >= bestDistSqr) {
                        continue;
                    }
                    int wz = oz + dz;
                    int czOff = SectionPos.blockToSectionCoord(wz) - minChunkZ;
                    int colIdx = cxOff * spanChunkZ + czOff;
                    if (!chunkHasOre[colIdx]) {
                        continue;
                    }
                    boolean onHorizShell = Math.abs(dx) == radius || Math.abs(dz) == radius;
                    int colBase = colIdx * spanSecY;
                    int localX = wx & 15;
                    int localZ = wz & 15;
                    for (int dy = minDy; dy <= maxDy; dy++) {
                        if (!onHorizShell && Math.abs(dy) != radius) {
                            continue;
                        }
                        double distSqr = horizSqr + (double) dy * dy;
                        if (distSqr >= bestDistSqr) {
                            continue;
                        }
                        int wy = oy + dy;
                        int syOff = SectionPos.blockToSectionCoord(wy) - minSecY;
                        LevelChunkSection section = oreSections[colBase + syOff];
                        if (section == null) {
                            continue;
                        }
                        BlockState state = section.getBlockState(localX, wy & 15, localZ);
                        if (!isOreBlock(state)) {
                            continue;
                        }
                        cursor.set(wx, wy, wz);
                        if (ignoredUntilTick != null
                                && ignoredUntilTick.getOrDefault(cursor.asLong(), -1L) > currentTick) {
                            continue;
                        }
                        if (state.getDestroySpeed(level, cursor) >= 0.0f) {
                            bestDistSqr = distSqr;
                            bestPos = cursor.immutable();
                            maxShell = computeMaxShellBound(bestDistSqr, ORE_SCAN_HORIZONTAL_RADIUS);
                        }
                    }
                }
            }
        }
        return bestPos;
    }
}
