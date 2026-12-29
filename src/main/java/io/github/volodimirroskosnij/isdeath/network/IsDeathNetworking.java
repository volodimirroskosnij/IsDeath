package io.github.volodimirroskosnij.isdeath.network;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetHeadSnapshot;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import java.util.Collection;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;

/**
 * Dedicated Fabric Networking channels for Is Death:
 * <ul>
 *   <li>{@code isdeath:mob_sync} (S2C): modular/phantom mob visual ID, phantom flag, int payload, action flags;</li>
 *   <li>{@code isdeath:magnet_head_sync} (S2C): player head-perched Magnet Chicken visual state for all trackers;</li>
 *   <li>{@code isdeath:magnet_hud_sync} (S2C): partner target coordinates &amp; dimension for HUD 3D arrow;</li>
 *   <li>{@code isdeath:magnet_dismount} (C2S): client request to take off head-perched Magnet Chicken looking up.</li>
 * </ul>
 */
public final class IsDeathNetworking {

    public static final ResourceLocation MOB_SYNC_CHANNEL = new ResourceLocation(IsDeath.MOD_ID, "mob_sync");
    public static final ResourceLocation MAGNET_HEAD_SYNC_CHANNEL =
            new ResourceLocation(IsDeath.MOD_ID, "magnet_head_sync");
    public static final ResourceLocation MAGNET_HUD_SYNC_CHANNEL =
            new ResourceLocation(IsDeath.MOD_ID, "magnet_hud_sync");
    public static final ResourceLocation MAGNET_DISMOUNT_CHANNEL =
            new ResourceLocation(IsDeath.MOD_ID, "magnet_dismount");
    public static final int MAX_MODULE_ID_LENGTH = 64;

    private IsDeathNetworking() {
    }

    /**
     * Immutable S2C state snapshot for a single {@link Mob}.
     */
    public record MobSyncPayload(
            int entityId,
            String visualModuleId,
            boolean phantom,
            int moduleInt,
            byte actionFlags
    ) {
        public MobSyncPayload {
            visualModuleId = visualModuleId == null ? "" : visualModuleId;
        }
    }

    /**
     * Compact S2C snapshot telling clients whether a player is wearing a Magnet Chicken on their head.
     */
    public record MagnetHeadSyncPayload(
            int playerEntityId,
            boolean hasMagnet,
            MagnetPole pole,
            boolean charged
    ) {
    }

    /**
     * Compact S2C snapshot driving the client's bottom-right 3D HUD arrow and miniature dimension portal.
     * When {@code sameDimension} is {@code true}, {@code (targetX, targetY, targetZ)} is the partner's
     * live position; when {@code sameDimension} is {@code false} and {@code hasTargetPos} is {@code true},
     * it is the nearest matching portal leading toward the partner's dimension; when {@code hasTargetPos}
     * is {@code false}, the HUD arrow points statically at the miniature portal icon without spinning.
     */
    public record MagnetHudSyncPayload(
            boolean active,
            MagnetPole myPole,
            boolean sameDimension,
            byte targetDimensionKind,
            boolean hasTargetPos,
            double targetX,
            double targetY,
            double targetZ
    ) {
        public static final MagnetHudSyncPayload INACTIVE = new MagnetHudSyncPayload(
                false, MagnetPole.RED, true, (byte) 0, false, 0.0, 0.0, 0.0
        );
    }

    public static void encodeMobSync(FriendlyByteBuf buf, MobSyncPayload payload) {
        buf.writeVarInt(payload.entityId());
        buf.writeUtf(payload.visualModuleId(), MAX_MODULE_ID_LENGTH);
        buf.writeBoolean(payload.phantom());
        buf.writeVarInt(payload.moduleInt());
        buf.writeByte(payload.actionFlags());
    }

    public static MobSyncPayload decodeMobSync(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        String visualModuleId = buf.readUtf(MAX_MODULE_ID_LENGTH);
        boolean phantom = buf.readBoolean();
        int moduleInt = buf.readVarInt();
        byte actionFlags = buf.readByte();
        return new MobSyncPayload(entityId, visualModuleId, phantom, moduleInt, actionFlags);
    }

    public static void encodeMagnetHeadSync(FriendlyByteBuf buf, MagnetHeadSyncPayload payload) {
        buf.writeVarInt(payload.playerEntityId());
        buf.writeBoolean(payload.hasMagnet());
        if (payload.hasMagnet()) {
            buf.writeByte(payload.pole().getId());
            buf.writeBoolean(payload.charged());
        }
    }

    public static MagnetHeadSyncPayload decodeMagnetHeadSync(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        boolean hasMagnet = buf.readBoolean();
        if (!hasMagnet) {
            return new MagnetHeadSyncPayload(entityId, false, MagnetPole.RED, false);
        }
        MagnetPole pole = MagnetPole.fromId(buf.readByte());
        boolean charged = buf.readBoolean();
        return new MagnetHeadSyncPayload(entityId, true, pole, charged);
    }

    public static void encodeMagnetHudSync(FriendlyByteBuf buf, MagnetHudSyncPayload payload) {
        buf.writeBoolean(payload.active());
        if (payload.active()) {
            buf.writeByte(payload.myPole().getId());
            buf.writeBoolean(payload.sameDimension());
            buf.writeByte(payload.targetDimensionKind());
            buf.writeBoolean(payload.hasTargetPos());
            if (payload.hasTargetPos()) {
                buf.writeDouble(payload.targetX());
                buf.writeDouble(payload.targetY());
                buf.writeDouble(payload.targetZ());
            }
        }
    }

    public static MagnetHudSyncPayload decodeMagnetHudSync(FriendlyByteBuf buf) {
        boolean active = buf.readBoolean();
        if (!active) {
            return MagnetHudSyncPayload.INACTIVE;
        }
        MagnetPole myPole = MagnetPole.fromId(buf.readByte());
        boolean sameDim = buf.readBoolean();
        byte targetDimKind = buf.readByte();
        boolean hasTargetPos = buf.readBoolean();
        double tx = 0.0;
        double ty = 0.0;
        double tz = 0.0;
        if (hasTargetPos) {
            tx = buf.readDouble();
            ty = buf.readDouble();
            tz = buf.readDouble();
        }
        return new MagnetHudSyncPayload(true, myPole, sameDim, targetDimKind, hasTargetPos, tx, ty, tz);
    }

    /**
     * Returns {@code true} if {@code mob} carries any non-default Is Death visual/module sync data
     * that a newly tracking client needs to receive.
     */
    public static boolean hasNonDefaultSyncState(@Nullable Mob mob) {
        if (!(mob instanceof IsDeathMobData data)) {
            return false;
        }
        String visualId = data.isdeath$getVisualModuleId();
        return (visualId != null && !visualId.isEmpty())
                || data.isdeath$isPhantom()
                || data.isdeath$getModuleInt() != 0
                || data.isdeath$getActionFlags() != 0;
    }

    public static MobSyncPayload snapshot(Mob mob, IsDeathMobData data) {
        String visualId = data.isdeath$getVisualModuleId();
        return new MobSyncPayload(
                mob.getId(),
                visualId != null ? visualId : "",
                data.isdeath$isPhantom(),
                data.isdeath$getModuleInt(),
                data.isdeath$getActionFlags()
        );
    }

    public static void sendMobSyncToPlayer(ServerPlayer player, Mob mob) {
        if (!(mob instanceof IsDeathMobData data) || !ServerPlayNetworking.canSend(player, MOB_SYNC_CHANNEL)) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        encodeMobSync(buf, snapshot(mob, data));
        ServerPlayNetworking.send(player, MOB_SYNC_CHANNEL, buf);
    }

    public static void broadcastMobSyncToTracking(Mob mob) {
        if (mob.level().isClientSide
                || mob.isRemoved()
                || !(mob.level() instanceof ServerLevel serverLevel)
                || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        if (serverLevel.getEntity(mob.getId()) != mob) {
            return;
        }
        Collection<ServerPlayer> trackers = PlayerLookup.tracking(mob);
        if (trackers.isEmpty()) {
            return;
        }
        MobSyncPayload payload = snapshot(mob, data);
        for (ServerPlayer viewer : trackers) {
            if (ServerPlayNetworking.canSend(viewer, MOB_SYNC_CHANNEL)) {
                FriendlyByteBuf buf = PacketByteBufs.create();
                encodeMobSync(buf, payload);
                ServerPlayNetworking.send(viewer, MOB_SYNC_CHANNEL, buf);
            }
        }
    }

    public static void sendMagnetHeadSyncToPlayer(
            ServerPlayer viewer,
            ServerPlayer carrier,
            @Nullable MagnetHeadSnapshot head
    ) {
        if (!ServerPlayNetworking.canSend(viewer, MAGNET_HEAD_SYNC_CHANNEL)) {
            return;
        }
        MagnetHeadSyncPayload payload = head != null
                ? new MagnetHeadSyncPayload(carrier.getId(), true, head.pole(), head.charged())
                : new MagnetHeadSyncPayload(carrier.getId(), false, MagnetPole.RED, false);
        FriendlyByteBuf buf = PacketByteBufs.create();
        encodeMagnetHeadSync(buf, payload);
        ServerPlayNetworking.send(viewer, MAGNET_HEAD_SYNC_CHANNEL, buf);
    }

    public static void broadcastMagnetHeadSync(ServerPlayer carrier, @Nullable MagnetHeadSnapshot head) {
        sendMagnetHeadSyncToPlayer(carrier, carrier, head);
        if (carrier.isRemoved() || !(carrier.level() instanceof ServerLevel)) {
            return;
        }
        for (ServerPlayer viewer : PlayerLookup.tracking(carrier)) {
            if (viewer != carrier) {
                sendMagnetHeadSyncToPlayer(viewer, carrier, head);
            }
        }
    }

    public static void sendMagnetHudSync(ServerPlayer player, MagnetHudSyncPayload payload) {
        if (!ServerPlayNetworking.canSend(player, MAGNET_HUD_SYNC_CHANNEL)) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        encodeMagnetHudSync(buf, payload);
        ServerPlayNetworking.send(player, MAGNET_HUD_SYNC_CHANNEL, buf);
    }
}
