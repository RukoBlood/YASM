package ru.progrevgoev.yasm.render;

import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.instance.ModelInstance;
import ru.progrevgoev.yasm.render.visibility.ModelVisibility;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Renderer-independent half of the custom PS1-style renderer.
 *
 * <p>{@link #buildRenderList(ModelInstance)} walks the model scene graph and
 * applies the instance's model, node and material visibility. The client-only
 * {@code ru.progrevgoev.yasm.render.client.YasmGltfRenderer} consumes this list,
 * uploads GPU resources and submits the opaque, masked and blended draw passes.
 * Keeping the traversal and material classification free of Minecraft classes
 * makes them testable on a dedicated-server classpath.</p>
 *
 * <p>Skinning data is prepared independently by
 * {@link ru.progrevgoev.yasm.render.skinning.SkinnedPrimitive} and
 * {@link ru.progrevgoev.yasm.render.skinning.SkinningPalette}; the client
 * renderer uploads those buffers and binds the palette.</p>
 */
public final class YasmModelRenderer {
    /**
     * One primitive that survived visibility resolution and is ready to be
     * uploaded or drawn. Indices refer to the immutable {@link GltfModel}.
     */
    public record VisiblePrimitive(int nodeIndex, int meshIndex, int primitiveIndex,
                                   GltfModel.Primitive primitive) {
        public VisiblePrimitive {
            Objects.requireNonNull(primitive, "primitive");
        }
    }

    /**
     * Builds the visibility-filtered draw list for an instance.
     *
     * <p>The renderer uses the default scene when the model declares one,
     * otherwise scene 0. Models without any scenes fall back to every root node
     * ({@code parentIndex == -1}). Nodes are visited depth-first in source order,
     * and a hidden node skips its whole subtree. Primitives are emitted only
     * when the model, their node and their material are visible.</p>
     */
    public List<VisiblePrimitive> buildRenderList(ModelInstance instance) {
        Objects.requireNonNull(instance, "instance");

        GltfModel model = instance.model();
        ModelVisibility visibility = instance.visibility();
        if (!visibility.isModelVisible()) {
            return List.of();
        }

        List<VisiblePrimitive> visiblePrimitives = new ArrayList<>();
        boolean[] visited = new boolean[model.nodeCount()];
        boolean ancestorVisible = true;

        for (int rootNodeIndex : rootNodes(model)) {
            collectVisiblePrimitives(model, visibility, rootNodeIndex, ancestorVisible,
                    visited, visiblePrimitives);
        }

        return List.copyOf(visiblePrimitives);
    }

    private static List<Integer> rootNodes(GltfModel model) {
        if (!model.scenes().isEmpty()) {
            int sceneIndex = model.defaultSceneIndex();
            if (sceneIndex < 0) {
                sceneIndex = 0;
            }
            return model.scenes().get(sceneIndex).rootNodeIndices();
        }

        List<Integer> roots = new ArrayList<>();
        for (int i = 0; i < model.nodeCount(); i++) {
            if (model.nodes().get(i).parentIndex() == -1) {
                roots.add(i);
            }
        }
        return roots;
    }

    private static void collectVisiblePrimitives(GltfModel model,
                                                 ModelVisibility visibility,
                                                 int nodeIndex,
                                                 boolean parentVisible,
                                                 boolean[] visited,
                                                 List<VisiblePrimitive> destination) {
        if (nodeIndex < 0 || nodeIndex >= model.nodeCount()) {
            throw new IllegalArgumentException(
                    "Scene references node " + nodeIndex + " outside node range 0.."
                            + (model.nodeCount() - 1));
        }
        if (visited[nodeIndex]) {
            return;
        }
        visited[nodeIndex] = true;

        // A hidden node hides its complete subtree, including explicitly shown children.
        boolean visible = parentVisible && visibility.isNodeLocallyVisible(nodeIndex);
        if (!visible) {
            return;
        }

        GltfModel.Node node = model.nodes().get(nodeIndex);
        for (int meshIndex : node.meshIndices()) {
            if (meshIndex < 0 || meshIndex >= model.meshes().size()) {
                throw new IllegalArgumentException(
                        "Node " + nodeIndex + " references mesh " + meshIndex
                                + " outside mesh range 0.." + (model.meshes().size() - 1));
            }

            GltfModel.Mesh mesh = model.meshes().get(meshIndex);
            for (int primitiveIndex = 0; primitiveIndex < mesh.primitives().size(); primitiveIndex++) {
                GltfModel.Primitive primitive = mesh.primitives().get(primitiveIndex);
                if (visibility.isPrimitiveVisible(true, primitive)) {
                    destination.add(new VisiblePrimitive(
                            nodeIndex, meshIndex, primitiveIndex, primitive));
                }
            }
        }

        for (int childIndex : node.childIndices()) {
            collectVisiblePrimitives(model, visibility, childIndex, visible,
                    visited, destination);
        }
    }
}
