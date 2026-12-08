# Supported versions

Each Minecraft band and loader gets its own artifact, built and tested on its own. There is no cross-version binary.

Side: required on the server only. Vanilla clients join.

## Policy

- A band compiles against one Minecraft patch and declares only the patches that passed the production-JAR smoke test.
- Bands are defined in `versions/version-matrix.json`, which the build, smoke and release scripts all read.
- Snapshots, pre-releases and release candidates are never published.

## Bands

| Band | Compiles against | Declared | Java | Loader | Release |
|---|---|---|---|---|---|
| 1.21 to 1.21.4 | 1.21.1 | 1.21.1 | 21 | NeoForge 21.1.x | 0.1.0 (in development) |
| 1.20 to 1.20.1 | 1.20.1 | 1.20.1 | 17 | Forge 47.x | 0.1.1 (planned) |

Fabric 1.20.1 and 1.21.1, then 26.x up to the latest release, are planned before 1.0.0 (ADR-003 in [DECISIONS.md](DECISIONS.md)).

## Toolchains

| Project | Gradle | Gradle runs on | Build plugin |
|---|---|---|---|
| `core/` | 9.x | Java 21 | none (compiles with release 17) |
| NeoForge 1.21.1 band | 9.x | Java 25 | ModDevGradle 2 |

## Mappings

Every band uses Mojang official names.
