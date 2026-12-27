package io.github.volodimirroskosnij.isdeath.spawn;

import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleTargetGoal;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import java.time.ZoneId;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * Registers Fabric server lifecycle hooks for mob module assignment and per-player none-chance updates.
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
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                NoneChanceService.onPlayerJoin(handler.getPlayer(), System.currentTimeMillis(), ZoneId.systemDefault()));

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayer player) {
                NoneChanceService.onPlayerDeath(player);
            }
        });

        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            NoneChanceService.onPlayerCopy(oldPlayer, newPlayer, alive);
            if (oldPlayer instanceof IsDeathLivingData oldData && newPlayer instanceof IsDeathLivingData newData) {
                newData.isdeath$setTotemBanned(oldData.isdeath$isTotemBanned());
            }
        });
    }
}
