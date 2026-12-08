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

## Game hooks

Checked by the hook spike on NeoForge 1.21.1 (2026-12-08): with `-Dchunkquota.hookTrace=true`, `HookTrace` logs the first time each hook fires, and the smoke test waits for every line. Every mixin injection is required (`defaultRequire: 1`), so a missing target stops the server at startup.

| Hook | Mixin and target | Fired in the spike by |
|---|---|---|
| Block change | `LevelChunkMixin`, return of `LevelChunk.setBlockState(BlockPos, BlockState, boolean)`, non-null old state on a server level | a block the game changed after startup (a mushroom becoming air), then `setblock` |
| Chunk load, unload | `LevelChunkMixin`, `LevelChunk.setLoaded(boolean)`: true once the chunk is full, false when it unloads, both on the server thread | spawn chunks at startup; `forceload remove` of a far area |
| Entity add, with its source | `PersistentEntitySectionManagerMixin`, return of `addEntity(EntityAccess, boolean loadedFromDisk)` when it returns true; source from `EntityAddSource` | new: an item from `/give`; world generation: a pig of a generated chunk (`addWorldGenChunkEntities`); teleport: a cow sent to the Nether (`ServerLevelMixin`, `ServerLevel.addDuringTeleport`); disk: a minecart of a far area loaded again |
| Entity chunk change | `EntitySectionCallbackMixin`, `PersistentEntitySectionManager$Callback.onMove`, section key before and after | a cow walking over a chunk border near spawn |
| Entity removal | `EntitySectionCallbackMixin`, head of `Callback.onRemove(RemovalReason)` | `discarded` (the `/give` item), `unloaded_with_player` (the join bot leaving), `unloaded_to_chunk` (a horse of an unloaded chunk), `changed_dimension`, `killed` |
| Block placement from an item | `BlockItemMixin`, head of `BlockItem.place(BlockPlaceContext)` | the join bot placing stone (player), a dispenser placing a shulker box (no player) |
| Spawn egg | `SpawnEggItemMixin`, head of `SpawnEggItem.useOn(UseOnContext)` | the join bot using a cow spawn egg |

Facts seen in the spike: `/give` adds an item entity and discards it at once; players also reach the entity add and removal hooks (the counting skips them, `RULE-02`). On NeoForge, players join through `addEntityWithoutEvent`, which does not pass through `addEntity`.

## Planned components

The SPEC requirements map to these parts, added as they are implemented:

- Core: rule model and matching (`RULE`), per-chunk tallies keyed by packed chunk longs in fastutil maps (`CNT`), incidents and their hysteresis (`INC`, `ALR-02`), alert cooldown and server-wide cap (`ALR-03`), the alert message model, and the config reader (`CFG`).
- Bands: the counting fed by the game hooks above; the refuse and remove actions; markers sent as packets; permissions through the loader's `PermissionAPI`.

## Performance and measurements

No measurement yet. `PERF-01` results will be recorded here.
