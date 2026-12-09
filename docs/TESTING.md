# Testing

## Layers

| Layer | Covers | Runs |
|---|---|---|
| Unit tests (JUnit 6) | Pure logic in the core: rules, counters, incidents, alert text model, config | Every pull request |
| Production-JAR smoke test | The packaged JAR on a real dedicated server for each band and loader, driven over RCON | Every band on every pull request (a push to `dev` or `main` only builds) |
| Headless join client | `testmod/join-bot/`: a vanilla client without the mod, for the checks that need a player. It logs system messages and the action bar with their click and hover events, entities added and removed, block updates and inventory slot updates (decoded for protocol 767, Minecraft 1.21.1); a system message asks it to use its held item (`joinbot:use-item-below`) or to run a command as this player (`joinbot:run <command>`) | Started by the smoke test, never published |
| Test mod | `testmod/<minecraft>-<loader>/`, mod id `cqtest`, built with the band into `build/testmod` (never `build/libs`): `/cqtest id entity\|item\|block <id>` answers the protocol id the join client logs, `/cqtest actionbar <player> <text>` sends an action bar message as a mod does | Installed next to the release JAR by the smoke test, never published |
| Script helper tests | `scripts/test-script-helpers.ps1`: the helpers of `common.ps1` that behave differently on Windows PowerShell 5.1 and PowerShell 7, the RCON client against a fake server (it retries the connection and the login, never a command), and the verdict of a smoke boot against the lines of a real boot in `scripts/fixtures/` | Every pull request, with PowerShell 7 on Linux and Windows PowerShell 5.1 on Windows |
| Release check tests | `scripts/test-release-artifacts.ps1`: broken copies of the real release JARs (no loader metadata, no mixin config, no core classes, a core test class, the join client, a test mod class), each refused by `check-release-artifacts.ps1` | Every pull request, on the JARs of the build jobs |

The smoke test (`scripts/prod-smoke.ps1`) installs the loader's real dedicated server in `build/prod-smoke`, drops the release JAR and the test mod into `mods`, boots the server with RCON on, waits for the mod's loaded line, runs the scenarios of `scripts/smoke-scenarios.ps1` and `scripts/smoke-quota.ps1`, stops the server over RCON and checks that it saved the world and exited with code 0 within 60 s, with no warning or error from the mod's logger or about the mod's resources. The server listens on 127.0.0.1 only. CI runs the smoke test with PowerShell 7 on Linux, so its Windows PowerShell 5.1 paths are only checked by local runs. Dev runs (`runServer`) are not a release gate.

## Scenarios

| Scenario | Check |
|---|---|
| Loaded | The log has `[chunkquota] loaded on <loader>, band <band>` |
| Command | RCON `chunkquota` answers `Chunk Quota <version>` |
| Vanilla client | The join client logs in, uses a spawn egg and a stone block on a block under it, stays 45 s and leaves; the server logs its login and its departure |
| Test harness | During that stay: a `tellraw` with a click and a hover event, an action bar from the test mod and from `/title`, a block set and four filled in one section, hoppers given, a block display summoned and killed, a command run through RCON `execute as` the player, and a command the join client runs itself as an operator; each one is found in the join client's log with the protocol ids given by the test mod |
| Game hooks | With the hook trace on, every hook of the ARCHITECTURE table logs that it was reached: the join client's items, then a far area forceloaded, changed, unloaded and loaded again, a cow moved across a chunk, sent to the Nether and killed, a dispenser placing a shulker box |
| Starter rules and alerts | Two join clients, `StaffBot` (op level 2) and `PlainBot` (no op), on the config file the mod wrote at startup, which holds the starter rules: 49 hoppers in a chunk open an incident; `StaffBot` gets the alert line with its copy, teleport and show clicks and its hover text, `PlainBot` gets no alert and is refused `/chunkquota tp`; operators have level 2 on the smoke server, so `StaffBot` is refused `/chunkquota reload` (level 3) |
| Commands | As `StaffBot`: `tp` to the incident (lands at x + 0.5, y + 1, z + 0.5), `here`, `tp` of an unknown id, `alerts off` (a new incident sends nothing) and `alerts on`, `top` with the `tp <id>` button of a chunk with an open incident and the vanilla teleport of a chunk without one, on the surface of its centre column; over RCON: `top hoppers` lists three chunks of 30, 20 and 10 hoppers in that order, `status`, `list` newest first, a page past the last one |
| Config reload | `/chunkquota reload` to the smoke rules (hoppers 4, cows 2, two entity rules with a high limit, a recount every 2 s, incidents closed after 1 s): the open hopper incidents stay open with the new limit; three cows counted before it are counted again at once and open an incident at one of them, which closes when one is killed right after, and the recount passes that follow (read in `logs/debug.log`) find no drift; the recount opens an incident on a chunk of 30 hoppers at its first hopper; the starter incident, opened before the reload, closes once its hoppers are broken |
| Counting | In the far area: 5 hoppers open one incident that stays open, with one alert, over an unload and a load of the chunk; broken while `/tick freeze` holds the game, it does not close, and it closes once the game runs again; 3 cows open an incident, one moved across a chunk border closes it, and the counts follow its move and its death; a named cow is not counted, and a cow named after it was counted leaves the count at the next recount; three cows on a lead open no incident over a limit of 2 (a summoned mob gets its saved lead at its first tick, after it is added, like one loaded from disk), and they, a tamed wolf, an item, an experience orb and an arrow are not counted; the cows are counted once their lead breaks; a mob ridden by `PlainBot` leaves the count at the next recount and comes back once the player gets off; a command block minecart runs `/chunkquota status` (op level 2) and is refused `/chunkquota reload` (level 3) |
| Broken config | A second boot on a config file with an error: `status` says the defaults are in use and why, `reload` keeps them and `status` then says the last reload failed, and the file is not changed; then a config with an unknown id, an entity id in a block rule and an unknown tag: `reload` and `status` name those three and a tag only a datapack defines, and not the two real tags; after that datapack is added and `/reload` runs, the tag leaves the list, and it comes back once the pack is disabled; the mod's error and warning lines are the only ones this boot accepts, and the boot fails without them |

`scripts/check-release-artifacts.ps1` then checks each release JAR: loader metadata with the version and Minecraft range expanded, the mixin config, the core classes and the loader entrypoint present, no test class and no file from `testmod/`.

## Rules

- Every bug fix comes with a test that fails without the fix.
- Tests use temporary directories and never touch a real user directory.
- The smoke test closes the server and the join client it starts, even when a scenario fails.
- Smoke runs longer than five minutes run in the background.
