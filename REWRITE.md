# Server 2 implementation checklist

Audited 8327da2 and its child 185aea3 on rewrite/v2 before editing. The child already pins Network e9eca11 via Maven including test fixtures, NetworkHost and ProtocolSession. The optional NetherNet service provider is a separate profile. The legacy API shade includes server classes. PluginManager orders descriptors, links dependency loaders and rolls back native items. PluginContext owns tasks, listeners, data and entities. PluginServer mixes world, player and presentation operations. The starter and kit compile against implementation types.

- [x] Verify Network pin and run Network and optional provider builds outside the checkout.
- [x] Replace shaded API, starter, descriptor, dependency exports and kit. Test failure rollback, reverse close, permissions and commands.
- [x] Map forms, inventories, name tags, sidebars, effects, item metadata, custom blocks, recipes, enchantments, drops, entities, world lifecycle, data and scheduled work. Separate signals and decisions.
- [x] Split security, logging, configuration, runtime guard and operations commands.
- [x] Preserve 20 Hz order from Server.tick including chunk preparation, scheduler, events, world simulation, hazards, projectiles, streaming, mobs, extension work, maintenance, backup.
- [x] Extract simulation, session and persistence components. Preserve storage magic 53544931 through 5354493D, player .dat and recovery files, append-only region tails, world catalog, palettes, plugin folders. Exercise copied saves.
- [x] Run 32 existing test classes covering commands, permissions, pacing, scheduler, fire, spawners, Bedrock sessions, travel, blocks, crafting, drops, equipment, player recovery, regions, generators, caves, biomes and structures. Add missing coverage.
- [x] Check boot, shutdown, CI, quality and release artifacts. Record gaps separately. See limitations below.

## Implementation and evidence

- NetworkHost is wired through GameplayHost. Network owns the codecs, authentication, common session lifecycle and transports. Server gameplay uses ProtocolSession, the session queue and existing chunk preparation workers.
- TickEngine owns pacing, lag recovery and consecutive failures. TickPhases encodes the ordered pass. Server wires the gameplay actions. MobPlacement handles spawn geometry. BuildingSnapshots encodes under the owner lock and writes detached bytes. SessionCommands handles player command permissions and dispatch.
- Storage versions and palettes are unchanged. ExistingSavesTest uses a pre-rewrite building save, a negative-X region and an anonymized v14 player from local test servers. The player's identity, name, XUID and world UUID were replaced and the payload CRC recalculated. The player round trip is byte-exact. The region is reopened after a save. RegionTailTest and PlayerSaveRecoveryTest exercise damaged and failed writes.
- ExtensionRuntimeTest exercises graph ordering, exports, version rejection, failure rollback, commands, permissions, signals, damage and cleanup. RecipeBatchTest verifies registration and withdrawal. The smoke runner uses an actual starter JAR with a private data directory. The travel runner exercises extension world lifecycle, cancellation, travel, player recovery, death, timeout, restart and backup restore in a temporary directory.
- Run `mvnw.cmd clean install "-Dsteorra.load=true"`, then `python .github/check_network.py`, `python .github/smoke_test.py` and `python tools/check-travel.py PATH_TO_SERVER_JAR`. Use the pinned Network build first. See README for the separate optional profile. The Network provider's loopback test takes `-Dsteorra.soak=true`.

## Remaining validation

- [ ] Real Bedrock clients on both transports with varied networks and sustained multiplayer gameplay. Short simulated sessions do not establish production capacity.
- [ ] Exercise each gameplay rule and presentation path in migrated third-party extensions. Current tests cover representative paths. The two optional world benchmark drivers require a separately supplied API 2.0 MultiWorld extension.
- [ ] Run hosted Linux and Windows workflows. Local verification was on Windows with Java 21.

## Local verification

Windows, Temurin 21.0.13.1, Network e9eca11. The default server build passed 173
tests including the opt-in load test. Network passed 44 and the provider passed
4 including loopback discovery. Both server builds passed the starter smoke test.
The default build passed travel write, restart and restore. The API JAR has only
java.base dependencies according to jdeps. The extracted kit and documentation
example compiled outside the reactor. Checkstyle reported 62 findings against a
104 baseline and SpotBugs reported 186 against 235. No baseline was raised.

A separate run of ServerSessionTest#simultaneousPlayers used five rounds of
simulated local sessions per tier. These are short in-memory movement and chat
bursts. The figures exclude internet and transport latency.

| Sessions | Samples | Actions/s | Median ms | p95 ms |
| ---: | ---: | ---: | ---: | ---: |
| 10 | 50 | 3020.6 | 1.13 | 7.48 |
| 25 | 125 | 5043.8 | 0.89 | 4.94 |
| 50 | 250 | 4714.8 | 0.90 | 10.37 |
| 100 | 500 | 4239.7 | 0.62 | 12.97 |

The full suite ran alongside static analysis and measured 3265.8 actions/s at
100 sessions. The variation warrants repeated controlled runs before claiming a
speed improvement.
