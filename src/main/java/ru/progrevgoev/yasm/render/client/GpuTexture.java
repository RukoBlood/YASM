package ru.progrevgoev.yasm.render.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import ru.progrevgoev.yasm.render.gltf.GltfTexture;

import java.io.IOException;

/**
 * One uploaded glTF texture. The encoded PNG bytes live in the immutable
 * {@link GltfTexture}; this class owns the GL texture and releases it with
 * {@link #close()}.
 */
@OnlyIn(Dist.CLIENT)
public final class GpuTexture implements AutoCloseable {
    private static final int GL_TEXTURE_2D = 3553;
    private static final int GL_TEXTURE_MAG_FILTER = 10240;
    private static final int GL_TEXTURE_MIN_FILTER = 10241;
    private static final int GL_TEXTURE_WRAP_S = 10242;
    private static final int GL_TEXTURE_WRAP_T = 10243;

    private static final int GL_NEAREST = 9728;
    private static final int GL_LINEAR = 9729;
    private static final int GL_REPEAT = 10497;
    private static final int GL_CLAMP_TO_EDGE = 33071;
    private static final int GL_MIRRORED_REPEAT = 33648;

    private final DynamicTexture texture;

    private GpuTexture(DynamicTexture texture) {
        this.texture = texture;
    }

    public static GpuTexture create(GltfTexture source, boolean nearestFiltering) throws IOException {
        RenderSystem.assertOnRenderThread();

        NativeImage image = NativeImage.read(source.data());
        if (image.getWidth() != source.width() || image.getHeight() != source.height()) {
            int width = image.getWidth();
            int height = image.getHeight();
            image.close();
            throw new IOException(
                    "Texture \"" + source.name() + "\" declares " + source.width() + "x" + source.height()
                            + " but the PNG is " + width + "x" + height);
        }

        DynamicTexture texture;
        try {
            texture = new DynamicTexture(image);
        } catch (RuntimeException e) {
            image.close();
            throw e;
        }

        applySampler(texture, source, nearestFiltering);
        return new GpuTexture(texture);
    }

    private static void applySampler(DynamicTexture texture, GltfTexture source, boolean nearestFiltering) {
        texture.bind();

        int magFilter = nearestFiltering ? GL_NEAREST : magFilter(source.magFilter());
        int minFilter = nearestFiltering ? GL_NEAREST : minFilter(source.minFilter());

        GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, magFilter);
        GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, minFilter);
        GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrapMode(source.wrapS()));
        GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrapMode(source.wrapT()));
    }

    /**
     * glTF defines LINEAR as the default magnification filter. The PS1
     * nearest-filtering option overrides this when enabled.
     */
    private static int magFilter(GltfTexture.MagFilter filter) {
        if (filter == null) {
            return GL_LINEAR;
        }
        return switch (filter) {
            case NEAREST -> GL_NEAREST;
            case LINEAR -> GL_LINEAR;
        };
    }

    /**
     * glTF defines LINEAR_MIPMAP_LINEAR as the default minification filter.
     * Mipmaps are not generated for runtime glTF textures, so the default and
     * every mipmapped filter are downgraded to their non-mipmapped equivalent.
     */
    private static int minFilter(GltfTexture.MinFilter filter) {
        if (filter == null) {
            return GL_LINEAR;
        }
        return switch (filter) {
            case NEAREST, NEAREST_MIPMAP_NEAREST, NEAREST_MIPMAP_LINEAR -> GL_NEAREST;
            case LINEAR, LINEAR_MIPMAP_NEAREST, LINEAR_MIPMAP_LINEAR -> GL_LINEAR;
        };
    }

    private static int wrapMode(GltfTexture.WrapMode mode) {
        return switch (mode) {
            case REPEAT -> GL_REPEAT;
            case CLAMP_TO_EDGE -> GL_CLAMP_TO_EDGE;
            case MIRRORED_REPEAT -> GL_MIRRORED_REPEAT;
        };
    }

    /** Creates a one-pixel texture used when a material has no usable texture. */
    public static GpuTexture createSolid(int argb) {
        RenderSystem.assertOnRenderThread();

        NativeImage image = new NativeImage(1, 1, false);
        image.setPixelRGBA(0, 0, argb);

        DynamicTexture texture;
        try {
            texture = new DynamicTexture(image);
        } catch (RuntimeException e) {
            image.close();
            throw e;
        }

        texture.setFilter(false, false);
        texture.bind();
        GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return new GpuTexture(texture);
    }

    public int id() {
        return texture.getId();
    }

    @Override
    public void close() {
        texture.close();
    }
}
