package io.github.volodimirroskosnij.isdeath.module.cat.freak;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Lightweight per-level registry tracking which {@link LivingEntity} victims are currently held
 * inside a {@link FreakCatModule} execution cutscene, with lock-free zero-overhead fast paths
 * whenever no Freak Cat cutscene is active on the server or client.
 */
public final class FreakCatVictimTracker {

    private static final Map<Level, Map<Integer, Cat>> SERVER_BY_LEVEL = new WeakHashMap<>();
    private static final Map<Level, Map<Integer, Cat>> CLIENT_BY_LEVEL = new WeakHashMap<>();

    private static volatile int activeServerGrabs;
    private static volatile int activeClientGrabs;

    private FreakCatVictimTracker() {
    }

    public static synchronized void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            Map<Integer, Cat> removed = SERVER_BY_LEVEL.remove(level);
            if (removed != null) {
                activeServerGrabs = Math.max(0, activeServerGrabs - removed.size());
            }
        }
        if (SERVER_BY_LEVEL.isEmpty()) {
            activeServerGrabs = 0;
        }
    }

    public static synchronized void registerServerGrab(Cat cat, LivingEntity victim) {
        Map<Integer, Cat> map = SERVER_BY_LEVEL.computeIfAbsent(cat.level(), ignored -> new HashMap<>(4));
        if (map.put(victim.getId(), cat) == null) {
            activeServerGrabs++;
        }
    }

    public static synchronized void unregisterServerGrab(Level level, int victimId, Cat cat) {
        Map<Integer, Cat> map = SERVER_BY_LEVEL.get(level);
        if (map == null) {
            return;
        }
        if (map.get(victimId) == cat) {
            map.remove(victimId);
            activeServerGrabs = Math.max(0, activeServerGrabs - 1);
            if (map.isEmpty()) {
                SERVER_BY_LEVEL.remove(level);
            }
        }
    }

    public static boolean isVictimGrabbed(@Nullable LivingEntity victim) {
        if (activeServerGrabs == 0 || victim == null) {
            return false;
        }
        return isVictimGrabbedLocked(victim);
    }

    private static synchronized boolean isVictimGrabbedLocked(LivingEntity victim) {
        Map<Integer, Cat> map = SERVER_BY_LEVEL.get(victim.level());
        if (map == null || map.isEmpty()) {
            return false;
        }
        Cat grabber = map.get(victim.getId());
        if (grabber == null) {
            return false;
        }
        if (grabber.isRemoved() || !grabber.isAlive() || !FreakCatModule.isInCutscene(grabber)) {
            map.remove(victim.getId());
            activeServerGrabs = Math.max(0, activeServerGrabs - 1);
            if (map.isEmpty()) {
                SERVER_BY_LEVEL.remove(victim.level());
            }
            return false;
        }
        return true;
    }

    public static boolean isVictimProtectedInCutscene(@Nullable LivingEntity victim) {
        if (activeServerGrabs == 0 || victim == null) {
            return false;
        }
        return isVictimProtectedLocked(victim);
    }

    private static synchronized boolean isVictimProtectedLocked(LivingEntity victim) {
        if (!isVictimGrabbedLocked(victim)) {
            return false;
        }
        Map<Integer, Cat> map = SERVER_BY_LEVEL.get(victim.level());
        Cat grabber = map != null ? map.get(victim.getId()) : null;
        if (grabber == null) {
            return false;
        }
        return !FreakCatController.isDeliveringRipKill(grabber);
    }

    /**
     * Updates the client-side grab map whenever a Freak Cat's synced phase or victim ID changes.
     */
    public static synchronized void updateClientGrabState(Cat cat) {
        Level level = cat.level();
        if (!level.isClientSide) {
            return;
        }
        Map<Integer, Cat> map = CLIENT_BY_LEVEL.get(level);
        FreakCatPhase phase = FreakCatModule.getSyncedPhase(cat);
        int victimId = FreakCatModule.getSyncedVictimId(cat);

        if (map != null) {
            int before = map.size();
            map.entrySet().removeIf(e -> e.getValue() == cat
                    && (e.getKey() != victimId || !phase.isCutscene() || victimId <= 0));
            int removed = before - map.size();
            if (removed > 0) {
                activeClientGrabs = Math.max(0, activeClientGrabs - removed);
            }
            if (map.isEmpty()) {
                CLIENT_BY_LEVEL.remove(level);
                map = null;
            }
        }

        if (phase.isCutscene() && victimId > 0 && cat.isAlive() && !cat.isRemoved()) {
            if (map == null) {
                map = CLIENT_BY_LEVEL.computeIfAbsent(level, ignored -> new HashMap<>(4));
            }
            if (map.put(victimId, cat) == null) {
                activeClientGrabs++;
            }
        }
    }

    public static synchronized void clearClientGrabs() {
        CLIENT_BY_LEVEL.clear();
        activeClientGrabs = 0;
    }

    @Nullable
    public static Cat getClientGrabber(@Nullable LivingEntity victim) {
        if (activeClientGrabs == 0 || victim == null || !victim.level().isClientSide) {
            return null;
        }
        return getClientGrabberLocked(victim);
    }

    @Nullable
    private static synchronized Cat getClientGrabberLocked(LivingEntity victim) {
        Map<Integer, Cat> map = CLIENT_BY_LEVEL.get(victim.level());
        if (map == null || map.isEmpty()) {
            return null;
        }
        Cat grabber = map.get(victim.getId());
        if (grabber == null) {
            return null;
        }
        if (grabber.isRemoved()
                || !grabber.isAlive()
                || !FreakCatModule.isInCutscene(grabber)
                || FreakCatModule.getSyncedVictimId(grabber) != victim.getId()) {
            map.remove(victim.getId());
            activeClientGrabs = Math.max(0, activeClientGrabs - 1);
            if (map.isEmpty()) {
                CLIENT_BY_LEVEL.remove(victim.level());
            }
            return null;
        }
        return grabber;
    }
}
