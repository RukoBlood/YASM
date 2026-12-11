package ru.progrevgoev.yasm.render.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.GlStateBackup;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import ru.progrevgoev.yasm.render.Ps1RenderConfig;
import ru.progrevgoev.yasm.render.YasmModelRenderer;
import ru.progrevgoev.yasm.render.batch.MaterialBinding;
import ru.progrevgoev.yasm.render.batch.QueuedFrame;
import ru.progrevgoev.yasm.render.batch.QueuedPrimitive;
import ru.progrevgoev.yasm.render.batch.RenderPass;
import ru.progrevgoev.yasm.render.batch.RenderQueue;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.instance.ModelInstance;
import ru.progrevgoev.yasm.render.skinning.SkinnedPrimitive;
import ru.progrevgoev.yasm.render.skinning.SkinningPalette;
import ru.progrevgoev.yasm.render.skinning.SkinningPaletteBuffer;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Client-side PS1-style glTF renderer. This class owns GPU buffers, textures,
 * shader uniforms and draw submission; it never parses glTF data.
 *
 * <p>Geometry and textures are uploaded once per immutable {@link GltfModel}
 * and shared by every {@link ModelInstance}. Animation poses, skinning palettes
 * and visibility are instance state and are consumed per frame. Skinned
 * primitives ignore the transform of the node that instances the mesh, as
 * required by glTF 2.0.</p>
 *
 * <p>The renderer must be used on the Minecraft render thread. GPU resources are
 * released with {@link #close()}, which is also safe to call on resource reload.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class YasmGltfRenderer implements AutoCloseable {
    /**
     * Maximum number of joints in one skin. The value must match the
     * {@code SkinMatrices} array size in {@code yasm_gltf.json}/{@code .vsh}
     * and the model-level validation limit.
     */
    public static final int MAX_JOINTS = GltfModel.MAX_SKIN_JOINTS;

    private static final Logger LOGGER = LogUtils.getLogger();

    private final YasmModelRenderer renderListBuilder = new YasmModelRenderer();
    private final RenderQueue renderQueue = new RenderQueue();
    private final SkinningPaletteBuffer skinningBuffer = new SkinningPaletteBuffer(MAX_JOINTS);
    private final Map<GltfModel, GpuModel> gpuModels = new IdentityHashMap<>();
    private final Set<GltfModel> failedModels = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<String> reportedDrawErrors = new HashSet<>();
    private final Ps1RenderConfig config;

    @Nullable
    private GpuTexture whiteTexture;
    private boolean closed;
    private boolean shaderWarningLogged;

    public YasmGltfRenderer() {
        this(Ps1RenderConfig.DEFAULT);
    }

    public YasmGltfRenderer(Ps1RenderConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /**
     * Draws all visible primitives of {@code instance}. The pose stack must
     * contain the model-to-camera-relative transform (entity translation,
     * rotation and scale). The camera rotation from
     * {@link RenderSystem#getModelViewMatrix()} is prepended, matching vanilla
     * entity rendering in 1.21, where level rendering keeps the view rotation
     * outside the pose stack. The current projection matrix is used.
     */
    public void render(ModelInstance instance, PoseStack poseStack) {
        render(instance, poseStack, RenderSystem.getProjectionMatrix(),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
    }

    /**
     * Draws all visible primitives of {@code instance}.
     *
     * @param instance   runtime model instance with pose and visibility state
     * @param poseStack  transform from model space to camera-relative space
     * @param projection current projection matrix
     */
    public void render(ModelInstance instance, PoseStack poseStack, Matrix4f projection) {
        render(instance, poseStack, projection,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
    }

    /**
     * Draws all visible primitives of {@code instance}, sampling the vanilla
     * lightmap and overlay textures.
     *
     * @param instance     runtime model instance with pose and visibility state
     * @param poseStack    transform from model space to camera-relative space
     * @param packedLight  packed block/sky light coordinates
     * @param overlayCoord packed overlay texture coordinates
     */
    public void render(ModelInstance instance, PoseStack poseStack, int packedLight,
                       int overlayCoord) {
        render(instance, poseStack, RenderSystem.getProjectionMatrix(),
                packedLight, overlayCoord);
    }

    /**
     * Draws all visible primitives of {@code instance}, sampling the vanilla
     * lightmap and overlay textures.
     *
     * @param instance     runtime model instance with pose and visibility state
     * @param poseStack    transform from model space to camera-relative space
     * @param projection   current projection matrix
     * @param packedLight  packed block/sky light coordinates
     * @param overlayCoord packed overlay texture coordinates
     */
    public void render(ModelInstance instance, PoseStack poseStack, Matrix4f projection,
                       int packedLight, int overlayCoord) {
        RenderSystem.assertOnRenderThread();
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(poseStack, "poseStack");
        Objects.requireNonNull(projection, "projection");

        if (closed) {
            throw new IllegalStateException("Cannot render with a closed YasmGltfRenderer");
        }

        ShaderInstance shader = YasmShaders.gltfShader();
        if (shader == null) {
            if (!shaderWarningLogged) {
                shaderWarningLogged = true;
                LOGGER.warn("YASM glTF shader is not loaded yet; skipping model rendering");
            }
            return;
        }

        List<YasmModelRenderer.VisiblePrimitive> visible = renderListBuilder.buildRenderList(instance);
        if (visible.isEmpty()) {
            return;
        }

        GpuModel gpuModel = gpuModel(instance.model());
        if (gpuModel == null) {
            return;
        }

        Matrix4f baseModelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        baseModelView.mul(poseStack.last().pose());
        QueuedFrame frame = renderQueue.build(instance, visible, baseModelView);
        if (frame.isEmpty()) {
            return;
        }

        GpuTexture white = whiteTexture();
        if (white == null) {
            return;
        }

        // Capture every GL state value YASM changes so the next render stage
        // observes exactly what it observed before this model was drawn.
        GlStateBackup previousState = new GlStateBackup();
        RenderSystem.backupGlState(previousState);

        Minecraft minecraft = Minecraft.getInstance();
        boolean lightLayer = false;
        boolean overlay = false;

        try {
            // Bind the vanilla lightmap to texture unit 2 and the overlay
            // texture to unit 1. ShaderInstance.setDefaultUniforms copies the
            // global shader textures into Sampler1/Sampler2 before apply().
            minecraft.gameRenderer.lightTexture().turnOnLightLayer();
            lightLayer = true;
            minecraft.gameRenderer.overlayTexture().setupOverlayColor();
            overlay = true;

            shader.safeGetUniform("LightCoord").set(packedLight);
            shader.safeGetUniform("OverlayCoord").set(overlayCoord);

            drawPass(shader, instance, gpuModel, white, frame.opaque(),
                    RenderPass.OPAQUE, baseModelView, projection);
            drawPass(shader, instance, gpuModel, white, frame.mask(),
                    RenderPass.MASK, baseModelView, projection);
            drawPass(shader, instance, gpuModel, white, frame.blend(),
                    RenderPass.BLEND, baseModelView, projection);
        } finally {
            if (overlay) {
                minecraft.gameRenderer.overlayTexture().teardownOverlayColor();
            }
            if (lightLayer) {
                minecraft.gameRenderer.lightTexture().turnOffLightLayer();
            }
            RenderSystem.restoreGlState(previousState);
        }
    }

    private void drawPass(ShaderInstance shader, ModelInstance instance, GpuModel gpuModel,
                          GpuTexture white, List<QueuedPrimitive> items, RenderPass pass,
                          Matrix4f baseModelView, Matrix4f projection) {
        if (items.isEmpty()) {
            return;
        }

        applyPassState(pass);

        for (QueuedPrimitive item : items) {
            try {
                drawPrimitive(shader, instance, gpuModel, white, item, baseModelView, projection);
            } catch (RuntimeException e) {
                YasmModelRenderer.VisiblePrimitive primitive = item.primitive();
                String key = primitive.nodeIndex() + ":" + primitive.meshIndex() + ":"
                        + primitive.primitiveIndex();
                if (reportedDrawErrors.add(key)) {
                    LOGGER.error("Failed to draw glTF primitive {}: {}", key, e.getMessage());
                    LOGGER.debug("glTF draw failure", e);
                }
            }
        }
    }

    private void drawPrimitive(ShaderInstance shader, ModelInstance instance, GpuModel gpuModel,
                               GpuTexture white, QueuedPrimitive item,
                               Matrix4f baseModelView, Matrix4f projection) {
        GltfModel model = instance.model();
        YasmModelRenderer.VisiblePrimitive visible = item.primitive();
        GltfModel.Primitive primitive = visible.primitive();
        GpuPrimitive gpuPrimitive = gpuModel.primitive(
                visible.meshIndex(), visible.primitiveIndex());
        if (gpuPrimitive == null) {
            return;
        }

        GltfModel.Node node = model.nodes().get(visible.nodeIndex());
        boolean skinned = node.skinIndex() >= 0;

        Matrix4f modelView = new Matrix4f(baseModelView);
        if (!skinned) {
            modelView.mul(new Matrix4f().set(instance.pose().globalMatrix(visible.nodeIndex())));
        }

        MaterialBinding material = item.material();
        GpuTexture texture = gpuModel.texture(material.textureIndex());
        int textureId = !primitive.hasTexCoords() || texture == null
                ? white.id()
                : texture.id();

        if (material.doubleSided()) {
            RenderSystem.disableCull();
        } else {
            RenderSystem.enableCull();
        }

        shader.setDefaultUniforms(
                gpuPrimitive.mode(),
                modelView,
                projection,
                Minecraft.getInstance().getWindow()
        );
        shader.setSampler("Sampler0", textureId);
        applyMaterialUniforms(shader, material);

        if (skinned) {
            SkinnedPrimitive binding = SkinnedPrimitive.bind(model, node, primitive);
            SkinningPalette palette = binding.palette(instance.pose());
            shader.safeGetUniform("SkinMatrices").set(skinningBuffer.fill(palette));
            shader.safeGetUniform("Skinned").set(1);
        } else {
            shader.safeGetUniform("Skinned").set(0);
        }

        shader.apply();
        try {
            gpuPrimitive.vertexBuffer().bind();
            gpuPrimitive.draw();
        } finally {
            VertexBuffer.unbind();
            shader.clear();
        }
    }

    private static void applyMaterialUniforms(ShaderInstance shader, MaterialBinding binding) {
        float[] baseColor = binding.material().baseColorFactor();
        shader.safeGetUniform("BaseColor").set(baseColor[0], baseColor[1], baseColor[2], baseColor[3]);
        shader.safeGetUniform("AlphaCutoff").set(binding.material().alphaCutoff());
        shader.safeGetUniform("AlphaMode").set(switch (binding.material().alphaMode()) {
            case OPAQUE -> 0;
            case MASK -> 1;
            case BLEND -> 2;
        });
    }

    private static void applyPassState(RenderPass pass) {
        switch (pass) {
            case OPAQUE, MASK -> {
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(true);
                RenderSystem.disableBlend();
            }
            case BLEND -> {
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
            }
        }
    }

    @Nullable
    private GpuModel gpuModel(GltfModel model) {
        GpuModel gpuModel = gpuModels.get(model);
        if (gpuModel != null) {
            return gpuModel;
        }
        if (failedModels.contains(model)) {
            return null;
        }

        GpuModel created = new GpuModel(model, config);
        try {
            created.upload();
        } catch (RuntimeException e) {
            created.close();
            // Do not retry a deterministic upload failure every frame.
            failedModels.add(model);
            LOGGER.error("Failed to upload glTF model {}: {}", model.source(), e.getMessage());
            LOGGER.debug("glTF model upload failure", e);
            return null;
        }

        gpuModels.put(model, created);
        return created;
    }

    @Nullable
    private GpuTexture whiteTexture() {
        if (whiteTexture == null) {
            try {
                whiteTexture = GpuTexture.createSolid(0xFFFFFFFF);
            } catch (RuntimeException e) {
                LOGGER.error("Failed to create the YASM fallback texture: {}", e.getMessage());
                LOGGER.debug("Fallback texture creation failure", e);
                return null;
            }
        }
        return whiteTexture;
    }

    /** Releases the GPU resources of one model. */
    public void release(GltfModel model) {
        Objects.requireNonNull(model, "model");
        failedModels.remove(model);
        GpuModel gpuModel = gpuModels.remove(model);
        if (gpuModel != null) {
            gpuModel.close();
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;

        for (GpuModel gpuModel : gpuModels.values()) {
            gpuModel.close();
        }
        gpuModels.clear();
        failedModels.clear();

        if (whiteTexture != null) {
            whiteTexture.close();
            whiteTexture = null;
        }
    }
}
