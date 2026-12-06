package ru.progrevgoev.yasm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import ru.progrevgoev.yasm.entity.EntityGirl;
import ru.progrevgoev.yasm.render.instance.ModelInstance;

/**
 * Entity renderer that draws a YASM {@link EntityGirl} through the custom glTF
 * pipeline.
 *
 * <p>The model is authored in glTF space: +Y is up and +Z is the front of the
 * asset. Minecraft yaw 0 also faces +Z, so the model is rotated by
 * {@code -bodyYaw} without the 180-degree correction used by vanilla living
 * models, whose built-in geometry faces -Z.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class GirlEntityRenderer<T extends EntityGirl> extends EntityRenderer<T> {
    private static final ResourceLocation FALLBACK_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/misc/unknown_pack.png");

    public GirlEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(T entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        GltfModelManager manager = GltfModelManager.get();
        ModelInstance instance = manager.instanceFor(entity);
        if (instance != null) {
            poseStack.pushPose();
            try {
                float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
                poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
                float scale = entity.getScale();
                poseStack.scale(scale, scale, scale);
                manager.renderer().render(instance, poseStack);
            } finally {
                poseStack.popPose();
            }
        }

        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        // YASM binds glTF textures directly. This value only satisfies vanilla
        // code paths that query an entity renderer for a fallback texture.
        return FALLBACK_TEXTURE;
    }
}
