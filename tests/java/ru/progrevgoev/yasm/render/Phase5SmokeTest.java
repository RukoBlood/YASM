package ru.progrevgoev.yasm.render;

import net.minecraft.resources.ResourceLocation;
import ru.progrevgoev.yasm.render.animation.SkeletonPose;
import ru.progrevgoev.yasm.render.gltf.GltfMaterial;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.instance.ModelInstance;
import ru.progrevgoev.yasm.render.material.MaterialOverrides;
import ru.progrevgoev.yasm.render.visibility.ModelVisibility;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class Phase5SmokeTest {
    public static void main(String[] args) {
        testModelVisibilityPreservesOverrides();
        testNodeVisibilityInheritance();
        testMaterialVisibilityIndependentFromNodes();
        testInstancesAreIndependent();
        testMaterialOverridesApi();
        testResetAndConvenience();
        testRendererSceneTraversal();
        testInvalidInputs();
        testModelDataIsNeverModified();

        System.out.println("Phase 5 smoke test passed");
    }

    private static void testModelVisibilityPreservesOverrides() {
        GltfModel model = visibilityModel();
        ModelInstance instance = new ModelInstance(model);
        ModelVisibility visibility = instance.visibility();
        YasmModelRenderer renderer = new YasmModelRenderer();

        require(visibility.isModelVisible(), "model is visible by default");
        assertRenderList(renderer.buildRenderList(instance),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");

        visibility.setNodeVisible(1, false);
        visibility.setMaterialVisible("cloth", false);
        visibility.setModelVisible(false);

        require(!visibility.isModelVisible(), "model hidden");
        require(!visibility.isNodeVisible(1), "hidden model hides nodes");
        require(!visibility.isMaterialVisible(1), "material layer keeps its override");
        require(renderer.buildRenderList(instance).isEmpty(), "hidden model renders nothing");

        visibility.setModelVisible(true);
        require(!visibility.isNodeVisible(1), "node override survives model toggle");
        require(!visibility.isMaterialVisible(1), "material override survives model toggle");
        assertRenderList(renderer.buildRenderList(instance), "0:0:0", "2:2:0");

        visibility.setNodeVisible(1, true);
        visibility.setMaterialVisible("cloth", true);
        assertRenderList(renderer.buildRenderList(instance),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");
    }

    private static void testNodeVisibilityInheritance() {
        GltfModel model = visibilityModel();
        ModelInstance instance = new ModelInstance(model);
        ModelVisibility visibility = instance.visibility();
        YasmModelRenderer renderer = new YasmModelRenderer();

        visibility.setNodeVisible(0, false);
        require(!visibility.isNodeVisible(0), "root hidden");
        require(!visibility.isNodeVisible(1), "hidden parent hides child");
        require(!visibility.isNodeVisible(3), "hidden parent hides grandchild");
        require(renderer.buildRenderList(instance).isEmpty(), "hidden root hides the subtree");

        visibility.setNodeVisible(1, true);
        require(!visibility.isNodeVisible(1), "explicit show cannot override a hidden parent");
        require(renderer.buildRenderList(instance).isEmpty(),
                "shown child stays hidden under a hidden parent");

        visibility.clearNodeVisibility(0);
        require(visibility.isNodeVisible(1), "child override applies after the parent is cleared");
        assertRenderList(renderer.buildRenderList(instance),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");

        visibility.setNodeVisible(1, false);
        require(!visibility.isNodeVisible(3), "hidden node hides its grandchild");
        assertRenderList(renderer.buildRenderList(instance), "0:0:0", "0:0:1", "2:2:0");

        visibility.clearNodeVisibility(1);
        visibility.setNodeVisible(3, false);
        require(visibility.isNodeVisible(1), "parent remains visible");
        require(!visibility.isNodeVisible(3), "leaf hidden independently");
        assertRenderList(renderer.buildRenderList(instance),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");
    }

    private static void testMaterialVisibilityIndependentFromNodes() {
        GltfModel model = visibilityModel();
        ModelInstance instance = new ModelInstance(model);
        ModelVisibility visibility = instance.visibility();
        YasmModelRenderer renderer = new YasmModelRenderer();

        visibility.setMaterialVisible("cloth", false);
        require(!visibility.isMaterialVisible(1), "cloth material hidden");
        require(visibility.isNodeVisible(1), "hiding a material does not hide its node");
        assertRenderList(renderer.buildRenderList(instance), "0:0:0", "2:2:0");

        visibility.setMaterialVisible("cloth", true);
        visibility.setMaterialVisible(0, false);
        require(!visibility.isMaterialVisible(0), "skin material hidden by index");
        assertRenderList(renderer.buildRenderList(instance), "0:0:1", "1:1:0", "2:2:0");

        visibility.setMaterialVisible("skin", true);
        require(!visibility.isMaterialVisible(0), "index override wins over a name override");
        visibility.clearMaterialVisibility(0);
        require(visibility.isMaterialVisible(0), "name override applies after the index is cleared");
        assertRenderList(renderer.buildRenderList(instance),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");

        visibility.setMaterialVisible("default", false);
        assertRenderList(renderer.buildRenderList(instance), "0:0:0", "0:0:1", "1:1:0");

        visibility.setNodeVisible(1, false);
        visibility.setMaterialVisible("cloth", false);
        assertRenderList(renderer.buildRenderList(instance), "0:0:0");

        visibility.setMaterialVisible("cloth", true);
        assertRenderList(renderer.buildRenderList(instance), "0:0:0", "0:0:1");

        visibility.setNodeVisible(1, true);
        assertRenderList(renderer.buildRenderList(instance), "0:0:0", "0:0:1", "1:1:0");
    }

    private static void testInstancesAreIndependent() {
        GltfModel model = visibilityModel();
        ModelInstance first = new ModelInstance(model);
        ModelInstance second = new ModelInstance(model);
        YasmModelRenderer renderer = new YasmModelRenderer();

        require(first.pose() != second.pose(), "each instance owns a pose");
        require(first.visibility() != second.visibility(), "each instance owns visibility");

        first.visibility().setNodeVisible(1, false);
        first.visibility().setMaterialVisible("cloth", false);

        assertRenderList(renderer.buildRenderList(first), "0:0:0", "2:2:0");
        assertRenderList(renderer.buildRenderList(second),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");

        first.setVisible(false);
        require(renderer.buildRenderList(first).isEmpty(), "first instance hidden");
        assertRenderList(renderer.buildRenderList(second),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");
    }

    private static void testMaterialOverridesApi() {
        MaterialOverrides overrides = new MaterialOverrides();

        require(overrides.isVisible("cloth", true), "missing override uses the default");
        overrides.setVisible("cloth", false);
        require(!overrides.isVisible("cloth", true), "explicit override");
        require(overrides.hasOverride("cloth"), "override is present");
        require(!overrides.hasOverride("skin"), "other key has no override");

        Map<String, Boolean> snapshot = overrides.snapshot();
        require(Boolean.FALSE.equals(snapshot.get("cloth")), "snapshot contains the override");
        expectThrows(UnsupportedOperationException.class,
                () -> snapshot.put("skin", true), "snapshot is immutable");

        overrides.remove("cloth");
        require(overrides.isVisible("cloth", true), "removed override falls back to the default");

        overrides.setVisible("group", false);
        overrides.clear();
        require(overrides.snapshot().isEmpty(), "clear removes every override");

        expectThrows(IllegalArgumentException.class,
                () -> overrides.setVisible(" ", true), "blank key rejected");
        expectThrows(NullPointerException.class,
                () -> overrides.setVisible(null, true), "null key rejected");
    }

    private static void testResetAndConvenience() {
        GltfModel model = visibilityModel();
        ModelInstance instance = new ModelInstance(model);
        ModelVisibility visibility = instance.visibility();
        YasmModelRenderer renderer = new YasmModelRenderer();

        visibility.hideModel();
        require(!instance.isVisible(), "hideModel convenience");
        require(renderer.buildRenderList(instance).isEmpty(), "hidden by convenience");
        visibility.showModel();
        require(instance.isVisible(), "showModel convenience");

        visibility.setNodeVisible(1, false);
        require(visibility.hasNodeOverride(1), "node override recorded");
        visibility.clearNodeVisibility(1);
        require(!visibility.hasNodeOverride(1), "node override cleared");

        visibility.setMaterialVisible(1, false);
        require(visibility.hasMaterialIndexOverride(1), "material index override recorded");
        visibility.clearMaterialVisibility(1);
        require(!visibility.hasMaterialIndexOverride(1), "material index override cleared");

        visibility.setMaterialVisible("cloth", false);
        require(!visibility.isMaterialSlotVisible("cloth"), "named material hidden");
        visibility.clearMaterialVisibility("cloth");
        require(visibility.isMaterialSlotVisible("cloth"), "named material restored");

        require(instance.isPrimitiveVisible(0, 0, 0), "instance primitive query");
        visibility.setNodeVisible(0, false);
        require(!instance.isPrimitiveVisible(0, 0, 0), "instance query honors node visibility");

        visibility.setMaterialVisible("cloth", false);
        visibility.setModelVisible(false);
        visibility.reset();

        require(visibility.isModelVisible(), "reset restores model visibility");
        require(visibility.isNodeVisible(0), "reset removes node overrides");
        require(visibility.isMaterialVisible(1), "reset removes material overrides");
        assertRenderList(renderer.buildRenderList(instance),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");
    }

    private static void testRendererSceneTraversal() {
        GltfModel base = visibilityModel();
        YasmModelRenderer renderer = new YasmModelRenderer();

        GltfModel twoScenes = new GltfModel(
                base.source(), base.meshes(), base.materials(), base.textures(),
                base.materialSlots(), base.nodes(),
                List.of(
                        new GltfModel.Scene("empty", List.of()),
                        new GltfModel.Scene("body", List.of(0))
                ),
                List.of(), List.of(), 1
        );
        assertRenderList(renderer.buildRenderList(new ModelInstance(twoScenes)),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");

        GltfModel noDefaultScene = new GltfModel(
                base.source(), base.meshes(), base.materials(), base.textures(),
                base.materialSlots(), base.nodes(),
                List.of(
                        new GltfModel.Scene("empty", List.of()),
                        new GltfModel.Scene("body", List.of(0))
                ),
                List.of(), List.of(), -1
        );
        require(renderer.buildRenderList(new ModelInstance(noDefaultScene)).isEmpty(),
                "without a default scene the renderer uses scene 0");

        GltfModel withoutScenes = new GltfModel(
                base.source(), base.meshes(), base.materials(), base.textures(),
                base.materialSlots(), base.nodes(),
                List.of(), List.of(), List.of(), -1
        );
        assertRenderList(renderer.buildRenderList(new ModelInstance(withoutScenes)),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");

        GltfModel duplicateRoot = new GltfModel(
                base.source(), base.meshes(), base.materials(), base.textures(),
                base.materialSlots(), base.nodes(),
                List.of(new GltfModel.Scene("duplicate", List.of(0, 0))),
                List.of(), List.of(), 0
        );
        assertRenderList(renderer.buildRenderList(new ModelInstance(duplicateRoot)),
                "0:0:0", "0:0:1", "1:1:0", "2:2:0");
    }

    private static void testInvalidInputs() {
        GltfModel model = visibilityModel();
        ModelInstance instance = new ModelInstance(model);
        ModelVisibility visibility = instance.visibility();
        YasmModelRenderer renderer = new YasmModelRenderer();

        expectThrows(IllegalArgumentException.class,
                () -> visibility.setNodeVisible(-1, false), "negative node index");
        expectThrows(IllegalArgumentException.class,
                () -> visibility.setNodeVisible(model.nodeCount(), false), "node index too large");
        expectThrows(IllegalArgumentException.class,
                () -> visibility.setMaterialVisible(-1, false), "negative material index");
        expectThrows(IllegalArgumentException.class,
                () -> visibility.setMaterialVisible(model.materials().size(), false),
                "material index too large");
        expectThrows(IllegalArgumentException.class,
                () -> visibility.isMaterialVisible(-1), "negative material query");
        expectThrows(IllegalArgumentException.class,
                () -> visibility.isPrimitiveVisible(0, model.meshes().size(), 0),
                "mesh index too large");
        expectThrows(IllegalArgumentException.class,
                () -> visibility.isPrimitiveVisible(0, 0, -1), "negative primitive index");
        expectThrows(IllegalArgumentException.class,
                () -> visibility.isPrimitiveVisible(
                        0, 0, model.meshes().get(0).primitives().size()),
                "primitive index too large");

        GltfModel otherModel = model(List.of(), List.of(), List.of(), List.of(), -1);
        expectThrows(IllegalArgumentException.class,
                () -> new ModelInstance(model, new SkeletonPose(otherModel)),
                "pose from another model");
        expectThrows(IllegalArgumentException.class,
                () -> new ModelInstance(model, new SkeletonPose(model),
                        new ModelVisibility(otherModel)),
                "visibility from another model");

        GltfModel badChild = model(
                List.of(new GltfModel.Mesh("mesh", List.of(primitive("default", -1)))),
                List.of(),
                List.of(node("bad", -1, List.of(5), 0)),
                List.of(new GltfModel.Scene("scene", List.of(0))), 0
        );
        expectThrows(IllegalArgumentException.class,
                () -> renderer.buildRenderList(new ModelInstance(badChild)),
                "scene child outside the node list");

        GltfModel badMesh = model(
                List.of(new GltfModel.Mesh("mesh", List.of(primitive("default", -1)))),
                List.of(),
                List.of(node("bad", -1, List.of(), 5)),
                List.of(new GltfModel.Scene("scene", List.of(0))), 0
        );
        expectThrows(IllegalArgumentException.class,
                () -> renderer.buildRenderList(new ModelInstance(badMesh)),
                "node mesh outside the mesh list");

        GltfModel cycle = model(
                List.of(),
                List.of(),
                List.of(
                        node("a", 1, List.of(1), -1),
                        node("b", 0, List.of(0), -1)
                ),
                List.of(), -1
        );
        ModelVisibility cycleVisibility = new ModelVisibility(cycle);
        expectThrows(IllegalStateException.class,
                () -> cycleVisibility.isNodeVisible(0), "node hierarchy cycle");

        GltfModel badParent = model(
                List.of(),
                List.of(),
                List.of(node("bad", 5, List.of(), -1)),
                List.of(), -1
        );
        ModelVisibility badParentVisibility = new ModelVisibility(badParent);
        expectThrows(IllegalStateException.class,
                () -> badParentVisibility.isNodeVisible(0), "parent index outside the node list");
    }

    private static void testModelDataIsNeverModified() {
        GltfModel model = visibilityModel();
        float[] positions = model.meshes().get(0).primitives().get(0).positions();
        int[] indices = model.meshes().get(0).primitives().get(0).indices();
        List<Integer> children = model.nodes().get(0).childIndices();

        ModelInstance instance = new ModelInstance(model);
        instance.visibility().setModelVisible(false);
        instance.visibility().setNodeVisible(0, false);
        instance.visibility().setMaterialVisible("cloth", false);
        instance.visibility().setMaterialVisible(0, false);

        require(Arrays.equals(positions, model.meshes().get(0).primitives().get(0).positions()),
                "primitive positions unchanged");
        require(Arrays.equals(indices, model.meshes().get(0).primitives().get(0).indices()),
                "primitive indices unchanged");
        require(children.equals(model.nodes().get(0).childIndices()), "node children unchanged");
        require("cloth".equals(model.materials().get(1).name()), "material name unchanged");
        require(model.nodeCount() == 4, "node count unchanged");
        require(model.meshes().get(0).primitives().size() == 2, "primitive count unchanged");
    }

    private static GltfModel visibilityModel() {
        GltfModel.Primitive skin = primitive("skin", 0);
        GltfModel.Primitive cloth = primitive("cloth", 1);
        GltfModel.Primitive defaultPrimitive = primitive("default", -1);

        return model(
                List.of(
                        new GltfModel.Mesh("body", List.of(skin, cloth)),
                        new GltfModel.Mesh("torso", List.of(cloth)),
                        new GltfModel.Mesh("arm", List.of(defaultPrimitive))
                ),
                List.of(material("skin"), material("cloth")),
                List.of(
                        node("root", -1, List.of(1, 2), 0),
                        node("torso", 0, List.of(3), 1),
                        node("arm", 0, List.of(), 2),
                        node("hand", 1, List.of(), -1)
                ),
                List.of(new GltfModel.Scene("scene", List.of(0))),
                0
        );
    }

    private static GltfModel model(List<GltfModel.Mesh> meshes,
                                   List<GltfMaterial> materials,
                                   List<GltfModel.Node> nodes,
                                   List<GltfModel.Scene> scenes,
                                   int defaultSceneIndex) {
        return new GltfModel(
                ResourceLocation.fromNamespaceAndPath("yasm_test", "visibility"),
                meshes,
                materials,
                List.of(),
                List.of(),
                nodes,
                scenes,
                List.of(),
                List.of(),
                defaultSceneIndex
        );
    }

    private static GltfMaterial material(String name) {
        return new GltfMaterial(
                name,
                new float[]{1, 1, 1, 1},
                -1,
                0,
                GltfMaterial.AlphaMode.OPAQUE,
                0.5f,
                false
        );
    }

    private static GltfModel.Primitive primitive(String materialSlot, int materialIndex) {
        return new GltfModel.Primitive(
                4,
                materialSlot,
                materialIndex,
                new float[]{0, 0, 0},
                new float[]{0, 1, 0},
                new float[0],
                new int[0],
                new float[0],
                new int[0]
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
                translationMatrix(0, 0, 0),
                new float[]{0, 0, 0},
                new float[]{0, 0, 0, 1},
                new float[]{1, 1, 1},
                false
        );
    }

    private static double[] translationMatrix(double x, double y, double z) {
        return new double[]{
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                x, y, z, 1
        };
    }

    private static void assertRenderList(List<YasmModelRenderer.VisiblePrimitive> actual,
                                         String... expected) {
        List<String> actualKeys = actual.stream()
                .map(primitive -> primitive.nodeIndex() + ":"
                        + primitive.meshIndex() + ":"
                        + primitive.primitiveIndex())
                .toList();
        List<String> expectedKeys = List.of(expected);

        if (!actualKeys.equals(expectedKeys)) {
            throw new AssertionError("Render list mismatch: expected " + expectedKeys
                    + ", got " + actualKeys);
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
