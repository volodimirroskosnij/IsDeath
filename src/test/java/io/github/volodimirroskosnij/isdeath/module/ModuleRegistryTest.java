package io.github.volodimirroskosnij.isdeath.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.camel.CamelStubModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModuleRegistryTest {

    @BeforeEach
    void setUp() {
        ModuleRegistry.clearForTests();
        ModuleRegistry.registerDefaultModules();
    }

    @AfterEach
    void tearDown() {
        ModuleRegistry.clearForTests();
        ModuleRegistry.registerDefaultModules();
    }

    @Test
    void registersDefaultZombieCamelAndBeeModulesInOrder() {
        assertEquals(
                List.of(
                        MoleModule.ID,
                        ZombieStubModule.STUB_1_ID,
                        ZombieStubModule.STUB_2_ID,
                        KamikazeModule.ID,
                        CamelStubModule.STUB_1_ID,
                        CamelStubModule.STUB_2_ID,
                        TinyBeeModule.ID,
                        PufikBeeModule.ID
                ),
                List.copyOf(ModuleRegistry.getAllIds())
        );

        MobModule mole = ModuleRegistry.get(MoleModule.ID);
        MobModule zombieStub1 = ModuleRegistry.get(ZombieStubModule.STUB_1_ID);
        MobModule zombieStub2 = ModuleRegistry.get(ZombieStubModule.STUB_2_ID);
        MobModule kamikaze = ModuleRegistry.get(KamikazeModule.ID);
        MobModule camelStub1 = ModuleRegistry.get(CamelStubModule.STUB_1_ID);
        MobModule camelStub2 = ModuleRegistry.get(CamelStubModule.STUB_2_ID);
        MobModule tinyBee = ModuleRegistry.get(TinyBeeModule.ID);
        MobModule pufikBee = ModuleRegistry.get(PufikBeeModule.ID);

        assertNotNull(mole);
        assertNotNull(zombieStub1);
        assertNotNull(zombieStub2);
        assertNotNull(kamikaze);
        assertNotNull(camelStub1);
        assertNotNull(camelStub2);
        assertNotNull(tinyBee);
        assertNotNull(pufikBee);

        assertEquals("module.isdeath.mole", mole.getTranslationKey());
        assertEquals("module.isdeath.zombie.stub.1", zombieStub1.getTranslationKey());
        assertEquals("module.isdeath.zombie.stub.2", zombieStub2.getTranslationKey());
        assertEquals("module.isdeath.kamikaze", kamikaze.getTranslationKey());
        assertEquals("module.isdeath.camel.stub.1", camelStub1.getTranslationKey());
        assertEquals("module.isdeath.camel.stub.2", camelStub2.getTranslationKey());
        assertEquals("module.isdeath.tiny", tinyBee.getTranslationKey());
        assertEquals("module.isdeath.pufik", pufikBee.getTranslationKey());

        assertFalse(mole.shouldResetVanillaAi());
        assertFalse(zombieStub1.shouldResetVanillaAi());
        assertFalse(zombieStub2.shouldResetVanillaAi());
        assertFalse(kamikaze.shouldResetVanillaAi());
        assertFalse(camelStub1.shouldResetVanillaAi());
        assertFalse(camelStub2.shouldResetVanillaAi());
        assertTrue(tinyBee.shouldResetVanillaAi());
        assertTrue(pufikBee.shouldResetVanillaAi());
    }

    @Test
    void handlesMissingOrNullIdsSafely() {
        assertNull(ModuleRegistry.get(null));
        assertNull(ModuleRegistry.get(""));
        assertNull(ModuleRegistry.get("unknown_module"));
        assertTrue(ModuleRegistry.getSupportedModules(null).isEmpty());
        assertFalse(ModuleRegistry.hasSupportedModulesForType(null));
        assertTrue(ModuleRegistry.getSupportedModulesForType(null).isEmpty());

        int beforeClear = ModuleRegistry.getGeneration();
        ModuleRegistry.clearForTests();
        int afterClear = ModuleRegistry.getGeneration();
        ModuleRegistry.registerDefaultModules();
        assertTrue(afterClear > beforeClear);
        assertTrue(ModuleRegistry.getGeneration() > afterClear);
    }
}
