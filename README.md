<p align="center"><img src="https://raw.githubusercontent.com/SteorraBE/branding/main/SBE-GitHub.png" alt="SteorraBE" width="180"></p>

# SteorraBE

Steorra is a Java 21 Bedrock server with a standalone [extension API](EXTENSIONS.md). The [Network repository](https://github.com/SteorraBE/Network) provides NetherNet, RakNet, Bedrock sessions and packet handling.

[2.0.0 release goals and acceptance criteria](docs/RELEASE-2.0.0.md)

## First launch

New servers start in survival mode with PvP disabled and the whitelist enabled. Add yourself from the console using `whitelist add xuid:123456789` with your account number or `whitelist add "Your Name"`. The startup banner shows the effective access settings. Existing servers keep their configuration. Check `network.whitelist-enabled`, `world.game-mode` and `world.pvp` in `steorra.yml` and the saved whitelist settings before opening the server to other players.

Extensions run inside the server JVM with the same file and network access as the server. Only install JARs from trusted sources. Run Steorra under a dedicated, restricted OS account and keep unrelated files and credentials out of its reach.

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

Each push to main produces a development build. Beta and stable releases require a manual run. Use `/version` to check the installed build, Bedrock protocol, extension API and Network revision.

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

## Extensions

Use the [extension starter](extension-starter) with Java 21 and the
[2.0 migration guide](EXTENSIONS.md). The server loads trusted extension JARs from
`plugins/`. Keep the old data folders. Rebuild 1.x extensions against the new API before use.

## Generate an Overworld

In the `world` section of `steorra.yml`, set `name` to an unused world name, set `generator` to `overworld` and choose a numeric `seed`. Restart the server. The default preset is still `flat`.

New Overworlds use `steorra-terrain-16`. Existing worlds retain their saved generator when you explore new chunks. Steorra uses its own terrain algorithms. Expect different terrain at the same seed and coordinates in vanilla Bedrock.

Profile 16 uses separate fields for river channels and mountain ridges. Continental shelves descend into deep ocean basins. Inland, river valleys cross rolling plains and cut gorges through uplands. Intersecting ridges form spurs and saddles. Steep faces expose rock, with sandstone in deserts. These changes affect the shape of the land and spawn locations even when you reuse a seed.

The generator selects among 43 surface and ocean biomes. Erosion, climate and distance from the coast shape mountain ridges, river valleys, wetlands and dunes. Badlands expose colored terracotta bands, and frozen oceans can contain icebergs. The highlands also have cliffs, overhangs and arches.

Forests vary in density and tree shape. Look for giant spruce and pine in mega taiga, tall jungle trees above shrubs, spreading acacias in savannas, branching cherry trees, and mangroves with arching roots and hanging propagules. Some roofed forests contain pale oak stands with hanging moss. Forests can also contain flowering azaleas. Profile 15 keeps the hills, rivers and biome map from profile 14 and updates natural tree generation. Old worlds keep their existing tree layouts.

Underground, caves and ravines connect to local aquifers, lush caves and dripstone caves. Stone gradually gives way to deepslate above Y 0. Ore veins can cross chunk boundaries. Elevation affects ore distribution, with extra gold in badlands and emeralds in mountain biomes.

Villages, desert temples, shipwrecks, mineshafts, strongholds and ancient cities have simplified layouts with a loot chest. Structures generate without residents. Stronghold portal frames start empty.

### Compare a saved area

Run [TerrainCompare](tools/TerrainCompare.java) with Java 21 from the repository root. Use a copy of a saved Steorra world or a converted reference world containing `regions/` or `chunks/`. The arguments are the world directory, numeric seed, minimum chunk X and Z, width and depth in chunks. This example checks four chunks around the origin at sea level 63.

```powershell
$version = (Get-Content steorra/target/steorra-version.txt).Trim()
java -cp "steorra/target/steorra-$version.jar" tools/TerrainCompare.java ./reference 42 -1 -1 2 2
```

The tool generates profile 16 in memory and reports per-chunk differences as CSV. It compares all block layers and biome IDs and measures the height of the highest non-air block, including water and foliage. Missing chunks or differences cause a nonzero exit. Conversion can change block states or discard biome information. Check what the importer preserved before interpreting the results as evidence of vanilla parity.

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

- [Working extension example](extension-starter/src/main/java/com/example/Welcome.java)
- [Branding](https://github.com/SteorraBE/branding) with the SBE logo and wordmarks

## Documentation

- [Extension API and migration](EXTENSIONS.md) and [timings viewer](https://api-docs-xi.vercel.app/timings/) · [Website source](https://github.com/SteorraBE/api-docs)

## License

[Apache License 2.0](LICENSE)
