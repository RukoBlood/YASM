# Incorrect rendering of gltf entities. Models drift when rotating the camera and disappear when facing South (missing camera rotation transform)

**Priority:** High

**Status:** Exists, not fixed.

## Description: 
Custom models render correctly only when the player is facing directly North (Yaw = 0°). When rotating the camera away from North, the rendered geometry drifts/offsets relative to its actual world position, and completely disappears when facing South (Yaw = ±180°).

Root Cause (Suspected):
The custom renderer appears to omit the camera's rotation (or uses an untransformed/identity view rotation matrix), assuming the player is always looking North. As a result:
1. Model vertices are transformed without compensating for camera yaw/pitch, causing visual drift during rotation.
2. When facing South, the incorrectly projected coordinates fall outside the camera's view frustum, triggering frustum culling (or behind-camera clipping).

## Steps to Reproduce:
1. Spawn or place a custom glTF model in the world.
2. Align the player's view directly North — the model renders in the expected position.
3. Slowly rotate the camera toward East, West, or South.

## Expected Behavior:
   The model remains anchored to its world coordinates regardless of camera orientation.

## Actual Behavior:
   The model shifts/orbits away from its anchor point as the camera turns and vanishes completely when looking South.


