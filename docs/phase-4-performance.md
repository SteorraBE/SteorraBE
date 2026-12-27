# Phase 4 candidate checks

Steorra 0.2.0-alpha.4 and API 1.2 are local previews. Public release is pending the extended run and review.

## Same-host comparison

Each JVM ran for 30 measured seconds with 100 in-process Bedrock sessions. The first 20 seconds included overlapping fresh and repeated chunk views, with 100 players moving to the arena and 100 returning. The final ten seconds checked recovery with no players. Both runs used Java 21, G1, a 256 MiB initial heap, a 1 GiB maximum heap, flat worlds seeded 0 and 42, radius 2, 10-second autosaves, 5-second idle eviction, disabled natural mob spawning and the same route. The harness bypasses authentication, directly updates positions and counts compressed batches without a physical network or client renderer. It calls the server transfer path directly with the indicated plugin installed.

| 601 ticks | 0.1.19 with MultiWorld 1.0.0 | 0.2.0-alpha.4 with MultiWorld 1.1.0 |
| --- | ---: | ---: |
| Average TPS | 20.000 | 19.999 |
| p99 tick, ms | 1.470 | 0.997 |
| Worst tick, ms | 22.790 | 16.559 |
| Completed transfers | 200 | 200 |
| Loaded chunks after recovery | 25 | 25 |
| Remaining chunk jobs and pending chunk writes | 0 | 0 |
| Heap after explicit GC, MiB | 28 | 28 |
| Tick-thread building-storage file writes | 6 | 0 |

The startup spawn reservation accounted for all remaining chunk tickets. Each simulated player kept the expected 17 items. Java Flight Recorder captured file reads and writes at zero threshold in both short runs. The short runs are single observations with different compatible plugin versions. They cannot establish a speedup or rule out slow growth. Cold terrain here means newly generated flat chunks.

## Limits and monitoring

- Two workers prepare plugin lifecycle operations. Admission is limited to 34 outstanding requests and the worker queue holds 32 tasks. Failures complete the future exceptionally. Registration and lifecycle notifications stay on the tick thread at runtime.
- The terrain executor admits 64 new uncached stream preparations per tick with up to four workers. The 256 queued stream slots leave eight slots for priority work such as joins. Cache hits and requests sharing an existing job do not consume the per-tick allowance.
- Incremental autosave and idle eviction examine up to 128 chunk positions per tick with a soft 2 ms deadline. A single operation can exceed the deadline. Explicit saves, final unload, backup checkpoints and shutdown still wait for completion.
- Regular building-storage autosaves capture consistent data in memory and submit atomic file replacement to one writer with 32 queue slots. A busy world defers a new snapshot. Full queues leave changes dirty. Strict saves wait for outstanding writes.
- Use `/timings on` then `/timings paste`. World activity reports loaded and retained chunk positions, outstanding chunk writes and failed transfers. Queue depths and active jobs are instantaneous. The reported post-GC heap sums each heap pool's most recent collection usage. Timed sections separate world reads, generation, storage writes and travel preparation.

## Reproduce

Run on JDK 21 with Python. Choose a new output directory per run and a free UDP port.

```text
python tools/load-worlds.py path/to/steorra-0.1.19.jar path/to/multiworld-1.0.0.jar --port 38271 --out dist/baseline
python tools/load-worlds.py dist/steorra-0.2.0-alpha.4.jar path/to/multiworld-1.1.0.jar --port 38271 --out dist/candidate
python tools/load-worlds.py dist/steorra-0.2.0-alpha.4.jar path/to/multiworld-1.1.0.jar --port 38274 --out dist/extended --soak
```

The candidate soak repeats 48 cycles of 140 seconds with players and ten seconds of recovery. It does not run Flight Recorder. Read cumulative tick metrics and per-cycle recovery samples in `server.log`. The `complete` marker indicates normal completion. Require 19.8 TPS or higher, p99 below 50 ms, matching inventories, drained queues and no sustained upward trend in retained chunks or post-GC heap. Check the worst tick separately.

The candidate also passed the existing 35 Maven checks, legacy MultiWorld upgrade and plugin reload, and the separate travel, restart and backup restoration drill. See [world lifecycle](phase-2-world-api.md) and [player migration](phase-3-travel.md).
