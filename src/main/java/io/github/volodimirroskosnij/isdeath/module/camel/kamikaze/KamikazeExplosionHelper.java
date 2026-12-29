package io.github.volodimirroskosnij.isdeath.module.camel.kamikaze;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Executes clustered explosions for {@link KamikazeModule}:
 * 5x TNT (power 4.0) while sleeping, 10x End Crystal (power 6.0) when active/leaping.
 */
public final class KamikazeExplosionHelper {

    public static final int SLEEPING_EXPLOSION_COUNT = 5;
    public static final float SLEEPING_EXPLOSION_POWER = 4.0f;
    public static final double SLEEPING_CLUSTER_RADIUS = 1.8;

    public static final int ACTIVE_EXPLOSION_COUNT = 10;
    public static final float ACTIVE_EXPLOSION_POWER = 6.0f;
    public static final double ACTIVE_CLUSTER_RADIUS = 2.8;

    public record DetonationSummary(boolean activeState, int explosionCount, float powerPerExplosion, Vec3 origin) {
    }

    @Nullable
    private static BiConsumer<Mob, DetonationSummary> detonationObserverForTests;

    private KamikazeExplosionHelper() {
    }

    public static void setDetonationObserverForTests(@Nullable BiConsumer<Mob, DetonationSummary> observer) {
        detonationObserverForTests = observer;
    }

    public static int getExplosionCount(boolean active) {
        return active ? ACTIVE_EXPLOSION_COUNT : SLEEPING_EXPLOSION_COUNT;
    }

    public static float getExplosionPower(boolean active) {
        return active ? ACTIVE_EXPLOSION_POWER : SLEEPING_EXPLOSION_POWER;
    }

    /**
     * Generates deterministic offsets around (0, 0, 0) for a clustered detonation.
     * Index 0 is always the exact origin.
     */
    public static List<Vec3> computeClusterOffsets(boolean active) {
        int count = getExplosionCount(active);
        List<Vec3> offsets = new ArrayList<>(count);
        offsets.add(Vec3.ZERO);

        if (!active) {
            // 1 center + 4 evenly spaced ring explosions (5x TNT)
            int ringCount = count - 1;
            for (int i = 0; i < ringCount; i++) {
                double angle = (Math.PI * 2.0 * i) / ringCount;
                offsets.add(new Vec3(
                        Math.cos(angle) * SLEEPING_CLUSTER_RADIUS,
                        0.25,
                        Math.sin(angle) * SLEEPING_CLUSTER_RADIUS
                ));
            }
            return offsets;
        }

        // 1 center + 6 outer ring + 3 inner elevated points (10x End Crystals)
        int outerCount = 6;
        for (int i = 0; i < outerCount; i++) {
            double angle = (Math.PI * 2.0 * i) / outerCount;
            double dy = (i % 2 == 0) ? 0.2 : -0.35;
            offsets.add(new Vec3(
                    Math.cos(angle) * ACTIVE_CLUSTER_RADIUS,
                    dy,
                    Math.sin(angle) * ACTIVE_CLUSTER_RADIUS
            ));
        }
        int innerCount = count - 1 - outerCount;
        double innerRadius = ACTIVE_CLUSTER_RADIUS * 0.5;
        for (int i = 0; i < innerCount; i++) {
            double angle = (Math.PI * 2.0 * i) / innerCount + (Math.PI / 6.0);
            offsets.add(new Vec3(
                    Math.cos(angle) * innerRadius,
                    0.9,
                    Math.sin(angle) * innerRadius
            ));
        }
        return offsets;
    }

    public static void detonateCluster(ServerLevel level, Mob mob, boolean active) {
        Vec3 origin = new Vec3(mob.getX(), mob.getY() + 0.5, mob.getZ());
        int count = getExplosionCount(active);
        float power = getExplosionPower(active);
        boolean mobGriefing = level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        Level.ExplosionInteraction interaction = !mobGriefing
                ? Level.ExplosionInteraction.NONE
                : (active ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.TNT);
        List<Vec3> offsets = computeClusterOffsets(active);

        // Discard first so self-hitbox and re-entrant damage callbacks cannot fire mid-cluster
        mob.discard();

        BiConsumer<Mob, DetonationSummary> observer = detonationObserverForTests;
        if (observer != null) {
            observer.accept(mob, new DetonationSummary(active, count, power, origin));
        }

        for (Vec3 offset : offsets) {
            level.explode(
                    mob,
                    origin.x + offset.x,
                    origin.y + offset.y,
                    origin.z + offset.z,
                    power,
                    interaction
            );
        }
    }
}
