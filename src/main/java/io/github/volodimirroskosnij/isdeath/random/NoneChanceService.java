package io.github.volodimirroskosnij.isdeath.random;

import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Manages the per-player probability of spawning an eligible mob with 0 modules ("none").
 */
public final class NoneChanceService {

    public static final int BASE_PERCENT = 1;
    public static final int MAX_PERCENT = 10;
    public static final int JOIN_INCREMENT_PERCENT = 1;
    public static final double PLAYER_SEARCH_RADIUS = 128.0;

    private NoneChanceService() {
    }

    public static int clampPercent(int percent) {
        return Math.max(BASE_PERCENT, Math.min(MAX_PERCENT, percent));
    }

    public static boolean isEvenJoinTimestamp(long timeMillis, ZoneId zoneId) {
        Objects.requireNonNull(zoneId, "zoneId");
        LocalDateTime dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(timeMillis), zoneId);
        return isEvenJoinTimestamp(dateTime);
    }

    public static boolean isEvenJoinTimestamp(LocalDateTime dateTime) {
        Objects.requireNonNull(dateTime, "dateTime");
        int hour = dateTime.getHour();
        int minute = dateTime.getMinute();
        int second = dateTime.getSecond();
        int millis = dateTime.getNano() / 1_000_000;
        return (hour & 1) == 0 && (minute & 1) == 0 && (second & 1) == 0 && (millis & 1) == 0;
    }

    public static boolean onPlayerJoin(ServerPlayer player, long timeMillis, ZoneId zoneId) {
        if (player instanceof IsDeathPlayerData data && isEvenJoinTimestamp(timeMillis, zoneId)) {
            data.isdeath$incrementNonePercent();
            return true;
        }
        return false;
    }

    public static void onPlayerDeath(ServerPlayer player) {
        if (player instanceof IsDeathPlayerData data) {
            data.isdeath$resetNonePercent();
        }
    }

    public static void onPlayerCopy(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive) {
        if (!(newPlayer instanceof IsDeathPlayerData newData)) {
            return;
        }
        if (alive && oldPlayer instanceof IsDeathPlayerData oldData) {
            newData.isdeath$setNonePercent(oldData.isdeath$getNonePercent());
        } else {
            newData.isdeath$resetNonePercent();
        }
    }

    public static int resolveEffectiveNonePercent(ServerLevel level, Mob mob) {
        Player nearest = level.getNearestPlayer(mob, PLAYER_SEARCH_RADIUS);
        if (nearest instanceof IsDeathPlayerData data) {
            return clampPercent(data.isdeath$getNonePercent());
        }
        return BASE_PERCENT;
    }

    public static boolean shouldRollNone(long timeMillis, UUID mobUuid, double x, double y, double z, int nonePercent) {
        long seed = ModuleGridRandomizer.computeRollSeed(timeMillis, mobUuid, x, y, z);
        int roll = Math.floorMod(seed, 100);
        return roll < clampPercent(nonePercent);
    }
}
