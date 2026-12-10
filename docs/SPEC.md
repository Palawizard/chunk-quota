# Specification

The behaviour contract of Chunk Quota. Every requirement has an id and a way to check it. A requirement changes only through a pull request that updates this file, and the change is dated.

## Problem

Farms and builds that pile up entities or block entities in one chunk (hundreds of animals, walls of hoppers, stacks of spawners) slow servers down. Plugin platforms have per-chunk limiters for both; on mod loaders, the existing mods each cover one half (blocks or entities), mostly without staff alerts or coordinates. Chunk Quota caps entities and blocks per chunk in one mod with no runtime dependency, alerts staff with a clickable teleport, and only on explicit config refuses new mobs and player placements or removes the excess.

## Users

| User | Need |
|---|---|
| Server owner or admin | Set limits per chunk on any entity or block, choose whether the server refuses or removes, without a client mod |
| Staff (moderators with the alerts permission) | Get one alert per chunk over a limit, teleport there, see what is counted |
| Modpack maker | Ship the mod with starter limits that only alert |
| Player | Know why a block cannot be placed; never lose an item to the mod |

## Principles

- Server side only. A vanilla client joins and sees everything (chat components, display entities). No client class, no custom packet, no registry entry a client must know.
- Notify only by default. Every action that changes the world has `enabled: false` in the shipped config.
- Never destroy items. A block the mod breaks drops as an item; an entity the mod removes drops what it carries. There is no "delete without drop" option.
- Cheap on the hot path. Counting is constant time per event (a primitive map lookup and an array increment) with no allocation once a key exists, and no world scan on the server thread except bounded passes with a per-tick cap. What a block state or entity type matches is cached per state or type and cleared on `/chunkquota reload` and on a datapack reload (tags change).
- Time is counted in server ticks, never wall-clock time. `/tick freeze` (1.20.3 and later) stops the passes with the game.

## Requirements

### Rules (RULE)

- `RULE-01`: a rule has a name, a kind (entities or blocks), targets, a limit per chunk, and an optional list of dimensions. Entity targets: entity type ids, entity type tags (`#namespace:tag`) and mob categories (`monster`, `creature`, `ambient`, `axolotls`, `underground_water_creature`, `water_creature`, `water_ambient`, `misc`). Block targets: block ids, block tags and the group `block_entities` (every block that has a block entity). Verification: core tests on rule reading and matching.
- `RULE-02`: never counted and never removed: players, dropped items, experience orbs and projectiles, and exempt entities: entities with a custom name, tamed entities with an owner, leashed entities, and entities with a player passenger. Exemption is checked again at each recount and before each removal, since naming, taming, leashing or mounting fires no add or remove event. Verification: core test on the exemption model; smoke test, a named cow is not in `here`, and a cow named after it was counted leaves the count at the next recount.
- `RULE-03`: a block or an entity can match several rules; each rule counts it. Verification: core test.
- `RULE-04`: the shipped config has a few starter rules that only alert (actions off): `hoppers` (`minecraft:hopper`) 48, `spawners` (`minecraft:spawner`) 8, `farm-animals` (cow, mooshroom, sheep, pig, chicken, goat, rabbit) 60, `villagers` (`minecraft:villager`) 40, `armor-stands` 32, `item-frames` (item frame and glow item frame) 64, `block-entities` (group) 1024 (settled on 2026-12-08). Verification: the config file written on the first start of the release JAR.

### Counting (CNT)

- `CNT-01`: block counts of a chunk are computed when the chunk loads with the game's own per-section palette count, skipping sections that cannot hold a target; then updated on every block change in that chunk (observed in `LevelChunk.setBlockState`, which runs on every loader, Forge and NeoForge snapshot placements included). Verification: core test on the aggregation of (block, count) lists; smoke test, `fill` 40 hoppers, `here` shows 40; 10 broken, 30; chunk unloaded and loaded again, still 30.
- `CNT-02`: entity counts are kept live: an entity added to a level, removed, or moving into another chunk updates the counts. Counts of an unloaded chunk are dropped and computed again when it loads, so memory is bounded by the loaded chunks. Verification: smoke test, 30 cows summoned, `here` shows 30; 15 pushed across the chunk border, 15 and 15; killed, 0.
- `CNT-03`: a bounded pass recounts the blocks and entities of loaded chunks every `recount.seconds` (default 300, at most `recount.chunksPerTick` chunks a tick), fixes any drift and checks exemptions again, logged at debug level. Verification: core test on the pass scheduling; smoke test, the pass runs and logs no drift on a stable scene.
- `CNT-04`: positions of counted blocks are not stored; when a position is needed (`show`, `REM-02`, the main position of an incident opened at chunk load), the chunk's sections that can hold the target are scanned on demand. Verification: smoke test, `show` on a hopper incident marks hoppers.
- `CNT-05`: chunk keys are packed longs computed in the core with the same bit layout as vanilla `ChunkPos.asLong`, one primitive map per dimension. Verification: core test against values taken from the game.

### Incidents (INC)

- `INC-01`: an incident is one chunk over one rule's limit. It has an id, a dimension, a chunk, a main position, the rule, the measured count, the time it opened, the actions taken, and a state (open or closed). Ids are short integers that grow from 1 for the server run (`#12`). Incidents live in memory only: a restart clears them. The list keeps at most `incidents.keep` incidents (default 200) by dropping closed ones, the earliest opened first; open incidents are never dropped, so the list goes over `incidents.keep` while more incidents than that are open (changed on 2026-12-08: an open incident must still close and log its close line). Verification: core tests.
- `INC-02`: every incident is logged once when it opens and once when it closes, whatever the alert settings. Verification: smoke test on the log lines.

### Alerts (ALR)

- `ALR-01`: when an incident opens, staff with alerts on get one chat line: `[Chunk Quota] #4 hoppers 52/32 at minecraft:overworld 120 64 -340 [Teleport] [Show]`. The prefix is gold, then the id, the rule, the count over the limit, the dimension id and the integer coordinates of the block or entity that crossed the limit (or the first target found when the chunk loads already over), then the buttons. Clicking the coordinates copies them to the clipboard. The hover lists the chunk coordinates, every rule over its limit in that chunk, and the actions taken. `[Teleport]` runs `/chunkquota tp <id>`, `[Show]` runs `/chunkquota show <id>`. Verification: core test on the message model; smoke test, the join bot (`testmod/join-bot`) receives the line with both click events.
- `ALR-02`: the incident of a (chunk, rule) stays open while the chunk is unloaded, so a chunk that loads again still over its limit sends no new alert. It closes only when the chunk is loaded and stays at or under the limit for `incidents.closeAfterSeconds` (default 60). A cow crossing the border back and forth at the limit therefore opens one incident. If the same chunk and rule go over again after closing, a new incident with a new id opens. Verification: core tests; smoke test, a chunk over its limit unloaded and loaded again gives one alert in total.
- `ALR-03`: receivers are the online players who hold `chunkquota.alerts` and have not turned alerts off with `/chunkquota alerts off` (in memory, back on after a restart). The server console and the log always get the line, with the same text without the buttons, plus the chunk coordinates. After a line, nothing more is sent for that chunk and rule during `alerts.cooldownSeconds` (default 300), unless an action is taken, which always sends a line. A server-wide cap of `alerts.maxLinesPerMinute` (default 10) folds the rest into one line: `N more incidents, see /chunkquota list`. Verification: core tests.

### Refuse (DENY), off by default

- `DENY-01` (`actions.denyEntities.enabled`): a new mob (an entity that is a `Mob`: animals, monsters, villagers, golems...) that would put a chunk over an entity rule's limit is refused where it is added to the level, whatever its source (natural spawn, spawner, breeding, spawn egg, dispenser, other mods). Never refused: mobs created by a command (`/summon` and the others come from the staff or a datapack, which a refusal would break; changed on 2026-12-08, commands were refused before), entities loaded from disk, entities placed by world generation (which the game adds as if they were new), entities arriving through a portal or a teleport, every entity that is not a mob (vehicles, armor stands, item frames, paintings: the game uses up their item even when the entity is refused), the ender dragon and the wither (never removed either, see `REM-01`; decided on 2026-12-10), and the adds where a refusal would destroy something (decided on 2026-12-09): a mob converting into another (a cured zombie villager, a drowned, a sheared mooshroom, a grown tadpole, a pig or villager struck by lightning: the game removes the old mob anyway), a built iron golem, snow golem or wither (its blocks are used up), a mob let out of a bucket, a duplicated allay, a raider joining a raid (the raid counts it before the add and could not end; decided on 2026-12-10), a mob of a trial spawner (the spawner would count a refused mob as beaten and give its reward without a fight) and a wandering trader with its llamas (the llamas would drop the leads of a refused trader; both decided on 2026-12-10), and the passengers of a vehicle that was let through. A refused mob is marked removed, so its passengers get off and are checked on their own, and game code that keeps it (a raid's wave) sees it gone (decided on 2026-12-10). They are counted, alerted and removable by `REM-01`. A refused spawn egg is not used up, whether a player or a dispenser used it (the game uses it up even when the mob is refused, so the mod gives it back). `chunkquota.bypass` does not apply: staff use `/summon`. A refusal is logged at most once per chunk and rule during `alerts.cooldownSeconds`, with the number of refusals since the last line; it sends no staff chat line and does not count in `actions.maxPerMinute` (decided on 2026-12-09). Verification: smoke test at the limit, a spawner spawns nothing more, breeding gives no baby, a spawn egg used by the join bot (`testmod/join-bot`) stays in its inventory, `/summon` still adds the mob, which is counted and alerted; a newly generated village keeps its villagers with a villager limit of 0.
- `DENY-02` (`actions.denyBlocks.enabled`): a block placed by a player that would put a chunk over a block rule's limit is refused: the block stays in the player's hand and the client's stack is resynced, the client shows no ghost block (both halves of a door or bed), and the player gets an action bar message `Hopper limit reached in this chunk (32)` at most once every 2 s. Players with `chunkquota.bypass` are never refused, nor fake players (a machine of another mod that places as a player; decided on 2026-12-10). Each half of a bed counts in its own chunk. A refusal is logged as in `DENY-01`. Only block items are refused (blocks, doors, beds); a bucket, flint and steel or bone meal is not (decided on 2026-12-10). Blocks placed by anything else (dispensers, pistons, endermen, mod machines) are counted and alerted, never refused. Verification: smoke test as the join bot (`testmod/join-bot`): placement refused, item count unchanged on the server and in the slot update sent to the client, the block update sent for that position is air, the message received; with the bypass permission, placed.

### Remove the excess (REM), off by default

- `REM-01` (`actions.removeEntities.enabled`): a pass every `actions.removeEntities.seconds` (default 60), and when a chunk's entities finish loading (on the first tick where the chunk and its entities are both loaded), removes the entities over the limit in a fixed order (by UUID), never the ones of `RULE-02`, and never the ender dragon or the wither (the log says the action was skipped; decided on 2026-12-09). A removed entity drops what it carries: its inventory, its equipment with a guaranteed drop (items it picked up or was given), and itself as an item for vehicles and decorations (boats, minecarts, armor stands, item frames with their item, paintings). It drops no loot table and no experience. Drops follow the `doEntityDrops` game rule, as in vanilla (decided on 2026-12-09). Verification: smoke test, 40 cows over a limit of 30 leave 30; a chest minecart drops its item (one chest minecart item on 1.21.1, as when a player breaks it) and the chest's items; a zombie holding a picked-up sword drops the sword.
- `REM-02` (`actions.removeBlocks.enabled`): the same pass breaks the blocks over the limit with their drops (the block's loot and its contents), dropping the block's own item when its loot gives nothing, in a fixed order (highest y first, then x, then z). Drops follow the `doTileDrops` game rule, as in vanilla (decided on 2026-12-09). Modded machines that only drop their inventory when a player breaks them may lose it: the README says so and recommends no removal rule on them. A block or entity the pass fails to remove (a fluid source, a modded block whose loot throws) is logged once and passed over by the next passes while its incident stays open, so it does not use up the action cap on every pass (decided on 2026-12-10). A target that throws once it is gone counts as removed, and the log line says part of what it held may be lost. Verification: smoke test, 40 hoppers holding items over a limit of 32: 8 broken from the top, hopper items and their contents on the ground; 40 glass blocks over a limit of 32 drop 8 glass items.
- `REM-03`: at most `actions.removeEntities.maxPerPass` (default 50) entities and `actions.removeBlocks.maxPerPass` (default 16) blocks a pass, and at most `actions.maxPerMinute` (default 20) actions a minute server-wide; past it, the incident stays reported and the log says the action was skipped. Verification: core test.
- `REM-04`: actions run on the server thread, in loaded chunks only, never during chunk load or save. Every action is logged with the incident id, position, block or entity id and reason, and each pass that acts on an incident sends one alert line for it with the number removed, which the cooldown does not fold (decided on 2026-12-10: one staff line per removed block would flood the chat). Verification: smoke test on the log and alert lines.

### Commands (CMD)

- `CMD-01`: the root `/chunkquota` answers the mod version; its subcommands are `status` (config state, counts, open incidents), `list [page]` (10 incidents a page, newest first), `here` (every rule with its count and limit in the player's chunk), `tp <id>`, `show <id>`, `show off`, `alerts on|off`, `reload`, `top [rule]`. `status` and the `reload` answer name the ids and tags of the config that match nothing the game knows. Output is a summary line, then at most 10 lines, with ids, coordinates and buttons as in alerts. Verification: smoke test of each subcommand over RCON, and as the join bot (`testmod/join-bot`) for the ones that need a player.
- `CMD-02`: `/chunkquota top [rule]` lists the 10 loaded chunks with the highest count to limit ratio, for one rule or all, each with a teleport button. Verification: smoke test with three chunks at different counts, listed in order.
- `CMD-03`: `/chunkquota tp <id>` moves the player who runs it above the incident's main position (x + 0.5, y + 1, z + 0.5), in the incident's dimension; an incident without a main position goes to the chunk centre, on top of the motion-blocking heightmap. No safety search and no game mode change: staff choose spectator themselves. An unknown or dropped id answers `No incident #N` and does nothing. Verification: smoke test as the join bot (`testmod/join-bot`).
- `CMD-04`: `/chunkquota show <id>` sends markers to the player who runs it, and only to them: a glowing block display around each counted block, and at each counted entity's position at the time of the command (at most `markers.maxPerShow`, default 16), plus one text display above the main position with the incident id and count, see-through and facing the viewer. Markers are packet-only entities, never added to a level or saved, so a crash leaves nothing in the world. A set lives `markers.lifetimeSeconds` (default 60) and is removed early by `show off`; a new `show` replaces the previous set of that player. Verification: smoke test, the join bot (`testmod/join-bot`) receives the add and then the remove packets.

### Configuration (CFG)

- `CFG-01`: one file, `config/chunkquota.json` in the loader's config folder, written with the defaults when absent. Unknown keys are kept in place, missing keys take their default, and a known key with a wrong type or range is an error that names the key. Keys: `alerts.cooldownSeconds`, `alerts.maxLinesPerMinute`, `markers.lifetimeSeconds`, `markers.maxPerShow`, `incidents.keep`, `incidents.closeAfterSeconds`, `dimensions.ignored` (list of dimension ids, empty), `rules` (list), `recount.*`, `actions.maxPerMinute`, `actions.denyEntities.*`, `actions.denyBlocks.*`, `actions.removeEntities.*`, `actions.removeBlocks.*`. Verification: core tests on reading, defaults, unknown keys kept and errors naming the key.
- `CFG-02`: a file that cannot be read or has an error: the mod logs the error, runs on the defaults (notify only), `status` shows `config error, defaults in use`, and the file is not overwritten. `/chunkquota reload` reads the file again and applies it as a whole, or keeps the previous config and reports the error. Verification: smoke test, a broken file leaves the server in notify-only mode and `status` says so.

### Permissions (PERM)

- `PERM-01`: nodes `chunkquota.alerts`, `chunkquota.command.<subcommand>` and `chunkquota.bypass`. When no permission mod defines a node, the default is op level 2, and op level 3 for `reload`. On Forge and NeoForge the nodes go through the loader's `PermissionAPI` (registered on `PermissionGatherEvent.Nodes` with an op-level default), so LuckPerms and other handlers decide. Verification: smoke test, a player without op gets no alert, cannot run `tp`, and is refused by `DENY-02`; with op level 2 they can and are not refused.

### Messages to players (MSG)

- `MSG-01`: staff messages go to chat. A message to a non-staff player goes to the action bar, at most one every 2 s per player. Texts are in English, short and plain: what happened, where, the number; no jargon such as "tile entity" in player messages. Verification: smoke test on `DENY-02`.

### Performance (PERF)

- `PERF-01`: on a scripted reference scene (25 chunks each with 60 animals and 64 hoppers, under every starter rule), the server's mean tick time is measured with the mod and without it (the loader's tps command, 3 runs of 2 minutes after a 1 minute warm-up, median), and recorded in ARCHITECTURE; the time to load a pregenerated area is measured the same way. Targets: at most 5 % more mean tick time and at most 10 % more area load time (set on 2026-12-08). It is a measurement on the maintainer's machine, not a CI gate. Verification: the measurement script and its recorded results.

### Release (REL)

- `REL-01`: 0.1.0 ships for NeoForge 1.21.1, and 0.1.1 adds Forge 1.20.1 (decided on 2026-12-07); one file per band and loader, released by a `v<version>` tag to GitHub, Modrinth and CurseForge, with vanilla clients able to join (Modrinth environment: server required, client unsupported). Verification: the release run, the store pages, and the join bot (`testmod/join-bot`) joining a server running the release JAR.
- `REL-02`: later releases before 1.0.0 add Fabric 1.20.1 and 1.21.1, then 26.x up to the latest release. Verification: the release run of each.

## Constraints

- Java 17 (1.20.1), 21 (1.21.1), 25 (26.x); no runtime dependency; Mojang names; one artifact per band and loader.
- Server side only; vanilla clients from the band's versions join.
- Texts seen by players and staff in English.
- Clients from 1.21.6 ask for confirmation before running a clicked command that needs a permission level above 0; the README and the store pages say so.

## Out of scope

- Limits per player, per claim, per region or per dimension total (only per chunk).
- Limits that change with TPS or MSPT.
- Refusing entities that are not mobs (vehicles, decorations); they are removable by `REM-01`.
- Redstone clocks (the sister mod Clock Warden handles them), entity stacking or merging.
- Removing without dropping.
- Importing configs of other limit plugins.
- A client part, an in-game config screen, a web page, Discord messages.
- Paper, Spigot and other plugin platforms.

## Open questions

- Fabric bands: detect a permission API mod at runtime, or op levels only?
- Intermediate bands 1.20.2 to 1.21.11: ported before 1.0.0, or only the bands of `REL-02`?
