# GLuTen Freak

GLuTen Freak is YASM's custom glTF 2.0 renderer for Minecraft: a lightweight,
PS1-styled alternative to GeckoLib, AzureLib and other Bedrock-format model
wrappers. Models are authored in Blender and exported as `.gltf` with external
`.bin` buffers and PNG textures.

The code is split into two layers:

- **Renderer-independent data and preparation** (`render/gltf`, `render/animation`,
  `render/skinning`, `render/visibility`, `render/mesh`, `render/batch`,
  `render/instance`, `render/material`, `YasmModelRenderer`) — pure Java, no
  client rendering classes, directly unit-testable on a dedicated server
  classpath.
- **Client-only GPU backend** (`render/client`) — Minecraft/Blaze3D resources,
  the custom shader and draw submission. Registered on the client mod event bus.

jGLTF is used only to parse glTF JSON. All runtime rendering is implemented by
YASM on top of Mojang's Blaze3D (`ShaderInstance`, `VertexBuffer`,
`RenderSystem`).

For a short overview and the "Why not GeckoLib?" rationale see
[`docs/gltf/GLuTenFreak.md`](../../../../../../../docs/gltf/GLuTenFreak.md).

## Data flow

```text
resource pack (.gltf + .bin + PNG)
        │  GltfModelLoader (jGLTF parsing + validation)
        ▼
   GltfModel (immutable, shared by every instance of the model)
        │
        ├── ModelInstance (one per entity)
        │     ├── SkeletonPose + AnimationController
        │     └── ModelVisibility + MaterialOverrides
        │
        ├── YasmModelRenderer.buildRenderList(instance)
        │        └── VisiblePrimitive[] (scene traversal + visibility filter)
        │
        ├── RenderQueue.build(instance, visible, modelView)
        │        └── QueuedFrame (opaque / mask / blend passes, sorted)
        ▼
   YasmGltfRenderer (client, render thread)
        ├── GpuModel: GpuTexture[] + GpuPrimitive[][] (uploaded once per GltfModel)
        ├── SkinningPaletteBuffer → SkinMatrices[128] uniform
        └── yasm:yasm_gltf shader → VertexBuffer draws
```

Geometry, textures and index buffers are shared between all characters that
use the same `GltfModel`. Animation playback, skinning poses and visibility
overrides are per `ModelInstance` state.

## Package map

| Path | Purpose | Key classes |
|---|---|---|
| `render/` | Renderer-independent scene traversal and options | `YasmModelRenderer`, `Ps1RenderConfig` |
| `render/gltf/` | glTF loading, validation, immutable model data, animation sampling | `GltfModelLoader`, `GltfModel`, `GltfMaterial`, `GltfTexture`, `GltfAccessorDecoder`, `GltfAnimationSampler` |
| `render/animation/` | Per-instance pose evaluation and clip playback | `SkeletonPose`, `AnimationController` |
| `render/skinning/` | Skin binding, palettes and uniform buffer packing | `SkinnedPrimitive`, `SkinningPalette`, `SkinningPaletteBuffer` |
| `render/visibility/` | Model, node and material visibility overrides | `ModelVisibility` |
| `render/material/` | Named material/group visibility overrides | `MaterialOverrides` |
| `render/instance/` | Runtime instance tying model, pose, animation and visibility together | `ModelInstance` |
| `render/mesh/` | CPU packing of primitive attributes for the GPU format | `PrimitivePacker`, `PackedPrimitive` |
| `render/batch/` | Material resolution, pass classification, draw ordering | `MaterialBinding`, `RenderPass`, `QueuedPrimitive`, `QueuedFrame`, `RenderQueue` |
| `render/client/` | Client-only GPU resources, shader registration and drawing | `YasmGltfRenderer`, `GpuModel`, `GpuPrimitive`, `GpuTexture`, `GltfVertexFormat`, `YasmShaders`, `YasmShaderRegistration`, `BoneDebugRenderer` |
| `render/player/` | Prototype player model parts visibility (not wired into rendering yet) | `PlayerModel`, `PlayerModelPartsVisibilityState` |

## Model loading (`render/gltf`)

`GltfModelLoader` takes a `ResourceManager` and loads a `.gltf` resource by
`ResourceLocation`:

1. The model JSON and every relative `buffers`/`images` URI are staged into a
   temporary directory, resolved inside the model's resource namespace/path.
   Path traversal is rejected, `data:` URIs are left inline, and each file is
   deleted when loading finishes.
2. jGLTF parses the staged document. YASM converts the result into its own
   immutable `GltfModel`: meshes/primitives, materials, textures (encoded bytes
   plus dimensions/sampler settings), material slots, nodes (TRS and matrix
   transforms), scenes, skins and animations. The JSON `scene` property selects
   the default scene (`-1` when absent).
3. All input is validated during conversion: primitive attribute shapes,
   index ranges, joint ranges, skin joint limits, animation keyframes and
   non-finite values. Invalid assets fail with `IOException` and are cached as
   failures by the client manager rather than retried every frame.

Supported glTF features:

- JSON `.gltf` with external `.bin` buffers and external PNG textures, plus
  `data:` URIs. GLB is not supported.
- Scene graph with TRS or matrix node transforms and parent/child hierarchy.
- Primitive modes: `TRIANGLES`, `TRIANGLE_STRIP`, `TRIANGLE_FAN`, `LINES`,
  `LINE_STRIP`, `LINE_LOOP` (expanded to `LINES`). `POINTS` is rejected.
- Vertex attributes: `POSITION`, optional `NORMAL`, optional `TEXCOORD_0`,
  optional `JOINTS_0`/`WEIGHTS_0` (four influences per vertex). Accessor
  component types are checked per semantic (see `GltfAccessorDecoder`).
- Skins with up to `GltfModel.MAX_SKIN_JOINTS` (128) joints and optional
  inverse bind matrices (identity when missing). `JOINTS_0` values are indices
  into `skin.joints`, not node indices.
- PBR base color factor and base color texture (`TEXCOORD_0` only), alpha mode
  (`OPAQUE`, `MASK`, `BLEND`), alpha cutoff and `doubleSided`. Metallic,
  roughness, normal, occlusion and emissive maps are ignored.
- Animations with `STEP`, `LINEAR` (quaternion slerp on rotation) and
  `CUBICSPLINE` (Hermite) interpolation. Morph `weights` channels are loaded and
  validated but ignored at runtime because morph targets are out of scope.

## Runtime instances (`render/instance`, `render/animation`, `render/skinning`, `render/visibility`)

`ModelInstance` is the per-entity runtime state. Each instance owns its own
`SkeletonPose`, `AnimationController` and `ModelVisibility`, and verifies that
they belong to the same `GltfModel`. Several entities can therefore animate and
hide parts of one shared model independently.

### Skeleton pose

`SkeletonPose` stores per-node TRS values, local and global 4x4 matrices
(column-major) and one skinning matrix per skin joint:

```text
skinningMatrix = globalJointTransform * inverseBindMatrix
```

`applyAnimation` resets every node to the model's default transform before
sampling a clip, so clips are self-contained. `update()` recomputes matrices in
parent-before-child order and rejects cyclic node hierarchies. Nodes that use a
glTF `matrix` transform are held fixed and cannot be targeted by TRS animation
channels.

Skinning matrices are expressed in model space and deliberately exclude the
transform of the node that instances the skinned mesh, as required by glTF 2.0.
`SkinnedPrimitive` validates `JOINTS_0`/`WEIGHTS_0`, normalizes weights and can
produce both a `SkinningPalette` for the GPU and a CPU reference deformation
that matches the vertex shader. Vertices with zero total weight remain in bind
pose. Normals are transformed by the upper-left 3x3 of the blended matrix and
re-normalized, which is exact for rigid transforms and an approximation under
non-uniform scale (no inverse-transpose is computed).

### Animation playback

`AnimationController` is a small state machine (`STOPPED`, `PLAYING`, `PAUSED`,
`FINISHED`) over one clip at a time:

- Selecting a clip resets time to zero, stops playback and restores the default
  pose; `play(...)` additionally starts it, `stop()` resets, `pause()`/`resume()`
  toggle between playing and paused.
- `setTime` clamps to `[0, duration]` and resamples immediately.
- Playback speed must be finite and non-negative; reverse playback is not
  supported.
- Looping is enabled by default; a non-looping clip stops at its last keyframe
  and enters `FINISHED`.
- Clip duration is the largest keyframe timestamp across all channels.

### Visibility

`ModelVisibility` resolves visibility from three independent layers:

1. **Model**: hiding the model hides every primitive while keeping node and
   material overrides.
2. **Node**: inherited down the hierarchy. Hiding a node hides its whole
   subtree; explicitly showing a child does not override a hidden parent.
3. **Material**: hides every primitive using that material regardless of which
   node instances the mesh. Overrides can be addressed by material index (most
   specific), material name or logical group name (`MaterialOverrides`).
   Primitives without an explicit glTF material use the slot `"default"`.

A primitive is visible only when the model, its node chain and its material are
all visible. The source `GltfModel` is never mutated.

## Frame preparation (`YasmModelRenderer`, `render/batch`)

`YasmModelRenderer.buildRenderList(instance)` walks the model scene graph
depth-first in source order, using the default scene (or scene 0), or all root
nodes (`parentIndex == -1`) when a model declares no scenes. Hidden nodes skip
their entire subtree, and primitives are emitted only when the model, node and
material are all visible.

`RenderQueue.build(instance, visible, modelView)` resolves a `MaterialBinding`
for each primitive (material, material index, texture index, pass, double-sided
flag) and splits the frame into three passes:

- `OPAQUE` and `MASK` are sorted by texture, material, node, mesh and primitive
  index to reduce state changes.
- `BLEND` primitives are sorted back-to-front by the camera-space depth of
  their transformed primitive bounds center, with material order as a
  tie-breaker. For skinned primitives the bounds center is the bind-pose center
  in model space because skinning is evaluated on the GPU; this is a
  per-primitive approximation, so intersecting transparent meshes can still
  show order-dependent artifacts.

`RenderPass.from(alphaMode)` maps glTF `OPAQUE`/`MASK`/`BLEND` to the three
passes. A primitive without a material uses the shared default material (white
base color, opaque, cutoff `0.5`, single-sided).

## Client GPU backend (`render/client`)

### Resource lifetime and error handling

`YasmGltfRenderer` owns the GPU resources and never parses glTF data. It keeps
an identity map from `GltfModel` to `GpuModel`, so resources are uploaded once
per model and shared by all instances. Upload and draw failures are logged and
isolated:

- A model that fails to upload is remembered in a failed set and not retried
  until the renderer is recreated.
- A texture or primitive that fails individually is skipped; a missing texture
  falls back to a one-pixel white fallback texture.
- A primitive draw failure is logged once per primitive key and does not abort
  the remaining draw calls.

`release(model)` frees one model's resources and `close()` frees everything
(idempotent). The renderer must be used on the Minecraft render thread, and
`close()` must run there too. `GltfModelManager` closes and recreates the
renderer on resource reload.

### Upload and vertex format

`GpuModel.upload()` validates the skin joint limit (`128`), uploads each
`GltfTexture` to a `DynamicTexture` and packs/upload each primitive:

- `PrimitivePacker` converts a `GltfModel.Primitive` into a `PackedPrimitive`:
  missing attributes get safe defaults, normals are normalized and quantized to
  signed bytes, weights are normalized, non-indexed primitives receive
  sequential indices, `LINE_LOOP` is expanded into `LINES`, and index counts
  are validated per mode.
- `GpuPrimitive` writes the vertex buffer in `GltfVertexFormat` and an index
  buffer into static `VertexBuffer`s. Draws use the real OpenGL primitive mode
  directly because Minecraft's `VertexFormat.Mode.LINES` is a quad-expansion
  mode and is not suitable for indexed line geometry.

`GltfVertexFormat` layout (the first three attributes are standard Minecraft
elements; `Joints` and `Weights` are registered as custom float UV-style
elements because 1.21 has a fixed element registry):

| Attribute | Type | Notes |
|---|---|---|
| `Position` | float3 | model-space position |
| `UV0` | float2 | base color texture coordinates |
| `Normal` | byte3 normalized | one padding byte follows |
| `Joints` | float4 | joint indices into the active skin |
| `Weights` | float4 | normalized influence weights |

Texture sampler state comes from `Ps1RenderConfig` and the glTF sampler.
`Ps1RenderConfig.DEFAULT` (`nearestFiltering = true`) forces nearest-neighbour
magnification and minification. `Ps1RenderConfig.SOURCE_FILTERING` uses the
glTF filters instead. Mipmapped minification filters are downgraded to their
non-mipmapped equivalents because runtime textures do not generate mipmaps.
Wrap modes (`REPEAT`, `CLAMP_TO_EDGE`, `MIRRORED_REPEAT`) are respected.

### Shader

`YasmShaderRegistration` registers `yasm:yasm_gltf` on `RegisterShadersEvent`
using `GltfVertexFormat.FORMAT`, and stores the `ShaderInstance` in
`YasmShaders`. Resources live in
`src/main/resources/assets/yasm/shaders/core/yasm_gltf.{json,vsh,fsh}`.

- **Vertex shader** (`yasm_gltf.vsh`): transforms `Position` by `ModelViewMat`
  and `ProjMat`. When `Skinned == 1`, it blends up to four joint matrices from
  `SkinMatrices[128]` by `Weights` and uses the upper-left 3x3 for normals.
  `SkinMatrices` declaration must stay in sync with `MAX_SKIN_JOINTS` in
  `GltfModel` and the JSON uniform declaration.
- **Fragment shader** (`yasm_gltf.fsh`): samples the base color texture
  (`Sampler0`) and multiplies by the `BaseColor` factor. In `MASK` mode
  (`AlphaMode == 1`) fragments below `AlphaCutoff` are discarded. It then
  fetches the vanilla lightmap from `Sampler2` using `LightCoord` and the
  vanilla overlay texture from `Sampler1` using `OverlayCoord`, mixes the
  overlay RGB over the base color by the overlay alpha, and multiplies by the
  lightmap. The packing matches vanilla:

  ```text
  LightCoord   = blockLight << 4  | skyLight << 20
  OverlayCoord = overlayU | overlayV << 16
  ```

Shader JSON program references must be namespaced (`yasm:yasm_gltf`), and
resource paths must be lowercase; `GltfShaderResourceSmokeTest` guards both.

### Drawing one frame

`YasmGltfRenderer.render` validates the render thread, ensures the shader is
loaded, builds the visible list and queue, and then draws the three passes in
order.

1. **Transform composition.** The base model-view is
   `RenderSystem.getModelViewMatrix() * poseStack.last().pose()`. In 1.21 the
   level renderer keeps the camera view rotation in the global model-view
   matrix rather than in the pose stack, so composing both is required to avoid
   a camera-rotation rendering bug. `poseStack` carries the entity translation,
   body yaw, scale and death tilt.
2. **Per-primitive transform.** Unskinned primitives additionally multiply the
   node's global pose matrix. Skinned primitives keep the base model-view only:
   the transform of the node that instances a skinned mesh is ignored, as
   glTF 2.0 requires.
3. **Material and texture.** If a material is double-sided, face culling is
   disabled; otherwise it is enabled. `Sampler0` is bound to the material's
   texture, or to the white fallback when the primitive has no UVs or its
   texture failed to upload.
4. **Uniforms.** `setDefaultUniforms` supplies `ModelViewMat`/`ProjMat` and the
   projection/window values. `BaseColor`, `AlphaCutoff` and `AlphaMode`
   (`0 = opaque`, `1 = mask`, `2 = blend`) are set from the material. Skinned
   primitives write the zero-padded palette into `SkinMatrices` via
   `SkinningPaletteBuffer` and set `Skinned = 1`; unskinned primitives set
   `Skinned = 0`.
5. **Lightmap and overlay.** The renderer binds the vanilla lightmap with
   `gameRenderer.lightTexture().turnOnLightLayer()` and the overlay texture with
   `gameRenderer.overlayTexture().setupOverlayColor()`, then sets `LightCoord`
   and `OverlayCoord` uniforms. Both are disabled in a `finally` block.
6. **Draw.** The primitive's `VertexBuffer` is bound, `GpuPrimitive.draw()`
   submits `RenderSystem.drawElements` with the real GL mode/index type, and
   the buffer is unbound and the shader cleared.

Render state per pass:

| Pass | Depth test | Depth write | Blending |
|---|---|---|---|
| `OPAQUE` | enabled | enabled | disabled |
| `MASK` | enabled | enabled | disabled (cutoff handled by `discard`) |
| `BLEND` | enabled | disabled | enabled, default blend function |

Every changed GL state is captured with `GlStateBackup` (NeoForge
`RenderSystem.backupGlState`) before drawing and restored with
`RenderSystem.restoreGlState` in `finally`, so YASM leaves the next render stage
untouched. Note that `MASK` already performs its alpha cutoff in YASM's own
shader; the pass is still kept separate so masked geometry is drawn before
blended geometry.

The public render overloads are:

```java
render(instance, poseStack)                              // full-bright, no overlay
render(instance, poseStack, projection)                  // full-bright, no overlay
render(instance, poseStack, packedLight, overlayCoord)   // current projection
render(instance, poseStack, projection, packedLight, overlayCoord)
```

## Entity integration

`GltfModelManager` (client singleton, registered as a resource reload listener
by `ClientModEvents`) connects the renderer to Minecraft:

- `model(location)` loads and caches immutable `GltfModel`s by
  `ResourceLocation`, remembering failures until the next reload.
- `instanceFor(entity)` returns the entity's `ModelInstance`, creating it on
  first use and replacing it if the entity's model ID changes. Instances are
  held in a `WeakHashMap` keyed by entity so unloaded entities do not retain
  runtime state; removed entities are dropped immediately.
- `tick(deltaSeconds)` advances animation playback for every live instance and
  clamps the delta to `0.1s`. `ClientGameEvents` calls it from the client tick
  using the game timer delta in seconds.
- On resource reload the current `YasmGltfRenderer` is closed and a fresh
  renderer/loader is created, clearing all model, failure and instance caches.

`GirlEntityRenderer` is the generic entity renderer for YASM characters:

- It obtains the `ModelInstance` from `GltfModelManager`, applies the entity
  scale, body yaw rotation (`-bodyYaw`) and death tilt, then calls the renderer
  with the entity's `packedLight` and
  `LivingEntityRenderer.getOverlayCoords(entity, 0.0F)`. The hurt/death red
  flash therefore comes from the vanilla overlay texture in `Sampler1`, and
  night darkening comes from the vanilla lightmap in `Sampler2`.
- glTF models are authored with `+Y` up and `+Z` as the front. Minecraft yaw 0
  also faces `+Z`, so no 180-degree correction is applied (unlike vanilla living
  models, whose geometry faces `-Z`). For the same reason the death tilt around
  `Z` uses the opposite sign to vanilla `LivingEntityRenderer.setupRotations`;
  the tilt follows the vanilla formula (`sqrt` curve, clamped to 1.0, 90°).
- The renderer still calls `super.render(...)` afterwards for vanilla entity
  renderer behavior such as name tags; YASM binds glTF textures directly, so
  `getTextureLocation` only supplies a fallback location for code paths that
  query it.

### Debug bone overlay

`command/YasmDebugCommand` registers the client-only command:

```text
/yasmdebug showbones true|false
```

When enabled, `GirlEntityRenderer` calls `render/client/BoneDebugRenderer`.
It draws every skin joint as a colored octahedron from the joint to each child
joint (leaf joints get a short bone along local `+Y`), using a golden-angle
hue per bone and a depth-test-disabled pass so the skeleton stays visible inside
the model. The overlay follows pose, animation, entity scale and death tilt.

### Debug behavior state

`command/YasmDebugCommand` also registers:

```text
/yasmdebug showbehaviorstate true|false
```

When enabled, every `EntityGirl` name tag is rendered (even for unnamed girls)
with the synchronized `BehaviorMode` appended, for example `Example Girl
[FOLLOW]`. The state is color-coded: `FOLLOW` aqua, `STAY` gold and
`AUTONOMOUS` green.

## PS1 rendering configuration

`Ps1RenderConfig` is a record with one option, `nearestFiltering`, and two
presets:

- `Ps1RenderConfig.DEFAULT` — nearest-neighbour textures.
- `Ps1RenderConfig.SOURCE_FILTERING` — use the glTF sampler's filters.

Perspective-correct texture interpolation and the separate opaque, masked and
blended passes are always enabled. There is no affine texture mapping, vertex
snapping, per-vertex lighting or vertex jitter; the "PS1 style" currently comes
from nearest filtering and the custom asset art style. Lighting is the vanilla
world lightmap sampled once per entity, not per-vertex lighting from normals
(the fragment shader currently does not consume `normal0`).

## Current limitations

- No GLB support; only JSON `.gltf` with external buffers/images or `data:` URIs.
- Only `TEXCOORD_0`; materials referencing another texcoord set are rejected.
- No PBR lighting, normal maps, occlusion, emissive or metallic/roughness maps;
  materials use base color factor/texture, alpha mode, cutoff and `doubleSided`.
- Max 128 joints per skin and 4 joint influences per vertex
  (`JOINTS_0`/`WEIGHTS_0`; additional influence sets are ignored).
- Morph targets and animation `weights` channels are ignored.
- One animation clip per instance with no cross-fade/blending or reverse
  playback.
- Runtime textures do not generate mipmaps; mipmapped filters are downgraded.
- Transparent geometry is sorted per primitive, not per triangle.
- `POINTS` primitives and matrix-node TRS animation are not supported.
- `render/player` is a prototype and not connected to the render pipeline.

## Tests

Dependency-free smoke tests live in `tests/java` and run via
`.\gradlew runSmokeTests --offline` (also part of `check`/`build`). They cover
loading/validation, poses and animation sampling, skinning and palettes,
visibility, packing and pass ordering, runtime animation playback, shader
resource integrity (including the lightmap/overlay samplers) and the Blender
example-girl fixture. See [`tests/README.md`](../../../../../../../tests/README.md)
for the full coverage table.

## License

Apache 2.0, same as YASM itself.
