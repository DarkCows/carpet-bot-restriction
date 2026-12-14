# CarpetBotRestriction

Limits how many Carpet bots each player can spawn and lets players control only their own bots by default.

## For players

1. Run `/cbr bots` to see which bot names you can spawn.
2. Run `/player <name> spawn`. You can also tab-complete available names.
3. Use the usual Carpet commands to control the bot, or `/player <name> kill` to remove it.

Spawning the same managed bot again restores its inventory and saved state. `/player <name> shadow` does not count toward your bot limit.

## For server managers

**Requirements:** Minecraft Java Edition 26.4, Java 25+, Fabric Loader, Fabric API, and Carpet 26.4 for Minecraft 26.4. LuckPerms is optional.

To enable `/player` for non-operators, run `/carpet commandPlayer true`, or use `/carpet setDefault commandPlayer true` to keep it enabled after restart.

### Carpet Bot Relog

[Carpet Bot Relog](https://modrinth.com/mod/carpet-bot-relog) is optional. When it respawns a bot after death, the bot keeps its owner and still counts toward that owner's limit. Shadows stay shadows and do not take a slot. Use `/player <name> kill` to remove a bot instead of respawning it. `removeOnDisconnect` still removes a player's bots when they leave.

### Settings

Settings are saved in `config/carpetbotrestriction/config.toml`. These commands require `carpetbotrestriction.config` (op level 3 by default).

| Command | Effect |
| --- | --- |
| `/cbr defaultMaxBots <number>` | Set the default per-player limit (default: 2). |
| `/cbr removeOnDisconnect <true\|false>` | Remove a player's bots when they disconnect (default: false). |
| `/cbr player <player> maxBots set <number>` | Set a limit for one player. |
| `/cbr player <player> maxBots unset` | Restore the default for that player. |

### Permissions

| Permission | Allows | Default |
| --- | --- | --- |
| `carpetbotrestriction.user.create_own` | Spawn bots | Everyone |
| `carpetbotrestriction.user.spawn_unmanaged` | Also spawn ordinary Carpet names | Console; off for players |
| `carpetbotrestriction.user.manipulate_own` | Control and remove your own bots | Everyone |
| `carpetbotrestriction.user.shadow` | Use Carpet's shadow command | Everyone |
| `carpetbotrestriction.admin.create_unlimited` | Spawn without a bot limit | Op level 2 |
| `carpetbotrestriction.admin.manipulate_all` | Control and remove anyone's bots | Op level 2 |

To allow ordinary Carpet names for a player with LuckPerms:

```text
/lp user <player> permission set carpetbotrestriction.user.spawn_unmanaged true
```

Ordinary bots count toward the same limit. They cannot use real-player identities or unverified player saves. Keep `carpetbotrestriction_managed_bots.txt` and `carpetbotrestriction_bot_uuids.txt` with your world backups.
