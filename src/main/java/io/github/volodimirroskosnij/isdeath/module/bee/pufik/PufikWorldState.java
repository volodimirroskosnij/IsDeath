package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Server-wide persistent {@link SavedData} (stored in the Overworld root storage) tracking all
 * tamed {@link PufikBeeModule} bees with their dimension and last known chunk coordinates so
 * non-staying tamed Pufiks can be safely recalled to their owner from ANY distance and across
 * dimensions ({@code Overworld <-> Nether <-> End}), including unloaded chunks.
 */
public final class PufikWorldState extends SavedData {

    private static final String DATA_NAME = "isdeath_tamed_pufiks";
    private static final String TAG_ENTRIES = "entries";
    private static final String TAG_BEE_UUID = "bee";
    private static final String TAG_OWNER_UUID = "owner";
    private static final String TAG_DIMENSION = "dim";
    private static final String TAG_CHUNK_X = "cx";
    private static final String TAG_CHUNK_Z = "cz";
    private static final String TAG_STAYING = "staying";

    public record PufikRecallEntry(
            UUID beeUuid,
            UUID ownerUuid,
            ResourceKey<Level> dimension,
            int chunkX,
            int chunkZ,
            boolean staying
    ) {
    }

    private final Map<UUID, PufikRecallEntry> entriesByBee = new HashMap<>();

    public PufikWorldState() {
    }

    public static PufikWorldState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                PufikWorldState::load,
                PufikWorldState::new,
                DATA_NAME
        );
    }

    public static PufikWorldState get(ServerLevel level) {
        return get(level.getServer());
    }

    public static PufikWorldState load(CompoundTag tag) {
        PufikWorldState state = new PufikWorldState();
        ListTag list = tag.getList(TAG_ENTRIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            if (!item.hasUUID(TAG_BEE_UUID) || !item.hasUUID(TAG_OWNER_UUID)) {
                continue;
            }
            UUID beeUuid = item.getUUID(TAG_BEE_UUID);
            UUID ownerUuid = item.getUUID(TAG_OWNER_UUID);
            ResourceKey<Level> dimension = parseDimension(item.getString(TAG_DIMENSION));
            int cx = item.getInt(TAG_CHUNK_X);
            int cz = item.getInt(TAG_CHUNK_Z);
            boolean staying = item.getBoolean(TAG_STAYING);
            state.entriesByBee.put(beeUuid, new PufikRecallEntry(beeUuid, ownerUuid, dimension, cx, cz, staying));
        }
        return state;
    }

    private static ResourceKey<Level> parseDimension(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Level.OVERWORLD;
        }
        ResourceLocation id = ResourceLocation.tryParse(raw);
        return id != null ? ResourceKey.create(Registries.DIMENSION, id) : Level.OVERWORLD;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (PufikRecallEntry entry : this.entriesByBee.values()) {
            CompoundTag item = new CompoundTag();
            item.putUUID(TAG_BEE_UUID, entry.beeUuid());
            item.putUUID(TAG_OWNER_UUID, entry.ownerUuid());
            item.putString(TAG_DIMENSION, entry.dimension().location().toString());
            item.putInt(TAG_CHUNK_X, entry.chunkX());
            item.putInt(TAG_CHUNK_Z, entry.chunkZ());
            item.putBoolean(TAG_STAYING, entry.staying());
            list.add(item);
        }
        tag.put(TAG_ENTRIES, list);
        return tag;
    }

    public void upsert(
            UUID beeUuid,
            UUID ownerUuid,
            ResourceKey<Level> dimension,
            int chunkX,
            int chunkZ,
            boolean staying
    ) {
        PufikRecallEntry next = new PufikRecallEntry(beeUuid, ownerUuid, dimension, chunkX, chunkZ, staying);
        PufikRecallEntry prev = this.entriesByBee.put(beeUuid, next);
        if (!next.equals(prev)) {
            setDirty();
        }
    }

    public boolean remove(UUID beeUuid) {
        if (this.entriesByBee.remove(beeUuid) != null) {
            setDirty();
            return true;
        }
        return false;
    }

    public boolean isEmpty() {
        return this.entriesByBee.isEmpty();
    }

    public PufikRecallEntry getEntry(UUID beeUuid) {
        return this.entriesByBee.get(beeUuid);
    }

    public List<PufikRecallEntry> getRecallableForOwner(UUID ownerUuid) {
        List<PufikRecallEntry> out = null;
        for (PufikRecallEntry entry : this.entriesByBee.values()) {
            if (!entry.staying() && entry.ownerUuid().equals(ownerUuid)) {
                if (out == null) {
                    out = new ArrayList<>(2);
                }
                out.add(entry);
            }
        }
        return out != null ? out : List.of();
    }
}
