package com.example.signupbackend.service;

import com.aliyun.oss.HttpMethod;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.CannedAccessControlList;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.PutObjectRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

@Service
public class BadgeExportStorageService {
    @Value("${aliyun.oss.endpoint:}")
    private String endpoint;

    @Value("${aliyun.oss.bucket:}")
    private String bucket;

    @Value("${aliyun.oss.access-key-id:}")
    private String accessKeyId;

    @Value("${aliyun.oss.access-key-secret:}")
    private String accessKeySecret;

    public StoredExport upload(Long eventId, String taskId, String fileName, Path archive) {
        validateConfiguration();
        String objectKey = "badge-exports/" + eventId + "/" + taskId + ".zip";
        OSS client = createClient();
        try {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentType("application/zip");
            metadata.setContentLength(Files.size(archive));
            metadata.setContentDisposition(contentDisposition(fileName));
            metadata.setObjectAcl(CannedAccessControlList.Private);
            client.putObject(new PutObjectRequest(bucket, objectKey, archive.toFile(), metadata));
            return new StoredExport(objectKey, Files.size(archive));
        } catch (Exception e) {
            try {
                client.deleteObject(bucket, objectKey);
            } catch (Exception ignored) {
            }
            throw new IllegalStateException("名牌文件上传失败：" + e.getMessage(), e);
        } finally {
            client.shutdown();
        }
    }

    public SignedDownload createDownloadUrl(String objectKey, Duration validity) {
        validateConfiguration();
        LocalDateTime expiresAt = LocalDateTime.now().plus(validity);
        Date expiration = Date.from(expiresAt.atZone(ZoneId.systemDefault()).toInstant());
        OSS client = createClient();
        try {
            GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, objectKey, HttpMethod.GET);
            request.setExpiration(expiration);
            URL url = client.generatePresignedUrl(request);
            return new SignedDownload(url.toString(), expiresAt);
        } finally {
            client.shutdown();
        }
    }

    public void writeDownload(String objectKey, OutputStream output) throws IOException {
        validateConfiguration();
        OSS client = createClient();
        try (OSSObject object = client.getObject(bucket, objectKey)) {
            object.getObjectContent().transferTo(output);
        } finally {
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

    private String contentDisposition(String fileName) {
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=badges.zip; filename*=UTF-8''" + encoded;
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

    public record StoredExport(String objectKey, long fileSize) {
    }

    public record SignedDownload(String url, LocalDateTime expiresAt) {
    }
}
