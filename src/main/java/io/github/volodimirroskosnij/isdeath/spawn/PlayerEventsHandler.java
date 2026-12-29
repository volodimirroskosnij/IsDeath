package io.github.volodimirroskosnij.isdeath.spawn;

import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikTamedRecallManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetHeadManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPortalLocator;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleTargetGoal;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import java.time.ZoneId;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * Registers Fabric server lifecycle hooks for mob module assignment, Magnet Chicken head/HUD
 * sync, Pufik cross-dimension recall, and per-player none-chance updates.
 */
public final class PlayerEventsHandler {

    private PlayerEventsHandler() {
    }

    public static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Mob mob && MoleTargetGoal.isTrackableNonPlayerTarget(mob)) {
                MoleTargetGoal.trackNonPlayerTarget(level, mob);
            }
            MobModuleSpawnService.onEntityLoad(entity, level);
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof Mob mob && MoleTargetGoal.isTrackableNonPlayerTarget(mob)) {
                MoleTargetGoal.untrackNonPlayerTarget(level, mob);
            }
            PhantomChickenManager.onEntityUnload(level, entity);
            PufikTamedRecallManager.onEntityUnload(level, entity);
        });

        ServerTickEvents.END_WORLD_TICK.register(PhantomChickenManager::onEndWorldTick);
        ServerTickEvents.END_SERVER_TICK.register(PufikTamedRecallManager::onEndServerTick);
        ServerTickEvents.END_SERVER_TICK.register(MagnetHeadManager::onEndServerTick);

        EntityTrackingEvents.START_TRACKING.register((trackedEntity, player) -> {
            if (trackedEntity instanceof Mob mob && IsDeathNetworking.hasNonDefaultSyncState(mob)) {
                IsDeathNetworking.sendMobSyncToPlayer(player, mob);
            } else if (trackedEntity instanceof ServerPlayer trackedPlayer
                    && MagnetHeadManager.hasHeadMagnet(trackedPlayer)) {
                IsDeathNetworking.sendMagnetHeadSyncToPlayer(
                        player, trackedPlayer, MagnetHeadManager.getHeadMagnet(trackedPlayer));
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(
                IsDeathNetworking.MAGNET_DISMOUNT_CHANNEL,
                (server, player, handler, buf, responseSender) ->
                        server.execute(() -> MagnetHeadManager.tryDismountFromHead(player))
        );

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            NoneChanceService.onPlayerJoin(player, System.currentTimeMillis(), ZoneId.systemDefault());
            MagnetHeadManager.onPlayerJoin(player);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                MagnetPortalLocator.invalidatePlayer(handler.getPlayer().getUUID()));

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayer player) {
                NoneChanceService.onPlayerDeath(player);
                MagnetHeadManager.onPlayerDeath(player);
            }
        });

        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            NoneChanceService.onPlayerCopy(oldPlayer, newPlayer, alive);
            if (oldPlayer instanceof IsDeathLivingData oldData && newPlayer instanceof IsDeathLivingData newData) {
                newData.isdeath$setTotemBanned(oldData.isdeath$isTotemBanned());
            }
            MagnetHeadManager.onPlayerCopy(oldPlayer, newPlayer, alive);
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                MagnetHeadManager.onPlayerAfterRespawn(newPlayer, alive));

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            if (MagnetHeadManager.hasHeadMagnet(player)) {
                IsDeathNetworking.broadcastMagnetHeadSync(player, MagnetHeadManager.getHeadMagnet(player));
                MagnetHeadManager.sendHudUpdateNow(player);
            }
        });
    }
}
