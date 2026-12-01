package ru.progrevgoev.yasm.render.mesh;

import java.util.Objects;

/**
 * Renderer-independent, GPU-friendly snapshot of one glTF primitive.
 *
 * <p>The data is already de-normalized into the layout used by the YASM GPU
 * vertex format: positions are xyz floats, normals are signed bytes, texture
 * coordinates are uv floats and joint influences are four floats each. Weights
 * are normalized to sum to one per vertex. An unskinned primitive still stores
 * zeroed joint and weight attributes so a single vertex format can be used for
 * every primitive.</p>
 *
 * <p>Instances are immutable. The renderer may upload the arrays directly; the
 * accessors return defensive copies to keep the model data read-only.</p>
 */
public final class PackedPrimitive {
    public enum Mode {
        TRIANGLES,
        TRIANGLE_STRIP,
        TRIANGLE_FAN,
        LINES,
        LINE_STRIP
    }

    private final Mode mode;
    private final boolean skinned;
    private final int vertexCount;
    private final float[] positions;
    private final byte[] normals;
    private final float[] uvs;
    private final float[] joints;
    private final float[] weights;
    private final int[] indices;

    public PackedPrimitive(Mode mode, boolean skinned, float[] positions, byte[] normals,
                           float[] uvs, float[] joints, float[] weights, int[] indices) {
        this.mode = Objects.requireNonNull(mode, "mode");
        this.skinned = skinned;
        Objects.requireNonNull(positions, "positions");
        Objects.requireNonNull(normals, "normals");
        Objects.requireNonNull(uvs, "uvs");
        Objects.requireNonNull(joints, "joints");
        Objects.requireNonNull(weights, "weights");
        Objects.requireNonNull(indices, "indices");

        if (positions.length == 0 || positions.length % 3 != 0) {
            throw new IllegalArgumentException("Packed positions must contain xyz triples");
        }
        this.vertexCount = positions.length / 3;
        if (normals.length != vertexCount * 3) {
            throw new IllegalArgumentException("Packed normals must contain three bytes per vertex");
        }
        if (uvs.length != vertexCount * 2) {
            throw new IllegalArgumentException("Packed UVs must contain two floats per vertex");
        }
        if (joints.length != vertexCount * 4) {
            throw new IllegalArgumentException("Packed joints must contain four floats per vertex");
        }
        if (weights.length != vertexCount * 4) {
            throw new IllegalArgumentException("Packed weights must contain four floats per vertex");
        }
        if (indices.length == 0) {
            throw new IllegalArgumentException("Packed primitive must contain indices");
        }
        for (int index : indices) {
            if (index < 0 || index >= vertexCount) {
                throw new IllegalArgumentException(
                        "Packed index " + index + " is outside vertex range 0.." + (vertexCount - 1));
            }
        }
        if (!skinned) {
            for (float joint : joints) {
                if (joint != 0.0f) {
                    throw new IllegalArgumentException("An unskinned primitive must have zero joint attributes");
                }
            }
        }

        this.positions = positions.clone();
        this.normals = normals.clone();
        this.uvs = uvs.clone();
        this.joints = joints.clone();
        this.weights = weights.clone();
        this.indices = indices.clone();
    }

    public Mode mode() { return mode; }
    public boolean isSkinned() { return skinned; }
    public int vertexCount() { return vertexCount; }
    public int indexCount() { return indices.length; }
    public float[] positions() { return positions.clone(); }
    public byte[] normals() { return normals.clone(); }
    public float[] uvs() { return uvs.clone(); }
    public float[] joints() { return joints.clone(); }
    public float[] weights() { return weights.clone(); }
    public int[] indices() { return indices.clone(); }
}
