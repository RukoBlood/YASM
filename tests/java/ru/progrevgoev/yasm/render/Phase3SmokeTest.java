package ru.progrevgoev.yasm.render;

import de.javagl.jgltf.model.impl.DefaultNodeModel;
import net.minecraft.resources.ResourceLocation;
import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.gltf.GltfModel;

import java.util.List;

public final class Phase3SmokeTest {
    private static final float EPSILON = 1.0e-5f;

    public static void main(String[] args) {
        testDefaultPoseAndHierarchy();
        testRotationPropagation();
        testLocalMatrixMatchesJGltf();
        testAnimationApplicationAndReset();
        testAnimationSwitchingResetsMissingChannels();
        testIndependentInstancesAndImmutability();
        testMatrixNode();
        testMatrixTransformFloatOverflowRejected();
        testSkinningMatrices();
        testInvalidInputs();
        testFailedAnimationDoesNotChangePose();

        System.out.println("Phase 3 smoke test passed");
    }

    private static void testDefaultPoseAndHierarchy() {
        GltfModel model = model(
                List.of(
                        node("root", -1, List.of(1), -1, 0, trs(1, 0, 0)),
                        node("child", 0, List.of(), -1, 0, trs(0, 2, 0))
                ),
                List.of(), List.of()
        );

        SkeletonPose pose = new SkeletonPose(model);
        assertNear(pose.globalMatrix(0), 12, 1.0f, "root x");
        assertNear(pose.globalMatrix(1), 12, 1.0f, "child global x");
        assertNear(pose.globalMatrix(1), 13, 2.0f, "child global y");
    }

    private static void testRotationPropagation() {
        // 90 degrees around Z maps local +X to +Y.
        double angle = Math.PI / 4.0;
        float[] rotation = {0.0f, 0.0f, (float) Math.sin(angle), (float) Math.cos(angle)};
        GltfModel model = model(
                List.of(
                        node("root", -1, List.of(1), -1, 0,
                                new float[]{0, 0, 0}, rotation, new float[]{1, 1, 1}, false),
                        node("child", 0, List.of(), -1, 0, trs(1, 0, 0))
                ),
                List.of(), List.of()
        );

        SkeletonPose pose = new SkeletonPose(model);
        assertNear(pose.globalMatrix(1), 12, 0.0f, "rotated child x");
        assertNear(pose.globalMatrix(1), 13, 1.0f, "rotated child y");
    }

    private static void testLocalMatrixMatchesJGltf() {
        DefaultNodeModel source = new DefaultNodeModel();
        source.setTranslation(new double[]{1.0, 2.0, 3.0});
        double angle = Math.PI / 6.0;
        source.setRotation(new double[]{0.0, 0.0, Math.sin(angle), Math.cos(angle)});
        source.setScale(new double[]{2.0, 3.0, 4.0});

        double[] expected = source.computeLocalTransform(null);

        GltfModel model = model(
                List.of(new GltfModel.Node(
                        "trs", -1, List.of(), List.of(), -1,
                        expected,
                        new float[]{1, 2, 3},
                        new float[]{0, 0, (float) Math.sin(angle), (float) Math.cos(angle)},
                        new float[]{2, 3, 4},
                        false
                )),
                List.of(), List.of()
        );

        SkeletonPose pose = new SkeletonPose(model);
        float[] actual = pose.localMatrix(0);

        for (int i = 0; i < 16; i++) {
            if (Math.abs(actual[i] - (float) expected[i]) > EPSILON) {
                throw new AssertionError("TRS local matrix differs from jGLTF at index " + i
                        + ": expected " + expected[i] + ", got " + actual[i]);
            }
        }
    }

    private static void testAnimationApplicationAndReset() {
        GltfModel model = model(
                List.of(
                        node("root", -1, List.of(1), -1, 0, trs(1, 0, 0)),
                        node("child", 0, List.of(), -1, 0, trs(0, 2, 0))
                ),
                List.of(),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                0, "translation", "LINEAR",
                                new float[]{0.0f, 1.0f},
                                new float[]{0, 0, 0, 10, 0, 0},
                                3
                        )
                ))
        );

        SkeletonPose pose = new SkeletonPose(model);
        pose.applyAnimation(model.animations().get(0), 0.25f);

        assertNear(pose.globalMatrix(0), 12, 2.5f, "animated root x");
        assertNear(pose.globalMatrix(1), 12, 2.5f, "animated child global x");
        assertNear(pose.globalMatrix(1), 13, 2.0f, "animated child global y");

        pose.reset();
        assertNear(pose.globalMatrix(0), 12, 1.0f, "reset root x");
        assertNear(pose.globalMatrix(1), 12, 1.0f, "reset child global x");
    }

    private static void testAnimationSwitchingResetsMissingChannels() {
        float[] rotation = {
                0.0f, 0.0f,
                (float) Math.sin(Math.PI / 4.0),
                (float) Math.cos(Math.PI / 4.0)
        };

        GltfModel model = model(
                List.of(
                        node("root", -1, List.of(1), -1, 0, trs(1, 0, 0)),
                        node("child", 0, List.of(), -1, 0, trs(0, 2, 0))
                ),
                List.of(),
                List.of(
                        animation(new GltfModel.AnimationChannel(
                                0, "translation", "LINEAR",
                                new float[]{0.0f, 1.0f},
                                new float[]{0, 0, 0, 10, 0, 0},
                                3
                        )),
                        animation(new GltfModel.AnimationChannel(
                                0, "rotation", "STEP",
                                new float[]{0.0f},
                                rotation,
                                4
                        ))
                )
        );

        SkeletonPose pose = new SkeletonPose(model);
        pose.applyAnimation(model.animations().get(0), 0.5f);
        assertNear(pose.translation(0), 0, 5.0f, "clip A translation");
        assertNear(pose.globalMatrix(1), 12, 5.0f, "clip A child global x");

        pose.applyAnimation(model.animations().get(1), 0.0f);
        assertNear(pose.translation(0), 0, 1.0f,
                "clip B restores the default translation");
        assertNear(pose.rotation(0), 2, (float) Math.sin(Math.PI / 4.0),
                "clip B rotation z");
        assertNear(pose.globalMatrix(0), 12, 1.0f, "clip B root x");
        assertNear(pose.globalMatrix(1), 12, -1.0f, "clip B child global x");
        assertNear(pose.globalMatrix(1), 13, 0.0f, "clip B child global y");
    }

    private static void testIndependentInstancesAndImmutability() {
        GltfModel model = model(
                List.of(node("root", -1, List.of(), -1, 0, trs(1, 0, 0))),
                List.of(),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                0, "translation", "LINEAR",
                                new float[]{0.0f, 1.0f},
                                new float[]{0, 0, 0, 10, 0, 0},
                                3
                        )
                ))
        );

        SkeletonPose first = new SkeletonPose(model);
        SkeletonPose second = new SkeletonPose(model);

        first.applyAnimation(model.animations().get(0), 0.25f);
        second.applyAnimation(model.animations().get(0), 0.75f);

        assertNear(first.globalMatrix(0), 12, 2.5f, "first instance x");
        assertNear(second.globalMatrix(0), 12, 7.5f, "second instance x");

        assertNear(new float[]{model.nodes().get(0).translation()[0]}, 0, 1.0f,
                "source model translation unchanged");
    }

    private static void testMatrixNode() {
        GltfModel model = model(
                List.of(new GltfModel.Node(
                        "matrix-node", -1, List.of(), List.of(), -1,
                        translationMatrix(3, 4, 5),
                        new float[]{0, 0, 0}, new float[]{0, 0, 0, 1}, new float[]{1, 1, 1},
                        true
                )),
                List.of(), List.of()
        );

        SkeletonPose pose = new SkeletonPose(model);
        assertNear(pose.globalMatrix(0), 12, 3.0f, "matrix node x");
        assertNear(pose.globalMatrix(0), 13, 4.0f, "matrix node y");
        assertNear(pose.globalMatrix(0), 14, 5.0f, "matrix node z");
    }

    private static void testMatrixTransformFloatOverflowRejected() {
        double[] overflow = translationMatrix(0, 0, 0);
        overflow[12] = Double.MAX_VALUE;

        GltfModel model = model(
                List.of(new GltfModel.Node(
                        "overflow", -1, List.of(), List.of(), -1,
                        overflow,
                        new float[]{0, 0, 0}, new float[]{0, 0, 0, 1}, new float[]{1, 1, 1},
                        true
                )),
                List.of(), List.of()
        );

        expectThrows(IllegalArgumentException.class,
                () -> new SkeletonPose(model),
                "matrix transform outside the float range");
    }

    private static void testSkinningMatrices() {
        GltfModel model = model(
                List.of(
                        node("joint0", -1, List.of(1), -1, 0, trs(0, 0, 0)),
                        node("joint1", 0, List.of(), -1, 0, trs(0, 2, 0))
                ),
                List.of(new GltfModel.Skin(
                        "skin", -1, List.of(0, 1),
                        concatFloats(floatTranslationMatrix(0, 0, 0),
                                floatTranslationMatrix(0, -1, 0))
                )),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                1, "translation", "STEP",
                                new float[]{0.0f},
                                new float[]{0, 3, 0},
                                3
                        )
                ))
        );

        SkeletonPose pose = new SkeletonPose(model);

        assertNear(pose.jointGlobalMatrix(0, 1), 13, 2.0f, "joint global y");
        assertNear(pose.skinningMatrix(0, 1), 13, 1.0f, "bind skinning y");

        pose.applyAnimation(model.animations().get(0), 0.0f);

        assertNear(pose.jointGlobalMatrix(0, 1), 13, 3.0f, "animated joint global y");
        assertNear(pose.skinningMatrix(0, 1), 13, 2.0f, "animated skinning y");
        assertNear(pose.skinningMatrices(0), 16 + 13, 2.0f, "bulk skinning matrix y");
    }

    private static void testInvalidInputs() {
        GltfModel model = model(
                List.of(node("root", -1, List.of(), -1, 0, trs(0, 0, 0))),
                List.of(),
                List.of(animation(
                        new GltfModel.AnimationChannel(
                                5, "translation", "STEP",
                                new float[]{0.0f},
                                new float[]{0, 0, 0},
                                3
                        )
                ))
        );

        SkeletonPose pose = new SkeletonPose(model);
        expectThrows(IllegalArgumentException.class,
                () -> pose.applyAnimation(model.animations().get(0), 0.0f),
                "out of range animation node");

        expectThrows(IllegalArgumentException.class,
                () -> pose.applyAnimation(model.animations().get(0), Float.NaN),
                "non-finite animation time");

        expectThrows(IndexOutOfBoundsException.class,
                () -> pose.globalMatrix(4),
                "out of range node accessor");
    }

    private static void testFailedAnimationDoesNotChangePose() {
        GltfModel model = model(
                List.of(node("root", -1, List.of(), -1, 0, trs(1, 0, 0))),
                List.of(),
                List.of(
                        animation(new GltfModel.AnimationChannel(
                                0, "translation", "STEP",
                                new float[]{0.0f},
                                new float[]{5, 0, 0},
                                3
                        )),
                        animation(
                                new GltfModel.AnimationChannel(
                                        0, "translation", "STEP",
                                        new float[]{0.0f},
                                        new float[]{9, 0, 0},
                                        3
                                ),
                                new GltfModel.AnimationChannel(
                                        5, "translation", "STEP",
                                        new float[]{0.0f},
                                        new float[]{0, 0, 0},
                                        3
                                )
                        )
                )
        );

        SkeletonPose pose = new SkeletonPose(model);
        pose.applyAnimation(model.animations().get(0), 0.0f);
        assertNear(pose.translation(0), 0, 5.0f, "valid clip translation");

        expectThrows(IllegalArgumentException.class,
                () -> pose.applyAnimation(model.animations().get(1), 0.0f),
                "invalid clip");
        assertNear(pose.translation(0), 0, 5.0f,
                "a failed clip leaves the previous pose unchanged");
    }

    private static GltfModel model(List<GltfModel.Node> nodes,
                                   List<GltfModel.Skin> skins,
                                   List<GltfModel.Animation> animations) {
        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "pose"),
                List.of(),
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
                                       int skinIndex, int meshIndex, float[] translation) {
        return node(name, parent, children, skinIndex, meshIndex, translation,
                new float[]{0, 0, 0, 1}, new float[]{1, 1, 1}, false);
    }

    private static GltfModel.Node node(String name, int parent, List<Integer> children,
                                       int skinIndex, int meshIndex, float[] translation,
                                       float[] rotation, float[] scale, boolean matrix) {
        List<Integer> meshes = meshIndex < 0 ? List.of() : List.of(meshIndex);
        return new GltfModel.Node(
                name, parent, children, meshes, skinIndex,
                translationMatrix(translation[0], translation[1], translation[2]),
                translation, rotation, scale, matrix
        );
    }

    private static GltfModel.Animation animation(GltfModel.AnimationChannel... channels) {
        return new GltfModel.Animation("anim", List.of(channels));
    }

    private static float[] trs(float x, float y, float z) {
        return new float[]{x, y, z};
    }

    private static double[] translationMatrix(double x, double y, double z) {
        return new double[]{
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                x, y, z, 1
        };
    }

    private static float[] floatTranslationMatrix(float x, float y, float z) {
        return new float[]{
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                x, y, z, 1
        };
    }

    private static float[] concatFloats(float[] first, float[] second) {
        float[] result = new float[first.length + second.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    private static void assertNear(float[] values, int index, float expected, String message) {
        if (Math.abs(values[index] - expected) > EPSILON) {
            throw new AssertionError(message + ": expected " + expected + ", got " + values[index]);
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
