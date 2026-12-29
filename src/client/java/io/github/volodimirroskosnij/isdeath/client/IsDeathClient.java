package io.github.volodimirroskosnij.isdeath.client;

import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetClientState;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetHudRenderer;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Client-side entrypoint registering S2C networking receivers ({@code mob_sync},
 * {@code magnet_head_sync}, {@code magnet_hud_sync}), the Magnet Chicken 3D HUD renderer,
 * and clean disconnect state resets.
 */
public final class IsDeathClient implements ClientModInitializer {

    private static final int MAX_PENDING_SYNCS = 512;
    private static final Map<Integer, IsDeathNetworking.MobSyncPayload> PENDING_SYNCS = new LinkedHashMap<>();

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(
                IsDeathNetworking.MOB_SYNC_CHANNEL,
                (client, handler, buf, responseSender) -> {
                    IsDeathNetworking.MobSyncPayload payload = IsDeathNetworking.decodeMobSync(buf);
                    client.execute(() -> applyOrQueuePayload(client.level, payload));
                }
        );

        ClientPlayNetworking.registerGlobalReceiver(
                IsDeathNetworking.MAGNET_HEAD_SYNC_CHANNEL,
                (client, handler, buf, responseSender) -> {
                    IsDeathNetworking.MagnetHeadSyncPayload payload = IsDeathNetworking.decodeMagnetHeadSync(buf);
                    client.execute(() -> MagnetClientState.applyHeadSync(payload));
                }
        );

        ClientPlayNetworking.registerGlobalReceiver(
                IsDeathNetworking.MAGNET_HUD_SYNC_CHANNEL,
                (client, handler, buf, responseSender) -> {
                    IsDeathNetworking.MagnetHudSyncPayload payload = IsDeathNetworking.decodeMagnetHudSync(buf);
                    client.execute(() -> MagnetClientState.applyHudSync(payload));
                }
        );

        HudRenderCallback.EVENT.register(MagnetHudRenderer::render);

        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof Mob mob && mob instanceof IsDeathMobData data) {
                IsDeathNetworking.MobSyncPayload pending = PENDING_SYNCS.remove(mob.getId());
                if (pending != null) {
                    applyToMob(mob, data, pending);
                }
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            PENDING_SYNCS.clear();
            FreakCatVictimTracker.clearClientGrabs();
            MagnetClientState.clear();
        });
    }

    private static void applyOrQueuePayload(
            ClientLevel level,
            IsDeathNetworking.MobSyncPayload payload
    ) {
        if (level == null) {
            return;
        }
        Entity entity = level.getEntity(payload.entityId());
        if (entity instanceof Mob mob && mob instanceof IsDeathMobData data) {
            PENDING_SYNCS.remove(payload.entityId());
            applyToMob(mob, data, payload);
            return;
        }
        if (PENDING_SYNCS.size() >= MAX_PENDING_SYNCS) {
            Iterator<Integer> it = PENDING_SYNCS.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        PENDING_SYNCS.put(payload.entityId(), payload);
    }

    private static void applyToMob(
            Mob mob,
            IsDeathMobData data,
            IsDeathNetworking.MobSyncPayload payload
    ) {
        data.isdeath$applyNetworkSync(
                mob,
                payload.visualModuleId(),
                payload.phantom(),
                payload.moduleInt(),
                payload.actionFlags()
        );
    }
}
