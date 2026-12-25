package io.github.volodimirroskosnij.isdeath.gametest.camel;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.camel.CamelStubModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.BotSpawnConfig;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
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
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * End-to-end server GameTests verifying Camel module stubs (kamikaze, camel.stub.1, camel.stub.2),
 * /isdeath spawn minecraft:camel autocomplete/spawning, adult-only eligibility, and NBT persistence.
 */
public final class CamelModuleGameTest {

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
    public void nonOpBotCanSpawnCamelModulesAndAutocompleteFiltersToCamelOnly(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        Vec3 botPos = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        Path tempPngDir = Files.createTempDirectory("isdeath_camel_png_");
        IsDeathCommand.setPngOutputDirForTests(tempPngDir);
        try {
            BotHandle bot = spawnNonOpBot(helper, "CamelBot", botPos);
            ServerPlayer player = bot.asServerPlayer();
            AABB searchBox = new AABB(origin).inflate(12.0);

            // Autocomplete for minecraft:camel must suggest only camel modules + none + random
            var dispatcher = level.getServer().getCommands().getDispatcher();
            ParseResults<CommandSourceStack> parsed = dispatcher.parse(
                    "isdeath spawn minecraft:camel ", player.createCommandSourceStack());
            Suggestions suggestions = dispatcher.getCompletionSuggestions(parsed).get();
            Set<String> suggestedTexts = suggestions.getList().stream()
                    .map(Suggestion::getText)
                    .collect(Collectors.toSet());
            helper.assertTrue(suggestedTexts.containsAll(List.of(
                            KamikazeModule.ID, CamelStubModule.STUB_1_ID, CamelStubModule.STUB_2_ID, "none", "random")),
                    "Camel autocomplete missing expected options: " + suggestedTexts);
            helper.assertFalse(suggestedTexts.contains(MoleModule.ID),
                    "Camel autocomplete must exclude zombie module 'mole': " + suggestedTexts);
            helper.assertFalse(suggestedTexts.contains(ZombieStubModule.STUB_1_ID),
                    "Camel autocomplete must exclude zombie stubs: " + suggestedTexts);
            helper.assertFalse(suggestedTexts.contains(IsDeathCommand.SECRET_FAIL_QUESTION),
                    "Secret '?' must be hidden from camel autocomplete");

            // Explicit camel modules
            for (String expectedId : List.of(
                    KamikazeModule.ID, CamelStubModule.STUB_1_ID, CamelStubModule.STUB_2_ID)) {
                List<String> feedback = new ArrayList<>();
                int result = runCommand(player, "isdeath spawn minecraft:camel " + expectedId, feedback);
                helper.assertTrue(result == 1, "Expected success for camel module " + expectedId);
                helper.assertTrue(feedback.isEmpty(), "Expected silent camel spawn, got " + feedback);

                List<Camel> matching = level.getEntitiesOfClass(Camel.class, searchBox, c ->
                        c.getType() == EntityType.CAMEL
                                && expectedId.equals(((IsDeathMobData) c).isdeath$getModuleId()));
                helper.assertTrue(matching.size() == 1, "Expected 1 camel with module " + expectedId);
                Camel spawned = matching.get(0);
                helper.assertFalse(spawned.isBaby(), "Command-spawned camel must be adult");
                helper.assertTrue(((IsDeathMobData) spawned).isdeath$isRolled(), "Spawned camel must be rolled");
                spawned.discard();
            }

            // Cross-mob rejection: zombie module on camel must fail without spawning
            List<String> crossFeedback = new ArrayList<>();
            int crossResult = runCommand(player, "isdeath spawn minecraft:camel " + MoleModule.ID, crossFeedback);
            helper.assertTrue(crossResult == 0, "Zombie module on camel must return 0");
            helper.assertFalse(crossFeedback.isEmpty(), "Cross-mob mismatch must send error");
            helper.assertTrue(level.getEntitiesOfClass(Camel.class, searchBox).isEmpty(),
                    "Camel must NOT spawn when given zombie module");

            // "none" and "random"
            helper.assertTrue(runCommand(player, "isdeath spawn minecraft:camel none", new ArrayList<>()) == 1,
                    "Expected success for camel none");
            List<Camel> noneCamels = level.getEntitiesOfClass(Camel.class, searchBox, c ->
                    ((IsDeathMobData) c).isdeath$isRolled()
                            && ((IsDeathMobData) c).isdeath$getModuleId() == null);
            helper.assertTrue(noneCamels.size() == 1, "Expected 1 rolled camel with null module for 'none'");
            noneCamels.forEach(Camel::discard);

            helper.assertTrue(runCommand(player, "isdeath spawn minecraft:camel random", new ArrayList<>()) == 1,
                    "Expected success for camel random");
            for (Camel camel : level.getEntitiesOfClass(Camel.class, searchBox)) {
                helper.assertTrue(((IsDeathMobData) camel).isdeath$isRolled(), "Random camel must be rolled");
                String id = ((IsDeathMobData) camel).isdeath$getModuleId();
                helper.assertTrue(
                        id == null || Set.of(
                                KamikazeModule.ID, CamelStubModule.STUB_1_ID, CamelStubModule.STUB_2_ID).contains(id),
                        "Unexpected random camel module id: " + id
                );
                camel.discard();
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

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void adultCamelPersistsNbtAcrossReloadWhileBabyCamelStaysUnrolled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));

        Camel adult = EntityType.CAMEL.create(level);
        helper.assertTrue(adult != null, "Failed to create camel");
        adult.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
        adult.setBaby(false);
        MobModuleSpawnService.preMarkRolled(adult, KamikazeModule.ID);
        level.addFreshEntity(adult);

        CompoundTag savedNbt = new CompoundTag();
        adult.saveWithoutId(savedNbt);
        adult.discard();

        Camel reloaded = EntityType.CAMEL.create(level);
        helper.assertTrue(reloaded != null, "Failed to create reloaded camel");
        reloaded.load(savedNbt);
        level.addFreshEntity(reloaded);

        IsDeathMobData reloadedData = (IsDeathMobData) reloaded;
        helper.assertTrue(reloadedData.isdeath$isRolled(), "Reloaded camel must stay rolled");
        helper.assertTrue(KamikazeModule.ID.equals(reloadedData.isdeath$getModuleId()),
                "Reloaded camel module must stay 'kamikaze' without reroll");
        reloaded.discard();

        Camel baby = EntityType.CAMEL.create(level);
        helper.assertTrue(baby != null, "Failed to create baby camel");
        baby.moveTo(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5, 0.0f, 0.0f);
        baby.setBaby(true);
        level.addFreshEntity(baby);
        helper.assertFalse(((IsDeathMobData) baby).isdeath$isRolled(), "Baby camel must NOT roll");
        helper.assertTrue(((IsDeathMobData) baby).isdeath$getModuleId() == null, "Baby camel module must stay null");
        baby.discard();

        helper.succeed();
    }
}
