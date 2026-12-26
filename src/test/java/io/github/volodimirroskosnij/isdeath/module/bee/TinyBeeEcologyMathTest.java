package io.github.volodimirroskosnij.isdeath.module.bee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive unit tests for Tiny Bee hive NBT state persistence, swarm pack drift math,
 * difficulty poison scaling, thread-local undead-bypass safety, and EntityType filtering.
 */
class TinyBeeEcologyMathTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> entityTypeSupportMatrixAcceptsOnlyBee() {
        TinyBeeModule tiny = new TinyBeeModule();
        PufikBeeModule pufik = new PufikBeeModule();
        List<EntityType<?>> types = List.of(
                EntityType.BEE,
                EntityType.ZOMBIE,
                EntityType.CAMEL,
                EntityType.SKELETON,
                EntityType.DROWNED,
                EntityType.CREEPER,
                EntityType.SPIDER,
                EntityType.COW,
                EntityType.VILLAGER,
                EntityType.ARMOR_STAND,
                EntityType.PLAYER,
                EntityType.WITHER,
                EntityType.IRON_GOLEM,
                EntityType.PHANTOM
        );
        return types.stream().map(type -> DynamicTest.dynamicTest(type.toShortString(), () -> {
            boolean expected = type == EntityType.BEE;
            assertEquals(expected, tiny.supportsEntityType(type), "TinyBeeModule support mismatch for " + type);
            assertEquals(expected, pufik.supportsEntityType(type), "PufikBeeModule support mismatch for " + type);
        }));
    }

    @TestFactory
    Stream<DynamicTest> difficultyPoisonDurationCoversAllVanillaDifficulties() {
        return Stream.of(Difficulty.values()).map(diff -> DynamicTest.dynamicTest(diff.getKey(), () -> {
            int ticks = TinyBeeController.computePoisonDurationTicks(diff);
            switch (diff) {
                case PEACEFUL -> assertEquals(0, ticks);
                case EASY, NORMAL -> assertEquals(TinyBeeController.POISON_DURATION_TICKS_DEFAULT, ticks);
                case HARD -> assertEquals(TinyBeeController.POISON_DURATION_TICKS_HARD, ticks);
                default -> throw new AssertionError("Unhandled difficulty: " + diff);
            }
        }));
    }

    @TestFactory
    Stream<DynamicTest> packDriftVectorsAreUnitHorizontalAndCoherentPerSwarm() {
        List<DynamicTest> tests = new ArrayList<>();
        RandomSource random = RandomSource.create(998877L);
        for (int i = 0; i < 20; i++) {
            UUID swarmId = new UUID(random.nextLong(), random.nextLong());
            long[] times = {0L, 65L, 139L, 140L, 420L, 10000L};
            for (long gameTime : times) {
                tests.add(DynamicTest.dynamicTest("swarm_" + i + "_t=" + gameTime, () -> {
                    Vec3 dir = TinySwarmHiveManager.computePackDriftDirection(swarmId, gameTime);
                    assertTrue(Double.isFinite(dir.x) && Double.isFinite(dir.y) && Double.isFinite(dir.z));
                    assertEquals(0.0, dir.y, 1e-9, "Pack drift must be horizontal");
                    assertEquals(1.0, dir.horizontalDistance(), 1e-6, "Pack drift must be unit vector");
                    assertEquals(dir, TinySwarmHiveManager.computePackDriftDirection(swarmId, gameTime),
                            "Pack drift must be deterministic for same swarmId and tick");
                }));
            }
        }
        return tests.stream();
    }

    @Test
    void packDriftChangesAcrossPhaseBoundaries() {
        UUID swarmId = UUID.fromString("aaaa1111-bbbb-2222-cccc-333344445555");
        Vec3 phase0A = TinySwarmHiveManager.computePackDriftDirection(swarmId, 0L);
        Vec3 phase0B = TinySwarmHiveManager.computePackDriftDirection(swarmId, 139L);
        Vec3 phase1 = TinySwarmHiveManager.computePackDriftDirection(swarmId, 140L);
        assertEquals(phase0A, phase0B, "Drift must remain stable inside a 140-tick phase window");
        assertNotEquals(phase0A, phase1, "Drift should shift smoothly on next phase window");
    }

    @Test
    void hiveStateNbtHelpersPreserveExtremeCoordinatesAndSettleCooldownBoundaries() {
        CompoundTag state = new CompoundTag();
        RandomSource random = RandomSource.create(12345L);

        assertNull(TinySwarmHiveManager.getBoundHivePos(state));
        assertTrue(TinySwarmHiveManager.canSettleAfterHiveLoss(state, 0L));

        UUID id1 = TinySwarmHiveManager.ensureSwarmId(state, random);
        UUID id2 = TinySwarmHiveManager.ensureSwarmId(state, random);
        assertNotNull(id1);
        assertEquals(id1, id2, "ensureSwarmId must be idempotent");

        // Write negative and extreme coordinates matching Overworld limits
        BlockPos extreme = new BlockPos(-299999, -58, 299999);
        state.putBoolean("hasHive", true);
        state.putInt("hiveX", extreme.getX());
        state.putInt("hiveY", extreme.getY());
        state.putInt("hiveZ", extreme.getZ());
        assertEquals(extreme, TinySwarmHiveManager.getBoundHivePos(state));

        // Cooldown boundary right at HIVE_LOST_SETTLE_COOLDOWN_TICKS
        long lostAt = 500L;
        state.putLong("hiveLostTick", lostAt);
        assertFalse(TinySwarmHiveManager.canSettleAfterHiveLoss(state, lostAt));
        assertFalse(TinySwarmHiveManager.canSettleAfterHiveLoss(
                state, lostAt + TinySwarmHiveManager.HIVE_LOST_SETTLE_COOLDOWN_TICKS - 1));
        assertTrue(TinySwarmHiveManager.canSettleAfterHiveLoss(
                state, lostAt + TinySwarmHiveManager.HIVE_LOST_SETTLE_COOLDOWN_TICKS));
        assertTrue(TinySwarmHiveManager.canSettleAfterHiveLoss(
                state, lostAt + TinySwarmHiveManager.HIVE_LOST_SETTLE_COOLDOWN_TICKS + 1000L));
    }

    @Test
    void hiveConstantsSatisfySpatialInvariants() {
        assertEquals(25, TinySwarmHiveManager.MAX_SWARM_SIZE);
        assertTrue(TinySwarmHiveManager.HIVE_PATROL_RADIUS < TinySwarmHiveManager.HIVE_LEASH_RADIUS,
                "Patrol radius must stay inside leash radius");
        assertTrue(TinySwarmHiveManager.SWARM_COUNT_SCAN_RADIUS > TinySwarmHiveManager.HIVE_LEASH_RADIUS,
                "Swarm count scan radius must exceed leash radius so bound bees are never missed");
        assertTrue(TinySwarmHiveManager.HIVE_INTERACT_DISTANCE >= 2.0,
                "Hive interact distance must allow bees hovering beside hive block to trigger replenishment");
        assertTrue(TinySwarmHiveManager.REPLENISH_COOLDOWN_TICKS > 0L);
        assertFalse(TinyBeeController.isBypassingUndeadPoisonImmunity(),
                "Undead poison bypass thread-local must default to false");
    }
}
