# YASM glTF smoke tests

Regression tests for the glTF pipeline. They use plain `main` methods instead
of JUnit so they run with the project's existing dependencies and the offline
Gradle cache.

## Running

```powershell
.\gradlew runSmokeTests --offline
```

The `runSmokeTests` Gradle task compiles `tests/java` against the main source set
and runs `ru.progrevgoev.yasm.render.SmokeTestRunner`, which invokes every test.
The normal `check` task depends on `runSmokeTests`, so `.\gradlew build
--offline` fails when a smoke test fails.

## Coverage

| Test | Covers |
|---|---|
| `Phase2SmokeTest` | PNG dimension validation, data URIs, inline and external images, path-escape rejection, `GltfTexture` accessors. |
| `Phase3SmokeTest` | Default pose, hierarchy propagation, rotation, local matrix agreement with jGLTF, animation sampling, reset, clip switching, independent instances, matrix nodes, float-range validation, skinning matrices, invalid input and failed-animation atomicity. |
| `Phase4SmokeTest` | Unskinned primitives, blended weights, weight normalization, zero weights, normal rotation, palette snapshot/copy, byte and short joint packing, multiple skins, invalid bindings, and the glTF rule that the skinned mesh node transform is ignored. |
| `Phase5SmokeTest` | Model visibility toggling, node subtree inheritance, independent material visibility, multiple instances, scene selection, duplicate roots, invalid indices, hierarchy cycles and model immutability. |
| `Phase6SmokeTest` | Primitive packing modes, material/pass classification, transparent back-to-front depth sorting, the shared skin joint limit, palette buffer packing and PS1 pass configuration. |
| `Phase7SmokeTest` | Runtime animation playback: clip selection, play/pause/resume/stop, seeking, speed, looping, completion, zero-duration clips and independent instance playback. |
| `GltfAccessorFormatSmokeTest` | Accepted and rejected TEXCOORD_0 component formats, including signed normalized integers. |
| `GltfShaderResourceSmokeTest` | Shader JSON program references are namespaced and resolve to existing `.vsh`/`.fsh` files under `assets/yasm`. |
| `ExampleGirlAssetSmokeTest` | Parses the Blender-exported example girl fixture with jGLTF, resolves its external buffer and texture, and checks the skin stays within the renderer joint limit. |

The tests build `GltfModel` instances directly, so they do not need asset files.
Phase 2 reflection calls the private image helpers of `GltfModelLoader`; keep
their names and signatures in sync with the loader.

## Conventions

- Matrices are column-major, matching glTF.
- Skinning matrices are in model space: `globalJointTransform * inverseBindMatrix`.
- The transform of a node that instances a skinned mesh is deliberately ignored,
  as required by glTF 2.0.
- Visibility is resolved from independent model, node and material layers. A
  hidden node hides its subtree; a visible child does not cancel a hidden parent.
- `YasmModelRenderer.buildRenderList` is the renderer-side visibility filter.
  Keep its scene selection and traversal order stable.
- Add a regression test for every audit finding that changes runtime behavior.
