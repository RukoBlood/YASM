# YASM — GLTF Module Implementation Plan

**Status:** In Progress  
**Target:** Minecraft 1.21.1, NeoForge, Java 21  
**Package:** `ru.progrevgoev.yasm.render.gltf`  
**Purpose:** Technical roadmap for implementing the glTF 2.0 model loading, animation, material, visibility, and rendering systems.

---

## 1. Project Goals

Implement a custom glTF 2.0 pipeline for YASM, designed primarily for character models created in Blender.

The system must support:

- Loading character models from glTF 2.0.
- External binary buffers (`.bin`).
- External PNG textures.
- Multiple materials per model.
- Skeletal animations.
- Hiding and showing models, nodes, and materials.
- Custom PS1-style rendering.

The renderer is intentionally not physically based. The goal is a retro PS1-inspired visual style.

### 1.1. Technical Constraints

- Minecraft 1.21.1.
- NeoForge.
- Java 21.
- glTF 2.0.
- jGLTF is used for glTF parsing only.
- Rendering is implemented independently by YASM.
- The loader must remain independent of Minecraft rendering APIs.
- `GltfModel` must remain renderer-independent.
- Prefer permissively licensed dependencies (MIT, BSD, Apache 2.0, ISC).
- Avoid unnecessary rewrites of already working code.

---

## 2. Current Implementation Status

The following functionality has already been implemented.

### 2.1. Model Loading

- [x] Parse JSON `.gltf` files.
- [x] Load external binary buffers.
- [x] Load `data:` URIs.
- [x] Decode vertex positions (`POSITION`).
- [x] Decode normals (`NORMAL`).
- [x] Decode texture coordinates (`TEXCOORD_0`).
- [x] Decode vertex indices.
- [x] Support common glTF accessor component types and normalized attributes.
- [x] Validate accessor formats and indices.

**Not implemented:** GLB support.

GLB is not currently required. External `.gltf`, `.bin`, and PNG files are sufficient for the intended Blender workflow.

### 2.2. Scene Graph

- [x] Read scenes.
- [x] Read nodes.
- [x] Read parent-child relationships.
- [x] Read node mesh references.
- [x] Read node skin references.
- [x] Read node local transforms.
- [x] Read default scene index.
- [x] Preserve TRS and matrix-based node transforms.

### 2.3. Skeletal Data

- [x] Read skins.
- [x] Read joint node indices.
- [x] Read skeleton root node.
- [x] Read inverse bind matrices.
- [x] Decode `JOINTS_0`.
- [x] Decode `WEIGHTS_0`.
- [x] Validate joint indices and vertex attribute counts.

### 2.4. Animation Data

- [x] Read animation clips.
- [x] Read animation channels.
- [x] Read animation samplers.
- [x] Read animation keyframe timestamps.
- [x] Support `translation`.
- [x] Support `rotation`.
- [x] Support `scale`.
- [x] Support `weights` channel parsing where applicable.
- [x] Support `STEP` interpolation.
- [x] Support `LINEAR` interpolation.
- [x] Support `CUBICSPLINE` interpolation.
- [x] Implement linear quaternion interpolation using SLERP.
- [x] Implement cubic Hermite interpolation.

**Important:** Animation clips can be loaded and sampled, and `AnimationController` now provides runtime clip selection and playback. Integration with the entity renderer is still pending.

### 2.5. Existing Supporting Classes

The repository currently contains:

- `GltfModel`
- `GltfModelLoader`
- `GltfAccessorDecoder`
- `GltfAnimationSampler`
- `GltfMaterial`
- `GltfTexture`
- `SkeletonPose`
- `SkinnedPrimitive`
- `SkinningPalette`
- `ModelInstance`
- `ModelVisibility`
- `YasmModelRenderer`
- `AnimationController`
- `MaterialOverrides`

The renderer and animation controller are now implemented. Entity renderer integration and real Blender asset verification remain pending.

### 2.6. Texture Loading

- [x] Read glTF image references.
- [x] Load external PNG images.
- [x] Decode `data:image/png;base64` URIs.
- [x] Read buffer-view-backed images.
- [x] Validate the PNG signature and IHDR dimensions.
- [x] Parse sampler mag/min filter and wrap settings.
- [x] Expose textures through `GltfModel`.
- [x] Associate materials with textures by stable index.

GPU upload and filtering application remain part of Phase 6.

### 2.7. Runtime Pose

- [x] Per-instance mutable node transforms.
- [x] Default pose initialization from model node transforms.
- [x] Animation sampling through `GltfAnimationSampler`.
- [x] Local matrix composition from translation, rotation and scale.
- [x] Topological global transform calculation.
- [x] Skinning matrix calculation from global joint transforms and inverse bind matrices.
- [x] Independent pose instances for the same model.

The pose owns only CPU data. `applyAnimation` restores the model's default transforms before applying a clip, so clips cannot leak unanimated channels into each other. Phase 4 builds GPU-ready skinning data on top of it; actual GPU upload remains Phase 6.

### 2.8. Skinning Data

- [x] Bind primitives to the skin of their instancing node.
- [x] Validate `JOINTS_0` against the skin joint count.
- [x] Normalize `WEIGHTS_0` defensively.
- [x] Provide GPU-ready joint and weight attributes.
- [x] Provide a GPU-ready skinning matrix palette.
- [x] Reference CPU deformation for positions and normals.
- [x] Leave zero-weight vertices in bind pose.
- [x] Render unskinned primitives without deformation.

Skinning matrices and reference-deformed vertices are in model space. glTF 2.0 requires the transform of the node that instances a skinned mesh to be ignored, so the palette must not be multiplied by that transform. Reproducible smoke tests live in `tests/` and run with `gradlew runSmokeTests`.

GPU buffer creation, shader binding and draw submission remain part of Phase 6.

### 2.9. Runtime Visibility

- [x] Model, node and material visibility layers.
- [x] Node visibility inherited by the whole subtree.
- [x] Material visibility independent from node visibility.
- [x] Visibility overrides owned by a per-instance runtime state.
- [x] Renderer-side visibility-filtered draw list.
- [x] Source `GltfModel` data remains immutable.

`ModelInstance` owns one `SkeletonPose`, one `AnimationController` and one `ModelVisibility` per character. `YasmModelRenderer.buildRenderList` traverses the selected scene, skips hidden subtrees and emits only primitives whose model, node and material are all visible. GPU upload and actual draw submission remain Phase 6.

### 2.10. Animation Playback

- [x] Select an animation clip by index or name.
- [x] Start, stop, pause and resume playback.
- [x] Seek to an explicit playback time.
- [x] Adjust playback speed.
- [x] Loop or play once.
- [x] Detect non-looping completion.
- [x] Update the per-instance runtime skeleton pose.
- [x] Independent playback per `ModelInstance`.

Playback state is owned by `AnimationController`, one per `ModelInstance`. It drives the instance's `SkeletonPose` and performs no GPU work. Playback is covered by in-repository smoke tests; no Blender-exported animated asset has been tested in game yet.

---

## 3. Required Implementation

## Phase 1 — Material System

**Priority:** High  
**Status:** Implemented (parsing complete; renderer integration pending)

Create a material representation suitable for the PS1-style renderer.

### Requirements

- [x] Create a `GltfMaterial` data structure.
- [x] Read material definitions from glTF.
- [x] Read material names.
- [x] Read base color texture references.
- [x] Read base color factors.
- [x] Read alpha mode.
- [x] Read alpha cutoff.
- [x] Read double-sided setting.
- [x] Associate materials with mesh primitives.
- [x] Preserve material indices or stable identifiers.
- [x] Handle primitives without an explicitly assigned material.

### Supported Material Properties

| Property | Required | Description |
|---|---|---|
| Base Color Texture | Yes | Main PNG texture |
| Base Color Factor | Yes | RGBA multiplier |
| Alpha Mode | Yes | OPAQUE, MASK, BLEND |
| Alpha Cutoff | Yes | Used by MASK |
| Double Sided | Yes | Disable back-face culling when needed |

### Out of Scope

Do not implement PBR material features:

- Metallic factor.
- Roughness factor.
- Metallic-roughness textures.
- Normal maps.
- Ambient occlusion maps.
- Emissive maps.
- Image-based lighting.
- Environment reflections.

### Acceptance Criteria

- A model with multiple materials loads correctly.
- Every primitive references the correct material.
- Material properties are available to the renderer.
- Missing optional material properties use sensible glTF defaults.

---

## Phase 2 — Texture Loading

**Priority:** High  
**Status:** Implemented (data loading complete; GPU upload pending)

Implement loading and management of textures referenced by glTF materials.

### Requirements

- [x] Read glTF image references.
- [x] Support external PNG files.
- [x] Support image data URIs if practical.
- [x] Resolve texture references through glTF texture and image objects.
- [x] Load PNG image data.
- [x] Associate loaded textures with materials.
- [x] Handle texture resource lifetime.
- [x] Avoid duplicate GPU uploads for shared textures.
- [x] Handle missing or invalid texture references gracefully.

### Rendering Requirements

- [x] Support nearest-neighbor filtering.
- [x] Allow texture filtering settings to be configured.
- [x] Ensure textures can be used by the custom renderer.

**Note:** Texture loading and GPU texture creation should remain separate responsibilities. The loader should not depend on Minecraft's rendering APIs.

### Acceptance Criteria

- External PNG textures load successfully.
- Multiple materials can reference the same texture.
- Texture resources are released appropriately.
- Textures can be passed to the renderer without coupling the loader to GPU APIs.

**Implementation note:** PNG bytes are read while the staged temporary directory still exists, because the loader deletes it after parsing. PNG width, height and signature are validated with plain Java; no Minecraft rendering API is used. Missing, oversized, non-PNG or malformed textures fail the load with a descriptive `IOException`. Sampler filter and wrap settings are parsed and exposed through `GltfTexture`; applying them to the GPU belongs to Phase 6.

---

## Phase 3 — Skeletal Pose Evaluation

**Priority:** High  
**Status:** Implemented (runtime pose and skinning matrices; renderer integration pending)

Implement runtime evaluation of skeletal animation.

The existing loader and sampler provide the necessary animation data. The missing part is converting sampled animation values into a complete animated skeleton pose.

### Requirements

- [x] Create a runtime pose representation.
- [x] Initialize the pose from the model's default node transforms.
- [x] Sample animation channels at the current animation time.
- [x] Apply sampled translation values.
- [x] Apply sampled rotation values.
- [x] Apply sampled scale values.
- [x] Recalculate affected local transforms.
- [x] Calculate global node transforms.
- [x] Calculate global joint transforms.
- [x] Support multiple independent skeleton instances.
- [x] Avoid modifying the original immutable `GltfModel` data.

### Matrix Calculations

For each joint, calculate its skinning matrix using the joint's global transform and its inverse bind matrix.

Conceptually:

`SkinningMatrix = GlobalJointTransform * InverseBindMatrix`

The exact matrix conventions and multiplication order must be consistent throughout the implementation.

### Acceptance Criteria

- An animation can modify the runtime pose.
- Parent-child transformations propagate correctly.
- Joint global transforms are calculated correctly.
- The original model data remains unchanged.
- Multiple instances of the same model can have different poses.

**Implementation note:** `SkeletonPose` stores node translation/rotation/scale, local and global matrices, and per-skin skinning matrices in column-major order. Matrix-transform nodes are treated as fixed local matrices. Animation channels targeting `weights` are ignored because morph targets are out of scope. `applyAnimation` first validates and samples every channel, then restores the model's default transforms and applies the clip, so switching clips cannot leak stale values from channels the new clip does not animate; a failed clip leaves the previous pose unchanged. Matrix transforms whose finite `double` values do not fit into a finite `float` are rejected. Rebuilding a pose recomputes all local matrices and propagates global transforms in parent-before-child order; the source `GltfModel` is never modified.

---

## Phase 4 — GPU Skinning

**Priority:** High  
**Status:** Implemented (skinning data and reference deformation; GPU upload pending)

Implement skeletal deformation of mesh geometry.

### Requirements

- [x] Provide skinning matrices to the renderer.
- [x] Use `JOINTS_0` to identify influencing joints.
- [x] Use `WEIGHTS_0` to determine joint influence.
- [x] Apply skinning to vertex positions.
- [x] Apply appropriate transformations to vertex normals.
- [x] Support the supported vertex joint influence count.
- [x] Handle unskinned primitives.
- [x] Handle vertices with zero total skinning weight safely.

### Implementation Notes

GPU skinning is the intended final solution.

CPU skinning may be implemented temporarily for testing or debugging, but should not become a permanent requirement unless there is a clear reason.

### Acceptance Criteria

- Skeletal animation visibly deforms the model.
- Vertices follow the correct joints.
- Meshes with multiple primitives can be skinned.
- Unskinned geometry still renders normally.

**Implementation note:** `SkinnedPrimitive` binds a primitive to the skin of the node that instances it, validates every `JOINTS_0` index against the skin joint count and normalizes `WEIGHTS_0` defensively. `SkinningPalette` snapshots the column-major matrices produced by `SkeletonPose` and can copy them into a uniform buffer. The reference path deforms positions with a four-influence blend, transforms normals with the upper-left 3x3 part of the blended matrix and re-normalizes them, leaves zero-weight vertices in bind pose and copies unskinned primitives unchanged. A GPU vertex shader must implement the same formula. Skinning matrices and deformed vertices are in model space: the transform of the node that instances a skinned mesh is deliberately excluded, as required by glTF 2.0. Actual buffer creation, shader binding and draw submission remain Phase 6 work because the renderer does not exist yet.

---

## Phase 5 — Visibility System

**Priority:** Medium  
**Status:** Implemented (CPU visibility and renderer draw-list integration; GPU draw submission remains Phase 6)

`MaterialOverrides` now stores named material/group overrides inside `ModelVisibility`. `ModelInstance` owns one visibility state per character, and `YasmModelRenderer.buildRenderList` applies it before Phase 6 uploads and draws anything.

### Required Visibility Levels

#### Model Visibility

- [x] Hide the entire model.
- [x] Show the entire model.
- [x] Preserve other visibility overrides when toggling model visibility.

#### Node Visibility

- [x] Hide individual nodes.
- [x] Show individual nodes.
- [x] Handle child nodes appropriately.
- [x] Allow individual body parts or clothing parts to be hidden independently.

#### Material Visibility

- [x] Hide all primitives using a specified material.
- [x] Show all primitives using a specified material.
- [x] Ensure material visibility does not replace node visibility.

### Important Design Requirement

Node visibility and material visibility must be independent.

For example, hiding a material may hide several different body parts that share the same material. Hiding a node should only affect the selected node and its intended subtree.

The implementation must define and consistently apply visibility inheritance rules.

### Inheritance Rules

1. Model visibility has the highest priority. A hidden model renders no primitives, but node and material overrides are retained.
2. A node is effectively visible only when the model, the node itself and every ancestor are visible. Showing a child does not cancel a hidden parent; clear the parent override instead.
3. Material visibility is an independent layer. A primitive is visible only when its node is effectively visible and its material is visible.
4. Material overrides may be addressed by material index, material name or logical group. An index override is more specific and wins over a name override.
5. Visibility is runtime state. It never removes primitives, changes node lists or mutates `GltfModel`.

### Acceptance Criteria

- [x] Entire models can be hidden and shown.
- [x] Individual model parts can be hidden and shown.
- [x] Materials can be hidden and shown.
- [x] Multiple visibility overrides can coexist.
- [x] Visibility changes do not modify the original model data.

**Implementation note:** `ModelVisibility` resolves node visibility by walking the `parentIndex` chain, detects cycles and invalid parent indices, and keeps model/node/material overrides in separate maps. `MaterialOverrides` remains the named material/group store; index overrides live next to it. `ModelInstance` couples a model with its own `SkeletonPose` and `ModelVisibility`, rejecting poses or visibility states that belong to another model. `YasmModelRenderer.buildRenderList` uses the default scene (scene 0 when the asset does not declare one, or every root node when the model has no scenes), traverses depth-first in source order, skips hidden subtrees and returns the primitives that Phase 6 will upload and draw. Phase 5 tests cover model toggling, subtree inheritance, material/node independence, multiple instances, scene selection and invalid indices.

---

## Phase 6 — PS1-Style Renderer

**Priority:** High  
**Status:** Implemented (GPU backend complete; entity/model loading wiring and real Blender asset verification pending)

Implement the custom renderer responsible for GPU resource management and draw submission.

`YasmModelRenderer` remains the renderer-independent traversal and material-classification layer; the client-only `YasmGltfRenderer` owns GPU upload and draw submission. Neither class parses glTF.

### Requirements

#### Geometry

- [x] Upload vertex positions.
- [x] Upload normals.
- [x] Upload UV coordinates.
- [x] Upload indices.
- [x] Support multiple primitives.
- [x] Support multiple materials.
- [x] Manage GPU buffer lifetime.

#### Materials and Textures

- [x] Bind the correct material for each primitive.
- [x] Bind the correct texture.
- [x] Apply base color factor.
- [x] Handle opaque materials.
- [x] Handle masked materials.
- [x] Handle blended materials.
- [x] Respect double-sided materials.

#### Animation

- [x] Receive skinning matrices.
- [x] Apply GPU skinning.
- [x] Render animated geometry.

#### Visibility

- [x] Respect model visibility.
- [x] Respect node visibility.
- [x] Respect material visibility.

#### PS1-Style Features

- [x] Nearest-neighbor texture filtering.
- [x] Perspective-correct texture coordinate interpolation (no affine texture mapping).
- [x] Retro-style rendering configuration.
- [x] Separate opaque and transparent rendering passes.

### Acceptance Criteria

- Static models render correctly.
- Models with multiple materials render correctly.
- Textures render correctly.
- Animated models render correctly.
- Visibility overrides work correctly.
- Renderer does not perform glTF parsing.

**Implementation note:** `PackedPrimitive` and `PrimitivePacker` convert immutable model primitives into a GPU-friendly layout without Minecraft classes: positions stay floats, normals are normalized and quantized to signed bytes, UVs stay floats, weights are normalized per vertex, joint influences stay floats, non-indexed primitives receive sequential indices and `LINE_LOOP` is expanded to a line list. `POINTS` primitives are rejected because the PS1 pipeline draws triangles and lines only.

`RenderPass`, `MaterialBinding`, `QueuedPrimitive`, `QueuedFrame` and `RenderQueue` classify visible primitives into opaque, masked and blended passes and sort each pass by texture, material and source order. This logic has no graphics context and is covered by `Phase6SmokeTest`.

The client-only backend lives under `ru.progrevgoev.yasm.render.client`:

- `GltfVertexFormat` registers custom float UV elements for four joint indices and four weights; the layout is position, UV0, normalized byte normal, one padding byte, joints and weights.
- `GpuPrimitive` uploads one vertex buffer and one index buffer through `VertexBuffer` and supports every glTF primitive mode except points. Draws use the primitive's real OpenGL mode (`GL_TRIANGLES`, `GL_TRIANGLE_STRIP`, `GL_TRIANGLE_FAN`, `GL_LINES`, `GL_LINE_STRIP`), because Minecraft's `VertexFormat.Mode.LINES` is a quad-expansion mode intended for the vanilla line shader.
- `GpuTexture` uploads PNG bytes through `DynamicTexture`, validates the decoded size against the loader's IHDR dimensions, applies nearest or source sampler filters and wrap modes, and releases the GL texture on close.
- `GpuModel` uploads all textures and primitives of one immutable `GltfModel` once and shares them across instances. Individual upload failures are logged and skip only the affected resource.
- `YasmGltfRenderer` builds the visible list, classifies passes, resolves materials, binds textures and submits draws. Opaque and masked passes write depth; blended geometry is drawn last with depth writes disabled. Render state is restored in a `finally` block so a failed draw cannot leak blend or depth settings into later rendering.
- `YasmShaderRegistration` registers `yasm_gltf` through `RegisterShadersEvent`; the vertex shader performs four-influence GPU skinning with a 128-joint matrix array and the fragment shader applies base color, mask cutoff and blending.
- Skinned primitives use model-space `globalJoint * inverseBind` palettes and deliberately ignore the transform of the node that instances the mesh, as required by glTF 2.0. Unskinned primitives use the node's global pose transform.
- `Ps1RenderConfig` selects nearest-neighbour filtering (the default) or the source sampler filters. GLSL's default perspective-correct interpolation is used; affine texture mapping is not implemented.

**Not done in this phase:** no entity renderer or runtime model-loading manager is wired yet, no Blender-exported model with real textures or skeletal animation has been tested, transparent geometry is not depth-sorted, mipmaps are not generated, normal transformation under non-uniform scale uses the upper-left 3x3 approximation, and skins with more than 128 joints are rejected at draw time with a logged error rather than falling back to CPU skinning.

---

## Phase 7 — Animation Controller

**Priority:** Medium  
**Status:** Implemented (runtime playback and pose updates; entity integration and real-asset verification pending)

Implement runtime animation playback.

The initial implementation should remain deliberately simple.

### Required Features

- [x] Select an animation clip.
- [x] Start playback.
- [x] Stop playback.
- [x] Pause playback.
- [x] Resume playback.
- [x] Set playback time.
- [x] Set playback speed.
- [x] Support looping.
- [x] Support non-looping playback.
- [x] Detect animation completion.
- [x] Update the runtime skeleton pose.

### Out of Scope for Initial Implementation

- Complex animation state machines.
- Blend trees.
- Multi-layer animation blending.
- Advanced cross-fading.
- Procedural animation systems.

Cross-fading can be added later if gameplay requires it.

### Acceptance Criteria

- A character can play an animation.
- An animation can be stopped and restarted.
- Looping works correctly.
- Playback speed can be changed.
- Animation updates the runtime skeleton pose.

**Implementation note:** `AnimationController` owns the playback state for one `SkeletonPose` and is created automatically by `ModelInstance`. Selecting a clip resets its playback time to zero, stops playback and restores the model's default pose; `play()` starts the selected clip from the beginning and samples its first frame. `stop()` also restores the default pose, while `pause()` freezes the current frame and `resume()` continues from it.

Clip duration is the largest timestamp across all of the clip's channels, so channels with different lengths are handled correctly. Looping is enabled by default and wraps playback time modulo the duration. A non-looping clip stops at its last keyframe and enters `AnimationController.State.FINISHED`; `isFinished()` reports completion until the clip is restarted, stopped or seeked back. A clip with zero duration (a single keyframe or no channels) finishes immediately when non-looping and stays on its only frame when looping. Playback speed must be finite and non-negative; reverse playback is deliberately unsupported.

`update(deltaSeconds)` rejects non-finite or negative deltas, advances time by `deltaSeconds * speed` and resamples the pose, returning whether the pose changed. Seeking clamps to `[0, duration]` and samples immediately. The controller never mutates the shared `GltfModel`, so every `ModelInstance` can play a different clip independently. `Phase7SmokeTest` covers selection, durations, play/pause/resume/stop, restart, seeking, speed, looping, completion, zero-duration clips and per-instance independence.

**Not done in this phase:** cross-fading, blend trees, animation state machines, layered playback, reverse playback and entity renderer integration.

---

## 4. Explicitly Out of Scope

The following features are not planned.

| Feature | Decision |
|---|---|
| Shape Keys | Not required |
| Morph Targets | Not required |
| Facial blend shapes | Not required |
| PBR rendering | Not required |
| Metallic/Roughness | Not required |
| Normal Mapping | Not required |
| Ambient Occlusion | Not required |
| Emissive Mapping | Not required |
| Environment Mapping | Not required |
| Advanced Animation Blending | Not required initially |
| GLB Support | Optional future feature |

Do not implement these features unless the project requirements change.

---

## 5. Recommended Implementation Order

The recommended development sequence is:

1. Material data structures and glTF material parsing.
2. Texture loading and resource management.
3. Runtime skeletal pose evaluation.
4. Skinning matrix calculation.
5. GPU skinning.
6. Model, node, and material visibility.
7. PS1-style renderer integration.
8. Animation controller.
9. Integration testing and optimization.

The order may be adjusted when architectural dependencies require it, but each phase should remain independently understandable and testable.

---

## 6. Architectural Rules

All future implementations must follow these rules.

### Loader

`GltfModelLoader` is responsible for reading glTF files and converting them into YASM model data.

It must not:

- Create GPU buffers.
- Create Minecraft render resources.
- Submit draw calls.
- Manage animation playback.

### Model Data

`GltfModel` and related data structures represent loaded model data.

They should remain independent of runtime rendering state.

Avoid storing mutable per-character animation state inside shared model data.

### Runtime Instance

A runtime model instance should own mutable state such as:

- Current animation.
- Current animation time.
- Runtime node pose.
- Skinning matrices.
- Visibility overrides.

Different characters using the same model must be able to animate independently.

### Animation System

The animation system evaluates animation data and updates runtime pose state.

It should not be responsible for GPU resource management.

### Renderer

`YasmModelRenderer` owns GPU resources and draw submission.

It consumes model data, runtime pose, material data, textures, and visibility state.

It should not parse glTF files.

### Code Quality

- Prefer small, focused changes.
- Do not rewrite working systems without a concrete reason.
- Preserve existing public APIs unless changes are necessary.
- Validate array sizes, indices, and matrix dimensions.
- Handle malformed model data gracefully.
- Avoid introducing unnecessary dependencies.
- Do not claim a build succeeds unless it has actually been tested.

---

## 7. Integration Testing Checklist

A complete implementation must be tested using Blender-exported models.

### Model Loading

- [ ] Simple static character.
- [ ] Character with multiple meshes.
- [ ] Character with multiple materials.
- [ ] Character with external PNG textures.
- [ ] Character with external `.bin` buffers.
- [ ] Character with multiple scenes or nodes.

### Materials

- [ ] Multiple materials render correctly.
- [ ] Shared textures work.
- [ ] Base color factors work.
- [ ] OPAQUE materials work.
- [ ] MASK materials work.
- [ ] BLEND materials work.
- [ ] Double-sided materials work.

### Animation

- [ ] Basic skeletal animation.
- [ ] Multiple joints.
- [ ] Parent-child joint hierarchy.
- [ ] Translation animation.
- [ ] Rotation animation.
- [ ] Scale animation.
- [ ] STEP interpolation.
- [ ] LINEAR interpolation.
- [ ] CUBICSPLINE interpolation.
- [ ] Looping playback.
- [ ] Multiple instances of the same animated model.

### Visibility

- [ ] Hide entire model.
- [ ] Hide individual node.
- [ ] Hide node subtree.
- [ ] Hide individual material.
- [ ] Restore visibility.
- [ ] Combine multiple visibility overrides.

### Rendering

- [ ] Static model rendering.
- [ ] Animated model rendering.
- [ ] Multiple materials.
- [ ] Multiple textures.
- [ ] Transparent materials.
- [ ] Nearest-neighbor filtering.
- [ ] Perspective-correct texture mapping without affine warping.

---

## 8. Definition of Done

The YASM glTF module is considered functionally complete when:

1. Blender-exported glTF character models load successfully.
2. External PNG textures load successfully.
3. Models with multiple materials render correctly.
4. Skeletal animations can be played at runtime.
5. Skinning correctly deforms the character geometry.
6. Entire models can be hidden and shown.
7. Individual nodes and materials can be hidden and shown.
8. The renderer supports the intended PS1-style visual features.
9. Multiple instances of the same model can maintain independent animation and visibility state.
10. The implementation works in the target Minecraft and NeoForge environment.

---

## 9. Implementation Log

### 2026-11-26 — Phase 1: Material System

Implemented material parsing and wired it into the immutable model data.

- Added `GltfMaterial` with name, base color factor, base color texture index and texcoord set, alpha mode, alpha cutoff, and double-sided flag.
- Extended `GltfModel` with a materials list and `Primitive.materialIndex()`; the legacy constructors are preserved. Material indices are validated against the material list.
- Updated `GltfModelLoader` to read `PbrMaterialModel` data:
  - base color factor defaults to `1, 1, 1, 1`;
  - base color texture index defaults to `-1` when absent;
  - only `TEXCOORD_0` is accepted for the base color texture;
  - alpha mode defaults to `OPAQUE`, alpha cutoff defaults to `0.5`;
  - `doubleSided` defaults to `false`.
- Primitives without a material keep `materialIndex = -1` and the `"default"` slot.
- Fixed and applied `gltf-phase1-material-system.patch`: the loader hunks had no context lines and stale offsets, so `git apply` rejected them. The patch was later removed as obsolete.
- Verified with `gradlew compileJava` — build successful.

**Not done in this phase:** texture bytes are not loaded yet (Phase 2); the renderer does not consume material data yet (Phase 6); no Blender-exported model has been tested yet.

### 2026-11-26 — Phase 2: Texture Loading

Implemented PNG texture loading and exposed sampler settings.

- Added `GltfTexture` with name, MIME type, encoded PNG bytes, width/height, mag/min filter and wrap modes.
- Extended `GltfModel` with a textures list and a `textures()` accessor; the legacy constructors are preserved. Material texture indices are validated against the texture list.
- Updated `GltfModelLoader`:
  - reads external images from the staged temporary directory before it is deleted;
  - reads inline images supplied as `bufferView` data through `ImageModel.getImageData()`;
  - decodes `data:image/png;base64,...` URIs;
  - validates the PNG signature and IHDR chunk, extracts width/height, and rejects non-PNG or oversized images;
  - parses glTF sampler mag/min filters and wrap modes;
  - reuses one `GltfTexture` per source texture, so materials sharing a texture also share one object.
- Shared the relative-URI validation between dependency staging and image loading.
- Guarded against jGLTF's `DefaultImageModel#getImageData()` `NullPointerException` when an image has neither inline data nor a buffer view.
- Verified with `gradlew build` and a reflection-based smoke test covering PNG dimensions, data URIs, inline buffer views, external files and path-escape rejection — all passed.

**Not done in this phase:** GPU texture creation, filtering application and upload caching are still Phase 6 work; no Blender-exported model with real PNGs has been tested yet.

### 2026-11-26 — Phase 3: Skeletal Pose Evaluation

Implemented runtime pose evaluation and skinning matrix calculation.

- Added `SkeletonPose`, a mutable per-instance runtime pose that owns node translation/rotation/scale, local matrices, global matrices and per-skin skinning matrices.
- The pose is initialized from the model's default node transforms; matrix-transform nodes keep their fixed local matrix.
- Animation channels are sampled through `GltfAnimationSampler`; translation, rotation and scale channels update the pose. Morph `weights` channels are ignored because morph targets are out of scope.
- Local matrices are composed as `T * R * S` in column-major order.
- Global transforms are propagated in parent-before-child order, so parent rotation, translation and scale affect children correctly.
- Skinning matrices are calculated as `globalJointTransform * inverseBindMatrix`.
- Multiple `SkeletonPose` instances can be created from one model and animated independently; the source `GltfModel` data is never modified.
- Invalid animation node indices, non-finite times, matrix-node animation and cyclic node hierarchies fail with descriptive exceptions.
- Verified with `gradlew build` and a hand-built model smoke test covering default pose, hierarchy propagation, rotation, animation sampling, reset, independent instances, matrix nodes, skinning matrices and invalid inputs — all passed.

**Not done in this phase:** skinning matrices are not uploaded to the GPU yet (Phase 4); animation playback timing, looping and cross-fades remain Phase 7 work; no Blender-exported animated model has been tested yet.

### 2026-11-26 — Phase 4: GPU Skinning Data

Implemented the renderer-independent half of skeletal mesh deformation.

- Added `SkinningPalette`, an immutable GPU-ready snapshot of one skin's matrices. Matrices stay column-major, sixteen floats per joint, in source `joints` order, and can be copied directly into a uniform buffer.
- Added `SkinnedPrimitive`, which binds one primitive to the skin of the node that instances it:
  - validates the node's skin index;
  - requires `JOINTS_0`/`WEIGHTS_0` when the node references a skin;
  - validates every joint index against the skin joint count;
  - normalizes `WEIGHTS_0` defensively, keeping zero-weight vertices at zero.
- Added GPU-ready attribute packing: four joint indices per vertex as unsigned bytes when they fit, otherwise unsigned shorts; four normalized weights per vertex.
- Added a reference deformation path for positions and normals:
  - positions use a four-influence blend of `skinningMatrix * bindPosition`;
  - normals use the upper-left 3x3 part of the blended matrix and are re-normalized;
  - zero-weight vertices remain in bind pose;
  - unskinned primitives are copied unchanged.
- Added `SkinnedPrimitive.unskinned(...)` for primitives that must ignore skinning even if attributes exist.
- Invalid skin indices, missing skin attributes, out-of-range joints and malformed palettes fail with descriptive exceptions.
- Verified with `gradlew build` and a hand-built smoke test covering unskinned copies, translation and blended weights, weight normalization, zero weights, normal rotation, palette snapshot/copy, byte and short joint packing, multiple independent skins and invalid bindings — all passed.

**Not done in this phase:** actual GPU buffer creation, shader binding and draw submission remain Phase 6 work because `YasmModelRenderer` is still a stub. No Blender-exported skinned model has been tested yet.

### 2026-12-01 — Audit Fixes and In-Repository Smoke Tests

Reconciled `GLTF-Implementation-Notes.md` with the current Phase 3/4 code.

- `SkeletonPose.applyAnimation` now validates and samples every channel before restoring the model's default transforms and applying the clip. Switching clips no longer leaks translation/rotation/scale values from channels that the new clip does not animate, and a malformed clip leaves the previous pose intact.
- `SkeletonPose` now rejects matrix transforms whose finite `double` values do not fit into a finite `float` instead of silently producing `Infinity`.
- Documented the skinning-space contract: `globalJointTransform * inverseBindMatrix` produces model-space matrices, and the transform of the node that instances a skinned mesh is ignored, as required by glTF 2.0. `SkeletonPose`, `SkinningPalette`, `SkinnedPrimitive` and this plan now state the same rule.
- Documented that normal transformation uses the upper-left 3x3 part of the blended matrix; this is exact for rigid transforms and an intentional approximation under non-uniform scale.
- Moved the Phase 2/3/4 smoke tests into `tests/` and added `gradlew runSmokeTests` (plain `main` methods, no JUnit dependency). Added regressions for clip switching, failed-animation atomicity, float overflow and skinned mesh node transform handling.
- Verified with `gradlew runSmokeTests --offline` and `gradlew build --offline`.

**Not done in this phase:** inverse-transpose normal transformation for non-uniform scale, GPU buffer creation and renderer integration remain future work.

### 2026-12-01 — Phase 5: Visibility System

Implemented renderer-independent runtime visibility and wired it into the renderer's draw-list assembly.

- Added `ModelVisibility`, which owns model, node and material overrides for one model instance:
  - model visibility has the highest priority and preserves node/material overrides when toggled;
  - node visibility is inherited through the `parentIndex` chain, so hiding a node hides its whole subtree and showing a child cannot override a hidden parent;
  - material visibility is an independent layer, addressed by material index, material name or logical group; an index override wins over a name override;
  - invalid indices, parent cycles and invalid parent indices fail with descriptive exceptions.
- Extended `MaterialOverrides` with `hasOverride`, `remove`, `snapshot` and key validation while preserving the existing `setVisible` / `isVisible` / `clear` API.
- Added `ModelInstance`, the runtime owner of a shared `GltfModel`, one `SkeletonPose` and one `ModelVisibility`. It rejects poses or visibility states created for a different model.
- Added `YasmModelRenderer.buildRenderList(ModelInstance)`, which traverses the default scene (scene 0 when absent, or every root node when the model has no scenes), skips hidden subtrees and returns only visible primitives. Phase 6 will upload and draw this list.
- Visibility never mutates `GltfModel`; multiple instances of one model keep independent overrides and poses.
- Added `Phase5SmokeTest` covering model toggling, subtree inheritance, material/node independence, multiple instances, scene selection, duplicate roots, invalid indices, cycles and model immutability.
- Verified with `gradlew runSmokeTests --offline` and `gradlew build --offline`.

**Not done in this phase:** actual GPU draw submission, per-material render passes and PS1-style visibility-dependent effects remain Phase 6 work. No Blender-exported model has been tested yet.

### 2026-12-01 — Phase 6: PS1-Style Renderer

Implemented the renderer-independent packing/pass layer and the client-only GPU backend.

- Added `PackedPrimitive` and `PrimitivePacker`, which convert validated model primitives into a fixed GPU layout, normalize normals and weights, generate sequential indices for non-indexed primitives, expand line loops into complete line-list segments (including the closing edge) and reject points.
- Added `RenderPass`, `MaterialBinding`, `QueuedPrimitive`, `QueuedFrame` and `RenderQueue`; visible primitives are split into opaque, masked and blended passes and sorted by texture, material and source order.
- Added the client-only GPU backend:
  - `GltfVertexFormat` with custom joint/weight vertex elements;
  - `GpuPrimitive` for vertex and index buffer upload and draw;
  - `GpuTexture` for PNG upload, sampler filters and wrap modes;
  - `GpuModel` for per-model texture/primitive caching shared across instances;
  - `YasmGltfRenderer` for material binding, pass state, visibility filtering and draw submission;
  - `YasmShaderRegistration` and `YasmShaders` for the `yasm_gltf` program.
- Added `yasm_gltf.vsh`, `yasm_gltf.fsh` and `yasm_gltf.json`:
  - four-influence GPU skinning with a 128-joint matrix array;
  - base-color factor, alpha cutoff and alpha-mode handling;
  - mask discard and standard alpha blending;
  - nearest-neighbour sampling as the default retro configuration.
- Opaque and masked geometry write depth; blended geometry is drawn last with depth writes disabled.
- Skinned palettes remain model-space `globalJoint * inverseBind`; the transform of the node that instances a skinned mesh is ignored. Unskinned geometry uses the node pose transform.
- Added `SkinningPaletteBuffer` to pad palettes to the shader's fixed uniform array and reject oversized skins.
- Added `Phase6SmokeTest` covering packing, primitive modes, material bindings, pass separation, palette padding, skinning palette matrices and `Ps1RenderConfig`.
- Verified with `gradlew runSmokeTests --offline` and `gradlew build --offline`.

**Not done in this phase:** entity renderer/model loading integration, real Blender asset verification, transparent depth sorting, mipmap generation, inverse-transpose normal transformation and a CPU fallback for skins above 128 joints.

### 2026-12-01 — Phase 7: Animation Controller

Implemented runtime animation playback for per-instance poses.

- Replaced the `AnimationController` stub with a stateful controller that selects clips by index or name and exposes `play`, `stop`, `pause`, `resume`, `setTime`, `setSpeed`, `setLooping` and `update`.
- Clip duration is derived from the largest timestamp across all channels, so channels of different lengths are handled correctly.
- Looping wraps playback time modulo the duration and is enabled by default. Non-looping playback clamps to the final frame and enters `FINISHED`, which `isFinished()` reports.
- Zero-duration clips finish immediately when non-looping and remain on their only frame when looping.
- Seeking clamps to `[0, duration]` and resamples the pose immediately; seeking back from `FINISHED` pauses the controller.
- Playback speed must be finite and non-negative; `update` rejects non-finite or negative deltas.
- `ModelInstance` now owns one `AnimationController` for its `SkeletonPose` and exposes `updateAnimation(float)`.
- Replaced the stub with the full implementation and added `Phase7SmokeTest` covering selection, durations, play/pause/resume/stop, restart, seeking, speed, looping, completion, zero-duration clips and independent instances.
- Verified with `gradlew runSmokeTests --offline` and `gradlew build --offline`.

**Not done in this phase:** cross-fading, blend trees, animation state machines, layered playback, reverse playback and entity renderer integration. No Blender-exported animated asset has been tested in game yet.

---

**Development principle:** Implement only what YASM needs. The goal is a reliable, focused glTF pipeline for character models and basic skeletal animations, not a complete general-purpose glTF engine.
