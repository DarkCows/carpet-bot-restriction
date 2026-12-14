# CarpetBotRestriction

Allows non-operator players to control only the carpet bots that they spawn and limits the bots they can spawn.

Requires Minecraft Java Edition 26.4, Java 25 or newer, Fabric Loader, Fabric API, and Carpet 26.4 or newer for the same Minecraft version. Later Carpet releases are allowed by the mod metadata, but have not been verified; changes to Carpet's command or spawn hooks can still require a mod update.

To let non-operators spawn bots, run `/carpet commandPlayer true`, or `/carpet setDefault commandPlayer true` to make it permanent.

Includes LuckPerms support (optional)

## Managed bots

Run `/cbr bots` to list names you can spawn. It is available to non-operators. Pick a name and run `/player <name> spawn`; use the usual Carpet commands to control or remove it. Tab completion after `/player ` also offers available bot names, alongside online names for commands such as `shadow` and `kill`.

The first spawn claims a name and UUID for your use. After the bot is removed, you can spawn it again with the same inventory and saved state. Other players cannot claim that identity. The farm always offers new names as names are claimed, so there is no server-wide pool limit. The configured **per-player** limit on simultaneously spawned bots still applies.

Managed mode is enabled by default. The `cbrbot_` prefix and allocated UUIDs are reserved and cannot log in as real players. Keep `carpetbotrestriction_managed_bots.txt` with your world backups: it maps names and owners to saved UUIDs. Old account-named bots are not automatically migrated. Use `/cbr managedBots false` to restore ordinary Carpet names with the player-save guard, or `/cbr managedBots true` to turn the farm back on. The switch takes effect without a restart and does not kick active bots. A pending spawn must still qualify under the mode in effect when it is placed. The managed namespace remains reserved in either mode.

`/player <name> shadow` still works with Carpet's normal targeting rules and the `carpetbotrestriction.user.shadow` permission. Shadows do not use a managed name or consume a bot slot. If `removeOnDisconnect` is enabled, the owner's ordinary bots are still removed when they disconnect to shadow.

## Player save protection

Ordinary bot spawns are blocked for connected identities, UUIDs recorded on real joins, and existing player saves whose UUID is not known to belong to a bot. This applies to console and operators too. The separate `/player … shadow` command still intentionally takes over a live player's state and follows its own permission checks.

The mod keeps `config/carpetbotrestriction/real_player_uuids.txt` from earlier versions. It records new bot identities in `carpetbotrestriction_bot_uuids.txt` in the world directory. An old bot save without a matching record is blocked by default. If you are sure it belongs only to a bot, stop the server, back up the world, and add that UUID to the world's bot UUID file, one per line. A recorded real-player UUID is still blocked.

## Config:
Changing settings through `/cbr` requires `carpetbotrestriction.config` (defaults to ops level `3`). Listing with `/cbr bots` does not require this permission.
* `/cbr defaultMaxBots [<number>]`: set the maximum bot limit.
* `/cbr removeOnDisconnect [<true/false>]`: if true, when a player leaves the server their bots will be removed.
* `/cbr managedBots <true/false>`: switch between managed bot names and ordinary Carpet bot names for new spawns.
* `/cbr player [<player name>] maxBots set [<number>]`: set the maximum bot limit for a specific player.
* `/cbr player [<player name>] maxBots unset`: player will revert to using the defaultMaxBots limit.

Settings are stored in `config/carpetbotrestriction/config.toml`. The defaults are `defaultMaxBots=2` and `removeOnDisconnect=false`; per-player overrides use `<UUID>.maxBots`. Use `/cbr` while the server is running, or stop the server before editing the file by hand. A command only applies a change after the file is saved. If a recognized setting is invalid at startup, the mod reports the file and line without replacing your config.

## LuckPerms permissions:
### Regular permissions:
* `carpetbotrestriction.user.create_own`: allows user to create a new bot (default: `true`).
* `carpetbotrestriction.user.manipulate_own`: allows user to manipulate/remove the bots they create (default: `true`).
* `carpetbotrestriction.user.shadow`: allows user to shadow (default: `true`).
### Admin permissions:
* `carpetbotrestriction.admin.create_unlimited`: allows user to create unlimited bots (default: ops level `2`).
* `carpetbotrestriction.admin.manipulate_all`: allows user to manipulate all bots, not just their own (default: ops level `2`).
