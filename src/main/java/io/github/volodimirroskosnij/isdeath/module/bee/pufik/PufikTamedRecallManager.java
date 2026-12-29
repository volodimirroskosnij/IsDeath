package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Unlimited-distance and cross-dimension ({@code Overworld <-> Nether <-> End}) recall coordinator
 * for tamed, non-staying {@link PufikBeeModule} bees:
 * teleports or atomically transfers them safely to their online owner from ANY distance and ANY
 * dimension — including unloaded chunks — using temporary non-persistent radius-3
 * {@link TicketType} tickets, preserving UUID, saddle, and all cargo items with zero dupes.
 */
public final class PufikTamedRecallManager {

    private static final int RECALL_SCAN_INTERVAL_TICKS = 20;
    private static final long PENDING_CHUNK_TIMEOUT_TICKS = 50L;
    private static final int RECALL_TICKET_RADIUS = 3;
    private static final int RETRY_RECALL_TICKET_RADIUS = 4;
    private static final int MAX_CONFIRMED_MISSES_BEFORE_PRUNE = 3;

    private static final TicketType<ChunkPos> RECALL_TICKET = TicketType.create(
            "isdeath_pufik_recall",
            Comparator.comparingLong(ChunkPos::toLong),
            (int) PENDING_CHUNK_TIMEOUT_TICKS + 10
    );

    private record PendingChunkRecall(
            UUID beeUuid,
            UUID ownerUuid,
            ResourceKey<Level> sourceDimension,
            ChunkPos chunkPos,
            int ticketRadius,
            long expiresAtTick
    ) {
    }

    private static final class ServerRecallState {
        final PufikWorldState savedState;
        final Map<UUID, PendingChunkRecall> pendingByBee = new HashMap<>();
        final Map<UUID, Integer> consecutiveMisses = new HashMap<>();

        ServerRecallState(MinecraftServer server) {
            this.savedState = PufikWorldState.get(server);
        }
    }

    private static final Map<MinecraftServer, ServerRecallState> STATES = new WeakHashMap<>();

    private PufikTamedRecallManager() {
    }

    public static synchronized void onServerStopping(MinecraftServer server) {
        ServerRecallState state = STATES.remove(server);
        if (state != null) {
            for (PendingChunkRecall pending : state.pendingByBee.values()) {
                releaseRecallTicket(server, pending);
            }
            state.pendingByBee.clear();
        }
    }

    /**
     * Records or refreshes a tamed Pufik's persistent owner, dimension, staying flag, and chunk coords.
     */
    public static synchronized void syncTamedRecord(ServerLevel level, Bee bee, CompoundTag state) {
        if (!state.getBoolean(PufikBeeController.TAG_TAMED) || !state.hasUUID(PufikBeeController.TAG_OWNER_UUID)) {
            return;
        }
        UUID ownerUuid = state.getUUID(PufikBeeController.TAG_OWNER_UUID);
        boolean staying = state.getBoolean(PufikBeeController.TAG_STAYING);
        int cx = bee.chunkPosition().x;
        int cz = bee.chunkPosition().z;
        getOrCreateStateLocked(level.getServer()).savedState.upsert(
                bee.getUUID(), ownerUuid, level.dimension(), cx, cz, staying
        );
    }

    /**
     * Captures the exact final chunk coordinates of a tamed Pufik at the moment its chunk stops
     * tracking it (before async entity-storage unload finishes), without overwriting records during
     * death, discard, or cross-dimension transfer.
     */
    public static void onEntityUnload(ServerLevel level, Entity entity) {
        if (!(entity instanceof Bee bee)
                || !PufikBeeModule.isPufikBee(bee)
                || !(bee instanceof IsDeathMobData data)
                || PufikBeeController.isTransferringDimension(bee)) {
            return;
        }
        Entity.RemovalReason reason = bee.getRemovalReason();
        if (reason != null && (reason.shouldDestroy() || reason == Entity.RemovalReason.CHANGED_DIMENSION)) {
            return;
        }
        syncTamedRecord(level, bee, data.isdeath$getModuleState());
    }

    /**
     * Removes a dead or permanently discarded Pufik from persistent recall tracking.
     */
    public static synchronized void removeTamedRecord(ServerLevel level, Bee bee) {
        MinecraftServer server = level.getServer();
        ServerRecallState state = getOrCreateStateLocked(server);
        state.savedState.remove(bee.getUUID());
        state.consecutiveMisses.remove(bee.getUUID());
        PendingChunkRecall pending = state.pendingByBee.remove(bee.getUUID());
        if (pending != null) {
            releaseRecallTicket(server, pending);
        }
    }

    public static synchronized boolean hasPendingRecall(ServerLevel level, UUID beeUuid) {
        ServerRecallState state = STATES.get(level.getServer());
        return state != null && state.pendingByBee.containsKey(beeUuid);
    }

    public static synchronized String getDebugStatus(ServerLevel level, UUID beeUuid) {
        ServerRecallState state = STATES.get(level.getServer());
        if (state == null) {
            return "noState";
        }
        return "misses=" + state.consecutiveMisses.getOrDefault(beeUuid, 0)
                + ",pending=" + state.pendingByBee.get(beeUuid)
                + ",entry=" + state.savedState.getEntry(beeUuid);
    }

    public static void onEndServerTick(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        ServerRecallState state;
        synchronized (PufikTamedRecallManager.class) {
            state = STATES.get(server);
            if (state == null) {
                if (players.isEmpty()) {
                    return;
                }
                state = getOrCreateStateLocked(server);
            }
            if (state.savedState.isEmpty() && state.pendingByBee.isEmpty()) {
                return;
            }
        }

        long gameTime = server.overworld().getGameTime();
        processPendingChunkRecalls(server, state, gameTime);

        if (gameTime % RECALL_SCAN_INTERVAL_TICKS != 0L || players.isEmpty()) {
            return;
        }

        double tpDistSqr = PufikFollowOwnerGoal.TELEPORT_DISTANCE * PufikFollowOwnerGoal.TELEPORT_DISTANCE;
        for (int i = 0, size = players.size(); i < size; i++) {
            ServerPlayer player = players.get(i);
            if (!player.isAlive() || player.isRemoved() || player.isSpectator()) {
                continue;
            }
            List<PufikWorldState.PufikRecallEntry> recallable;
            synchronized (PufikTamedRecallManager.class) {
                recallable = state.savedState.getRecallableForOwner(player.getUUID());
            }
            if (recallable.isEmpty()) {
                continue;
            }

            ServerLevel ownerLevel = player.serverLevel();
            for (PufikWorldState.PufikRecallEntry entry : recallable) {
                ServerLevel sourceLevel = server.getLevel(entry.dimension());
                if (sourceLevel == null) {
                    continue;
                }
                boolean sameDimension = sourceLevel == ownerLevel;
                Entity loaded = sourceLevel.getEntity(entry.beeUuid());
                if (loaded instanceof Bee bee) {
                    synchronized (PufikTamedRecallManager.class) {
                        state.consecutiveMisses.remove(entry.beeUuid());
                    }
                    if (!bee.isAlive() || bee.isRemoved() || !PufikBeeModule.isPufikBee(bee)) {
                        synchronized (PufikTamedRecallManager.class) {
                            state.savedState.remove(entry.beeUuid());
                        }
                        continue;
                    }
                    if (PufikBeeModule.isStaying(bee) || bee.isVehicle()) {
                        continue;
                    }
                    if (sameDimension) {
                        if (bee.distanceToSqr(player) > tpDistSqr
                                && PufikFollowOwnerGoal.tryTeleportNearOwner(ownerLevel, bee, player)) {
                            synchronized (PufikTamedRecallManager.class) {
                                state.savedState.upsert(
                                        bee.getUUID(), player.getUUID(), ownerLevel.dimension(),
                                        bee.chunkPosition().x, bee.chunkPosition().z, false
                                );
                            }
                        }
                    } else {
                        Vec3 landing = PufikFollowOwnerGoal.findSafeTeleportPos(ownerLevel, player);
                        if (landing != null) {
                            transferBeeAcrossDimensions(sourceLevel, bee, ownerLevel, player, landing, state);
                        }
                    }
                    continue;
                }

                // Bee is currently in an unloaded chunk (same OR another dimension) -> verify safe
                // landing near owner first, then briefly load its chunk neighborhood in sourceLevel!
                int misses;
                synchronized (PufikTamedRecallManager.class) {
                    if (state.pendingByBee.containsKey(entry.beeUuid())) {
                        continue;
                    }
                    misses = state.consecutiveMisses.getOrDefault(entry.beeUuid(), 0);
                }
                if (PufikFollowOwnerGoal.findSafeTeleportPos(ownerLevel, player) == null) {
                    continue;
                }
                int radius = misses > 0 ? RETRY_RECALL_TICKET_RADIUS : RECALL_TICKET_RADIUS;
                ChunkPos savedChunk = new ChunkPos(entry.chunkX(), entry.chunkZ());
                sourceLevel.getChunkSource().addRegionTicket(
                        RECALL_TICKET, savedChunk, radius, savedChunk);
                sourceLevel.getChunk(savedChunk.x, savedChunk.z);
                PendingChunkRecall pending = new PendingChunkRecall(
                        entry.beeUuid(),
                        player.getUUID(),
                        sourceLevel.dimension(),
                        savedChunk,
                        radius,
                        gameTime + PENDING_CHUNK_TIMEOUT_TICKS
                );
                synchronized (PufikTamedRecallManager.class) {
                    state.pendingByBee.put(entry.beeUuid(), pending);
                }
            }
        }
    }

    private static void processPendingChunkRecalls(
            MinecraftServer server,
            ServerRecallState state,
            long gameTime
    ) {
        synchronized (PufikTamedRecallManager.class) {
            if (state.pendingByBee.isEmpty()) {
                return;
            }
        }

        List<PendingChunkRecall> snapshot;
        synchronized (PufikTamedRecallManager.class) {
            snapshot = List.copyOf(state.pendingByBee.values());
        }

        for (PendingChunkRecall pending : snapshot) {
            ServerLevel sourceLevel = server.getLevel(pending.sourceDimension());
            if (sourceLevel == null) {
                finishPendingRecall(server, state, pending);
                continue;
            }
            Entity loaded = sourceLevel.getEntity(pending.beeUuid());
            if (loaded instanceof Bee bee) {
                synchronized (PufikTamedRecallManager.class) {
                    state.consecutiveMisses.remove(pending.beeUuid());
                }
                ServerPlayer owner = server.getPlayerList().getPlayer(pending.ownerUuid());
                if (!bee.isAlive() || bee.isRemoved() || !PufikBeeModule.isPufikBee(bee)) {
                    synchronized (PufikTamedRecallManager.class) {
                        state.savedState.remove(pending.beeUuid());
                    }
                } else if (PufikBeeModule.isStaying(bee) || bee.isVehicle()) {
                    synchronized (PufikTamedRecallManager.class) {
                        state.savedState.upsert(
                                bee.getUUID(), pending.ownerUuid(), sourceLevel.dimension(),
                                bee.chunkPosition().x, bee.chunkPosition().z,
                                PufikBeeModule.isStaying(bee)
                        );
                    }
                } else if (owner != null && owner.isAlive() && !owner.isRemoved() && !owner.isSpectator()) {
                    ServerLevel ownerLevel = owner.serverLevel();
                    Vec3 landing = PufikFollowOwnerGoal.findSafeTeleportPos(ownerLevel, owner);
                    if (landing != null) {
                        if (sourceLevel == ownerLevel) {
                            PufikFollowOwnerGoal.teleportBeeTo(bee, owner, landing);
                            synchronized (PufikTamedRecallManager.class) {
                                state.savedState.upsert(
                                        bee.getUUID(), pending.ownerUuid(), ownerLevel.dimension(),
                                        bee.chunkPosition().x, bee.chunkPosition().z, false
                                );
                            }
                        } else {
                            transferBeeAcrossDimensions(sourceLevel, bee, ownerLevel, owner, landing, state);
                        }
                    }
                }
                finishPendingRecall(server, state, pending);
                continue;
            }

            if (gameTime >= pending.expiresAtTick()) {
                int checkRadius = Math.max(1, pending.ticketRadius() - 2);
                if (areNeighborhoodEntitiesLoaded(sourceLevel, pending.chunkPos(), checkRadius)) {
                    synchronized (PufikTamedRecallManager.class) {
                        int misses = state.consecutiveMisses.getOrDefault(pending.beeUuid(), 0) + 1;
                        if (misses >= MAX_CONFIRMED_MISSES_BEFORE_PRUNE) {
                            state.savedState.remove(pending.beeUuid());
                            state.consecutiveMisses.remove(pending.beeUuid());
                        } else {
                            state.consecutiveMisses.put(pending.beeUuid(), misses);
                        }
                    }
                }
                finishPendingRecall(server, state, pending);
            }
        }
    }

    /**
     * Atomically moves a tamed Pufik from {@code sourceLevel} to {@code targetLevel} at {@code landing},
     * closing open chest viewers, flushing cargo NBT, removing the source entity with
     * {@link Entity.RemovalReason#CHANGED_DIMENSION} (zero item drops, zero dupes), and spawning
     * the exact preserved entity with identical UUID in {@code targetLevel}.
     */
    private static boolean transferBeeAcrossDimensions(
            ServerLevel sourceLevel,
            Bee sourceBee,
            ServerLevel targetLevel,
            ServerPlayer owner,
            Vec3 landing,
            ServerRecallState state
    ) {
        if (!(sourceBee instanceof IsDeathMobData sourceData)) {
            return false;
        }
        PufikBeeController.prepareForDimensionTransfer(sourceLevel, sourceBee, sourceData.isdeath$getModuleState());

        CompoundTag saved = new CompoundTag();
        sourceBee.saveWithoutId(saved);

        Bee transferred = EntityType.BEE.create(targetLevel);
        if (transferred == null) {
            return false;
        }
        transferred.load(saved);
        transferred.moveTo(landing.x, landing.y, landing.z, owner.getYRot(), 0.0f);
        transferred.setYBodyRot(owner.getYRot());
        transferred.setYHeadRot(owner.getYRot());
        transferred.setXRot(0.0f);
        transferred.setDeltaMovement(Vec3.ZERO);
        transferred.fallDistance = 0.0f;
        transferred.getNavigation().stop();

        sourceBee.remove(Entity.RemovalReason.CHANGED_DIMENSION);
        if (!targetLevel.addFreshEntity(transferred)) {
            return false;
        }

        synchronized (PufikTamedRecallManager.class) {
            state.savedState.upsert(
                    transferred.getUUID(),
                    owner.getUUID(),
                    targetLevel.dimension(),
                    transferred.chunkPosition().x,
                    transferred.chunkPosition().z,
                    false
            );
        }
        return true;
    }

    private static boolean areNeighborhoodEntitiesLoaded(ServerLevel level, ChunkPos center, int chunkRadius) {
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                if (!level.areEntitiesLoaded(ChunkPos.asLong(center.x + dx, center.z + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void finishPendingRecall(
            MinecraftServer server,
            ServerRecallState state,
            PendingChunkRecall pending
    ) {
        synchronized (PufikTamedRecallManager.class) {
            for (Iterator<PendingChunkRecall> it = state.pendingByBee.values().iterator(); it.hasNext(); ) {
                if (it.next().beeUuid().equals(pending.beeUuid())) {
                    it.remove();
                    break;
                }
            }
        }
        releaseRecallTicket(server, pending);
    }

    private static void releaseRecallTicket(MinecraftServer server, PendingChunkRecall pending) {
        ServerLevel sourceLevel = server.getLevel(pending.sourceDimension());
        if (sourceLevel != null) {
            sourceLevel.getChunkSource().removeRegionTicket(
                    RECALL_TICKET, pending.chunkPos(), pending.ticketRadius(), pending.chunkPos());
        }
    }

    private static ServerRecallState getOrCreateStateLocked(MinecraftServer server) {
        return STATES.computeIfAbsent(server, ServerRecallState::new);
    }
}
