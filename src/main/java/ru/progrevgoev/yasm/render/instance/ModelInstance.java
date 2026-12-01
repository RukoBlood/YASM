package ru.progrevgoev.yasm.render.instance;

import ru.progrevgoev.yasm.render.animation.AnimationController;
import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.visibility.ModelVisibility;

import java.util.Objects;

/**
 * Runtime state for one instance of a shared, immutable {@link GltfModel}.
 *
 * <p>An instance owns its own {@link SkeletonPose}, {@link AnimationController}
 * and {@link ModelVisibility}. Two characters can therefore use the same model
 * with independent animation playback, independent poses and independent
 * visibility overrides. The source model is only read.</p>
 *
 * <p>This class is not thread-safe. It is intended to be owned by a render-thread
 * entity or renderer.</p>
 */
public final class ModelInstance {
    private final GltfModel model;
    private final SkeletonPose pose;
    private final AnimationController animationController;
    private final ModelVisibility visibility;

    public ModelInstance(GltfModel model) {
        this(model, new SkeletonPose(model), new ModelVisibility(model));
    }

    public ModelInstance(GltfModel model, SkeletonPose pose) {
        this(model, pose, new ModelVisibility(model));
    }

    public ModelInstance(GltfModel model, SkeletonPose pose, ModelVisibility visibility) {
        this.model = Objects.requireNonNull(model, "model");
        this.pose = Objects.requireNonNull(pose, "pose");
        this.visibility = Objects.requireNonNull(visibility, "visibility");

        if (pose.model() != model) {
            throw new IllegalArgumentException(
                    "The skeleton pose belongs to a different model instance");
        }
        if (visibility.model() != model) {
            throw new IllegalArgumentException(
                    "The visibility state belongs to a different model instance");
        }

        this.animationController = new AnimationController(pose);
    }

    public GltfModel model() {
        return model;
    }

    public SkeletonPose pose() {
        return pose;
    }

    /** Returns the animation controller that owns this instance's playback state. */
    public AnimationController animationController() {
        return animationController;
    }

    /**
     * Advances animation playback and updates this instance's pose.
     *
     * @param deltaSeconds elapsed time in seconds
     * @return {@code true} when the pose was resampled
     */
    public boolean updateAnimation(float deltaSeconds) {
        return animationController.update(deltaSeconds);
    }

    public ModelVisibility visibility() {
        return visibility;
    }

    public boolean isVisible() {
        return visibility.isModelVisible();
    }

    /** Changes model visibility without clearing node or material overrides. */
    public void setVisible(boolean visible) {
        visibility.setModelVisible(visible);
    }

    public boolean isPrimitiveVisible(int nodeIndex, GltfModel.Primitive primitive) {
        return visibility.isPrimitiveVisible(nodeIndex, primitive);
    }

    public boolean isPrimitiveVisible(int nodeIndex, int meshIndex, int primitiveIndex) {
        return visibility.isPrimitiveVisible(nodeIndex, meshIndex, primitiveIndex);
    }
}
