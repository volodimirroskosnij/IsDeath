package io.github.volodimirroskosnij.isdeath.gametest.zombie;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.random.GridPngExporter;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * End-to-end server GameTests verifying Zombie module spawning, NBT persistence,
 * per-player none% events, and /isdeath spawn via player-simulator bots.
 */
public final class ZombieModuleGameTest {

    private static BotHandle spawnNonOpBot(GameTestHelper helper, String name, Vec3 pos) {
        ServerLevel level = helper.getLevel();
        BotHandle bot = PlayerSimApi.spawn(level, BotSpawnConfig.builder(name, pos)
                .look(0.0f, 0.0f)
                .gameMode(GameType.SURVIVAL)
                .ephemeral(true)
                .build());
        level.getServer().getPlayerList().deop(bot.asServerPlayer().getGameProfile());
        return bot;
    }

    private static int runCommand(
            ServerPlayer player,
            String command,
            List<String> capturedMessages
    ) throws CommandSyntaxException {
        CommandSource capturingSource = new CommandSource() {
            @Override
            public void sendSystemMessage(Component component) {
                capturedMessages.add(component.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack stack = player.createCommandSourceStack().withSource(capturingSource);
        return player.server.getCommands().getDispatcher().execute(command, stack);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void nonOpBotCanSpawnExplicitNoneAndRandomZombies(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        Vec3 botPos = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        try {
            BotHandle bot = spawnNonOpBot(helper, "SpawnBot", botPos);
            ServerPlayer player = bot.asServerPlayer();
            helper.assertFalse(player.hasPermissions(1), "Bot must not have OP permissions");

            AABB searchBox = new AABB(origin).inflate(10.0);

            for (String expectedId : List.of(
                    MoleModule.ID, ZombieStubModule.STUB_1_ID, ZombieStubModule.STUB_2_ID)) {
                List<String> feedback = new ArrayList<>();
                int result = runCommand(player, "isdeath spawn minecraft:zombie " + expectedId, feedback);
                helper.assertTrue(result == 1, "Expected success for module " + expectedId);
                helper.assertTrue(feedback.isEmpty(), "Successful spawn should be silent, got " + feedback);

                List<Zombie> matching = level.getEntitiesOfClass(Zombie.class, searchBox, z ->
                        z.getType() == EntityType.ZOMBIE
                                && expectedId.equals(((IsDeathMobData) z).isdeath$getModuleId()));
                helper.assertTrue(matching.size() == 1, "Expected 1 zombie with module " + expectedId);
                Zombie spawned = matching.get(0);
                helper.assertFalse(spawned.isBaby(), "Command-spawned zombie must be adult");
                helper.assertTrue(((IsDeathMobData) spawned).isdeath$isRolled(), "Spawned zombie must be marked rolled");
                spawned.discard();
            }

            // Test "none"
            List<String> noneFeedback = new ArrayList<>();
            int noneResult = runCommand(player, "isdeath spawn minecraft:zombie none", noneFeedback);
            helper.assertTrue(noneResult == 1, "Expected success for none");
            helper.assertTrue(noneFeedback.isEmpty(), "Expected silent none spawn");
            List<Zombie> noneZombies = level.getEntitiesOfClass(Zombie.class, searchBox, z ->
                    z.getType() == EntityType.ZOMBIE
                            && ((IsDeathMobData) z).isdeath$isRolled()
                            && ((IsDeathMobData) z).isdeath$getModuleId() == null);
            helper.assertTrue(noneZombies.size() == 1, "Expected 1 rolled zombie with null module for 'none'");
            noneZombies.forEach(Zombie::discard);

            // Test "random" executes full pipeline
            List<String> randomFeedback = new ArrayList<>();
            int randomResult = runCommand(player, "isdeath spawn minecraft:zombie random", randomFeedback);
            helper.assertTrue(randomResult == 1, "Expected success exit code for random");
            List<Zombie> randomZombies = level.getEntitiesOfClass(Zombie.class, searchBox,
                    z -> z.getType() == EntityType.ZOMBIE);
            for (Zombie z : randomZombies) {
                helper.assertTrue(((IsDeathMobData) z).isdeath$isRolled(), "Random zombie must be rolled");
                String id = ((IsDeathMobData) z).isdeath$getModuleId();
                helper.assertTrue(
                        id == null || Set.of(
                                MoleModule.ID, ZombieStubModule.STUB_1_ID, ZombieStubModule.STUB_2_ID).contains(id),
                        "Unexpected random module id: " + id
                );
                z.discard();
            }
            helper.succeed();
        } finally {
            PlayerSimApi.despawnAll(level.getServer());
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void invalidMobOrModuleReturnsErrorWithoutSpawning(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        Vec3 botPos = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        try {
            BotHandle bot = spawnNonOpBot(helper, "ErrBot", botPos);
            ServerPlayer player = bot.asServerPlayer();
            AABB searchBox = new AABB(origin).inflate(10.0);

            List<String> badMobFeedback = new ArrayList<>();
            int badMobResult = runCommand(player, "isdeath spawn minecraft:skeleton mole", badMobFeedback);
            helper.assertTrue(badMobResult == 0, "Invalid mob must return 0");
            helper.assertFalse(badMobFeedback.isEmpty(), "Invalid mob must send chat error");
            helper.assertTrue(level.getEntitiesOfClass(Skeleton.class, searchBox).isEmpty(),
                    "Skeleton must NOT spawn when invalid mob selected");
            helper.assertTrue(level.getEntitiesOfClass(Zombie.class, searchBox).isEmpty(),
                    "Zombie must NOT spawn when invalid mob selected");

            List<String> badModuleFeedback = new ArrayList<>();
            int badModResult = runCommand(player, "isdeath spawn minecraft:zombie unknown_mod", badModuleFeedback);
            helper.assertTrue(badModResult == 0, "Invalid module must return 0");
            helper.assertFalse(badModuleFeedback.isEmpty(), "Invalid module must send chat error");
            helper.assertTrue(level.getEntitiesOfClass(Zombie.class, searchBox).isEmpty(),
                    "Zombie must NOT spawn when invalid module selected");

            // Cross-mob module mismatch (camel module on zombie) must fail cleanly
            List<String> crossMobFeedback = new ArrayList<>();
            int crossResult = runCommand(player, "isdeath spawn minecraft:zombie " + KamikazeModule.ID, crossMobFeedback);
            helper.assertTrue(crossResult == 0, "Camel module on zombie must return 0");
            helper.assertFalse(crossMobFeedback.isEmpty(), "Cross-mob mismatch must send chat error");
            helper.assertTrue(level.getEntitiesOfClass(Zombie.class, searchBox).isEmpty(),
                    "Zombie must NOT spawn when given a camel module");

            // Console source (no player) must fail cleanly without spawning
            List<String> consoleFeedback = new ArrayList<>();
            CommandSource consoleSpy = new CommandSource() {
                @Override
                public void sendSystemMessage(Component component) {
                    consoleFeedback.add(component.getString());
                }

                @Override
                public boolean acceptsSuccess() {
                    return true;
                }

                @Override
                public boolean acceptsFailure() {
                    return true;
                }

                @Override
                public boolean shouldInformAdmins() {
                    return false;
                }
            };
            CommandSourceStack consoleStack = level.getServer().createCommandSourceStack().withSource(consoleSpy);
            int consoleResult = level.getServer().getCommands().getDispatcher()
                    .execute("isdeath spawn minecraft:zombie mole", consoleStack);
            helper.assertTrue(consoleResult == 0, "Console execution must fail without look position");
            helper.assertFalse(consoleFeedback.isEmpty(), "Console execution must emit error message");

            helper.succeed();
        } finally {
            PlayerSimApi.despawnAll(level.getServer());
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void secretTieFailureArgsDiscardEntityMessagePlayerAndStayHiddenFromAutocomplete(
            GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        Vec3 botPos = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        try {
            BotHandle bot = spawnNonOpBot(helper, "LuckyBot", botPos);
            ServerPlayer player = bot.asServerPlayer();
            AABB searchBox = new AABB(origin).inflate(10.0);

            // Check mob autocomplete only suggests supported mobs (currently minecraft:zombie)
            var dispatcher = level.getServer().getCommands().getDispatcher();
            ParseResults<CommandSourceStack> parsedMob = dispatcher.parse(
                    "isdeath spawn ", player.createCommandSourceStack());
            Set<String> suggestedMobs = dispatcher.getCompletionSuggestions(parsedMob).get().getList().stream()
                    .map(Suggestion::getText)
                    .collect(Collectors.toSet());
            helper.assertTrue(suggestedMobs.contains("minecraft:zombie"),
                    "Mob autocomplete must include minecraft:zombie: " + suggestedMobs);
            helper.assertTrue(suggestedMobs.contains("minecraft:camel"),
                    "Mob autocomplete must include minecraft:camel: " + suggestedMobs);
            helper.assertFalse(suggestedMobs.contains("minecraft:skeleton"),
                    "Mob autocomplete must exclude unsupported mobs: " + suggestedMobs);

            // Unsupported mob must suggest no modules
            ParseResults<CommandSourceStack> parsedUnsupportedMod = dispatcher.parse(
                    "isdeath spawn minecraft:skeleton ", player.createCommandSourceStack());
            helper.assertTrue(dispatcher.getCompletionSuggestions(parsedUnsupportedMod).get().getList().isEmpty(),
                    "Unsupported mob must not receive module autocomplete suggestions");

            // Check autocomplete suggestions exclude secret options
            ParseResults<CommandSourceStack> parsed = dispatcher.parse(
                    "isdeath spawn minecraft:zombie ", player.createCommandSourceStack());
            Suggestions suggestions = dispatcher.getCompletionSuggestions(parsed).get();
            Set<String> suggestedTexts = suggestions.getList().stream()
                    .map(Suggestion::getText)
                    .collect(Collectors.toSet());

            helper.assertTrue(suggestedTexts.containsAll(List.of(
                            MoleModule.ID, ZombieStubModule.STUB_1_ID, ZombieStubModule.STUB_2_ID, "none", "random")),
                    "Autocomplete missing standard options: " + suggestedTexts);
            helper.assertFalse(suggestedTexts.contains(KamikazeModule.ID),
                    "Zombie autocomplete must exclude camel modules: " + suggestedTexts);
            helper.assertFalse(suggestedTexts.contains(IsDeathCommand.SECRET_FAIL_QUESTION),
                    "Secret '?' must be hidden from autocomplete");
            helper.assertFalse(suggestedTexts.contains(IsDeathCommand.SECRET_FAIL_BINARY),
                    "Secret '00111111' must be hidden from autocomplete");

            for (String secretArg : List.of(
                    IsDeathCommand.SECRET_FAIL_QUESTION,
                    IsDeathCommand.SECRET_FAIL_BINARY
            )) {
                AtomicReference<String> observedMessage = new AtomicReference<>();
                AtomicReference<ServerPlayer> observedRecipient = new AtomicReference<>();
                MobModuleSpawnService.setLuckyTieObserverForTests((recipient, msg) -> {
                    if (recipient instanceof ServerPlayer sp) {
                        observedRecipient.set(sp);
                    }
                    observedMessage.set(msg);
                });

                List<String> cmdFeedback = new ArrayList<>();
                int res = runCommand(player, "isdeath spawn minecraft:zombie " + secretArg, cmdFeedback);
                helper.assertTrue(res == 1, "Expected command execution for secret arg " + secretArg);
                helper.assertTrue(cmdFeedback.isEmpty(), "Expected silent command feedback");
                helper.assertTrue(MobModuleSpawnService.LUCKY_TIE_MESSAGE.equals(observedMessage.get()),
                        "Wrong lucky tie chat text: " + observedMessage.get());
                helper.assertTrue(player.equals(observedRecipient.get()),
                        "Message should target nearest player (bot)");
                helper.assertTrue(level.getEntitiesOfClass(Zombie.class, searchBox).isEmpty(),
                        "Zombie must be discarded after tie failure for " + secretArg);
            }
            helper.succeed();
        } finally {
            MobModuleSpawnService.setLuckyTieObserverForTests(null);
            PlayerSimApi.despawnAll(level.getServer());
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void adultZombiePersistsNbtAcrossReloadWhileBabyZombieAndHuskStayUnrolled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));

        // 1. Pre-assign mole + custom module state, serialize to NBT, reload into fresh Zombie
        Zombie original = EntityType.ZOMBIE.create(level);
        helper.assertTrue(original != null, "Failed to create zombie");
        original.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
        original.setBaby(false);
        MobModuleSpawnService.preMarkRolled(original, MoleModule.ID);
        ((IsDeathMobData) original).isdeath$getModuleState().putInt("customCounter", 42);
        level.addFreshEntity(original);

        CompoundTag savedNbt = new CompoundTag();
        original.saveWithoutId(savedNbt);
        original.discard();

        helper.assertTrue(savedNbt.contains("isdeath"), "Expected 'isdeath' NBT compound on rolled zombie");

        Zombie reloaded = EntityType.ZOMBIE.create(level);
        helper.assertTrue(reloaded != null, "Failed to create reloaded zombie");
        reloaded.load(savedNbt);
        level.addFreshEntity(reloaded);

        IsDeathMobData reloadedData = (IsDeathMobData) reloaded;
        helper.assertTrue(reloadedData.isdeath$isRolled(), "Reloaded zombie must remain rolled");
        helper.assertTrue(MoleModule.ID.equals(reloadedData.isdeath$getModuleId()),
                "Reloaded module must remain 'mole' without reroll");
        helper.assertTrue(reloadedData.isdeath$getModuleState().getInt("customCounter") == 42,
                "Per-mob state must persist across NBT reload");
        reloaded.discard();

        // 2. Baby Zombie must NOT get rolled/module
        Zombie baby = EntityType.ZOMBIE.create(level);
        helper.assertTrue(baby != null, "Failed to create baby zombie");
        baby.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
        baby.setBaby(true);
        level.addFreshEntity(baby);
        helper.assertFalse(((IsDeathMobData) baby).isdeath$isRolled(), "Baby zombie must NOT roll");
        helper.assertTrue(((IsDeathMobData) baby).isdeath$getModuleId() == null, "Baby zombie module must be null");
        baby.discard();

        // 3. Husk must NOT get rolled/module
        Husk husk = EntityType.HUSK.create(level);
        helper.assertTrue(husk != null, "Failed to create husk");
        husk.moveTo(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
        level.addFreshEntity(husk);
        helper.assertFalse(((IsDeathMobData) husk).isdeath$isRolled(), "Husk must NOT roll");
        helper.assertTrue(((IsDeathMobData) husk).isdeath$getModuleId() == null, "Husk module must be null");
        husk.discard();

        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void playerJoinEvenTimeIncrementsNonePercentAndPlayerDeathResetsIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        Vec3 botPos = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        try {
            BotHandle bot = spawnNonOpBot(helper, "PercentBot", botPos);
            ServerPlayer player = bot.asServerPlayer();
            IsDeathPlayerData data = (IsDeathPlayerData) player;

            data.isdeath$setNonePercent(NoneChanceService.BASE_PERCENT);
            helper.assertTrue(data.isdeath$getNonePercent() == 1, "Expected base 1%");

            long evenMillis = LocalDateTime.of(2026, 12, 1, 12, 34, 56, 78_000_000)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli();
            long oddMillis = LocalDateTime.of(2026, 12, 1, 12, 35, 56, 78_000_000)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli();

            helper.assertTrue(NoneChanceService.onPlayerJoin(player, evenMillis, ZoneOffset.UTC),
                    "Even join time should increment");
            helper.assertTrue(data.isdeath$getNonePercent() == 2, "Expected 2% after even join");

            helper.assertFalse(NoneChanceService.onPlayerJoin(player, oddMillis, ZoneOffset.UTC),
                    "Odd join time must not increment");
            helper.assertTrue(data.isdeath$getNonePercent() == 2, "Expected 2% unchanged after odd join");

            // Verify cap at 10%
            for (int i = 0; i < 15; i++) {
                NoneChanceService.onPlayerJoin(player, evenMillis, ZoneOffset.UTC);
            }
            helper.assertTrue(data.isdeath$getNonePercent() == NoneChanceService.MAX_PERCENT,
                    "Expected cap at 10%");

            // Kill player -> AFTER_DEATH hook resets percent back to 1%
            player.kill();
            helper.assertTrue(data.isdeath$getNonePercent() == NoneChanceService.BASE_PERCENT,
                    "Player death must reset none% back to base 1%");

            helper.succeed();
        } finally {
            PlayerSimApi.despawnAll(level.getServer());
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void commandRandomExports256x256PngWhileNaturalNoneAndExplicitDoNot(GameTestHelper helper)
            throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        Vec3 botPos = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        helper.assertTrue(
                GridPngExporter.OUTPUT_DIR_NAME.equals(
                        GridPngExporter.getDefaultOutputDir().getFileName().toString()),
                "Default PNG directory must be named 'random_png'"
        );

        Path tempPngDir = Files.createTempDirectory("isdeath_gametest_png_");
        IsDeathCommand.setPngOutputDirForTests(tempPngDir);
        try {
            BotHandle bot = spawnNonOpBot(helper, "PngBot", botPos);
            ServerPlayer player = bot.asServerPlayer();
            ((IsDeathPlayerData) player).isdeath$setNonePercent(NoneChanceService.BASE_PERCENT);
            AABB searchBox = new AABB(origin).inflate(10.0);

            // Explicit module and none must NOT emit PNGs
            runCommand(player, "isdeath spawn minecraft:zombie mole", new ArrayList<>());
            runCommand(player, "isdeath spawn minecraft:zombie none", new ArrayList<>());
            // Natural zombie spawn must NOT emit PNGs
            Zombie natural = EntityType.ZOMBIE.create(level);
            helper.assertTrue(natural != null, "Failed to create natural zombie");
            natural.moveTo(origin.getX() + 1.5, origin.getY(), origin.getZ() + 0.5, 0.0f, 0.0f);
            natural.setBaby(false);
            level.addFreshEntity(natural);
            level.getEntitiesOfClass(Zombie.class, searchBox).forEach(Zombie::discard);

            try (Stream<Path> s = Files.list(tempPngDir)) {
                helper.assertTrue(s.findAny().isEmpty(),
                        "No PNG must be created for explicit, none, or natural spawns");
            }

            // /isdeath spawn minecraft:zombie random draws 16x16 and writes 256x256 PNG when not none
            for (int i = 0; i < 4; i++) {
                runCommand(player, "isdeath spawn minecraft:zombie random", new ArrayList<>());
                level.getEntitiesOfClass(Zombie.class, searchBox).forEach(Zombie::discard);
            }

            List<Path> createdPngs;
            try (Stream<Path> s = Files.list(tempPngDir)) {
                createdPngs = s.toList();
            }
            helper.assertFalse(createdPngs.isEmpty(),
                    "Expected at least one PNG from /isdeath spawn minecraft:zombie random");
            for (Path png : createdPngs) {
                String name = png.getFileName().toString();
                helper.assertTrue(name.endsWith(".png") && name.contains("_zombie_"),
                        "Unexpected PNG filename: " + name);
                byte[] header = Files.readAllBytes(png);
                helper.assertTrue(header.length > 24 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G',
                        "File is not a valid PNG: " + name);
            }
            helper.succeed();
        } finally {
            IsDeathCommand.setPngOutputDirForTests(null);
            PlayerSimApi.despawnAll(level.getServer());
            try (Stream<Path> walk = Files.walk(tempPngDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                    }
                });
            }
        }
    }
}
