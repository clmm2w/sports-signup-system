package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeExportSnapshot;
import com.example.signupbackend.entity.BadgeAthleteRow;
import com.example.signupbackend.entity.BadgeCoachRow;
import com.example.signupbackend.entity.BadgePerson;
import com.example.signupbackend.entity.BadgePreviewCandidateVO;
import com.example.signupbackend.entity.BadgeTemplateRef;
import com.example.signupbackend.entity.BadgeTemplateStatusVO;
import com.example.signupbackend.entity.BadgeTemplateVersion;
import com.example.signupbackend.entity.BadgeVerifyVO;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportDataMapper;
import com.example.signupbackend.service.BadgeExportService;
import com.example.signupbackend.service.BadgeTemplateService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.utils.BadgeLayoutSpec;
import com.example.signupbackend.utils.DelegationNames;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageConfig;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class BadgeExportServiceImpl implements BadgeExportService {
    private static final int WIDTH = BadgeLayoutSpec.WIDTH;
    private static final int HEIGHT = BadgeLayoutSpec.HEIGHT;
    private static final int QR_SIZE = BadgeLayoutSpec.QR_SIZE;
    private static final String BADGE_RENDER_VERSION = "event-template-layout-v3-adaptive-background";
    private static final String BADGE_FONT_RESOURCE = "/fonts/NotoSansSC-Regular.otf";
    private static final Color LIGHT_TEXT = Color.WHITE;
    private static final Color DARK_TEXT = new Color(15, 23, 42);
    private static final String FONT_COVERAGE_SAMPLE =
            "中国学生体育联合会赛事地点时间主办单位姓名队伍组别运动员教练员领队工作人员"
                    + "跆拳道公开赛杭州浙江壹贰叁ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final Font BADGE_FONT = loadBadgeFont();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final Set<String> DEFAULT_ROLES = BadgeLayoutSpec.ROLE_SET;

    private static final Map<String, RoleStyle> ROLE_STYLES = Map.of(
            "athlete", new RoleStyle("运动员", new Color(43, 122, 219), new Color(50, 151, 232)),
            "coach", new RoleStyle("教练员", new Color(89, 67, 177), new Color(116, 88, 210)),
            "leader", new RoleStyle("领队", new Color(26, 143, 105), new Color(36, 168, 128)),
            "staff", new RoleStyle("工作人员", new Color(218, 123, 36), new Color(235, 147, 58))
    );

    @Autowired
    private EventService eventService;

    @Autowired
    private BadgeExportDataMapper badgeExportDataMapper;

    @Autowired
    private BadgeTemplateService badgeTemplateService;

    @Value("${app.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Value("${app.badge.verify-secret:badge-verify-secret}")
    private String verifySecret;

    @Value("${aliyun.oss.public-base-url:}")
    private String ossPublicBaseUrl;

    @Value("${app.badge.render-threads:2}")
    private int renderThreads;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExecutorService photoExecutor = Executors.newFixedThreadPool(8, runnable -> {
        Thread thread = new Thread(runnable, "badge-photo-downloader");
        thread.setDaemon(true);
        return thread;
    });
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private volatile ExecutorService renderExecutor;

    @Override
    public ExportFile exportBadges(BadgeExportRequest request, User currentUser) {
        try {
            BadgeExportSnapshot snapshot = prepareSnapshot(request, currentUser);
            if (request.getSignupIds() == null || request.getSignupIds().size() != 1 || snapshot.getPeople().size() > 50) {
                throw new IllegalArgumentException("全量名牌请使用后台导出");
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            writeArchive(snapshot, output, progress -> { });
            return new ExportFile(output.toByteArray(), fileName(snapshot), "application/zip");
        } catch (IllegalArgumentException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("生成名牌失败: " + e.getMessage(), e);
        }
    }

    public BadgeExportSnapshot prepareSnapshot(BadgeExportRequest request, User currentUser) {
        if (request == null || request.getEventId() == null) {
            throw new IllegalArgumentException("赛事ID不能为空");
        }
        requireEnabledUser(currentUser);

        Event event = eventService.findById(request.getEventId());
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        Long unitScope = resolveUnitScope(event, currentUser);
        List<Long> signupIds = normalizeSignupIds(request.getSignupIds());
        Set<String> roles = normalizeRoles(request.getRoles());
        List<BadgePerson> people = buildPeople(event, unitScope, signupIds, roles);
        if (people.isEmpty()) {
            throw new IllegalArgumentException("该赛事暂无可导出的名牌");
        }
        Map<String, BadgeTemplateRef> templates = resolveRequiredTemplates(event.getId(), people);
        return new BadgeExportSnapshot(event, people, templates, contentHash(event, people, templates));
    }

    public List<BadgeTemplateStatusVO> templateStatuses(Long eventId, User currentUser) {
        Event event = badgeTemplateService.requireManageableEvent(eventId, currentUser);
        List<BadgePerson> people = buildPeople(
                event,
                resolveUnitScope(event, currentUser),
                List.of(),
                DEFAULT_ROLES
        );
        Map<String, Long> counts = people.stream().collect(Collectors.groupingBy(
                BadgePerson::role,
                Collectors.counting()
        ));
        Map<String, BadgeTemplateVersion> versions = badgeTemplateService.findCurrentMap(eventId);
        List<BadgeTemplateStatusVO> result = new ArrayList<>();
        for (String role : BadgeLayoutSpec.ROLE_ORDER) {
            BadgeTemplateVersion version = versions.get(role);
            BadgeTemplateStatusVO status = new BadgeTemplateStatusVO();
            status.setRole(role);
            status.setRoleLabel(BadgeLayoutSpec.roleLabel(role));
            status.setParticipantCount(Math.toIntExact(counts.getOrDefault(role, 0L)));
            status.setConfigured(version != null);
            if (version != null) {
                status.setVersionId(version.getId());
                status.setVersion(version.getVersion());
                status.setFileName(version.getOriginalFileName());
                status.setFileSize(version.getFileSize());
                status.setSourceWidth(version.getSourceWidth());
                status.setSourceHeight(version.getSourceHeight());
                status.setUploaderName(version.getUploaderName());
                status.setUploadedAt(version.getUploadedAt());
            }
            result.add(status);
        }
        return result;
    }

    public List<BadgePreviewCandidateVO> previewCandidates(Long eventId,
                                                           String role,
                                                           String keyword,
                                                           int page,
                                                           int pageSize,
                                                           User currentUser) {
        Event event = badgeTemplateService.requireManageableEvent(eventId, currentUser);
        String normalizedRole = BadgeLayoutSpec.requireRole(role);
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        int safePage = Math.max(1, page);
        int safePageSize = Math.max(1, Math.min(pageSize, 50));
        int offset = (safePage - 1) * safePageSize;
        return buildPeople(event, null, List.of(), Set.of(normalizedRole)).stream()
                .filter(person -> normalizedKeyword.isEmpty()
                        || firstNonBlank(person.name(), "").toLowerCase(Locale.ROOT).contains(normalizedKeyword)
                        || firstNonBlank(person.unitName(), "").toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                .skip(offset)
                .limit(safePageSize)
                .map(person -> new BadgePreviewCandidateVO(
                        person.personKey(),
                        person.name(),
                        person.unitName(),
                        joinNonBlank(person.name(), person.unitName())
                ))
                .toList();
    }

    public byte[] previewBadge(Long eventId, String role, String personKey, User currentUser) {
        Event event = badgeTemplateService.requireManageableEvent(eventId, currentUser);
        String normalizedRole = BadgeLayoutSpec.requireRole(role);
        BadgeTemplateVersion version = badgeTemplateService.requireCurrent(eventId, normalizedRole);
        List<BadgePerson> people = buildPeople(event, null, List.of(), Set.of(normalizedRole));
        BadgePerson person = people.stream()
                .filter(item -> personKey != null && personKey.equals(item.personKey()))
                .findFirst()
                .orElseGet(() -> people.isEmpty() ? demoPerson(event, normalizedRole) : people.get(0));

        BadgeTemplateRef ref = new BadgeTemplateRef(
                version.getId(),
                normalizedRole,
                version.getObjectKey(),
                version.getContentSha256()
        );
        BufferedImage background = badgeTemplateService.read(ref);
        BufferedImage template = null;
        BufferedImage photo = null;
        BufferedImage image = null;
        Path photoDirectory = null;
        try {
            template = renderTemplate(background);
            photoDirectory = Files.createTempDirectory("badge-preview-photo-");
            Map<String, CompletableFuture<Path>> downloads = startPhotoDownloads(
                    List.of(person),
                    photoDirectory,
                    ignored -> { }
            );
            photo = readDownloadedPhoto(person.photoUrl(), downloads, new AtomicInteger());
            image = renderBadge(event, person, template, photo);
            ByteArrayOutputStream output = new ByteArrayOutputStream(512 * 1024);
            if (!ImageIO.write(image, "png", output)) {
                throw new IllegalStateException("当前环境不支持PNG编码");
            }
            return output.toByteArray();
        } catch (Exception e) {
            if (e instanceof IllegalArgumentException illegalArgumentException) {
                throw illegalArgumentException;
            }
            throw new IllegalStateException("生成名牌预览失败：" + e.getMessage(), e);
        } finally {
            background.flush();
            if (template != null) template.flush();
            if (photo != null) photo.flush();
            if (image != null) image.flush();
            deleteDirectory(photoDirectory);
        }
    }

    private BadgePerson demoPerson(Event event, String role) {
        String roleLabel = BadgeLayoutSpec.roleLabel(role);
        String groupText = "athlete".equals(role) ? "男子甲组、个人竞技78KG级" : roleLabel;
        return new BadgePerson(
                role,
                "欧阳示例选手",
                "浙江省青少年跆拳道示范代表队",
                "浙江省青少年跆拳道示范代表队一队",
                groupText,
                null,
                null,
                "preview-" + role,
                buildVerifyUrl(event, null, "preview", null)
        );
    }

    public ArchiveResult writeArchive(BadgeExportSnapshot snapshot,
                                      OutputStream output,
                                      IntConsumer progressConsumer) throws Exception {
        Objects.requireNonNull(snapshot, "名牌快照不能为空");
        Objects.requireNonNull(output, "输出流不能为空");
        List<BadgePerson> people = snapshot.getPeople() == null ? List.of() : snapshot.getPeople();
        if (people.isEmpty()) {
            throw new IllegalArgumentException("名牌快照为空");
        }
        Map<String, String> unitFolders = buildUnitFolders(people);
        List<BadgePerson> orderedPeople = new ArrayList<>(people);
        orderedPeople.sort(Comparator
                .comparing((BadgePerson person) -> unitFolders.get(unitGroupingName(person)))
                .thenComparingInt(person -> BadgeLayoutSpec.ROLE_ORDER.indexOf(person.role()))
                .thenComparing(person -> firstNonBlank(person.name(), ""), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(person -> firstNonBlank(person.personKey(), ""), String.CASE_INSENSITIVE_ORDER));

        Path photoDirectory = Files.createTempDirectory("badge-photos-");
        AtomicInteger skippedPhotos = new AtomicInteger();
        try {
            Map<String, CompletableFuture<Path>> photos = startPhotoDownloads(orderedPeople, photoDirectory, progressConsumer);
            Map<String, BufferedImage> templates = buildRoleTemplates(snapshot);
            Map<String, Integer> usedNames = new HashMap<>();
            Set<String> writtenFolders = new LinkedHashSet<>();
            try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                zip.setLevel(Deflater.NO_COMPRESSION);
                int parallelism = Math.max(1, Math.min(renderThreads, 4));
                int batchSize = Math.max(parallelism, parallelism * 2);
                for (int batchStart = 0; batchStart < orderedPeople.size(); batchStart += batchSize) {
                    int batchEnd = Math.min(batchStart + batchSize, orderedPeople.size());
                    List<CompletableFuture<RenderedBadge>> renderedBatch = new ArrayList<>(batchEnd - batchStart);
                    for (int index = batchStart; index < batchEnd; index++) {
                        BadgePerson person = orderedPeople.get(index);
                        renderedBatch.add(CompletableFuture.supplyAsync(
                                () -> renderBadgePng(
                                        snapshot.getEvent(),
                                        person,
                                        templates.get(person.role()),
                                        photos,
                                        skippedPhotos
                                ),
                                getRenderExecutor()
                        ));
                    }

                    for (int offset = 0; offset < renderedBatch.size(); offset++) {
                        int index = batchStart + offset;
                        BadgePerson person = orderedPeople.get(index);
                        RenderedBadge rendered;
                        try {
                            rendered = renderedBatch.get(offset).join();
                        } catch (CompletionException e) {
                            Throwable cause = e.getCause() == null ? e : e.getCause();
                            if (cause instanceof Exception exception) {
                                throw exception;
                            }
                            throw e;
                        }
                        String folder = unitFolders.get(unitGroupingName(person));
                        if (writtenFolders.add(folder)) {
                            zip.putNextEntry(new ZipEntry(folder + "/"));
                            zip.closeEntry();
                        }
                        zip.putNextEntry(new ZipEntry(uniqueEntryName(person, folder, usedNames)));
                        zip.write(rendered.png());
                        zip.closeEntry();
                        int percent = 35 + (int) Math.round((index + 1) * 55.0 / orderedPeople.size());
                        progressConsumer.accept(Math.min(percent, 90));
                    }
                }
            } finally {
                templates.values().forEach(BufferedImage::flush);
            }
            return new ArchiveResult(people.size(), skippedPhotos.get());
        } finally {
            deleteDirectory(photoDirectory);
        }
    }

    public String fileName(BadgeExportSnapshot snapshot) {
        return safeFileName(snapshot.getEvent().getName()) + "_名牌.zip";
    }

    @PreDestroy
    void shutdownPhotoExecutor() {
        photoExecutor.shutdownNow();
        ExecutorService currentRenderExecutor = renderExecutor;
        if (currentRenderExecutor != null) {
            currentRenderExecutor.shutdownNow();
        }
    }

    @Override
    public BadgeVerifyVO verify(String token) {
        BadgeVerifyVO invalid = new BadgeVerifyVO();
        invalid.setValid(false);
        invalid.setStatus("无效");
        invalid.setState("invalid");

        try {
            String[] parts = token == null ? new String[0] : token.split("\\.");
            if (parts.length != 2 || !constantTimeEquals(sign(parts[0]), parts[1])) {
                return invalid;
            }
            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[0]);
            Map<String, Object> payload = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            if (!Objects.equals(2L, longValue(payload.get("v")))) {
                return invalid;
            }
            Long eventId = longValue(payload.get("eventId"));
            Long signupId = longValue(payload.get("signupId"));
            Long personId = longValue(payload.get("personId"));
            String personType = stringValue(payload.get("personType"));
            if (eventId == null || signupId == null || personId == null
                    || (!"athlete".equals(personType) && !"coach".equals(personType))) {
                return invalid;
            }
            Event event = eventService.findById(eventId);
            if (event == null) {
                return invalid;
            }

            BadgeVerifyVO vo = new BadgeVerifyVO();
            vo.setEventName(event.getName());
            if ("athlete".equals(personType)) {
                List<BadgeAthleteRow> rows = badgeExportDataMapper
                        .findAthletes(eventId, null, List.of(signupId))
                        .stream()
                        .filter(row -> Objects.equals(personId, row.getPersonId()))
                        .toList();
                if (rows.isEmpty()) {
                    return invalid;
                }
                BadgeAthleteRow row = rows.get(0);
                vo.setUnitName(row.getUnitName());
                vo.setDelegationName(Boolean.TRUE.equals(row.getDelegationEnabled())
                        ? DelegationNames.fullName(row.getUnitName(), row.getDelegationNo())
                        : "");
                vo.setName(row.getName());
                vo.setRole(ROLE_STYLES.get("athlete").label());
                vo.setProjects(rows.stream()
                        .map(value -> compactGroupText(firstNonBlank(value.getItem(), value.getGroupName())))
                        .filter(value -> !value.isBlank())
                        .distinct()
                        .toList());
            } else {
                BadgeCoachRow row = badgeExportDataMapper
                        .findCoaches(eventId, null, List.of(signupId))
                        .stream()
                        .filter(value -> Objects.equals(personId, value.getPersonId()))
                        .findFirst()
                        .orElse(null);
                if (row == null) {
                    return invalid;
                }
                String role = normalizeCoachRole(row.getCoachRole());
                vo.setUnitName(row.getUnitName());
                vo.setDelegationName("");
                vo.setName(row.getName());
                vo.setRole(ROLE_STYLES.getOrDefault(role, ROLE_STYLES.get("coach")).label());
                vo.setProjects(List.of());
            }

            boolean expired = event.getGameEnd() != null && event.getGameEnd().isBefore(LocalDateTime.now());
            vo.setValid(!expired);
            vo.setState(expired ? "expired" : "valid");
            vo.setStatus(expired ? "赛事已结束（历史名牌）" : "有效");
            return vo;
        } catch (Exception e) {
            return invalid;
        }
    }

    private void requireEnabledUser(User user) {
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
    }

    private Long resolveUnitScope(Event event, User user) {
        if ("admin".equals(user.getRole())) {
            return null;
        }
        if ("organizer".equals(user.getRole())) {
            if (Objects.equals(event.getOrganizerId(), user.getId()) || Objects.equals(event.getCreatorId(), user.getId())) {
                return null;
            }
            throw new SecurityException("无权导出该赛事名牌");
        }
        if (isUnitAdmin(user)) {
            return user.getUnitId();
        }
        throw new SecurityException("无权导出赛事名牌");
    }

    private boolean isUnitAdmin(User user) {
        return user != null
                && "user".equals(user.getRole())
                && user.getUnitId() != null
                && (user.getUserType() == null || "unit_admin".equals(user.getUserType()));
    }

    private List<Long> normalizeSignupIds(List<Long> signupIds) {
        if (signupIds == null) {
            return List.of();
        }
        return signupIds.stream().filter(Objects::nonNull).distinct().sorted().toList();
    }

    private List<BadgePerson> buildPeople(Event event, Long unitScope, List<Long> signupIds, Set<String> roles) {
        List<BadgePerson> people = new ArrayList<>();
        if (roles.contains("athlete")) {
            people.addAll(buildAthletes(event, badgeExportDataMapper.findAthletes(event.getId(), unitScope, signupIds)));
        }
        if (roles.contains("coach") || roles.contains("leader") || roles.contains("staff")) {
            List<BadgeCoachRow> coachRows = badgeExportDataMapper.findCoaches(event.getId(), unitScope, signupIds);
            people.addAll(buildCoaches(event, coachRows, roles));
        }
        people.sort(Comparator.comparing(BadgePerson::unitName, Comparator.nullsLast(String::compareTo))
                .thenComparing(BadgePerson::role)
                .thenComparing(BadgePerson::name, Comparator.nullsLast(String::compareTo)));
        return people;
    }

    private List<BadgePerson> buildAthletes(Event event, List<BadgeAthleteRow> rows) {
        Map<Long, PersonAccumulator> people = new LinkedHashMap<>();
        for (BadgeAthleteRow row : safeList(rows)) {
            if (row.getPersonId() == null) {
                continue;
            }
            PersonAccumulator person = people.computeIfAbsent(row.getPersonId(), ignored -> new PersonAccumulator(
                    row.getSignupId(),
                    row.getUnitName(),
                    Boolean.TRUE.equals(row.getDelegationEnabled())
                            ? DelegationNames.fullName(row.getUnitName(), row.getDelegationNo())
                            : "",
                    firstNonBlank(row.getName(), "未知"),
                    row.getPhotoUrl()));
            String groupText = compactGroupText(firstNonBlank(row.getItem(), row.getGroupName()));
            if (!groupText.isBlank()) {
                person.groups.add(groupText);
            }
        }
        return people.entrySet().stream().map(entry -> {
            PersonAccumulator person = entry.getValue();
            String groups = String.join("、", person.groups);
            return new BadgePerson(
                    "athlete",
                    person.name,
                    person.unitName,
                    person.delegationName,
                    groups,
                    person.photoUrl,
                    person.signupId,
                    personKey("athlete", entry.getKey(), null, person.name),
                    buildVerifyUrl(event, person.signupId, "athlete", entry.getKey())
            );
        }).toList();
    }

    private List<BadgePerson> buildCoaches(Event event, List<BadgeCoachRow> rows, Set<String> roles) {
        Map<String, BadgePerson> people = new LinkedHashMap<>();
        for (BadgeCoachRow row : safeList(rows)) {
            String role = normalizeCoachRole(row.getCoachRole());
            if (!roles.contains(role) || row.getPersonId() == null) {
                continue;
            }
            String name = firstNonBlank(row.getName(), "未知");
            String key = role + ":" + row.getPersonId();
            people.putIfAbsent(key, new BadgePerson(
                    role,
                    name,
                    row.getUnitName(),
                    "",
                    ROLE_STYLES.get(role).label(),
                    row.getPhotoUrl(),
                    row.getSignupId(),
                    personKey(role, row.getPersonId(), null, name),
                    buildVerifyUrl(event, row.getSignupId(), "coach", row.getPersonId())
            ));
        }
        return new ArrayList<>(people.values());
    }

    private String normalizeCoachRole(String role) {
        if ("领队".equals(role)) return "leader";
        if ("工作人员".equals(role)) return "staff";
        return "coach";
    }

    private Map<String, BufferedImage> buildRoleTemplates(BadgeExportSnapshot snapshot) {
        Map<String, BadgeTemplateRef> refs = snapshot.getTemplates() == null ? Map.of() : snapshot.getTemplates();
        return snapshot.getPeople().stream().map(BadgePerson::role).distinct().collect(Collectors.toMap(
                role -> role,
                role -> {
                    BadgeTemplateRef ref = refs.get(role);
                    if (ref == null) {
                        throw new IllegalArgumentException("名牌快照缺少" + BadgeLayoutSpec.roleLabel(role) + "模板");
                    }
                    BufferedImage background = badgeTemplateService.read(ref);
                    try {
                        return renderTemplate(background);
                    } finally {
                        background.flush();
                    }
                }
        ));
    }

    private BufferedImage renderTemplate(BufferedImage background) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            configureGraphics(g);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, WIDTH, HEIGHT);
            g.drawImage(background, 0, 0, WIDTH, HEIGHT, null);
            roundRect(
                    g,
                    BadgeLayoutSpec.QR_PANEL_X,
                    BadgeLayoutSpec.QR_PANEL_Y,
                    BadgeLayoutSpec.QR_PANEL_SIZE,
                    BadgeLayoutSpec.QR_PANEL_SIZE,
                    18,
                    new Color(245, 248, 252),
                    null
            );
        } finally {
            g.dispose();
        }
        return image;
    }

    private BufferedImage renderBadge(Event event,
                                      BadgePerson person,
                                      BufferedImage template,
                                      BufferedImage photo) throws Exception {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            configureGraphics(g);
            g.drawImage(template, 0, 0, null);
            paintBody(g, person, template, photo);
            paintQr(g, person);
        } finally {
            g.dispose();
        }
        return image;
    }

    private RenderedBadge renderBadgePng(
            Event event,
            BadgePerson person,
            BufferedImage template,
            Map<String, CompletableFuture<Path>> photos,
            AtomicInteger skippedPhotos
    ) {
        BufferedImage photo = readDownloadedPhoto(person.photoUrl(), photos, skippedPhotos);
        BufferedImage image = null;
        try {
            image = renderBadge(event, person, template, photo);
            ByteArrayOutputStream png = new ByteArrayOutputStream(256 * 1024);
            if (!ImageIO.write(image, "png", png)) {
                throw new IOException("当前环境不支持PNG编码");
            }
            return new RenderedBadge(png.toByteArray());
        } catch (Exception e) {
            throw new CompletionException(e);
        } finally {
            if (image != null) {
                image.flush();
            }
            if (photo != null) {
                photo.flush();
            }
        }
    }

    private ExecutorService getRenderExecutor() {
        ExecutorService current = renderExecutor;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (renderExecutor == null) {
                int poolSize = Math.max(1, Math.min(renderThreads, 4));
                renderExecutor = Executors.newFixedThreadPool(poolSize, runnable -> {
                    Thread thread = new Thread(runnable, "badge-renderer");
                    thread.setDaemon(true);
                    return thread;
                });
            }
            return renderExecutor;
        }
    }

    private void configureGraphics(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    private void paintBackground(Graphics2D g, RoleStyle style) {
        g.setColor(style.primary());
        g.fillRect(0, 0, WIDTH, HEIGHT);
        g.setColor(style.accent());
        g.fillPolygon(new int[]{0, 420, 0}, new int[]{0, 0, 300}, 3);
        g.setColor(new Color(95, 204, 159, 145));
        g.fillPolygon(new int[]{0, 1063, 1063, 0}, new int[]{145, 0, 58, 240}, 4);
        g.setColor(new Color(243, 183, 64, 160));
        g.fillPolygon(new int[]{775, 1063, 1063}, new int[]{1265, 1070, 1210}, 3);
        g.setColor(new Color(226, 57, 73, 170));
        g.fillPolygon(new int[]{865, 1063, 1063}, new int[]{1390, 1240, 1375}, 3);
    }

    private void paintHeader(Graphics2D g, Event event, RoleStyle style) {
        g.setColor(new Color(255, 255, 255, 218));
        g.setStroke(new BasicStroke(4));
        g.drawOval(212, 88, 96, 96);
        g.setFont(font(Font.BOLD, 64));
        g.drawString("F", 237, 159);
        g.setFont(font(Font.BOLD, 44));
        g.drawString("中国学生体育联合会", 335, 122);
        g.setFont(font(Font.BOLD, 72));
        g.drawString("FOCUSS", 335, 194);

        roundRect(g, 46, 304, 970, 148, 28, new Color(242, 248, 255), null);
        g.setColor(new Color(31, 41, 55));
        drawCenteredFittedWrapped(g, event.getName(), 100, 320, 862, 116, 2, 48, 32);
    }

    private void paintBody(Graphics2D g, BadgePerson person, BufferedImage template, BufferedImage photo) {
        Color photoContrast = contrastTextColor(
                template,
                BadgeLayoutSpec.PHOTO_X,
                BadgeLayoutSpec.PHOTO_Y,
                BadgeLayoutSpec.PHOTO_WIDTH,
                BadgeLayoutSpec.PHOTO_HEIGHT
        );
        if (photo != null) {
            drawCroppedImage(
                    g,
                    photo,
                    BadgeLayoutSpec.PHOTO_X,
                    BadgeLayoutSpec.PHOTO_Y,
                    BadgeLayoutSpec.PHOTO_WIDTH,
                    BadgeLayoutSpec.PHOTO_HEIGHT
            );
            g.setStroke(new BasicStroke(2));
            g.setColor(withAlpha(photoContrast, 100));
            g.drawRoundRect(
                    BadgeLayoutSpec.PHOTO_X,
                    BadgeLayoutSpec.PHOTO_Y,
                    BadgeLayoutSpec.PHOTO_WIDTH,
                    BadgeLayoutSpec.PHOTO_HEIGHT,
                    10,
                    10
            );
        } else {
            roundRect(
                    g,
                    BadgeLayoutSpec.PHOTO_X,
                    BadgeLayoutSpec.PHOTO_Y,
                    BadgeLayoutSpec.PHOTO_WIDTH,
                    BadgeLayoutSpec.PHOTO_HEIGHT,
                    10,
                    withAlpha(photoContrast, 34),
                    null
            );
            g.setColor(photoContrast);
            g.setFont(font(Font.BOLD, 42));
            drawCentered(g, "暂无照片", BadgeLayoutSpec.PHOTO_X, 785, BadgeLayoutSpec.PHOTO_WIDTH);
        }

        int labelX = 440;
        int textX = 580;
        int textWidth = 390;
        drawField(g, "姓名", person.name(), labelX, textX, 615, textWidth,
                contrastTextColor(template, labelX, 555, 530, 105));
        drawField(g, "单位", firstNonBlank(person.unitName(), "未知单位"), labelX, textX, 760, textWidth,
                contrastTextColor(template, labelX, 690, 530, 115));
        if ("athlete".equals(person.role())) {
            if (person.delegationName() != null && !person.delegationName().isBlank()) {
                drawField(g, "队伍", person.delegationName(), labelX, textX, 865, textWidth,
                        contrastTextColor(template, labelX, 810, 530, 95));
                drawField(g, "组别", firstNonBlank(person.groupText(), "未知"), labelX, textX, 960, 230,
                        contrastTextColor(template, labelX, 905, 370, 90));
            } else {
                drawField(g, "组别", firstNonBlank(person.groupText(), "未知"), labelX, textX, 890, 230,
                        contrastTextColor(template, labelX, 830, 370, 100));
            }
        }

        g.setColor(contrastTextColor(
                template,
                BadgeLayoutSpec.ROLE_X,
                1015,
                BadgeLayoutSpec.ROLE_WIDTH,
                80
        ));
        g.setFont(font(Font.BOLD, "staff".equals(person.role()) ? 54 : 68));
        drawCentered(
                g,
                ROLE_STYLES.get(person.role()).label(),
                BadgeLayoutSpec.ROLE_X,
                BadgeLayoutSpec.ROLE_BASELINE_Y,
                BadgeLayoutSpec.ROLE_WIDTH
        );
    }

    private void paintFooterBase(Graphics2D g, Event event) {
        g.setColor(new Color(255, 255, 255, 222));
        g.setFont(font(Font.BOLD, 30));
        drawFooterLine(g, "赛事地点", firstNonBlank(event.getLocation(), "-"), 1210);
        drawFooterLine(g, "赛事时间", formatEventTime(event), 1292);
        drawFooterLine(g, "主办单位", firstNonBlank(event.getHost(), "-"), 1374);
        roundRect(g, 775, 1198, 210, 210, 18, new Color(245, 248, 252), null);
    }

    private void paintQr(Graphics2D g, BadgePerson person) throws Exception {
        BufferedImage qr = renderQr(person.verifyUrl());
        g.drawImage(qr, BadgeLayoutSpec.QR_X, BadgeLayoutSpec.QR_Y, QR_SIZE, QR_SIZE, null);
    }

    private void drawField(Graphics2D g,
                           String label,
                           String value,
                           int labelX,
                           int textX,
                           int y,
                           int width,
                           Color textColor) {
        g.setFont(font(Font.BOLD, 34));
        g.setColor(textColor);
        g.drawString(label + "：", labelX, y);
        Font valueFont = fittedFont(g, value, width, 2, Font.PLAIN, 32, 26);
        g.setFont(valueFont);
        int lineHeight = valueFont.getSize() + 7;
        drawWrapped(g, value, textX, y - lineHeight, width, lineHeight, 2);
    }

    private Color contrastTextColor(BufferedImage image, int x, int y, int width, int height) {
        int startX = Math.max(0, x);
        int startY = Math.max(0, y);
        int endX = Math.min(image.getWidth(), x + width);
        int endY = Math.min(image.getHeight(), y + height);
        int step = Math.max(4, Math.min(Math.max(1, width), Math.max(1, height)) / 12);
        double luminance = 0;
        int samples = 0;
        for (int sampleY = startY; sampleY < endY; sampleY += step) {
            for (int sampleX = startX; sampleX < endX; sampleX += step) {
                luminance += relativeLuminance(new Color(image.getRGB(sampleX, sampleY)));
                samples++;
            }
        }
        return samples == 0 || luminance / samples >= 0.48 ? DARK_TEXT : LIGHT_TEXT;
    }

    private double relativeLuminance(Color color) {
        double red = linearColor(color.getRed() / 255.0);
        double green = linearColor(color.getGreen() / 255.0);
        double blue = linearColor(color.getBlue() / 255.0);
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
    }

    private double linearColor(double channel) {
        return channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4);
    }

    private Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
    }

    private void drawFooterLine(Graphics2D g, String label, String value, int y) {
        g.setFont(font(Font.BOLD, 28));
        g.drawString(label + "：", 58, y);
        g.setFont(fittedFont(g, value, 500, 1, Font.PLAIN, 30, 24));
        drawWrapped(g, value, 220, y - 36, 500, 38, 1);
    }

    private BufferedImage renderQr(String value) throws Exception {
        Map<EncodeHintType, Object> hints = Map.of(EncodeHintType.CHARACTER_SET, "UTF-8", EncodeHintType.MARGIN, 1);
        BitMatrix matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, hints);
        return MatrixToImageWriter.toBufferedImage(matrix, new MatrixToImageConfig(0xFF111827, 0xFFFFFFFF));
    }

    private String compactGroupText(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value
                .replaceAll("\\s+", "")
                .replace("公斤", "KG")
                .replace("kg", "KG")
                .replace("Kg", "KG");
    }

    private Map<String, CompletableFuture<Path>> startPhotoDownloads(List<BadgePerson> people,
                                                                     Path photoDirectory,
                                                                     IntConsumer progressConsumer) {
        List<String> urls = people.stream()
                .map(BadgePerson::photoUrl)
                .filter(url -> url != null && !url.isBlank())
                .distinct()
                .toList();
        if (urls.isEmpty()) {
            progressConsumer.accept(35);
            return Map.of();
        }

        AtomicInteger completed = new AtomicInteger();
        Map<String, CompletableFuture<Path>> downloads = new LinkedHashMap<>();
        for (String url : urls) {
            CompletableFuture<Path> future = CompletableFuture
                    .supplyAsync(() -> downloadThumbnail(url, photoDirectory), photoExecutor)
                    .exceptionally(error -> null)
                    .whenComplete((ignored, error) -> {
                        int done = completed.incrementAndGet();
                        progressConsumer.accept(5 + (int) Math.round(done * 30.0 / urls.size()));
                    });
            downloads.put(url, future);
        }
        return downloads;
    }

    private Path downloadThumbnail(String urlText, Path photoDirectory) {
        try {
            URI source = URI.create(urlText);
            if (!isAllowedPhotoHost(source)) {
                return null;
            }
            String separator = urlText.contains("?") ? "&" : "?";
            URI thumbnail = URI.create(urlText + separator
                    + "x-oss-process=image/resize,m_fill,w_315,h_410/quality,q_85/format,jpg");
            HttpRequest request = HttpRequest.newBuilder(thumbnail)
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "sports-registration-system")
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body().length == 0 || response.body().length > 5 * 1024 * 1024) {
                return null;
            }
            Path file = Files.createTempFile(photoDirectory, "photo-", ".jpg");
            Files.write(file, response.body());
            return file;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isAllowedPhotoHost(URI source) {
        if (source == null || source.getHost() == null || ossPublicBaseUrl == null || ossPublicBaseUrl.isBlank()) {
            return false;
        }
        try {
            String base = ossPublicBaseUrl.startsWith("http") ? ossPublicBaseUrl : "https://" + ossPublicBaseUrl;
            return source.getHost().equalsIgnoreCase(URI.create(base).getHost());
        } catch (Exception e) {
            return false;
        }
    }

    private BufferedImage readDownloadedPhoto(String photoUrl,
                                              Map<String, CompletableFuture<Path>> downloads,
                                              AtomicInteger skippedPhotos) {
        if (photoUrl == null || photoUrl.isBlank()) {
            return null;
        }
        CompletableFuture<Path> future = downloads.get(photoUrl);
        try {
            Path file = future == null ? null : future.join();
            BufferedImage photo = file == null ? null : ImageIO.read(file.toFile());
            if (photo == null) {
                skippedPhotos.incrementAndGet();
            }
            return photo;
        } catch (Exception e) {
            skippedPhotos.incrementAndGet();
            return null;
        }
    }

    private void deleteDirectory(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private void drawCroppedImage(Graphics2D g, BufferedImage source, int x, int y, int w, int h) {
        Shape oldClip = g.getClip();
        RoundRectangle2D clip = new RoundRectangle2D.Float(x, y, w, h, 10, 10);
        g.setClip(clip);
        double scale = Math.max((double) w / source.getWidth(), (double) h / source.getHeight());
        int drawW = (int) Math.ceil(source.getWidth() * scale);
        int drawH = (int) Math.ceil(source.getHeight() * scale);
        int drawX = x + (w - drawW) / 2;
        int drawY = y + (h - drawH) / 2;
        g.drawImage(source, drawX, drawY, drawW, drawH, null);
        g.setClip(oldClip);
    }

    private void roundRect(Graphics2D g, int x, int y, int w, int h, int radius, Color fill, Color stroke) {
        RoundRectangle2D rect = new RoundRectangle2D.Float(x, y, w, h, radius, radius);
        if (fill != null) {
            g.setColor(fill);
            g.fill(rect);
        }
        if (stroke != null) {
            g.setColor(stroke);
            g.draw(rect);
        }
    }

    private void drawCentered(Graphics2D g, String text, int x, int baselineY, int width) {
        FontMetrics metrics = g.getFontMetrics();
        String safe = firstNonBlank(text, "");
        g.drawString(safe, x + Math.max(0, (width - metrics.stringWidth(safe)) / 2), baselineY);
    }

    private void drawCenteredFittedWrapped(Graphics2D g,
                                           String text,
                                           int x,
                                           int y,
                                           int width,
                                           int height,
                                           int maxLines,
                                           int preferredSize,
                                           int minimumSize) {
        Font drawFont = fittedFont(g, text, width, maxLines, Font.PLAIN, preferredSize, minimumSize);
        g.setFont(drawFont);
        List<String> lines = wrapText(g, firstNonBlank(text, ""), width, maxLines);
        int lineHeight = drawFont.getSize() + 7;
        int totalHeight = lines.size() * lineHeight;
        int startY = y + Math.max(0, (height - totalHeight) / 2) + g.getFontMetrics().getAscent();
        for (int i = 0; i < lines.size(); i++) {
            drawCentered(g, lines.get(i), x, startY + i * lineHeight, width);
        }
    }

    private int drawWrapped(Graphics2D g, String text, int x, int y, int width, int lineHeight, int maxLines) {
        List<String> lines = wrapText(g, firstNonBlank(text, ""), width, maxLines);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(lines.get(i), x, y + lineHeight + i * lineHeight);
        }
        return lines.size();
    }

    private Font fittedFont(Graphics2D g,
                            String text,
                            int width,
                            int maxLines,
                            int style,
                            int preferredSize,
                            int minimumSize) {
        String safe = firstNonBlank(text, "");
        for (int size = preferredSize; size > minimumSize; size -= 2) {
            Font candidate = font(style, size);
            g.setFont(candidate);
            if (wrapText(g, safe, width, Integer.MAX_VALUE).size() <= maxLines) {
                return candidate;
            }
        }
        return font(style, minimumSize);
    }

    private List<String> wrapText(Graphics2D g, String text, int width, int maxLines) {
        FontMetrics metrics = g.getFontMetrics();
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int consumedCodePoints = 0;
        int totalCodePoints = text.codePointCount(0, text.length());
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            String glyph = new String(Character.toChars(codePoint));
            String next = current + glyph;
            if (metrics.stringWidth(next) > width && current.length() > 0) {
                if (isClosingPunctuation(codePoint)) {
                    current.append(glyph);
                    consumedCodePoints++;
                    offset += Character.charCount(codePoint);
                    continue;
                }
                String carriedText = "";
                int carriedStart = shortUnclosedOpeningStart(current);
                if (carriedStart > 0) {
                    carriedText = current.substring(carriedStart);
                    current.delete(carriedStart, current.length());
                } else if (isAsciiWordCodePoint(codePoint)) {
                    int asciiWordStart = trailingAsciiWordStart(current);
                    if (asciiWordStart > 0) {
                        carriedText = current.substring(asciiWordStart);
                        current.delete(asciiWordStart, current.length());
                    }
                }
                lines.add(current.toString());
                current = new StringBuilder(carriedText).append(glyph);
                if (lines.size() == maxLines) {
                    break;
                }
            } else {
                current.append(glyph);
            }
            consumedCodePoints++;
            offset += Character.charCount(codePoint);
        }
        if (lines.size() < maxLines && current.length() > 0) {
            lines.add(current.toString());
        }
        if (lines.size() == maxLines && consumedCodePoints < totalCodePoints) {
            String last = lines.get(maxLines - 1);
            while (!last.isEmpty() && metrics.stringWidth(last + "…") > width) {
                int lastCodePoint = last.codePointBefore(last.length());
                last = last.substring(0, last.length() - Character.charCount(lastCodePoint));
            }
            lines.set(maxLines - 1, last + "…");
        }
        return lines;
    }

    private int trailingAsciiWordStart(StringBuilder text) {
        int index = text.length();
        while (index > 0) {
            int codePoint = text.codePointBefore(index);
            if (!isAsciiWordCodePoint(codePoint)) {
                break;
            }
            index -= Character.charCount(codePoint);
        }
        return index;
    }

    private int shortUnclosedOpeningStart(StringBuilder text) {
        int codePointsAfterOpening = 0;
        for (int index = text.length(); index > 0;) {
            int codePoint = text.codePointBefore(index);
            index -= Character.charCount(codePoint);
            if (isClosingPunctuation(codePoint)) {
                return -1;
            }
            if (isOpeningPunctuation(codePoint)) {
                return codePointsAfterOpening <= 8 ? index : -1;
            }
            codePointsAfterOpening++;
        }
        return -1;
    }

    private boolean isAsciiWordCodePoint(int codePoint) {
        return codePoint < 128 && (Character.isLetterOrDigit(codePoint) || codePoint == '-' || codePoint == '_');
    }

    private boolean isOpeningPunctuation(int codePoint) {
        return "（([【《〈“‘「『".indexOf(codePoint) >= 0;
    }

    private boolean isClosingPunctuation(int codePoint) {
        return "）)]】》〉”’」』、，。；：！？,.!?:;".indexOf(codePoint) >= 0;
    }

    private Font font(int style, int size) {
        return BADGE_FONT.deriveFont(style, (float) size);
    }

    private static Font loadBadgeFont() {
        try (InputStream input = BadgeExportServiceImpl.class.getResourceAsStream(BADGE_FONT_RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("名牌中文字体资源缺失：" + BADGE_FONT_RESOURCE);
            }
            Font loaded = Font.createFont(Font.TRUETYPE_FONT, input);
            int unsupportedIndex = loaded.canDisplayUpTo(FONT_COVERAGE_SAMPLE);
            if (unsupportedIndex >= 0) {
                int unsupportedCodePoint = FONT_COVERAGE_SAMPLE.codePointAt(unsupportedIndex);
                throw new IllegalStateException(
                        "名牌中文字体缺少必要字形：U+" + Integer.toHexString(unsupportedCodePoint).toUpperCase(Locale.ROOT)
                );
            }
            return loaded;
        } catch (FontFormatException | IOException e) {
            throw new IllegalStateException("无法加载名牌中文字体：" + BADGE_FONT_RESOURCE, e);
        }
    }

    private String buildVerifyUrl(Event event,
                                  Long signupId,
                                  String personType,
                                  Long personId) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("v", 2);
            payload.put("eventId", event.getId());
            payload.put("signupId", signupId);
            payload.put("personType", personType);
            payload.put("personId", personId);
            String payloadPart = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(objectMapper.writeValueAsBytes(payload));
            String token = payloadPart + "." + sign(payloadPart);
            String base = frontendBaseUrl.endsWith("/") ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1) : frontendBaseUrl;
            return base + "/badge-verify?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("生成核验二维码失败", e);
        }
    }

    private Map<String, BadgeTemplateRef> resolveRequiredTemplates(Long eventId, List<BadgePerson> people) {
        Map<String, Long> roleCounts = people.stream().collect(Collectors.groupingBy(
                BadgePerson::role,
                LinkedHashMap::new,
                Collectors.counting()
        ));
        Map<String, BadgeTemplateVersion> current = badgeTemplateService.findCurrentMap(eventId);
        List<String> missing = new ArrayList<>();
        Map<String, BadgeTemplateRef> refs = new LinkedHashMap<>();
        for (String role : BadgeLayoutSpec.ROLE_ORDER) {
            long count = roleCounts.getOrDefault(role, 0L);
            if (count == 0) {
                continue;
            }
            BadgeTemplateVersion version = current.get(role);
            if (version == null) {
                missing.add(BadgeLayoutSpec.roleLabel(role) + "（" + count + "人）");
                continue;
            }
            refs.put(role, new BadgeTemplateRef(
                    version.getId(),
                    role,
                    version.getObjectKey(),
                    version.getContentSha256()
            ));
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("请先补齐名牌模板：" + String.join("、", missing));
        }
        return refs;
    }

    private String contentHash(Event event,
                               List<BadgePerson> people,
                               Map<String, BadgeTemplateRef> templates) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest, BADGE_RENDER_VERSION, event.getId(), event.getName(), event.getLocation(), event.getHost(),
                    event.getDate(), event.getGameStart(), event.getGameEnd());
            for (String role : BadgeLayoutSpec.ROLE_ORDER) {
                BadgeTemplateRef template = templates.get(role);
                if (template != null) {
                    updateDigest(digest, role, template.versionId(), template.contentSha256());
                }
            }
            for (BadgePerson person : people) {
                updateDigest(digest, person.role(), person.personKey(), person.name(), person.unitName(),
                        person.delegationName(), person.groupText(), person.photoUrl(), person.verifyUrl());
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("计算名牌内容版本失败", e);
        }
    }

    private void updateDigest(MessageDigest digest, Object... values) {
        for (Object value : values) {
            digest.update(String.valueOf(value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        }
    }

    private String sign(String payloadPart) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(verifySecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payloadPart.getBytes(StandardCharsets.UTF_8)));
    }

    private boolean constantTimeEquals(String expected, String actual) {
        byte[] a = expected.getBytes(StandardCharsets.UTF_8);
        byte[] b = actual.getBytes(StandardCharsets.UTF_8);
        if (a.length != b.length) return false;
        int result = 0;
        for (int i = 0; i < a.length; i++) {
            result |= a[i] ^ b[i];
        }
        return result == 0;
    }

    private Set<String> normalizeRoles(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return DEFAULT_ROLES;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String role : roles) {
            String value = role == null ? "" : role.trim().toLowerCase(Locale.ROOT);
            if ("运动员".equals(role)) value = "athlete";
            if ("教练".equals(role) || "教练员".equals(role)) value = "coach";
            if ("领队".equals(role)) value = "leader";
            if ("工作人员".equals(role)) value = "staff";
            if (ROLE_STYLES.containsKey(value)) {
                normalized.add(value);
            }
        }
        return normalized.isEmpty() ? DEFAULT_ROLES : normalized;
    }

    private Map<String, String> buildUnitFolders(List<BadgePerson> people) {
        List<String> unitNames = people.stream()
                .map(this::unitGroupingName)
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        Map<String, String> folders = new LinkedHashMap<>();
        Set<String> usedFolders = new LinkedHashSet<>();
        for (String unitName : unitNames) {
            String base = safeZipSegment(unitName, "未填写单位", 80);
            String folder = base;
            int suffix = 2;
            while (!usedFolders.add(folder.toLowerCase(Locale.ROOT))) {
                folder = safeZipSegment(base + "_" + suffix++, "未填写单位", 80);
            }
            folders.put(unitName, folder);
        }
        return folders;
    }

    private String unitGroupingName(BadgePerson person) {
        return firstNonBlank(person.unitName(), "未填写单位");
    }

    private String uniqueEntryName(BadgePerson person, String folder, Map<String, Integer> usedNames) {
        String base = safeFileName(joinNonBlank(
                ROLE_STYLES.get(person.role()).label(),
                person.name(),
                person.delegationName()
        ));
        String relativeBase = folder + "/" + base;
        int count = usedNames.getOrDefault(relativeBase, 0) + 1;
        usedNames.put(relativeBase, count);
        return count == 1 ? relativeBase + ".png" : relativeBase + "_" + count + ".png";
    }

    private String formatEventTime(Event event) {
        LocalDateTime start = event.getGameStart();
        LocalDateTime end = event.getGameEnd();
        if (start != null && end != null) {
            return DATE.format(start) + "-" + DATE.format(end);
        }
        if (start != null) {
            return DATE.format(start);
        }
        if (event.getDate() != null) {
            return event.getDate().format(DATE);
        }
        return "-";
    }

    private String personKey(String role, Long primaryId, Long fallbackId, String name) {
        return role + "-" + firstNonBlank(String.valueOf(primaryId), String.valueOf(fallbackId), name);
    }

    private String safeFileName(String value) {
        return safeZipSegment(value, "名牌", 120);
    }

    private String safeZipSegment(String value, String fallback, int maxLength) {
        String text = firstNonBlank(value, fallback)
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_")
                .replaceAll("^[.\\s]+|[.\\s]+$", "")
                .trim();
        if (text.isEmpty() || ".".equals(text) || "..".equals(text)) {
            text = fallback;
        }
        if (text.matches("(?i)^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?$")) {
            text = "_" + text;
        }
        if (text.length() > maxLength) {
            text = text.substring(0, maxLength).replaceAll("[.\\s]+$", "");
        }
        return text.isEmpty() ? fallback : text;
    }

    private String joinNonBlank(String... values) {
        List<String> parts = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                parts.add(value.trim());
            }
        }
        return String.join(" ", parts);
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank() && !"null".equals(value)) {
                return value.trim();
            }
        }
        return "";
    }

    private String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private Long longValue(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private List<String> stringListValue(Object value) {
        if (!(value instanceof List<?> values)) {
            return List.of();
        }
        return values.stream()
                .map(this::stringValue)
                .filter(item -> !item.isBlank())
                .distinct()
                .toList();
    }

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private record RoleStyle(String label, Color primary, Color accent) {
    }

    private record RenderedBadge(byte[] png) {
    }

    private static final class PersonAccumulator {
        private final Long signupId;
        private final String unitName;
        private final String delegationName;
        private final String name;
        private final String photoUrl;
        private final LinkedHashSet<String> groups = new LinkedHashSet<>();

        private PersonAccumulator(Long signupId, String unitName, String delegationName, String name, String photoUrl) {
            this.signupId = signupId;
            this.unitName = unitName;
            this.delegationName = delegationName;
            this.name = name;
            this.photoUrl = photoUrl;
        }
    }

    public record ArchiveResult(int badgeCount, int skippedPhotoCount) {
    }
}
