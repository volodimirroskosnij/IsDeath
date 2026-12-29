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
import io.github.volodimirroskosnij.isdeath.module.cat.CatStubModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.ChickenStubModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.module.cow.CowStubModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.CreeperStubModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaStubModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.SheepStubModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import io.github.volodimirroskosnij.isdeath.module.spider.CaveSpiderStubModule;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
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
                        PufikBeeModule.ID,
                        MinigunLlamaModule.ID,
                        SurpriseLlamaModule.ID,
                        LlamaStubModule.STUB_1_ID,
                        FatSheepModule.ID,
                        SheepStubModule.STUB_1_ID,
                        SheepStubModule.STUB_2_ID,
                        SektantCowModule.ID,
                        CowStubModule.STUB_1_ID,
                        CowStubModule.STUB_2_ID,
                        FreakCatModule.ID,
                        CatStubModule.STUB_1_ID,
                        CatStubModule.STUB_2_ID,
                        MinminSpiderModule.ID,
                        CaveSpiderStubModule.STUB_1_ID,
                        CaveSpiderStubModule.STUB_2_ID,
                        SilenceCreeperModule.ID,
                        CreeperStubModule.STUB_1_ID,
                        CreeperStubModule.STUB_2_ID,
                        PhantomChickenModule.ID,
                        MagnetChickenModule.ID,
                        ChickenStubModule.STUB_1_ID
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
        MobModule minigunLlama = ModuleRegistry.get(MinigunLlamaModule.ID);
        MobModule surpriseLlama = ModuleRegistry.get(SurpriseLlamaModule.ID);
        MobModule llamaStub1 = ModuleRegistry.get(LlamaStubModule.STUB_1_ID);
        MobModule fatSheep = ModuleRegistry.get(FatSheepModule.ID);
        MobModule sheepStub1 = ModuleRegistry.get(SheepStubModule.STUB_1_ID);
        MobModule sheepStub2 = ModuleRegistry.get(SheepStubModule.STUB_2_ID);
        MobModule sektantCow = ModuleRegistry.get(SektantCowModule.ID);
        MobModule cowStub1 = ModuleRegistry.get(CowStubModule.STUB_1_ID);
        MobModule cowStub2 = ModuleRegistry.get(CowStubModule.STUB_2_ID);
        MobModule freakCat = ModuleRegistry.get(FreakCatModule.ID);
        MobModule catStub1 = ModuleRegistry.get(CatStubModule.STUB_1_ID);
        MobModule catStub2 = ModuleRegistry.get(CatStubModule.STUB_2_ID);
        MobModule minminSpider = ModuleRegistry.get(MinminSpiderModule.ID);
        MobModule caveSpiderStub1 = ModuleRegistry.get(CaveSpiderStubModule.STUB_1_ID);
        MobModule caveSpiderStub2 = ModuleRegistry.get(CaveSpiderStubModule.STUB_2_ID);
        MobModule silenceCreeper = ModuleRegistry.get(SilenceCreeperModule.ID);
        MobModule creeperStub1 = ModuleRegistry.get(CreeperStubModule.STUB_1_ID);
        MobModule creeperStub2 = ModuleRegistry.get(CreeperStubModule.STUB_2_ID);
        MobModule phantomChicken = ModuleRegistry.get(PhantomChickenModule.ID);
        MobModule magnetChicken = ModuleRegistry.get(MagnetChickenModule.ID);
        MobModule chickenStub1 = ModuleRegistry.get(ChickenStubModule.STUB_1_ID);

        assertNotNull(mole);
        assertNotNull(zombieStub1);
        assertNotNull(zombieStub2);
        assertNotNull(kamikaze);
        assertNotNull(camelStub1);
        assertNotNull(camelStub2);
        assertNotNull(tinyBee);
        assertNotNull(pufikBee);
        assertNotNull(minigunLlama);
        assertNotNull(surpriseLlama);
        assertNotNull(llamaStub1);
        assertNotNull(fatSheep);
        assertNotNull(sheepStub1);
        assertNotNull(sheepStub2);
        assertNotNull(sektantCow);
        assertNotNull(cowStub1);
        assertNotNull(cowStub2);
        assertNotNull(freakCat);
        assertNotNull(catStub1);
        assertNotNull(catStub2);
        assertNotNull(minminSpider);
        assertNotNull(caveSpiderStub1);
        assertNotNull(caveSpiderStub2);
        assertNotNull(silenceCreeper);
        assertNotNull(creeperStub1);
        assertNotNull(creeperStub2);
        assertNotNull(phantomChicken);
        assertNotNull(magnetChicken);
        assertNotNull(chickenStub1);

        assertEquals("module.isdeath.mole", mole.getTranslationKey());
        assertEquals("module.isdeath.zombie.stub.1", zombieStub1.getTranslationKey());
        assertEquals("module.isdeath.zombie.stub.2", zombieStub2.getTranslationKey());
        assertEquals("module.isdeath.kamikaze", kamikaze.getTranslationKey());
        assertEquals("module.isdeath.camel.stub.1", camelStub1.getTranslationKey());
        assertEquals("module.isdeath.camel.stub.2", camelStub2.getTranslationKey());
        assertEquals("module.isdeath.tiny", tinyBee.getTranslationKey());
        assertEquals("module.isdeath.pufik", pufikBee.getTranslationKey());
        assertEquals("module.isdeath.minigun", minigunLlama.getTranslationKey());
        assertEquals("module.isdeath.surprise", surpriseLlama.getTranslationKey());
        assertEquals("module.isdeath.llama.stub.1", llamaStub1.getTranslationKey());
        assertEquals("module.isdeath.fat_sheep", fatSheep.getTranslationKey());
        assertEquals("module.isdeath.sheep.stub.1", sheepStub1.getTranslationKey());
        assertEquals("module.isdeath.sheep.stub.2", sheepStub2.getTranslationKey());
        assertEquals("module.isdeath.sektant", sektantCow.getTranslationKey());
        assertEquals("module.isdeath.cow.stub.1", cowStub1.getTranslationKey());
        assertEquals("module.isdeath.cow.stub.2", cowStub2.getTranslationKey());
        assertEquals("module.isdeath.freak_cat", freakCat.getTranslationKey());
        assertEquals("module.isdeath.cat.stub.1", catStub1.getTranslationKey());
        assertEquals("module.isdeath.cat.stub.2", catStub2.getTranslationKey());
        assertEquals("module.isdeath.minmin", minminSpider.getTranslationKey());
        assertEquals("module.isdeath.cave_spider.stub.1", caveSpiderStub1.getTranslationKey());
        assertEquals("module.isdeath.cave_spider.stub.2", caveSpiderStub2.getTranslationKey());
        assertEquals("module.isdeath.silence", silenceCreeper.getTranslationKey());
        assertEquals("module.isdeath.creeper.stub.1", creeperStub1.getTranslationKey());
        assertEquals("module.isdeath.creeper.stub.2", creeperStub2.getTranslationKey());
        assertEquals("module.isdeath.phantom", phantomChicken.getTranslationKey());
        assertEquals("module.isdeath.magnet", magnetChicken.getTranslationKey());
        assertEquals("module.isdeath.chicken.stub.1", chickenStub1.getTranslationKey());

        assertFalse(mole.shouldResetVanillaAi());
        assertFalse(zombieStub1.shouldResetVanillaAi());
        assertFalse(zombieStub2.shouldResetVanillaAi());
        assertFalse(kamikaze.shouldResetVanillaAi());
        assertFalse(camelStub1.shouldResetVanillaAi());
        assertFalse(camelStub2.shouldResetVanillaAi());
        assertTrue(tinyBee.shouldResetVanillaAi());
        assertTrue(pufikBee.shouldResetVanillaAi());
        assertTrue(minigunLlama.shouldResetVanillaAi());
        assertTrue(surpriseLlama.shouldResetVanillaAi());
        assertFalse(llamaStub1.shouldResetVanillaAi());
        assertTrue(fatSheep.shouldResetVanillaAi());
        assertFalse(sheepStub1.shouldResetVanillaAi());
        assertFalse(sheepStub2.shouldResetVanillaAi());
        assertTrue(sektantCow.shouldResetVanillaAi());
        assertFalse(cowStub1.shouldResetVanillaAi());
        assertFalse(cowStub2.shouldResetVanillaAi());
        assertTrue(freakCat.shouldResetVanillaAi());
        assertFalse(catStub1.shouldResetVanillaAi());
        assertFalse(catStub2.shouldResetVanillaAi());
        assertTrue(minminSpider.shouldResetVanillaAi());
        assertFalse(caveSpiderStub1.shouldResetVanillaAi());
        assertFalse(caveSpiderStub2.shouldResetVanillaAi());
        assertTrue(silenceCreeper.shouldResetVanillaAi());
        assertFalse(creeperStub1.shouldResetVanillaAi());
        assertFalse(creeperStub2.shouldResetVanillaAi());
        assertFalse(phantomChicken.shouldResetVanillaAi());
        assertTrue(magnetChicken.shouldResetVanillaAi());
        assertFalse(chickenStub1.shouldResetVanillaAi());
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
