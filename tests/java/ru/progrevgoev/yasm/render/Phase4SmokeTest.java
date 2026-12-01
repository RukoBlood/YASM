package ru.progrevgoev.yasm.render;

import net.minecraft.resources.ResourceLocation;
import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.skinning.SkinnedPrimitive;
import ru.progrevgoev.yasm.render.skinning.SkinningPalette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Phase4SmokeTest {
    private static final float EPSILON = 1.0e-5f;

    public static void main(String[] args) {
        testUnskinnedPrimitive();
        testTranslationBlendingNormalizationAndPalette();
        testRotationTransformsNormals();
        testSkinnedMeshNodeTransformIgnored();
        testJointPacking();
        testMultipleSkins();
        testInvalidBindings();

        System.out.println("Phase 4 smoke test passed");
    }

    private static void testUnskinnedPrimitive() {
        GltfModel.Primitive primitive = primitive(
                new float[]{1, 2, 3},
                new float[]{0, 1, 0},
                new int[0],
                new float[0]
        );

        GltfModel model = model(
                List.of(new GltfModel.Mesh("mesh", List.of(primitive))),
                List.of(node("static", -1, List.of(), -1, 0, 0, 0, 0)),
                List.of(), List.of()
        );

        SkinnedPrimitive binding = SkinnedPrimitive.bind(
                model, model.nodes().get(0), primitive);

        SkeletonPose pose = new SkeletonPose(model);

        require(!binding.isSkinned(), "static primitive must be unskinned");
        require(binding.skinIndex() == -1, "unskinned skin index must be -1");
        require(binding.jointCount() == 0, "unskinned joint count must be zero");
        require(binding.joints().length == 0, "unskinned joints must be empty");
        require(binding.weights().length == 0, "unskinned weights must be empty");
        require(binding.jointsFitUnsignedByte(), "unskinned joints fit a byte");
        require(binding.jointsAsUnsignedBytes().length == 0, "unskinned byte joints must be empty");
        require(binding.jointsAsUnsignedShorts().length == 0, "unskinned short joints must be empty");
        assertFloatArray(binding.skinnedPositions(pose), new float[]{1, 2, 3}, "unskinned positions");
        assertFloatArray(binding.skinnedNormals(pose), new float[]{0, 1, 0}, "unskinned normals");
        expectThrows(IllegalStateException.class, () -> binding.palette(pose),
                "unskinned palette");

        SkinnedPrimitive explicit = SkinnedPrimitive.unskinned(primitive);
        require(!explicit.isSkinned(), "explicit unskinned binding");
    }

    private static void testTranslationBlendingNormalizationAndPalette() {
        GltfModel.Primitive primitive = primitive(
                new float[]{1, 0, 0, 2, 0, 0, 3, 0, 0, 4, 0, 0},
                new float[]{1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0},
                new int[]{
                        0, 0, 0, 0,
                        1, 0, 0, 0,
                        0, 1, 0, 0,
                        0, 0, 0, 0
                },
                new float[]{
                        1, 0, 0, 0,
                        1, 0, 0, 0,
                        2, 2, 0, 0,
                        0, 0, 0, 0
                }
        );

        GltfModel model = model(
                List.of(new GltfModel.Mesh("mesh", List.of(primitive))),
                List.of(
                        node("joint0", -1, List.of(1), -1, -1, 0, 0, 0),
                        node("joint1", 0, List.of(), -1, -1, 0, 0, 0),
                        node("skinned", -1, List.of(), 0, 0, 0, 0, 0)
                ),
                List.of(identitySkin(0, 1)),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                1, "translation", "STEP",
                                new float[]{0.0f},
                                new float[]{10, 0, 0},
                                3
                        )
                ))
        );

        SkinnedPrimitive binding = SkinnedPrimitive.bind(
                model, model.nodes().get(2), primitive);

        require(binding.isSkinned(), "primitive must be skinned");
        require(binding.skinIndex() == 0, "skin index");
        require(binding.jointCount() == 2, "joint count");
        require(binding.vertexCount() == 4, "vertex count");
        require(SkinnedPrimitive.MAX_INFLUENCES == 4, "four influences per vertex");

        float[] weights = binding.weights();
        assertNear(weights[8], 0.5f, "normalized weight 0");
        assertNear(weights[9], 0.5f, "normalized weight 1");
        assertNear(weights[10], 0.0f, "normalized weight 2");

        SkeletonPose pose = new SkeletonPose(model);
        SkinningPalette restPalette = binding.palette(pose);

        require(restPalette.skinIndex() == 0, "palette skin index");
        require(restPalette.jointCount() == 2, "palette joint count");
        require(restPalette.floatCount() == 32, "palette float count");
        require(!restPalette.isEmpty(), "palette is not empty");
        assertNear(restPalette.matrix(1)[12], 0.0f, "rest joint translation");

        assertFloatArray(binding.skinnedPositions(pose),
                new float[]{1, 0, 0, 2, 0, 0, 3, 0, 0, 4, 0, 0},
                "rest positions");
        assertFloatArray(binding.skinnedNormals(pose),
                new float[]{1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0},
                "rest normals");

        pose.applyAnimation(model.animations().get(0), 0.0f);

        SkinningPalette animatedPalette = binding.palette(pose);
        assertNear(animatedPalette.matrix(1)[12], 10.0f, "animated joint translation");

        float[] destination = new float[36];
        animatedPalette.copyMatricesTo(destination, 4);
        assertNear(destination[4 + 16 + 12], 10.0f, "palette copy offset");

        assertFloatArray(binding.skinnedPositions(pose),
                new float[]{1, 0, 0, 12, 0, 0, 8, 0, 0, 4, 0, 0},
                "animated positions");
        assertFloatArray(binding.skinnedNormals(pose),
                new float[]{1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0},
                "animated normals");
    }

    private static void testRotationTransformsNormals() {
        GltfModel.Primitive primitive = primitive(
                new float[]{1, 0, 0},
                new float[]{1, 0, 0},
                new int[]{0, 0, 0, 0},
                new float[]{1, 0, 0, 0}
        );

        GltfModel model = model(
                List.of(new GltfModel.Mesh("mesh", List.of(primitive))),
                List.of(
                        node("joint", -1, List.of(), -1, -1, 0, 0, 0),
                        node("skinned", -1, List.of(), 0, 0, 0, 0, 0)
                ),
                List.of(identitySkin(0)),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                0, "rotation", "STEP",
                                new float[]{0.0f},
                                new float[]{
                                        0.0f, 0.0f,
                                        (float) Math.sin(Math.PI / 4.0),
                                        (float) Math.cos(Math.PI / 4.0)
                                },
                                4
                        )
                ))
        );

        SkinnedPrimitive binding = SkinnedPrimitive.bind(
                model, model.nodes().get(1), primitive);

        SkeletonPose pose = new SkeletonPose(model);
        pose.applyAnimation(model.animations().get(0), 0.0f);

        assertFloatArray(binding.skinnedPositions(pose),
                new float[]{0, 1, 0}, "rotated positions");
        assertFloatArray(binding.skinnedNormals(pose),
                new float[]{0, 1, 0}, "rotated normals");
    }

    private static void testSkinnedMeshNodeTransformIgnored() {
        GltfModel.Primitive primitive = primitive(
                new float[]{1, 0, 0},
                new float[]{1, 0, 0},
                new int[]{0, 0, 0, 0},
                new float[]{1, 0, 0, 0}
        );

        GltfModel model = model(
                List.of(new GltfModel.Mesh("mesh", List.of(primitive))),
                List.of(
                        node("joint", -1, List.of(), -1, -1, 0, 0, 0),
                        node("skinned", -1, List.of(), 0, 0, 100, 0, 0)
                ),
                List.of(identitySkin(0)),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                0, "translation", "STEP",
                                new float[]{0.0f},
                                new float[]{10, 0, 0},
                                3
                        )
                ))
        );

        SkinnedPrimitive binding = SkinnedPrimitive.bind(
                model, model.nodes().get(1), primitive);

        SkeletonPose pose = new SkeletonPose(model);
        assertNear(pose.globalMatrix(1)[12], 100.0f, "mesh node transform exists");
        assertFloatArray(binding.skinnedPositions(pose), new float[]{1, 0, 0},
                "rest positions ignore the mesh node transform");

        pose.applyAnimation(model.animations().get(0), 0.0f);
        assertFloatArray(binding.skinnedPositions(pose), new float[]{11, 0, 0},
                "animated positions ignore the mesh node transform");
        assertFloatArray(binding.skinnedNormals(pose), new float[]{1, 0, 0},
                "animated normals ignore the mesh node transform");
    }

    private static void testJointPacking() {
        int jointCount = 300;
        List<GltfModel.Node> nodes = new ArrayList<>();
        for (int i = 0; i < jointCount; i++) {
            nodes.add(node("joint" + i, -1, List.of(), -1, -1, 0, 0, 0));
        }

        GltfModel.Primitive small = primitive(
                new float[]{0, 0, 0}, new float[0],
                new int[]{255, 0, 0, 0}, new float[]{1, 0, 0, 0});
        GltfModel.Primitive large = primitive(
                new float[]{0, 0, 0}, new float[0],
                new int[]{299, 0, 0, 0}, new float[]{1, 0, 0, 0});

        nodes.add(node("small", -1, List.of(), 0, 0, 0, 0, 0));
        nodes.add(node("large", -1, List.of(), 0, 1, 0, 0, 0));

        GltfModel model = model(
                List.of(
                        new GltfModel.Mesh("small", List.of(small)),
                        new GltfModel.Mesh("large", List.of(large))
                ),
                nodes,
                List.of(identitySkin(range(jointCount))),
                List.of()
        );

        SkinnedPrimitive smallBinding = SkinnedPrimitive.bind(
                model, model.nodes().get(jointCount), small);
        SkinnedPrimitive largeBinding = SkinnedPrimitive.bind(
                model, model.nodes().get(jointCount + 1), large);

        require(smallBinding.jointsFitUnsignedByte(), "joint 255 fits a byte");
        byte[] packedBytes = smallBinding.jointsAsUnsignedBytes();
        require(packedBytes.length == 4, "byte joint count");
        require((packedBytes[0] & 0xFF) == 255, "byte packing of joint 255");

        require(!largeBinding.jointsFitUnsignedByte(), "joint 299 does not fit a byte");
        expectThrows(IllegalStateException.class, largeBinding::jointsAsUnsignedBytes,
                "byte packing of joint 299");
        short[] packedShorts = largeBinding.jointsAsUnsignedShorts();
        require(packedShorts[0] == 299, "short packing of joint 299");
    }

    private static void testMultipleSkins() {
        GltfModel.Primitive first = primitive(
                new float[]{1, 0, 0}, new float[0],
                new int[]{0, 0, 0, 0}, new float[]{1, 0, 0, 0});
        GltfModel.Primitive second = primitive(
                new float[]{2, 0, 0}, new float[0],
                new int[]{0, 0, 0, 0}, new float[]{1, 0, 0, 0});

        GltfModel model = model(
                List.of(
                        new GltfModel.Mesh("first", List.of(first)),
                        new GltfModel.Mesh("second", List.of(second))
                ),
                List.of(
                        node("jointA", -1, List.of(), -1, -1, 0, 0, 0),
                        node("jointB", -1, List.of(), -1, -1, 0, 0, 0),
                        node("meshA", -1, List.of(), 0, 0, 0, 0, 0),
                        node("meshB", -1, List.of(), 1, 1, 0, 0, 0)
                ),
                List.of(identitySkin(0), identitySkin(1)),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                0, "translation", "STEP",
                                new float[]{0.0f}, new float[]{10, 0, 0}, 3),
                        new GltfModel.AnimationChannel(
                                1, "translation", "STEP",
                                new float[]{0.0f}, new float[]{20, 0, 0}, 3)
                ))
        );

        SkinnedPrimitive bindingA = SkinnedPrimitive.bind(
                model, model.nodes().get(2), first);
        SkinnedPrimitive bindingB = SkinnedPrimitive.bind(
                model, model.nodes().get(3), second);

        SkeletonPose pose = new SkeletonPose(model);
        pose.applyAnimation(model.animations().get(0), 0.0f);

        assertFloatArray(bindingA.skinnedPositions(pose), new float[]{11, 0, 0},
                "first skin positions");
        assertFloatArray(bindingB.skinnedPositions(pose), new float[]{22, 0, 0},
                "second skin positions");
        assertNear(bindingA.palette(pose).matrix(0)[12], 10.0f, "first skin palette");
        assertNear(bindingB.palette(pose).matrix(0)[12], 20.0f, "second skin palette");
    }

    private static void testInvalidBindings() {
        GltfModel.Primitive skinned = primitive(
                new float[]{0, 0, 0}, new float[0],
                new int[]{0, 0, 0, 0}, new float[]{1, 0, 0, 0});
        GltfModel.Primitive unskinned = primitive(
                new float[]{0, 0, 0}, new float[0], new int[0], new float[0]);
        GltfModel.Primitive badJoint = primitive(
                new float[]{0, 0, 0}, new float[0],
                new int[]{1, 0, 0, 0}, new float[]{1, 0, 0, 0});

        GltfModel model = model(
                List.of(new GltfModel.Mesh("mesh", List.of(skinned))),
                List.of(
                        node("joint", -1, List.of(), -1, -1, 0, 0, 0),
                        node("badSkin", -1, List.of(), 5, 0, 0, 0, 0),
                        node("goodSkin", -1, List.of(), 0, 0, 0, 0, 0),
                        node("static", -1, List.of(), -1, 0, 0, 0, 0)
                ),
                List.of(identitySkin(0)),
                List.of()
        );

        expectThrows(IllegalArgumentException.class,
                () -> SkinnedPrimitive.bind(model, model.nodes().get(1), skinned),
                "node skin index out of range");
        expectThrows(IllegalArgumentException.class,
                () -> SkinnedPrimitive.bind(model, model.nodes().get(2), unskinned),
                "skinned node with unskinned primitive");
        expectThrows(IllegalArgumentException.class,
                () -> SkinnedPrimitive.bind(model, model.nodes().get(2), badJoint),
                "JOINTS_0 outside skin");

        SkeletonPose pose = new SkeletonPose(model);
        SkinnedPrimitive binding = SkinnedPrimitive.bind(
                model, model.nodes().get(2), skinned);

        expectThrows(IndexOutOfBoundsException.class,
                () -> SkinningPalette.fromPose(pose, -1), "negative palette skin");
        expectThrows(IndexOutOfBoundsException.class,
                () -> SkinningPalette.fromPose(pose, pose.skinCount()), "palette skin out of range");
        expectThrows(IndexOutOfBoundsException.class,
                () -> binding.palette(pose).matrix(1), "palette joint out of range");
        expectThrows(IndexOutOfBoundsException.class,
                () -> binding.palette(pose).copyMatricesTo(new float[15], 0),
                "palette copy overflow");

        GltfModel poseWithoutSkins = model(
                List.of(new GltfModel.Mesh("mesh", List.of(unskinned))),
                List.of(node("static", -1, List.of(), -1, 0, 0, 0, 0)),
                List.of(), List.of()
        );
        SkeletonPose noSkinPose = new SkeletonPose(poseWithoutSkins);
        expectThrows(IllegalArgumentException.class,
                () -> binding.palette(noSkinPose), "palette from a pose without skins");
    }

    private static GltfModel model(List<GltfModel.Mesh> meshes, List<GltfModel.Node> nodes,
                                   List<GltfModel.Skin> skins, List<GltfModel.Animation> animations) {
        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "skinning"),
                meshes,
                List.of(),
                List.of(),
                List.of(),
                nodes,
                List.of(),
                skins,
                animations,
                -1
        );
    }

    private static GltfModel.Node node(String name, int parent, List<Integer> children,
                                       int skinIndex, int meshIndex,
                                       float x, float y, float z) {
        List<Integer> meshes = meshIndex < 0 ? List.of() : List.of(meshIndex);
        return new GltfModel.Node(
                name, parent, children, meshes, skinIndex,
                translationMatrix(x, y, z),
                new float[]{x, y, z},
                new float[]{0, 0, 0, 1},
                new float[]{1, 1, 1},
                false
        );
    }

    private static GltfModel.Primitive primitive(float[] positions, float[] normals,
                                                 int[] joints, float[] weights) {
        return new GltfModel.Primitive(
                4, "default", -1, positions, normals, new float[0],
                joints, weights, new int[0]
        );
    }

    private static GltfModel.Skin identitySkin(int... jointNodes) {
        float[] inverseBind = new float[jointNodes.length * 16];
        List<Integer> joints = new ArrayList<>();

        for (int i = 0; i < jointNodes.length; i++) {
            joints.add(jointNodes[i]);
            inverseBind[i * 16] = 1.0f;
            inverseBind[i * 16 + 5] = 1.0f;
            inverseBind[i * 16 + 10] = 1.0f;
            inverseBind[i * 16 + 15] = 1.0f;
        }

        return new GltfModel.Skin("skin", -1, joints, inverseBind);
    }

    private static int[] range(int count) {
        int[] result = new int[count];
        for (int i = 0; i < count; i++) {
            result[i] = i;
        }
        return result;
    }

    private static GltfModel.Animation animation(GltfModel.AnimationChannel... channels) {
        return new GltfModel.Animation("anim", List.of(channels));
    }

    private static double[] translationMatrix(double x, double y, double z) {
        return new double[]{
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                x, y, z, 1
        };
    }

    private static void assertFloatArray(float[] actual, float[] expected, String message) {
        if (actual.length != expected.length) {
            throw new AssertionError(message + ": expected length " + expected.length
                    + ", got " + actual.length);
        }
        for (int i = 0; i < expected.length; i++) {
            if (Math.abs(actual[i] - expected[i]) > EPSILON) {
                throw new AssertionError(message + " at index " + i
                        + ": expected " + expected[i] + ", got " + actual[i]
                        + " (" + Arrays.toString(actual) + ")");
            }
        }
    }

    private static void assertNear(float actual, float expected, String message) {
        if (Math.abs(actual - expected) > EPSILON) {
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
}
