# YASM

**Yet Another ... Mod** — a Minecraft 1.21.1 / NeoForge mod. Powered by GLuTenFreak renderer.

**Current State:** Early prototype. GLTF parser works pretty fine as of current state (skeletal animation not tested, but model rendering and textures works fine).

## About

YASM is a mod that will add girls — AI models in the form of girls — to Minecraft,
with whom the player can interact.

The girls are not powered by LLM APIs or local language models. They are depicted
as typical clichés of AI models and are implemented as ordinary in-game
characters.

## Documentation

- [Project structure](docs/PROJECT_STRUCTURE.md)
- [Model resource convention](docs/MODEL_RESOURCE_CONVENTION.md)
- [glTF implementation notes](docs/legacy/GLTF-Implementation-Notes.md)
- [Legacy glTF plan](docs/legacy/GLTF-Plan.md)

## Licensing policy

YASM source code is licensed under Apache-2.0. Prefer MIT, BSD-2-Clause, BSD-3-Clause, ISC or Apache-2.0 dependencies. Review the complete transitive dependency graph before shipping. See `THIRD_PARTY_LICENSES.md`.

Minecraft/NeoForge development also involves upstream assets, mappings and platform licensing terms; the mod's Apache license does not relicense those materials.
