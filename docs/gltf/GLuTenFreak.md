# GLuTen Freak

GLuTen Freak is YASM's lightweight glTF-based renderer for Minecraft. It was
built as a small, self-contained alternative to GeckoLib, AzureLib and other
Bedrock-format model wrappers and renderers, aimed at PS1-styled character
models authored in Blender.

It has two halves:

- **glTF pipeline** (`ru.progrevgoev.yasm.render.gltf`) — loads and validates
  `.gltf` + `.bin` + PNG resources through jGLTF and produces an immutable
  `GltfModel`.
- **Custom renderer** (`ru.progrevgoev.yasm.render.*`) — owns runtime model
  instances, skeletal animation and skinning, visibility, batching and the
  client-side Blaze3D/OpenGL backend.

jGLTF is used for parsing only. Drawing is implemented independently on top of
Mojang's Blaze3D (`ShaderInstance`, `VertexBuffer`, `RenderSystem`).

## What it does

- Loads static and GPU-skinned glTF 2.0 models from Minecraft resource packs.
- Plays skeletal clips (`STEP`, `LINEAR`, `CUBICSPLINE`) with one independent
  pose and animation controller per model instance; geometry and textures are
  uploaded once and shared between instances.
- Supports multiple materials with `OPAQUE`, `MASK` and `BLEND` alpha modes,
  double-sided materials, and per-instance model/node/material visibility
  overrides.
- Targets a PS1-inspired look: nearest-neighbour filtering by default and
  separate opaque, alpha-tested and back-to-front blended passes.
- Integrates with vanilla entity rendering: world lightmap darkening, the red
  hurt/death overlay texture and the vanilla death tilt.

See
[`src/main/java/ru/progrevgoev/yasm/render/README.md`](../../src/main/java/ru/progrevgoev/yasm/render/README.md)
for the detailed architecture, and
[`docs/MODEL_RESOURCE_CONVENTION.md`](../MODEL_RESOURCE_CONVENTION.md) for the
asset layout.

## Why not GeckoLib?

1. **Model weight.** A high-quality GeckoLib model can weigh 2–3 MB once its
   geometry, animations and textures are included. glTF assets are exported
   directly from Blender and can be kept lean.
2. **Art style and flexibility.** Building and animating a high-poly,
   non-cubic character in Blockbench is awkward. GeckoLib-based projects (for
   example, Jenny Mod) also inherit the Bedrock model structure, where polygons
   are split into separate objects and animation is keyframed per object rather
   than skeletal. YASM's models are PS1-styled and use real skeletal animation,
   so glTF was the better fit.
