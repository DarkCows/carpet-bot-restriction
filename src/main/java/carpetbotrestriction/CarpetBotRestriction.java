package carpetbotrestriction;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class CarpetBotRestriction implements ModInitializer {
	public static final String MOD_ID = "carpetbotrestriction";
	private static CBRConfig config;
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	@Override
	public void onInitialize() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("carpetbotrestriction/config.toml");
		try {
			config = CBRConfig.load(path);
		} catch (IOException e) {
			throw new IllegalStateException("Cannot load Carpet Bot Restriction config at " + path + ": " + e.getMessage(), e);
		}
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
			dispatcher.register(literal("cbr")
				.then(literal("bots").executes(context -> listBots(context.getSource())))
				.then(configCommand("defaultMaxBots")
					.then(argument("defaultMaxBots", IntegerArgument.integer(0))
						.executes(context -> {
							int value = IntegerArgument.getInteger(context, "defaultMaxBots");
							return saveConfig(context.getSource(), () -> config.setDefaultMaxBots(value),
									"Set defaultMaxBots to " + value);
						})))
				.then(configCommand("removeOnDisconnect")
					.then(argument("removeOnDisconnect", BooleanArgument.bool())
						.executes(context -> {
							boolean value = BooleanArgument.getBool(context, "removeOnDisconnect");
							return saveConfig(context.getSource(), () -> config.setRemoveOnDisconnect(value),
									"Set removeOnDisconnect to " + value);
						})))
				.then(configCommand("managedBots")
					.then(argument("managedBots", BooleanArgument.bool())
						.executes(context -> {
							boolean value = BooleanArgument.getBool(context, "managedBots");
							return saveConfig(context.getSource(), () -> config.setManagedBots(value),
									"Set managedBots to " + value + " for new spawns.");
						})))
				.then(configCommand("player")
					.then(argument("player", EntityArgument.player())
						.then(literal("maxBots")
							.then(literal("set")
								.then(argument("maxBots", IntegerArgument.integer(0))
								.executes(context -> {
									ServerPlayer player = EntityArgument.getPlayer(context, "player");
									int value = IntegerArgument.getInteger(context, "maxBots");
									return saveConfig(context.getSource(), () -> config.setMaxBots(player.getUUID(), value),
											"Set player %s's maxBots to %d".formatted(player.getGameProfile().name(), value));
								})))
							.then(literal("unset")
							.executes(context -> {
								ServerPlayer player = EntityArgument.getPlayer(context, "player");
								return saveConfig(context.getSource(), () -> config.unsetMaxBots(player.getUUID()),
										"Unset %s's maxBots to default value".formatted(player.getGameProfile().name()));
							}))))));});

	}

	private static LiteralArgumentBuilder<CommandSourceStack> configCommand(String name) {
		return literal(name).requires(PermissionPredicates.custom(context -> {
			CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
			if (source != null) {
				return Permissions.check(source, "carpetbotrestriction.config", PermissionLevel.ADMINS);
			}
			if (context.get(PermissionContext.ENTITY) instanceof ServerPlayer player) {
				return Permissions.check(player, "carpetbotrestriction.config", PermissionLevel.ADMINS);
			}
			return context.permissionLevel().isEqualOrHigherThan(PermissionLevel.ADMINS);
		}, false));
	}

	private static int listBots(CommandSourceStack source) {
		if (!config.managedBots()) {
			error(source, "Managed bots are disabled on this server.");
			return 0;
		}
		BotRoster roster = BotRoster.get(source.getServer());
		String denial = roster.spawnDenial(source);
		if (denial != null) {
			error(source, denial);
			return 0;
		}
		ServerPlayer player = source.getPlayer();
		var names = roster.available(source.getServer(), player == null ? null : player.getUUID());
		if (names.isEmpty()) {
			error(source, "The managed bot registry is unavailable.");
			return 0;
		}
		say(source, "Available bots: " + String.join(", ", names) + ". Use /player <name> spawn.");
		return names.size();
	}

	public static CBRConfig config() {
		return config;
	}

	private static int saveConfig(CommandSourceStack source, ConfigEdit edit, String message) {
		try {
			edit.save();
		} catch (IOException e) {
			LOGGER.error("Could not save Carpet Bot Restriction config", e);
			error(source, "Could not save the config. No settings were changed; see the server log.");
			return 0;
		}
		say(source, message);
		return 1;
	}

	@FunctionalInterface
	private interface ConfigEdit {
		void save() throws IOException;
	}

	public static void say(CommandSourceStack source, String message) {
		source.sendSuccess(() -> Component.literal("[Carpet Bot Restriction] ").withColor(0xF07F1D).append(message), false);
	}

	public static void error(CommandSourceStack source, String message) {
		source.sendFailure(Component.literal("[Carpet Bot Restriction] " + message));
	}
}