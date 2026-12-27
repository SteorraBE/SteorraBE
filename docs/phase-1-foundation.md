# v0.2.0 phase 1 — server foundation

## Run and update on Windows

Use a JDK 21 or newer. The launcher uses the JDK source-file runner. Extract the Windows ZIP into a dedicated directory and keep `start.bat`, `SteorraLauncher.java` and the shaded server JAR together. For a source checkout run `mvnw.cmd package` at the repository root, then run `steorra\start.bat`. The batch file selects its matching server JAR from `target` first, then the launcher directory. With no exact match, it accepts a single versioned server JAR. Ambiguous alternatives, missing files and unshaded JARs fail with a diagnostic.

1. Back up the complete stopped server before an upgrade. Save the previous distribution separately.
2. For a staged update, use a trusted shaded JAR. Copy it beside the active JAR under the **active filename** plus `.next`, for example `target\steorra-0.1.19.jar.next`. Finish copying before issuing `restart`. Keep the filename even if the version inside changes. Do not replace launcher files while a server is running.
3. On launch or restart, the launcher runs an isolated copy. The update must pass JAR checks and print the Steorra startup message within 180 seconds. Only then does the launcher promote it and retain the replaced JAR in `.steorra-launcher/previous.jar`. Exit 42 requests another launch. A normal stop ends the launcher.
4. If the staged update fails validation, exits early or times out, the launcher quarantines the unchanged candidate and retries the original JAR once. If no original exists, startup fails. A crash after the startup message does not trigger a downgrade. Confirm plugins and worlds are healthy after startup.
5. For a manual rollback, stop the server, set aside any pending `.next` and run `start.bat --rollback`. This consumes the retained backup after successful startup. Rollback restores the executable only. It cannot undo changes to worlds, configuration, players or plugins. Restore the matching data backup if an update changes their formats.

Keep the installation on a filesystem that supports atomic replacement. Avoid rebuilding the active target during an update. Ordinary Maven builds can replace the JAR on disk while the current server runs from its isolated copy. Only staged updates use the rollback path.

## Release controls

The next qualifying main push from 0.1.19 targets 1.2.0. Later stable pushes resume patch increments starting with 1.2.1. A head commit containing `[skip release]` skips automatic releases. In GitHub Actions select **Steorra Release**, **Run workflow**, branch **main**. Enter a version without the v prefix. Leave **dry_run** selected to build the server, plugin API and Windows bundle without pushing a commit, tag, release or package. Review those artifacts before running again with dry run cleared.

Use 1.2.0 to preview the next automatic release. For subsequent prereleases, use increasing versions such as 1.3.0-alpha.1, 1.3.0-beta.1 and 1.3.0-rc.1. Once on a prerelease, ordinary pushes produce previews. Dispatch the next prerelease or the matching stable version explicitly. The workflow pushes the version commit and tag together. Publishing GitHub Releases and Packages happens separately after that push.

Run `python .github/release.py --version 0.2.0-alpha.1` locally to check a proposed version without editing files. The workflow's `--prepare` option modifies Maven, launcher and plugin references in its checkout.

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
