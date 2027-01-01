# SteorraBE 2.0.0 release goals

**Proposed scope** · Java 21 · Extension API 2.0 · RakNet by default · Optional NetherNet

The release should let an existing operator upgrade a copy of their server, play through a survival session with friends, restart, and recover from a failed upgrade without losing progress. New operators should be able to do the same from a clean installation.

Start with **A1, A2 and A3**. They establish which clients, saves and performance results every later change must preserve. Work on world generation and gameplay can then proceed in parallel. All 18 goals below are proposed requirements for stable. The numbers are proposed acceptance targets, not measured capacity.

## Starting point

At server commit `02d91d4`, the local Java 21 NetherNet build passed 183 tests including the simulated load test. Seed 45 reproduced 4,225 saved profile 16 chunks with zero block or biome differences against a second Steorra run. That establishes repeatability only. The [rewrite audit](../REWRITE.md) records the earlier compatibility checks and remaining gaps.

Keep each box open until the release candidate has evidence. Record the commit, [Network revision](../.github/network.sha), build profile, environment and result next to the goal or in a linked report. Recheck affected goals when code or dependencies change.

## A · Protect existing servers before beta

- [ ] **A1 · Define the support matrix.** Record the Bedrock game and protocol versions, Java 21 distribution, supported operating systems, Network pin and provider versions. Start with 1.26.70 / 2259 and verify each advertised combination. An unsupported client must receive a useful disconnect reason.
- [ ] **A2 · Rehearse upgrade and recovery.** On copies of a 1.x server and a V2 development server, verify inventories, Ender chests, permissions, player location, builds, containers and world IDs before and after two restarts. Restore the original backup into a clean directory and join it. Record a rollback procedure and any incompatible extensions.
- [ ] **A3 · Establish a performance baseline.** Use the same host, heap, seed, view distance and workload for three runs per build. Separate cold generation from cached travel. Save tick duration percentiles, time to playable spawn, chunk throughput, heap after collection and disconnect counts. Include the 10/25/50/100 simulated session tiers and label them separately from real clients.
- [ ] **A4 · Verify build and dependency boundaries.** Build both profiles from clean checkouts using the pinned Network revision. Review dependency updates compatible with Java 21. Verify the default JAR excludes Cloudburst and WebRTC, and document the optional provider's dependencies. Check that the API and starter compile without server internals.
- [ ] **A5 · Protect access and administration.** Test whitelisted and rejected joins, authenticated operator grant and revocation, command aliases, reconnects and restarts. Confirm restricted actions stay restricted and shared diagnostics exclude identity keys and login tokens.

### Phase 1 results

**Development status** · A2–A5 passed locally. A1 passed on Windows. Hosted Linux verification is pending. The checkboxes above track final release sign-off. The builds used two clean checkouts of the same source tree as `dd0705e`. The benchmark rerun used `00519ab`, which changes only the test timing. Repeat the checks on the final release candidate.

| A1 · Bedrock 1.26.70, protocol 2259 | Default RakNet | RakNet with NetherNet enabled |
| --- | --- | --- |
| Windows 11 x64 build 26300, Temurin 21.0.13.1 | Passed | Passed |
| Linux x64, Temurin 21 | Pending | Pending |

Both Windows profiles passed startup, command handling, persistent Overworld reload and shutdown. The protocol tests verify client-too-old for 2258 and server-too-old for 2260 at both negotiation and login. The close reason includes the rejected protocol. Session tests use in-memory clients. Live device coverage belongs to C1.

**A2 · Upgrade and rollback.** The [upgrade check](../tools/check-upgrade.py) passed for a 1.3.0-dev.3 flat backup (profile 1) and a 2.0.0-dev.10 seed 45 backup (profile 15). For each copy, the old JAR created a test player, operator entry, inventory, Ender chest, build and filled chest. Player-manager joins verified these, position and world UUID on the new default build, two restarts and a clean restore with the original JAR. Separately, each original player file remained byte-identical across three load/save cycles on a private copy. The separate [travel test](../tools/check-travel.py) passed write, restart and restore from a server-created backup. Both source backups had empty plugin directories. Rebuild 1.x extensions against [API 2.0](../EXTENSIONS.md) before use.

Run `python tools/check-upgrade.py BACKUP WORLD_NAME CANDIDATE_JAR` with trusted JARs. The backup must contain the original `Steorra.jar`. This rehearsal copies the selected world and isolates player data, keys and plugins.

**Rollback procedure**

1. Stop the server cleanly. Copy the entire installation offline, including the original JAR, configuration, keys, player data, worlds and plugins. Verify the backup and test a separate copy before upgrading.
2. On failure, stop the candidate and retain its directory for investigation. Restore the complete original to a fresh directory. Mixing player and world snapshots from different times risks lost or duplicated items.
3. Start the original build with the whitelist enabled. Join, verify access, inventory, position, containers and world IDs, then reopen. Recover any later progress separately.

**A3 · Performance.** [Raw measurements](phase-1-baseline.csv) cover three fresh JVMs per profile on the same Ryzen 5 5500F host, G1, 256 MiB initial heap and 1 GiB maximum. The server cap was four chunks, simulated radius two, seed 45, profile 16. After each Maven test build run `python tools/phase1-baseline.py default` or `python tools/phase1-baseline.py nethernet` in the matching checkout.

The terrain workload requests a 12×12 route twice, one row per tick. Throughput counts active chunk generation or in-memory lookup time, excluding scheduler waits. Tick statistics include the whole tick. Each session tier adds clients sequentially, then runs five concurrent movement and chat rounds. Spawn p95 covers new joins through the first successful action. Heap is sampled after a GC request. These short synthetic runs measure server work and exclude real transport latency. They do not establish production player capacity.

Medians across three runs per profile. Percentiles are calculated per run.

| Profile | Cold chunks/s | Cached lookups/s | Cold tick p95 | 100 clients, action p95 | 100 clients, heap | Unexpected disconnects |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| default | 258 | 112,088 | 86.86 ms | 14.28 ms | 50 MiB | 0 |
| nethernet | 246 | 121,570 | 106.68 ms | 14.83 ms | 57 MiB | 0 |

Cold generation exceeded the 50 ms tick budget. Profile the first rows and limit synchronous chunk work before the sustained C2 test.

**A4 · Packaging.** Each build passed 184 tests and skipped one optional load test in Maven. The separate benchmark invoked its workload. [Pinned Network](../.github/network.sha) at `e9eca11a5a157439e7a35e4dfaf122e7a7ce8bc1` passed 44 tests, and the optional provider passed four with the soak flag. Both use `2.0.0-SNAPSHOT` and Netty `4.2.22.Final`. [Archive checks](../.github/check_network.py) verified Cloudburst `2.0.0.CR6-20261216.102519-32` and libdatachannel `0.24.6.0-20261211.180842-17` were isolated to the optional profile. The API depended only on `java.base`, and the starter compiled against the API alone.

Both clean builds used the local version label `2.0.0-dev.1`. These SHA-256 values identify the tested JARs.

| Profile | SHA-256 |
| --- | --- |
| Default | `57567837CCC6B81BDB15F39FFA543DADC2BEDEA93BB1AE1C96726FC5A919B4FD` |
| NetherNet | `9E00514B583A92C4BDA78FDA0A5BF9C8AACCFAF08BFD25F21FBBB55593AF3E2A` |

Maven Versions 2.26.0 reported no newer non-snapshot direct dependencies or explicitly pinned plugins for the server POM. The project does not declare a minimum Maven version. Use the 3.9.11 wrapper, which satisfies the reported plugin minimum of 3.9.0. The review covered available versions only.

**A5 · Access and diagnostics.** Tests covered allowed and denied logins, a queued ban, grants and revocations through commands, operator store reload, reconnect, account identity and command aliases. The [timings upload check](../steorra/src/main/java/com/jaiden/steorra/core/PasteUploader.java) rejects recognizable key, certificate, JWT and bearer-token markers before sending. Tests use synthetic strings with no upload. Review local diagnostics before sharing since pattern matching cannot recognize every secret.

## B · Finish the player experience for beta

- [ ] **B1 · Validate Overworld shaping.** Keep seed 45 as a regression world alongside 0, 42 and a negative seed. Inspect coastlines, river continuity, cliffs, forests, spawn safety and chunk edges in both generation orders. Reopen profiles 13–16 and verify saved terrain versions and new border chunks. Give incompatible generator changes a new profile.
- [ ] **B2 · Improve caves and mining.** Survey at least 256 chunks per seed across the four B1 worlds. Record cave openings, flooded passages, lava, ore counts by height and exposed ore. Fix reproducible fluid seams, broken bedrock floors and disconnected vein placement at chunk boundaries. Add a regression test per defect.
- [ ] **B3 · Finish vegetation and structures.** Inspect all 17 tree forms across slopes and chunk edges. Exercise villages, temples, shipwrecks, mineshafts, strongholds and ancient cities. Check foundations, accessible entrances, loot persistence and duplicate prevention after reload. List remaining simplifications in release notes.
- [ ] **B4 · Complete a survival playthrough.** Start with a fresh player. Gather resources, craft tools, smelt, equip armor, fight, take damage, eat, die, recover drops and reconnect. Repeat critical inventory actions with two players sharing a container. Require zero unexplained item loss or duplication.
- [ ] **B5 · Verify dimension travel.** With dimensions enabled, activate portals, visit the Nether and End and return. Test two players, death, cancelled travel, destination obstruction and restart during travel. Require safe arrivals, correct world identity and preserved inventory under the configured rules.
- [ ] **B6 · Test multiplayer interaction.** Exercise mob spawning and despawning, projectiles, PvP on and off, block breaking and placement, and simultaneous crafting. Two real clients must agree on entities, health, blocks and inventory after reconnecting.

## C · Qualify a release candidate

Start after A and B pass on a beta. Use one identified candidate for the following checks.

- [ ] **C1 · Validate RakNet and NetherNet.** After A1 and A5, join with two real devices on each transport and in a mixed session. Test LAN and a higher-latency connection, pack download, interrupted login, reconnect and graceful shutdown. Record the negotiated chunk radius and confirm all session slots are released.
- [ ] **C2 · Sustain multiplayer load.** Repeat A3 with at least four real players for two hours at the documented default settings. Target a five-minute average of at least 19.5 TPS in every window and p95 tick work below 50 ms. Require zero crashes, unexplained disconnects or save corruption. Separately stress a 32-chunk server cap and publish the actual client radius and hardware used.
- [ ] **C3 · Validate migrated extensions.** Build the [starter](../extension-starter) and one independently maintained extension against API 2.0. Test permissions, forms, inventory actions, scheduled work, event cancellation, failed enable and unload. Verify no orphaned tasks, registrations or data loss. Document which capabilities still need migration.
- [ ] **C4 · Exercise failure recovery.** Interrupt writes on a disposable server, simulate a failed save and restart from a damaged region tail. Verify last confirmed saves, visible operator warnings and a successful restore. Repeat A2 against the packaged candidate.
- [ ] **C5 · Pass hosted builds.** Attach successful [Windows and Linux jobs](../.github/workflows/test.yml), Network tests, the optional provider smoke test, travel checks and quality reports. Triage every failure. No open crash, data-loss, access-control or supported-client join blocker may remain.

## D · Prepare stable 2.0.0

- [ ] **D1 · Rehearse distribution.** After C1–C5, run the [release workflow](../.github/workflows/release.yml) in dry-run mode for the major release. Verify the resolved version is exactly 2.0.0. Check SHA256SUMS, launch the packaged Windows ZIP and Linux JAR in clean directories, and build the starter with the packaged extension kit. Verify the optional NetherNet installation instructions separately.
- [ ] **D2 · Make the release decision.** Review evidence for A1–D1. Publish-ready notes must include the support matrix, benchmark limits, backup and rollback instructions, API migration, terrain profile behavior and known gameplay gaps. Record the candidate commit, artifact hashes and approval before tagging or publishing.

## Evidence and follow-up

Use the [build instructions](../README.md#build-from-source), [migration guide](../EXTENSIONS.md), [travel check](../tools/check-travel.py) and [terrain comparison tool](../tools/TerrainCompare.java). Keep real player data, private keys and unredacted logs out of the repository.

| Goal | Candidate and environment | Checks and result | Evidence link or remaining blocker |
| --- | --- | --- | --- |
| Example | Server SHA, Network SHA, OS, JDK, profile | Workload, duration, observed result | CI run, anonymized report or issue |

**Separate research goals** can proceed without delaying stable unless they become advertised features.

- [ ] **R1 · Measure vanilla resemblance.** When an unmodified matching Bedrock export is available, compare the same seeds and coordinates, document conversion losses, and report height, biome and block differences. Avoid a percentage claim based on Steorra self-comparisons.
- [ ] **R2 · Evaluate a Cloudburst-free NetherNet provider.** Prototype in Network. Require discovery, authentication, real-client play, reconnect, shutdown and performance comparisons against the existing provider before replacing it.
