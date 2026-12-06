# Project structure

```text
ru.progrevgoev.yasm
├── Main.java
├── registry/       Deferred registries
├── entity/         Base entity and character implementations
├── ai/             Ordinary companion AI goals
├── scene/          Scene state machine and character-specific scenes
├── render/         glTF adapter and custom renderer
├── interaction/    Server-authoritative interaction entry points
├── gui/            Client GUI
├── network/        NeoForge payload bootstrap
├── interfaces/     Shared contracts
├── client/         Client-only event handlers
├── server/         Server-side hooks
└── util/           Shared helpers
```

The custom renderer lives in `render/` (renderer-independent data, batching and
skinning) and `render/client/` (client-only GPU backend). `client/` owns the
client-side model manager (`GltfModelManager`), the generic entity renderer
(`GirlEntityRenderer`), and the client tick/reload event hooks that connect
registered entities to the glTF pipeline.
