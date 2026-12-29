package io.github.volodimirroskosnij.isdeath.module.chicken.phantom;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * Minimal per-dimension {@link SavedData} storing UUIDs of currently alive {@code phantom} Chickens
 * so that phantoms in unloaded chunks auto-discard immediately upon chunk reload after their owner dies.
 * Calls {@link #setDirty()} strictly on Phantom Chicken birth or death (zero disk writes during ticks).
 */
public final class PhantomWorldState extends SavedData {

    private static final String DATA_NAME = "isdeath_phantom_chickens";
    private static final String TAG_ALIVE_OWNERS = "alive_owners";

    private final Set<UUID> aliveOwners = new HashSet<>();

    public PhantomWorldState() {
    }

    public static PhantomWorldState get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                PhantomWorldState::load,
                PhantomWorldState::new,
                DATA_NAME
        );
    }

    public static PhantomWorldState load(CompoundTag tag) {
        PhantomWorldState state = new PhantomWorldState();
        ListTag list = tag.getList(TAG_ALIVE_OWNERS, Tag.TAG_INT_ARRAY);
        for (int i = 0; i < list.size(); i++) {
            state.aliveOwners.add(NbtUtils.loadUUID(list.get(i)));
        }
        return state;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (UUID uuid : this.aliveOwners) {
            list.add(NbtUtils.createUUID(uuid));
        }
        tag.put(TAG_ALIVE_OWNERS, list);
        return tag;
    }

    public boolean markAlive(UUID ownerUuid) {
        if (this.aliveOwners.add(ownerUuid)) {
            setDirty();
            return true;
        }
        return false;
    }

    public boolean markDead(UUID ownerUuid) {
        if (this.aliveOwners.remove(ownerUuid)) {
            setDirty();
            return true;
        }
        return false;
    }

    public boolean isAlive(@Nullable UUID ownerUuid) {
        return ownerUuid != null && this.aliveOwners.contains(ownerUuid);
    }

    public int aliveCount() {
        return this.aliveOwners.size();
    }
}
