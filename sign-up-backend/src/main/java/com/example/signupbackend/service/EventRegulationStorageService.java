package com.example.signupbackend.service;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.PutObjectRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
public class EventRegulationStorageService {
    private static final Logger log = LoggerFactory.getLogger(EventRegulationStorageService.class);
    private static final long MAX_FILE_SIZE = 50L * 1024 * 1024;
    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] DOC_SIGNATURE = new byte[]{
            (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };
    private static final Set<String> GENERIC_CONTENT_TYPES = Set.of("application/octet-stream", "application/x-download");

    @Value("${aliyun.oss.endpoint:}")
    private String endpoint;

    @Value("${aliyun.oss.bucket:}")
    private String bucket;

    @Value("${aliyun.oss.access-key-id:}")
    private String accessKeyId;

    @Value("${aliyun.oss.access-key-secret:}")
    private String accessKeySecret;

    public StoredRegulation upload(Long eventId, MultipartFile file) {
        validateConfiguration();
        RegulationFileType fileType = validateFile(file);

        String fileName = sanitizeFileName(file.getOriginalFilename());
        String objectKey = "event-regulations/" + eventId + "/" + System.currentTimeMillis() + "-" + UUID.randomUUID() + fileType.extension();
        OSS ossClient = createClient();
        try (InputStream inputStream = file.getInputStream()) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentType(fileType.contentType());
            metadata.setContentLength(file.getSize());
            PutObjectRequest request = new PutObjectRequest(bucket, objectKey, inputStream, metadata);
            ossClient.putObject(request);
            return new StoredRegulation(objectKey, fileName, file.getSize());
        } catch (IOException e) {
            throw new IllegalStateException("赛事规程读取失败", e);
        } catch (Exception e) {
            throw new IllegalStateException("赛事规程上传失败：" + e.getMessage(), e);
        } finally {
            ossClient.shutdown();
        }
    }

    public void writeTo(String objectKey, OutputStream outputStream) throws IOException {
        validateConfiguration();
        OSS ossClient = createClient();
        OSSObject object = null;
        try {
            object = ossClient.getObject(bucket, objectKey);
            try (InputStream inputStream = object.getObjectContent()) {
                inputStream.transferTo(outputStream);
            }
        } finally {
            if (object != null) {
                object.close();
            }
            ossClient.shutdown();
        }
    }

    public void deleteQuietly(String objectKey) {
        if (objectKey == null || objectKey.isBlank() || !isConfigured()) {
            return;
        }
        OSS ossClient = createClient();
        try {
            ossClient.deleteObject(bucket, objectKey);
        } catch (Exception e) {
            log.warn("Failed to delete event regulation object: {}", objectKey, e);
        } finally {
            ossClient.shutdown();
        }
    }

    RegulationFileType validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择赛事规程文件");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("赛事规程不能超过50MB");
        }
        String originalFilename = file.getOriginalFilename();
        RegulationFileType fileType = RegulationFileType.fromFilename(originalFilename);
        validateContentType(file.getContentType(), fileType);
        validateFileStructure(file, fileType);
        return fileType;
    }

    private String sanitizeFileName(String originalFilename) {
        String fileName = Paths.get(originalFilename).getFileName().toString().trim();
        if (fileName.length() <= 255) {
            return fileName;
        }
        RegulationFileType fileType = RegulationFileType.fromFilename(fileName);
        return fileName.substring(0, 255 - fileType.extension().length()) + fileType.extension();
    }

    public String contentTypeForFileName(String fileName) {
        return RegulationFileType.fromFilename(fileName).contentType();
    }

    public String extensionForFileName(String fileName) {
        return RegulationFileType.fromFilename(fileName).extension();
    }

    private void validateContentType(String rawContentType, RegulationFileType fileType) {
        String contentType = rawContentType == null ? "" : rawContentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (!fileType.contentType().equals(contentType) && !GENERIC_CONTENT_TYPES.contains(contentType)) {
            throw new IllegalArgumentException("赛事规程文件类型与扩展名不一致");
        }
    }

    private void validateFileStructure(MultipartFile file, RegulationFileType fileType) {
        try {
            if (fileType == RegulationFileType.DOCX) {
                validateDocxStructure(file);
                return;
            }
            byte[] expected = fileType == RegulationFileType.PDF ? PDF_SIGNATURE : DOC_SIGNATURE;
            try (InputStream inputStream = file.getInputStream()) {
                byte[] signature = inputStream.readNBytes(expected.length);
                if (!java.util.Arrays.equals(signature, expected)) {
                    throw new IllegalArgumentException("赛事规程不是有效的" + fileType.label() + "文件");
                }
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("赛事规程文件无法读取", e);
        }
    }

    private void validateDocxStructure(MultipartFile file) throws IOException {
        boolean hasContentTypes = false;
        boolean hasDocument = false;
        try (ZipInputStream zipInputStream = new ZipInputStream(file.getInputStream())) {
            ZipEntry entry;
            int inspectedEntries = 0;
            while ((entry = zipInputStream.getNextEntry()) != null && inspectedEntries++ < 1000) {
                if ("[Content_Types].xml".equals(entry.getName())) {
                    hasContentTypes = true;
                } else if ("word/document.xml".equals(entry.getName())) {
                    hasDocument = true;
                }
                if (hasContentTypes && hasDocument) {
                    return;
                }
            }
        }
        throw new IllegalArgumentException("赛事规程不是有效的Word文件");
    }

    private void validateConfiguration() {
        if (!isConfigured()) {
            throw new IllegalStateException("OSS配置不完整，请检查本地配置");
        }
    }

    private boolean isConfigured() {
        return hasText(endpoint) && hasText(bucket) && hasText(accessKeyId) && hasText(accessKeySecret);
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private OSS createClient() {
        String normalizedEndpoint = endpoint.trim();
        if (!normalizedEndpoint.startsWith("http://") && !normalizedEndpoint.startsWith("https://")) {
            normalizedEndpoint = "https://" + normalizedEndpoint;
        }
        return new OSSClientBuilder().build(normalizedEndpoint, accessKeyId, accessKeySecret);
    }

    public record StoredRegulation(String objectKey, String fileName, long fileSize) {
    }

    enum RegulationFileType {
        PDF(".pdf", "application/pdf", "PDF"),
        DOC(".doc", "application/msword", "Word"),
        DOCX(".docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word");

        private final String extension;
        private final String contentType;
        private final String label;

        RegulationFileType(String extension, String contentType, String label) {
            this.extension = extension;
            this.contentType = contentType;
            this.label = label;
        }

        String extension() {
            return extension;
        }

        String contentType() {
            return contentType;
        }

        String label() {
            return label;
        }

        static RegulationFileType fromFilename(String fileName) {
            String lower = fileName == null ? "" : fileName.trim().toLowerCase(Locale.ROOT);
            if (lower.endsWith(".docx")) return DOCX;
            if (lower.endsWith(".doc")) return DOC;
            if (lower.endsWith(".pdf")) return PDF;
            throw new IllegalArgumentException("赛事规程只支持PDF、DOC、DOCX文件");
        }
    }
}
