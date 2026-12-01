package ru.progrevgoev.yasm.render.client;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Vertex layout used by the YASM glTF shader.
 *
 * <p>Minecraft 1.21 only registers a fixed set of vertex elements, so the joint
 * and weight attributes are registered as custom float UV elements. The names,
 * not the usage, are what {@code ShaderInstance} binds to the GLSL attribute
 * locations. The layout is:</p>
 *
 * <pre>
 * Position  float3
 * UV0       float2
 * Normal    byte3 (normalized)
 * padding   byte
 * Joints    float4
 * Weights   float4
 * </pre>
 */
@OnlyIn(Dist.CLIENT)
public final class GltfVertexFormat {
    public static final VertexFormatElement JOINTS = VertexFormatElement.register(
            VertexFormatElement.findNextId(),
            1,
            VertexFormatElement.Type.FLOAT,
            VertexFormatElement.Usage.UV,
            4
    );

    public static final VertexFormatElement WEIGHTS = VertexFormatElement.register(
            VertexFormatElement.findNextId(),
            2,
            VertexFormatElement.Type.FLOAT,
            VertexFormatElement.Usage.UV,
            4
    );

    public static final VertexFormat FORMAT = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION)
            .add("UV0", VertexFormatElement.UV0)
            .add("Normal", VertexFormatElement.NORMAL)
            .padding(1)
            .add("Joints", JOINTS)
            .add("Weights", WEIGHTS)
            .build();

    private GltfVertexFormat() {
    }
}
