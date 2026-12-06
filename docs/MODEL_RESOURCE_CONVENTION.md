# Model resource convention

Use `.gltf` + `.bin` with external texture files. Keep texture URIs relative to the model file. A typical resource layout is:

```text
assets/yasm/models/girls/example_girl/
├── model.gltf
├── model.bin
├── config.json
└── textures/
    ├── body.png
    └── clothes.png
```

The loader supports `.gltf` JSON, external `.bin` buffers, `data:` URIs and PNG
textures. The renderer supports static and GPU-skinned geometry, materials,
textures, visibility overrides and animation playback. Entity/runtime
integration and verification with real Blender-exported assets are still
pending.
