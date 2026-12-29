package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * Immutable snapshot of a tamed {@link MagnetChickenModule} perched on top of a player's head.
 * Persisted in player NBT and synchronized to tracking clients for 3D head rendering.
 */
public record MagnetHeadSnapshot(
        UUID pairId,
        UUID chickenUuid,
        MagnetPole pole,
        boolean charged,
        float health,
        @Nullable String customNameJson
) {

    private static final String TAG_PAIR_ID = "pairId";
    private static final String TAG_CHICKEN_UUID = "chickenUuid";
    private static final String TAG_POLE = "pole";
    private static final String TAG_CHARGED = "charged";
    private static final String TAG_HEALTH = "health";
    private static final String TAG_CUSTOM_NAME = "customName";

    public MagnetHeadSnapshot withCharged(boolean newCharged) {
        return newCharged == this.charged
                ? this
                : new MagnetHeadSnapshot(
                        this.pairId, this.chickenUuid, this.pole, newCharged, this.health, this.customNameJson
                );
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(TAG_PAIR_ID, this.pairId);
        tag.putUUID(TAG_CHICKEN_UUID, this.chickenUuid);
        tag.putByte(TAG_POLE, (byte) this.pole.getId());
        tag.putBoolean(TAG_CHARGED, this.charged);
        tag.putFloat(TAG_HEALTH, this.health);
        if (this.customNameJson != null && !this.customNameJson.isEmpty()) {
            tag.putString(TAG_CUSTOM_NAME, this.customNameJson);
        }
        return tag;
    }

    @Nullable
    public static MagnetHeadSnapshot fromNbt(@Nullable CompoundTag tag) {
        if (tag == null || !tag.hasUUID(TAG_PAIR_ID) || !tag.hasUUID(TAG_CHICKEN_UUID)) {
            return null;
        }
        UUID pairId = tag.getUUID(TAG_PAIR_ID);
        UUID chickenUuid = tag.getUUID(TAG_CHICKEN_UUID);
        MagnetPole pole = MagnetPole.fromId(tag.getByte(TAG_POLE));
        boolean charged = tag.getBoolean(TAG_CHARGED);
        float health = tag.contains(TAG_HEALTH, Tag.TAG_FLOAT)
                ? tag.getFloat(TAG_HEALTH)
                : (float) MagnetChickenMath.MAX_HEALTH;
        String customName = tag.contains(TAG_CUSTOM_NAME, Tag.TAG_STRING)
                ? tag.getString(TAG_CUSTOM_NAME)
                : null;
        return new MagnetHeadSnapshot(pairId, chickenUuid, pole, charged, health, customName);
    }
}
