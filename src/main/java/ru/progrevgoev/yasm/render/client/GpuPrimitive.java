package ru.progrevgoev.yasm.render.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.system.MemoryUtil;
import ru.progrevgoev.yasm.render.mesh.PackedPrimitive;

/**
 * Uploaded vertex and index buffers for one primitive. Instances are created on
 * the render thread and must be closed on the render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class GpuPrimitive implements AutoCloseable {
    // Minecraft's VertexFormat.Mode.LINES is a quad-expansion mode used by the
    // vanilla line shader, so it is not suitable for indexed GL_LINES geometry.
    // The renderer therefore submits the primitive with the real OpenGL mode.
    private static final int GL_LINES = 1;
    private static final int GL_LINE_STRIP = 3;
    private static final int GL_TRIANGLES = 4;
    private static final int GL_TRIANGLE_STRIP = 5;
    private static final int GL_TRIANGLE_FAN = 6;

    private final VertexBuffer vertexBuffer;
    private final VertexFormat.Mode mode;
    private final VertexFormat.IndexType indexType;
    private final int glMode;
    private final int indexCount;

    private GpuPrimitive(VertexBuffer vertexBuffer, VertexFormat.Mode mode,
                         VertexFormat.IndexType indexType, int glMode, int indexCount) {
        this.vertexBuffer = vertexBuffer;
        this.mode = mode;
        this.indexType = indexType;
        this.glMode = glMode;
        this.indexCount = indexCount;
    }

    public static GpuPrimitive upload(PackedPrimitive packed) {
        RenderSystem.assertOnRenderThread();

        VertexFormat format = GltfVertexFormat.FORMAT;
        int vertexSize = format.getVertexSize();
        int vertexCount = packed.vertexCount();
        int[] indices = packed.indices();
        VertexFormat.Mode mode = toVertexMode(packed.mode());
        VertexFormat.IndexType indexType = VertexFormat.IndexType.least(vertexCount);

        ByteBufferBuilder vertexBuilder = new ByteBufferBuilder(Math.max(1, vertexCount * vertexSize));
        ByteBufferBuilder indexBuilder = null;
        VertexBuffer vertexBuffer = null;

        try {
            writeVertices(vertexBuilder, vertexSize, packed);
            ByteBufferBuilder.Result vertexResult = vertexBuilder.build();
            if (vertexResult == null) {
                throw new IllegalStateException("Packed primitive produced no vertex data");
            }

            indexBuilder = new ByteBufferBuilder(Math.max(1, indices.length * indexType.bytes));
            for (int index : indices) {
                long pointer = indexBuilder.reserve(indexType.bytes);
                if (indexType == VertexFormat.IndexType.SHORT) {
                    MemoryUtil.memPutShort(pointer, (short) index);
                } else {
                    MemoryUtil.memPutInt(pointer, index);
                }
            }
            ByteBufferBuilder.Result indexResult = indexBuilder.build();
            if (indexResult == null) {
                throw new IllegalStateException("Packed primitive produced no index data");
            }

            MeshData mesh = new MeshData(
                    vertexResult,
                    new MeshData.DrawState(format, vertexCount, indices.length, mode, indexType)
            );
            vertexBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            // VertexBuffer.upload configures the currently bound VAO, so bind
            // this buffer's VAO before uploading vertex attributes and indices.
            vertexBuffer.bind();
            try {
                vertexBuffer.upload(mesh);
                vertexBuffer.uploadIndexBuffer(indexResult);
            } finally {
                VertexBuffer.unbind();
            }

            return new GpuPrimitive(vertexBuffer, mode, indexType,
                    toGlMode(packed.mode()), indices.length);
        } catch (RuntimeException e) {
            if (vertexBuffer != null) {
                vertexBuffer.close();
            }
            throw e;
        } finally {
            vertexBuilder.close();
            if (indexBuilder != null) {
                indexBuilder.close();
            }
        }
    }

    private static void writeVertices(ByteBufferBuilder builder, int vertexSize, PackedPrimitive packed) {
        VertexFormat format = GltfVertexFormat.FORMAT;
        int positionOffset = format.getOffset(VertexFormatElement.POSITION);
        int uvOffset = format.getOffset(VertexFormatElement.UV0);
        int normalOffset = format.getOffset(VertexFormatElement.NORMAL);
        int jointsOffset = format.getOffset(GltfVertexFormat.JOINTS);
        int weightsOffset = format.getOffset(GltfVertexFormat.WEIGHTS);

        float[] positions = packed.positions();
        byte[] normals = packed.normals();
        float[] uvs = packed.uvs();
        float[] joints = packed.joints();
        float[] weights = packed.weights();

        for (int vertex = 0; vertex < packed.vertexCount(); vertex++) {
            long base = builder.reserve(vertexSize);

            int position = vertex * 3;
            MemoryUtil.memPutFloat(base + positionOffset, positions[position]);
            MemoryUtil.memPutFloat(base + positionOffset + 4L, positions[position + 1]);
            MemoryUtil.memPutFloat(base + positionOffset + 8L, positions[position + 2]);

            int uv = vertex * 2;
            MemoryUtil.memPutFloat(base + uvOffset, uvs[uv]);
            MemoryUtil.memPutFloat(base + uvOffset + 4L, uvs[uv + 1]);

            int normal = vertex * 3;
            MemoryUtil.memPutByte(base + normalOffset, normals[normal]);
            MemoryUtil.memPutByte(base + normalOffset + 1L, normals[normal + 1]);
            MemoryUtil.memPutByte(base + normalOffset + 2L, normals[normal + 2]);

            int influence = vertex * 4;
            for (int i = 0; i < 4; i++) {
                MemoryUtil.memPutFloat(base + jointsOffset + (long) i * 4L, joints[influence + i]);
                MemoryUtil.memPutFloat(base + weightsOffset + (long) i * 4L, weights[influence + i]);
            }
        }
    }

    private static VertexFormat.Mode toVertexMode(PackedPrimitive.Mode mode) {
        return switch (mode) {
            case TRIANGLES -> VertexFormat.Mode.TRIANGLES;
            case TRIANGLE_STRIP -> VertexFormat.Mode.TRIANGLE_STRIP;
            case TRIANGLE_FAN -> VertexFormat.Mode.TRIANGLE_FAN;
            case LINES -> VertexFormat.Mode.LINES;
            case LINE_STRIP -> VertexFormat.Mode.LINE_STRIP;
        };
    }

    private static int toGlMode(PackedPrimitive.Mode mode) {
        return switch (mode) {
            case TRIANGLES -> GL_TRIANGLES;
            case TRIANGLE_STRIP -> GL_TRIANGLE_STRIP;
            case TRIANGLE_FAN -> GL_TRIANGLE_FAN;
            case LINES -> GL_LINES;
            case LINE_STRIP -> GL_LINE_STRIP;
        };
    }

    /**
     * Draws the uploaded index buffer with this primitive's real OpenGL mode.
     * The vertex buffer's VAO must already be bound.
     */
    public void draw() {
        RenderSystem.drawElements(glMode, indexCount, indexType.asGLType);
    }

    public VertexBuffer vertexBuffer() {
        return vertexBuffer;
    }

    public VertexFormat.Mode mode() {
        return mode;
    }

    public int indexCount() {
        return indexCount;
    }

    @Override
    public void close() {
        vertexBuffer.close();
    }
}
