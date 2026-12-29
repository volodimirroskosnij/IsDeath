package io.github.volodimirroskosnij.isdeath.spawn;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.random.GridPngExporter;
import io.github.volodimirroskosnij.isdeath.random.ModuleGridRandomizer;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Assigns, restores, and executes spawn-time module rolls for eligible mobs.
 */
public final class MobModuleSpawnService {

    public static final String LUCKY_TIE_MESSAGE = "Да ти Чертовоски Везуче Створіння!!!";

    @Nullable
    private static BiConsumer<Player, String> luckyTieObserver;

    private MobModuleSpawnService() {
    }

    public enum SpawnRollResult {
        NOT_ELIGIBLE,
        RESTORED_OR_ATTACHED,
        ASSIGNED_NONE,
        ASSIGNED_MODULE,
        LUCKY_TIE_DISCARDED
    }

    public static void setLuckyTieObserverForTests(@Nullable BiConsumer<Player, String> observer) {
        luckyTieObserver = observer;
    }

    public static void preMarkRolled(Mob mob, @Nullable String moduleId) {
        if (mob instanceof IsDeathMobData data) {
            data.isdeath$setRolled(true);
            data.isdeath$setModuleId(moduleId);
            data.isdeath$setAiApplied(false);
        }
    }

    public static void spawnWithExplicitModule(Mob mob, ServerLevel level, @Nullable MobModule module) {
        if (PhantomChickenManager.tryInterceptExplicitSpawn(level, mob, module)) {
            return;
        }
        if (mob instanceof IsDeathMobData data) {
            data.isdeath$setRolled(true);
            data.isdeath$setModuleId(module == null ? null : module.getId());
            if (module != null) {
                module.onAttach(mob, data.isdeath$getModuleState(), true);
            }
            data.isdeath$setAiApplied(true);
        }
        level.addFreshEntity(mob);
    }

    public static SpawnRollResult spawnWithRandomRollAndPng(
            Mob mob,
            ServerLevel level,
            @Nullable Player fallbackPlayer,
            Path pngOutputDir
    ) {
        return performRollAndApply(mob, level, System.currentTimeMillis(), true, fallbackPlayer, pngOutputDir);
    }

    public static SpawnRollResult onEntityLoad(Entity entity, ServerLevel level) {
        return onEntityLoad(entity, level, System.currentTimeMillis());
    }

    public static SpawnRollResult onEntityLoad(Entity entity, ServerLevel level, long timeMillis) {
        if (level.isClientSide || !(entity instanceof Mob mob) || !(mob instanceof IsDeathMobData data)) {
            return SpawnRollResult.NOT_ELIGIBLE;
        }

        if (PhantomChickenManager.tryHandleEntityLoad(level, mob)) {
            return SpawnRollResult.RESTORED_OR_ATTACHED;
        }

        if (data.isdeath$isRolled()) {
            if (!data.isdeath$isAiApplied()) {
                String savedId = data.isdeath$getModuleId();
                MobModule module = ModuleRegistry.get(savedId);
                if (module != null && module.supports(mob)) {
                    module.onAttach(mob, data.isdeath$getModuleState(), false);
                }
                data.isdeath$setAiApplied(true);
            }
            return SpawnRollResult.RESTORED_OR_ATTACHED;
        }

        return performRollAndApply(mob, level, timeMillis, false, null, null);
    }

    private static SpawnRollResult performRollAndApply(
            Mob mob,
            ServerLevel level,
            long timeMillis,
            boolean addEntityToLevel,
            @Nullable Player fallbackPlayer,
            @Nullable Path pngOutputDir
    ) {
        if (!(mob instanceof IsDeathMobData data)) {
            return SpawnRollResult.NOT_ELIGIBLE;
        }

        List<MobModule> candidates = ModuleRegistry.getSupportedModules(mob);
        if (candidates.isEmpty()) {
            return SpawnRollResult.NOT_ELIGIBLE;
        }

        int nonePercent = NoneChanceService.resolveEffectiveNonePercent(level, mob);
        if (NoneChanceService.shouldRollNone(
                timeMillis, mob.getUUID(), mob.getX(), mob.getY(), mob.getZ(), nonePercent)) {
            data.isdeath$setRolled(true);
            data.isdeath$setModuleId(null);
            data.isdeath$setAiApplied(true);
            PhantomChickenManager.tryConvertPostRollAnimalIfInZone(level, mob);
            if (addEntityToLevel) {
                level.addFreshEntity(mob);
            }
            return SpawnRollResult.ASSIGNED_NONE;
        }

        ModuleGridRandomizer.RollDetails<MobModule> details = ModuleGridRandomizer.drawAndSelectDetailed(
                timeMillis, mob.getUUID(), mob.getX(), mob.getY(), mob.getZ(), candidates);

        if (pngOutputDir != null) {
            exportGridQuietly(pngOutputDir, timeMillis, mob, candidates, details);
        }

        if (details.outcome().luckyTieFailure()) {
            data.isdeath$setRolled(true);
            data.isdeath$setModuleId(null);
            data.isdeath$setAiApplied(true);
            if (addEntityToLevel) {
                level.addFreshEntity(mob);
            }
            triggerLuckyTieFailure(level, mob, fallbackPlayer);
            return SpawnRollResult.LUCKY_TIE_DISCARDED;
        }

        MobModule winner = Objects.requireNonNull(details.outcome().winner(), "winner");
        if (PhantomChickenManager.tryConvertRolledWinnerToPhantom(level, mob, winner)) {
            if (addEntityToLevel) {
                level.addFreshEntity(mob);
            }
            return SpawnRollResult.ASSIGNED_MODULE;
        }
        data.isdeath$setRolled(true);
        data.isdeath$setModuleId(winner.getId());
        data.isdeath$setAiApplied(true);
        winner.onAttach(mob, data.isdeath$getModuleState(), true);
        if (addEntityToLevel) {
            level.addFreshEntity(mob);
        }
        return SpawnRollResult.ASSIGNED_MODULE;
    }

    private static void exportGridQuietly(
            Path outputDir,
            long timeMillis,
            Mob mob,
            List<MobModule> candidates,
            ModuleGridRandomizer.RollDetails<MobModule> details
    ) {
        String mobPath = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
        try {
            GridPngExporter.exportGrid(outputDir, timeMillis, ZoneId.systemDefault(), mobPath, candidates, details);
        } catch (IOException ex) {
            IsDeath.LOGGER.warn("Failed to export random module grid PNG for {} to {}", mobPath, outputDir, ex);
        }
    }

    public static void triggerLuckyTieFailure(ServerLevel level, Mob mob, @Nullable Player fallbackPlayer) {
        Player recipient = level.getNearestPlayer(mob, NoneChanceService.PLAYER_SEARCH_RADIUS);
        if (recipient == null) {
            recipient = level.getNearestPlayer(mob, -1.0);
        }
        if (recipient == null) {
            recipient = fallbackPlayer;
        }
        if (recipient != null) {
            recipient.sendSystemMessage(Component.literal(LUCKY_TIE_MESSAGE));
        }
        BiConsumer<Player, String> observer = luckyTieObserver;
        if (observer != null) {
            observer.accept(recipient, LUCKY_TIE_MESSAGE);
        }
        mob.discard();
    }
}
