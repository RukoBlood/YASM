package ru.progrevgoev.yasm.render.batch;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import ru.progrevgoev.yasm.render.YasmModelRenderer;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.instance.ModelInstance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Splits a visibility-filtered primitive list into opaque, masked and blended
 * passes.
 *
 * <p>Opaque and masked geometry is sorted by texture, material and source order
 * so the GPU renderer can avoid unnecessary texture and material switches.
 * Transparent geometry is sorted back-to-front by the camera-space depth of its
 * transformed bounds center, which is required for conventional alpha
 * blending. Material order is used only as a tie-breaker.</p>
 *
 * <p>For skinned transparent primitives the depth key uses the bind-pose bounds
 * center in model space, because skinning is evaluated on the GPU. This is a
 * per-primitive approximation; intersecting transparent meshes may still show
 * order-dependent artifacts, as with any per-primitive transparency sort.</p>
 *
 * <p>This class does not need a graphics context, which keeps the pass logic
 * testable without a client.</p>
 */
public final class RenderQueue {
    private static final Comparator<QueuedPrimitive> DRAW_ORDER = Comparator
            .comparingInt((QueuedPrimitive item) -> item.material().textureIndex())
            .thenComparingInt(item -> item.material().materialIndex())
            .thenComparingInt(item -> item.primitive().nodeIndex())
            .thenComparingInt(item -> item.primitive().meshIndex())
            .thenComparingInt(item -> item.primitive().primitiveIndex());

    private static final Comparator<QueuedPrimitive> BLEND_ORDER = Comparator
            .comparingDouble(QueuedPrimitive::cameraDepth)
            .reversed()
            .thenComparing(DRAW_ORDER);

    /**
     * Builds a frame without camera information. BLEND primitives are ordered by
     * their model-space depth; callers that render should use
     * {@link #build(ModelInstance, List, Matrix4f)} with the current model-view
     * matrix instead.
     */
    public QueuedFrame build(GltfModel model, List<YasmModelRenderer.VisiblePrimitive> primitives) {
        Objects.requireNonNull(model, "model");
        return build(new ModelInstance(model), primitives, new Matrix4f());
    }

    /**
     * Builds a frame using {@code modelView} (model space to view space) to
     * compute camera depths for the transparent pass.
     */
    public QueuedFrame build(ModelInstance instance,
                             List<YasmModelRenderer.VisiblePrimitive> primitives,
                             Matrix4f modelView) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(primitives, "primitives");
        Objects.requireNonNull(modelView, "modelView");

        GltfModel model = instance.model();
        List<QueuedPrimitive> opaque = new ArrayList<>();
        List<QueuedPrimitive> mask = new ArrayList<>();
        List<QueuedPrimitive> blend = new ArrayList<>();

        for (YasmModelRenderer.VisiblePrimitive primitive : primitives) {
            MaterialBinding binding = MaterialBinding.resolve(model, primitive.primitive());
            float depth = binding.pass() == RenderPass.BLEND
                    ? cameraDepth(instance, primitive, modelView)
                    : 0.0f;
            QueuedPrimitive queued = new QueuedPrimitive(primitive, binding, depth);
            switch (binding.pass()) {
                case OPAQUE -> opaque.add(queued);
                case MASK -> mask.add(queued);
                case BLEND -> blend.add(queued);
            }
        }

        opaque.sort(DRAW_ORDER);
        mask.sort(DRAW_ORDER);
        blend.sort(BLEND_ORDER);

        return new QueuedFrame(opaque, mask, blend);
    }

    private static float cameraDepth(ModelInstance instance,
                                     YasmModelRenderer.VisiblePrimitive visible,
                                     Matrix4f modelView) {
        GltfModel model = instance.model();
        GltfModel.Node node = model.nodes().get(visible.nodeIndex());
        float[] center = visible.primitive().boundsCenter();

        Matrix4f transform = new Matrix4f(modelView);
        if (node.skinIndex() < 0) {
            transform.mul(new Matrix4f().set(instance.pose().globalMatrix(visible.nodeIndex())));
        }

        Vector4f transformed = transform.transform(
                new Vector4f(center[0], center[1], center[2], 1.0f));
        // View space looks down -Z, so a larger value means farther from the camera.
        return -transformed.z;
    }
}
