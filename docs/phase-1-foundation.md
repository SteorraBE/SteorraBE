# v0.2.0 phase 1 — server foundation

## Run and update on Windows

Use a JDK 21 or newer. Extract the entire Windows ZIP into a dedicated folder. Keep `Steorra.jar`, `start.bat` and `SteorraLauncher.java` together. The installed JAR takes precedence. For a source checkout, run `mvnw.cmd package` at the repository root, then run `steorra\start.bat`. The launcher checks the Maven version and uses `target/steorra-version.txt` to select the completed local build. Without a project or installed JAR it accepts a single legacy versioned JAR. It refuses to guess between multiple candidates.

1. Back up the complete stopped server before an upgrade. Save the previous distribution separately.
2. For a staged update, use a trusted shaded JAR. Copy it beside the active JAR under the **active filename** plus `.next`, for example `Steorra.jar.next`. Finish copying before issuing `restart`. Keep the filename even if the version inside changes. Do not replace launcher files while a server is running.
3. On launch or restart, the launcher runs an isolated copy. The update must pass JAR checks and print the Steorra startup message within 180 seconds. Only then does the launcher promote it and retain the replaced JAR in `.steorra-launcher/previous.jar`. Exit 42 requests another launch. A normal stop ends the launcher.
4. If the staged update fails validation, exits early or times out, the launcher quarantines the unchanged candidate and retries the original JAR once. If no original exists, startup fails. A crash after the startup message does not trigger a downgrade. Confirm plugins and worlds are healthy after startup.
5. For a manual rollback, stop the server, set aside any pending `.next` and run `start.bat --rollback`. This consumes the retained backup after successful startup. Rollback restores the executable only. It cannot undo changes to worlds, configuration, players or plugins. Restore the matching data backup if an update changes their formats.

Keep the installation on a filesystem that supports atomic replacement. Avoid rebuilding the active target during an update. Ordinary Maven builds can replace the JAR on disk while the current server runs from its isolated copy. Only staged updates use the rollback path.

## Release controls

Pushes to main and pull requests build development artifacts only. Publish beta or stable versions manually in **Actions → Steorra Release → Run workflow**. See [versioning and releases](releases.md) for dry runs, compatibility and checksums.

## Local verification

Built tag v0.1.19 (5ade826) with its Network submodule at 10c46d80. All 32 Maven tests passed. Repeated the build in a disposable checkout with version 0.2.0-rc.1 to exercise packaging. That version was a local dry run only. Both builds passed all 32 tests. The version, tag calculation, server manifest, plugin starter, docs, launcher and archive names were checked locally. No GitHub publishing steps ran.

The Windows exercises used a separate directory with spaces in its name and UDP 38191. Network admission was allowlisted and NetherNet was disabled. A clean install started and stopped. A second installation loaded MultiWorld 1.0.0, a copy of its metadata and the copied world folders. Both world and test appeared across restart. The missing-JAR check failed as intended. A corrupt update and an update with a missing main class each fell back to the original executable. A working candidate installed and manual rollback restored the original bytes.

## World operation baseline

Run from the repository root with JDK 21 and Python 3.10 or newer. Supply a trusted plugin JAR. The runner starts a real server in a fresh temporary directory on UDP 38194 with an empty whitelist and NetherNet disabled. Choose another unused port with `--port`. The temporary directory is discarded after the process exits.

```powershell
python tools/benchmark-worlds.py steorra/target/steorra-0.1.19.jar steorra/plugins/multiworld-1.0.0.jar
```

Local baseline on Windows with JDK 21.0.13, 256 MiB initial heap, 1 GiB maximum, view distance 4 and MultiWorld 1.0.0. The runner creates 45 persistent flat worlds with seeds 100–144. Each round saves four modified chunks, enters the new world, returns to the default world, then repeats both trips. The first five rounds warm up the JVM. The table gives milliseconds per operation using the nearest-rank p95.

| Operation | Count | Median | p95 | Maximum |
| --- | ---: | ---: | ---: | ---: |
| Create and register a flat world | 40 | 2.273 | 3.127 | 3.339 |
| Save four dirty chunks | 40 | 6.443 | 9.131 | 12.517 |
| First transfer into a world | 40 | 0.563 | 0.903 | 1.009 |
| Repeat transfer into a world | 40 | 0.558 | 0.971 | 1.038 |
| Return to default world | 80 | 0.578 | 0.819 | 1.323 |

The harness executes actual MultiWorld commands on the server tick thread with one synthetic player and an in-process Bedrock transport. It verifies the command result and destination world. Times include command handling and draining queued transport callbacks. They exclude scheduling delay before the task, client rendering, network latency and chunk delivery. Block edits happen before the save timer starts. Creation does not include terrain pregeneration. These measurements do not establish multiplayer capacity or memory stability. Compare repeated runs on the same machine before making performance claims.
