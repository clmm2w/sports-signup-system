package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeExportSnapshot;
import com.example.signupbackend.entity.BadgeAthleteRow;
import com.example.signupbackend.entity.BadgeCoachRow;
import com.example.signupbackend.entity.BadgePerson;
import com.example.signupbackend.entity.BadgeVerifyVO;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportDataMapper;
import com.example.signupbackend.service.BadgeExportService;
import com.example.signupbackend.service.EventService;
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
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
    private static final int WIDTH = 1063;
    private static final int HEIGHT = 1535;
    private static final int QR_SIZE = 178;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final Set<String> DEFAULT_ROLES = Set.of("athlete", "coach", "leader", "staff");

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

    @Value("${app.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Value("${app.badge.verify-secret:badge-verify-secret}")
    private String verifySecret;

    @Value("${aliyun.oss.public-base-url:}")
    private String ossPublicBaseUrl;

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
        return new BadgeExportSnapshot(event, people, contentHash(event, people));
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

        Path photoDirectory = Files.createTempDirectory("badge-photos-");
        AtomicInteger skippedPhotos = new AtomicInteger();
        try {
            Map<String, CompletableFuture<Path>> photos = startPhotoDownloads(people, photoDirectory, progressConsumer);
            Map<String, BufferedImage> templates = buildRoleTemplates(snapshot.getEvent(), people);
            Map<String, Integer> usedNames = new HashMap<>();
            try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                zip.setLevel(Deflater.NO_COMPRESSION);
                for (int index = 0; index < people.size(); index++) {
                    BadgePerson person = people.get(index);
                    BufferedImage photo = readDownloadedPhoto(person.photoUrl(), photos, skippedPhotos);
                    BufferedImage image = renderBadge(snapshot.getEvent(), person, templates.get(person.role()), photo);
                    zip.putNextEntry(new ZipEntry(uniqueEntryName(person, usedNames)));
                    if (!ImageIO.write(image, "png", zip)) {
                        throw new IOException("当前环境不支持PNG编码");
                    }
                    zip.closeEntry();
                    image.flush();
                    if (photo != null) {
                        photo.flush();
                    }
                    int percent = 35 + (int) Math.round((index + 1) * 55.0 / people.size());
                    progressConsumer.accept(Math.min(percent, 90));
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
    }

    @Override
    public BadgeVerifyVO verify(String token) {
        BadgeVerifyVO invalid = new BadgeVerifyVO();
        invalid.setValid(false);
        invalid.setStatus("无效");

        try {
            String[] parts = token == null ? new String[0] : token.split("\\.");
            if (parts.length != 2 || !constantTimeEquals(sign(parts[0]), parts[1])) {
                return invalid;
            }
            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[0]);
            Map<String, Object> payload = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            BadgeVerifyVO vo = new BadgeVerifyVO();
            vo.setValid(true);
            vo.setEventName(stringValue(payload.get("eventName")));
            vo.setUnitName(stringValue(payload.get("unitName")));
            vo.setName(stringValue(payload.get("name")));
            vo.setRole(stringValue(payload.get("role")));
            vo.setStatus("有效");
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
        List<BadgeCoachRow> coachRows = badgeExportDataMapper.findCoaches(event.getId(), unitScope, signupIds);
        people.addAll(buildCoaches(event, coachRows, roles));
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
                    row.getSignupId(), row.getUnitName(), firstNonBlank(row.getName(), "未知"), row.getPhotoUrl()));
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
                    groups,
                    person.photoUrl,
                    person.signupId,
                    personKey("athlete", entry.getKey(), null, person.name),
                    buildVerifyUrl(event, person.signupId, person.unitName, person.name, ROLE_STYLES.get("athlete").label())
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
                    ROLE_STYLES.get(role).label(),
                    row.getPhotoUrl(),
                    row.getSignupId(),
                    personKey(role, row.getPersonId(), null, name),
                    buildVerifyUrl(event, row.getSignupId(), row.getUnitName(), name, ROLE_STYLES.get(role).label())
            ));
        }
        return new ArrayList<>(people.values());
    }

    private String normalizeCoachRole(String role) {
        if ("领队".equals(role)) return "leader";
        if ("工作人员".equals(role)) return "staff";
        return "coach";
    }

    private Map<String, BufferedImage> buildRoleTemplates(Event event, List<BadgePerson> people) {
        return people.stream().map(BadgePerson::role).distinct().collect(Collectors.toMap(
                role -> role,
                role -> renderTemplate(event, ROLE_STYLES.getOrDefault(role, ROLE_STYLES.get("athlete")))
        ));
    }

    private BufferedImage renderTemplate(Event event, RoleStyle style) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            configureGraphics(g);
            paintBackground(g, style);
            paintHeader(g, event, style);
            roundRect(g, 46, 490, 970, 610, 28, new Color(238, 247, 255), null);
            paintFooterBase(g, event);
        } finally {
            g.dispose();
        }
        return image;
    }

    private BufferedImage renderBadge(Event event,
                                      BadgePerson person,
                                      BufferedImage template,
                                      BufferedImage photo) throws Exception {
        RoleStyle style = ROLE_STYLES.getOrDefault(person.role(), ROLE_STYLES.get("athlete"));
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            configureGraphics(g);
            g.drawImage(template, 0, 0, null);
            paintBody(g, person, style, photo);
            paintQr(g, person);
        } finally {
            g.dispose();
        }
        return image;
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
        drawCenteredWrapped(g, event.getName(), 100, 338, 862, 48, 2, font(Font.PLAIN, 48));
    }

    private void paintBody(Graphics2D g, BadgePerson person, RoleStyle style, BufferedImage photo) {
        if (photo != null) {
            drawCroppedImage(g, photo, 86, 575, 315, 410);
        } else {
            roundRect(g, 86, 575, 315, 410, 10, new Color(207, 220, 233), null);
            g.setColor(new Color(112, 128, 144));
            g.setFont(font(Font.BOLD, 42));
            drawCentered(g, "暂无照片", 86, 785, 315);
        }

        int labelX = 430;
        int textX = 590;
        drawField(g, "姓名", person.name(), labelX, textX, 615, 315);
        drawField(g, "单位", firstNonBlank(person.unitName(), "未知单位"), labelX, textX, 760, 315);
        if ("athlete".equals(person.role())) {
            drawField(g, "组别", firstNonBlank(person.groupText(), "未知"), labelX, textX, 905, 315);
        }

        g.setColor(new Color(17, 24, 39));
        g.setFont(font(Font.BOLD, "staff".equals(person.role()) ? 66 : 78));
        drawCentered(g, ROLE_STYLES.get(person.role()).label(), 410, 1050, 410);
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
        g.drawImage(qr, 791, 1214, QR_SIZE, QR_SIZE, null);
    }

    private void drawField(Graphics2D g, String label, String value, int labelX, int textX, int y, int width) {
        g.setFont(font(Font.BOLD, 34));
        g.setColor(new Color(30, 41, 59));
        g.drawString(label + "：", labelX, y);
        g.setFont(font(Font.PLAIN, 32));
        drawWrapped(g, value, textX, y - 36, width, 38, 2);
        g.setColor(new Color(31, 41, 55));
        g.setStroke(new BasicStroke(4, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[]{8, 6}, 0));
        g.drawLine(textX, y + 14, textX + width, y + 14);
    }

    private void drawFooterLine(Graphics2D g, String label, String value, int y) {
        g.setFont(font(Font.BOLD, 30));
        g.drawString(label + "：", 58, y);
        g.setFont(font(Font.PLAIN, 30));
        drawWrapped(g, value, 205, y - 34, 535, 38, 1);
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

    private void drawCenteredWrapped(Graphics2D g, String text, int x, int y, int width, int lineHeight, int maxLines, Font drawFont) {
        g.setFont(drawFont);
        List<String> lines = wrapText(g, firstNonBlank(text, ""), width, maxLines);
        int totalHeight = lines.size() * lineHeight;
        int startY = y + Math.max(0, (96 - totalHeight) / 2) + lineHeight - 8;
        for (int i = 0; i < lines.size(); i++) {
            drawCentered(g, lines.get(i), x, startY + i * lineHeight, width);
        }
    }

    private void drawWrapped(Graphics2D g, String text, int x, int y, int width, int lineHeight, int maxLines) {
        List<String> lines = wrapText(g, firstNonBlank(text, ""), width, maxLines);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(lines.get(i), x, y + lineHeight + i * lineHeight);
        }
    }

    private List<String> wrapText(Graphics2D g, String text, int width, int maxLines) {
        FontMetrics metrics = g.getFontMetrics();
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            String next = current + String.valueOf(ch);
            if (metrics.stringWidth(next) > width && current.length() > 0) {
                lines.add(current.toString());
                current = new StringBuilder(String.valueOf(ch));
                if (lines.size() == maxLines) {
                    break;
                }
            } else {
                current.append(ch);
            }
        }
        if (lines.size() < maxLines && current.length() > 0) {
            lines.add(current.toString());
        }
        if (lines.size() == maxLines && text.length() > lines.stream().mapToInt(String::length).sum()) {
            String last = lines.get(maxLines - 1);
            while (last.length() > 1 && metrics.stringWidth(last + "...") > width) {
                last = last.substring(0, last.length() - 1);
            }
            lines.set(maxLines - 1, last + "...");
        }
        return lines;
    }

    private Font font(int style, int size) {
        return new Font("PingFang SC", style, size);
    }

    private String buildVerifyUrl(Event event, Long signupId, String unitName, String name, String roleLabel) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("eventId", event.getId());
            payload.put("eventName", event.getName());
            payload.put("signupId", signupId);
            payload.put("unitName", unitName);
            payload.put("name", name);
            payload.put("role", roleLabel);
            String payloadPart = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(objectMapper.writeValueAsBytes(payload));
            String token = payloadPart + "." + sign(payloadPart);
            String base = frontendBaseUrl.endsWith("/") ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1) : frontendBaseUrl;
            return base + "/badge-verify?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("生成核验二维码失败", e);
        }
    }

    private String contentHash(Event event, List<BadgePerson> people) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest, event.getId(), event.getName(), event.getLocation(), event.getHost(),
                    event.getDate(), event.getGameStart(), event.getGameEnd());
            for (BadgePerson person : people) {
                updateDigest(digest, person.role(), person.personKey(), person.name(), person.unitName(),
                        person.groupText(), person.photoUrl(), person.verifyUrl());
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

    private String uniqueEntryName(BadgePerson person, Map<String, Integer> usedNames) {
        String base = safeFileName(joinNonBlank(person.unitName(), ROLE_STYLES.get(person.role()).label(), person.name()));
        int count = usedNames.getOrDefault(base, 0) + 1;
        usedNames.put(base, count);
        return count == 1 ? base + ".png" : base + "_" + count + ".png";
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
        String text = firstNonBlank(value, "名牌").replaceAll("[\\\\/:*?\"<>|\\r\\n]+", "_").trim();
        return text.isEmpty() ? "名牌" : text;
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

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private record RoleStyle(String label, Color primary, Color accent) {
    }

    private static final class PersonAccumulator {
        private final Long signupId;
        private final String unitName;
        private final String name;
        private final String photoUrl;
        private final LinkedHashSet<String> groups = new LinkedHashSet<>();

        private PersonAccumulator(Long signupId, String unitName, String name, String photoUrl) {
            this.signupId = signupId;
            this.unitName = unitName;
            this.name = name;
            this.photoUrl = photoUrl;
        }
    }

    public record ArchiveResult(int badgeCount, int skippedPhotoCount) {
    }
}
