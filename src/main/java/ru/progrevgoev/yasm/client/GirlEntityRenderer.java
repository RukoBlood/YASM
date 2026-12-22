package ru.progrevgoev.yasm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import ru.progrevgoev.yasm.command.YasmDebugCommand;
import ru.progrevgoev.yasm.entity.EntityGirl;
import ru.progrevgoev.yasm.render.client.BoneDebugRenderer;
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

    /** Vanilla {@code LivingEntityRenderer.getFlipDegrees} default. */
    private static final float DEATH_TILT_DEGREES = 90.0F;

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
                float scale = entity.getScale();
                poseStack.scale(scale, scale, scale);
                poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));

                // Mirror vanilla LivingEntityRenderer.setupRotations: dead
                // living entities tip sideways around their facing axis. The
                // sign is inverted because this model faces +Z while vanilla
                // models face -Z, so model-local axes are rotated 180 degrees.
                if (entity.deathTime > 0) {
                    float tilt = ((float) entity.deathTime + partialTick - 1.0F) / 20.0F * 1.6F;
                    tilt = Mth.sqrt(tilt);
                    if (tilt > 1.0F) {
                        tilt = 1.0F;
                    }
                    poseStack.mulPose(Axis.ZP.rotationDegrees(-tilt * DEATH_TILT_DEGREES));
                }

                int overlayCoord = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);
                manager.renderer().render(instance, poseStack, packedLight, overlayCoord);

                if (YasmDebugCommand.showBones()) {
                    BoneDebugRenderer.render(instance, poseStack, bufferSource);
                }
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
