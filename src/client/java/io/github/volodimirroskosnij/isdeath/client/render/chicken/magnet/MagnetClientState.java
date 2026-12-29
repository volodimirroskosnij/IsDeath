package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Client-side cache of head-perched {@code magnet} Chickens (for 3D head rendering on every
 * tracked player) and the local player's active HUD arrow tracking state.
 */
public final class MagnetClientState {

    public record HeadVisual(MagnetPole pole, boolean charged) {
    }

    private static final Map<Integer, HeadVisual> HEAD_BY_PLAYER_ID = new ConcurrentHashMap<>();
    private static volatile IsDeathNetworking.MagnetHudSyncPayload currentHud =
            IsDeathNetworking.MagnetHudSyncPayload.INACTIVE;

    private MagnetClientState() {
    }

    public static void applyHeadSync(IsDeathNetworking.MagnetHeadSyncPayload payload) {
        if (payload.hasMagnet()) {
            HEAD_BY_PLAYER_ID.put(payload.playerEntityId(), new HeadVisual(payload.pole(), payload.charged()));
        } else {
            HEAD_BY_PLAYER_ID.remove(payload.playerEntityId());
        }
    }

    public static void applyHudSync(IsDeathNetworking.MagnetHudSyncPayload payload) {
        currentHud = payload != null ? payload : IsDeathNetworking.MagnetHudSyncPayload.INACTIVE;
    }

    public static boolean hasAnyHeadVisuals() {
        return !HEAD_BY_PLAYER_ID.isEmpty();
    }

    @Nullable
    public static HeadVisual getHeadVisual(int playerEntityId) {
        return HEAD_BY_PLAYER_ID.get(playerEntityId);
    }

    public static boolean hasLocalPlayerHeadMagnet(@Nullable Player player) {
        return player != null && HEAD_BY_PLAYER_ID.containsKey(player.getId());
    }

    public static IsDeathNetworking.MagnetHudSyncPayload getCurrentHud() {
        return currentHud;
    }

    public static void clear() {
        HEAD_BY_PLAYER_ID.clear();
        currentHud = IsDeathNetworking.MagnetHudSyncPayload.INACTIVE;
    }
}
