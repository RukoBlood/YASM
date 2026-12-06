#version 150

in vec3 Position;
in vec2 UV0;
in vec3 Normal;
in vec4 Joints;
in vec4 Weights;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int Skinned;
uniform mat4 SkinMatrices[128];

out vec2 texCoord0;
out vec3 normal0;

void main() {
    vec4 position = vec4(Position, 1.0);
    vec3 normal = Normal;

    // NOTE: Normals use the linear part of the skinning matrix. This is exact
    // for translation/rotation and uniform scale. The current unlit fragment
    // shader does not consume normals, so no inverse-transpose normal basis is
    // computed here; add one before introducing normal-based lighting if
    // non-uniformly scaled joints must be supported.
    if (Skinned == 1) {
        float totalWeight = Weights.x + Weights.y + Weights.z + Weights.w;
        if (totalWeight > 0.000001) {
            vec4 skinned = vec4(0.0);
            vec3 skinnedNormal = vec3(0.0);

            for (int i = 0; i < 4; i++) {
                int joint = int(Joints[i] + 0.5);
                float weight = Weights[i];
                mat4 matrix = SkinMatrices[joint];
                skinned += weight * (matrix * position);
                skinnedNormal += weight * mat3(matrix) * normal;
            }

            position = skinned;
            normal = skinnedNormal;
        }
    }

    gl_Position = ProjMat * ModelViewMat * position;
    texCoord0 = UV0;

    float normalLength = length(normal);
    normal0 = normalLength > 0.000001 ? normal / normalLength : vec3(0.0, 0.0, 1.0);
}
