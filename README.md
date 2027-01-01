<p align="center"><img src="https://raw.githubusercontent.com/SteorraBE/branding/main/SBE-GitHub.png" alt="SteorraBE" width="180"></p>

# SteorraBE

Steorra is a Java 21 Bedrock server with a plugin API. The [Network repository](https://github.com/SteorraBE/Network) provides NetherNet, RakNet, Bedrock sessions and packet handling.

## First launch

New servers start in survival mode with PvP disabled and the whitelist enabled. Add yourself from the console using `whitelist add xuid:123456789` with your account number or `whitelist add "Your Name"`. The startup banner shows the effective access settings. Existing servers keep their configuration. Check `network.whitelist-enabled`, `world.game-mode` and `world.pvp` in `steorra.yml` and the saved whitelist settings before opening the server to other players.

Plugins run inside the server JVM with the same file and network access as the server. Only install JARs from trusted sources. Run Steorra under a dedicated, restricted OS account and keep unrelated files and credentials out of its reach.

## Build from source

Install JDK 21 and Git. Install the pinned Network Maven artifacts once per revision.
This example uses adjacent clones for convenience. After installation, the server
build only needs the local Maven repository. Use Git Bash or a POSIX shell.

```sh
git clone https://github.com/SteorraBE/Network.git Network
git clone -b rewrite/v2 https://github.com/SteorraBE/SteorraBE.git SteorraBE
cd SteorraBE
git -C ../Network checkout --detach "$(cat .github/network.sha)"
sh mvnw -f ../Network/pom.xml clean install
```

Run `mvnw.cmd package` on Windows or `sh mvnw package` on Linux and macOS. The server JAR is built in `steorra/target`. On Windows, launch it with [start.bat](steorra/start.bat) and keep [SteorraLauncher.java](steorra/SteorraLauncher.java) beside it. For a packaged installation, extract the entire Windows ZIP.

Each push to main produces a development build. Beta and stable releases require a manual run. Use `/version` to check the installed build, Bedrock protocol, plugin API and Network revision.

## Player commands

Operators and console can use these commands. Grant `steorra.command.tp` or `steorra.command.clear` to delegate access. Aliases use the same permissions. Quote player names that contain spaces. Supported selectors are `@s` (self), `@p` (nearest), `@r` (random) and `@a` (all online players). Selector filters and non-player entities are unsupported.

| Example | Effect |
| --- | --- |
| `/tp Alex` | Teleport yourself to Alex, including across worlds |
| `/teleport "My Friend" Alex` | Move one player to another |
| `/tp @s ~ ~5 ~ true` | Move five blocks up if the destination is unobstructed |
| `/tp ^ ^ ^3` | Move three blocks forward in your look direction |
| `/tp Alex 10 80 -20 90 0` | Set position, yaw and pitch |
| `/tp 10 80 -20 facing Alex` | Teleport and look toward Alex |
| `/clear` | Remove everything in your inventory, including armor, cursor and crafting slots |
| `/clear Alex stone -1 0` | Count stone without removing it |
| `/clear @a minecraft:stone -1 10` | Remove up to ten stone per player |

Use `/clear [player] [item] [data] [maxCount]`. The alias `/ckear` has the same effect. Both numbers default to -1 for all variants and unlimited removal. Console must specify a target. Relative positions use the sender as origin, or each affected player for console. Integer X and Z coordinates center on the block. A trailing `true` checks for obstructions, without requiring solid ground.

### Register a plugin command

Use the following inside a plugin with a `PluginContext context`, importing `com.jaiden.steorra.api.command.*` and `java.util.List`.

```java
context.command(CommandNode.of("points", "Show a points amount", "example.points",
        List.of(new CommandOverload(CommandParameter.optional("amount", CommandParameter.Type.INTEGER))),
        ctx -> ctx.getSender().sendMessage("Points " + ctx.integer("amount", 1)), "pts"));
```

Declare overloads in matching order. Required parameters precede optional ones. Supported types are INTEGER, FLOAT, PLAYER, STRING, POSITION and trailing TEXT. Use `ctx.argument(name)` for strings, `ctx.position(name, origin, yaw, pitch)` for coordinates, and `CommandTargets.online(ctx.getSender()).select(ctx.argument("player"))` for players. Registering with the plugin context refreshes client command listings and unregisters the command when the plugin closes.

## Generate an Overworld

In the `world` section of `steorra.yml`, set `name` to an unused world name, set `generator` to `overworld` and choose a numeric `seed`. Restart the server. The default preset is still `flat`.

New Overworlds generate 43 surface and ocean biomes. Temperature, rainfall, elevation and distance from the coast influence where you find cherry groves, bamboo jungles, badlands, mushroom islands and frozen rivers. Look for ponds with lily pads, fallen logs, boulders, flower patches and snow on the treetops. Below ground, winding passages, caverns and ravines connect to local aquifers, lush caves and dripstone caves. The terrain generator uses 3D density noise in highlands to shape cliffs, overhangs and natural arches. Villages, desert temples, shipwrecks, mineshafts, strongholds and ancient cities each have a loot chest. These are original, simplified layouts. Structures generate without residents. Stronghold portal frames start empty. This is Steorra's own generator. The same seed produces different terrain in vanilla Bedrock. Existing worlds keep their saved terrain version so newly explored chunks match the surrounding map.

## Nether and End travel

Set both `nether: true` and `end: true` under the existing `world` section of `steorra.yml` and restart. Use `/world` to check the names. For a primary world named `world`, use `/world world_nether`, `/world world_end` or `/world world`.

Use flint and steel inside a vertical obsidian frame with an opening 2–21 blocks wide and 3–21 blocks tall. For the End, stand in the center and place three frames on each side of a 3×3 opening, leaving the corners empty. Insert one Eye of Ender in each of the 12 inward-facing frames. The horizontal 5×5 obsidian rim also accepts flint and steel. Server protection plugins can restrict portal activation and travel.

## Import a Java or Bedrock world

Use the [World Converter](https://api-docs-xi.vercel.app/converter/) to convert Overworld terrain to SteorraBE directly in your browser. Choose a Java world ZIP or Anvil regions (`.mca`), a Bedrock world (`.mcworld` or a ZIP containing `db/`), or a WorldPainter project (`.world`, beta). WorldPainter imports use simplified terrain and skip custom layers.

The converter skips players, mobs, inventories and block entity data. Choose replacements for unmapped blocks before downloading. Review `conversion-report.txt` for blocks replaced with air and properties that changed. Back up your server before following the installation steps on the converter page.

## Networking changes

SteorraBE depends on `com.jaiden.steorra:steorra-network` and its test fixtures.
CI installs the revision in [.github/network.sha](.github/network.sha). After editing
Network, reinstall it and update the pin once that revision is available. The
`network.version` property in [steorra/pom.xml](steorra/pom.xml) selects the artifact.
For Windows use `mvnw.cmd -f ../Network/pom.xml clean install`.

The default build includes RakNet and has no Cloudburst or native WebRTC dependency.
For NetherNet, install the separate provider with
`sh mvnw -f ../Network/nethernet/pom.xml clean install`, build the server with
`sh mvnw -Pnethernet clean package` and set `nethernet.enabled` to `true` in
`steorra.yml`. This profile includes Cloudburst. Existing configurations that
request NetherNet without a provider log a warning and continue with RakNet.

The server owns the gameplay session, commands, access rules, player/world adapters,
palette loading and pack construction. Wire codecs and transport changes belong in
[Network](https://github.com/SteorraBE/Network). Protocol data remains under
[server resources](steorra/src/main/resources/bedrock).

## Related repositories

- [Example plugin](https://github.com/SteorraBE/example-plugin) with a command, form and persistent player preferences
- [Branding](https://github.com/SteorraBE/branding) with the SBE logo and wordmarks

## Documentation

- [API documentation](https://api-docs-xi.vercel.app/) and [timings viewer](https://api-docs-xi.vercel.app/timings/) · [Website source](https://github.com/SteorraBE/api-docs)

## License

[Apache License 2.0](LICENSE)
