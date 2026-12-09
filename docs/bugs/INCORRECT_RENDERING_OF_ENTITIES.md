# Incorrect rendering of glTF entities: models drift when rotating the camera and disappear when facing South

**Priority:** High

**Status:** Fixed in code; awaiting in-game visual confirmation.

## Description:

Custom models render correctly only when the player is facing directly North (Yaw = 0°). When rotating the camera away from North, the rendered geometry drifts/offsets relative to its actual world position, and completely disappears when facing South (Yaw = ±180°).

## Root Cause (Confirmed):

The custom renderer used the `PoseStack` matrix as the complete model-view matrix. In Minecraft 1.21.1 that assumption is wrong for entity rendering:

1. `LevelRenderer.renderLevel` builds a fresh `PoseStack` for entities and applies the camera rotation to `RenderSystem.getModelViewStack()` instead:
   `matrix4fStack.mul(cameraRotation); RenderSystem.applyModelViewMatrix();`
2. `EntityRenderDispatcher.render` only translates the `PoseStack` by `entityPosition - cameraPosition` and never applies the camera rotation to it.
3. Therefore `poseStack.last().pose()` contains the camera-relative entity transform but **not** the view/camera rotation.

Passing only `poseStack.last().pose()` to `ModelViewMat` made the geometry render as if the camera always faced North. Rotating the camera moved the actual camera-relative anchor but not the projected geometry, so the model drifted; at 180° it was projected behind the camera and clipped/disappeared.

The same missing rotation also produced incorrect camera-space depth keys for transparent primitives.

## Fix:

`YasmGltfRenderer.render(...)` now composes the current view matrix with the pose stack before uploading uniforms and building the render queue:

```java
Matrix4f baseModelView = new Matrix4f(RenderSystem.getModelViewMatrix());
baseModelView.mul(poseStack.last().pose());
```

This matches how vanilla entity renderers behave in 1.21.1 and fixes both the anchoring and transparent depth sorting.

## Steps to Reproduce:

1. Spawn or place a custom glTF model in the world.
2. Align the player's view directly North — the model renders in the expected position.
3. Slowly rotate the camera toward East, West, or South.

## Expected Behavior:

The model remains anchored to its world coordinates regardless of camera orientation.

## Actual Behavior (before the fix):

The model shifted/orbited away from its anchor point as the camera turned and vanished completely when looking South.
