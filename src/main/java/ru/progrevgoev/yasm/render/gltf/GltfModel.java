package ru.progrevgoev.yasm.render.gltf;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

/** Immutable renderer-independent representation of the supported glTF data. */
public final class GltfModel {
    /**
     * Maximum number of joints in one skin supported by the GPU skinning path.
     *
     * <p>This limit is part of the model contract so oversized assets are
     * rejected while loading instead of failing primitive-by-primitive during
     * drawing. It must match the {@code SkinMatrices} array size in
     * {@code yasm_gltf.json} and {@code yasm_gltf.vsh}.</p>
     */
    public static final int MAX_SKIN_JOINTS = 128;

    private final ResourceLocation source;
    private final List<Mesh> meshes;
    private final List<GltfMaterial> materials;
    private final List<GltfTexture> textures;
    private final List<String> materialSlots;
    private final List<Node> nodes;
    private final List<Scene> scenes;
    private final List<Skin> skins;
    private final List<Animation> animations;
    private final int defaultSceneIndex;

    public GltfModel(ResourceLocation source, List<Mesh> meshes, List<String> materialSlots,
                     List<Node> nodes, List<Scene> scenes, List<Skin> skins,
                     List<Animation> animations, int defaultSceneIndex) {
        this(source, meshes, List.of(), List.of(), materialSlots, nodes, scenes, skins,
                animations, defaultSceneIndex);
    }

    public GltfModel(ResourceLocation source, List<Mesh> meshes, List<GltfMaterial> materials,
                     List<String> materialSlots, List<Node> nodes, List<Scene> scenes,
                     List<Skin> skins, List<Animation> animations, int defaultSceneIndex) {
        this(source, meshes, materials, List.of(), materialSlots, nodes, scenes, skins,
                animations, defaultSceneIndex);
    }

    public GltfModel(ResourceLocation source, List<Mesh> meshes, List<GltfMaterial> materials,
                     List<GltfTexture> textures, List<String> materialSlots, List<Node> nodes,
                     List<Scene> scenes, List<Skin> skins, List<Animation> animations,
                     int defaultSceneIndex) {
        this.source = Objects.requireNonNull(source, "source");
        this.meshes = List.copyOf(meshes);
        this.materials = List.copyOf(materials);
        this.textures = List.copyOf(textures);
        this.materialSlots = List.copyOf(materialSlots);
        this.nodes = List.copyOf(nodes);
        this.scenes = List.copyOf(scenes);
        this.skins = List.copyOf(skins);
        this.animations = List.copyOf(animations);
        if (defaultSceneIndex < -1 || defaultSceneIndex >= this.scenes.size()) {
            throw new IllegalArgumentException("Default scene index is out of range: " + defaultSceneIndex);
        }
        for (Mesh mesh : this.meshes) {
            for (Primitive primitive : mesh.primitives()) {
                if (primitive.materialIndex() >= this.materials.size()) {
                    throw new IllegalArgumentException(
                            "Primitive material index is outside material list: " + primitive.materialIndex());
                }
            }
        }
        for (GltfMaterial material : this.materials) {
            if (material.baseColorTextureIndex() >= this.textures.size()) {
                throw new IllegalArgumentException(
                        "Material texture index is outside texture list: " + material.baseColorTextureIndex());
            }
        }
        this.defaultSceneIndex = defaultSceneIndex;
    }

    public ResourceLocation source() { return source; }
    public List<Mesh> meshes() { return meshes; }
    public List<GltfMaterial> materials() { return materials; }
    public List<GltfTexture> textures() { return textures; }
    public List<String> materialSlots() { return materialSlots; }
    public List<Node> nodes() { return nodes; }
    public List<Scene> scenes() { return scenes; }
    public List<Skin> skins() { return skins; }
    public List<Animation> animations() { return animations; }
    /** Returns -1 when the glTF asset does not declare a default scene. */
    public int defaultSceneIndex() { return defaultSceneIndex; }
    public int nodeCount() { return nodes.size(); }
    public int skinCount() { return skins.size(); }
    public int animationCount() { return animations.size(); }
    public int textureCount() { return textures.size(); }
    public int primitiveCount() { return meshes.stream().mapToInt(m -> m.primitives().size()).sum(); }

    /**
     * Verifies that every skin fits the GPU skinning palette.
     *
     * @throws IllegalArgumentException when a skin exceeds {@link #MAX_SKIN_JOINTS}
     */
    public void validateSkinJointLimits() {
        for (int skinIndex = 0; skinIndex < skins.size(); skinIndex++) {
            Skin skin = skins.get(skinIndex);
            if (skin.jointCount() > MAX_SKIN_JOINTS) {
                throw new IllegalArgumentException(
                        "Skin " + skinIndex + " (\"" + skin.name() + "\") has "
                                + skin.jointCount() + " joints; the renderer supports at most "
                                + MAX_SKIN_JOINTS);
            }
        }
    }

    public record Mesh(String name, List<Primitive> primitives) {
        public Mesh {
            name = name == null || name.isBlank() ? "unnamed_mesh" : name;
            primitives = List.copyOf(primitives);
        }
    }

    public record Scene(String name, List<Integer> rootNodeIndices) {
        public Scene {
            name = name == null || name.isBlank() ? "unnamed_scene" : name;
            rootNodeIndices = List.copyOf(rootNodeIndices);
        }
    }

    /** Joint order is identical to the source skin's joints array. */
    public static final class Skin {
        private final String name;
        private final int skeletonRootNodeIndex;
        private final List<Integer> jointNodeIndices;
        /** 16 column-major floats per joint. */
        private final float[] inverseBindMatrices;

        public Skin(String name, int skeletonRootNodeIndex, List<Integer> jointNodeIndices,
                    float[] inverseBindMatrices) {
            this.name = name == null || name.isBlank() ? "unnamed_skin" : name;
            this.skeletonRootNodeIndex = skeletonRootNodeIndex;
            this.jointNodeIndices = List.copyOf(jointNodeIndices);
            if (skeletonRootNodeIndex < -1) throw new IllegalArgumentException("Invalid skeleton root index");
            if (this.jointNodeIndices.isEmpty()) throw new IllegalArgumentException("A skin must contain joints");
            for (int index : this.jointNodeIndices) if (index < 0) throw new IllegalArgumentException("Invalid joint node index");
            Objects.requireNonNull(inverseBindMatrices, "inverseBindMatrices");
            if (inverseBindMatrices.length != this.jointNodeIndices.size() * 16)
                throw new IllegalArgumentException("Expected one MAT4 inverse bind matrix per joint");
            for (float value : inverseBindMatrices) if (!Float.isFinite(value))
                throw new IllegalArgumentException("Inverse bind matrix contains a non-finite value");
            this.inverseBindMatrices = inverseBindMatrices.clone();
        }

        public String name() { return name; }
        /** -1 means the skin does not specify a skeleton root. */
        public int skeletonRootNodeIndex() { return skeletonRootNodeIndex; }
        public List<Integer> jointNodeIndices() { return jointNodeIndices; }
        public float[] inverseBindMatrices() { return inverseBindMatrices.clone(); }
        public int jointCount() { return jointNodeIndices.size(); }
    }

    /** One source glTF animation. Channels retain their original keyframe data. */
    public record Animation(String name, List<AnimationChannel> channels) {
        public Animation {
            name = name == null || name.isBlank() ? "unnamed_animation" : name;
            channels = List.copyOf(channels);
        }
    }

    /**
     * Animation data for one node property. Values are flattened floats.
     * For CUBICSPLINE, each keyframe stores in-tangent, value, out-tangent
     * consecutively, as required by glTF.
     */
    public static final class AnimationChannel {
        private final int nodeIndex;
        private final String path;
        private final String interpolation;
        private final float[] times;
        private final float[] values;
        private final int componentsPerValue;

        public AnimationChannel(int nodeIndex, String path, String interpolation,
                                float[] times, float[] values, int componentsPerValue) {
            if (nodeIndex < 0) throw new IllegalArgumentException("Animation target node index cannot be negative");
            if (!("translation".equals(path) || "rotation".equals(path)
                    || "scale".equals(path) || "weights".equals(path)))
                throw new IllegalArgumentException("Unsupported animation path: " + path);
            if (!("STEP".equals(interpolation) || "LINEAR".equals(interpolation)
                    || "CUBICSPLINE".equals(interpolation)))
                throw new IllegalArgumentException("Unsupported interpolation: " + interpolation);
            if (times == null || times.length == 0) throw new IllegalArgumentException("Animation has no keyframes");
            if (values == null || componentsPerValue < 1) throw new IllegalArgumentException("Invalid animation output data");
            int multiplier = "CUBICSPLINE".equals(interpolation) ? 3 : 1;
            if (values.length != times.length * componentsPerValue * multiplier)
                throw new IllegalArgumentException("Animation output size does not match its keyframes");
            this.times = times.clone();
            for (int i = 0; i < this.times.length; i++) {
                if (!Float.isFinite(this.times[i]) || this.times[i] < 0.0f
                        || (i > 0 && this.times[i] <= this.times[i - 1]))
                    throw new IllegalArgumentException("Animation keyframe times must be finite, non-negative and increasing");
            }
            this.values = values.clone();
            for (float value : this.values) if (!Float.isFinite(value))
                throw new IllegalArgumentException("Animation output contains a non-finite value");
            this.nodeIndex = nodeIndex;
            this.path = path;
            this.interpolation = interpolation;
            this.componentsPerValue = componentsPerValue;
        }

        public int nodeIndex() { return nodeIndex; }
        public String path() { return path; }
        public String interpolation() { return interpolation; }
        public float[] times() { return times.clone(); }
        public float[] values() { return values.clone(); }
        public int componentsPerValue() { return componentsPerValue; }
        public int keyframeCount() { return times.length; }
    }

    /**
     * Matrices are 4x4, column-major, and map local node coordinates into parent space.
     */
    public static final class Node {
        private final String name;
        private final int parentIndex;
        private final List<Integer> childIndices;
        private final List<Integer> meshIndices;
        private final int skinIndex;
        private final double[] localTransform;
        private final float[] translation;
        private final float[] rotation;
        private final float[] scale;
        private final boolean matrixTransform;

        public Node(String name, int parentIndex, List<Integer> childIndices,
                    List<Integer> meshIndices, int skinIndex, double[] localTransform) {
            this(name, parentIndex, childIndices, meshIndices, skinIndex,
                    localTransform,
                    new float[]{0.0f, 0.0f, 0.0f},
                    new float[]{0.0f, 0.0f, 0.0f, 1.0f},
                    new float[]{1.0f, 1.0f, 1.0f},
                    false);
        }

        public Node(String name, int parentIndex, List<Integer> childIndices,
                    List<Integer> meshIndices, int skinIndex, double[] localTransform,
                    float[] translation, float[] rotation, float[] scale,
                    boolean matrixTransform) {
            this.name = name == null || name.isBlank() ? "unnamed_node" : name;
            this.parentIndex = parentIndex;
            this.childIndices = List.copyOf(childIndices);
            this.meshIndices = List.copyOf(meshIndices);
            this.skinIndex = skinIndex;

            if (parentIndex < -1 || skinIndex < -1) {
                throw new IllegalArgumentException("Node indices cannot be less than -1");
            }

            if (localTransform == null || localTransform.length != 16) {
                throw new IllegalArgumentException("Node local transform must contain 16 values");
            }

            this.localTransform = localTransform.clone();
            for (double value : this.localTransform) {
                if (!Double.isFinite(value)) {
                    throw new IllegalArgumentException("Node transform contains a non-finite value");
                }
            }

            this.translation = copyComponents(translation, 3, "translation");
            this.rotation = copyComponents(rotation, 4, "rotation");
            this.scale = copyComponents(scale, 3, "scale");
            this.matrixTransform = matrixTransform;
        }

        private static float[] copyComponents(float[] source, int expected, String name) {
            if (source == null || source.length != expected) {
                throw new IllegalArgumentException(
                        "Node " + name + " must contain " + expected + " values");
            }

            float[] result = source.clone();
            for (float value : result) {
                if (!Float.isFinite(value)) {
                    throw new IllegalArgumentException(
                            "Node " + name + " contains a non-finite value");
                }
            }
            return result;
        }

        public String name() { return name; }
        public int parentIndex() { return parentIndex; }
        public List<Integer> childIndices() { return childIndices; }
        public List<Integer> meshIndices() { return meshIndices; }
        public int skinIndex() { return skinIndex; }
        public double[] localTransform() { return localTransform.clone(); }
        public float[] translation() { return translation.clone(); }
        public float[] rotation() { return rotation.clone(); }
        public float[] scale() { return scale.clone(); }
        public boolean matrixTransform() { return matrixTransform; }
    }


    /** Vertex attributes are flattened; JOINTS_0 has four indices and WEIGHTS_0 four weights per vertex. */
    public static final class Primitive {
        private final int mode;
        private final String materialSlot;
        private final int materialIndex;
        private final float[] positions, normals, texCoords0, weights0;
        private final int[] joints0, indices;
        /** Center of the local axis-aligned bounds, used for depth sorting. */
        private final float boundsCenterX, boundsCenterY, boundsCenterZ;

        public Primitive(int mode, String materialSlot, float[] positions, float[] normals,
                         float[] texCoords0, int[] joints0, float[] weights0, int[] indices) {
            this(mode, materialSlot, -1, positions, normals, texCoords0, joints0, weights0, indices);
        }

        public Primitive(int mode, String materialSlot, int materialIndex,
                         float[] positions, float[] normals, float[] texCoords0,
                         int[] joints0, float[] weights0, int[] indices) {
            if (mode < 0 || mode > 6) throw new IllegalArgumentException("Unsupported primitive mode: " + mode);
            if (materialIndex < -1) throw new IllegalArgumentException("Material index cannot be less than -1");
            this.mode = mode;
            this.materialSlot = materialSlot == null || materialSlot.isBlank() ? "default" : materialSlot;
            this.materialIndex = materialIndex;
            this.positions = Objects.requireNonNull(positions, "positions").clone();
            this.normals = normals == null ? new float[0] : normals.clone();
            this.texCoords0 = texCoords0 == null ? new float[0] : texCoords0.clone();
            this.joints0 = joints0 == null ? new int[0] : joints0.clone();
            this.weights0 = weights0 == null ? new float[0] : weights0.clone();
            this.indices = indices == null ? new int[0] : indices.clone();

            if (this.positions.length == 0 || this.positions.length % 3 != 0)
                throw new IllegalArgumentException("POSITION must contain xyz triples");
            int vertices = this.positions.length / 3;
            if (this.normals.length != 0 && this.normals.length != this.positions.length)
                throw new IllegalArgumentException("NORMAL count differs from POSITION count");
            if (this.texCoords0.length != 0 && this.texCoords0.length != vertices * 2)
                throw new IllegalArgumentException("TEXCOORD_0 count differs from POSITION count");
            if ((this.joints0.length == 0) != (this.weights0.length == 0))
                throw new IllegalArgumentException("JOINTS_0 and WEIGHTS_0 must be provided together");
            if (this.joints0.length != 0 && this.joints0.length != vertices * 4)
                throw new IllegalArgumentException("JOINTS_0 must contain four indices per vertex");
            if (this.weights0.length != 0 && this.weights0.length != vertices * 4)
                throw new IllegalArgumentException("WEIGHTS_0 must contain four weights per vertex");
            for (int joint : this.joints0) if (joint < 0) throw new IllegalArgumentException("Joint index cannot be negative");
            for (float weight : this.weights0) if (!Float.isFinite(weight) || weight < 0.0f)
                throw new IllegalArgumentException("Weights must be finite and non-negative");
            for (int index : this.indices) if (index < 0 || index >= vertices)
                throw new IllegalArgumentException("Index " + index + " is outside vertex range 0.." + (vertices - 1));

            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < this.positions.length; i += 3) {
                float x = this.positions[i];
                float y = this.positions[i + 1];
                float z = this.positions[i + 2];
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
                maxZ = Math.max(maxZ, z);
            }
            this.boundsCenterX = (minX + maxX) * 0.5f;
            this.boundsCenterY = (minY + maxY) * 0.5f;
            this.boundsCenterZ = (minZ + maxZ) * 0.5f;
        }

        public int mode() { return mode; }
        public String materialSlot() { return materialSlot; }
        /** Returns -1 when the primitive does not explicitly reference a material. */
        public int materialIndex() { return materialIndex; }
        public float[] positions() { return positions.clone(); }
        public float[] normals() { return normals.clone(); }
        public float[] texCoords0() { return texCoords0.clone(); }
        public int[] joints0() { return joints0.clone(); }
        public float[] weights0() { return weights0.clone(); }
        public int[] indices() { return indices.clone(); }
        /** Returns the center of the local axis-aligned bounds as {@code x, y, z}. */
        public float[] boundsCenter() { return new float[]{boundsCenterX, boundsCenterY, boundsCenterZ}; }
        public int vertexCount() { return positions.length / 3; }
        public boolean isSkinned() { return joints0.length != 0; }
        public boolean hasTexCoords() { return texCoords0.length != 0; }
    }
}
