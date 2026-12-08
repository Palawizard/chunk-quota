# Architecture

## Overview

```text
core/                         pure Java 17, no Minecraft class, JUnit tests
versions/
  version-matrix.json         bands, loaders, Java and Gradle versions
  shared/band.gradle          build logic applied by every band
  shared/java/                code compiled into every band (mod state, command, mixins)
  common-<mc>/java/           code compiled into the bands of one Minecraft version
  <mc>-<loader>/              one standalone Gradle project per band and loader
testmod/join-bot/             headless vanilla client used by the smoke test
scripts/                      build, smoke and check scripts (PowerShell 5.1 and 7)
```

Each band project adds `core/src/main/java`, `versions/shared/java` and its `versions/common-<mc>/java` as source folders, so the same code is compiled against each band's Minecraft. Only the loader entrypoint lives in the band folder.

## Packages

| Package | Where | Holds |
|---|---|---|
| `fr.palawi.chunkquota.core` | `core/` | logic with no Minecraft class: today the mod identity and its log and command lines |
| `fr.palawi.chunkquota.mc` | `versions/shared`, `versions/common-<mc>` | code that uses Minecraft classes: mod state, the `/chunkquota` command, `Game` (calls whose signature differs between Minecraft versions) |
| `fr.palawi.chunkquota.mixin` | `versions/shared` | mixins, listed in `chunkquota.mixins.json` |
| `fr.palawi.chunkquota.<loader>` | band folder | the loader entrypoint |

## Startup and command

The loader builds the entrypoint (`ChunkQuotaNeoForge`), which passes the mod version to `ChunkQuotaMod` and logs `[chunkquota] loaded on <loader>, band <band>`. `CommandsMixin` injects at the end of the `Commands` constructor and registers `/chunkquota` on the dispatcher, the same way on every loader.

## Planned components

The SPEC requirements map to these parts, added as they are implemented:

- Core: rule model and matching (`RULE`), per-chunk tallies keyed by packed chunk longs in fastutil maps (`CNT`), incidents and their hysteresis (`INC`, `ALR-02`), alert cooldown and server-wide cap (`ALR-03`), the alert message model, and the config reader (`CFG`).
- Bands: hooks on chunk load and unload, block changes in `LevelChunk.setBlockState`, entity add, remove and section changes; the refuse and remove actions; markers sent as packets; permissions through the loader's `PermissionAPI`.

## Performance and measurements

No measurement yet. `PERF-01` results will be recorded here.
