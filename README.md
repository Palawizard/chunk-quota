# Chunk Quota

### Per-chunk limits on entities and blocks for Minecraft servers, with staff alerts

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-62B47A?logo=minecraft&logoColor=white)](docs/SUPPORT.md)
[![Loader](https://img.shields.io/badge/Loader-NeoForge-2d6a4f)](docs/SUPPORT.md)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

In development. There is no release yet.

## What it will do

Farms and builds that pile hundreds of animals, hoppers or spawners into one chunk slow a server down. Chunk Quota will count entities and blocks per chunk against limits you set, and tell staff when a chunk goes over one, with the coordinates and a button that teleports them there.

By default it will only report. Refusing new mobs, refusing blocks placed by players, or removing the excess are separate actions that stay off until you turn them on in the config. Removed entities and broken blocks drop what they carry, unless the `doEntityDrops` or `doTileDrops` game rule is off.

Removal has limits worth knowing before you turn it on:

- It does not know who placed what. It breaks the highest blocks first and removes entities in a fixed order, so anyone who adds blocks or entities to a chunk can push someone else's over the limit. Turn on the matching refusal where there is one (vehicles and decorations are never refused), and name the entities you want to keep.
- A block whose loot is empty drops its own item, so a rule on spawners or other blocks players cannot get in survival can hand those items out.
- Machines from other mods: some only drop their inventory when a player breaks them, and lose it when the mod breaks them. Keep them out of your block rules while block removal is on.

- Limits on entity types, entity tags, mob categories, blocks, block tags and every block with a block entity.
- Named, tamed and leashed entities are never counted or removed.
- Required on the server only. Vanilla clients join.
- Adds no blocks, items or registry entries. No dependencies beyond the loader.

The planned behaviour is in [docs/SPEC.md](docs/SPEC.md).

## Installation

Once a release is out:

1. Download the JAR that matches your Minecraft version and loader (see [docs/SUPPORT.md](docs/SUPPORT.md)).
2. Put it in the server's `mods` folder.
3. Start the server.

## Usage

`/chunkquota` shows the mod version. It needs permission level 2.

## Documentation

- [docs/SPEC.md](docs/SPEC.md): rules, alerts, actions, commands and configuration
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): code layout
- [docs/SUPPORT.md](docs/SUPPORT.md): supported versions and loaders
- [docs/TESTING.md](docs/TESTING.md): test strategy
- [docs/DECISIONS.md](docs/DECISIONS.md): decision records
- [CONTRIBUTING.md](CONTRIBUTING.md)

## License

Distributed under the [MIT License](LICENSE).
