<p align="center"><img src="https://raw.githubusercontent.com/SteorraBE/branding/main/SBE-GitHub.png" alt="SteorraBE" width="180"></p>

# SteorraBE

Steorra is a Java 21 Bedrock server with a plugin API. The [Network repository](https://github.com/SteorraBE/Network) provides NetherNet, RakNet, Bedrock sessions and packet handling.

## Build from source

Install JDK 21 and Git. Clone SteorraBE with its networking sources.

```sh
git clone --recurse-submodules https://github.com/SteorraBE/SteorraBE.git
cd SteorraBE
```

If you already cloned the repository, initialize the network submodule before building.

```sh
git submodule update --init --recursive
```

Run `mvnw.cmd package` on Windows or `sh mvnw package` on Linux and macOS. The server JAR is built in `steorra/target`. On Windows, launch it with [start.bat](steorra/start.bat) and keep [SteorraLauncher.java](steorra/SteorraLauncher.java) beside it. For a packaged installation, extract the entire Windows ZIP.

Each push to main produces a development build. Beta and stable releases require a manual run. Use `/version` to check the installed build, Bedrock protocol, plugin API and Network revision.

## Generate an Overworld

In the `world` section of `steorra.yml`, set `name` to an unused world name, set `generator` to `overworld` and choose a numeric `seed`. Restart the server. The default preset is still `flat`.

New Overworlds generate 43 surface and ocean biomes. Temperature, rainfall, elevation and distance from the coast influence where you find cherry groves, bamboo jungles, badlands, mushroom islands and frozen rivers. Look for ponds with lily pads, fallen logs, boulders, flower patches and snow on the treetops. Below ground, winding passages, caverns and ravines connect to local aquifers, lush caves and dripstone caves. The terrain generator uses 3D density noise in highlands to shape cliffs, overhangs and natural arches. Villages, desert temples, shipwrecks, mineshafts, strongholds and ancient cities each have a loot chest. These are original, simplified layouts. Structure generation does not spawn residents or activate End portal frames. This is Steorra's own generator. The same seed produces different terrain in vanilla Bedrock. Existing worlds keep their saved terrain version so newly explored chunks match the surrounding map.

## Import a Java or Bedrock world

Use the [World Converter](https://api-docs-xi.vercel.app/converter/) to convert Overworld terrain to SteorraBE directly in your browser. Choose a Java world ZIP or Anvil regions (`.mca`), a Bedrock world (`.mcworld` or a ZIP containing `db/`), or a WorldPainter project (`.world`, beta). WorldPainter imports use simplified terrain and skip custom layers.

The converter skips players, mobs, inventories and block entity data. Choose replacements for unmapped blocks before downloading. Review `conversion-report.txt` for blocks replaced with air and properties that changed. Back up your server before following the installation steps on the converter page.

## Packet events

Plugins can observe packet metadata for initialized players on both RakNet and NetherNet. Register listeners through your plugin context. For example, this counts outgoing compressed or uncompressed batch bytes before transport encryption.

```java
var outboundBytes = new java.util.concurrent.atomic.LongAdder();
context.listen(com.jaiden.steorra.api.event.DataPacketSendEvent.class,
        event -> outboundBytes.add(event.batchBytes()));
```

Both events expose `playerId()`, `packetId()` and `cancellable()`. The receive event (`DataPacketReceiveEvent`) runs after decoding and before gameplay handling. Its `payloadBytes()` excludes the packet header. Send events include cached chunk and recipe batches. The byte counts measure different stages and exclude transport overhead and retries.

Only text, emote and level sound packets allow cancellation. Listeners run on the session event loop, so keep them brief and avoid blocking I/O. A packet sent synchronously from a send listener on the same session bypasses that hook to avoid recursion. Login traffic and raw packet contents are excluded.

## Networking changes

The [network package](steorra/src/main/java/com/jaiden/steorra/core/network) is a Git submodule. Steorra builds it together with the server. Bedrock palettes and item data live in the [server resources](steorra/src/main/resources/bedrock).

Create a branch in the submodule before editing a detached checkout. Commit and publish the Network revision first. Then stage the network package path in Steorra and commit the updated revision. After pulling Steorra changes, run `git submodule update --init --recursive` to use the pinned sources.

## Related repositories

- [Example plugin](https://github.com/SteorraBE/example-plugin) with a command, form and persistent player preferences
- [Branding](https://github.com/SteorraBE/branding) with the SBE logo and wordmarks

## Documentation

- [API documentation](https://api-docs-xi.vercel.app/) and [timings viewer](https://api-docs-xi.vercel.app/timings/) · [Website source](https://github.com/SteorraBE/api-docs)

## License

[Apache License 2.0](LICENSE)
