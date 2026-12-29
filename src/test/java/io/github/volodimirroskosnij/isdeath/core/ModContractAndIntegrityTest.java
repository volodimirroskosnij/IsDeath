package io.github.volodimirroskosnij.isdeath.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.client.IsDeathClient;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.camel.CamelStubModule;
import io.github.volodimirroskosnij.isdeath.module.cat.CatStubModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.ChickenStubModule;
import io.github.volodimirroskosnij.isdeath.module.cow.CowStubModule;
import io.github.volodimirroskosnij.isdeath.module.creeper.CreeperStubModule;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaStubModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.SheepStubModule;
import io.github.volodimirroskosnij.isdeath.module.spider.CaveSpiderStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Mod-wide structural integrity &amp; contract suite verifying metadata, mixins parity,
 * localization completeness, default {@link MobModule} safety, stub module isolation,
 * and icon/resource integrity across the entire repository.
 */
class ModContractAndIntegrityTest {

    private static final Path MAIN_RESOURCES = Path.of("src/main/resources");
    private static final Path CLIENT_RESOURCES = Path.of("src/client/resources");
    private static final Path MAIN_MIXINS_DIR =
            Path.of("src/main/java/io/github/volodimirroskosnij/isdeath/mixin");
    private static final Path CLIENT_MIXINS_DIR =
            Path.of("src/client/java/io/github/volodimirroskosnij/isdeath/client/mixin");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ModuleRegistry.registerDefaultModules();
    }

    @Test
    void fabricModJsonHasValidMetadataEntrypointsDependenciesAndIcon() throws IOException {
        JsonObject modJson = JsonParser.parseString(
                Files.readString(MAIN_RESOURCES.resolve("fabric.mod.json"))
        ).getAsJsonObject();

        assertEquals(IsDeath.MOD_ID, modJson.get("id").getAsString());
        assertEquals(1, modJson.get("schemaVersion").getAsInt());

        JsonObject entrypoints = modJson.getAsJsonObject("entrypoints");
        assertNotNull(entrypoints);
        JsonArray mainEntries = entrypoints.getAsJsonArray("main");
        assertEquals(1, mainEntries.size());
        assertEquals(IsDeath.class.getName(), mainEntries.get(0).getAsString());
        JsonArray clientEntries = entrypoints.getAsJsonArray("client");
        assertNotNull(clientEntries, "Client networking entrypoint must be registered");
        assertEquals(1, clientEntries.size());
        assertEquals(IsDeathClient.class.getName(), clientEntries.get(0).getAsString());

        JsonObject depends = modJson.getAsJsonObject("depends");
        assertEquals("~1.20.1", depends.get("minecraft").getAsString());
        assertEquals(">=17", depends.get("java").getAsString());
        assertEquals(">=4.8.0", depends.get("geckolib").getAsString());
        assertTrue(depends.has("fabric-api"));
        assertTrue(depends.has("fabricloader"));

        Path iconPath = MAIN_RESOURCES.resolve(modJson.get("icon").getAsString());
        assertTrue(Files.isRegularFile(iconPath), "Mod icon missing: " + iconPath);
        BufferedImage icon = ImageIO.read(iconPath.toFile());
        assertNotNull(icon);
        assertTrue(icon.getWidth() >= 64 && icon.getWidth() == icon.getHeight(),
                "Mod icon should be a square image >= 64px: " + icon.getWidth() + "x" + icon.getHeight());
    }

    @Test
    void mainAndClientMixinConfigsMatchDiskFilesWithZeroOrphansOrDuplicates() throws IOException {
        verifyMixinConfigParity(
                MAIN_RESOURCES.resolve("isdeath.mixins.json"),
                "mixins",
                MAIN_MIXINS_DIR
        );
        verifyMixinConfigParity(
                CLIENT_RESOURCES.resolve("isdeath.client.mixins.json"),
                "client",
                CLIENT_MIXINS_DIR
        );
    }

    @Test
    void localizationFilesHaveExactKeyParityAndCoverEveryRegisteredModuleAndCommandError() throws IOException {
        JsonObject en = JsonParser.parseString(
                Files.readString(MAIN_RESOURCES.resolve("assets/isdeath/lang/en_us.json"))
        ).getAsJsonObject();
        JsonObject uk = JsonParser.parseString(
                Files.readString(MAIN_RESOURCES.resolve("assets/isdeath/lang/uk_ua.json"))
        ).getAsJsonObject();

        assertEquals(en.keySet(), uk.keySet(), "en_us.json and uk_ua.json must have identical key sets");
        for (String key : en.keySet()) {
            assertFalse(en.get(key).getAsString().isBlank(), "Blank en_us value for " + key);
            assertFalse(uk.get(key).getAsString().isBlank(), "Blank uk_ua value for " + key);
        }

        // Every registered module's translation key must exist in both languages
        for (String moduleId : ModuleRegistry.getAllIds()) {
            MobModule module = ModuleRegistry.get(moduleId);
            assertNotNull(module);
            String key = module.getTranslationKey();
            assertTrue(en.has(key), "Missing en_us translation key for module: " + key);
            assertTrue(uk.has(key), "Missing uk_ua translation key for module: " + key);
        }

        // Command error keys must exist in both languages
        for (String cmdKey : List.of(
                "command.isdeath.spawn.error.player_required",
                "command.isdeath.spawn.error.invalid_selection"
        )) {
            assertTrue(en.has(cmdKey), "Missing command key in en_us: " + cmdKey);
            assertTrue(uk.has(cmdKey), "Missing command key in uk_ua: " + cmdKey);
        }
    }

    @Test
    void mobModuleInterfaceDefaultsPreserveSafeVanillaBehavior() {
        MobModule bare = new MobModule() {
            @Override
            public String getId() {
                return "bare.test";
            }

            @Override
            public boolean supports(Mob mob) {
                return false;
            }
        };

        assertEquals("module.isdeath.bare.test", bare.getTranslationKey());
        assertFalse(bare.supportsEntityType(EntityType.ZOMBIE));
        assertFalse(bare.shouldResetVanillaAi());
        assertFalse(bare.preventsSunBurn(null));
        assertFalse(bare.preventsFallDamage(null));
        assertFalse(bare.preventsDrownedConversion(null));
        assertTrue(bare.canPickUpOrEquipItem(null, ItemStack.EMPTY));
        assertFalse(bare.ignoresFluidMovementAndPush(null));
        assertFalse(bare.isImmuneToFireAndLava(null));
        assertFalse(bare.isImmuneToDrowning(null));
        assertFalse(bare.ignoresExplosionKnockback(null));
        assertFalse(bare.isImmuneToKnockback(null));
        assertTrue(bare.isPushableByEntities(null));
        assertFalse(bare.overridesVanillaBrain(null));
        assertFalse(bare.blocksPlayerInteraction(null));
        assertFalse(bare.preventsWaterStandUp(null));
        assertFalse(bare.overridesRefuseToMove(null));
        assertNull(bare.interceptHurt(null, null, 5.0f));
        assertEquals(7.5f, bare.adjustIncomingDamageAfterMagic(null, null, 7.5f), 1e-6f);
        assertTrue(bare.canAcceptPassenger(null, null));
        assertFalse(bare.isImmuneToPowderSnowFreezeAndSlow(null));
        assertFalse(bare.canWalkOnPowderSnow(null));
        assertTrue(bare.canJumpFromGround(null));
        assertTrue(bare.canSwimInLiquid(null));
        assertEquals(0.6f, bare.adjustMaxUpStep(null, 0.6f), 1e-6f);
        assertEquals(3, bare.getMaxFallDistance(null, 3));
        assertTrue(bare.onStartRidingVehicle(null, null));
        assertEquals(4.0f, bare.adjustMeleeDamageToPlayer(null, null, null, 4.0f), 1e-6f);
        assertEquals(1.0f, bare.getWidthScale(null), 1e-6f);
        assertEquals(1.0f, bare.getHeightScale(null), 1e-6f);
        assertEquals(1.0f, bare.getShadowScale(null), 1e-6f);
        assertEquals(0.0, bare.getMinRenderDistance(null), 1e-6);
        assertFalse(bare.preventsStepSound(null));
        assertEquals(1.25, bare.adjustPassengersRidingOffset(null, 1.25), 1e-9);
        assertFalse(bare.blocksTargetAcquisition(null));
        assertNull(bare.onPlayerInteract(null, null, InteractionHand.MAIN_HAND));
        assertNull(bare.getCustomControllingPassenger(null));
        assertFalse(bare.handleRiddenTravel(null, null, null));
        assertFalse(bare.preventsBeeStingLoss(null));
        assertFalse(bare.preventsBeeHiveEntry(null));
        assertNull(bare.handleCustomBeeAttack(null, null));
        assertNull(bare.handleCustomCaveSpiderAttack(null, null));
        assertFalse(bare.isImmuneToTinyBeeConversion(null));
        assertFalse(bare.onLlamaSpitHitEntity(null, null, null));
        assertFalse(bare.preventsAllDrops(null));
        assertFalse(bare.preventsBreeding(null));
        assertFalse(bare.isCompletelySilent(null));
        assertFalse(bare.hidesVisualPresence(null));
        assertFalse(bare.passesThroughProjectiles(null));
        assertFalse(bare.isImmuneToAllEffects(null));
        assertFalse(bare.isInvulnerableToDamageSource(null, null));
        assertFalse(bare.isProtectedFromPhantomization(null));
        assertEquals((byte) 0, bare.sanitizePhantomVisualActionFlags(null, (byte) 0x7F));
        assertEquals(42, bare.sanitizePhantomVisualModuleInt(null, 42));
        assertNull(ModuleRegistry.getVisualModule(null));
    }

    @Test
    void allStubModulesArePureVanillaPassThroughsForTheirRespectiveMobFamily() {
        List<MobModule> stubs = List.of(
                new ZombieStubModule(ZombieStubModule.STUB_1_ID),
                new ZombieStubModule(ZombieStubModule.STUB_2_ID),
                new CamelStubModule(CamelStubModule.STUB_1_ID),
                new CamelStubModule(CamelStubModule.STUB_2_ID),
                new LlamaStubModule(LlamaStubModule.STUB_1_ID),
                new SheepStubModule(SheepStubModule.STUB_1_ID),
                new SheepStubModule(SheepStubModule.STUB_2_ID),
                new CowStubModule(CowStubModule.STUB_1_ID),
                new CowStubModule(CowStubModule.STUB_2_ID),
                new CatStubModule(CatStubModule.STUB_1_ID),
                new CatStubModule(CatStubModule.STUB_2_ID),
                new CaveSpiderStubModule(CaveSpiderStubModule.STUB_1_ID),
                new CaveSpiderStubModule(CaveSpiderStubModule.STUB_2_ID),
                new CreeperStubModule(CreeperStubModule.STUB_1_ID),
                new CreeperStubModule(CreeperStubModule.STUB_2_ID),
                new ChickenStubModule(ChickenStubModule.STUB_1_ID)
        );
        for (MobModule stub : stubs) {
            assertFalse(stub.shouldResetVanillaAi(), stub.getId() + " must not reset vanilla AI");
            assertFalse(stub.blocksPlayerInteraction(null), stub.getId() + " must not block player interaction");
            assertTrue(stub.canAcceptPassenger(null, null), stub.getId() + " must allow riding");
            assertEquals(1.0f, stub.getWidthScale(null), 1e-6f);
            assertEquals(1.0f, stub.getHeightScale(null), 1e-6f);
            assertEquals(10.0f, stub.adjustIncomingDamageAfterMagic(null, null, 10.0f), 1e-6f);
            assertNull(stub.interceptHurt(null, null, 5.0f));
            assertFalse(stub.blocksTargetAcquisition(null));
            assertFalse(stub.isProtectedFromPhantomization(null));
            assertFalse(stub.supports(null));
        }

        assertTrue(new ZombieStubModule(ZombieStubModule.STUB_1_ID).supportsEntityType(EntityType.ZOMBIE));
        assertFalse(new ZombieStubModule(ZombieStubModule.STUB_1_ID).supportsEntityType(EntityType.HUSK));
        assertTrue(new CamelStubModule(CamelStubModule.STUB_1_ID).supportsEntityType(EntityType.CAMEL));
        assertFalse(new CamelStubModule(CamelStubModule.STUB_1_ID).supportsEntityType(EntityType.HORSE));
        assertTrue(new LlamaStubModule(LlamaStubModule.STUB_1_ID).supportsEntityType(EntityType.LLAMA));
        assertFalse(new LlamaStubModule(LlamaStubModule.STUB_1_ID).supportsEntityType(EntityType.TRADER_LLAMA));
        assertTrue(new SheepStubModule(SheepStubModule.STUB_1_ID).supportsEntityType(EntityType.SHEEP));
        assertFalse(new SheepStubModule(SheepStubModule.STUB_1_ID).supportsEntityType(EntityType.COW));
        assertTrue(new CowStubModule(CowStubModule.STUB_1_ID).supportsEntityType(EntityType.COW));
        assertFalse(new CowStubModule(CowStubModule.STUB_1_ID).supportsEntityType(EntityType.MOOSHROOM));
        assertTrue(new CatStubModule(CatStubModule.STUB_1_ID).supportsEntityType(EntityType.CAT));
        assertFalse(new CatStubModule(CatStubModule.STUB_1_ID).supportsEntityType(EntityType.OCELOT));
        assertTrue(new CaveSpiderStubModule(CaveSpiderStubModule.STUB_1_ID).supportsEntityType(EntityType.CAVE_SPIDER));
        assertFalse(new CaveSpiderStubModule(CaveSpiderStubModule.STUB_1_ID).supportsEntityType(EntityType.SPIDER));
        assertTrue(new CreeperStubModule(CreeperStubModule.STUB_1_ID).supportsEntityType(EntityType.CREEPER));
        assertFalse(new CreeperStubModule(CreeperStubModule.STUB_1_ID).supportsEntityType(EntityType.ZOMBIE));
        assertTrue(new ChickenStubModule(ChickenStubModule.STUB_1_ID).supportsEntityType(EntityType.CHICKEN));
        assertFalse(new ChickenStubModule(ChickenStubModule.STUB_1_ID).supportsEntityType(EntityType.PARROT));
    }

    @Test
    void luckyTieMessageAndIsDeathMobDataDefaultsRemainStable() {
        assertEquals("Да ти Чертовоски Везуче Створіння!!!", MobModuleSpawnService.LUCKY_TIE_MESSAGE);

        IsDeathMobData stubData = new IsDeathMobData() {
            @Override
            public boolean isdeath$isRolled() {
                return false;
            }

            @Override
            public void isdeath$setRolled(boolean rolled) {
            }

            @Override
            @Nullable
            public String isdeath$getModuleId() {
                return null;
            }

            @Override
            public void isdeath$setModuleId(@Nullable String moduleId) {
            }

            @Override
            public CompoundTag isdeath$getModuleState() {
                return new CompoundTag();
            }

            @Override
            public boolean isdeath$isAiApplied() {
                return false;
            }

            @Override
            public void isdeath$setAiApplied(boolean applied) {
            }

            @Override
            public void isdeath$resetAi() {
            }

            @Override
            public GoalSelector isdeath$getGoalSelector() {
                return null;
            }

            @Override
            public GoalSelector isdeath$getTargetSelector() {
                return null;
            }

            @Override
            @Nullable
            public Object isdeath$getRuntimeData() {
                return null;
            }

            @Override
            public void isdeath$setRuntimeData(@Nullable Object runtimeData) {
            }
        };

        assertEquals((byte) 0, stubData.isdeath$getActionFlags());
        assertEquals(0, stubData.isdeath$getModuleInt());
        assertNull(stubData.isdeath$getVisualModuleId());
        assertNull(stubData.isdeath$resolveActiveModule(null));
        assertNull(stubData.isdeath$resolveVisualModule(null));
        assertFalse(stubData.isdeath$isPhantom());
        assertNull(stubData.isdeath$getPhantomOwner());
    }

    private static void verifyMixinConfigParity(Path configPath, String arrayKey, Path sourceDir) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(configPath)).getAsJsonObject();
        JsonArray declared = root.getAsJsonArray(arrayKey);
        assertNotNull(declared, "Missing array " + arrayKey + " in " + configPath);

        Set<String> declaredSet = new HashSet<>();
        for (JsonElement el : declared) {
            String name = el.getAsString();
            assertTrue(declaredSet.add(name), "Duplicate mixin entry in " + configPath + ": " + name);
            assertTrue(Files.isRegularFile(sourceDir.resolve(name + ".java")),
                    "Declared mixin does not exist on disk: " + name);
        }

        Set<String> onDisk = new HashSet<>();
        try (Stream<Path> files = Files.list(sourceDir)) {
            files.filter(p -> p.toString().endsWith(".java"))
                    .forEach(p -> onDisk.add(p.getFileName().toString().replace(".java", "")));
        }

        assertEquals(declaredSet, onDisk,
                "Orphan or unregistered mixin file detected in " + sourceDir);
    }
}
