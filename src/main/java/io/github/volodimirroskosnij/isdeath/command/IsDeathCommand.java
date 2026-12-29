package io.github.volodimirroskosnij.isdeath.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderMath;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import io.github.volodimirroskosnij.isdeath.random.GridPngExporter;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Registers the {@code /isdeath spawn <mob> <module>} command without permission restrictions.
 */
public final class IsDeathCommand {

    public static final String MODULE_NONE = "none";
    public static final String MODULE_RANDOM = "random";
    public static final String SECRET_FAIL_QUESTION = "?";
    public static final String SECRET_FAIL_BINARY = "00111111";

    @Nullable
    private static Path pngOutputDirOverride;

    private static final double MAX_RAYCAST_DISTANCE = 5.0;
    private static final double AIR_FALLBACK_DISTANCE = 4.0;
    private static final double HIT_BACKSTEP_DISTANCE = 0.6;

    public static void setPngOutputDirForTests(@Nullable Path outputDir) {
        pngOutputDirOverride = outputDir;
    }

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_MOBS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(
                    BuiltInRegistries.ENTITY_TYPE.stream()
                            .filter(ModuleRegistry::hasSupportedModulesForType)
                            .map(BuiltInRegistries.ENTITY_TYPE::getKey),
                    builder
            );

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_MODULES = (ctx, builder) -> {
        ResourceLocation mobId;
        try {
            mobId = ResourceLocationArgument.getId(ctx, "mob");
        } catch (IllegalArgumentException ignored) {
            return Suggestions.empty();
        }
        Optional<EntityType<?>> maybeType = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (maybeType.isEmpty()) {
            return Suggestions.empty();
        }
        List<MobModule> supported = ModuleRegistry.getSupportedModulesForType(maybeType.get());
        if (supported.isEmpty()) {
            return Suggestions.empty();
        }
        List<String> suggestions = new ArrayList<>(supported.size() + 4);
        for (MobModule module : supported) {
            suggestions.add(module.getId());
        }
        if (maybeType.get() == EntityType.COW) {
            suggestions.add(SektantCowModule.ID + " sacred");
            suggestions.add(SektantCowModule.ID + " guardian");
        } else if (maybeType.get() == EntityType.CAVE_SPIDER) {
            suggestions.add(MinminSpiderModule.ID + " 5");
            suggestions.add(MinminSpiderModule.ID + " 15");
            suggestions.add(MinminSpiderModule.ID + " 30");
        }
        suggestions.add(MODULE_NONE);
        suggestions.add(MODULE_RANDOM);
        return SharedSuggestionProvider.suggest(suggestions, builder);
    };

    private IsDeathCommand() {
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            CommandBuildContext registryAccess,
            Commands.CommandSelection environment
    ) {
        dispatcher.register(Commands.literal("isdeath")
                .requires(source -> true)
                .then(Commands.literal("spawn")
                        .then(Commands.argument("mob", ResourceLocationArgument.id())
                                .suggests(SUGGEST_MOBS)
                                .then(Commands.argument("module", StringArgumentType.greedyString())
                                        .suggests(SUGGEST_MODULES)
                                        .executes(ctx -> executeSpawn(
                                                ctx.getSource(),
                                                ResourceLocationArgument.getId(ctx, "mob"),
                                                StringArgumentType.getString(ctx, "module")
                                        ))))));
    }

    private static int executeSpawn(CommandSourceStack source, ResourceLocation mobId, String rawModule) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("command.isdeath.spawn.error.player_required"));
            return 0;
        }

        Optional<EntityType<?>> maybeType = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (maybeType.isEmpty() || !ModuleRegistry.hasSupportedModulesForType(maybeType.get())) {
            source.sendFailure(Component.translatable("command.isdeath.spawn.error.invalid_selection"));
            return 0;
        }
        EntityType<?> entityType = maybeType.get();

        String normalizedModule = rawModule.trim().toLowerCase(Locale.ROOT);
        boolean isSecretFail = SECRET_FAIL_QUESTION.equals(normalizedModule)
                || SECRET_FAIL_BINARY.equals(normalizedModule);
        boolean isNone = MODULE_NONE.equals(normalizedModule);
        boolean isRandom = MODULE_RANDOM.equals(normalizedModule);
        SektantSubSpec sektantSubSpec = parseSektantSubSpec(entityType, normalizedModule);
        Integer minminExplicitHordeSize = parseMinminHordeSize(entityType, normalizedModule);
        MobModule explicitModule;
        if (sektantSubSpec != null) {
            explicitModule = ModuleRegistry.get(SektantCowModule.ID);
        } else if (minminExplicitHordeSize != null) {
            explicitModule = ModuleRegistry.get(MinminSpiderModule.ID);
        } else {
            explicitModule = ModuleRegistry.get(normalizedModule);
        }

        if (!isSecretFail && !isNone && !isRandom && explicitModule == null) {
            source.sendFailure(Component.translatable("command.isdeath.spawn.error.invalid_selection"));
            return 0;
        }
        if (explicitModule != null && !explicitModule.supportsEntityType(entityType)) {
            source.sendFailure(Component.translatable("command.isdeath.spawn.error.invalid_selection"));
            return 0;
        }

        ServerLevel level = player.serverLevel();
        Entity created = entityType.create(level);
        if (!(created instanceof Mob mob)) {
            if (created != null) {
                created.discard();
            }
            source.sendFailure(Component.translatable("command.isdeath.spawn.error.invalid_selection"));
            return 0;
        }

        Vec3 spawnPos = computeLookSpawnPosition(level, player);
        float yaw = Mth.wrapDegrees(player.getYRot() + 180.0f);
        mob.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, yaw, 0.0f);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null, null);
        if (mob.isPassenger() && mob.getVehicle() != null) {
            Entity mount = mob.getVehicle();
            mob.stopRiding();
            mount.discard();
        }
        if (mob instanceof Zombie zombie) {
            zombie.setBaby(false);
        } else if (mob instanceof AgeableMob ageable && ageable.isBaby()) {
            ageable.setAge(0);
        }

        if (ModuleRegistry.getSupportedModules(mob).isEmpty()
                || (explicitModule != null && !explicitModule.supports(mob))) {
            mob.discard();
            source.sendFailure(Component.translatable("command.isdeath.spawn.error.invalid_selection"));
            return 0;
        }

        if (isSecretFail) {
            MobModuleSpawnService.preMarkRolled(mob, null);
            level.addFreshEntity(mob);
            MobModuleSpawnService.triggerLuckyTieFailure(level, mob, player);
            return 1;
        }

        if (isNone) {
            MobModuleSpawnService.spawnWithExplicitModule(mob, level, null);
            return 1;
        }

        if (explicitModule != null) {
            if (sektantSubSpec != null && mob instanceof Cow cow) {
                int variant = sektantSubSpec.variant() >= 0
                        ? sektantSubSpec.variant()
                        : cow.getRandom().nextInt(SektantCowMath.GUARDIAN_VARIANT_COUNT);
                SektantCowController.preConfigureExplicitRole(cow, sektantSubSpec.sacred(), variant);
            } else if (minminExplicitHordeSize != null && mob instanceof CaveSpider spider) {
                MinminSpiderController.preConfigureExplicitHordeSize(spider, minminExplicitHordeSize);
            }
            MobModuleSpawnService.spawnWithExplicitModule(mob, level, explicitModule);
            return 1;
        }

        // "random": runs the full spawn pipeline and exports 256x256 PNG to random_png when drawn
        Path pngDir = pngOutputDirOverride != null ? pngOutputDirOverride : GridPngExporter.getDefaultOutputDir();
        MobModuleSpawnService.spawnWithRandomRollAndPng(mob, level, player, pngDir);
        return 1;
    }

    public static Vec3 computeLookSpawnPosition(ServerLevel level, ServerPlayer player) {
        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = player.getLookAngle().normalize();
        Vec3 maxEnd = eyePos.add(lookVec.scale(MAX_RAYCAST_DISTANCE));
        BlockHitResult hit = level.clip(new ClipContext(
                eyePos,
                maxEnd,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        if (hit.getType() == HitResult.Type.BLOCK) {
            double hitDistance = hit.getLocation().distanceTo(eyePos);
            double safeDistance = Math.max(0.5, hitDistance - HIT_BACKSTEP_DISTANCE);
            return eyePos.add(lookVec.scale(safeDistance));
        }
        return eyePos.add(lookVec.scale(AIR_FALLBACK_DISTANCE));
    }

    private record SektantSubSpec(boolean sacred, int variant) {
    }

    @Nullable
    private static SektantSubSpec parseSektantSubSpec(EntityType<?> entityType, String normalizedModule) {
        if (entityType != EntityType.COW || !normalizedModule.startsWith(SektantCowModule.ID + " ")) {
            return null;
        }
        String[] parts = normalizedModule.split("\\s+");
        if (parts.length == 2 && "sacred".equals(parts[1])) {
            return new SektantSubSpec(true, 0);
        }
        if (parts.length == 2 && "guardian".equals(parts[1])) {
            return new SektantSubSpec(false, -1);
        }
        if (parts.length == 3 && "guardian".equals(parts[1])) {
            try {
                int parsed = Integer.parseInt(parts[2]);
                if (parsed >= 0 && parsed < SektantCowMath.GUARDIAN_VARIANT_COUNT) {
                    return new SektantSubSpec(false, parsed);
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    @Nullable
    private static Integer parseMinminHordeSize(EntityType<?> entityType, String normalizedModule) {
        if (entityType != EntityType.CAVE_SPIDER || !normalizedModule.startsWith(MinminSpiderModule.ID + " ")) {
            return null;
        }
        String[] parts = normalizedModule.split("\\s+");
        if (parts.length != 2) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(parts[1]);
            if (parsed >= MinminSpiderMath.MIN_HORDE_SIZE && parsed <= MinminSpiderMath.MAX_HORDE_SIZE) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            return null;
        }
        return null;
    }
}
