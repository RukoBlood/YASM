package ru.progrevgoev.yasm.render.visibility;

import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.material.MaterialOverrides;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Mutable runtime visibility overrides for one instance of a {@link GltfModel}.
 *
 * <p>Visibility is resolved from three independent layers:</p>
 *
 * <ol>
 *     <li><b>Model</b> visibility has the highest priority. Hiding the model
 *     hides every primitive but keeps all node and material overrides.</li>
 *     <li><b>Node</b> visibility is inherited: hiding a node hides its whole
 *     subtree. Explicitly showing a child does not override a hidden parent;
 *     clear the parent override instead.</li>
 *     <li><b>Material</b> visibility is independent from nodes. Hiding a
 *     material hides every primitive that uses it, regardless of which node
 *     instances the mesh.</li>
 * </ol>
 *
 * <p>A primitive is visible only when the model, its node and its material are
 * all visible. The source {@link GltfModel} is never modified, so several model
 * instances can share one model with different overrides.</p>
 *
 * <p>Material overrides can be addressed by material index or by material name
 * / group name. An index override is more specific and wins over a name
 * override. Primitives without an explicit material use their source slot,
 * which is {@code "default"} for glTF primitives that do not reference a
 * material.</p>
 *
 * <p>This class is not thread-safe. It is intended to be owned by a runtime
 * model instance and changed on the render thread.</p>
 */
public final class ModelVisibility {
    private final GltfModel model;
    private final MaterialOverrides materialOverrides;
    private final Map<Integer, Boolean> nodeOverrides = new HashMap<>();
    private final Map<Integer, Boolean> materialIndexOverrides = new HashMap<>();
    private boolean modelVisible = true;

    public ModelVisibility(GltfModel model) {
        this(model, new MaterialOverrides());
    }

    public ModelVisibility(GltfModel model, MaterialOverrides materialOverrides) {
        this.model = Objects.requireNonNull(model, "model");
        this.materialOverrides = Objects.requireNonNull(materialOverrides, "materialOverrides");
    }

    public GltfModel model() {
        return model;
    }

    public MaterialOverrides materialOverrides() {
        return materialOverrides;
    }

    public boolean isModelVisible() {
        return modelVisible;
    }

    /** Changes model visibility without clearing node or material overrides. */
    public void setModelVisible(boolean visible) {
        this.modelVisible = visible;
    }

    public void showModel() {
        setModelVisible(true);
    }

    public void hideModel() {
        setModelVisible(false);
    }

    public void setNodeVisible(int nodeIndex, boolean visible) {
        requireNodeIndex(nodeIndex);
        nodeOverrides.put(nodeIndex, visible);
    }

    /** Removes the node override so the node follows its parent again. */
    public void clearNodeVisibility(int nodeIndex) {
        requireNodeIndex(nodeIndex);
        nodeOverrides.remove(nodeIndex);
    }

    public boolean hasNodeOverride(int nodeIndex) {
        requireNodeIndex(nodeIndex);
        return nodeOverrides.containsKey(nodeIndex);
    }

    /**
     * Returns the effective node visibility, including model visibility and all
     * ancestors. A hidden ancestor hides the node even when the node itself has
     * an explicit {@code true} override.
     */
    public boolean isNodeVisible(int nodeIndex) {
        requireNodeIndex(nodeIndex);
        if (!modelVisible) {
            return false;
        }

        Set<Integer> visited = new HashSet<>();
        int current = nodeIndex;

        while (current != -1) {
            if (!visited.add(current)) {
                throw new IllegalStateException(
                        "Node hierarchy contains a cycle at node " + current);
            }

            if (!isNodeLocallyVisible(current)) {
                return false;
            }

            int parent = model.nodes().get(current).parentIndex();
            if (parent < -1 || parent >= model.nodeCount()) {
                throw new IllegalStateException(
                        "Node " + current + " has invalid parent index " + parent);
            }
            current = parent;
        }

        return true;
    }

    /**
     * Returns only this node's own override, ignoring ancestors and model
     * visibility. Render-list traversal combines this value with inherited
     * parent visibility so it does not need to walk ancestors for every node.
     */
    public boolean isNodeLocallyVisible(int nodeIndex) {
        requireNodeIndex(nodeIndex);
        return !Boolean.FALSE.equals(nodeOverrides.get(nodeIndex));
    }

    public void setMaterialVisible(String materialOrGroup, boolean visible) {
        materialOverrides.setVisible(materialOrGroup, visible);
    }

    public void clearMaterialVisibility(String materialOrGroup) {
        materialOverrides.remove(materialOrGroup);
    }

    public void setMaterialVisible(int materialIndex, boolean visible) {
        requireMaterialIndex(materialIndex);
        materialIndexOverrides.put(materialIndex, visible);
    }

    public void clearMaterialVisibility(int materialIndex) {
        requireMaterialIndex(materialIndex);
        materialIndexOverrides.remove(materialIndex);
    }

    public boolean hasMaterialIndexOverride(int materialIndex) {
        requireMaterialIndex(materialIndex);
        return materialIndexOverrides.containsKey(materialIndex);
    }

    /**
     * Returns material visibility without considering model or node visibility.
     * This is the independent material layer used by {@link #isPrimitiveVisible}.
     */
    public boolean isMaterialVisible(int materialIndex) {
        requireMaterialIndex(materialIndex);

        Boolean override = materialIndexOverrides.get(materialIndex);
        if (override != null) {
            return override;
        }

        return materialOverrides.isVisible(model.materials().get(materialIndex).name(), true);
    }

    /** Returns visibility for a material name or logical group such as {@code "cloth"}. */
    public boolean isMaterialSlotVisible(String materialOrGroup) {
        Objects.requireNonNull(materialOrGroup, "materialOrGroup");
        return materialOverrides.isVisible(materialOrGroup, true);
    }

    public boolean isPrimitiveVisible(int nodeIndex, GltfModel.Primitive primitive) {
        Objects.requireNonNull(primitive, "primitive");
        return isNodeVisible(nodeIndex) && isPrimitiveMaterialVisible(primitive);
    }

    /**
     * Primitive visibility when the caller has already resolved inherited node
     * visibility, for example during render-list traversal.
     */
    public boolean isPrimitiveVisible(boolean nodeVisible, GltfModel.Primitive primitive) {
        Objects.requireNonNull(primitive, "primitive");
        return nodeVisible && isPrimitiveMaterialVisible(primitive);
    }

    /**
     * Applies only the independent material layer. The caller is responsible
     * for model and node visibility.
     */
    public boolean isPrimitiveMaterialVisible(GltfModel.Primitive primitive) {
        Objects.requireNonNull(primitive, "primitive");

        int materialIndex = primitive.materialIndex();
        if (materialIndex >= 0) {
            if (materialIndex >= model.materials().size()) {
                throw new IllegalArgumentException(
                        "Primitive material index is outside material list: " + materialIndex);
            }

            Boolean override = materialIndexOverrides.get(materialIndex);
            if (override != null) {
                return override;
            }
        }

        return materialOverrides.isVisible(primitive.materialSlot(), true);
    }

    public boolean isPrimitiveVisible(int nodeIndex, int meshIndex, int primitiveIndex) {
        requireNodeIndex(nodeIndex);
        requireMeshIndex(meshIndex);

        GltfModel.Mesh mesh = model.meshes().get(meshIndex);
        if (primitiveIndex < 0 || primitiveIndex >= mesh.primitives().size()) {
            throw new IllegalArgumentException(
                    "Primitive index " + primitiveIndex + " is outside mesh range 0.."
                            + (mesh.primitives().size() - 1));
        }

        return isPrimitiveVisible(nodeIndex, mesh.primitives().get(primitiveIndex));
    }

    /** Restores default visibility and removes every override. */
    public void reset() {
        modelVisible = true;
        nodeOverrides.clear();
        materialIndexOverrides.clear();
        materialOverrides.clear();
    }

    private void requireNodeIndex(int nodeIndex) {
        if (nodeIndex < 0 || nodeIndex >= model.nodeCount()) {
            throw new IllegalArgumentException(
                    "Node index " + nodeIndex + " is outside node range 0.."
                            + (model.nodeCount() - 1));
        }
    }

    private void requireMeshIndex(int meshIndex) {
        if (meshIndex < 0 || meshIndex >= model.meshes().size()) {
            throw new IllegalArgumentException(
                    "Mesh index " + meshIndex + " is outside mesh range 0.."
                            + (model.meshes().size() - 1));
        }
    }

    private void requireMaterialIndex(int materialIndex) {
        if (materialIndex < 0 || materialIndex >= model.materials().size()) {
            throw new IllegalArgumentException(
                    "Material index " + materialIndex + " is outside material range 0.."
                            + (model.materials().size() - 1));
        }
    }
}
