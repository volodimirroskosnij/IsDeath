package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Server-side manager for head-perched {@link MagnetChickenModule} companions:
 * handles mounting ({@code Shift + Right-Click}), dismounting (looking up + {@code Shift + Right-Click}),
 * cross-dimension travel, player death respawn teleportation, lightning charge propagation,
 * paired death propagation, and throttled real-time S2C HUD tracking packets.
 */
public final class MagnetHeadManager {

    private static final int HUD_SYNC_INTERVAL_TICKS = 4;

    private MagnetHeadManager() {
    }

    public static boolean hasHeadMagnet(@Nullable ServerPlayer player) {
        return getHeadMagnet(player) != null;
    }

    @Nullable
    public static MagnetHeadSnapshot getHeadMagnet(@Nullable ServerPlayer player) {
        return player instanceof IsDeathPlayerData data ? data.isdeath$getHeadMagnet() : null;
    }

    /**
     * Mounts {@code chicken} onto the top of {@code player}'s head (strictly max 1, without touching
     * helmet/armor or vehicle/passenger slots).
     */
    public static boolean tryMountOnHead(ServerPlayer player, Chicken chicken, CompoundTag state) {
        if (!(player instanceof IsDeathPlayerData playerData)
                || playerData.isdeath$getHeadMagnet() != null
                || !chicken.isAlive()
                || chicken.isRemoved()) {
            return false;
        }
        if (!MagnetChickenController.isOwner(state, player)) {
            return false;
        }
        ServerLevel level = player.serverLevel();
        MagnetRuntimeState runtime = MagnetChickenController.getOrCreateRuntimeState(chicken);
        UUID pairId = MagnetChickenController.ensurePairId(chicken, state, runtime);
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);
        if (worldState.isPairDead(pairId)) {
            return false;
        }

        MagnetPole pole = MagnetChickenController.getPoleFromTag(state, runtime);
        boolean charged = state.getBoolean(MagnetChickenController.TAG_CHARGED)
                || worldState.isPairCharged(pairId);
        String customNameJson = chicken.hasCustomName()
                ? Component.Serializer.toJson(chicken.getCustomName())
                : null;

        MagnetHeadSnapshot snapshot = new MagnetHeadSnapshot(
                pairId,
                chicken.getUUID(),
                pole,
                charged,
                chicken.getHealth(),
                customNameJson
        );

        runtime.mountingToHead = true;
        playerData.isdeath$setHeadMagnet(snapshot);
        worldState.updateHeadPole(
                pairId,
                pole,
                chicken.getUUID(),
                player.getUUID(),
                level.dimension(),
                player.getX(),
                player.getEyeY() + 0.35,
                player.getZ(),
                chicken.getHealth(),
                customNameJson,
                false
        );

        chicken.discard();

        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                SoundEvents.CHICKEN_AMBIENT, SoundSource.NEUTRAL, 0.75f, 1.35f);
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.6f, 1.45f);
        IsDeathNetworking.broadcastMagnetHeadSync(player, snapshot);
        sendHudUpdateNow(player);
        return true;
    }

    /**
     * Handles C2S dismount request when the player looks up ({@code pitch <= -45°}) and performs
     * {@code Shift + Right-Click} with an empty main hand.
     */
    public static boolean tryDismountFromHead(ServerPlayer player) {
        if (!player.isAlive()
                || player.isSpectator()
                || !player.isShiftKeyDown()
                || !player.getMainHandItem().isEmpty()
                || !MagnetChickenMath.isLookingUpForDismount(player.getXRot())) {
            return false;
        }
        return dismountFromHeadInternal(player, false);
    }

    /**
     * Unmounts the head-perched Magnet Chicken into the world beside {@code player}
     * (callable directly by server logic and tests).
     */
    public static boolean dismountFromHeadInternal(ServerPlayer player, boolean skipLookCheck) {
        if (!(player instanceof IsDeathPlayerData playerData)) {
            return false;
        }
        MagnetHeadSnapshot head = playerData.isdeath$getHeadMagnet();
        if (head == null) {
            return false;
        }
        if (!skipLookCheck && !MagnetChickenMath.isLookingUpForDismount(player.getXRot())) {
            return false;
        }

        ServerLevel level = player.serverLevel();
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);
        playerData.isdeath$setHeadMagnet(null);
        IsDeathNetworking.broadcastMagnetHeadSync(player, null);
        IsDeathNetworking.sendMagnetHudSync(player, IsDeathNetworking.MagnetHudSyncPayload.INACTIVE);

        if (worldState.isPairDead(head.pairId())) {
            return false;
        }

        MagnetHeadSnapshot synced = head.withCharged(head.charged() || worldState.isPairCharged(head.pairId()));
        Chicken restored = MagnetChickenController.spawnRestoredFromHead(level, player, synced);
        if (restored == null) {
            playerData.isdeath$setHeadMagnet(synced);
            IsDeathNetworking.broadcastMagnetHeadSync(player, synced);
            sendHudUpdateNow(player);
            return false;
        }

        level.playSound(null, restored.getX(), restored.getY(), restored.getZ(),
                SoundEvents.CHICKEN_AMBIENT, SoundSource.NEUTRAL, 0.75f, 1.2f);
        return true;
    }

    /**
     * Preserves a head-perched Magnet Chicken when its wearer dies so it teleports alive to them
     * immediately upon respawn instead of dying with the player.
     */
    public static void onPlayerDeath(ServerPlayer player) {
        if (!(player instanceof IsDeathPlayerData data)) {
            return;
        }
        MagnetHeadSnapshot head = data.isdeath$getHeadMagnet();
        if (head == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);
        data.isdeath$setHeadMagnet(null);
        IsDeathNetworking.broadcastMagnetHeadSync(player, null);
        IsDeathNetworking.sendMagnetHudSync(player, IsDeathNetworking.MagnetHudSyncPayload.INACTIVE);

        if (worldState.isPairDead(head.pairId())) {
            data.isdeath$setPendingRespawnMagnet(null);
            return;
        }

        MagnetHeadSnapshot synced = head.withCharged(head.charged() || worldState.isPairCharged(head.pairId()));
        data.isdeath$setPendingRespawnMagnet(synced);
        worldState.updateHeadPole(
                synced.pairId(),
                synced.pole(),
                synced.chickenUuid(),
                player.getUUID(),
                level.dimension(),
                player.getX(),
                player.getY(),
                player.getZ(),
                synced.health(),
                synced.customNameJson(),
                true
        );
    }

    public static void onPlayerCopy(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive) {
        if (!(oldPlayer instanceof IsDeathPlayerData oldData)
                || !(newPlayer instanceof IsDeathPlayerData newData)) {
            return;
        }
        if (alive) {
            MagnetHeadSnapshot head = oldData.isdeath$getHeadMagnet();
            newData.isdeath$setHeadMagnet(head);
            newData.isdeath$setPendingRespawnMagnet(oldData.isdeath$getPendingRespawnMagnet());
        } else {
            MagnetHeadSnapshot pending = oldData.isdeath$getPendingRespawnMagnet();
            if (pending == null) {
                pending = oldData.isdeath$getHeadMagnet();
            }
            newData.isdeath$setHeadMagnet(null);
            newData.isdeath$setPendingRespawnMagnet(pending);
        }
    }

    public static void onPlayerAfterRespawn(ServerPlayer newPlayer, boolean alive) {
        if (!(newPlayer instanceof IsDeathPlayerData data)) {
            return;
        }
        ServerLevel level = newPlayer.serverLevel();
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);

        MagnetHeadSnapshot pending = data.isdeath$getPendingRespawnMagnet();
        if (pending != null) {
            data.isdeath$setPendingRespawnMagnet(null);
            if (!worldState.isPairDead(pending.pairId())) {
                MagnetHeadSnapshot synced = pending.withCharged(
                        pending.charged() || worldState.isPairCharged(pending.pairId())
                );
                MagnetChickenController.spawnRestoredFromHead(level, newPlayer, synced);
            }
            IsDeathNetworking.broadcastMagnetHeadSync(newPlayer, data.isdeath$getHeadMagnet());
            IsDeathNetworking.sendMagnetHudSync(newPlayer, IsDeathNetworking.MagnetHudSyncPayload.INACTIVE);
            return;
        }

        MagnetHeadSnapshot head = data.isdeath$getHeadMagnet();
        if (head != null) {
            if (worldState.isPairDead(head.pairId())) {
                data.isdeath$setHeadMagnet(null);
                IsDeathNetworking.broadcastMagnetHeadSync(newPlayer, null);
                IsDeathNetworking.sendMagnetHudSync(newPlayer, IsDeathNetworking.MagnetHudSyncPayload.INACTIVE);
            } else {
                MagnetHeadSnapshot synced = head.withCharged(
                        head.charged() || worldState.isPairCharged(head.pairId())
                );
                data.isdeath$setHeadMagnet(synced);
                worldState.updateHeadPole(
                        synced.pairId(), synced.pole(), synced.chickenUuid(), newPlayer.getUUID(),
                        level.dimension(), newPlayer.getX(), newPlayer.getEyeY() + 0.35, newPlayer.getZ(),
                        synced.health(), synced.customNameJson(), false
                );
                IsDeathNetworking.broadcastMagnetHeadSync(newPlayer, synced);
                sendHudUpdateNow(newPlayer);
            }
        }
    }

    public static void onPlayerJoin(ServerPlayer player) {
        if (!(player instanceof IsDeathPlayerData data)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);

        MagnetHeadSnapshot pending = data.isdeath$getPendingRespawnMagnet();
        if (pending != null && player.isAlive()) {
            data.isdeath$setPendingRespawnMagnet(null);
            if (!worldState.isPairDead(pending.pairId())) {
                MagnetHeadSnapshot synced = pending.withCharged(
                        pending.charged() || worldState.isPairCharged(pending.pairId())
                );
                MagnetChickenController.spawnRestoredFromHead(level, player, synced);
            }
        }

        MagnetHeadSnapshot head = data.isdeath$getHeadMagnet();
        if (head != null) {
            if (worldState.isPairDead(head.pairId())) {
                data.isdeath$setHeadMagnet(null);
                IsDeathNetworking.broadcastMagnetHeadSync(player, null);
                IsDeathNetworking.sendMagnetHudSync(player, IsDeathNetworking.MagnetHudSyncPayload.INACTIVE);
            } else {
                MagnetHeadSnapshot synced = head.withCharged(
                        head.charged() || worldState.isPairCharged(head.pairId())
                );
                data.isdeath$setHeadMagnet(synced);
                worldState.updateHeadPole(
                        synced.pairId(), synced.pole(), synced.chickenUuid(), player.getUUID(),
                        level.dimension(), player.getX(), player.getEyeY() + 0.35, player.getZ(),
                        synced.health(), synced.customNameJson(), false
                );
                IsDeathNetworking.broadcastMagnetHeadSync(player, synced);
                sendHudUpdateNow(player);
            }
        }
    }

    /**
     * Charges the player's head-perched Magnet Chicken AND its paired partner when lightning strikes the player.
     */
    public static void onPlayerStruckByLightning(ServerPlayer player) {
        if (!(player instanceof IsDeathPlayerData data)) {
            return;
        }
        MagnetHeadSnapshot head = data.isdeath$getHeadMagnet();
        if (head == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);
        if (worldState.isPairDead(head.pairId())) {
            return;
        }
        worldState.markPairCharged(head.pairId());
        if (!head.charged()) {
            MagnetHeadSnapshot charged = head.withCharged(true);
            data.isdeath$setHeadMagnet(charged);
            IsDeathNetworking.broadcastMagnetHeadSync(player, charged);
            playChargeEffects(level, player.getX(), player.getEyeY() + 0.4, player.getZ());
        }
        propagatePairCharge(level.getServer(), head.pairId(), head.chickenUuid());
    }

    /**
     * Immediately propagates lightning charge across all loaded dimensions and online head carriers
     * for {@code pairId}.
     */
    public static void propagatePairCharge(
            MinecraftServer server,
            UUID pairId,
            @Nullable UUID sourceChickenUuid
    ) {
        MagnetPairWorldState worldState = MagnetPairWorldState.get(server);
        worldState.markPairCharged(pairId);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof IsDeathPlayerData data) {
                MagnetHeadSnapshot head = data.isdeath$getHeadMagnet();
                if (head != null && pairId.equals(head.pairId()) && !head.charged()) {
                    MagnetHeadSnapshot charged = head.withCharged(true);
                    data.isdeath$setHeadMagnet(charged);
                    IsDeathNetworking.broadcastMagnetHeadSync(player, charged);
                    playChargeEffects(player.serverLevel(), player.getX(), player.getEyeY() + 0.4, player.getZ());
                }
                MagnetHeadSnapshot pending = data.isdeath$getPendingRespawnMagnet();
                if (pending != null && pairId.equals(pending.pairId()) && !pending.charged()) {
                    data.isdeath$setPendingRespawnMagnet(pending.withCharged(true));
                }
            }
        }

        MagnetPairWorldState.PairRecord rec = worldState.getPair(pairId);
        if (rec == null) {
            return;
        }
        for (MagnetPairWorldState.PoleEntry entry : new MagnetPairWorldState.PoleEntry[]{rec.red, rec.blue}) {
            if (entry == null || entry.chickenUuid.equals(sourceChickenUuid)) {
                continue;
            }
            ServerLevel targetLevel = server.getLevel(entry.dimension);
            if (targetLevel == null) {
                continue;
            }
            Entity found = targetLevel.getEntity(entry.chickenUuid);
            if (found instanceof Chicken partner && partner.isAlive()
                    && partner instanceof IsDeathMobData mobData
                    && MagnetChickenModule.isMagnetChicken(partner)) {
                MagnetChickenController.applyChargedLocally(targetLevel, partner, mobData.isdeath$getModuleState());
            }
        }
    }

    /**
     * Immediately propagates paired death across all online head carriers and all loaded dimensions
     * whenever either half of {@code pairId} dies.
     */
    public static void propagatePairDeath(
            MinecraftServer server,
            UUID pairId,
            @Nullable UUID deadChickenUuid
    ) {
        MagnetPairWorldState worldState = MagnetPairWorldState.get(server);
        worldState.markPairDead(pairId);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof IsDeathPlayerData data) {
                MagnetHeadSnapshot head = data.isdeath$getHeadMagnet();
                if (head != null && pairId.equals(head.pairId())) {
                    data.isdeath$setHeadMagnet(null);
                    IsDeathNetworking.broadcastMagnetHeadSync(player, null);
                    IsDeathNetworking.sendMagnetHudSync(player, IsDeathNetworking.MagnetHudSyncPayload.INACTIVE);
                    ServerLevel level = player.serverLevel();
                    level.playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                            SoundEvents.CHICKEN_DEATH, SoundSource.NEUTRAL, 0.9f, 1.15f);
                    level.sendParticles(ParticleTypes.POOF,
                            player.getX(), player.getEyeY() + 0.35, player.getZ(),
                            10, 0.2, 0.15, 0.2, 0.04);
                }
                MagnetHeadSnapshot pending = data.isdeath$getPendingRespawnMagnet();
                if (pending != null && pairId.equals(pending.pairId())) {
                    data.isdeath$setPendingRespawnMagnet(null);
                }
            }
        }

        MagnetPairWorldState.PairRecord rec = worldState.getPair(pairId);
        if (rec == null) {
            return;
        }
        for (MagnetPairWorldState.PoleEntry entry : new MagnetPairWorldState.PoleEntry[]{rec.red, rec.blue}) {
            if (entry == null || entry.chickenUuid.equals(deadChickenUuid)) {
                continue;
            }
            ServerLevel targetLevel = server.getLevel(entry.dimension);
            if (targetLevel == null) {
                continue;
            }
            Entity found = targetLevel.getEntity(entry.chickenUuid);
            if (found instanceof Chicken partner && partner.isAlive()
                    && MagnetChickenModule.isMagnetChicken(partner)) {
                MagnetChickenController.killFromPairLink(targetLevel, partner);
            }
        }
    }

    /**
     * Per-server-tick lightweight sync: skips players without a head magnet in O(1), updates
     * head-carrier coordinates in {@link MagnetPairWorldState}, and sends throttled HUD updates
     * every {@link #HUD_SYNC_INTERVAL_TICKS} ticks.
     */
    public static void onEndServerTick(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            return;
        }
        long gameTime = server.overworld().getGameTime();
        boolean hudTick = gameTime % HUD_SYNC_INTERVAL_TICKS == 0L;
        if (!hudTick) {
            return;
        }

        MagnetPairWorldState worldState = MagnetPairWorldState.get(server);
        for (int i = 0, size = players.size(); i < size; i++) {
            ServerPlayer player = players.get(i);
            if (!(player instanceof IsDeathPlayerData data)) {
                continue;
            }
            MagnetHeadSnapshot head = data.isdeath$getHeadMagnet();
            if (head == null) {
                continue;
            }
            if (!player.isAlive() || player.isRemoved()) {
                continue;
            }
            if (worldState.isPairDead(head.pairId())) {
                data.isdeath$setHeadMagnet(null);
                IsDeathNetworking.broadcastMagnetHeadSync(player, null);
                IsDeathNetworking.sendMagnetHudSync(player, IsDeathNetworking.MagnetHudSyncPayload.INACTIVE);
                continue;
            }
            if (!head.charged() && worldState.isPairCharged(head.pairId())) {
                head = head.withCharged(true);
                data.isdeath$setHeadMagnet(head);
                IsDeathNetworking.broadcastMagnetHeadSync(player, head);
            }
            ServerLevel level = player.serverLevel();
            worldState.updateHeadPole(
                    head.pairId(), head.pole(), head.chickenUuid(), player.getUUID(),
                    level.dimension(), player.getX(), player.getEyeY() + 0.35, player.getZ(),
                    head.health(), head.customNameJson(), false
            );
        }

        // Second pass sends fresh partner positions after all carriers updated their live coordinates
        for (int i = 0, size = players.size(); i < size; i++) {
            ServerPlayer player = players.get(i);
            if (player.isAlive() && !player.isRemoved() && hasHeadMagnet(player)) {
                sendHudUpdateNow(player);
            }
        }
    }

    /**
     * Resolves the current real-time HUD arrow payload for {@code player} based on their
     * head-perched Magnet Chicken and its partner's tracked coordinates &amp; dimension.
     */
    public static IsDeathNetworking.MagnetHudSyncPayload computeHudPayload(ServerPlayer player) {
        MagnetHeadSnapshot head = getHeadMagnet(player);
        if (head == null || !player.isAlive()) {
            return IsDeathNetworking.MagnetHudSyncPayload.INACTIVE;
        }
        ServerLevel level = player.serverLevel();
        MagnetPairWorldState worldState = MagnetPairWorldState.get(level);
        MagnetPairWorldState.PairRecord rec = worldState.getPair(head.pairId());
        if (rec == null || rec.dead) {
            return IsDeathNetworking.MagnetHudSyncPayload.INACTIVE;
        }
        MagnetPairWorldState.PoleEntry partner = rec.getPartner(head.pole());
        if (partner == null) {
            return IsDeathNetworking.MagnetHudSyncPayload.INACTIVE;
        }

        // Read live coordinates if partner is loaded in memory or worn by an online player
        MinecraftServer server = level.getServer();
        if (partner.onHead && partner.headCarrierUuid != null) {
            ServerPlayer carrier = server.getPlayerList().getPlayer(partner.headCarrierUuid);
            if (carrier != null && carrier.isAlive()) {
                partner.dimension = carrier.serverLevel().dimension();
                partner.x = carrier.getX();
                partner.y = carrier.getEyeY() + 0.35;
                partner.z = carrier.getZ();
            }
        } else {
            // Check player's current dimension first so a partner that just crossed a portal or teleported
            // into this world is detected immediately without ever falling back to portal guidance!
            Entity loaded = level.getEntity(partner.chickenUuid);
            if (loaded != null && loaded.isAlive()) {
                partner.dimension = level.dimension();
                partner.x = loaded.getX();
                partner.y = loaded.getY() + loaded.getBbHeight() * 0.5;
                partner.z = loaded.getZ();
            } else {
                ServerLevel partnerLevel = server.getLevel(partner.dimension);
                Entity inSaved = partnerLevel != null ? partnerLevel.getEntity(partner.chickenUuid) : null;
                if (inSaved != null && inSaved.isAlive()) {
                    partner.x = inSaved.getX();
                    partner.y = inSaved.getY() + inSaved.getBbHeight() * 0.5;
                    partner.z = inSaved.getZ();
                } else {
                    for (ServerLevel otherLevel : server.getAllLevels()) {
                        if (otherLevel == level || otherLevel == partnerLevel) {
                            continue;
                        }
                        Entity inOther = otherLevel.getEntity(partner.chickenUuid);
                        if (inOther != null && inOther.isAlive()) {
                            partner.dimension = otherLevel.dimension();
                            partner.x = inOther.getX();
                            partner.y = inOther.getY() + inOther.getBbHeight() * 0.5;
                            partner.z = inOther.getZ();
                            break;
                        }
                    }
                }
            }
        }

        boolean sameDimension = level.dimension().equals(partner.dimension);
        byte targetDimKind = MagnetChickenMath.encodeDimensionKind(partner.dimension);
        if (sameDimension) {
            return new IsDeathNetworking.MagnetHudSyncPayload(
                    true, head.pole(), true, targetDimKind, true,
                    partner.x, partner.y, partner.z
            );
        }

        // Cross-dimension: point to the nearest real portal toward the partner's dimension if one exists;
        // otherwise send hasTargetPos=false so the HUD arrow points statically at the miniature portal icon.
        BlockPos portalPos = MagnetPortalLocator.findNearestPortalForPlayer(player, targetDimKind);
        if (portalPos != null) {
            return new IsDeathNetworking.MagnetHudSyncPayload(
                    true, head.pole(), false, targetDimKind, true,
                    portalPos.getX() + 0.5, portalPos.getY() + 0.5, portalPos.getZ() + 0.5
            );
        }
        return new IsDeathNetworking.MagnetHudSyncPayload(
                true, head.pole(), false, targetDimKind, false,
                0.0, 0.0, 0.0
        );
    }

    public static void sendHudUpdateNow(ServerPlayer player) {
        IsDeathNetworking.sendMagnetHudSync(player, computeHudPayload(player));
    }

    static void playChargeEffects(ServerLevel level, double x, double y, double z) {
        level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.0f, 1.6f);
        level.playSound(null, x, y, z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.NEUTRAL, 0.8f, 1.4f);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 18, 0.35, 0.35, 0.35, 0.12);
        level.sendParticles(ParticleTypes.WAX_ON, x, y, z, 12, 0.3, 0.3, 0.3, 0.08);
    }

    static Vec3 findSafeDismountPos(ServerLevel level, ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        double horizLen = Math.hypot(look.x, look.z);
        double fx = horizLen > 1.0e-4 ? look.x / horizLen : -Math.sin(Math.toRadians(player.getYRot()));
        double fz = horizLen > 1.0e-4 ? look.z / horizLen : Math.cos(Math.toRadians(player.getYRot()));
        BlockPos front = BlockPos.containing(player.getX() + fx * 1.1, player.getY(), player.getZ() + fz * 1.1);
        if (MagnetFollowOwnerGoal.isSafeStandingSpot(level, front)) {
            return new Vec3(front.getX() + 0.5, front.getY(), front.getZ() + 0.5);
        }
        return new Vec3(player.getX(), player.getY() + 0.2, player.getZ());
    }
}
