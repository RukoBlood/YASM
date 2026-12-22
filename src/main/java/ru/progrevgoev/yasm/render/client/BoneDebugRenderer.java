package ru.progrevgoev.yasm.render.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.instance.ModelInstance;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Draws the skeleton of a glTF model as a debug overlay.
 *
 * <p>Every skin joint is drawn as a colored octahedral bone between the joint
 * and its child joints. Leaf joints get a short bone along their local
 * {@code +Y} axis. The bones ignore depth so they stay visible inside the
 * skinned mesh.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class BoneDebugRenderer {
    private static final float RING_POSITION_FACTOR = 0.1F;
    private static final float RING_RADIUS_FACTOR = 0.08F;
    private static final float MIN_RING_RADIUS = 0.03F;
    private static final float LEAF_LENGTH = 0.25F;
    private static final float MIN_BONE_LENGTH = 1.0e-5F;
    private static final float FACE_ALPHA = 0.35F;
    private static final float LINE_ALPHA = 1.0F;
    private static final float GOLDEN_RATIO_CONJUGATE = 0.61803398875F;

    private static final RenderType BONE_FACES = RenderType.create(
            "yasm_bone_faces",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            262144,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false)
    );

    private static final RenderType BONE_LINES = RenderType.create(
            "yasm_bone_lines",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.LINES,
            262144,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false)
    );

    private BoneDebugRenderer() {
    }

    /**
     * Submits the skeleton overlay of {@code instance} to {@code bufferSource}.
     * {@code poseStack} must already contain the model-to-world entity transform.
     */
    public static void render(ModelInstance instance, PoseStack poseStack,
                              MultiBufferSource bufferSource) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(poseStack, "poseStack");
        Objects.requireNonNull(bufferSource, "bufferSource");

        if (!instance.isVisible()) {
            return;
        }

        GltfModel model = instance.model();
        if (model.skinCount() == 0) {
            return;
        }

        boolean[] jointNodes = new boolean[model.nodeCount()];
        for (GltfModel.Skin skin : model.skins()) {
            for (int nodeIndex : skin.jointNodeIndices()) {
                jointNodes[nodeIndex] = true;
            }
        }

        SkeletonPose pose = instance.pose();
        List<Octahedron> bones = new ArrayList<>();

        for (int nodeIndex = 0; nodeIndex < model.nodeCount(); nodeIndex++) {
            if (!jointNodes[nodeIndex]) {
                continue;
            }

            float[] global = pose.globalMatrix(nodeIndex);
            float headX = global[12];
            float headY = global[13];
            float headZ = global[14];

            GltfModel.Node node = model.nodes().get(nodeIndex);
            boolean hasJointChild = false;

            for (int childIndex : node.childIndices()) {
                if (childIndex < 0 || childIndex >= jointNodes.length
                        || !jointNodes[childIndex]) {
                    continue;
                }
                hasJointChild = true;

                float[] childGlobal = pose.globalMatrix(childIndex);
                Octahedron bone = octahedron(
                        headX, headY, headZ,
                        childGlobal[12], childGlobal[13], childGlobal[14],
                        bones.size()
                );
                if (bone != null) {
                    bones.add(bone);
                }
            }

            if (!hasJointChild) {
                // glTF does not store a bone tail for leaf joints. Point a short
                // bone along local +Y, which is the Blender bone axis.
                float dirX = global[4];
                float dirY = global[5];
                float dirZ = global[6];
                float directionLength = (float) Math.sqrt(
                        dirX * dirX + dirY * dirY + dirZ * dirZ);
                if (!(directionLength > MIN_BONE_LENGTH) || !Float.isFinite(directionLength)) {
                    dirX = 0.0F;
                    dirY = 1.0F;
                    dirZ = 0.0F;
                } else {
                    dirX /= directionLength;
                    dirY /= directionLength;
                    dirZ /= directionLength;
                }

                Octahedron bone = octahedron(
                        headX, headY, headZ,
                        headX + dirX * LEAF_LENGTH,
                        headY + dirY * LEAF_LENGTH,
                        headZ + dirZ * LEAF_LENGTH,
                        bones.size()
                );
                if (bone != null) {
                    bones.add(bone);
                }
            }
        }

        if (bones.isEmpty()) {
            return;
        }

        Matrix4f matrix = poseStack.last().pose();

        VertexConsumer faces = bufferSource.getBuffer(BONE_FACES);
        for (Octahedron bone : bones) {
            drawFaces(faces, matrix, bone);
        }

        VertexConsumer lines = bufferSource.getBuffer(BONE_LINES);
        for (Octahedron bone : bones) {
            drawEdges(lines, matrix, bone);
        }
    }

    private static void drawFaces(VertexConsumer consumer, Matrix4f matrix, Octahedron bone) {
        float[] ring = bone.ring();
        float[] color = colorFor(bone.colorIndex());

        // Head tip to ring.
        triangle(consumer, matrix, color, bone.headX(), bone.headY(), bone.headZ(),
                ring[0], ring[1], ring[2], ring[3], ring[4], ring[5]);
        triangle(consumer, matrix, color, bone.headX(), bone.headY(), bone.headZ(),
                ring[3], ring[4], ring[5], ring[6], ring[7], ring[8]);
        triangle(consumer, matrix, color, bone.headX(), bone.headY(), bone.headZ(),
                ring[6], ring[7], ring[8], ring[9], ring[10], ring[11]);
        triangle(consumer, matrix, color, bone.headX(), bone.headY(), bone.headZ(),
                ring[9], ring[10], ring[11], ring[0], ring[1], ring[2]);

        // Tail tip to ring.
        triangle(consumer, matrix, color, bone.tailX(), bone.tailY(), bone.tailZ(),
                ring[3], ring[4], ring[5], ring[0], ring[1], ring[2]);
        triangle(consumer, matrix, color, bone.tailX(), bone.tailY(), bone.tailZ(),
                ring[6], ring[7], ring[8], ring[3], ring[4], ring[5]);
        triangle(consumer, matrix, color, bone.tailX(), bone.tailY(), bone.tailZ(),
                ring[9], ring[10], ring[11], ring[6], ring[7], ring[8]);
        triangle(consumer, matrix, color, bone.tailX(), bone.tailY(), bone.tailZ(),
                ring[0], ring[1], ring[2], ring[9], ring[10], ring[11]);
    }

    private static void drawEdges(VertexConsumer consumer, Matrix4f matrix, Octahedron bone) {
        float[] ring = bone.ring();
        float[] color = colorFor(bone.colorIndex());

        for (int i = 0; i < 4; i++) {
            int current = i * 3;
            int next = ((i + 1) % 4) * 3;

            // Head to ring.
            line(consumer, matrix, color, bone.headX(), bone.headY(), bone.headZ(),
                    ring[current], ring[current + 1], ring[current + 2]);
            // Ring edge.
            line(consumer, matrix, color, ring[current], ring[current + 1], ring[current + 2],
                    ring[next], ring[next + 1], ring[next + 2]);
            // Tail to ring.
            line(consumer, matrix, color, bone.tailX(), bone.tailY(), bone.tailZ(),
                    ring[current], ring[current + 1], ring[current + 2]);
        }
    }

    private static void triangle(VertexConsumer consumer, Matrix4f matrix, float[] color,
                                 float ax, float ay, float az,
                                 float bx, float by, float bz,
                                 float cx, float cy, float cz) {
        vertex(consumer, matrix, color, FACE_ALPHA, ax, ay, az);
        vertex(consumer, matrix, color, FACE_ALPHA, bx, by, bz);
        vertex(consumer, matrix, color, FACE_ALPHA, cx, cy, cz);
    }

    private static void line(VertexConsumer consumer, Matrix4f matrix, float[] color,
                             float ax, float ay, float az,
                             float bx, float by, float bz) {
        vertex(consumer, matrix, color, LINE_ALPHA, ax, ay, az);
        vertex(consumer, matrix, color, LINE_ALPHA, bx, by, bz);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, float[] color,
                               float alpha, float x, float y, float z) {
        consumer.addVertex(matrix, x, y, z)
                .setColor(color[0], color[1], color[2], alpha);
    }

    private static Octahedron octahedron(float headX, float headY, float headZ,
                                         float tailX, float tailY, float tailZ,
                                         int colorIndex) {
        float axisX = tailX - headX;
        float axisY = tailY - headY;
        float axisZ = tailZ - headZ;
        float length = (float) Math.sqrt(axisX * axisX + axisY * axisY + axisZ * axisZ);
        if (!(length > MIN_BONE_LENGTH) || !Float.isFinite(length)) {
            return null;
        }

        float unitX = axisX / length;
        float unitY = axisY / length;
        float unitZ = axisZ / length;

        // Build a stable basis perpendicular to the bone axis.
        float basisAX;
        float basisAY;
        float basisAZ;
        if (Math.abs(unitY) < 0.9F) {
            basisAX = -unitZ;
            basisAY = 0.0F;
            basisAZ = unitX;
        } else {
            basisAX = 0.0F;
            basisAY = unitZ;
            basisAZ = -unitY;
        }
        float basisALength = (float) Math.sqrt(
                basisAX * basisAX + basisAY * basisAY + basisAZ * basisAZ);
        if (!(basisALength > MIN_BONE_LENGTH)) {
            return null;
        }
        basisAX /= basisALength;
        basisAY /= basisALength;
        basisAZ /= basisALength;

        float basisBX = unitY * basisAZ - unitZ * basisAY;
        float basisBY = unitZ * basisAX - unitX * basisAZ;
        float basisBZ = unitX * basisAY - unitY * basisAX;
        float basisBLength = (float) Math.sqrt(
                basisBX * basisBX + basisBY * basisBY + basisBZ * basisBZ);
        if (!(basisBLength > MIN_BONE_LENGTH)) {
            return null;
        }
        basisBX /= basisBLength;
        basisBY /= basisBLength;
        basisBZ /= basisBLength;

        float ringDistance = length * RING_POSITION_FACTOR;
        float centerX = headX + unitX * ringDistance;
        float centerY = headY + unitY * ringDistance;
        float centerZ = headZ + unitZ * ringDistance;
        float radius = Math.max(length * RING_RADIUS_FACTOR, MIN_RING_RADIUS);

        float[] ring = new float[12];
        setRingPoint(ring, 0, centerX, centerY, centerZ, basisAX, basisAY, basisAZ, radius);
        setRingPoint(ring, 3, centerX, centerY, centerZ, basisBX, basisBY, basisBZ, radius);
        setRingPoint(ring, 6, centerX, centerY, centerZ, -basisAX, -basisAY, -basisAZ, radius);
        setRingPoint(ring, 9, centerX, centerY, centerZ, -basisBX, -basisBY, -basisBZ, radius);

        return new Octahedron(headX, headY, headZ, tailX, tailY, tailZ, ring, colorIndex);
    }

    private static void setRingPoint(float[] ring, int offset,
                                     float centerX, float centerY, float centerZ,
                                     float directionX, float directionY, float directionZ,
                                     float radius) {
        ring[offset] = centerX + directionX * radius;
        ring[offset + 1] = centerY + directionY * radius;
        ring[offset + 2] = centerZ + directionZ * radius;
    }

    private static float[] colorFor(int index) {
        float hue = (index * GOLDEN_RATIO_CONJUGATE) % 1.0F;
        float saturation = 0.85F;
        float value = 1.0F;

        float scaledHue = hue * 6.0F;
        int sector = (int) scaledHue;
        float fraction = scaledHue - sector;
        float p = value * (1.0F - saturation);
        float q = value * (1.0F - fraction * saturation);
        float t = value * (1.0F - (1.0F - fraction) * saturation);

        return switch (sector % 6) {
            case 0 -> new float[]{value, t, p};
            case 1 -> new float[]{q, value, p};
            case 2 -> new float[]{p, value, t};
            case 3 -> new float[]{p, q, value};
            case 4 -> new float[]{t, p, value};
            default -> new float[]{value, p, q};
        };
    }

    private record Octahedron(float headX, float headY, float headZ,
                              float tailX, float tailY, float tailZ,
                              float[] ring, int colorIndex) {
    }
}
