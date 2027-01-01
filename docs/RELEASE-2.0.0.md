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
