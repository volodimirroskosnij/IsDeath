package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import java.util.HashMap;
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
import org.jetbrains.annotations.Nullable;

/**
 * Server-wide persistent {@link SavedData} (stored in the Overworld root storage) tracking every
 * paired {@link MagnetChickenModule} couple across all dimensions and unloaded chunks for:
 * <ul>
 *   <li>O(1) real-time 3D HUD arrow coordinate and dimension tracking across unlimited distance,</li>
 *   <li>atomic paired lightning-charge propagation ({@code pairCharged}),</li>
 *   <li>atomic paired death propagation ({@code pairDead}),</li>
 *   <li>safe respawn preservation if a player dies while wearing their Magnet Chicken on their head.</li>
 * </ul>
 */
public final class MagnetPairWorldState extends SavedData {

    private static final String DATA_NAME = "isdeath_magnet_pairs";
    private static final String TAG_PAIRS = "pairs";
    private static final String TAG_PAIR_ID = "pairId";
    private static final String TAG_CHARGED = "charged";
    private static final String TAG_DEAD = "dead";
    private static final String TAG_RED = "red";
    private static final String TAG_BLUE = "blue";

    private static final String TAG_UUID = "uuid";
    private static final String TAG_TAMED = "tamed";
    private static final String TAG_OWNER = "owner";
    private static final String TAG_ON_HEAD = "onHead";
    private static final String TAG_CARRIER = "carrier";
    private static final String TAG_WAITING_RESPAWN = "waitingRespawn";
    private static final String TAG_DIM = "dim";
    private static final String TAG_X = "x";
    private static final String TAG_Y = "y";
    private static final String TAG_Z = "z";
    private static final String TAG_HEALTH = "health";
    private static final String TAG_NAME = "name";

    public static final class PoleEntry {
        public UUID chickenUuid;
        public final MagnetPole pole;
        public boolean tamed;
        @Nullable
        public UUID ownerUuid;
        public boolean onHead;
        @Nullable
        public UUID headCarrierUuid;
        public boolean waitingRespawn;
        public ResourceKey<Level> dimension;
        public double x;
        public double y;
        public double z;
        public float health;
        @Nullable
        public String customNameJson;

        public PoleEntry(
                UUID chickenUuid,
                MagnetPole pole,
                ResourceKey<Level> dimension,
                double x,
                double y,
                double z
        ) {
            this.chickenUuid = chickenUuid;
            this.pole = pole;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.health = (float) MagnetChickenMath.MAX_HEALTH;
        }

        public CompoundTag toNbt() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID(TAG_UUID, this.chickenUuid);
            tag.putBoolean(TAG_TAMED, this.tamed);
            if (this.ownerUuid != null) {
                tag.putUUID(TAG_OWNER, this.ownerUuid);
            }
            tag.putBoolean(TAG_ON_HEAD, this.onHead);
            if (this.headCarrierUuid != null) {
                tag.putUUID(TAG_CARRIER, this.headCarrierUuid);
            }
            tag.putBoolean(TAG_WAITING_RESPAWN, this.waitingRespawn);
            tag.putString(TAG_DIM, this.dimension.location().toString());
            tag.putDouble(TAG_X, this.x);
            tag.putDouble(TAG_Y, this.y);
            tag.putDouble(TAG_Z, this.z);
            tag.putFloat(TAG_HEALTH, this.health);
            if (this.customNameJson != null && !this.customNameJson.isEmpty()) {
                tag.putString(TAG_NAME, this.customNameJson);
            }
            return tag;
        }

        @Nullable
        public static PoleEntry fromNbt(CompoundTag tag, MagnetPole pole) {
            if (!tag.hasUUID(TAG_UUID)) {
                return null;
            }
            ResourceKey<Level> dim = parseDimension(tag.getString(TAG_DIM));
            PoleEntry entry = new PoleEntry(
                    tag.getUUID(TAG_UUID),
                    pole,
                    dim,
                    tag.getDouble(TAG_X),
                    tag.getDouble(TAG_Y),
                    tag.getDouble(TAG_Z)
            );
            entry.tamed = tag.getBoolean(TAG_TAMED);
            entry.ownerUuid = tag.hasUUID(TAG_OWNER) ? tag.getUUID(TAG_OWNER) : null;
            entry.onHead = tag.getBoolean(TAG_ON_HEAD);
            entry.headCarrierUuid = tag.hasUUID(TAG_CARRIER) ? tag.getUUID(TAG_CARRIER) : null;
            entry.waitingRespawn = tag.getBoolean(TAG_WAITING_RESPAWN);
            entry.health = tag.contains(TAG_HEALTH, Tag.TAG_FLOAT)
                    ? tag.getFloat(TAG_HEALTH)
                    : (float) MagnetChickenMath.MAX_HEALTH;
            entry.customNameJson = tag.contains(TAG_NAME, Tag.TAG_STRING)
                    ? tag.getString(TAG_NAME)
                    : null;
            return entry;
        }
    }

    public static final class PairRecord {
        public final UUID pairId;
        public boolean charged;
        public boolean dead;
        @Nullable
        public PoleEntry red;
        @Nullable
        public PoleEntry blue;

        public PairRecord(UUID pairId) {
            this.pairId = pairId;
        }

        @Nullable
        public PoleEntry getPole(MagnetPole pole) {
            return pole == MagnetPole.RED ? this.red : this.blue;
        }

        @Nullable
        public PoleEntry getPartner(MagnetPole myPole) {
            return myPole == MagnetPole.RED ? this.blue : this.red;
        }

        public void setPole(MagnetPole pole, @Nullable PoleEntry entry) {
            if (pole == MagnetPole.RED) {
                this.red = entry;
            } else {
                this.blue = entry;
            }
        }
    }

    private final Map<UUID, PairRecord> pairsById = new HashMap<>();

    public MagnetPairWorldState() {
    }

    public static MagnetPairWorldState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                MagnetPairWorldState::load,
                MagnetPairWorldState::new,
                DATA_NAME
        );
    }

    public static MagnetPairWorldState get(ServerLevel level) {
        return get(level.getServer());
    }

    public static MagnetPairWorldState load(CompoundTag tag) {
        MagnetPairWorldState state = new MagnetPairWorldState();
        ListTag list = tag.getList(TAG_PAIRS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            if (!item.hasUUID(TAG_PAIR_ID)) {
                continue;
            }
            PairRecord record = new PairRecord(item.getUUID(TAG_PAIR_ID));
            record.charged = item.getBoolean(TAG_CHARGED);
            record.dead = item.getBoolean(TAG_DEAD);
            if (item.contains(TAG_RED, Tag.TAG_COMPOUND)) {
                record.red = PoleEntry.fromNbt(item.getCompound(TAG_RED), MagnetPole.RED);
            }
            if (item.contains(TAG_BLUE, Tag.TAG_COMPOUND)) {
                record.blue = PoleEntry.fromNbt(item.getCompound(TAG_BLUE), MagnetPole.BLUE);
            }
            state.pairsById.put(record.pairId, record);
        }
        return state;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (PairRecord record : this.pairsById.values()) {
            CompoundTag item = new CompoundTag();
            item.putUUID(TAG_PAIR_ID, record.pairId);
            item.putBoolean(TAG_CHARGED, record.charged);
            item.putBoolean(TAG_DEAD, record.dead);
            if (record.red != null) {
                item.put(TAG_RED, record.red.toNbt());
            }
            if (record.blue != null) {
                item.put(TAG_BLUE, record.blue.toNbt());
            }
            list.add(item);
        }
        tag.put(TAG_PAIRS, list);
        return tag;
    }

    public synchronized PairRecord getOrCreatePair(UUID pairId) {
        PairRecord existing = this.pairsById.get(pairId);
        if (existing != null) {
            return existing;
        }
        PairRecord created = new PairRecord(pairId);
        this.pairsById.put(pairId, created);
        setDirty();
        return created;
    }

    @Nullable
    public synchronized PairRecord getPair(@Nullable UUID pairId) {
        return pairId != null ? this.pairsById.get(pairId) : null;
    }

    public synchronized boolean isPairDead(@Nullable UUID pairId) {
        PairRecord rec = pairId != null ? this.pairsById.get(pairId) : null;
        return rec != null && rec.dead;
    }

    public synchronized boolean isPairCharged(@Nullable UUID pairId) {
        PairRecord rec = pairId != null ? this.pairsById.get(pairId) : null;
        return rec != null && rec.charged;
    }

    public synchronized void upsertWorldPole(
            UUID pairId,
            MagnetPole pole,
            UUID chickenUuid,
            boolean tamed,
            @Nullable UUID ownerUuid,
            ResourceKey<Level> dimension,
            double x,
            double y,
            double z,
            float health,
            @Nullable String customNameJson
    ) {
        PairRecord record = getOrCreatePair(pairId);
        PoleEntry entry = record.getPole(pole);
        if (entry == null) {
            entry = new PoleEntry(chickenUuid, pole, dimension, x, y, z);
            record.setPole(pole, entry);
        } else {
            entry.chickenUuid = chickenUuid;
            entry.dimension = dimension;
            entry.x = x;
            entry.y = y;
            entry.z = z;
        }
        entry.tamed = tamed;
        entry.ownerUuid = ownerUuid;
        entry.onHead = false;
        entry.headCarrierUuid = null;
        entry.waitingRespawn = false;
        entry.health = health;
        entry.customNameJson = customNameJson;
        setDirty();
    }

    public synchronized void updateHeadPole(
            UUID pairId,
            MagnetPole pole,
            UUID chickenUuid,
            UUID carrierUuid,
            ResourceKey<Level> dimension,
            double x,
            double y,
            double z,
            float health,
            @Nullable String customNameJson,
            boolean waitingRespawn
    ) {
        PairRecord record = getOrCreatePair(pairId);
        PoleEntry entry = record.getPole(pole);
        if (entry == null) {
            entry = new PoleEntry(chickenUuid, pole, dimension, x, y, z);
            record.setPole(pole, entry);
        } else {
            entry.chickenUuid = chickenUuid;
            entry.dimension = dimension;
            entry.x = x;
            entry.y = y;
            entry.z = z;
        }
        entry.tamed = true;
        entry.ownerUuid = carrierUuid;
        entry.onHead = !waitingRespawn;
        entry.headCarrierUuid = carrierUuid;
        entry.waitingRespawn = waitingRespawn;
        entry.health = health;
        entry.customNameJson = customNameJson;
        setDirty();
    }

    public synchronized boolean markPairCharged(UUID pairId) {
        PairRecord record = getOrCreatePair(pairId);
        if (record.charged) {
            return false;
        }
        record.charged = true;
        setDirty();
        return true;
    }

    public synchronized boolean markPairDead(UUID pairId) {
        PairRecord record = getOrCreatePair(pairId);
        if (record.dead) {
            return false;
        }
        record.dead = true;
        if (record.red != null) {
            record.red.onHead = false;
            record.red.waitingRespawn = false;
        }
        if (record.blue != null) {
            record.blue.onHead = false;
            record.blue.waitingRespawn = false;
        }
        setDirty();
        return true;
    }

    public synchronized int pairCount() {
        return this.pairsById.size();
    }

    private static ResourceKey<Level> parseDimension(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Level.OVERWORLD;
        }
        ResourceLocation id = ResourceLocation.tryParse(raw);
        return id != null ? ResourceKey.create(Registries.DIMENSION, id) : Level.OVERWORLD;
    }
}
