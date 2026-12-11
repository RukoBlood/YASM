#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform vec4 BaseColor;
uniform float AlphaCutoff;
uniform int AlphaMode;
uniform int LightCoord;
uniform int OverlayCoord;

in vec2 texCoord0;
in vec3 normal0;

out vec4 fragColor;

// LightCoord and OverlayCoord use the same packed layouts as vanilla:
//   light:   blockLight << 4  | skyLight << 20
//   overlay: overlayU | overlayV << 16
// Sampler2 is the vanilla lightmap, Sampler1 the vanilla overlay texture.
void main() {
    vec4 color = texture(Sampler0, texCoord0) * BaseColor;

    if (AlphaMode == 1 && color.a < AlphaCutoff) {
        discard;
    }

    ivec2 lightUV = ivec2((LightCoord >> 4) & 15, (LightCoord >> 20) & 15);
    vec4 lightMapColor = texelFetch(Sampler2, lightUV, 0);

    ivec2 overlayUV = ivec2(OverlayCoord & 0xFFFF, (OverlayCoord >> 16) & 0xFFFF);
    vec4 overlayColor = texelFetch(Sampler1, overlayUV, 0);

    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;

    fragColor = color;
}
