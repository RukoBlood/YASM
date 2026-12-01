package ru.progrevgoev.yasm.render.skinning;

import java.util.Arrays;
import java.util.Objects;

/**
 * Fixed-size CPU buffer for a {@link SkinningPalette} uniform array.
 *
 * <p>The GPU shader declares a fixed-size matrix array, so palettes with fewer
 * joints must be padded. This class copies the palette into the beginning of the
 * buffer and zeroes the remaining entries. A palette that exceeds the configured
 * limit is rejected instead of silently reading outside the shader array.</p>
 */
public final class SkinningPaletteBuffer {
    private static final int MATRIX_FLOATS = 16;

    private final int maxJoints;
    private final float[] data;

    public SkinningPaletteBuffer(int maxJoints) {
        if (maxJoints <= 0) {
            throw new IllegalArgumentException("Maximum joint count must be positive");
        }
        this.maxJoints = maxJoints;
        this.data = new float[maxJoints * MATRIX_FLOATS];
    }

    public int maxJoints() {
        return maxJoints;
    }

    public int floatCount() {
        return data.length;
    }

    /**
     * Copies {@code palette} into this buffer and zero-fills the unused joints.
     * The returned array is the internal storage; it is valid until the next
     * {@code fill} call and must not be modified by the caller.
     */
    public float[] fill(SkinningPalette palette) {
        Objects.requireNonNull(palette, "palette");
        if (palette.jointCount() > maxJoints) {
            throw new IllegalArgumentException(
                    "Skin " + palette.skinIndex() + " has " + palette.jointCount()
                            + " joints, but the GPU palette supports at most " + maxJoints);
        }

        Arrays.fill(data, 0.0f);
        palette.copyMatricesTo(data, 0);
        return data;
    }

    /** Returns the internal storage. See {@link #fill(SkinningPalette)}. */
    public float[] data() {
        return data;
    }
}
