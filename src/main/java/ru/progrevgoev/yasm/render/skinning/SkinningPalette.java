package ru.progrevgoev.yasm.render.skinning;

import ru.progrevgoev.yasm.render.animation.SkeletonPose;

import java.util.Objects;

/**
 * Immutable, GPU-ready snapshot of the skinning matrices of one skin.
 *
 * <p>The palette stores one 4x4 matrix per joint in column-major order, exactly
 * as expected by a {@code mat4} uniform array. The order of matrices matches the
 * source skin's {@code joints} array, which is also the order used by
 * {@code JOINTS_0} indices.</p>
 *
 * <p>Matrices are expressed in model space, following the glTF 2.0 rule that
 * only joint transforms affect a skinned mesh. The transform of the node that
 * instances the mesh is deliberately not included, so a renderer must not
 * multiply these matrices by the mesh node transform.</p>
 *
 * <p>The palette is a snapshot: create a new one after the pose changes. This
 * keeps CPU pose evaluation independent of GPU buffer upload.</p>
 */
public final class SkinningPalette {
    private static final int MATRIX_FLOATS = 16;

    private final int skinIndex;
    private final int jointCount;
    private final float[] matrices;

    private SkinningPalette(int skinIndex, int jointCount, float[] matrices) {
        this.skinIndex = skinIndex;
        this.jointCount = jointCount;
        this.matrices = matrices;
    }

    /** Copies the current skinning matrices of {@code skinIndex} out of {@code pose}. */
    public static SkinningPalette fromPose(SkeletonPose pose, int skinIndex) {
        Objects.requireNonNull(pose, "pose");

        if (skinIndex < 0 || skinIndex >= pose.skinCount()) {
            throw new IndexOutOfBoundsException(
                    "Skin index " + skinIndex + " outside range 0.." + (pose.skinCount() - 1));
        }

        float[] matrices = pose.skinningMatrices(skinIndex);

        if (matrices.length % MATRIX_FLOATS != 0) {
            throw new IllegalStateException(
                    "Skin " + skinIndex + " produced " + matrices.length
                            + " floats, which is not a multiple of 16");
        }

        for (float value : matrices) {
            if (!Float.isFinite(value)) {
                throw new IllegalStateException(
                        "Skin " + skinIndex + " produced a non-finite skinning matrix value");
            }
        }

        return new SkinningPalette(skinIndex, matrices.length / MATRIX_FLOATS, matrices);
    }

    public int skinIndex() {
        return skinIndex;
    }

    public int jointCount() {
        return jointCount;
    }

    /** Number of floats in the palette, sixteen per joint. */
    public int floatCount() {
        return matrices.length;
    }

    public boolean isEmpty() {
        return jointCount == 0;
    }

    /** Returns all matrices, sixteen column-major floats per joint. */
    public float[] matrices() {
        return matrices.clone();
    }

    /** Returns one joint matrix, sixteen column-major floats. */
    public float[] matrix(int jointIndex) {
        requireJointIndex(jointIndex);
        int offset = jointIndex * MATRIX_FLOATS;
        float[] result = new float[MATRIX_FLOATS];
        System.arraycopy(matrices, offset, result, 0, MATRIX_FLOATS);
        return result;
    }

    /**
     * Copies the whole palette into a destination buffer, for example a mapped
     * uniform buffer. The destination must have room for {@link #floatCount()}
     * values starting at {@code offset}.
     */
    public void copyMatricesTo(float[] destination, int offset) {
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || offset > destination.length - matrices.length) {
            throw new IndexOutOfBoundsException(
                    "Destination range " + offset + ".." + (offset + matrices.length)
                            + " does not fit in a buffer of " + destination.length);
        }
        System.arraycopy(matrices, 0, destination, offset, matrices.length);
    }

    private void requireJointIndex(int jointIndex) {
        if (jointIndex < 0 || jointIndex >= jointCount) {
            throw new IndexOutOfBoundsException(
                    "Joint index " + jointIndex + " outside range 0.." + (jointCount - 1)
                            + " for skin " + skinIndex);
        }
    }
}
