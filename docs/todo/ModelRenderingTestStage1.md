# YASM model rendering test stage 1. Basic non-animated model test.

## Steps
- [x] Model rendering at day.
- [x] Model rendering at night
- [x] Model rendering when hurt.
- [x] Model rendering when dead.

## Found issues.
Model rendering at night. Expected: darker model, Got: fullbright.

Model rendering when hurt. Expected: red overlay when hurt, got: no red overlay.

Model rendering when dead. Expected: model falls (rotates), got: model does nothing.

## Fixed issues.

### Night lighting (fullbright -> lightmap)
`YasmGltfRenderer` now receives the packed light and binds the vanilla lightmap/overlay to texture units 2/1:

```java
minecraft.gameRenderer.lightTexture().turnOnLightLayer();
minecraft.gameRenderer.overlayTexture().setupOverlayColor();

shader.safeGetUniform("LightCoord").set(packedLight);
shader.safeGetUniform("OverlayCoord").set(overlayCoord);
```

`yasm_gltf.fsh` samples them with the same packed layout as vanilla:

```glsl
ivec2 lightUV = ivec2((LightCoord >> 4) & 15, (LightCoord >> 20) & 15);
vec4 lightMapColor = texelFetch(Sampler2, lightUV, 0);
...
color *= lightMapColor;
```

`Sampler1`, `Sampler2`, `LightCoord` and `OverlayCoord` are declared in `yasm_gltf.json`.

### Red overlay when hurt/dead
The entity renderer passes vanilla overlay coordinates:

```java
int overlayCoord = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);
manager.renderer().render(instance, poseStack, packedLight, overlayCoord);
```

and the fragment shader mixes the overlay before applying the lightmap, like `rendertype_entity_cutout_no_cull.fsh`:

```glsl
ivec2 overlayUV = ivec2(OverlayCoord & 0xFFFF, (OverlayCoord >> 16) & 0xFFFF);
vec4 overlayColor = texelFetch(Sampler1, overlayUV, 0);
color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
```

### Death fall/tilt
`GirlEntityRenderer` applies the same tilt as `LivingEntityRenderer.setupRotations` (the sign is inverted because the glTF model faces `+Z`):

```java
if (entity.deathTime > 0) {
    float tilt = ((float) entity.deathTime + partialTick - 1.0F) / 20.0F * 1.6F;
    tilt = Mth.sqrt(tilt);
    if (tilt > 1.0F) {
        tilt = 1.0F;
    }
    poseStack.mulPose(Axis.ZP.rotationDegrees(-tilt * 90.0F));
}
```

### Regression guard
`GltfShaderResourceSmokeTest` checks that the shader JSON declares `Sampler1`, `Sampler2`, `LightCoord`, `OverlayCoord` and that the fragment shader samples both textures.

`gradlew runSmokeTests --offline` and `gradlew build --offline` pass.
 