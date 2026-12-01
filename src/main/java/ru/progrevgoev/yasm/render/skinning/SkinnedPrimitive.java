package ru.progrevgoev.yasm.render.skinning;

import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.gltf.GltfModel;

import java.util.Arrays;
import java.util.Objects;

/**
 * Binds one mesh primitive to the skin of the node that instances it.
 *
 * <p>The class owns the validated {@code JOINTS_0} and normalized
 * {@code WEIGHTS_0} data. It can produce a {@link SkinningPalette} for the GPU
 * and a CPU reference deformation, which is useful for tests and debugging. The
 * reference deformation must stay mathematically identical to the vertex
 * shader:</p>
 *
 * <pre>
 * vec4 skinned = vec4(0.0);
 * for (int i = 0; i &lt; 4; i++) {
 *     int joint = int(aJoints[i]);
 *     float weight = aWeights[i];
 *     skinned += weight * (uSkinningMatrices[joint] * vec4(aPosition, 1.0));
 * }
 * </pre>
 *
 * <p>The resulting positions are in model space and deliberately do not
 * include the transform of the node that instances the mesh. glTF 2.0 applies
 * only joint transforms to skinned geometry; the mesh node transform MUST be
 * ignored. A renderer must follow the same rule for skinned primitives.</p>
 *
 * <p>Normals use the upper-left 3x3 part of the blended skinning matrix and are
 * re-normalized. This matches the usual real-time skinning approximation; it is
 * exact for rigid transforms and an intentional approximation under
 * non-uniform scale.</p>
 *
 * <p>YASM supports one set of four joint influences per vertex
 * ({@code JOINTS_0}/{@code WEIGHTS_0}). Additional influence sets are out of
 * scope.</p>
 */
public final class SkinnedPrimitive {
    /** Number of joint influences supported per vertex. */
    public static final int MAX_INFLUENCES = 4;

    private static final float WEIGHT_EPSILON = 1.0e-8f;
    private static final float NORMAL_EPSILON = 1.0e-12f;

    private final GltfModel.Primitive primitive;
    private final int skinIndex;
    private final int jointCount;
    private final int[] joints;
    private final float[] weights;
    private final boolean skinned;

    private SkinnedPrimitive(GltfModel.Primitive primitive, int skinIndex, int jointCount,
                             int[] joints, float[] weights, boolean skinned) {
        this.primitive = primitive;
        this.skinIndex = skinIndex;
        this.jointCount = jointCount;
        this.joints = joints;
        this.weights = weights;
        this.skinned = skinned;
    }

    /**
     * Binds {@code primitive} to the skin referenced by {@code node}.
     *
     * <p>When the node has no skin the primitive is treated as unskinned and is
     * rendered with its bind-pose vertices. When the node references a skin, the
     * primitive must provide {@code JOINTS_0}/{@code WEIGHTS_0} and every joint
     * index must be inside that skin.</p>
     */
    public static SkinnedPrimitive bind(GltfModel model, GltfModel.Node node,
                                        GltfModel.Primitive primitive) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(primitive, "primitive");

        int skinIndex = node.skinIndex();

        if (skinIndex < 0) {
            return new SkinnedPrimitive(primitive, -1, 0, null, null, false);
        }

        if (skinIndex >= model.skinCount()) {
            throw new IllegalArgumentException(
                    "Node \"" + node.name() + "\" references skin " + skinIndex
                            + " outside skin range 0.." + (model.skinCount() - 1));
        }

        if (!primitive.isSkinned()) {
            throw new IllegalArgumentException(
                    "Primitive \"" + primitive.materialSlot() + "\" is instanced by node \""
                            + node.name() + "\" with skin " + skinIndex
                            + " but has no JOINTS_0/WEIGHTS_0 attributes");
        }

        int jointCount = model.skins().get(skinIndex).jointCount();
        int[] joints = primitive.joints0();

        for (int i = 0; i < joints.length; i++) {
            int joint = joints[i];
            if (joint < 0 || joint >= jointCount) {
                throw new IllegalArgumentException(
                        "JOINTS_0[" + i + "] = " + joint + " is outside skin " + skinIndex
                                + " joint range 0.." + (jointCount - 1));
            }
        }

        float[] weights = normalizeWeights(primitive.weights0());

        return new SkinnedPrimitive(primitive, skinIndex, jointCount, joints, weights, true);
    }

    /** Creates a binding that never applies skinning, regardless of the primitive attributes. */
    public static SkinnedPrimitive unskinned(GltfModel.Primitive primitive) {
        Objects.requireNonNull(primitive, "primitive");
        return new SkinnedPrimitive(primitive, -1, 0, null, null, false);
    }

    public GltfModel.Primitive primitive() {
        return primitive;
    }

    public boolean isSkinned() {
        return skinned;
    }

    /** Returns -1 for an unskinned primitive. */
    public int skinIndex() {
        return skinIndex;
    }

    /** Returns 0 for an unskinned primitive. */
    public int jointCount() {
        return jointCount;
    }

    public int vertexCount() {
        return primitive.vertexCount();
    }

    /** Returns four joint indices per vertex. Empty for an unskinned primitive. */
    public int[] joints() {
        return joints == null ? new int[0] : joints.clone();
    }

    /**
     * Returns four normalized weights per vertex. Empty for an unskinned
     * primitive. A vertex whose source weights sum to zero keeps four zero
     * weights and is left in bind pose by the deformation path.
     */
    public float[] weights() {
        return weights == null ? new float[0] : weights.clone();
    }

    /** Returns true when every joint index fits into an unsigned byte attribute. */
    public boolean jointsFitUnsignedByte() {
        if (!skinned) {
            return true;
        }
        for (int joint : joints) {
            if (joint > 0xFF) {
                return false;
            }
        }
        return true;
    }

    /**
     * Packs joint indices as one unsigned byte per influence, four per vertex.
     * Java bytes are signed, but the raw bits match the unsigned values, which is
     * what an OpenGL unsigned-byte attribute expects.
     */
    public byte[] jointsAsUnsignedBytes() {
        if (!skinned) {
            return new byte[0];
        }
        if (!jointsFitUnsignedByte()) {
            throw new IllegalStateException(
                    "Skin " + skinIndex + " contains joint indices above 255; use unsigned shorts");
        }
        byte[] packed = new byte[joints.length];
        for (int i = 0; i < joints.length; i++) {
            packed[i] = (byte) joints[i];
        }
        return packed;
    }

    /** Packs joint indices as one unsigned short per influence, four per vertex. */
    public short[] jointsAsUnsignedShorts() {
        if (!skinned) {
            return new short[0];
        }
        short[] packed = new short[joints.length];
        for (int i = 0; i < joints.length; i++) {
            if (joints[i] > 0xFFFF) {
                throw new IllegalStateException(
                        "Joint index " + joints[i] + " does not fit into an unsigned short");
            }
            packed[i] = (short) joints[i];
        }
        return packed;
    }

    /** Builds the GPU-ready palette for this primitive's skin. */
    public SkinningPalette palette(SkeletonPose pose) {
        Objects.requireNonNull(pose, "pose");
        if (!skinned) {
            throw new IllegalStateException("An unskinned primitive has no skinning palette");
        }
        if (skinIndex >= pose.skinCount()) {
            throw new IllegalArgumentException(
                    "Pose has " + pose.skinCount() + " skins but this primitive uses skin " + skinIndex);
        }

        SkinningPalette palette = SkinningPalette.fromPose(pose, skinIndex);
        if (palette.jointCount() != jointCount) {
            throw new IllegalArgumentException(
                    "Palette for skin " + skinIndex + " has " + palette.jointCount()
                            + " joints but the primitive was bound with " + jointCount);
        }
        return palette;
    }

    /**
     * Returns skinned positions, three floats per vertex. For an unskinned
     * primitive this is a copy of the bind-pose positions.
     */
    public float[] skinnedPositions(SkeletonPose pose) {
        float[] positions = primitive.positions();
        if (!skinned) {
            return positions;
        }

        float[] matrices = palette(pose).matrices();
        float[] output = new float[positions.length];

        for (int vertex = 0; vertex < primitive.vertexCount(); vertex++) {
            int positionOffset = vertex * 3;
            int influenceOffset = vertex * MAX_INFLUENCES;

            float x = positions[positionOffset];
            float y = positions[positionOffset + 1];
            float z = positions[positionOffset + 2];

            float resultX = 0.0f;
            float resultY = 0.0f;
            float resultZ = 0.0f;
            float totalWeight = 0.0f;

            for (int influence = 0; influence < MAX_INFLUENCES; influence++) {
                float weight = weights[influenceOffset + influence];
                if (weight == 0.0f) {
                    continue;
                }

                totalWeight += weight;
                int matrixOffset = joints[influenceOffset + influence] * 16;

                resultX += weight * (matrices[matrixOffset] * x
                        + matrices[matrixOffset + 4] * y
                        + matrices[matrixOffset + 8] * z
                        + matrices[matrixOffset + 12]);
                resultY += weight * (matrices[matrixOffset + 1] * x
                        + matrices[matrixOffset + 5] * y
                        + matrices[matrixOffset + 9] * z
                        + matrices[matrixOffset + 13]);
                resultZ += weight * (matrices[matrixOffset + 2] * x
                        + matrices[matrixOffset + 6] * y
                        + matrices[matrixOffset + 10] * z
                        + matrices[matrixOffset + 14]);
            }

            if (totalWeight <= WEIGHT_EPSILON) {
                output[positionOffset] = x;
                output[positionOffset + 1] = y;
                output[positionOffset + 2] = z;
            } else {
                output[positionOffset] = resultX;
                output[positionOffset + 1] = resultY;
                output[positionOffset + 2] = resultZ;
            }
        }

        return output;
    }

    /**
     * Returns skinned normals, three floats per vertex, or an empty array when
     * the primitive has no normals. For an unskinned primitive this is a copy of
     * the bind-pose normals.
     */
    public float[] skinnedNormals(SkeletonPose pose) {
        float[] normals = primitive.normals();
        if (!skinned || normals.length == 0) {
            return normals;
        }

        float[] matrices = palette(pose).matrices();
        float[] output = new float[normals.length];

        for (int vertex = 0; vertex < primitive.vertexCount(); vertex++) {
            int normalOffset = vertex * 3;
            int influenceOffset = vertex * MAX_INFLUENCES;

            float x = normals[normalOffset];
            float y = normals[normalOffset + 1];
            float z = normals[normalOffset + 2];

            float resultX = 0.0f;
            float resultY = 0.0f;
            float resultZ = 0.0f;
            float totalWeight = 0.0f;

            for (int influence = 0; influence < MAX_INFLUENCES; influence++) {
                float weight = weights[influenceOffset + influence];
                if (weight == 0.0f) {
                    continue;
                }

                totalWeight += weight;
                int matrixOffset = joints[influenceOffset + influence] * 16;

                resultX += weight * (matrices[matrixOffset] * x
                        + matrices[matrixOffset + 4] * y
                        + matrices[matrixOffset + 8] * z);
                resultY += weight * (matrices[matrixOffset + 1] * x
                        + matrices[matrixOffset + 5] * y
                        + matrices[matrixOffset + 9] * z);
                resultZ += weight * (matrices[matrixOffset + 2] * x
                        + matrices[matrixOffset + 6] * y
                        + matrices[matrixOffset + 10] * z);
            }

            if (totalWeight <= WEIGHT_EPSILON) {
                output[normalOffset] = x;
                output[normalOffset + 1] = y;
                output[normalOffset + 2] = z;
                continue;
            }

            float lengthSquared = resultX * resultX + resultY * resultY + resultZ * resultZ;
            if (!Float.isFinite(lengthSquared) || lengthSquared <= NORMAL_EPSILON) {
                // A degenerate blended normal is safer as zero than as NaN.
                output[normalOffset] = 0.0f;
                output[normalOffset + 1] = 0.0f;
                output[normalOffset + 2] = 0.0f;
                continue;
            }

            float inverseLength = (float) (1.0 / Math.sqrt(lengthSquared));
            output[normalOffset] = resultX * inverseLength;
            output[normalOffset + 1] = resultY * inverseLength;
            output[normalOffset + 2] = resultZ * inverseLength;
        }

        return output;
    }

    /**
     * Normalizes four weights per vertex so each vertex sums to one. A vertex
     * whose source weights sum to zero keeps four zero weights. The input is
     * not modified.
     */
    public static float[] normalizeWeights(float[] source) {
        Objects.requireNonNull(source, "source");
        float[] result = source.clone();

        for (int vertex = 0; vertex < result.length / MAX_INFLUENCES; vertex++) {
            int offset = vertex * MAX_INFLUENCES;
            float sum = 0.0f;

            for (int influence = 0; influence < MAX_INFLUENCES; influence++) {
                sum += result[offset + influence];
            }

            if (!Float.isFinite(sum) || sum <= WEIGHT_EPSILON) {
                Arrays.fill(result, offset, offset + MAX_INFLUENCES, 0.0f);
                continue;
            }

            float inverseSum = 1.0f / sum;
            for (int influence = 0; influence < MAX_INFLUENCES; influence++) {
                result[offset + influence] *= inverseSum;
            }
        }

        return result;
    }
}
