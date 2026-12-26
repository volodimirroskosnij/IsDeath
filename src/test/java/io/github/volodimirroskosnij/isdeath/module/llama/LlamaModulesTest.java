package io.github.volodimirroskosnij.isdeath.module.llama;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive unit tests for {@link MinigunLlamaModule}, {@link SurpriseLlamaModule},
 * {@link LlamaStubModule}, EntityType isolation (strictly regular {@code LLAMA}, excluding
 * {@code TRADER_LLAMA}), riding lock, action flags, 100-shot exhaustion constants,
 * chaos spit pool, and 4-flask self-buff visibility &amp; beneficial buff pool.
 */
class LlamaModulesTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> entityTypeSupportAcceptsOnlyRegularLlamaAndRejectsTraderLlama() {
        MinigunLlamaModule minigun = new MinigunLlamaModule();
        SurpriseLlamaModule surprise = new SurpriseLlamaModule();
        LlamaStubModule stub = new LlamaStubModule(LlamaStubModule.STUB_1_ID);

        List<EntityType<?>> types = List.of(
                EntityType.LLAMA,
                EntityType.TRADER_LLAMA,
                EntityType.BEE,
                EntityType.CAMEL,
                EntityType.ZOMBIE,
                EntityType.HORSE,
                EntityType.DONKEY,
                EntityType.MULE,
                EntityType.PLAYER
        );
        return types.stream().map(type -> DynamicTest.dynamicTest(type.toShortString(), () -> {
            boolean expected = type == EntityType.LLAMA;
            assertEquals(expected, minigun.supportsEntityType(type), "Minigun support mismatch for " + type);
            assertEquals(expected, surprise.supportsEntityType(type), "Surprise support mismatch for " + type);
            assertEquals(expected, stub.supportsEntityType(type), "Stub support mismatch for " + type);
        }));
    }

    @TestFactory
    Stream<DynamicTest> minigunActionFlag32StateTruthTableAndExhaustionPhases() {
        List<DynamicTest> tests = new ArrayList<>();
        boolean[] bools = {false, true};
        for (boolean spinup : bools) {
            for (boolean firing : bools) {
                for (boolean exhausted : bools) {
                    for (boolean falling : bools) {
                        for (boolean standingUp : bools) {
                            String label = String.format("sp=%b_fi=%b_ex=%b_fa=%b_up=%b",
                                    spinup, firing, exhausted, falling, standingUp);
                            tests.add(DynamicTest.dynamicTest(label, () -> {
                                byte packed = MinigunLlamaController.packActionFlags(
                                        spinup, firing, exhausted, falling, standingUp);
                                assertEquals(spinup, (packed & MinigunLlamaModule.ACTION_FLAG_SPINUP) != 0);
                                assertEquals(firing, (packed & MinigunLlamaModule.ACTION_FLAG_FIRING) != 0);
                                assertEquals(exhausted, (packed & MinigunLlamaModule.ACTION_FLAG_EXHAUSTED) != 0);
                                assertEquals(falling, (packed & MinigunLlamaModule.ACTION_FLAG_FALLING_DOWN) != 0);
                                assertEquals(standingUp, (packed & MinigunLlamaModule.ACTION_FLAG_STANDING_UP) != 0);
                                int allowed = MinigunLlamaModule.ACTION_FLAG_SPINUP
                                        | MinigunLlamaModule.ACTION_FLAG_FIRING
                                        | MinigunLlamaModule.ACTION_FLAG_EXHAUSTED
                                        | MinigunLlamaModule.ACTION_FLAG_FALLING_DOWN
                                        | MinigunLlamaModule.ACTION_FLAG_STANDING_UP;
                                assertEquals(0, packed & ~allowed);
                            }));
                        }
                    }
                }
            }
        }
        return tests.stream();
    }

    @Test
    void minigunExhaustionPhasesAndFullKnockbackImmunityContractsHold() {
        assertEquals(32, MinigunLlamaController.FALL_DOWN_TICKS);
        assertEquals(36, MinigunLlamaController.STAND_UP_TICKS);
        assertTrue(MinigunLlamaController.isFallingPhase(200));
        assertTrue(MinigunLlamaController.isFallingPhase(169));
        assertFalse(MinigunLlamaController.isFallingPhase(168));
        assertFalse(MinigunLlamaController.isStandingUpPhase(37));
        assertTrue(MinigunLlamaController.isStandingUpPhase(36));
        assertTrue(MinigunLlamaController.isStandingUpPhase(1));
        assertFalse(MinigunLlamaController.isStandingUpPhase(0));

        MinigunLlamaModule minigun = new MinigunLlamaModule();
        SurpriseLlamaModule surprise = new SurpriseLlamaModule();
        LlamaStubModule stub = new LlamaStubModule(LlamaStubModule.STUB_1_ID);
        assertEquals(1.0, MinigunLlamaModule.KNOCKBACK_RESISTANCE, 1e-6);
        assertTrue(minigun.isImmuneToKnockback(null));
        assertFalse(minigun.isPushableByEntities(null));
        assertTrue(minigun.ignoresExplosionKnockback(null));
        assertFalse(surprise.isImmuneToKnockback(null));
        assertTrue(surprise.isPushableByEntities(null));
        assertFalse(surprise.ignoresExplosionKnockback(null));
        assertFalse(stub.isImmuneToKnockback(null));
        assertTrue(stub.isPushableByEntities(null));
    }

    @TestFactory
    Stream<DynamicTest> surpriseActionFlag40StatePackAndFlaskVisibilityTruthTable() {
        List<DynamicTest> tests = new ArrayList<>();
        boolean[] bools = {false, true};
        for (boolean charging : bools) {
            for (int flasks = 0; flasks <= SurpriseLlamaModule.MAX_SIDE_FLASKS; flasks++) {
                for (boolean dropping : bools) {
                    final int f = flasks;
                    String label = String.format("charging=%b_flasks=%d_dropping=%b", charging, f, dropping);
                    tests.add(DynamicTest.dynamicTest(label, () -> {
                        byte packed = SurpriseLlamaModule.packActionFlags(charging, f, dropping);
                        assertEquals(charging, (packed & SurpriseLlamaModule.ACTION_FLAG_CHARGING_SPIT) != 0);
                        assertEquals(dropping, (packed & SurpriseLlamaModule.ACTION_FLAG_DROPPING_FLASK) != 0);
                        int unpackedFlasks = (packed & SurpriseLlamaModule.ACTION_FLASKS_MASK)
                                >>> SurpriseLlamaModule.ACTION_FLASKS_SHIFT;
                        assertEquals(f, unpackedFlasks);

                        int expectedDropIdx = (dropping && f >= 1) ? (4 - f) : -1;
                        assertEquals(expectedDropIdx, SurpriseLlamaModule.getDroppingFlaskIndex(dropping, f));

                        int visibleCount = 0;
                        for (int idx = 0; idx < SurpriseLlamaModule.MAX_SIDE_FLASKS; idx++) {
                            boolean vis = SurpriseLlamaModule.isFlaskVisible(f, idx);
                            assertEquals(idx >= (4 - f), vis);
                            if (vis) {
                                visibleCount++;
                            }
                        }
                        assertEquals(f, visibleCount);
                    }));
                }
            }
        }
        return tests.stream();
    }

    @Test
    void minigunConstantsEnforce50HeartsResistII100ShotFatigueAndGearWear() {
        MinigunLlamaModule module = new MinigunLlamaModule();
        assertEquals("minigun", module.getId());
        assertTrue(module.shouldResetVanillaAi());
        assertFalse(module.canAcceptPassenger(null, null));
        assertEquals(100.0, MinigunLlamaModule.MAX_HEALTH, 1e-6);
        assertEquals(0.6f, MinigunLlamaModule.PASSIVE_RESISTANCE_II_MULTIPLIER, 1e-6f);
        assertEquals(100, MinigunLlamaController.SHOTS_BEFORE_EXHAUSTION);
        assertEquals(200, MinigunLlamaController.EXHAUSTION_DURATION_TICKS);
        assertTrue(MinigunLlamaController.FIRE_INTERVAL_TICKS <= 3);
        assertTrue(MinigunLlamaController.POST_HIT_IFRAME_TICKS <= MinigunLlamaController.FIRE_INTERVAL_TICKS);
        assertTrue(MinigunLlamaController.SHIELD_DURABILITY_DAMAGE >= 3);
        assertTrue(MinigunLlamaController.ARMOR_EXTRA_DURABILITY_DAMAGE >= 1);
        assertTrue(MinigunLlamaController.SPIT_SPEED >= 2.0f);
        assertTrue(MinigunLlamaController.MUZZLE_FORWARD_DISTANCE >= 1.2);
    }

    @Test
    void surpriseChaosPoolContainsBothDebuffsAndWildBuffsAndRollsAllEffectTypesAndLevels() {
        SurpriseLlamaModule module = new SurpriseLlamaModule();
        assertEquals("surprise", module.getId());
        assertTrue(module.shouldResetVanillaAi());
        assertFalse(module.canAcceptPassenger(null, null));
        assertEquals(12, SurpriseLlamaController.CHAOS_EFFECT_POOL.size());
        assertEquals(200, SurpriseLlamaController.FLASK_DROP_INTERVAL_TICKS);
        assertEquals(10, SurpriseLlamaController.FLASK_FALL_DURATION_TICKS);

        Map<MobEffect, SurpriseLlamaController.ChaosPotionSpec> specByEffect = new HashMap<>();
        for (SurpriseLlamaController.ChaosPotionSpec spec : SurpriseLlamaController.CHAOS_EFFECT_POOL) {
            specByEffect.put(spec.effect(), spec);
        }
        assertTrue(specByEffect.containsKey(MobEffects.POISON));
        assertTrue(specByEffect.containsKey(MobEffects.WITHER));
        assertTrue(specByEffect.containsKey(MobEffects.LEVITATION));
        assertTrue(specByEffect.containsKey(MobEffects.BLINDNESS));
        assertTrue(specByEffect.containsKey(MobEffects.MOVEMENT_SPEED));
        assertTrue(specByEffect.containsKey(MobEffects.JUMP));
        assertTrue(specByEffect.containsKey(MobEffects.REGENERATION));

        RandomSource random = RandomSource.create(20261226L);
        Map<MobEffect, Integer> counts = new HashMap<>();
        Set<Integer> seenAmplifiers = new HashSet<>();
        for (int i = 0; i < 2400; i++) {
            MobEffectInstance rolled = SurpriseLlamaController.rollChaosEffect(random);
            SurpriseLlamaController.ChaosPotionSpec spec = specByEffect.get(rolled.getEffect());
            assertTrue(spec != null, "Rolled effect outside pool: " + rolled.getEffect());
            assertTrue(rolled.getDuration() >= spec.minDurationTicks()
                    && rolled.getDuration() <= spec.maxDurationTicks());
            assertTrue(rolled.getAmplifier() >= spec.minAmplifier()
                    && rolled.getAmplifier() <= spec.maxAmplifier());
            counts.merge(rolled.getEffect(), 1, Integer::sum);
            seenAmplifiers.add(rolled.getAmplifier());
        }

        assertEquals(specByEffect.size(), counts.size());
        for (Map.Entry<MobEffect, Integer> entry : counts.entrySet()) {
            assertTrue(entry.getValue() >= 120,
                    "Effect " + entry.getKey() + " rolled too rarely: " + entry.getValue());
        }
        assertEquals(Set.of(0, 1, 2, 3), seenAmplifiers);
    }

    @Test
    void surpriseSelfBuffPoolContainsStrictlyBeneficialPotionsAndRollsAllUniformly() {
        assertEquals(7, SurpriseLlamaController.SELF_BUFF_POOL.size());
        Map<MobEffect, SurpriseLlamaController.ChaosPotionSpec> specByEffect = new HashMap<>();
        for (SurpriseLlamaController.ChaosPotionSpec spec : SurpriseLlamaController.SELF_BUFF_POOL) {
            assertTrue(spec.effect().isBeneficial(),
                    "Self-buff pool must contain strictly beneficial effects: " + spec.effect());
            specByEffect.put(spec.effect(), spec);
        }

        RandomSource random = RandomSource.create(777888L);
        Map<MobEffect, Integer> counts = new HashMap<>();
        for (int i = 0; i < 1400; i++) {
            MobEffectInstance buff = SurpriseLlamaController.rollPositiveSelfBuff(random);
            SurpriseLlamaController.ChaosPotionSpec spec = specByEffect.get(buff.getEffect());
            assertTrue(spec != null);
            assertTrue(buff.getEffect().isBeneficial());
            assertTrue(buff.getDuration() >= spec.minDurationTicks()
                    && buff.getDuration() <= spec.maxDurationTicks());
            assertTrue(buff.getAmplifier() >= spec.minAmplifier()
                    && buff.getAmplifier() <= spec.maxAmplifier());
            counts.merge(buff.getEffect(), 1, Integer::sum);
        }
        assertEquals(specByEffect.size(), counts.size(), "All 7 positive self-buffs must be rollable");
        for (int c : counts.values()) {
            assertTrue(c >= 120);
        }
    }

    @Test
    void stubModuleKeepsVanillaAiAndRidingIntact() {
        LlamaStubModule stub = new LlamaStubModule(LlamaStubModule.STUB_1_ID);
        assertEquals("llama.stub.1", stub.getId());
        assertFalse(stub.shouldResetVanillaAi());
        assertTrue(stub.canAcceptPassenger(null, null));
    }
}
