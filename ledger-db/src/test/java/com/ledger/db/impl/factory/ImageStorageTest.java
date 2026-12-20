package com.ledger.db.impl.factory;

import com.ledger.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 图片落盘的大小边界：文件上限只由后端这一处控制，不再与入口配置不一致。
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

    @Test
    @DisplayName("恰好 50MB 的图片允许保存并返回访问路径")
    void exactlyFiftyMegabytes_isAllowed() throws Exception {
        byte[] bytes = new byte[MAX_IMAGE_BYTES];
        MockMultipartFile file = new MockMultipartFile("file", "sample.png", "image/png", bytes);

        String accessPath = storage().save(file, "factoryStyle", 1);

        assertTrue(accessPath.startsWith("/lemonLedgerImages/factoryStyle/1/"));
        assertTrue(accessPath.endsWith(".png"));
        Path saved = imageDir.resolve("factoryStyle").resolve("1").resolve(accessPath.substring(accessPath.lastIndexOf('/') + 1));
        assertEquals(MAX_IMAGE_BYTES, Files.size(saved));
        assertArrayEquals(bytes, Files.readAllBytes(saved));
    }

    @Test
    @DisplayName("超过 50MB 一个字节也拒绝，并给出明确提示")
    void overFiftyMegabytes_isRejected() {
        MockMultipartFile file = new MockMultipartFile("file", "sample.jpg", "image/jpeg", new byte[MAX_IMAGE_BYTES + 1]);

        BizException exception = assertThrows(BizException.class, () -> storage().save(file, "factoryStyle", 1));

        assertEquals("图片大小不能超过 50MB", exception.getMessage());
    }
}
