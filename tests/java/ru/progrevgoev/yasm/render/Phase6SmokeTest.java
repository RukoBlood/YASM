package ru.progrevgoev.yasm.render;

import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.batch.MaterialBinding;
import ru.progrevgoev.yasm.render.batch.QueuedFrame;
import ru.progrevgoev.yasm.render.batch.QueuedPrimitive;
import ru.progrevgoev.yasm.render.batch.RenderPass;
import ru.progrevgoev.yasm.render.batch.RenderQueue;
import ru.progrevgoev.yasm.render.gltf.GltfMaterial;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.gltf.GltfTexture;
import ru.progrevgoev.yasm.render.instance.ModelInstance;
import ru.progrevgoev.yasm.render.mesh.PackedPrimitive;
import ru.progrevgoev.yasm.render.mesh.PrimitivePacker;
import ru.progrevgoev.yasm.render.skinning.SkinningPalette;
import ru.progrevgoev.yasm.render.skinning.SkinningPaletteBuffer;

import java.util.ArrayList;
import java.util.List;

public final class Phase6SmokeTest {
    public static void main(String[] args) {
        testPackedPrimitive();
        testPackedPrimitiveModes();
        testMaterialBindingsAndRenderQueue();
        testTransparentDepthSorting();
        testSkinJointLimit();
        testSkinningPaletteBuffer();
        testPs1ConfigAndPasses();

        System.out.println("Phase 6 smoke test passed");
    }

    private static void testPackedPrimitive() {
        GltfModel.Primitive primitive = new GltfModel.Primitive(
                4,
                "skin",
                0,
                new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0},
                new float[]{0, 0, 2, 0, 0, 2, 0, 0, 2},
                new float[]{0, 0, 1, 0, 0, 1},
                new int[]{0, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0},
                new float[]{1, 1, 0, 0, 1, 0, 0, 0, 1, 1, 0, 0},
                new int[]{0, 1, 2}
        );

        PackedPrimitive packed = PrimitivePacker.pack(primitive);
        require(packed.mode() == PackedPrimitive.Mode.TRIANGLES, "triangles mode");
        require(packed.isSkinned(), "packed primitive is skinned");
        require(packed.vertexCount() == 3, "vertex count");
        require(packed.indexCount() == 3, "index count");

        float[] positions = packed.positions();
        requireNear(positions[3], 1.0f, "position x");
        requireNear(positions[7], 1.0f, "position y");

        byte[] normals = packed.normals();
        for (int i = 0; i < 3; i++) {
            require(normals[i * 3] == 0, "normal x is zero");
            require(normals[i * 3 + 1] == 0, "normal y is zero");
            require(normals[i * 3 + 2] == 127, "normal z is quantized to one");
        }

        float[] weights = packed.weights();
        requireNear(weights[0], 0.5f, "normalized weight 0");
        requireNear(weights[1], 0.5f, "normalized weight 1");
        requireNear(weights[2], 0.0f, "normalized weight 2");
        requireNear(weights[4], 1.0f, "single influence weight");

        float[] joints = packed.joints();
        requireNear(joints[0], 0.0f, "joint 0");
        requireNear(joints[1], 1.0f, "joint 1");

        int[] indices = packed.indices();
        require(indices.length == 3 && indices[0] == 0 && indices[1] == 1 && indices[2] == 2,
                "indices preserved");

        GltfModel.Primitive unskinned = trianglePrimitive("default", -1);
        PackedPrimitive packedUnskinned = PrimitivePacker.pack(unskinned);
        require(!packedUnskinned.isSkinned(), "unskinned primitive");
        require(allZero(packedUnskinned.joints()), "unskinned joints are zero");
        require(allZero(packedUnskinned.weights()), "unskinned weights are zero");
        require(allZero(packedUnskinned.normals()), "missing normals are zero");
    }

    private static void testPackedPrimitiveModes() {
        float[] positions = new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0};

        GltfModel.Primitive nonIndexed = new GltfModel.Primitive(
                4, "default", -1, positions, null, null, null, null, new int[0]);
        PackedPrimitive packedNonIndexed = PrimitivePacker.pack(nonIndexed);
        int[] sequential = packedNonIndexed.indices();
        require(sequential.length == 3 && sequential[0] == 0 && sequential[1] == 1 && sequential[2] == 2,
                "non-indexed primitive receives sequential indices");

        GltfModel.Primitive lineLoop = new GltfModel.Primitive(
                2, "default", -1, positions, null, null, null, null, new int[]{0, 1, 2});
        PackedPrimitive packedLoop = PrimitivePacker.pack(lineLoop);
        require(packedLoop.mode() == PackedPrimitive.Mode.LINES, "line loop becomes line list");
        int[] loopIndices = packedLoop.indices();
        require(loopIndices.length == 6,
                "line loop expands to one line segment per vertex");
        require(loopIndices[0] == 0 && loopIndices[1] == 1
                        && loopIndices[2] == 1 && loopIndices[3] == 2
                        && loopIndices[4] == 2 && loopIndices[5] == 0,
                "line loop segments include the closing edge");

        GltfModel.Primitive points = new GltfModel.Primitive(
                0, "default", -1, positions, null, null, null, null, new int[]{0});
        expectThrows(IllegalArgumentException.class,
                () -> PrimitivePacker.pack(points), "points are rejected");

        GltfModel.Primitive invalidTriangles = new GltfModel.Primitive(
                4, "default", -1, positions, null, null, null, null, new int[]{0, 1});
        expectThrows(IllegalArgumentException.class,
                () -> PrimitivePacker.pack(invalidTriangles), "invalid triangle count is rejected");
    }

    private static void testMaterialBindingsAndRenderQueue() {
        GltfModel model = renderModel();
        ModelInstance instance = new ModelInstance(model);
        List<YasmModelRenderer.VisiblePrimitive> visible =
                new YasmModelRenderer().buildRenderList(instance);
        require(visible.size() == 5, "all five primitives are visible");

        QueuedFrame frame = new RenderQueue().build(model, visible);
        require(frame.size() == 5, "queue contains every primitive");
        require(frame.pass(RenderPass.OPAQUE).size() == 3, "opaque pass count");
        require(frame.pass(RenderPass.MASK).size() == 1, "masked pass count");
        require(frame.pass(RenderPass.BLEND).size() == 1, "blended pass count");

        QueuedPrimitive defaultItem = frame.pass(RenderPass.OPAQUE).stream()
                .filter(item -> item.material().materialIndex() == -1)
                .findFirst()
                .orElseThrow();
        MaterialBinding defaultMaterial = defaultItem.material();
        require(defaultMaterial.pass() == RenderPass.OPAQUE, "default material is opaque");
        require(defaultMaterial.textureIndex() == -1, "default material has no texture");
        require(!defaultMaterial.doubleSided(), "default material is single-sided");
        requireNear(defaultMaterial.material().baseColorFactor()[0], 1.0f, "default base color");

        require(frame.pass(RenderPass.OPAQUE).get(0).material().textureIndex() == -1,
                "untextured geometry is drawn first");
        require(frame.pass(RenderPass.OPAQUE)
                        .get(frame.pass(RenderPass.OPAQUE).size() - 1)
                        .material().textureIndex() == 0,
                "textured geometry is grouped after untextured geometry");
        require(frame.pass(RenderPass.BLEND).get(0).material().doubleSided(),
                "blended material keeps double-sided flag");
        requireNear(frame.pass(RenderPass.MASK).get(0).material().material().alphaCutoff(),
                0.25f, "mask cutoff");
    }

    private static void testTransparentDepthSorting() {
        GltfModel model = depthModel();
        ModelInstance instance = new ModelInstance(model);
        List<YasmModelRenderer.VisiblePrimitive> visible =
                new YasmModelRenderer().buildRenderList(instance);
        require(visible.size() == 2, "two transparent primitives are visible");

        QueuedFrame frame = new RenderQueue().build(instance, visible, new Matrix4f());
        List<QueuedPrimitive> blend = frame.pass(RenderPass.BLEND);
        require(blend.size() == 2, "both primitives use the blend pass");
        require(blend.get(0).primitive().primitiveIndex() == 1,
                "farther primitive is drawn first even though material order puts it second");
        requireNear(blend.get(0).cameraDepth(), 10.0f, "farther primitive depth");
        require(blend.get(1).primitive().primitiveIndex() == 0,
                "nearer primitive is drawn last");
        requireNear(blend.get(1).cameraDepth(), 2.0f, "nearer primitive depth");

        Matrix4f rotated = new Matrix4f().rotateY((float) Math.PI);
        QueuedFrame rotatedFrame = new RenderQueue().build(instance, visible, rotated);
        List<QueuedPrimitive> rotatedBlend = rotatedFrame.pass(RenderPass.BLEND);
        require(rotatedBlend.get(0).primitive().primitiveIndex() == 0,
                "camera movement changes transparent draw order");
        requireNear(rotatedBlend.get(0).cameraDepth(), -2.0f, "rotated near depth");
        requireNear(rotatedBlend.get(1).cameraDepth(), -10.0f, "rotated far depth");
    }

    private static void testSkinJointLimit() {
        int max = GltfModel.MAX_SKIN_JOINTS;
        require(max == 128, "the documented joint limit is 128");

        GltfModel valid = skinLimitModel(max);
        valid.validateSkinJointLimits();
        require(valid.skinCount() == 1, "a skin at the joint limit is accepted");

        expectThrowsContaining(IllegalArgumentException.class,
                () -> skinLimitModel(max + 1).validateSkinJointLimits(),
                "oversized skin is rejected before drawing",
                "Skin 0", String.valueOf(max + 1), String.valueOf(max));
    }

    private static GltfModel skinLimitModel(int jointCount) {
        List<GltfModel.Node> nodes = new ArrayList<>(jointCount);
        List<Integer> joints = new ArrayList<>(jointCount);
        for (int i = 0; i < jointCount; i++) {
            nodes.add(node("joint" + i, -1, List.of(), -1));
            joints.add(i);
        }

        GltfModel.Skin skin = new GltfModel.Skin(
                "limit_skin", -1, joints, identityMatrices(jointCount));

        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "joint_limit"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                nodes,
                List.of(new GltfModel.Scene("scene", List.of(0))),
                List.of(skin),
                List.of(),
                0
        );
    }

    private static GltfModel depthModel() {
        GltfTexture texture0 = new GltfTexture("tex0", "image/png", new byte[]{1}, 1, 1,
                null, null, GltfTexture.WrapMode.REPEAT, GltfTexture.WrapMode.REPEAT);
        GltfTexture texture1 = new GltfTexture("tex1", "image/png", new byte[]{1}, 1, 1,
                null, null, GltfTexture.WrapMode.REPEAT, GltfTexture.WrapMode.REPEAT);

        GltfMaterial near = material("near", 0, GltfMaterial.AlphaMode.BLEND, 0.5f, false);
        GltfMaterial far = material("far", 1, GltfMaterial.AlphaMode.BLEND, 0.5f, false);

        GltfModel.Mesh mesh = new GltfModel.Mesh("mesh", List.of(
                trianglePrimitiveAt("near", 0, -2.0f),
                trianglePrimitiveAt("far", 1, -10.0f)
        ));

        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "transparent_depth"),
                List.of(mesh),
                List.of(near, far),
                List.of(texture0, texture1),
                List.of("near", "far"),
                List.of(node("root", -1, List.of(), 0)),
                List.of(new GltfModel.Scene("scene", List.of(0))),
                List.of(),
                List.of(),
                0
        );
    }

    private static void testSkinningPaletteBuffer() {
        GltfModel model = skinModel();
        SkeletonPose pose = new SkeletonPose(model);
        SkinningPalette palette = SkinningPalette.fromPose(pose, 0);
        require(palette.jointCount() == 2, "two-joint palette");

        SkinningPaletteBuffer buffer = new SkinningPaletteBuffer(2);
        float[] data = buffer.fill(palette);
        require(data.length == 32, "palette buffer size");
        requireIdentityMatrix(data, 0, "first joint matrix");
        requireIdentityMatrix(data, 16, "second joint matrix");

        SkinningPaletteBuffer tooSmall = new SkinningPaletteBuffer(1);
        expectThrows(IllegalArgumentException.class,
                () -> tooSmall.fill(palette), "palette overflow is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> new SkinningPaletteBuffer(0), "non-positive palette size is rejected");
    }

    private static void testPs1ConfigAndPasses() {
        require(Ps1RenderConfig.DEFAULT.nearestFiltering(), "nearest filtering is the default");
        require(!Ps1RenderConfig.SOURCE_FILTERING.nearestFiltering(), "source filtering option");
        require(RenderPass.from(GltfMaterial.AlphaMode.OPAQUE) == RenderPass.OPAQUE, "opaque pass");
        require(RenderPass.from(GltfMaterial.AlphaMode.MASK) == RenderPass.MASK, "mask pass");
        require(RenderPass.from(GltfMaterial.AlphaMode.BLEND) == RenderPass.BLEND, "blend pass");
    }

    private static GltfModel renderModel() {
        GltfTexture texture0 = new GltfTexture("tex0", "image/png", new byte[]{1}, 1, 1,
                null, null, GltfTexture.WrapMode.REPEAT, GltfTexture.WrapMode.REPEAT);
        GltfTexture texture1 = new GltfTexture("tex1", "image/png", new byte[]{1}, 1, 1,
                null, null, GltfTexture.WrapMode.REPEAT, GltfTexture.WrapMode.REPEAT);

        GltfMaterial opaque = material("opaque", 0, GltfMaterial.AlphaMode.OPAQUE, 0.5f, false);
        GltfMaterial mask = material("mask", 0, GltfMaterial.AlphaMode.MASK, 0.25f, false);
        GltfMaterial blend = material("blend", 1, GltfMaterial.AlphaMode.BLEND, 0.5f, true);
        GltfMaterial doubleSided = material("double", -1, GltfMaterial.AlphaMode.OPAQUE, 0.5f, true);

        GltfModel.Mesh mesh = new GltfModel.Mesh("mesh", List.of(
                trianglePrimitive("opaque", 0),
                trianglePrimitive("mask", 1),
                trianglePrimitive("blend", 2),
                trianglePrimitive("double", 3),
                trianglePrimitive("default", -1)
        ));

        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "phase6_render"),
                List.of(mesh),
                List.of(opaque, mask, blend, doubleSided),
                List.of(texture0, texture1),
                List.of("opaque", "mask", "blend", "double"),
                List.of(node("root", -1, List.of(), 0)),
                List.of(new GltfModel.Scene("scene", List.of(0))),
                List.of(),
                List.of(),
                0
        );
    }

    private static GltfModel skinModel() {
        GltfModel.Node joint0 = node("joint0", -1, List.of(1), -1);
        GltfModel.Node joint1 = node("joint1", 0, List.of(), -1);
        GltfModel.Skin skin = new GltfModel.Skin(
                "skin", -1, List.of(0, 1), identityMatrices(2));

        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "phase6_skin"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(joint0, joint1),
                List.of(new GltfModel.Scene("scene", List.of(0))),
                List.of(skin),
                List.of(),
                0
        );
    }

    private static GltfMaterial material(String name, int textureIndex,
                                         GltfMaterial.AlphaMode alphaMode,
                                         float cutoff, boolean doubleSided) {
        return new GltfMaterial(
                name,
                new float[]{1, 1, 1, 1},
                textureIndex,
                0,
                alphaMode,
                cutoff,
                doubleSided
        );
    }

    private static GltfModel.Primitive trianglePrimitive(String materialSlot, int materialIndex) {
        return new GltfModel.Primitive(
                4,
                materialSlot,
                materialIndex,
                new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0},
                new float[0],
                new float[0],
                new int[0],
                new float[0],
                new int[]{0, 1, 2}
        );
    }

    private static GltfModel.Primitive trianglePrimitiveAt(String materialSlot, int materialIndex,
                                                           float z) {
        return new GltfModel.Primitive(
                4,
                materialSlot,
                materialIndex,
                new float[]{0, 0, z, 1, 0, z, 0, 1, z},
                new float[0],
                new float[0],
                new int[0],
                new float[0],
                new int[]{0, 1, 2}
        );
    }

    private static GltfModel.Node node(String name, int parentIndex,
                                       List<Integer> childIndices, int meshIndex) {
        return new GltfModel.Node(
                name,
                parentIndex,
                childIndices,
                meshIndex < 0 ? List.of() : List.of(meshIndex),
                -1,
                identityMatrix(),
                new float[]{0, 0, 0},
                new float[]{0, 0, 0, 1},
                new float[]{1, 1, 1},
                false
        );
    }

    private static double[] identityMatrix() {
        return new double[]{
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1
        };
    }

    private static float[] identityMatrices(int count) {
        float[] matrices = new float[count * 16];
        for (int i = 0; i < count; i++) {
            int offset = i * 16;
            matrices[offset] = 1.0f;
            matrices[offset + 5] = 1.0f;
            matrices[offset + 10] = 1.0f;
            matrices[offset + 15] = 1.0f;
        }
        return matrices;
    }

    private static boolean allZero(byte[] values) {
        for (byte value : values) {
            if (value != 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean allZero(float[] values) {
        for (float value : values) {
            if (value != 0.0f) {
                return false;
            }
        }
        return true;
    }

    private static void requireIdentityMatrix(float[] values, int offset, String message) {
        requireNear(values[offset], 1.0f, message + " m00");
        requireNear(values[offset + 5], 1.0f, message + " m11");
        requireNear(values[offset + 10], 1.0f, message + " m22");
        requireNear(values[offset + 15], 1.0f, message + " m33");
        requireNear(values[offset + 1], 0.0f, message + " m01");
        requireNear(values[offset + 4], 0.0f, message + " m10");
    }

    private static void requireNear(float actual, float expected, String message) {
        if (Math.abs(actual - expected) > 1.0e-5f) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void expectThrows(Class<? extends Throwable> expected,
                                     Runnable action, String message) {
        try {
            action.run();
        } catch (Throwable t) {
            if (expected.isInstance(t)) {
                return;
            }
            throw new AssertionError(message + ": expected " + expected.getSimpleName()
                    + ", got " + t.getClass().getSimpleName(), t);
        }
        throw new AssertionError(message + ": expected " + expected.getSimpleName());
    }

    private static void expectThrowsContaining(Class<? extends Throwable> expected,
                                               Runnable action, String message,
                                               String... fragments) {
        try {
            action.run();
        } catch (Throwable t) {
            if (!expected.isInstance(t)) {
                throw new AssertionError(message + ": expected " + expected.getSimpleName()
                        + ", got " + t.getClass().getSimpleName(), t);
            }
            String actual = String.valueOf(t.getMessage());
            for (String fragment : fragments) {
                if (!actual.contains(fragment)) {
                    throw new AssertionError(message + ": message \"" + actual
                            + "\" does not contain \"" + fragment + "\"", t);
                }
            }
            return;
        }
        throw new AssertionError(message + ": expected " + expected.getSimpleName());
    }
}
