# Decisions

Architecture decision records for Chunk Quota. Each record has a status: Proposed, Accepted or Superseded. New records are added at the end. A decision that changes gets a new record, and the old one is marked "Superseded by ADR-x".

## ADR-001: Stack and build layout

Status: Proposed (2026-12-07).

Context: a server-side mod for Forge, NeoForge and Fabric over several Minecraft versions, by a solo maintainer who already ships other multi-version server mods with this layout.

Decision:

- Java 17, 21 or 25 per band; one standalone Gradle project per band and loader under `versions/`; `versions/version-matrix.json` read by the build, smoke and release scripts; a Gradle wrapper for the core and for each band, and Gradle run on the Java set by `gradleJava` for each project, since ForgeGradle 6 and recent Fabric Loom need different Java versions.
- A pure-Java `core/` compiled into every band as a second source folder, with JUnit and Spotless. Loader code only adapts hooks, commands, permissions, config paths and packets, so the logic is tested without Minecraft.
- No runtime dependency: no Architectury API, no Fabric API, no config library. Libraries Minecraft ships (fastutil, Gson, SLF4J) may be used, and the core compiles against fastutil `compileOnly` for its primitive maps. Mojang names everywhere.
- Hooks and commands through mixins, the same code on every loader. The command is registered by a mixin at the end of the `Commands` constructor, because Fabric has no command event without Fabric API. Permissions go through the Forge and NeoForge `PermissionAPI` (a loader API, not a dependency); on Fabric, op levels or runtime detection of a permission mod (open question of the SPEC).
- Config in `config/chunkquota.json`, read by the core's own small JSON code, so the core stays testable without Minecraft's Gson on its class path.
- MIT. Release by tag `v<version>` to GitHub, Modrinth and CurseForge.
- Production-JAR smoke test on real dedicated servers over RCON, plus a headless join client (`testmod/join-bot`) for checks that need a player.

Options considered:

- Architectury with a common module: fewer projects, but Architectury API becomes a runtime dependency on Fabric and Forge.
- A single multi-version JAR or runtime bytecode patching: one broken version breaks every version, and each version cannot be tested on its own.
- Gson for the config: works in the bands, but the core tests would need Gson added by hand.

Consequences: every Minecraft version needs its own band and smoke run; Fabric permissions wait for the SPEC's open question.

## ADR-002: Code shared with Clock Warden is copied

Status: Proposed (2026-12-07).

Context: Chunk Quota and its sister mod Clock Warden (redstone clock detection) share incidents, alerts, teleport, markers, commands, permissions and config. Both must install alone or together.

Decision: each mod has its own package (`fr.palawi.chunkquota`, `fr.palawi.clockwarden`) and mod id. Shared code is copied and renamed, never a shared library or a jar-in-jar. A fix to copied code is checked in the sister mod at the same time.

Options considered: a shared library mod (one more download and a runtime dependency); a jar-in-jar shared module (two copies of the same classes in one game if packages are not relocated, and relocation adds a build step to every band).

Consequences: some code exists twice and can drift.

## ADR-003: Bands of the first releases

Status: Accepted (2026-12-07).

Decision: 0.1.0 ships for NeoForge 1.21.1 only, and 0.1.1 adds Forge 1.20.1. The Forge band is created when it is ported. Fabric 1.20.1 and 1.21.1 follow, then 26.x up to the latest release, all before 1.0.0.

Why: these two bands hold most modded servers and modpacks, and starting with one band keeps the first release small. Clock Warden uses the same bands so both mods release on the same layout.
