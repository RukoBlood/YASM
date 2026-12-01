#version 150

uniform sampler2D Sampler0;
uniform vec4 BaseColor;
uniform float AlphaCutoff;
uniform int AlphaMode;

in vec2 texCoord0;
in vec3 normal0;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * BaseColor;

    if (AlphaMode == 1 && color.a < AlphaCutoff) {
        discard;
    }

    fragColor = color;
}
