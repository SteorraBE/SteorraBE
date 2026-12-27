# Phase 7 administration

Run [start.bat](../steorra/start.bat) with Java 21 or newer after Maven finishes packaging. The launcher prefers `target/steorra-0.1.17.jar` and installs a staged update with the same filename plus `.next` before launch. It starts each JVM from a separate copy so rebuilding the target JAR cannot disrupt class loading. The working directory, worlds, plugins and configuration stay in place.

Use `stop` for a clean shutdown or `restart` to pick up the next build. The launcher removes its copy when Java exits. If Windows forcibly terminates the launcher, a `.steorra-run-*` folder may remain. Only remove it after confirming its Java process has stopped. If you run Java directly, use a separate copy of the packaged JAR or stop the server before rebuilding.

## Settings

Existing installations use these defaults. To override them, add one top-level section to `steorra.yml` and restart. Unknown administration options, duplicate YAML keys and invalid ranges stop startup.

```yaml
administration:
  backup-minutes: 60
  backup-keep: 5
  log-size-mib: 16
  log-archives: 5
  watchdog-seconds: 60
  migrate-players: false
```

| Setting | Range | Effect |
| --- | --- | --- |
| backup-minutes | 0–10080 | Wall-clock interval starting at boot. Zero disables scheduled backups. |
| backup-keep | 1–100 | Number of completed Steorra archives retained |
| log-size-mib | 1–1024 | Rotate after this many MiB, on the next write |
| log-archives | 1–100 | Numbered archives alongside `logs/latest.log` |
| watchdog-seconds | 0 or 5–3600 | Deadline for a tick heartbeat. Zero disables monitoring. |
| migrate-players | true or false | Scan and migrate legacy player saves at startup |

## Access and moderation

Run commands without the leading slash in the console. Quote names containing spaces. Console and verified operators have full access. Each new command uses `steorra.command.<label>`. Only grant permission management to trusted administrators because it can grant other permissions.

| Command | Effect |
| --- | --- |
| `/permission grant "Test User" steorra.command.mspt` | Resolve an online player and persist the grant by Xbox ID |
| `/permission deny xuid:123 steorra.command.restart` | Override a broader permission for this account |
| `/permission unset xuid:123 steorra.command.restart` | Remove the override |
| `/permission list xuid:123` | List explicit rules |
| `/ban "Test User" reason` or `/ban xuid:123 reason` | Block that identifier and disconnect a matching online player |
| `/unban xuid:123` and `/banlist` | Remove the exact identifier used for a ban or inspect current bans |
| `/kick "Test User" reason` | Disconnect once |
| `/whitelist on`, `off`, `list`, `add "Test User"`, `remove xuid:123` | Manage admission for future logins |

Name bans match the current name case-insensitively. Use `xuid:number` to cover account renames. Bans take precedence over the whitelist. The initial whitelist comes from the network section. Commands persist overrides in `data/access.properties` without rewriting YAML. Enabling the whitelist does not remove already connected players.

The most specific node wins, then progressively broader wildcards such as `steorra.command.*` and `*`, then the existing player defaults. Plugins can check `PluginServer.hasPermission(player, "myplugin.claim")` or set a permission on a command. Permission changes refresh available commands for connected clients.

## Operations

- `/adminstatus` shows active administration settings, player format version and backup status.
- `/tps`, `/mspt` and `/memory` show tick rate, tick duration and JVM heap usage. Tick metrics use the latest 100 samples.
- `/profiler on` begins a sampling window. Use `/profiler report`, `/profiler off` or `/profiler reset`. These use the existing `steorra.command.timings` permission. Reports include CPU, memory, garbage collection and timed sections.
- `/backup` requests a checkpoint on the next tick. Wait for `/backup status` to report a saved ZIP before stopping. The checkpoint can delay a tick. Compression runs on a worker. An active archive finishes before shutdown.
- `/restart` broadcasts a reconnect notice and shuts down. A successful restart exits with code 42, which the launcher uses to start a new JVM. Direct Java launches require a supervisor that handles code 42. Console `stop` exits normally. Failed shutdown does not trigger a restart loop.

## Backups and recovery

Archives in `backups/` include `steorra.yml`, `worlds/`, `playerdata/`, `data/` and `plugins/`. Keep archives private. They can contain account identifiers and plugin credentials. Allow space for a new full archive before retention runs. Keep separate off-machine copies. External plugin databases need their own backups.

The server flushes player and world saves before archiving. It protects each region file while copying it. Gameplay and plugin writes can continue during compression, so an online archive can contain files from different moments. For a coordinated migration, take a stopped-server copy.

A folder lock prevents concurrent Phase 7 instances. An interrupted run leaves a marker. On startup the server checks interrupted first saves and recovers the newest valid file matching the player's UUID only when no committed file exists. Existing region loading ignores incomplete trailing records. Recovery preserves committed player files, including damaged ones. Failed player loads block login to prevent saving a blank profile over the original.

Player data uses format 12 and accepts versions 1 through 12. Legacy saves upgrade on their next save, or in bulk with `migrate-players`. Originals remain under `playerdata/before-ender-chest/` for v11 or `playerdata/before-shared-inventory/` for earlier formats. Turn bulk migration off after completion.

The watchdog prints a tick-thread stack trace once per stall. Inspect `logs/latest.log` and the numbered archives. It never forcibly kills a frozen process. Changes since the most recent completed save can be lost after a crash.

To restore, stop the server, preserve the current folder, verify the chosen ZIP, and extract it into a separate clean server folder with the matching JAR and launcher. Check the worlds, access rules, plugins and player inventories before bringing that copy online.
