# YASM glTF Audit — 2026-12-05

**Repository:** [RukoBlood/YASM](https://github.com/RukoBlood/YASM)  
**Reviewed branch:** `master`  
**Review type:** Static source and test inspection  
**Target environment:** Minecraft 1.21.1, NeoForge, Java 21

## 1. Executive Summary

The glTF subsystem has progressed well beyond a parser prototype. The repository contains a meaningful data model, scene traversal, animation sampling and runtime pose code, visibility overrides, primitive packing, a client-side GPU renderer, and dependency-free smoke tests.

The main concern is now **end-to-end integration**. The custom renderer exists, but the registered entity renderers are still placeholders and do not call it. Consequently, the presence of the rendering and animation subsystems does not yet demonstrate that a YASM character can be loaded, animated, and rendered in the actual Minecraft entity pipeline.

There are also several correctness and robustness issues worth addressing before relying on arbitrary Blender exports, especially transparent primitive ordering, glTF sampler defaults, and validation of the GPU skinning limit.

### Findings by priority

| Priority | Finding | Impact |
|---|---|---|
| P0 — Critical | GLTF renderer is not connected to the registered entity renderers | Characters cannot use the custom GLTF pipeline through the current entity render path |
| P1 — High | BLEND primitives are sorted by material/source order instead of camera depth | Incorrect alpha compositing for overlapping transparent geometry |
| P1 — High | The 128-joint shader limit is enforced only during drawing | Oversized skins fail late and may cause individual primitives to be skipped |
| P1 — High | Renderer resets OpenGL state to assumed defaults instead of restoring previous state | Can interfere with Minecraft or other renderers |
| P2 — Medium | Unspecified glTF sampler filters fall back to NEAREST | Default glTF texture sampling differs from the specification when PS1 filtering is disabled |
| P2 — Medium | TEXCOORD validation accepts signed normalized integer formats | Invalid glTF accessor formats are accepted |
| P2 — Medium | Visibility traversal repeatedly walks ancestors and allocates a set | Avoidable per-frame CPU work |
| P2 — Medium | Smoke tests are compiled by `check`, but not executed by it | Regressions can pass the normal verification task |
| P2 — Medium | Runtime artifacts are tracked despite ignore rules | Repository noise, large diffs, and accidental inclusion of local state |
| P3 — Low | Skinned normals use the direct upper-left matrix transform | Not currently visible without normal-based lighting, but mathematically incomplete |

The priorities indicate recommended order, not a claim that every issue blocks all development.

---

## 2. Critical Findings

### 2.1. The GLTF renderer is not integrated into entity rendering

**Priority:** P0 — Critical

**Relevant files:**
- `src/main/java/ru/progrevgoev/yasm/client/ClientModEvents.java`
- `src/main/java/ru/progrevgoev/yasm/render/client/YasmGltfRenderer.java`
- `src/main/java/ru/progrevgoev/yasm/render/instance/ModelInstance.java`

The entity renderers registered in `ClientModEvents` are currently placeholder implementations:

- `ExampleGirlRenderer` extends `EntityRenderer<EntityExampleGirl>`.
- `AliceRenderer` extends `EntityRenderer<EntityAlice>`.
- Both only return Minecraft's `unknown_pack.png` texture.
- Neither renderer invokes `YasmGltfRenderer.render(...)`.
- The registered renderers do not load a GLTF model or own a runtime `ModelInstance`.

The custom renderer is therefore present as a subsystem, but the actual entity rendering path does not use it.

**Why this matters**

A renderer that is never called by a real entity renderer cannot display a character in-game. Similarly, a working animation controller or skinning palette does not prove that the entity's render tick updates and submits the corresponding pose.

**Suggested fix**

Introduce a client-side model/resource manager responsible for:

1. Resolving a model identifier to a loaded `GltfModel`.
2. Creating and retaining GPU renderer resources on the render thread.
3. Creating one independent `ModelInstance` per entity instance.
4. Releasing GPU resources on resource reload or manager shutdown.
5. Exposing a predictable lookup API to entity renderers.

Then replace the placeholder entity renderers with renderers that delegate to the GLTF pipeline.

Illustrative structure (adapt names and event APIs to the existing code):

```java
public final class AliceRenderer extends EntityRenderer<EntityAlice> {
    private final GltfModelManager models;

    @Override
    public void render(
            EntityAlice entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight
    ) {
        ModelInstance instance = models.instanceFor(entity);
        if (instance != null) {
            poseStack.pushPose();
            // Apply entity orientation, scale and model offset here.
            models.renderer().render(instance, poseStack);
            poseStack.popPose();
        }

        super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
    }
}
```

This is an architectural example, not drop-in code. In particular, the manager must define entity-instance lifetime and resource-reload behavior rather than creating a new GPU renderer on every render call.

**Acceptance criteria**

- At least one real registered entity renders a Blender-exported GLTF model.
- The model is loaded through a managed resource path.
- Two entities using the same source model have independent `ModelInstance` and animation state.
- Reloading resources does not leak or reuse invalid GPU resources.
- The placeholder texture is no longer the only rendering behavior for the target entities.

---

## 3. High-Priority Correctness Issues

### 3.1. Transparent primitives are not sorted back-to-front

**Priority:** P1 — High

**Relevant file:** `src/main/java/ru/progrevgoev/yasm/render/batch/RenderQueue.java`

The queue currently uses the same comparator for opaque, masked, and blended primitives. It sorts by texture index, material index, node index, mesh index, and primitive index.

Grouping by material is useful for opaque geometry, but conventional alpha blending requires transparent geometry to be drawn back-to-front relative to the camera. Source order and material order do not guarantee that.

**Visible symptoms**

- Hair cards can blend in the wrong order.
- Transparent clothing or accessories can appear incorrectly layered.
- Intersecting or overlapping transparent surfaces can produce unstable results as the camera moves.

**Suggested fix**

Keep material-oriented sorting for OPAQUE and MASK passes. For BLEND, calculate a camera-space depth key for each primitive (for example, the depth of its transformed bounding-sphere center) and sort farthest-to-nearest.

Illustrative comparator:

```java
blend.sort(Comparator.comparingDouble(
    QueuedPrimitive::cameraDepth
).reversed());
```

The actual implementation needs to calculate `cameraDepth` from the primitive's bounds and the current camera/model-view transform. Do not substitute node index or mesh index for depth.

For intersecting transparent meshes, per-primitive sorting is still an approximation; that limitation should be documented. More advanced sorting or geometry splitting is only necessary if real assets demonstrate the need.

**Acceptance criteria**

- Two overlapping BLEND primitives render in the correct order.
- Reversing their source/material order does not change the visual result.
- OPAQUE and MASK passes retain their batching behavior.
- A camera movement that changes depth also changes the transparent draw order.

### 3.2. The 128-joint limit is rejected too late

**Priority:** P1 — High

**Relevant files:**
- `src/main/java/ru/progrevgoev/yasm/render/client/YasmGltfRenderer.java`
- `src/main/java/ru/progrevgoev/yasm/render/skinning/SkinningPaletteBuffer.java`
- `src/main/resources/assets/yasm/shaders/core/yasm_gltf.vsh`
- `src/main/resources/assets/yasm/shaders/core/yasm_gltf.json`

The renderer and shader agree on a limit of 128 matrices. `SkinningPaletteBuffer.fill()` correctly rejects a larger palette, but this validation happens while drawing a primitive.

The renderer catches per-primitive runtime exceptions and continues. As a result, a model with an oversized skin can load and upload successfully, only to have its affected primitive skipped during rendering.

**Suggested fix**

Validate every skin's joint count when loading the model or when creating its runtime/GPU representation. Return a clear model validation error that includes the skin index, actual joint count, and supported maximum.

Illustrative validation:

```java
for (int skinIndex = 0; skinIndex < model.skinCount(); skinIndex++) {
    int joints = model.skins().get(skinIndex).jointNodeIndices().size();
    if (joints > YasmGltfRenderer.MAX_JOINTS) {
        throw new ModelValidationException(
            "Skin " + skinIndex + " has " + joints
                + " joints; this renderer supports at most "
                + YasmGltfRenderer.MAX_JOINTS
        );
    }
}
```

The exact accessors and exception type should follow the existing model API. Keep the defensive check in `SkinningPaletteBuffer` as a final safety boundary.

**Acceptance criteria**

- Oversized skins fail during model validation, before draw submission.
- The error identifies the affected skin and both joint counts.
- Valid skins with 128 or fewer joints continue to render.
- The shader array size, renderer constant, and validation limit cannot silently drift apart.

### 3.3. OpenGL state is reset to assumed defaults

**Priority:** P1 — High

**Relevant file:** `src/main/java/ru/progrevgoev/yasm/render/client/YasmGltfRenderer.java`

The renderer calls `restoreState()` in a `finally` block, which is good for exception safety. However, the method unconditionally enables culling and depth testing, enables depth writes, disables blending, and sets the default blend function.

This is not equivalent to restoring the state that was active before YASM started rendering. Another Minecraft render stage may intentionally have different state.

**Suggested fix**

Use Minecraft's supported render-state/shader-state abstractions where possible. Otherwise, capture every state that YASM changes before the first draw and restore those exact values in `finally`.

Illustrative pattern:

```java
RenderStateSnapshot previous = RenderStateSnapshot.capture();

try {
    drawModel(...);
} finally {
    previous.restore();
}
```

The snapshot must cover all modified state, including culling, depth test, depth mask, blending and blend function. It must not merely encode the defaults that YASM expects.

**Acceptance criteria**

- Rendering a GLTF model does not alter the state observed by the next render stage.
- State is restored when a primitive throws an exception.
- Both normal and exceptional rendering paths are covered by a test or a reproducible in-game check.

---

## 4. Medium-Priority Issues

### 4.1. glTF sampler defaults are not applied correctly

**Priority:** P2 — Medium

**Relevant file:** `src/main/java/ru/progrevgoev/yasm/render/client/GpuTexture.java`

When nearest-neighbor filtering is disabled, the current code maps an unspecified magnification or minification filter to `GL_NEAREST`.

The glTF sampler defaults are:

- `magFilter`: LINEAR.
- `minFilter`: LINEAR_MIPMAP_LINEAR.

YASM does not currently generate mipmaps, so the mipmapped minification default should be downgraded to its non-mipmapped equivalent, LINEAR.

**Suggested fix**

Treat a missing filter as the glTF default, then adapt it to the available texture implementation:

```java
int magFilter = nearestFiltering
    ? GL_NEAREST
    : source.magFilter() == null
        ? GL_LINEAR
        : toGlMagFilter(source.magFilter());

int minFilter = nearestFiltering
    ? GL_NEAREST
    : source.minFilter() == null
        ? GL_LINEAR
        : toNonMipmapGlFilter(source.minFilter());
```

Keep the explicit PS1 nearest-filtering option as an override. If mipmaps are introduced later, revisit the minification mapping.

**Acceptance criteria**

- Missing sampler fields follow glTF defaults when source filtering is selected.
- Explicit NEAREST and LINEAR values are respected.
- Mipmap filters are safely mapped while mipmaps are unavailable.
- The PS1 nearest-filtering option continues to force nearest sampling.

### 4.2. TEXCOORD accessor validation accepts invalid signed formats

**Priority:** P2 — Medium

**Relevant file:** `src/main/java/ru/progrevgoev/yasm/render/gltf/GltfAccessorDecoder.java`

`readTexCoords()` currently accepts normalized BYTE and SHORT in addition to normalized UNSIGNED_BYTE and UNSIGNED_SHORT.

For glTF texture coordinate attributes, the supported integer representations are normalized unsigned byte and unsigned short. Signed normalized BYTE/SHORT should be rejected.

**Suggested fix**

Restrict the integer branch to unsigned types:

```java
if ((type == UNSIGNED_BYTE || type == UNSIGNED_SHORT)
        && accessor.isNormalized()) {
    return readNormalizedIntegers(accessor);
}
```

Update the exception message and add negative tests for normalized BYTE and SHORT.

**Acceptance criteria**

- FLOAT, normalized UNSIGNED_BYTE, and normalized UNSIGNED_SHORT are accepted.
- Signed BYTE and SHORT are rejected.
- Non-normalized integer formats are rejected.

### 4.3. Visibility traversal performs repeated ancestor walks

**Priority:** P2 — Medium

**Relevant files:**
- `src/main/java/ru/progrevgoev/yasm/render/visibility/ModelVisibility.java`
- `src/main/java/ru/progrevgoev/yasm/render/YasmModelRenderer.java`

`ModelVisibility.isNodeVisible()` creates a new `HashSet` and walks all ancestors for each query. The render-list traversal already visits the scene graph recursively, so the same ancestor visibility can be recalculated many times in one frame.

**Suggested fix**

Pass inherited visibility through the traversal. A child is visible only if its parent is visible and the child's own override does not hide it. Keep cycle and invalid-parent validation at model-load time or in a dedicated validation pass.

Illustrative traversal:

```java
private void visit(int nodeIndex, boolean parentVisible) {
    boolean visible = parentVisible
        && visibility.isNodeLocallyVisible(nodeIndex);

    if (!visible) {
        return;
    }

    emitNodePrimitives(nodeIndex);
    for (int child : childrenOf(nodeIndex)) {
        visit(child, visible);
    }
}
```

Preserve the documented behavior that a child cannot override a hidden parent.

**Acceptance criteria**

- Visibility results remain identical to the current documented inheritance rules.
- A render-list build does not allocate an ancestor set for every node.
- Hidden parents skip their full subtrees.

### 4.4. Smoke tests are not executed by the normal check task

**Priority:** P2 — Medium

**Relevant file:** `build.gradle`

The `check` task depends on `smokeTestClasses`, which compiles the smoke tests. The tests themselves are only run through the separate `runSmokeTests` task.

This means a normal `gradlew check` can succeed even when a smoke test would fail at runtime.

**Suggested fix**

Wire `runSmokeTests` into `check`:

```groovy
tasks.named('check') {
    dependsOn tasks.named('runSmokeTests')
}
```

If there is a reason to keep smoke tests opt-in, document that explicitly and ensure CI invokes `runSmokeTests`.

**Acceptance criteria**

- The project's documented verification command actually executes the smoke tests.
- CI reports a failing smoke test as a failed verification run.

### 4.5. Runtime artifacts are committed despite ignore rules

**Priority:** P2 — Medium

**Relevant paths:**
- `.gitignore`
- `run/`
- `.gigaide/`

The repository tree currently contains tracked files under `run/` and `.gigaide/`, even though both paths are listed in `.gitignore`.

Ignore rules do not remove files that are already tracked. The `run/` tree includes logs, local configuration, and a Minecraft save. The `.gigaide/` directory contains local IDE/tool state.

**Suggested fix**

Review the tracked runtime and tool-state files, then remove generated/local artifacts from version control while retaining the ignore rules. Do not delete source assets or files that are intentionally required to reproduce a test.

Typical commands:

```bash
git rm -r --cached run .gigaide
git status --short
```

Before committing, inspect the staged deletion list and confirm that no intentional fixtures are being removed. If any logs or saves contain personal or machine-specific data, avoid retaining them in public history.

**Acceptance criteria**

- Generated runtime files are no longer tracked.
- Ignore rules prevent them from being re-added.
- Required reproducible test fixtures remain versioned in a dedicated test-resource location.

### 4.6. Skinned normal transformation is not inverse-transpose

**Priority:** P3 — Low

**Relevant file:** `src/main/resources/assets/yasm/shaders/core/yasm_gltf.vsh`

The vertex shader transforms normals using `mat3(matrix) * normal`. Under non-uniform scaling, normals should be transformed with an inverse-transpose normal matrix (and then normalized).

The current fragment shader does not use normals for lighting, so this is not a demonstrated visual defect in the current unlit/textured path. It should be addressed before adding normal-dependent lighting or effects.

**Suggested fix**

Calculate an appropriate normal matrix for each skinning transform, or explicitly constrain/document the supported transform assumptions. Do not add a costly normal path solely for a feature that is not currently used.

**Acceptance criteria**

- If normal-based lighting is added, non-uniformly scaled joints produce correct normals.
- The implementation is covered by a mathematical/unit test or a focused rendering test.

---

## 5. Testing Gaps

The existing smoke tests are valuable, but most of them exercise CPU-side data structures and manually constructed `GltfModel` objects. They do not prove that a real Blender export renders correctly in Minecraft.

The repository should add a small, version-controlled GLTF fixture exported from Blender, with its external `.bin` and PNG resources.

Recommended integration matrix:

| Test asset / scenario | What it verifies |
|---|---|
| Static character, one mesh and one material | End-to-end loading and rendering |
| Character with multiple meshes/materials | Primitive/material association |
| Character with shared texture references | Texture reuse and binding |
| Character with MASK and BLEND materials | Alpha handling and transparent ordering |
| Small armature with parent-child joints | Pose propagation and skinning |
| Two instances of the same animated model | Independent runtime state |
| Hidden node and hidden material | Visibility inheritance and overrides |
| Missing texture or malformed accessor | Error handling and diagnostics |
| Skin at the joint limit and one above it | Limit validation |

At minimum, test these stages separately:

1. Load the Blender-exported asset.
2. Build the runtime pose and animation controller.
3. Build the render list and render queue.
4. Upload GPU resources on the render thread.
5. Render the model through a real entity renderer.
6. Reload resources and verify that GPU resources are released/recreated correctly.

A headless smoke test cannot replace the final Minecraft client test for shader compilation, OpenGL state, and actual visual output.

---

## 6. Recommended Fix Order

1. **Entity integration and model/resource manager.** Until this exists, the renderer is not part of the actual character pipeline.
2. **Transparent depth sorting.** Validate with overlapping transparent surfaces.
3. **Early skin joint-count validation.** Fail clearly before draw submission.
4. **OpenGL state restoration.** Avoid leaking state into other render stages.
5. **Sampler defaults and TEXCOORD validation.** Improve glTF specification compliance.
6. **Blender fixture and in-game integration tests.** Verify the complete pipeline.
7. **Visibility traversal optimization.** Remove repeated work after correctness is locked down.
8. **Run smoke tests from CI/check.**
9. **Remove tracked runtime/tool artifacts.**
10. **Normal matrix correction when normal-dependent rendering is introduced.**

Do not rewrite the existing GLTF subsystem wholesale. Most of the required foundations already exist; the next work should focus on integration, correctness, and verification.

---

## 7. What Is Already Done Well

This audit is not only a list of defects. Several architectural and implementation choices are strong and worth preserving.

### 7.1. Clear separation between parsing, model data, runtime state, and rendering

The codebase separates the glTF loader/data model from the client-only GPU renderer. `YasmModelRenderer` builds a renderer-independent visible primitive list, while `YasmGltfRenderer` owns GPU resources and draw submission.

This is the right direction for keeping Minecraft client classes out of the parsing and model-data layers.

### 7.2. Useful glTF loading foundation

The loader supports JSON `.gltf`, external binary buffers, data URIs, accessors, indices, scene nodes, skins, and animation data. The explicit handling of accessor formats and malformed data is a good foundation for importing Blender exports.

GLB support is not required by the current project scope, so its absence is not considered a defect in this audit.

### 7.3. Animation sampling is more complete than a basic prototype

The implementation includes:

- STEP interpolation.
- LINEAR interpolation.
- CUBICSPLINE interpolation.
- Quaternion SLERP for linear rotation interpolation.
- Cubic Hermite interpolation.

The separation between animation sampling and runtime pose evaluation is also worth keeping.

### 7.4. Runtime state is separated from shared model data

`ModelInstance`, `SkeletonPose`, and `AnimationController` provide a structure in which characters can share immutable model data while maintaining independent pose and playback state.

The controller has clearly documented playback semantics for play, stop, pause, resume, looping, non-looping playback, and playback speed. This is a good fit for the project's intentionally basic animation requirements.

### 7.5. GPU resources are cached per model

`YasmGltfRenderer` uses identity-based model caching and owns the corresponding GPU resources. `GpuModel` uploads textures and primitives, while `GpuTexture` and GPU primitive wrappers provide explicit resource lifetime management.

This avoids uploading the same immutable model for every character instance. Preserve this sharing model when adding the entity/resource manager.

### 7.6. Visibility is designed as independent layers

The visibility system distinguishes model visibility, inherited node visibility, and material visibility. It also keeps overrides in runtime state rather than mutating shared model data.

That is a useful design for independently hiding body parts and clothing while allowing several entities to share the same source model.

### 7.7. Material and render-pass structure is appropriate for the intended scope

The implementation distinguishes OPAQUE, MASK, and BLEND passes, handles base color factors and alpha cutoff, and supports double-sided materials. It avoids introducing an unnecessary full PBR pipeline, which matches the project's PS1-style rendering goal.

### 7.8. Defensive checks and failure reporting are present

The code validates many accessor and index conditions, checks skinning palette sizes, rejects non-finite matrix values, and logs upload/draw failures rather than blindly continuing.

The late joint-limit validation should be moved earlier, but the defensive check itself is useful and should remain.

### 7.9. Smoke tests cover meaningful CPU-side behavior

The phase smoke tests cover primitive packing, render-pass classification, skinning palette handling, configuration, visibility, and animation behavior. They are a useful lightweight foundation, especially where a full Minecraft/OpenGL test environment is not available.

The main improvement is to make sure they are actually executed by the project's normal verification/CI path and to add a real Blender-exported fixture.

---

## 8. Final Assessment

The YASM glTF subsystem has a solid foundation and a sensible scope. It is not necessary to turn it into a general-purpose glTF engine, add shape keys, or introduce PBR features to make progress.

The most important remaining gap is not another isolated parser or renderer feature: it is connecting the implemented systems to real Minecraft entities and proving the complete path with Blender-exported assets.

**Recommended next milestone:** render one static Blender-exported character through a registered YASM entity renderer, then add one basic skeletal animation to that same end-to-end path. Once that works, address transparent sorting and the remaining correctness items with focused tests.

**Audit limitations:** This review was based on static inspection of the repository source and existing smoke tests. No Gradle build, Minecraft client session, shader compilation, or visual runtime test was executed as part of this audit. Findings about in-game behavior should therefore be confirmed during the integration milestone.
