package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeVerifyVO;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.BadgeExportService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageConfig;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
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
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
    private SignupService signupService;

    @Value("${app.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Value("${app.badge.verify-secret:badge-verify-secret}")
    private String verifySecret;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public ExportFile exportBadges(BadgeExportRequest request, User currentUser) {
        if (request == null || request.getEventId() == null) {
            throw new IllegalArgumentException("赛事ID不能为空");
        }
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }

        Event event = eventService.findById(request.getEventId());
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }

        List<SignupFullInfoVO> signups = filterSignups(event, request, currentUser);
        Set<String> roles = normalizeRoles(request.getRoles());
        List<BadgePerson> people = buildPeople(event, signups, roles);
        if (people.isEmpty()) {
            throw new IllegalArgumentException("该赛事暂无可导出的名牌");
        }

        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                Map<String, Integer> usedNames = new HashMap<>();
                for (BadgePerson person : people) {
                    byte[] png = renderBadge(event, person);
                    String entryName = uniqueEntryName(person, usedNames);
                    zip.putNextEntry(new ZipEntry(entryName));
                    zip.write(png);
                    zip.closeEntry();
                }
            }
            return new ExportFile(output.toByteArray(), safeFileName(event.getName()) + "_名牌.zip", "application/zip");
        } catch (Exception e) {
            throw new IllegalStateException("生成名牌失败: " + e.getMessage(), e);
        }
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

    private List<SignupFullInfoVO> filterSignups(Event event, BadgeExportRequest request, User currentUser) {
        Set<Long> requestedSignupIds = request.getSignupIds() == null
                ? Set.of()
                : new LinkedHashSet<>(request.getSignupIds());
        List<SignupFullInfoVO> source = signupService.getFullInfosByEventId(event.getId());
        List<SignupFullInfoVO> result = new ArrayList<>();

        for (SignupFullInfoVO signup : source) {
            if (!"approved".equals(signup.getStatus())) {
                continue;
            }
            if (!requestedSignupIds.isEmpty() && !requestedSignupIds.contains(signup.getId())) {
                continue;
            }
            if (canExportSignup(event, signup, currentUser)) {
                result.add(signup);
            }
        }
        return result;
    }

    private boolean canExportSignup(Event event, SignupFullInfoVO signup, User user) {
        if ("admin".equals(user.getRole())) {
            return true;
        }
        if ("organizer".equals(user.getRole())) {
            return Objects.equals(event.getOrganizerId(), user.getId()) || Objects.equals(event.getCreatorId(), user.getId());
        }
        return isUnitAdmin(user) && Objects.equals(signup.getUnitId(), user.getUnitId());
    }

    private boolean isUnitAdmin(User user) {
        return user != null
                && "user".equals(user.getRole())
                && user.getUnitId() != null
                && (user.getUserType() == null || "unit_admin".equals(user.getUserType()));
    }

    private List<BadgePerson> buildPeople(Event event, List<SignupFullInfoVO> signups, Set<String> roles) {
        List<BadgePerson> people = new ArrayList<>();
        for (SignupFullInfoVO signup : signups) {
            if (roles.contains("leader")) {
                for (SignupFullInfoVO.CoachInfoVO person : safeList(signup.getLeaders())) {
                    people.add(coachBadge(event, signup, person, "leader"));
                }
            }
            if (roles.contains("coach")) {
                for (SignupFullInfoVO.CoachInfoVO person : safeList(signup.getHeadCoaches())) {
                    people.add(coachBadge(event, signup, person, "coach"));
                }
                for (SignupFullInfoVO.CoachInfoVO person : safeList(signup.getAssistantCoaches())) {
                    people.add(coachBadge(event, signup, person, "coach"));
                }
            }
            if (roles.contains("staff")) {
                for (SignupFullInfoVO.CoachInfoVO person : safeList(signup.getStaff())) {
                    people.add(coachBadge(event, signup, person, "staff"));
                }
            }
            if (roles.contains("athlete")) {
                for (SignupFullInfoVO.AthleteInfoVO athlete : safeList(signup.getAthletes())) {
                    String name = firstNonBlank(athlete.getParticipantName(), athlete.getName(), "未知");
                    String photoUrl = athlete.getPhotoUrl();
                    String groupText = buildBadgeGroupText(athlete);
                    people.add(new BadgePerson(
                            "athlete",
                            name,
                            signup.getUnitName(),
                            groupText,
                            photoUrl,
                            signup.getId(),
                            personKey("athlete", athlete.getParticipantId(), athlete.getId(), name),
                            buildVerifyUrl(event, signup, name, ROLE_STYLES.get("athlete").label())
                    ));
                }
            }
        }
        people.sort(Comparator.comparing(BadgePerson::unitName, Comparator.nullsLast(String::compareTo))
                .thenComparing(BadgePerson::role)
                .thenComparing(BadgePerson::name, Comparator.nullsLast(String::compareTo)));
        return people;
    }

    private BadgePerson coachBadge(Event event, SignupFullInfoVO signup, SignupFullInfoVO.CoachInfoVO coach, String role) {
        RoleStyle style = ROLE_STYLES.get(role);
        return new BadgePerson(
                role,
                firstNonBlank(coach.getName(), "未知"),
                signup.getUnitName(),
                style.label(),
                coach.getPhotoUrl(),
                signup.getId(),
                personKey(role, coach.getId(), null, coach.getName()),
                buildVerifyUrl(event, signup, firstNonBlank(coach.getName(), "未知"), style.label())
        );
    }

    private byte[] renderBadge(Event event, BadgePerson person) throws Exception {
        RoleStyle style = ROLE_STYLES.getOrDefault(person.role(), ROLE_STYLES.get("athlete"));
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintBackground(g, style);
            paintHeader(g, event, style);
            paintBody(g, person, style);
            paintFooter(g, event, person);
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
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

    private void paintBody(Graphics2D g, BadgePerson person, RoleStyle style) {
        roundRect(g, 46, 490, 970, 610, 28, new Color(238, 247, 255), null);
        BufferedImage photo = loadPhoto(person.photoUrl());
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

    private void paintFooter(Graphics2D g, Event event, BadgePerson person) throws Exception {
        g.setColor(new Color(255, 255, 255, 222));
        g.setFont(font(Font.BOLD, 30));
        drawFooterLine(g, "赛事地点", firstNonBlank(event.getLocation(), "-"), 1210);
        drawFooterLine(g, "赛事时间", formatEventTime(event), 1292);
        drawFooterLine(g, "主办单位", firstNonBlank(event.getHost(), "-"), 1374);

        BufferedImage qr = renderQr(person.verifyUrl());
        roundRect(g, 775, 1198, 210, 210, 18, new Color(245, 248, 252), null);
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

    private String buildBadgeGroupText(SignupFullInfoVO.AthleteInfoVO athlete) {
        String level = compactGroupText(athlete.getLevel());
        if (!level.isBlank()) {
            return level;
        }
        return compactGroupText(athlete.getGroupName());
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

    private BufferedImage loadPhoto(String urlText) {
        if (urlText == null || urlText.isBlank() || !urlText.startsWith("http")) {
            return null;
        }
        try {
            URL url = URI.create(urlText).toURL();
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(2500);
            connection.setRequestProperty("User-Agent", "sports-registration-system");
            try (InputStream input = connection.getInputStream()) {
                return ImageIO.read(input);
            }
        } catch (Exception e) {
            return null;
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

    private String buildVerifyUrl(Event event, SignupFullInfoVO signup, String name, String roleLabel) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("eventId", event.getId());
            payload.put("eventName", event.getName());
            payload.put("signupId", signup.getId());
            payload.put("unitName", signup.getUnitName());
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

    private record BadgePerson(
            String role,
            String name,
            String unitName,
            String groupText,
            String photoUrl,
            Long signupId,
            String personKey,
            String verifyUrl
    ) {
    }
}
