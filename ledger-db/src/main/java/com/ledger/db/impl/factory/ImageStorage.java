package com.ledger.db.impl.factory;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.ledger.common.exception.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 样板图片的落盘与删除：把「/lemonLedgerImages/xxx」这种访问路径翻译成磁盘路径，
 * 并处理空目录清理，避免各业务重复写一份。
 *
 * @author ahui
 * @since 2026-11-27
 */
@Component
public class ImageStorage {

    private static final long MAX_IMAGE_SIZE = 50L * 1024 * 1024;

    /** 解码前的像素上限，防止小体积高压缩比图片在服务端解码时耗尽内存。 */
    private static final long MAX_IMAGE_PIXELS = 48_000_000L;

    private static final int MAX_IMAGE_EDGE = 12_000;

    private static final List<String> ALLOWED_UPLOAD_EXTENSIONS =
            Arrays.asList(".jpg", ".jpeg", ".png", ".gif", ".bmp");

    private static final List<String> ALLOWED_SERVED_EXTENSIONS =
            Arrays.asList(".jpg", ".jpeg", ".png", ".gif", ".bmp");

    private static final String ACCESS_PREFIX = "/lemonLedgerImages/";

    @Value("${ledger.upload.image-base-dir:../lemonLedgerImages}")
    private String imageBaseDir;

    /**
     * 保存上传的图片：扩展名白名单 + 文件魔数校验 + ImageIO 真实解码，再重新编码成
     * 只含像素数据的标准 JPEG/PNG，原文件中的脚本、元数据或追加内容不会被落盘。
     * JPEG 输入仍保存为 JPEG；PNG/GIF/BMP 输入统一保存为无损 PNG（动态 GIF 取首帧）。
     * 不信任客户端声明的 Content-Type。
     */
    public String save(MultipartFile file, String subDir, Integer ownerId) {
        if (ObjectUtil.isEmpty(file) || file.isEmpty()) {
            throw new BizException("请先选择图片");
        }
        if (file.getSize() > MAX_IMAGE_SIZE) {
            throw new BizException("图片大小不能超过 50MB");
        }
        String originalFilename = file.getOriginalFilename();
        if (StrUtil.isBlank(originalFilename)) {
            throw new BizException("无法识别图片格式");
        }
        String extension = resolveExtension(originalFilename);
        if (!ALLOWED_UPLOAD_EXTENSIONS.contains(extension)) {
            throw new BizException("仅支持 JPG、PNG、GIF、BMP 格式的图片");
        }

        byte[] source;
        try {
            source = file.getBytes();
        } catch (IOException exception) {
            throw new BizException("读取上传图片失败，请重新选择", exception);
        }
        String detected = detectFormatByMagic(source);
        if (detected == null || !extensionMatchesFormat(extension, detected)) {
            throw new BizException("图片内容与扩展名不一致，或不是受支持的图片格式");
        }
        BufferedImage decoded = decodeSafely(source);
        String outputFormat = "jpeg".equals(detected) ? "jpeg" : "png";
        byte[] normalized;
        try {
            normalized = encodeCanonical(decoded, outputFormat);
        } catch (IOException | RuntimeException exception) {
            throw new BizException("图片安全重编码失败，请更换图片后重试", exception);
        }
        if (normalized.length == 0 || normalized.length > MAX_IMAGE_SIZE) {
            throw new BizException("图片重新编码后超过 50MB，请压缩或降低分辨率后再上传");
        }

        Path targetDir = Paths.get(imageBaseDir, subDir, String.valueOf(ownerId));
        String storedExtension = "jpeg".equals(outputFormat) ? ".jpg" : ".png";
        Path targetPath = targetDir.resolve(UUID.randomUUID().toString().replace("-", "") + storedExtension);
        try {
            Files.createDirectories(targetDir);
            Files.write(targetPath, normalized, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(targetPath);
            } catch (IOException ignored) {
                // 写入失败后的清理失败不掩盖原始异常，目标文件使用随机新文件名。
            }
            throw new BizException("图片保存到磁盘失败，请稍后重试", exception);
        }

        return ACCESS_PREFIX + Paths.get(subDir, String.valueOf(ownerId), targetPath.getFileName().toString())
                .toString()
                .replace("\\", "/");
    }

    /** 仅按文件头识别允许的位图格式，不读取客户端提供的文件名或 MIME 断言格式。 */
    private String detectFormatByMagic(byte[] bytes) {
        if (bytes == null || bytes.length < 2) {
            return null;
        }
        if (bytes.length >= 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E
                && bytes[3] == 0x47 && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xFF && (bytes[1] & 0xff) == 0xD8 && (bytes[2] & 0xff) == 0xFF) {
            return "jpeg";
        }
        if (bytes.length >= 6 && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F'
                && bytes[3] == '8' && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a') {
            return "gif";
        }
        if (bytes.length >= 2 && bytes[0] == 'B' && bytes[1] == 'M') {
            return "bmp";
        }
        return null;
    }

    private boolean extensionMatchesFormat(String extension, String format) {
        if ("jpeg".equals(format)) {
            return ".jpg".equals(extension) || ".jpeg".equals(extension);
        }
        return ("." + format).equals(extension);
    }

    /** 解码前用 ImageReader 读取真实尺寸限制像素总量，再完整解码像素。 */
    private BufferedImage decodeSafely(byte[] source) {
        ImageReader reader = null;
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(source))) {
            if (input == null) {
                throw new BizException("无法解析图片内容，请重新选择有效图片");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new BizException("图片内容损坏或格式不受支持");
            }
            reader = readers.next();
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= 0 || height <= 0 || width > MAX_IMAGE_EDGE || height > MAX_IMAGE_EDGE
                    || (long) width * height > MAX_IMAGE_PIXELS) {
                throw new BizException("图片分辨率过大：单边不能超过 12000 像素，总像素不能超过 4800 万");
            }
            BufferedImage decoded = reader.read(0);
            if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
                throw new BizException("图片内容损坏，无法解码");
            }
            return decoded;
        } catch (BizException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new BizException("图片内容损坏或不是有效图片，请重新选择", exception);
        } finally {
            if (reader != null) {
                reader.dispose();
            }
        }
    }

    /** 从解码后的像素新建标准画布并写新文件，不沿用原图任何元数据段或动画扩展块。 */
    private byte[] encodeCanonical(BufferedImage decoded, String format) throws IOException {
        int width = decoded.getWidth();
        int height = decoded.getHeight();
        boolean alpha = !"jpeg".equals(format) && decoded.getColorModel().hasAlpha();
        BufferedImage canonical = new BufferedImage(width, height,
                alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canonical.createGraphics();
        try {
            if (!alpha) {
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, width, height);
            }
            graphics.drawImage(decoded, 0, 0, null);
        } finally {
            graphics.dispose();
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if ("jpeg".equals(format)) {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam parameter = writer.getDefaultWriteParam();
            parameter.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            parameter.setCompressionQuality(0.92f);
            try (ImageOutputStream imageOutput = ImageIO.createImageOutputStream(output)) {
                if (imageOutput == null) {
                    throw new IOException("cannot allocate image output stream");
                }
                writer.setOutput(imageOutput);
                writer.write(null, new IIOImage(canonical, null, null), parameter);
            } finally {
                writer.dispose();
            }
        } else if (!ImageIO.write(canonical, "png", output)) {
            throw new IOException("png writer unavailable");
        }
        return output.toByteArray();
    }

    /**
     * 供图片读取端点解析历史与当前文件：仅允许位图白名单后缀且在图片根目录内，其他文件即使
     * 存在于挂载目录也拒绝读取。上传的新文件总是重新编码后的 .jpg/.png；白名单兼容历史图片。
     */
    public Path resolveImageForRead(String relativePath) {
        if (StrUtil.isBlank(relativePath) || relativePath.indexOf('\0') >= 0) {
            return null;
        }
        Path basePath = Paths.get(imageBaseDir).toAbsolutePath().normalize();
        Path targetPath = basePath.resolve(relativePath).normalize();
        if (!targetPath.startsWith(basePath) || targetPath.equals(basePath)) {
            return null;
        }
        String fileName = targetPath.getFileName().toString().toLowerCase(Locale.ROOT);
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || !ALLOWED_SERVED_EXTENSIONS.contains(fileName.substring(dotIndex))) {
            return null;
        }
        return targetPath;
    }

    /** 根据白名单后缀返回固定图片 MIME，不依赖可能被旧文件内容误导的探测。 */
    public String mediaTypeFor(Path targetPath) {
        String fileName = targetPath.getFileName().toString().toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".png")) {
            return "image/png";
        }
        if (fileName.endsWith(".jpg") || fileName.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (fileName.endsWith(".gif")) {
            return "image/gif";
        }
        return "image/bmp";
    }

    /**
     * 删除访问路径对应的磁盘文件并向上清理空目录。
     *
     * @param accessPath 数据库里的访问路径
     */
    public void delete(String accessPath) {
        Path targetPath = resolveFilePath(accessPath);
        if (ObjectUtil.isEmpty(targetPath)) {
            throw new BizException("图片路径不合法，出于安全考虑已拒绝删除");
        }
        try {
            Files.deleteIfExists(targetPath);
            cleanEmptyParents(targetPath.getParent());
        } catch (IOException exception) {
            throw new BizException("删除磁盘上的图片文件失败，请稍后重试", exception);
        }
    }

    /**
     * 从原始文件名里取小写后缀。
     */
    private String resolveExtension(String originalFilename) {
        int dotIndex = originalFilename.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == originalFilename.length() - 1) {
            return "";
        }
        return originalFilename.substring(dotIndex).toLowerCase(Locale.ROOT);
    }

    /**
     * 访问路径 → 磁盘绝对路径，越界返回 null。
     */
    private Path resolveFilePath(String accessPath) {
        if (StrUtil.isBlank(accessPath) || !accessPath.startsWith(ACCESS_PREFIX)) {
            return null;
        }
        String relativePath = accessPath.substring(ACCESS_PREFIX.length());
        if (StrUtil.isBlank(relativePath)) {
            return null;
        }
        Path basePath = Paths.get(imageBaseDir).toAbsolutePath().normalize();
        Path targetPath = basePath.resolve(relativePath).normalize();
        if (!targetPath.startsWith(basePath)) {
            return null;
        }
        return targetPath;
    }

    /**
     * 从起始目录向上删空目录，最多到图片根目录。
     */
    private void cleanEmptyParents(Path startPath) {
        if (ObjectUtil.isEmpty(startPath)) {
            return;
        }
        Path basePath = Paths.get(imageBaseDir).toAbsolutePath().normalize();
        Path currentPath = startPath;
        while (ObjectUtil.isNotEmpty(currentPath)
                && currentPath.startsWith(basePath)
                && !currentPath.equals(basePath)) {
            try {
                if (!Files.exists(currentPath)) {
                    currentPath = currentPath.getParent();
                    continue;
                }
                if (!Files.isDirectory(currentPath)) {
                    break;
                }
                boolean empty;
                try (Stream<Path> pathStream = Files.list(currentPath)) {
                    empty = pathStream.findAny().isEmpty();
                }
                if (!empty) {
                    break;
                }
                Files.deleteIfExists(currentPath);
                currentPath = currentPath.getParent();
            } catch (IOException exception) {
                break;
            }
        }
    }
}
