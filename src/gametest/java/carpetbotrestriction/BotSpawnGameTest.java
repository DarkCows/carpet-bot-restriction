package carpetbotrestriction;

import carpet.CarpetSettings;
import carpet.patches.EntityPlayerMPFake;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.core.UUIDUtil;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

public final class BotSpawnGameTest {
    @GameTest(maxTicks = 600)
    public void listsSuggestsAndSpawnsManagedBotsWithoutBlockingShadow(GameTestHelper test) throws IOException {
        var server = test.getLevel().getServer();
        var playerList = server.getPlayerList();
        var requester = test.makeMockServerPlayerInLevel();
        var history = FabricLoader.getInstance().getConfigDir().resolve("carpetbotrestriction/real_player_uuids.txt");
        test.assertTrue(Files.readAllLines(history).contains(requester.getUUID().toString()),
                "A successful real-player placement was not recorded");
        String oldCommandPlayer = CarpetSettings.commandPlayer;
        boolean oldOfflineSpawning = CarpetSettings.allowSpawningOfflinePlayers;
        CarpetSettings.commandPlayer = "true";
        CarpetSettings.allowSpawningOfflinePlayers = false;
        test.runBeforeTestEnd(() -> {
            CarpetSettings.commandPlayer = oldCommandPlayer;
            CarpetSettings.allowSpawningOfflinePlayers = oldOfflineSpawning;
        });
        var output = new CapturedOutput();
        var source = server.createCommandSourceStack().withSource(output).withLevel(test.getLevel())
                .withPosition(test.absoluteVec(new Vec3(0.5, 1, 0.5)));
        var nonOp = source.withEntity(requester).withPermission(PermissionSet.NO_PERMISSIONS);
        server.getCommands().performPrefixedCommand(source, "cbr managedBots true");
        server.getCommands().performPrefixedCommand(source, "cbr defaultMaxBots 1");
        server.getCommands().performPrefixedCommand(source, "cbr removeOnDisconnect true");
        test.runBeforeTestEnd(() -> {
            server.getCommands().performPrefixedCommand(source, "cbr managedBots true");
            server.getCommands().performPrefixedCommand(source, "cbr defaultMaxBots 2");
            server.getCommands().performPrefixedCommand(source, "cbr removeOnDisconnect false");
        });
        var configPath = history.resolveSibling("config.toml");
        test.assertValueEqual(CBRConfig.load(configPath).maxBots(requester.getUUID()), 1, "saved default limit");
        server.getCommands().performPrefixedCommand(nonOp, "cbr managedBots false");
        test.assertTrue(CarpetBotRestriction.config().managedBots(), "Non-operator could change managed mode");
        String botName = BotRoster.get(server).available(server, requester.getUUID()).getFirst();
        server.getCommands().performPrefixedCommand(nonOp, "cbr bots");
        test.assertTrue(output.messages.stream().anyMatch(text -> text.startsWith("[Carpet Bot Restriction] Available bots:")
                && text.contains(botName)), "Non-operator did not get the bot list: " + output.messages);
        String partial = "player cbrbot_";
        var suggestions = server.getCommands().suggestionBox().parse(partial + " spawn", new ServerPlayerSuggestionContext(requester))
                .computeSuggestions(partial.length());
        server.getCommands().performPrefixedCommand(nonOp, "player Steve spawn");
        test.assertTrue(output.messages.stream().anyMatch(text -> text.contains("not available to you")),
                "An arbitrary account name was not rejected");
        server.getCommands().performPrefixedCommand(nonOp, "player " + botName + " spawn");

        String ordinaryName = "CbrOrdinaryBot";
        var ordinaryProfile = NameAndId.createOffline(ordinaryName);
        server.services().nameToIdCache().add(ordinaryProfile);
        var firstId = new AtomicReference<UUID>();
        test.startSequence().thenWaitUntil(() -> {
            test.assertTrue(suggestions.isDone(), "Tab completion did not complete");
            test.assertTrue(suggestions.join().getList().stream().anyMatch(s -> s.getText().equals(botName)),
                    "Tab completion did not include " + botName + ": " + suggestions.join().getList());
            test.assertTrue(playerList.getPlayerByName(botName) instanceof EntityPlayerMPFake, "Managed bot did not spawn");
        }).thenExecute(() -> {
            var bot = playerList.getPlayerByName(botName);
            firstId.set(bot.getUUID());
            test.assertTrue(BotRoster.get(server).isOwner(bot.getUUID(), requester.getUUID()), "Bot lost its owner");
            test.assertFalse(bot.getUUID().equals(UUIDUtil.createOfflinePlayerUUID(botName)), "Bot used an offline-mode player UUID");
            var address = new InetSocketAddress("127.0.0.1", 0);
            test.assertTrue(playerList.canPlayerLogin(address, NameAndId.createOffline(botName)) != null, "Reserved name can log in");
            test.assertTrue(playerList.canPlayerLogin(address, new NameAndId(bot.getUUID(), "OtherName")) != null,
                    "Managed UUID can log in under another name");
            String nextName = BotRoster.get(server).available(server, requester.getUUID()).getFirst();
            server.getCommands().performPrefixedCommand(nonOp, "player " + nextName + " spawn");
            test.assertTrue(output.messages.stream().anyMatch(text -> text.contains("cannot have more than 1 bots")),
                    "The managed farm bypassed the per-player limit");
            bot.kill(test.getLevel());
        }).thenWaitUntil(() -> test.assertTrue(playerList.getPlayerByName(botName) == null, "Bot was not removed"))
                .thenExecute(() -> server.getCommands().performPrefixedCommand(nonOp, "player " + botName + " spawn"))
                .thenWaitUntil(() -> test.assertTrue(playerList.getPlayerByName(botName) instanceof EntityPlayerMPFake,
                        "An owned bot did not respawn"))
                .thenExecute(() -> {
            var bot = playerList.getPlayerByName(botName);
            test.assertValueEqual(bot.getUUID(), firstId.get(), "respawned bot UUID");
            server.getCommands().performPrefixedCommand(source, "cbr managedBots false");
            test.assertFalse(CarpetBotRestriction.config().managedBots(), "Managed mode did not turn off");
            test.assertTrue(playerList.getPlayerByName(botName) == bot, "Switching modes kicked the managed bot");
            test.assertTrue(playerList.canPlayerLogin(new InetSocketAddress("127.0.0.1", 0),
                    new NameAndId(bot.getUUID(), "OtherName")) != null, "Managed UUID was no longer reserved");
            server.getCommands().performPrefixedCommand(nonOp, "cbr bots");
            test.assertTrue(output.messages.stream().anyMatch(text -> text.contains("Managed bots are disabled")),
                    "Listing did not reflect the new mode");
            server.getCommands().performPrefixedCommand(source, "player " + ordinaryName + " spawn");
        }).thenWaitUntil(() -> test.assertTrue(playerList.getPlayer(ordinaryProfile.id()) instanceof EntityPlayerMPFake,
                "Ordinary Carpet spawn did not work after switching modes"))
                .thenExecute(() -> {
            var ordinaryBot = playerList.getPlayer(ordinaryProfile.id());
            server.getCommands().performPrefixedCommand(source, "cbr managedBots true");
            test.assertTrue(CarpetBotRestriction.config().managedBots(), "Managed mode did not turn back on");
            test.assertTrue(playerList.getPlayer(ordinaryProfile.id()) == ordinaryBot, "Switching modes kicked the ordinary bot");
            ordinaryBot.kill(test.getLevel());
            var bot = playerList.getPlayerByName(botName);
            server.getCommands().performPrefixedCommand(nonOp, "player " + requester.getGameProfile().name() + " shadow");
            test.assertTrue(playerList.getPlayer(requester.getUUID()) instanceof EntityPlayerMPFake shadow && shadow.isAShadow,
                    "Shadow did not spawn at the ordinary bot limit: " + output.messages);
            bot.kill(test.getLevel());
            playerList.getPlayer(requester.getUUID()).kill(test.getLevel());
        }).thenWaitUntil(() -> test.assertTrue(playerList.getPlayerByName(botName) == null, "Bot was not removed"))
                .thenSucceed();
    }

    private static final class CapturedOutput implements CommandSource {
        final List<String> messages = new ArrayList<>();

        @Override public void sendSystemMessage(Component message) { messages.add(message.getString()); }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }
}
