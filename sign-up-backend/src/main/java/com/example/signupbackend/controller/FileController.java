package com.example.signupbackend.controller;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.PutObjectRequest;
import com.example.signupbackend.entity.ImageUploadResult;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventStaffService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/file")
public class FileController {
    private static final long MAX_IMAGE_SIZE = 5 * 1024 * 1024;
    private static final DateTimeFormatter MONTH_PATH_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM");
    private static final Set<String> ALLOWED_SCOPES = Set.of(
            "events", "units", "users", "athletes", "coaches", EventStaffService.PHOTO_SCOPE);
    private static final Map<String, String> ALLOWED_CONTENT_TYPES = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"
    );

    @Autowired
    private AuthUserResolver authUserResolver;

    @Autowired
    private EventStaffService eventStaffService;

    @Value("${aliyun.oss.endpoint:}")
    private String endpoint;

    @Value("${aliyun.oss.bucket:}")
    private String bucket;

    @Value("${aliyun.oss.access-key-id:}")
    private String accessKeyId;

    @Value("${aliyun.oss.access-key-secret:}")
    private String accessKeySecret;

    @Value("${aliyun.oss.public-base-url:}")
    private String publicBaseUrl;

    @PostMapping("/image")
    public Response<ImageUploadResult> uploadImage(@RequestHeader(value = "Authorization", required = false) String token,
                                                   @RequestParam("file") MultipartFile file,
                                                   @RequestParam(value = "scope", defaultValue = "events") String scope,
                                                   @RequestParam(value = "eventId", required = false) Long eventId) {
        User currentUser = requireLogin(token);
        String normalizedScope = normalizeScope(scope);
        if (normalizedScope == null) {
            return Response.error("图片分类不支持");
        }
        String objectScope = normalizedScope;
        if (EventStaffService.PHOTO_SCOPE.equals(normalizedScope)) {
            eventStaffService.requireManageableEvent(eventId, currentUser);
            objectScope += "/" + eventId;
        }
        if (!isConfigured()) {
            return Response.error("OSS配置不完整，请检查环境变量或本地.env/.env.local配置");
        }
        if (file == null || file.isEmpty()) {
            return Response.error("请选择图片文件");
        }
        if (file.getSize() > MAX_IMAGE_SIZE) {
            return Response.error("图片不能超过5MB");
        }

        String contentType = normalizeContentType(file.getContentType());
        String extension = ALLOWED_CONTENT_TYPES.get(contentType);
        if (extension == null) {
            extension = resolveExtension(file.getOriginalFilename());
            if (extension == null) {
                return Response.error("只支持JPG、PNG、WebP图片");
            }
            contentType = contentTypeForExtension(extension);
        }

        String objectKey = buildObjectKey(objectScope, extension);
        OSS ossClient = new OSSClientBuilder().build(normalizeEndpoint(endpoint), accessKeyId, accessKeySecret);
        try {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentType(contentType);
            metadata.setContentLength(file.getSize());
            metadata.setCacheControl("public, max-age=31536000, immutable");
            PutObjectRequest request = new PutObjectRequest(bucket, objectKey, file.getInputStream(), metadata);
            ossClient.putObject(request);
            return Response.success(new ImageUploadResult(buildPublicUrl(objectKey), objectKey));
        } catch (IOException e) {
            return Response.error("图片读取失败");
        } catch (Exception e) {
            return Response.error("图片上传失败：" + e.getMessage());
        } finally {
            ossClient.shutdown();
        }
    }

    private User requireLogin(String token) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        return currentUser;
    }

    private boolean isConfigured() {
        return hasText(endpoint) && hasText(bucket) && hasText(accessKeyId) && hasText(accessKeySecret) && hasText(publicBaseUrl);
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private String normalizeScope(String scope) {
        String value = scope == null ? "" : scope.trim().toLowerCase(Locale.ROOT);
        return ALLOWED_SCOPES.contains(value) ? value : null;
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        return contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
    }

    private String resolveExtension(String filename) {
        if (filename == null) {
            return null;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return ".jpg";
        }
        if (lower.endsWith(".png")) {
            return ".png";
        }
        if (lower.endsWith(".webp")) {
            return ".webp";
        }
        return null;
    }

    private String contentTypeForExtension(String extension) {
        if (".png".equals(extension)) {
            return "image/png";
        }
        if (".webp".equals(extension)) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    private String buildObjectKey(String scope, String extension) {
        String monthPath = LocalDate.now().format(MONTH_PATH_FORMAT);
        return scope + "/" + monthPath + "/" + System.currentTimeMillis() + "-" + UUID.randomUUID() + extension;
    }

    private String normalizeEndpoint(String value) {
        String trimmed = value.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        return "https://" + trimmed;
    }

    private String buildPublicUrl(String objectKey) {
        String base = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
        return base + "/" + objectKey;
    }
}
