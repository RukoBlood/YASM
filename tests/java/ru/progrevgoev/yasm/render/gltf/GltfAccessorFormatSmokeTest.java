package ru.progrevgoev.yasm.render.gltf;

/** Verifies the accessor format rules that can be checked without a GPU. */
public final class GltfAccessorFormatSmokeTest {
    private static final int BYTE = 5120;
    private static final int UNSIGNED_BYTE = 5121;
    private static final int SHORT = 5122;
    private static final int UNSIGNED_SHORT = 5123;

    private GltfAccessorFormatSmokeTest() {
    }

    public static void main(String[] args) {
        require(GltfAccessorDecoder.isSupportedTexCoordFormat(5126, false),
                "non-normalized FLOAT TEXCOORD is accepted");
        require(GltfAccessorDecoder.isSupportedTexCoordFormat(UNSIGNED_BYTE, true),
                "normalized UNSIGNED_BYTE TEXCOORD is accepted");
        require(GltfAccessorDecoder.isSupportedTexCoordFormat(UNSIGNED_SHORT, true),
                "normalized UNSIGNED_SHORT TEXCOORD is accepted");

        require(!GltfAccessorDecoder.isSupportedTexCoordFormat(BYTE, true),
                "normalized signed BYTE TEXCOORD is rejected");
        require(!GltfAccessorDecoder.isSupportedTexCoordFormat(SHORT, true),
                "normalized signed SHORT TEXCOORD is rejected");
        require(!GltfAccessorDecoder.isSupportedTexCoordFormat(UNSIGNED_BYTE, false),
                "non-normalized UNSIGNED_BYTE TEXCOORD is rejected");
        require(!GltfAccessorDecoder.isSupportedTexCoordFormat(5126, true),
                "normalized FLOAT TEXCOORD is rejected");

        System.out.println("glTF accessor format smoke test passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
