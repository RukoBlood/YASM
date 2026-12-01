package ru.progrevgoev.yasm.render.mesh;

import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.skinning.SkinnedPrimitive;

import java.util.Objects;

/**
 * Converts a validated {@link GltfModel.Primitive} into the packed layout used
 * by the GPU renderer.
 *
 * <p>This class deliberately contains no Minecraft rendering code. It performs
 * the CPU-side validation and data normalization that can be tested without a
 * graphics context: missing attributes are replaced with safe defaults,
 * normals are quantized to signed bytes, weights are normalized and non-indexed
 * primitives receive sequential indices. Line loops are expanded to plain line
 * lists because the renderer draws indexed line lists.</p>
 */
public final class PrimitivePacker {
    private static final float NORMAL_LENGTH_EPSILON = 1.0e-12f;

    private PrimitivePacker() {
    }

    public static PackedPrimitive pack(GltfModel.Primitive primitive) {
        Objects.requireNonNull(primitive, "primitive");

        int vertexCount = primitive.vertexCount();
        float[] positions = primitive.positions();
        byte[] normals = packNormals(primitive.normals(), vertexCount);
        float[] uvs = packUvs(primitive.texCoords0(), vertexCount);
        boolean skinned = primitive.isSkinned();
        float[] joints = packJoints(primitive.joints0(), vertexCount);
        float[] weights = skinned
                ? SkinnedPrimitive.normalizeWeights(primitive.weights0())
                : new float[vertexCount * 4];

        PackedPrimitive.Mode mode = modeOf(primitive.mode());
        int[] indices = primitive.indices().length == 0
                ? sequentialIndices(vertexCount)
                : primitive.indices();

        if (primitive.mode() == 2) {
            // glTF LINE_LOOP: expand every edge, including the closing one, so
            // the result is a plain line list with two indices per segment.
            indices = lineListFromLoop(indices);
            mode = PackedPrimitive.Mode.LINES;
        }

        validateIndexCount(mode, indices.length);
        return new PackedPrimitive(mode, skinned, positions, normals, uvs, joints, weights, indices);
    }

    private static PackedPrimitive.Mode modeOf(int gltfMode) {
        return switch (gltfMode) {
            case 1 -> PackedPrimitive.Mode.LINES;
            case 2 -> PackedPrimitive.Mode.LINES;
            case 3 -> PackedPrimitive.Mode.LINE_STRIP;
            case 4 -> PackedPrimitive.Mode.TRIANGLES;
            case 5 -> PackedPrimitive.Mode.TRIANGLE_STRIP;
            case 6 -> PackedPrimitive.Mode.TRIANGLE_FAN;
            case 0 -> throw new IllegalArgumentException(
                    "POINTS primitives are not supported by the YASM renderer");
            default -> throw new IllegalArgumentException("Unsupported glTF primitive mode: " + gltfMode);
        };
    }

    private static byte[] packNormals(float[] source, int vertexCount) {
        byte[] packed = new byte[vertexCount * 3];
        if (source.length == 0) {
            return packed;
        }
        for (int vertex = 0; vertex < vertexCount; vertex++) {
            int offset = vertex * 3;
            float x = source[offset];
            float y = source[offset + 1];
            float z = source[offset + 2];
            float lengthSquared = x * x + y * y + z * z;
            if (!Float.isFinite(lengthSquared) || lengthSquared <= NORMAL_LENGTH_EPSILON) {
                continue;
            }
            float inverseLength = (float) (1.0 / Math.sqrt(lengthSquared));
            packed[offset] = quantizeNormal(x * inverseLength);
            packed[offset + 1] = quantizeNormal(y * inverseLength);
            packed[offset + 2] = quantizeNormal(z * inverseLength);
        }
        return packed;
    }

    private static byte quantizeNormal(float component) {
        int value = Math.round(component * 127.0f);
        value = Math.max(-127, Math.min(127, value));
        return (byte) value;
    }

    private static float[] packUvs(float[] source, int vertexCount) {
        float[] packed = new float[vertexCount * 2];
        if (source.length != 0) {
            System.arraycopy(source, 0, packed, 0, packed.length);
        }
        return packed;
    }

    private static float[] packJoints(int[] source, int vertexCount) {
        float[] packed = new float[vertexCount * 4];
        if (source.length == 0) {
            return packed;
        }
        for (int i = 0; i < source.length; i++) {
            if (source[i] < 0) {
                throw new IllegalArgumentException("Joint index cannot be negative");
            }
            packed[i] = source[i];
        }
        return packed;
    }

    private static int[] sequentialIndices(int vertexCount) {
        int[] indices = new int[vertexCount];
        for (int i = 0; i < vertexCount; i++) {
            indices[i] = i;
        }
        return indices;
    }

    private static int[] lineListFromLoop(int[] indices) {
        if (indices.length < 2) {
            throw new IllegalArgumentException(
                    "LINE_LOOP requires at least two indices, got " + indices.length);
        }
        int[] lines = new int[indices.length * 2];
        for (int i = 0; i < indices.length; i++) {
            lines[i * 2] = indices[i];
            lines[i * 2 + 1] = indices[(i + 1) % indices.length];
        }
        return lines;
    }

    private static void validateIndexCount(PackedPrimitive.Mode mode, int indexCount) {
        switch (mode) {
            case TRIANGLES -> {
                if (indexCount < 3 || indexCount % 3 != 0) {
                    throw new IllegalArgumentException(
                            "TRIANGLES index count must be a positive multiple of 3, got " + indexCount);
                }
            }
            case TRIANGLE_STRIP, TRIANGLE_FAN -> {
                if (indexCount < 3) {
                    throw new IllegalArgumentException(
                            mode + " requires at least three indices, got " + indexCount);
                }
            }
            case LINES -> {
                if (indexCount < 2 || indexCount % 2 != 0) {
                    throw new IllegalArgumentException(
                            "LINES index count must be a positive multiple of 2, got " + indexCount);
                }
            }
            case LINE_STRIP -> {
                if (indexCount < 2) {
                    throw new IllegalArgumentException(
                            "LINE_STRIP requires at least two indices, got " + indexCount);
                }
            }
        }
    }
}
