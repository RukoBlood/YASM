package ru.progrevgoev.yasm.render;

import de.javagl.jgltf.model.impl.DefaultBufferModel;
import de.javagl.jgltf.model.impl.DefaultBufferViewModel;
import de.javagl.jgltf.model.impl.DefaultImageModel;
import ru.progrevgoev.yasm.render.gltf.GltfModelLoader;
import ru.progrevgoev.yasm.render.gltf.GltfTexture;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;

public final class Phase2SmokeTest {
    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(image, "png", pngOut);
        byte[] png = pngOut.toByteArray();

        Method readPng = GltfModelLoader.class.getDeclaredMethod(
                "readPngDimensions", byte[].class, String.class);
        readPng.setAccessible(true);
        int[] dimensions = (int[]) readPng.invoke(null, png, "test");
        require(dimensions[0] == 3 && dimensions[1] == 2,
                "PNG dimensions: " + dimensions[0] + "x" + dimensions[1]);

        Method decodeDataUri = GltfModelLoader.class.getDeclaredMethod(
                "decodeDataUri", String.class, String.class);
        decodeDataUri.setAccessible(true);
        String dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
        byte[] decoded = (byte[]) decodeDataUri.invoke(null, dataUri, "test");
        require(Arrays.equals(png, decoded), "data URI round trip");

        expectIOException(readPng, new byte[]{1, 2, 3}, "bad");
        expectIOException(decodeDataUri, "data:image/png;base64,%%%", "bad");

        Method readImageData = GltfModelLoader.class.getDeclaredMethod(
                "readImageData", de.javagl.jgltf.model.ImageModel.class, Path.class, String.class);
        readImageData.setAccessible(true);

        DefaultBufferModel buffer = new DefaultBufferModel();
        buffer.setBufferData(ByteBuffer.wrap(png));
        DefaultBufferViewModel bufferView = new DefaultBufferViewModel(null);
        bufferView.setBufferModel(buffer);
        bufferView.setByteOffset(0);
        bufferView.setByteLength(png.length);
        DefaultImageModel inline = new DefaultImageModel();
        inline.setBufferViewModel(bufferView);
        byte[] inlineData = (byte[]) readImageData.invoke(null, inline, Path.of("."), "inline");
        require(Arrays.equals(png, inlineData), "inline image data");

        Path root = Files.createTempDirectory("yasm-phase2-test-");
        try {
            Path textureDir = root.resolve("textures");
            Files.createDirectories(textureDir);
            Files.write(textureDir.resolve("body.png"), png);

            DefaultImageModel external = new DefaultImageModel();
            external.setUri("textures/body.png");
            byte[] externalData = (byte[]) readImageData.invoke(null, external, root, "external");
            require(Arrays.equals(png, externalData), "external image file");

            DefaultImageModel dataUriImage = new DefaultImageModel();
            dataUriImage.setUri(dataUri);
            byte[] dataUriData = (byte[]) readImageData.invoke(null, dataUriImage, root, "data-uri");
            require(Arrays.equals(png, dataUriData), "data URI image");

            DefaultImageModel escape = new DefaultImageModel();
            escape.setUri("../outside.png");
            expectIOException(readImageData, escape, root, "escape");
        } finally {
            try (var paths = Files.walk(root)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                    }
                });
            }
        }

        GltfTexture texture = new GltfTexture(
                "body", "image/png", png, 3, 2,
                GltfTexture.MagFilter.NEAREST,
                GltfTexture.MinFilter.NEAREST,
                GltfTexture.WrapMode.CLAMP_TO_EDGE,
                GltfTexture.WrapMode.REPEAT);
        require(texture.width() == 3 && texture.height() == 2, "GltfTexture dimensions");
        require(texture.byteLength() == png.length, "GltfTexture byte length");
        require(texture.magFilter() == GltfTexture.MagFilter.NEAREST, "GltfTexture mag filter");
        require(texture.wrapS() == GltfTexture.WrapMode.CLAMP_TO_EDGE, "GltfTexture wrap S");

        System.out.println("Phase 2 smoke test passed");
    }

    private static void expectIOException(Method method, Object... args) throws Exception {
        try {
            method.invoke(null, args);
            throw new AssertionError("Expected IOException from " + method.getName());
        } catch (InvocationTargetException e) {
            require(e.getCause() instanceof IOException,
                    "Expected IOException, got " + e.getCause());
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
