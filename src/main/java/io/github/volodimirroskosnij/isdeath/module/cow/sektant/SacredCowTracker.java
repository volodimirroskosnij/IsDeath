package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Cow;
import org.jetbrains.annotations.Nullable;

/**
 * Allocation-free per-level registry of active Sacred Cows backed by a compact {@link ArrayList},
 * with a lock-free fast path whenever no Sacred Cows exist so Guardian Cows pay zero synchronization cost.
 */
public final class SacredCowTracker {

    private static final Map<ServerLevel, ArrayList<Cow>> BY_LEVEL = new WeakHashMap<>();
    private static volatile int totalTrackedSacredCows;

    private SacredCowTracker() {
    }

    public static synchronized void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            ArrayList<Cow> removed = BY_LEVEL.remove(level);
            if (removed != null) {
                totalTrackedSacredCows = Math.max(0, totalTrackedSacredCows - removed.size());
                removed.clear();
            }
        }
        if (BY_LEVEL.isEmpty()) {
            totalTrackedSacredCows = 0;
        }
    }

    public static synchronized void register(ServerLevel level, Cow sacredCow) {
        ArrayList<Cow> list = BY_LEVEL.computeIfAbsent(level, ignored -> new ArrayList<>(2));
        UUID id = sacredCow.getUUID();
        for (int i = list.size() - 1; i >= 0; i--) {
            Cow existing = list.get(i);
            if (existing == sacredCow) {
                return;
            }
            if (existing.getUUID().equals(id)) {
                list.set(i, sacredCow);
                return;
            }
        }
        list.add(sacredCow);
        totalTrackedSacredCows++;
    }

    public static synchronized void unregister(ServerLevel level, UUID cowId) {
        ArrayList<Cow> list = BY_LEVEL.get(level);
        if (list == null) {
            return;
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).getUUID().equals(cowId)) {
                swapRemove(list, i);
                totalTrackedSacredCows = Math.max(0, totalTrackedSacredCows - 1);
                break;
            }
        }
        if (list.isEmpty()) {
            BY_LEVEL.remove(level);
        }
    }

    /**
     * Finds the nearest alive, active Sacred Cow in {@code level} within {@code maxRange} blocks.
     */
    @Nullable
    public static Cow findNearestSacredCow(ServerLevel level, Cow searcher, double maxRange) {
        if (totalTrackedSacredCows == 0) {
            return null;
        }
        return findNearestSacredCowLocked(level, searcher, maxRange);
    }

    @Nullable
    private static synchronized Cow findNearestSacredCowLocked(ServerLevel level, Cow searcher, double maxRange) {
        ArrayList<Cow> list = BY_LEVEL.get(level);
        if (list == null || list.isEmpty()) {
            return null;
        }
        double bestDistSqr = maxRange * maxRange;
        Cow best = null;

        for (int i = list.size() - 1; i >= 0; i--) {
            Cow candidate = list.get(i);
            if (candidate.isRemoved()
                    || !candidate.isAlive()
                    || candidate.level() != level
                    || !SektantCowModule.isSacredCow(candidate)) {
                swapRemove(list, i);
                totalTrackedSacredCows = Math.max(0, totalTrackedSacredCows - 1);
                continue;
            }
            if (candidate == searcher) {
                continue;
            }
            double distSqr = searcher.distanceToSqr(candidate);
            if (distSqr <= bestDistSqr) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        if (list.isEmpty()) {
            BY_LEVEL.remove(level);
        }
        return best;
    }

    public static int countTracked(ServerLevel level) {
        if (totalTrackedSacredCows == 0) {
            return 0;
        }
        return countTrackedLocked(level);
    }

    private static synchronized int countTrackedLocked(ServerLevel level) {
        ArrayList<Cow> list = BY_LEVEL.get(level);
        return list == null ? 0 : list.size();
    }

    private static void swapRemove(ArrayList<Cow> list, int index) {
        int last = list.size() - 1;
        if (index != last) {
            list.set(index, list.get(last));
        }
        list.remove(last);
    }
}
