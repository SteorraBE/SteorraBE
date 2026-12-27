# Phase 3 travel and recovery

## Travel

Use `PluginServer.transferPlayer(player, target)` and wait for the returned future before confirming travel or charging a player. The built-in world command, plugin transfers and portal travel share the same destination reservation and landing checks. A pending transfer keeps the destination loaded.

The cancellable `PlayerWorldChangeEvent` runs before preparation. The server prepares the destination chunk and its eight neighbours on terrain workers while the player stays in the source world. For regular transfers it searches vertically at the spawn coordinates. Void worlds need a safe platform. Portal resolution checks the original portal again before departure.

A same-dimension move completes after checking the landing. Cross-dimension moves also require a client acknowledgement. The ten-second deadline covers preparation and acknowledgement. Failed preparation, cancellation and unsafe landings return false. An expired handshake sends the source dimension and refreshes the source view. Further cross-dimension requests wait for the client's return acknowledgement by returning false until it arrives. Disconnecting before commit saves the source world.

## Player files and rollback

Version 13 stores timed effect durations, including the normal effect hidden by a stronger one. Timers pause offline. Death clears effects. Inventory, armour, Ender storage and world identity retain their existing representation. Terrain files need no conversion.

1. Stop the old server and archive the entire installation, including the launcher, JARs, configuration, worlds, playerdata, data and plugins. Verify the archive before changing anything.
2. Extract the new build separately. Copy the saved directories and configuration from the stopped server. Keep one copy of each plugin. MultiWorld 1.1.0 needs API 1.2.
3. Start the new build. It reads earlier player records and writes version 13 on save. The optional migrate-players setting rewrites older records at startup. Original format 12 files are backed up under `playerdata/before-timed-effects/`.
4. To roll back, stop the new build and extract the complete old archive into an empty directory. Start its original launcher. Earlier builds cannot read format 13. Restoring an old snapshot discards later progress.

Built-in backup ZIPs include steorra.yml, worlds, playerdata, data and plugins. Supply the matching server and launcher separately. For a consistent upgrade snapshot, stop the server first. Online archives read files over time while gameplay can continue.

## Repeatable check

Run from the repository root with JDK 21 and Python installed.

```text
python tools/check-travel.py dist/steorra-0.2.0-alpha.3.jar ../MultiWorld/target/multiworld-1.1.0.jar --port 38251
```

The runner creates a temporary whitelisted server with NetherNet disabled. It uses an in-process Bedrock transport and simulated acknowledgements. It checks cancellation, unsafe terrain, generation failure, same-dimension travel, Nether travel, timeout, disconnect, reconnect and death. Checks cover position, world identity, health, inventory counts, armour, potion timers, plugin metadata and chests in both the default and plugin worlds.

It exercises explicit save, autosave, shutdown, restart and backup restore. The restore injects a valid temporary player file and a truncated one under a crash marker. Recovery must choose the valid file. A separate local rollback drill upgraded an API 1.2 alpha.2 installation and reopened the original full snapshot with the older build.

Before public release, check terrain display, actor removal and dimension rollback with physical Bedrock clients. The simulated transport does not render actors or send actual terrain packets.
