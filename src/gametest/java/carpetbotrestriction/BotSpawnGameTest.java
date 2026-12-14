package carpetbotrestriction;

import carpet.CarpetSettings;
import carpet.patches.EntityPlayerMPFake;
import me.lucko.fabric.api.permissions.v0.PermissionCheckEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.core.UUIDUtil;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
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
        var allowOrdinary = new AtomicBoolean();
        PermissionCheckEvent.EVENT.register((stack, permission) ->
                stack.getPlayer() == requester && permission.equals("carpetbotrestriction.user.spawn_unmanaged") && allowOrdinary.get()
                        ? TriState.TRUE : TriState.DEFAULT);
        test.runBeforeTestEnd(() -> allowOrdinary.set(false));
        server.getCommands().performPrefixedCommand(source, "cbr managedBots false");
        test.assertFalse(output.messages.stream().anyMatch(text -> text.contains("Set managedBots")),
                "The global managedBots command is still registered");
        server.getCommands().performPrefixedCommand(source, "cbr defaultMaxBots 1");
        server.getCommands().performPrefixedCommand(source, "cbr removeOnDisconnect true");
        test.runBeforeTestEnd(() -> {
            server.getCommands().performPrefixedCommand(source, "cbr defaultMaxBots 2");
            server.getCommands().performPrefixedCommand(source, "cbr removeOnDisconnect false");
        });
        var configPath = history.resolveSibling("config.toml");
        test.assertValueEqual(CBRConfig.load(configPath).maxBots(requester.getUUID()), 1, "saved default limit");
        String botName = BotRoster.get(server).available(server, requester.getUUID()).getFirst();
        server.getCommands().performPrefixedCommand(nonOp, "cbr bots");
        test.assertTrue(output.messages.stream().anyMatch(text -> text.startsWith("[Carpet Bot Restriction] Available bots:")
                && text.contains(botName)), "Non-operator did not get the bot list: " + output.messages);
        String partial = "player cbrbot_";
        var suggestions = server.getCommands().suggestionBox().parse(partial + " spawn", new ServerPlayerSuggestionContext(requester))
                .computeSuggestions(partial.length());
        String ordinaryName = "CbrOrdinaryBot";
        var ordinaryProfile = NameAndId.createOffline(ordinaryName);
        server.services().nameToIdCache().add(ordinaryProfile);
        server.getCommands().performPrefixedCommand(nonOp, "player " + ordinaryName + " spawn");
        test.assertTrue(output.messages.stream().anyMatch(text -> text.contains("not allowed to spawn non-managed bots")),
                "A non-managed name was not rejected without permission");
        server.getCommands().performPrefixedCommand(nonOp, "player " + botName + " spawn");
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
            respawn(test, (EntityPlayerMPFake) bot);
            test.assertTrue(BotRoster.get(server).isOwner(bot.getUUID(), requester.getUUID()),
                    "A respawned managed bot lost its owner");
            String nextName = BotRoster.get(server).available(server, requester.getUUID()).getFirst();
            server.getCommands().performPrefixedCommand(nonOp, "player " + nextName + " spawn");
            test.assertTrue(output.messages.getLast().contains("cannot have more than 1 bots"),
                    "The respawned managed bot did not count toward the per-player limit");
            server.getCommands().performPrefixedCommand(nonOp, "player " + botName + " kill");
        }).thenWaitUntil(() -> test.assertTrue(playerList.getPlayerByName(botName) == null, "Bot was not removed"))
                .thenExecute(() -> server.getCommands().performPrefixedCommand(nonOp, "player " + botName + " spawn"))
                .thenWaitUntil(() -> test.assertTrue(playerList.getPlayerByName(botName) instanceof EntityPlayerMPFake,
                        "An owned bot did not respawn"))
                .thenExecute(() -> {
            var bot = playerList.getPlayerByName(botName);
            test.assertValueEqual(bot.getUUID(), firstId.get(), "respawned bot UUID");
            allowOrdinary.set(true);
            server.getCommands().performPrefixedCommand(nonOp, "player " + ordinaryName + " spawn");
            test.assertTrue(output.messages.getLast().contains("cannot have more than 1 bots"),
                    "The non-managed permission bypassed the per-player limit");
            server.getCommands().performPrefixedCommand(source, "cbr defaultMaxBots 2");
            server.getCommands().performPrefixedCommand(nonOp, "cbr bots");
            test.assertTrue(output.messages.getLast().contains("Available bots:"),
                    "Granting ordinary spawns hid the managed bot list");
            server.getCommands().performPrefixedCommand(nonOp, "player " + ordinaryName + " spawn");
        }).thenWaitUntil(() -> test.assertTrue(playerList.getPlayer(ordinaryProfile.id()) instanceof EntityPlayerMPFake,
                "Ordinary Carpet spawn did not work after granting permission"))
                .thenExecute(() -> {
            allowOrdinary.set(false);
            respawn(test, (EntityPlayerMPFake) playerList.getPlayer(ordinaryProfile.id()));
            test.assertTrue(BotRoster.get(server).isOwner(ordinaryProfile.id(), requester.getUUID()),
                    "A respawned ordinary bot lost its owner");
            server.getCommands().performPrefixedCommand(nonOp, "player " + ordinaryName + " kill");
        }).thenWaitUntil(() -> test.assertTrue(playerList.getPlayer(ordinaryProfile.id()) == null, "Ordinary bot was not removed"))
                .thenExecute(() -> {
            server.getCommands().performPrefixedCommand(nonOp, "player " + ordinaryName + " spawn");
            test.assertTrue(output.messages.getLast().contains("not allowed to spawn non-managed bots"),
                    "Revoking permission did not block new ordinary spawns: " + output.messages);
            server.getCommands().performPrefixedCommand(source, "cbr defaultMaxBots 1");
            server.getCommands().performPrefixedCommand(nonOp, "player " + requester.getGameProfile().name() + " shadow");
            test.assertTrue(playerList.getPlayer(requester.getUUID()) instanceof EntityPlayerMPFake shadow && shadow.isAShadow,
                    "Shadow did not spawn at the ordinary bot limit: " + output.messages);
            respawn(test, (EntityPlayerMPFake) playerList.getPlayer(requester.getUUID()));
            test.assertTrue(((EntityPlayerMPFake) playerList.getPlayer(requester.getUUID())).isAShadow,
                    "The replacement bot lost its shadow status");
            playerList.getPlayer(requester.getUUID()).kill(test.getLevel());
            // The mock connection does not process Carpet's queued duplicate-login disconnect during the test.
            requester.connection.onDisconnect(new DisconnectionDetails(Component.literal("GameTest owner disconnected")));
        }).thenWaitUntil(() -> test.assertTrue(playerList.getPlayerByName(botName) == null,
                "The bot was not removed when its owner disconnected"))
                .thenSucceed();
    }

    private static void respawn(GameTestHelper test, EntityPlayerMPFake bot) {
        var playerList = bot.level().getServer().getPlayerList();
        if (FabricLoader.getInstance().isModLoaded("carpetbotrelog")) {
            // Newly placed players are immune to damage until the client signals that it has loaded.
            bot.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            bot.hurtServer(bot.level(), bot.damageSources().genericKill(), Float.MAX_VALUE);
        } else {
            // Exercise the same respawn path even without the optional mod.
            bot.setHealth(0);
            bot.connection.handleClientCommand(
                    new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        }
        var replacement = playerList.getPlayer(bot.getUUID());
        test.assertTrue(replacement instanceof EntityPlayerMPFake && replacement != bot && replacement.isAlive(),
                "Respawn did not replace " + bot.getGameProfile().name() + " with a living bot of the same UUID");
    }

    private static final class CapturedOutput implements CommandSource {
        final List<String> messages = new ArrayList<>();

        @Override public void sendSystemMessage(Component message) { messages.add(message.getString()); }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }
}
