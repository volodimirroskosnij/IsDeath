package io.github.volodimirroskosnij.isdeath.module;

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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;

/**
 * Global registry of mob modules keyed by module identifier.
 */
public final class ModuleRegistry {

    private static final Map<String, MobModule> MODULES = new LinkedHashMap<>();
    private static final Map<EntityType<?>, List<MobModule>> MODULES_BY_TYPE = new ConcurrentHashMap<>();
    private static volatile int generation;

    private ModuleRegistry() {
    }

    public static int getGeneration() {
        return generation;
    }

    public static void registerDefaultModules() {
        registerIfAbsent(new MoleModule());
        registerIfAbsent(new ZombieStubModule(ZombieStubModule.STUB_1_ID));
        registerIfAbsent(new ZombieStubModule(ZombieStubModule.STUB_2_ID));
        registerIfAbsent(new KamikazeModule());
        registerIfAbsent(new CamelStubModule(CamelStubModule.STUB_1_ID));
        registerIfAbsent(new CamelStubModule(CamelStubModule.STUB_2_ID));
        registerIfAbsent(new TinyBeeModule());
        registerIfAbsent(new PufikBeeModule());
        registerIfAbsent(new MinigunLlamaModule());
        registerIfAbsent(new SurpriseLlamaModule());
        registerIfAbsent(new LlamaStubModule(LlamaStubModule.STUB_1_ID));
        registerIfAbsent(new FatSheepModule());
        registerIfAbsent(new SheepStubModule(SheepStubModule.STUB_1_ID));
        registerIfAbsent(new SheepStubModule(SheepStubModule.STUB_2_ID));
        registerIfAbsent(new SektantCowModule());
        registerIfAbsent(new CowStubModule(CowStubModule.STUB_1_ID));
        registerIfAbsent(new CowStubModule(CowStubModule.STUB_2_ID));
        registerIfAbsent(new FreakCatModule());
        registerIfAbsent(new CatStubModule(CatStubModule.STUB_1_ID));
        registerIfAbsent(new CatStubModule(CatStubModule.STUB_2_ID));
        registerIfAbsent(new MinminSpiderModule());
        registerIfAbsent(new CaveSpiderStubModule(CaveSpiderStubModule.STUB_1_ID));
        registerIfAbsent(new CaveSpiderStubModule(CaveSpiderStubModule.STUB_2_ID));
        registerIfAbsent(new SilenceCreeperModule());
        registerIfAbsent(new CreeperStubModule(CreeperStubModule.STUB_1_ID));
        registerIfAbsent(new CreeperStubModule(CreeperStubModule.STUB_2_ID));
        registerIfAbsent(new PhantomChickenModule());
        registerIfAbsent(new MagnetChickenModule());
        registerIfAbsent(new ChickenStubModule(ChickenStubModule.STUB_1_ID));
    }

    public static void register(MobModule module) {
        Objects.requireNonNull(module, "module");
        MODULES.put(module.getId(), module);
        MODULES_BY_TYPE.clear();
        generation++;
    }

    private static void registerIfAbsent(MobModule module) {
        if (MODULES.putIfAbsent(module.getId(), module) == null) {
            MODULES_BY_TYPE.clear();
            generation++;
        }
    }

    @Nullable
    public static MobModule get(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        return MODULES.get(id);
    }

    @Nullable
    public static MobModule getActiveModule(@Nullable Mob mob) {
        if (!(mob instanceof IsDeathMobData data)) {
            return null;
        }
        return data.isdeath$resolveActiveModule(mob);
    }

    /**
     * Resolves the module governing {@code mob}'s visual model, scale, shadow, render distance,
     * and hitbox dimensions. For regular mobs this matches {@link #getActiveModule(Mob)}; for
     * phantom illusions of modular mobs this returns their preserved visual module while
     * {@link #getActiveModule(Mob)} remains {@code null}.
     */
    @Nullable
    public static MobModule getVisualModule(@Nullable Mob mob) {
        if (!(mob instanceof IsDeathMobData data)) {
            return null;
        }
        return data.isdeath$resolveVisualModule(mob);
    }

    public static Collection<String> getAllIds() {
        return Collections.unmodifiableSet(MODULES.keySet());
    }

    public static List<MobModule> getSupportedModules(Mob mob) {
        if (mob == null) {
            return List.of();
        }
        List<MobModule> byType = getSupportedModulesForType(mob.getType());
        if (byType.isEmpty()) {
            return List.of();
        }
        List<MobModule> supported = new ArrayList<>(byType.size());
        for (int i = 0; i < byType.size(); i++) {
            MobModule module = byType.get(i);
            if (module.supports(mob)) {
                supported.add(module);
            }
        }
        return supported;
    }

    public static boolean hasSupportedModulesForType(@Nullable EntityType<?> entityType) {
        return !getSupportedModulesForType(entityType).isEmpty();
    }

    public static List<MobModule> getSupportedModulesForType(@Nullable EntityType<?> entityType) {
        if (entityType == null) {
            return List.of();
        }
        return MODULES_BY_TYPE.computeIfAbsent(entityType, type -> {
            List<MobModule> supported = new ArrayList<>();
            for (MobModule module : MODULES.values()) {
                if (module.supportsEntityType(type)) {
                    supported.add(module);
                }
            }
            return supported.isEmpty() ? List.of() : List.copyOf(supported);
        });
    }

    public static void clearForTests() {
        MODULES.clear();
        MODULES_BY_TYPE.clear();
        generation++;
    }
}
