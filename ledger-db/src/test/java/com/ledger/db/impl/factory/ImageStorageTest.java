package com.ledger.db.impl.factory;

import com.ledger.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 上传边界与内容安全：客户端声明的类型/文件名不可信，落盘的是重新编码的纯像素图片。
 */
class ImageStorageTest {

    private static final int MAX_IMAGE_BYTES = 50 * 1024 * 1024;

    @TempDir
    Path imageDir;

    private ImageStorage storage() {
        ImageStorage storage = new ImageStorage();
        ReflectionTestUtils.setField(storage, "imageBaseDir", imageDir.toString());
        return storage;
    }

    private byte[] image(String format, int width, int height, int imageType, boolean alpha) throws Exception {
        BufferedImage source = new BufferedImage(width, height, imageType);
        Graphics2D graphics = source.createGraphics();
        try {
            if (!alpha) {
                graphics.setColor(new Color(245, 230, 210));
                graphics.fillRect(0, 0, width, height);
            }
            graphics.setColor(new Color(28, 92, 170, alpha ? 180 : 255));
            graphics.fillRect(2, 2, Math.max(1, width - 4), Math.max(1, height - 4));
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(source, format, out));
        return out.toByteArray();
    }

    private byte[] concat(byte[] left, byte[] right) {
        byte[] joined = Arrays.copyOf(left, left.length + right.length);
        System.arraycopy(right, 0, joined, left.length, right.length);
        return joined;
    }

    @Test
    @DisplayName("PNG 被重新编码，附加在图片后的脚本/HTML载荷不会落盘，返回的路径在根目录内")
    void pngTrailingPayload_isDiscarded() throws Exception {
        byte[] payload = "<script>alert('audit-xss')</script>".getBytes(StandardCharsets.UTF_8);
        byte[] source = concat(image("png", 24, 18, BufferedImage.TYPE_INT_ARGB, true), payload);

        String accessPath = storage().save(new MockMultipartFile("file", "sample.PNG", "image/png", source),
                "factoryStyle", 7);

        assertTrue(accessPath.startsWith("/lemonLedgerImages/factoryStyle/7/"));
        assertTrue(accessPath.endsWith(".png"));
        Path saved = imageDir.resolve("factoryStyle").resolve("7").resolve(accessPath.substring(accessPath.lastIndexOf('/') + 1));
        byte[] normalized = Files.readAllBytes(saved);
        assertFalse(new String(normalized, StandardCharsets.ISO_8859_1).contains("audit-xss"));
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(normalized));
        assertNotNull(decoded);
        assertEquals(24, decoded.getWidth());
        assertEquals(18, decoded.getHeight());
        assertTrue(decoded.getColorModel().hasAlpha());
        assertEquals("/lemonLedgerImages/factoryStyle/7/" + saved.getFileName(), accessPath);
    }

    @Test
    @DisplayName("真实 JPEG 保留 .jpg，忽略伪造的 MIME，重编码后无原始尾随载荷")
    void jpeg_isCanonicallyReencoded() throws Exception {
        byte[] marker = "TRAILING_JPEG_METADATA_MARKER".getBytes(StandardCharsets.UTF_8);
        byte[] source = concat(image("jpeg", 32, 20, BufferedImage.TYPE_INT_RGB, false), marker);

        String accessPath = storage().save(new MockMultipartFile("file", "photo.JPEG", "text/html", source),
                "moldFee", 9);

        assertTrue(accessPath.endsWith(".jpg"));
        Path saved = imageDir.resolve("moldFee").resolve("9").resolve(accessPath.substring(accessPath.lastIndexOf('/') + 1));
        byte[] normalized = Files.readAllBytes(saved);
        assertEquals(0xff, normalized[0] & 0xff);
        assertEquals(0xd8, normalized[1] & 0xff);
        assertFalse(new String(normalized, StandardCharsets.ISO_8859_1).contains("TRAILING_JPEG_METADATA_MARKER"));
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(normalized));
        assertNotNull(decoded);
        assertEquals(32, decoded.getWidth());
        assertEquals(20, decoded.getHeight());
    }

    @Test
    @DisplayName("GIF/BMP 都是重新编码后的静态 PNG，原文件尾随的 HTML 不会保留")
    void gifAndBmp_areNormalizedToPng() throws Exception {
        for (String[] item : new String[][]{{"gif", ".gif"}, {"bmp", ".bmp"}}) {
            byte[] payload = "<html>not-in-output</html>".getBytes(StandardCharsets.UTF_8);
            byte[] source = concat(image(item[0], 16, 12, BufferedImage.TYPE_INT_RGB, false), payload);
            String accessPath = storage().save(new MockMultipartFile("file", "picture" + item[1], "image/gif", source),
                    "factoryStyle", 11);
            assertTrue(accessPath.endsWith(".png"));
            Path saved = imageDir.resolve("factoryStyle").resolve("11").resolve(accessPath.substring(accessPath.lastIndexOf('/') + 1));
            byte[] normalized = Files.readAllBytes(saved);
            assertEquals(0x89, normalized[0] & 0xff);
            assertFalse(new String(normalized, StandardCharsets.ISO_8859_1).contains("not-in-output"));
        }
    }

    @Test
    @DisplayName("伪装成图片的 HTML/SVG 和扩展名不一致内容均被拒绝且不落盘")
    void disguisedOrMismatchedContent_isRejected() throws Exception {
        MockMultipartFile html = new MockMultipartFile("file", "fake.png", "image/png",
                "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
        assertThrows(BizException.class, () -> storage().save(html, "factoryStyle", 1));

        MockMultipartFile svg = new MockMultipartFile("file", "vector.svg", "image/svg+xml",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8));
        BizException ext = assertThrows(BizException.class, () -> storage().save(svg, "factoryStyle", 1));
        assertTrue(ext.getMessage().contains("仅支持 JPG、PNG、GIF、BMP"));

        MockMultipartFile mismatch = new MockMultipartFile("file", "renamed.jpg", "image/jpeg",
                image("png", 8, 8, BufferedImage.TYPE_INT_ARGB, false));
        assertThrows(BizException.class, () -> storage().save(mismatch, "factoryStyle", 1));
        assertTrue(Files.notExists(imageDir.resolve("factoryStyle")));
    }

    @Test
    @DisplayName("仅凭超大尺寸头在像素解码前拒绝，防止高压缩比炸弹耗尽内存")
    void oversizedDimensions_areRejectedBeforeDecode() {
        byte[] ihdr = new byte[25];
        System.arraycopy(new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 13,
                'I', 'H', 'D', 'R'}, 0, ihdr, 0, 16);
        writeInt(ihdr, 16, 13000);
        writeInt(ihdr, 20, 13000);
        ihdr[24] = 8;
        // 追加一个空 IDAT 块，确保格式头合法；长宽检查发生在完整像素解码之前。
        byte[] tail = new byte[25];
        System.arraycopy("IDAT".getBytes(StandardCharsets.ISO_8859_1), 0, tail, 4, 4);
        byte[] source = concat(ihdr, tail);
        CRC32 crc = new CRC32();
        crc.update(ihdr, 12, 13);
        writeInt(source, 29, (int) crc.getValue());
        MockMultipartFile file = new MockMultipartFile("file", "huge.png", "image/png", source);

        BizException exception = assertThrows(BizException.class, () -> storage().save(file, "factoryStyle", 1));
        assertTrue(exception.getMessage().contains("图片分辨率过大") || exception.getMessage().contains("图片内容损坏"),
                exception.getMessage());
        assertTrue(Files.notExists(imageDir.resolve("factoryStyle")));
    }

    @Test
    @DisplayName("超过 50MB 一个字节也在读取/解码前拒绝，并给出明确提示")
    void overFiftyMegabytes_isRejected() {
        MockMultipartFile file = new MockMultipartFile("file", "sample.jpg", "image/jpeg", new byte[MAX_IMAGE_BYTES + 1]);
        BizException exception = assertThrows(BizException.class, () -> storage().save(file, "factoryStyle", 1));
        assertEquals("图片大小不能超过 50MB", exception.getMessage());
    }

    @Test
    @DisplayName("图片读取仅允许根目录内既有位图白名单后缀，拒绝路径穿越和非位图")
    void imageReadAllowlist_containsOnlyRasterInsideRoot() throws Exception {
        ImageStorage storage = storage();
        Path okay = imageDir.resolve("factoryStyle").resolve("1").resolve("legacy.JPG");
        assertNotNull(storage.resolveImageForRead("factoryStyle/1/legacy.JPG"));
        assertEquals("image/jpeg", storage.mediaTypeFor(okay));
        assertNull(storage.resolveImageForRead("../outside.png"));
        assertNull(storage.resolveImageForRead("factoryStyle/1/file.svg"));
        assertNull(storage.resolveImageForRead("factoryStyle/1/file.html"));
        assertNull(storage.resolveImageForRead("factoryStyle/1/file.png\0.jpg"));
        assertNull(storage.resolveImageForRead(""));
    }

    private static void writeInt(byte[] target, int offset, int value) {
        target[offset] = (byte) (value >>> 24);
        target[offset + 1] = (byte) (value >>> 16);
        target[offset + 2] = (byte) (value >>> 8);
        target[offset + 3] = (byte) value;
    }
}
