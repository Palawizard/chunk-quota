# Testing

## Layers

| Layer | Covers | Runs |
|---|---|---|
| Unit tests (JUnit 6) | Pure logic in the core: rules, counters, incidents, alert text model, config | Every pull request |
| Production-JAR smoke test | The packaged JAR on a real dedicated server for each band and loader, driven over RCON | Every band on every pull request (a push to `dev` or `main` only builds) |
| Headless join client | `testmod/join-bot/`: a vanilla client without the mod, for the checks that need a player; it uses its held item when the smoke test asks with a system message | Started by the smoke test, never published |
| Script helper tests | `scripts/test-script-helpers.ps1`: the helpers of `common.ps1` that behave differently on Windows PowerShell 5.1 and PowerShell 7, the RCON client against a fake server (it retries the connection and the login, never a command), and the verdict of a smoke boot against the lines of a real boot in `scripts/fixtures/` | Every pull request, with PowerShell 7 on Linux and Windows PowerShell 5.1 on Windows |
| Release check tests | `scripts/test-release-artifacts.ps1`: broken copies of the real release JARs (no loader metadata, no mixin config, no core classes, a core test class, the join client), each refused by `check-release-artifacts.ps1` | Every pull request, on the JARs of the build jobs |

The smoke test (`scripts/prod-smoke.ps1`) installs the loader's real dedicated server in `build/prod-smoke`, drops the release JAR into `mods`, boots the server with RCON on, waits for the mod's loaded line, runs the scenarios of `scripts/smoke-scenarios.ps1`, stops the server over RCON and checks that it saved the world and exited with code 0 within 60 s, with no warning or error from the mod's logger or about the mod's resources. The server listens on 127.0.0.1 only. CI runs the smoke test with PowerShell 7 on Linux, so its Windows PowerShell 5.1 paths are only checked by local runs. Dev runs (`runServer`) are not a release gate.

## Scenarios

| Scenario | Check |
|---|---|
| Loaded | The log has `[chunkquota] loaded on <loader>, band <band>` |
| Command | RCON `chunkquota` answers `Chunk Quota <version>` |
| Vanilla client | The join client logs in, uses a spawn egg and a stone block on a block under it, stays 20 s and leaves; the server logs its login and its departure |
| Game hooks | With the hook trace on, every hook of the ARCHITECTURE table logs that it was reached: the join client's items, then a far area forceloaded, changed, unloaded and loaded again, a cow moved across a chunk, sent to the Nether and killed, a dispenser placing a shulker box |

`scripts/check-release-artifacts.ps1` then checks each release JAR: loader metadata with the version and Minecraft range expanded, the mixin config, the core classes and the loader entrypoint present, no test class and no file from `testmod/`.

## Rules

- Every bug fix comes with a test that fails without the fix.
- Tests use temporary directories and never touch a real user directory.
- The smoke test closes the server and the join client it starts, even when a scenario fails.
- Smoke runs longer than five minutes run in the background.
