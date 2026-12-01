package ru.progrevgoev.yasm.render;

import net.minecraft.resources.ResourceLocation;
import ru.progrevgoev.yasm.render.animation.AnimationController;
import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.instance.ModelInstance;

import java.util.List;

/**
 * Phase 7 smoke tests: runtime animation playback.
 *
 * <p>These tests cover clip selection, play/pause/resume/stop, seeking, speed,
 * looping, completion detection and independent playback per model instance.
 * They do not need a graphics context.</p>
 */
public final class Phase7SmokeTest {
    private static final float EPSILON = 1.0e-5f;

    public static void main(String[] args) {
        testSelectionAndDurations();
        testPlayPauseResume();
        testStopAndRestart();
        testSeekAndSpeed();
        testLooping();
        testNonLoopingCompletion();
        testZeroDuration();
        testSelectionRestoresDefaultPose();
        testIndependentInstances();
        testModelInstanceIntegration();
        testValidation();

        System.out.println("Phase 7 smoke test passed");
    }

    private static void testSelectionAndDurations() {
        GltfModel model = playbackModel();
        AnimationController controller = new AnimationController(new SkeletonPose(model));

        require(controller.animationCount() == 3, "animation count");
        require(controller.findAnimation("walk") == 0, "walk index");
        require(controller.findAnimation("idle") == 1, "idle index");
        require(controller.findAnimation("missing") == -1, "missing clip index");
        require(controller.findAnimation("long") == 2, "long index");

        requireNear(controller.duration(0), 1.0f, "walk duration");
        requireNear(controller.duration(1), 0.5f, "idle duration");
        requireNear(controller.duration(2), 2.0f, "long duration uses the last channel end");

        require(!controller.hasAnimation(), "no clip is selected initially");
        require(controller.selectedAnimationIndex() == -1, "initial selected index");
        require(controller.isStopped(), "initial state is stopped");
        requireNear(controller.duration(), 0.0f, "initial duration");

        controller.selectAnimation("walk");
        require(controller.hasAnimation(), "clip selected");
        require(controller.selectedAnimationIndex() == 0, "selected walk");
        require(controller.isStopped(), "selection does not start playback");
        requireNear(controller.duration(), 1.0f, "selected duration");
        requireNear(controller.time(), 0.0f, "selection resets time");

        controller.selectAnimation(2);
        require(controller.selectedAnimationIndex() == 2, "index selection");
        requireNear(controller.duration(), 2.0f, "index selection duration");
    }

    private static void testPlayPauseResume() {
        GltfModel model = playbackModel();
        SkeletonPose pose = new SkeletonPose(model);
        AnimationController controller = new AnimationController(pose);

        controller.selectAnimation("walk");
        requireNear(pose.translation(0)[0], 1.0f, "selection restores the default pose");

        controller.play();
        require(controller.isPlaying(), "playing after play");
        requireNear(controller.time(), 0.0f, "play starts at zero");
        requireNear(pose.translation(0)[0], 0.0f, "play samples the first frame");

        require(controller.update(0.25f), "update advances playback");
        requireNear(controller.time(), 0.25f, "advanced time");
        requireNear(pose.translation(0)[0], 2.5f, "advanced pose");

        require(!controller.update(0.0f), "zero delta does not resample");
        requireNear(controller.time(), 0.25f, "zero delta keeps time");

        controller.pause();
        require(controller.isPaused(), "paused after pause");
        require(!controller.isPlaying(), "not playing while paused");
        require(!controller.update(0.5f), "paused playback does not advance");
        requireNear(controller.time(), 0.25f, "paused time is frozen");
        requireNear(pose.translation(0)[0], 2.5f, "paused pose is frozen");

        controller.resume();
        require(controller.isPlaying(), "resumed");
        require(controller.update(0.25f), "resumed playback advances");
        requireNear(controller.time(), 0.5f, "resumed time");
        requireNear(pose.translation(0)[0], 5.0f, "resumed pose");

        controller.play();
        requireNear(controller.time(), 0.0f, "play restarts from zero");
        requireNear(pose.translation(0)[0], 0.0f, "play restarts the pose");

        controller.pause();
        controller.pause();
        require(controller.isPaused(), "repeated pause is idempotent");
        controller.resume();
        controller.resume();
        require(controller.isPlaying(), "repeated resume is idempotent");
    }

    private static void testStopAndRestart() {
        GltfModel model = playbackModel();
        SkeletonPose pose = new SkeletonPose(model);
        AnimationController controller = new AnimationController(pose);

        controller.play("walk");
        controller.update(0.5f);
        requireNear(pose.translation(0)[0], 5.0f, "pose before stop");

        controller.stop();
        require(controller.isStopped(), "stopped after stop");
        requireNear(controller.time(), 0.0f, "stop resets time");
        requireNear(pose.translation(0)[0], 1.0f, "stop restores the default pose");
        require(controller.hasAnimation(), "stop keeps the selected clip");

        controller.play();
        require(controller.isPlaying(), "restart after stop");
        requireNear(controller.time(), 0.0f, "restart time");
        requireNear(pose.translation(0)[0], 0.0f, "restart pose");

        controller.stop();
        controller.stop();
        require(controller.isStopped(), "repeated stop is idempotent");
    }

    private static void testSeekAndSpeed() {
        GltfModel model = playbackModel();
        SkeletonPose pose = new SkeletonPose(model);
        AnimationController controller = new AnimationController(pose);

        controller.selectAnimation("walk");
        controller.setTime(0.75f);
        requireNear(controller.time(), 0.75f, "seek time");
        requireNear(pose.translation(0)[0], 7.5f, "seek samples the pose");
        require(controller.isStopped(), "seek preserves the stopped state");

        controller.setTime(5.0f);
        requireNear(controller.time(), 1.0f, "seek clamps to duration");
        requireNear(pose.translation(0)[0], 10.0f, "seek clamps the pose");

        controller.setTime(-1.0f);
        requireNear(controller.time(), 0.0f, "seek clamps to zero");
        requireNear(pose.translation(0)[0], 0.0f, "seek clamps to the first frame");

        controller.setSpeed(2.0f);
        requireNear(controller.speed(), 2.0f, "speed stored");
        controller.play();
        controller.update(0.25f);
        requireNear(controller.time(), 0.5f, "speed scales playback time");
        requireNear(pose.translation(0)[0], 5.0f, "speed scales the pose");

        controller.setSpeed(0.0f);
        require(!controller.update(0.5f), "zero speed does not advance");
        requireNear(controller.time(), 0.5f, "zero speed keeps time");
    }

    private static void testLooping() {
        GltfModel model = playbackModel();
        SkeletonPose pose = new SkeletonPose(model);
        AnimationController controller = new AnimationController(pose);

        require(controller.isLooping(), "looping is enabled by default");

        controller.play("walk");
        controller.update(1.25f);
        require(controller.isPlaying(), "looping playback stays active");
        requireNear(controller.time(), 0.25f, "looping wraps time");
        requireNear(pose.translation(0)[0], 2.5f, "looping wraps the pose");

        controller.update(0.75f);
        requireNear(controller.time(), 0.0f, "looping wraps exactly to the start");
        requireNear(pose.translation(0)[0], 0.0f, "looping start pose");

        controller.update(2.5f);
        requireNear(controller.time(), 0.5f, "looping handles multiple wraps");
        requireNear(pose.translation(0)[0], 5.0f, "looping pose after multiple wraps");

        controller.setLooping(false);
        require(!controller.isLooping(), "looping disabled");
        controller.play();
        controller.update(1.25f);
        require(controller.isFinished(), "non-looping clip finishes");
        requireNear(controller.time(), 1.0f, "non-looping time is clamped");
        requireNear(pose.translation(0)[0], 10.0f, "non-looping final pose");
    }

    private static void testNonLoopingCompletion() {
        GltfModel model = playbackModel();
        SkeletonPose pose = new SkeletonPose(model);
        AnimationController controller = new AnimationController(pose);

        controller.setLooping(false);
        controller.play("walk");
        controller.update(0.5f);
        require(controller.isPlaying(), "still playing before the end");
        require(!controller.isFinished(), "not finished before the end");

        require(controller.update(0.5f), "reaching the end resamples the final frame");
        require(controller.isFinished(), "finished at the end");
        require(!controller.isPlaying(), "finished is not playing");
        requireNear(controller.time(), 1.0f, "finished time equals duration");
        requireNear(pose.translation(0)[0], 10.0f, "finished pose is the last frame");

        require(!controller.update(0.5f), "finished playback does not advance");
        requireNear(controller.time(), 1.0f, "finished time stays at duration");

        controller.setTime(0.5f);
        require(controller.isPaused(), "seeking back from finished pauses");
        requireNear(controller.time(), 0.5f, "seek back time");
        requireNear(pose.translation(0)[0], 5.0f, "seek back pose");

        controller.resume();
        controller.update(0.5f);
        require(controller.isFinished(), "resumed playback can finish again");

        controller.play();
        require(controller.isPlaying(), "play restarts a finished clip");
        requireNear(controller.time(), 0.0f, "restart resets time");
        requireNear(pose.translation(0)[0], 0.0f, "restart resets the pose");
    }

    private static void testZeroDuration() {
        GltfModel model = new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "playback"),
                List.of(), List.of(), List.of(), List.of(),
                List.of(node("root", -1, trs(1, 0, 0))),
                List.of(),
                List.of(),
                List.of(
                        new GltfModel.Animation("single", List.of(channel(
                                0, "translation", "STEP",
                                new float[]{0.0f},
                                new float[]{7, 0, 0}
                        ))),
                        new GltfModel.Animation("empty", List.of())
                ),
                -1
        );
        SkeletonPose pose = new SkeletonPose(model);
        AnimationController controller = new AnimationController(pose);

        requireNear(controller.duration(0), 0.0f, "single keyframe duration");
        requireNear(controller.duration(1), 0.0f, "clip without channels duration");

        controller.play("single");
        require(controller.isPlaying(), "looping zero-length clip stays playing");
        requireNear(pose.translation(0)[0], 7.0f, "zero-length clip applies its frame");
        require(!controller.update(10.0f), "zero-length looping clip does not advance");
        requireNear(controller.time(), 0.0f, "zero-length looping time stays zero");

        controller.setLooping(false);
        controller.play("single");
        require(controller.isFinished(), "non-looping zero-length clip finishes immediately");
        requireNear(pose.translation(0)[0], 7.0f, "finished zero-length clip pose");
        require(!controller.update(1.0f), "finished zero-length clip does not advance");

        controller.play("empty");
        require(controller.isFinished(), "empty non-looping clip finishes immediately");
        requireNear(pose.translation(0)[0], 1.0f, "empty clip restores the default pose");
    }

    private static void testSelectionRestoresDefaultPose() {
        GltfModel model = playbackModel();
        SkeletonPose pose = new SkeletonPose(model);
        AnimationController controller = new AnimationController(pose);

        controller.play("walk");
        controller.update(0.5f);
        requireNear(pose.translation(0)[0], 5.0f, "posed by walk");

        controller.selectAnimation("idle");
        require(controller.isStopped(), "selecting another clip stops playback");
        requireNear(controller.time(), 0.0f, "selecting another clip resets time");
        requireNear(pose.translation(0)[0], 1.0f,
                "selecting another clip restores the default pose");

        controller.clearAnimation();
        require(!controller.hasAnimation(), "clear removes the selection");
        require(controller.selectedAnimationIndex() == -1, "clear resets the index");
        requireNear(controller.duration(), 0.0f, "clear resets the duration");
        requireNear(controller.time(), 0.0f, "clear resets time");
        require(controller.isStopped(), "clear stops playback");
        requireNear(pose.translation(0)[0], 1.0f, "clear restores the default pose");
    }

    private static void testIndependentInstances() {
        GltfModel model = playbackModel();
        ModelInstance first = new ModelInstance(model);
        ModelInstance second = new ModelInstance(model);

        require(first.animationController() != second.animationController(),
                "instances own independent controllers");
        require(first.animationController().pose() == first.pose(),
                "controller updates the instance pose");
        require(second.animationController().pose() == second.pose(),
                "second controller updates its own pose");

        first.animationController().play("walk");
        first.updateAnimation(0.5f);
        requireNear(first.pose().translation(0)[0], 5.0f, "first instance animated");
        requireNear(second.pose().translation(0)[0], 1.0f,
                "second instance is not affected");

        second.animationController().play("walk");
        second.updateAnimation(0.25f);
        requireNear(first.pose().translation(0)[0], 5.0f, "first instance keeps its pose");
        requireNear(second.pose().translation(0)[0], 2.5f, "second instance animates independently");

        first.animationController().stop();
        requireNear(first.pose().translation(0)[0], 1.0f, "first instance stopped");
        requireNear(second.pose().translation(0)[0], 2.5f, "stopping one instance keeps the other");
    }

    private static void testModelInstanceIntegration() {
        GltfModel model = playbackModel();
        ModelInstance instance = new ModelInstance(model);

        require(!instance.updateAnimation(1.0f), "stopped instance does not animate");
        requireNear(instance.pose().translation(0)[0], 1.0f, "stopped instance keeps default pose");

        instance.animationController().play("walk");
        require(instance.updateAnimation(0.5f), "instance update advances playback");
        requireNear(instance.pose().translation(0)[0], 5.0f, "instance pose updated");
    }

    private static void testValidation() {
        expectThrows(NullPointerException.class,
                () -> new AnimationController(null),
                "null pose");

        GltfModel model = playbackModel();
        AnimationController controller = new AnimationController(new SkeletonPose(model));

        expectThrows(IllegalStateException.class,
                controller::play,
                "play without a selection");
        expectThrows(IllegalStateException.class,
                () -> controller.setTime(0.0f),
                "seek without a selection");

        expectThrows(IndexOutOfBoundsException.class,
                () -> controller.selectAnimation(-1),
                "negative animation index");
        expectThrows(IndexOutOfBoundsException.class,
                () -> controller.selectAnimation(3),
                "animation index outside range");
        expectThrows(IndexOutOfBoundsException.class,
                () -> controller.animation(3),
                "animation accessor outside range");
        expectThrows(IllegalArgumentException.class,
                () -> controller.selectAnimation("missing"),
                "unknown animation name");
        expectThrows(IllegalArgumentException.class,
                () -> controller.play("missing"),
                "playing an unknown animation name");
        expectThrows(NullPointerException.class,
                () -> controller.findAnimation(null),
                "null animation name");

        controller.selectAnimation("walk");
        expectThrows(IllegalArgumentException.class,
                () -> controller.setSpeed(-1.0f),
                "negative speed");
        expectThrows(IllegalArgumentException.class,
                () -> controller.setSpeed(Float.NaN),
                "NaN speed");
        expectThrows(IllegalArgumentException.class,
                () -> controller.setSpeed(Float.POSITIVE_INFINITY),
                "infinite speed");
        expectThrows(IllegalArgumentException.class,
                () -> controller.update(Float.NaN),
                "NaN delta");
        expectThrows(IllegalArgumentException.class,
                () -> controller.update(-0.1f),
                "negative delta");
        expectThrows(IllegalArgumentException.class,
                () -> controller.setTime(Float.NaN),
                "NaN seek time");
        expectThrows(IllegalArgumentException.class,
                () -> controller.setTime(Float.POSITIVE_INFINITY),
                "infinite seek time");
    }

    private static GltfModel playbackModel() {
        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "playback"),
                List.of(), List.of(), List.of(), List.of(),
                List.of(node("root", -1, trs(1, 0, 0))),
                List.of(),
                List.of(),
                List.of(
                        animation("walk", channel(
                                0, "translation", "LINEAR",
                                new float[]{0.0f, 1.0f},
                                new float[]{0, 0, 0, 10, 0, 0}
                        )),
                        animation("idle", channel(
                                0, "translation", "STEP",
                                new float[]{0.0f, 0.5f},
                                new float[]{3, 0, 0, 3, 0, 0}
                        )),
                        new GltfModel.Animation("long", List.of(
                                channel(0, "translation", "LINEAR",
                                        new float[]{0.0f, 1.0f},
                                        new float[]{0, 0, 0, 1, 0, 0}),
                                channel(0, "scale", "LINEAR",
                                        new float[]{0.0f, 2.0f},
                                        new float[]{1, 1, 1, 2, 2, 2})
                        ))
                ),
                -1
        );
    }

    private static GltfModel.Animation animation(String name,
                                                 GltfModel.AnimationChannel channel) {
        return new GltfModel.Animation(name, List.of(channel));
    }

    private static GltfModel.AnimationChannel channel(int nodeIndex, String path,
                                                      String interpolation,
                                                      float[] times, float[] values) {
        int components = "rotation".equals(path) ? 4 : 3;
        return new GltfModel.AnimationChannel(
                nodeIndex, path, interpolation, times, values, components);
    }

    private static GltfModel.Node node(String name, int parent, float[] translation) {
        return new GltfModel.Node(
                name, parent, List.of(), List.of(), -1,
                translationMatrix(translation[0], translation[1], translation[2]),
                translation,
                new float[]{0, 0, 0, 1},
                new float[]{1, 1, 1},
                false
        );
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

    private static void requireNear(float actual, float expected, String message) {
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
