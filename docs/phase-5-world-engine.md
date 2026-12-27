# Phase 5 | Steorra 0.1.16 world engine

Back up the server folder first. Merge these settings into the existing top-level `world` section of `steorra.yml` with the server stopped. Existing installations keep their own configuration. Do not create two `world` sections.

## Starting the server

Stop the server with `stop` and wait for shutdown before launching `steorra/start.bat`. The launcher requires a JDK 21 or newer and `SteorraLauncher.java` beside the batch file. See [updates and rollback](phase-1-foundation.md). To stage a server update, place the new JAR beside the active server JAR with `.next` appended to its filename.

## Example for a fresh world

```yaml
world:
  name: frontier
  generator: overworld
  seed: 42
  surface-y: 63
  persistent: true
  nether: true
  end: true
  border-radius: 3200
  pregenerate-radius: 2
  daylight-cycle: true
  weather-cycle: true
  weather: clear
  fire-tick: true
  fall-damage: true
  natural-regeneration: true
  additional-worlds:
    - name: arena
      generator: flat
      surface-y: 64
      spawn: {x: 0, y: 65, z: 0}
```

The default install keeps flat terrain, disables extra dimensions and pregeneration, and leaves the border unrestricted. PVP, keep-inventory, game mode, and natural passive and hostile spawning continue to use their existing settings.

## Saved terrain

New `overworld` folders use terrain profile 7. It adds rugged hills, mountain and taiga regions, shallow river biomes, spruce stands, stone ruins, another tunnel pass, and copper, redstone, gold, lapis and emerald deposits. Older terrain profiles retain their saved algorithms and seeds. Use a new world name to try new terrain. Never delete the profile to upgrade a map.

For **Volcanos**, retain the imported folder, its void profile and spawn at 0, 67, 0. Set `border-radius: 3200` and `pregenerate-radius: 0`. The square includes blocks from −3200 through 3199 on each axis. The border restricts movement, safe landings and block edits. Nearby terrain may still be visible across the boundary. A zero radius disables border checks. All configured worlds share this radius and each spawn must be inside it.

## Worlds and travel

Use `/world` to list loaded worlds. In game, `/world arena` travels to the arena spawn. The permission is `steorra.command.world`. Additional worlds accept name, generator, seed, surface-y and spawn. They store their own blocks and gameplay data. Inventory travels with the player.

The primary world can have two companion dimensions. For the example they are `frontier_nether` and `frontier_end`. Each has a separate folder, terrain seed and return gate near X 0, Z 5. Keep the dimension profile with its region files. Dimension travel requires a radius of at least 10 when a border is enabled. Keep the spawn area clear.

- **Nether** — Build a vertical obsidian frame around a 2 × 3 air opening. Corners are optional. Use flint and steel on the inside bottom edge.
- **End** — Steorra uses a custom horizontal 5 × 5 obsidian perimeter, including corners. Leave the inner 3 × 3 clear with a solid floor beneath it. Use flint and steel on the center floor block.
- Remain in the portal for 40 hazard ticks in survival. Creative travel triggers on the first tick. Step clear of the gate after arrival before trying to return. Breaking part of a frame removes adjacent portal blocks. Plugins can cancel portal placement and world changes.

Nether travel divides X and Z by eight, rounding down. Travel back multiplies by eight. Steorra clamps the search center inside the border and looks for an existing gate within 12 blocks on each axis. If no suitable gate exists, it tries to build a frame in open air with a safe exit. The fallback is the destination spawn. The session remembers the last gate for the return trip while the source remains usable.

End travel uses the destination spawn. A single 200-health dragon patrols the central island, dives at survival targets and lands near the center. Its health and defeat are saved to `end-battle.dat` during regular saves and clean shutdown. The return gate stays open throughout the encounter. This encounter uses Steorra’s own progression without strongholds, crystal healing or a respawn ritual.

## Pregeneration

`pregenerate-radius` is in chunks, from 0 through 256. It runs at startup before networking for all configured persistent worlds. Radius 2 covers up to 25 chunks per world. Existing disk chunks are skipped and new chunks are flushed in small groups. Large radii increase startup time and disk use. Set the radius back to 0 after preparing the map. It does not change the terrain of an imported world.

## Environment

- `/time` reads the clock. `/time day`, `/time night` or `/time 6000` sets it. The clock wraps every 24000 ticks and is saved with gameplay data.
- `/weather clear`, `/weather rain 300` and `/weather thunder 60` change Overworld weather. Duration is 1–86400 seconds. The initial weather setting is reapplied on startup. When the weather cycle is disabled, the selection stays fixed until changed.
- Both commands target the caller’s world or the primary world from console. They require `steorra.command.time` and `steorra.command.weather`.
- `fire-tick` controls scheduled fire simulation. `fall-damage` controls landing damage. `natural-regeneration` controls healing from food. The daylight and weather cycles are independent.
- Light sampling follows loaded blocks across chunk boundaries, accounting for sky exposure, weather, solid occlusion, filters and emitting blocks. State changes such as extinguishing candles or charging an anchor take effect on the next sample. Clients render visual lighting locally. The server uses its light calculations for gameplay.

## Plugin entry points

Use `World.rules()`, `World.setRules(...)`, `World.weather()`, `World.setWeather(type, ticks)` and `World.setDayTime(ticks)` on the server thread. Use `PluginServer.worlds()`, `world(name)` and `transferPlayer(player, target)` for travel. Cross-dimension changes wait for client acknowledgement. Same-dimension transfers refresh the player's chunk view directly.
