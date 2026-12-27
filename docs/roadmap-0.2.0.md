# SteorraBE v0.2.0 proposal

**Goal** — An operator can create a second persistent world, move players between worlds, restart or restore the server, and keep playing with the same inventories and builds. A plugin developer can implement this using the supported API.

The source baseline is v0.1.19. The current test server runs v0.1.17. Repeat measurements on the release baseline before using them for comparisons. The 92-second MultiWorld sample on v0.1.17 recorded five commands together. It cannot identify the cost of generation, saving or travel individually.

## 1. Make upgrades repeatable

Completed locally. See [Phase 1 results and operating instructions](phase-1-foundation.md).

- [x] Build v0.1.19 with its pinned Network revision. Start an isolated copy with MultiWorld and a copy of the world data. Keep the original server available.
- [x] Exercise start.bat with a clean package, a staged update, a missing JAR and a restart. Keep the last working JAR until the replacement passes startup checks.
- [x] Change the release workflow to support an explicit minor release and release candidates. The current push-to-main workflow always increments the patch, even on snapshot versions. Verify the proposed tag, Maven version, launcher and release assets agree in a dry run. A normal push today would select v0.1.20.
- [x] Record separate timings for create, save and travel under a repeatable workload.

**Done when** a clean Windows installation can start, update, restart and roll back without editing filenames or launching Java by hand. No public release is needed to verify the version calculation.

## 2. Give plugins a supported world lifecycle

Implemented locally. See the [API 1.2 world guide](phase-2-world-api.md).

- [x] Add an additive API 1.2 for creating, opening, listing, saving and unloading worlds. Keep API 1.0 and 1.1 plugins loadable. Reuse the existing world manager and transfer events.
- [x] Let the server own storage, terrain generation, palette mapping, spawn resolution and world identity. Preserve existing world IDs, names, seeds, terrain presets and paths. Reject conflicting names or IDs before writing.
- [x] Define explicit outcomes for loading, ready, saving, closing and failure. Reject unloading the default world or any world with players, in-flight transfers or outstanding chunk users. Flush pending writes and gameplay data before closing.
- [x] Expose load, save and unload notifications. Document callback threads, cancellation, plugin disable behaviour and error handling.
- [x] Port MultiWorld in its own repository. Keep its admin commands and picker there. Read existing metadata and reuse UUID folders without generating replacement terrain.

**Done when** the port has no imports from Steorra's internal world package, a plugin reload cannot double-register a world, and an existing MultiWorld save reopens with its original blocks and containers intact.

## 3. Make travel and persistence reliable

Implemented and checked locally with simulated sessions. See [travel, verification and rollback](phase-3-travel.md) for the remaining physical-client checks.

- [x] Prepare destination chunks and a safe landing before switching the player. Keep the source world usable on cancellation, timeout, unsafe spawn or failed loading. Route built-in commands, plugins and portals through consistent transfer checks.
- [x] Check same-dimension and cross-dimension transfers, reconnects, death, cancelled transfers and disconnects during travel. Validate position, health, armour, effects and the existing shared inventory. No duplicated items or stale actors.
- [x] Verify autosave, explicit save, shutdown and backup restore across server and plugin worlds. Include player data, containers, plugin metadata and world identity. Test interrupted writes on disposable copies.
- [x] Keep storage compatible where possible. If conversion is needed, document it and test restoring the complete pre-upgrade snapshot before shipping.

**Done when** a player can travel, reconnect and restart repeatedly with the expected inventory and world state. A restored backup passes the same checks.

## 4. Bound tick cost and publish the API

[Candidate results and reproduction steps](phase-4-performance.md). The extended soak and stable publication remain separate release checks.

- [x] Move measured blocking disk work off the tick thread. Limit concurrent loads, queue depth and chunk work per tick. Keep registration and player state changes on their owning threads.
- [x] Break timings down by world and operation. Track chunk generation, disk waits, save backlog, transfer failures, retained chunks and post-GC heap.
- [x] Run identical v0.1.19 and v0.2.0 candidate workloads on the same hardware with fixed seeds, JVM settings, view distance and player routes. Include fresh terrain, warm chunks, travel bursts and recovery after players leave.
- [ ] Proposed release targets for the two-hour 100-player run are at least 19.8 average TPS and p99 under 50 ms per tick. Report worst ticks separately. Require queues to drain after load, no persistent growth in retained chunks or post-GC heap across repeated cycles, and zero lost or duplicated items.
- [x] Package matching server and API artifacts, migration notes, a world lifecycle example and updated docs. Verify MultiWorld 1.0.0 and the API 1.2 port separately.
- [ ] Review the completed soak before tagging and publishing v0.2.0.

## Scope boundaries

Keep the existing shared inventory and admin-only MultiWorld commands. Keep factions, combat logging, claims and HCF-specific rules in plugins. Defer world deletion, live cloning, a storage-format rewrite and new marketplace features to separate releases.
