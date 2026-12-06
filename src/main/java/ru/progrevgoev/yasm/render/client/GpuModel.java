package ru.progrevgoev.yasm.render.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.slf4j.Logger;
import ru.progrevgoev.yasm.render.Ps1RenderConfig;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.gltf.GltfTexture;
import ru.progrevgoev.yasm.render.mesh.PackedPrimitive;
import ru.progrevgoev.yasm.render.mesh.PrimitivePacker;

import java.io.IOException;
import java.util.List;

/**
 * GPU resources for one immutable {@link GltfModel}.
 *
 * <p>The model data is shared between characters, so buffers and textures are
 * uploaded once per model and reused by every {@code ModelInstance}. Individual
 * upload failures are logged and the affected primitive or texture is skipped,
 * which keeps a partially malformed model from taking down the whole renderer.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class GpuModel implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final GltfModel model;
    private final Ps1RenderConfig config;

    private GpuTexture[] textures = new GpuTexture[0];
    private GpuPrimitive[][] primitives = new GpuPrimitive[0][];
    private boolean uploaded;
    private boolean closed;

    public GpuModel(GltfModel model, Ps1RenderConfig config) {
        this.model = model;
        this.config = config;
    }

    public void upload() {
        RenderSystem.assertOnRenderThread();
        if (closed) {
            throw new IllegalStateException("Cannot upload a closed GpuModel");
        }
        if (uploaded) {
            return;
        }

        // Reject oversized skins before any texture or buffer is uploaded. The
        // loader validates assets, but this boundary also covers models built
        // programmatically or by future import paths.
        model.validateSkinJointLimits();

        uploadTextures();
        uploadPrimitives();
        uploaded = true;
    }

    private void uploadTextures() {
        List<GltfTexture> sourceTextures = model.textures();
        GpuTexture[] uploadedTextures = new GpuTexture[sourceTextures.size()];

        for (int i = 0; i < sourceTextures.size(); i++) {
            GltfTexture source = sourceTextures.get(i);
            try {
                uploadedTextures[i] = GpuTexture.create(source, config.nearestFiltering());
            } catch (IOException | RuntimeException e) {
                LOGGER.error("Failed to upload glTF texture {} ({}): {}",
                        i, source.name(), e.getMessage());
                LOGGER.debug("glTF texture upload failure", e);
            }
        }

        textures = uploadedTextures;
    }

    private void uploadPrimitives() {
        List<GltfModel.Mesh> meshes = model.meshes();
        GpuPrimitive[][] uploadedPrimitives = new GpuPrimitive[meshes.size()][];

        for (int meshIndex = 0; meshIndex < meshes.size(); meshIndex++) {
            List<GltfModel.Primitive> sourcePrimitives = meshes.get(meshIndex).primitives();
            GpuPrimitive[] meshPrimitives = new GpuPrimitive[sourcePrimitives.size()];

            for (int primitiveIndex = 0; primitiveIndex < sourcePrimitives.size(); primitiveIndex++) {
                GltfModel.Primitive source = sourcePrimitives.get(primitiveIndex);
                try {
                    PackedPrimitive packed = PrimitivePacker.pack(source);
                    meshPrimitives[primitiveIndex] = GpuPrimitive.upload(packed);
                } catch (RuntimeException e) {
                    LOGGER.error("Failed to upload mesh {} primitive {} ({}): {}",
                            meshIndex, primitiveIndex, source.materialSlot(), e.getMessage());
                    LOGGER.debug("glTF primitive upload failure", e);
                }
            }

            uploadedPrimitives[meshIndex] = meshPrimitives;
        }

        primitives = uploadedPrimitives;
    }

    /** Returns null when the texture was not uploaded or the index is invalid. */
    public GpuTexture texture(int textureIndex) {
        if (textureIndex < 0 || textureIndex >= textures.length) {
            return null;
        }
        return textures[textureIndex];
    }

    /** Returns null when the primitive was not uploaded or the indices are invalid. */
    public GpuPrimitive primitive(int meshIndex, int primitiveIndex) {
        if (meshIndex < 0 || meshIndex >= primitives.length) {
            return null;
        }
        GpuPrimitive[] meshPrimitives = primitives[meshIndex];
        if (primitiveIndex < 0 || primitiveIndex >= meshPrimitives.length) {
            return null;
        }
        return meshPrimitives[primitiveIndex];
    }

    public boolean isUploaded() {
        return uploaded;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;

        for (GpuTexture texture : textures) {
            if (texture != null) {
                texture.close();
            }
        }
        for (GpuPrimitive[] meshPrimitives : primitives) {
            if (meshPrimitives == null) {
                continue;
            }
            for (GpuPrimitive primitive : meshPrimitives) {
                if (primitive != null) {
                    primitive.close();
                }
            }
        }

        textures = new GpuTexture[0];
        primitives = new GpuPrimitive[0][];
        uploaded = false;
    }
}
