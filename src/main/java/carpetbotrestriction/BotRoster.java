package carpetbotrestriction;

import carpet.patches.EntityPlayerMPFake;
import com.mojang.authlib.GameProfile;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class BotRoster {
    public interface Access {
        BotRoster cbr$bots();
    }

    public static final ScopedValue<CommandSourceStack> SPAWN_SOURCE = ScopedValue.newInstance();
    public static final ScopedValue<GameProfile> MANAGED_PROFILE = ScopedValue.newInstance();
    private final Map<UUID, UUID> owners = new HashMap<>();
    private PlayerIdentities identities;
    private BotFarm farm;
    private boolean storageFailed;

    public static BotRoster get(MinecraftServer server) {
        return ((Access) server.getPlayerList()).cbr$bots();
    }

    public static CommandSourceStack spawnSource() {
        return SPAWN_SOURCE.isBound() ? SPAWN_SOURCE.get() : null;
    }

    public static GameProfile managedProfile() {
        return MANAGED_PROFILE.isBound() ? MANAGED_PROFILE.get() : null;
    }

    public List<String> available(MinecraftServer server, UUID owner) {
        if (storageFailed) return List.of();
        try {
            return farm(server).available(owner, name -> isInUse(server, name));
        } catch (IOException e) {
            storageError(e);
            return List.of();
        }
    }

    public static boolean isManagedName(String name) {
        return BotFarm.reservedName(name);
    }

    public static String ordinarySpawnDenial(CommandSourceStack source) {
        if (source != null && Permissions.check(source, "carpetbotrestriction.user.spawn_unmanaged", source.getPlayer() == null)) {
            return null;
        }
        return "You are not allowed to spawn non-managed bots. Use /cbr bots to see available managed names.";
    }

    public String managedSpawnDenial(CommandSourceStack source, String name) {
        MinecraftServer server = source.getServer();
        try {
            return farm(server).canClaim(name, ownerOf(source), candidate -> isInUse(server, candidate))
                    ? null : "That bot is not available to you. Use /cbr bots to see available names.";
        } catch (IOException e) {
            storageError(e);
            return "The managed bot registry is unavailable.";
        }
    }

    public GameProfile claim(MinecraftServer server, String name) {
        CommandSourceStack source = spawnSource();
        // Only /player spawn can claim an identity; a direct Carpet call has no authenticated owner.
        if (source == null || source.getServer() != server) throw new SpawnDenied("Use /player <bot> spawn to claim a managed bot.");
        try {
            GameProfile profile = farm(server).claim(name, ownerOf(source), candidate -> isInUse(server, candidate));
            if (profile == null) throw new SpawnDenied("That bot is no longer available. Try /cbr bots.");
            NameAndId entry = new NameAndId(profile);
            if (server.getPlayerList().getBans().isBanned(entry)
                    || (server.getPlayerList().isUsingWhitelist() && server.getPlayerList().isWhiteListed(entry)
                    && !source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS)))) {
                throw new SpawnDenied("Server access rules prevent this bot from spawning.");
            }
            return profile;
        } catch (IOException e) {
            storageError(e);
            throw new SpawnDenied("The managed bot registry could not be read or saved.");
        }
    }

    public boolean reservedLogin(MinecraftServer server, NameAndId identity) {
        if (BotFarm.reservedName(identity.name())) return true;
        try {
            return farm(server).find(identity.id()) != null;
        } catch (IOException e) {
            storageError(e);
            return true; // Cannot tell whether this UUID belongs to a bot.
        }
    }

    private BotFarm farm(MinecraftServer server) throws IOException {
        if (farm == null) farm = new BotFarm(server.getWorldPath(LevelResource.ROOT).resolve("carpetbotrestriction_managed_bots.txt"));
        return farm;
    }

    private static boolean isInUse(MinecraftServer server, String name) {
        return server.getPlayerList().getPlayerByName(name) != null || EntityPlayerMPFake.isSpawningPlayer(name);
    }

    private static UUID ownerOf(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player == null ? null : player.getUUID();
    }

    public void beforePlacement(MinecraftServer server, ServerPlayer player) {
        if (!(player instanceof EntityPlayerMPFake fake) || fake.isAShadow) return;
        UUID id = player.getUUID();
        if (server.getPlayerList().getPlayer(id) != null || server.getPlayerList().getPlayerByName(player.getGameProfile().name()) != null) {
            throw new SpawnDenied("A player with that identity is already connected.");
        }

        CommandSourceStack source = spawnSource();
        if (source != null && source.getPlayer() != null) {
            ServerPlayer requester = source.getPlayer();
            if (CarpetBotRestriction.config().removeOnDisconnect()
                    && server.getPlayerList().getPlayer(requester.getUUID()) != requester) {
                throw new SpawnDenied("The bot's owner disconnected before it could spawn.");
            }
            String denial = spawnDenial(source);
            if (denial != null) throw new SpawnDenied(denial);
        }

        try {
            BotFarm.Bot managed = farm(server).find(id);
            if (isManagedName(player.getGameProfile().name())) {
                if (managed == null || !managed.profile().name().equals(player.getGameProfile().name())
                        || source == null || !Objects.equals(managed.owner(), ownerOf(source))) {
                    throw new SpawnDenied("This bot does not match a managed identity owned by the requester.");
                }
            } else {
                if (managed != null) throw new SpawnDenied("Managed bot identities are reserved.");
                String denial = ordinarySpawnDenial(source);
                if (denial != null) throw new SpawnDenied(denial);
            }
            if (!identities(server).reserveBot(id, server.getWorldPath(LevelResource.PLAYER_DATA_DIR),
                    server.getWorldPath(LevelResource.ROOT).resolve("playerdata"))) {
                throw new SpawnDenied("That identity belongs to a real player or has an unverified player save.");
            }
        } catch (IOException e) {
            storageError(e);
            throw new SpawnDenied("Bot spawning is disabled because player identity history could not be read or saved.");
        }
    }

    public void afterPlacement(MinecraftServer server, ServerPlayer player) {
        if (player instanceof EntityPlayerMPFake fake) {
            CommandSourceStack source = spawnSource();
            if (!fake.isAShadow && source != null && source.getPlayer() != null) {
                owners.put(player.getUUID(), source.getPlayer().getUUID());
            }
        } else {
            try {
                identities(server).recordRealJoin(player.getUUID());
            } catch (IOException e) {
                storageError(e);
            }
        }
    }

    public void afterRemoval(MinecraftServer server, ServerPlayer player) {
        if (player instanceof EntityPlayerMPFake) {
            owners.remove(player.getUUID());
            return;
        }
        if (!CarpetBotRestriction.config().removeOnDisconnect()) return;
        // Snapshot before killing: removal callbacks can also mutate ownership.
        for (UUID id : owners.keySet().stream().filter(bot -> isOwner(bot, player.getUUID())).toList()) {
            if (server.getPlayerList().getPlayer(id) instanceof EntityPlayerMPFake bot) {
                bot.kill(bot.level());
            }
        }
    }

    public boolean isOwner(UUID bot, UUID player) {
        return player.equals(owners.get(bot));
    }

    public String spawnDenial(CommandSourceStack source) {
        if (source.getPlayer() == null) return null;
        if (!Permissions.check(source, "carpetbotrestriction.admin.create_unlimited", PermissionLevel.GAMEMASTERS)
                && !Permissions.check(source, "carpetbotrestriction.user.create_own", true)) {
            return "You are not allowed to create a bot.";
        }
        return limitDenial(source);
    }

    public String limitDenial(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null || Permissions.check(source, "carpetbotrestriction.admin.create_unlimited", PermissionLevel.GAMEMASTERS)) {
            return null;
        }
        UUID id = player.getUUID();
        int limit = CarpetBotRestriction.config().maxBots(id);
        long count = owners.values().stream().filter(id::equals).count();
        return count >= limit ? "You cannot have more than " + limit + " bots." : null;
    }

    private PlayerIdentities identities(MinecraftServer server) throws IOException {
        if (storageFailed) throw new IOException("Player identity storage already failed on this server.");
        if (identities == null) {
            identities = new PlayerIdentities(
                    FabricLoader.getInstance().getConfigDir().resolve("carpetbotrestriction/real_player_uuids.txt"),
                    server.getWorldPath(LevelResource.ROOT).resolve("carpetbotrestriction_bot_uuids.txt"));
        }
        return identities;
    }

    private void storageError(IOException e) {
        if (!storageFailed) CarpetBotRestriction.LOGGER.error("Player identity storage failed; disabling ordinary bot spawning", e);
        storageFailed = true;
    }

    public static final class SpawnDenied extends RuntimeException {
        public SpawnDenied(String message) {
            super(message);
        }
    }
}
