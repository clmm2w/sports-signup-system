package com.example.signupbackend.service;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.CannedAccessControlList;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.PutObjectRequest;
import com.example.signupbackend.utils.BadgeLayoutSpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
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
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@Service
public class BadgeTemplateStorageService {
    static final long MAX_FILE_SIZE = 20L * 1024 * 1024;
    static final long MAX_PIXELS = 40_000_000L;

    @Value("${aliyun.oss.endpoint:}")
    private String endpoint;

    @Value("${aliyun.oss.bucket:}")
    private String bucket;

    @Value("${aliyun.oss.access-key-id:}")
    private String accessKeyId;

    @Value("${aliyun.oss.access-key-secret:}")
    private String accessKeySecret;

    // Versioned built-in references participate in export snapshots without an OSS object.
    private static final String DEFAULT_PREFIX = "builtin:badge/v1/";

    public static boolean isDefault(String key) {
        return key != null && key.startsWith(DEFAULT_PREFIX);
    }

    static StoredTemplate defaultTemplate(String role) {
        String key = DEFAULT_PREFIX + role;
        return new StoredTemplate(key, "默认模板", 0, BadgeLayoutSpec.WIDTH, BadgeLayoutSpec.HEIGHT,
                sha256(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    public StoredTemplate upload(Long eventId, String role, MultipartFile file) {
        validateConfiguration();
        NormalizedTemplate normalized = normalize(file);
        String objectKey = "badge-templates/" + eventId + "/" + role + "/"
                + System.currentTimeMillis() + "-" + UUID.randomUUID() + ".png";
        OSS client = createClient();
        try (InputStream input = new ByteArrayInputStream(normalized.png())) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentType("image/png");
            metadata.setContentLength(normalized.png().length);
            metadata.setObjectAcl(CannedAccessControlList.Private);
            client.putObject(new PutObjectRequest(bucket, objectKey, input, metadata));
            return new StoredTemplate(
                    objectKey,
                    normalized.fileName(),
                    normalized.png().length,
                    normalized.sourceWidth(),
                    normalized.sourceHeight(),
                    normalized.sha256()
            );
        } catch (Exception e) {
            deleteQuietly(objectKey);
            throw new IllegalStateException("名牌模板上传失败：" + e.getMessage(), e);
        } finally {
            client.shutdown();
        }
    }

    public BufferedImage readImage(String objectKey) {
        validateConfiguration();
        OSS client = createClient();
        OSSObject object = null;
        try {
            object = client.getObject(bucket, objectKey);
            try (InputStream input = object.getObjectContent()) {
                BufferedImage image = ImageIO.read(input);
                if (image == null) {
                    throw new IllegalStateException("名牌模板图片无法读取");
                }
                return image;
            }
        } catch (Exception e) {
            throw new IllegalStateException("读取名牌模板失败：" + e.getMessage(), e);
        } finally {
            if (object != null) {
                try {
                    object.close();
                } catch (IOException ignored) {
                }
            }
            client.shutdown();
        }
    }

    public void deleteQuietly(String objectKey) {
        if (objectKey == null || objectKey.isBlank() || !isConfigured()) {
            return;
        }
        OSS client = createClient();
        try {
            client.deleteObject(bucket, objectKey);
        } catch (Exception ignored) {
        } finally {
            client.shutdown();
        }
    }

    NormalizedTemplate normalize(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择名牌模板图片");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("名牌模板不能超过20MB");
        }

        String fileName = sanitizeFileName(file.getOriginalFilename());
        try (ImageInputStream imageInput = ImageIO.createImageInputStream(file.getInputStream())) {
            if (imageInput == null) {
                throw new IllegalArgumentException("名牌模板图片无法读取");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInput);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("名牌模板只支持PNG或JPG图片");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(imageInput, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!"png".equals(format) && !"jpeg".equals(format) && !"jpg".equals(format)) {
                    throw new IllegalArgumentException("名牌模板只支持PNG或JPG图片");
                }
                validateExtension(fileName, format);
                int sourceWidth = reader.getWidth(0);
                int sourceHeight = reader.getHeight(0);
                validateDimensions(sourceWidth, sourceHeight);
                BufferedImage source = reader.read(0);
                BufferedImage normalized = cropAndScale(source);
                byte[] png = writePng(normalized);
                source.flush();
                normalized.flush();
                return new NormalizedTemplate(
                        fileName,
                        sourceWidth,
                        sourceHeight,
                        png,
                        sha256(png)
                );
            } finally {
                reader.dispose();
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IOException e) {
            throw new IllegalArgumentException("名牌模板图片无法读取", e);
        }
    }

    private void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) {
            throw new IllegalArgumentException("名牌模板像素过大，最多支持4000万像素");
        }
        double actualRatio = width / (double) height;
        double difference = Math.abs(actualRatio - BadgeLayoutSpec.TARGET_RATIO) / BadgeLayoutSpec.TARGET_RATIO;
        if (difference > BadgeLayoutSpec.RATIO_TOLERANCE) {
            throw new IllegalArgumentException(String.format(
                    Locale.ROOT,
                    "图片尺寸为%d×%d，宽高比%.4f；要求90×130mm比例（%.4f），误差不能超过1%%",
                    width, height, actualRatio, BadgeLayoutSpec.TARGET_RATIO
            ));
        }
        if (width < BadgeLayoutSpec.WIDTH || height < BadgeLayoutSpec.HEIGHT) {
            throw new IllegalArgumentException(
                    "图片尺寸为" + width + "×" + height + "，最低需要"
                            + BadgeLayoutSpec.WIDTH + "×" + BadgeLayoutSpec.HEIGHT + "像素"
            );
        }
    }

    private BufferedImage cropAndScale(BufferedImage source) {
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        int cropWidth = sourceWidth;
        int cropHeight = sourceHeight;
        double actualRatio = sourceWidth / (double) sourceHeight;
        if (actualRatio > BadgeLayoutSpec.TARGET_RATIO) {
            cropWidth = Math.max(1, (int) Math.round(sourceHeight * BadgeLayoutSpec.TARGET_RATIO));
        } else {
            cropHeight = Math.max(1, (int) Math.round(sourceWidth / BadgeLayoutSpec.TARGET_RATIO));
        }
        int cropX = Math.max(0, (sourceWidth - cropWidth) / 2);
        int cropY = Math.max(0, (sourceHeight - cropHeight) / 2);

        BufferedImage output = new BufferedImage(
                BadgeLayoutSpec.WIDTH,
                BadgeLayoutSpec.HEIGHT,
                BufferedImage.TYPE_INT_RGB
        );
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, output.getWidth(), output.getHeight());
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(
                    source,
                    0, 0, output.getWidth(), output.getHeight(),
                    cropX, cropY, cropX + cropWidth, cropY + cropHeight,
                    null
            );
        } finally {
            graphics.dispose();
        }
        return output;
    }

    private byte[] writePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(2 * 1024 * 1024);
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("png");
        if (!writers.hasNext()) {
            throw new IOException("当前环境不支持PNG编码");
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream imageOutput = ImageIO.createImageOutputStream(output)) {
            writer.setOutput(imageOutput);
            ImageWriteParam param = writer.getDefaultWriteParam();
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return output.toByteArray();
    }

    private void validateExtension(String fileName, String format) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        boolean png = "png".equals(format) && lower.endsWith(".png");
        boolean jpeg = ("jpeg".equals(format) || "jpg".equals(format))
                && (lower.endsWith(".jpg") || lower.endsWith(".jpeg"));
        if (!png && !jpeg) {
            throw new IllegalArgumentException("名牌模板扩展名与实际图片格式不一致");
        }
    }

    private String sanitizeFileName(String originalFilename) {
        String raw = originalFilename == null ? "" : originalFilename.trim();
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("名牌模板文件名不能为空");
        }
        String fileName = Paths.get(raw).getFileName().toString();
        if (fileName.length() > 255) {
            throw new IllegalArgumentException("名牌模板文件名不能超过255个字符");
        }
        return fileName;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException("计算名牌模板摘要失败", e);
        }
    }

    private void validateConfiguration() {
        if (!isConfigured()) {
            throw new IllegalStateException("OSS配置不完整，请检查环境变量");
        }
    }

    private boolean isConfigured() {
        return hasText(endpoint) && hasText(bucket) && hasText(accessKeyId) && hasText(accessKeySecret);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private OSS createClient() {
        String normalizedEndpoint = endpoint.trim();
        if (!normalizedEndpoint.startsWith("http://") && !normalizedEndpoint.startsWith("https://")) {
            normalizedEndpoint = "https://" + normalizedEndpoint;
        }
        return new OSSClientBuilder().build(normalizedEndpoint, accessKeyId, accessKeySecret);
    }

    record NormalizedTemplate(String fileName, int sourceWidth, int sourceHeight, byte[] png, String sha256) {
    }

    public record StoredTemplate(
            String objectKey,
            String fileName,
            long fileSize,
            int sourceWidth,
            int sourceHeight,
            String sha256
    ) {
    }
}
