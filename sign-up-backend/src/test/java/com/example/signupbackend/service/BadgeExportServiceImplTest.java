package com.example.signupbackend.service;

import com.example.signupbackend.entity.BadgeAthleteRow;
import com.example.signupbackend.entity.BadgeCoachRow;
import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeExportSnapshot;
import com.example.signupbackend.entity.BadgePerson;
import com.example.signupbackend.entity.BadgeTemplateRef;
import com.example.signupbackend.entity.BadgeTemplateVersion;
import com.example.signupbackend.entity.BadgeVerifyVO;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportDataMapper;
import com.example.signupbackend.service.impl.BadgeExportServiceImpl;
import com.example.signupbackend.utils.BadgeLayoutSpec;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class BadgeExportServiceImplTest {
    @Mock
    private EventService eventService;
    @Mock
    private BadgeExportDataMapper dataMapper;
    @Mock
    private BadgeTemplateService badgeTemplateService;

    private BadgeExportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BadgeExportServiceImpl();
        ReflectionTestUtils.setField(service, "eventService", eventService);
        ReflectionTestUtils.setField(service, "badgeExportDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "badgeTemplateService", badgeTemplateService);
        ReflectionTestUtils.setField(service, "frontendBaseUrl", "https://events.example.test");
        ReflectionTestUtils.setField(service, "verifySecret", "test-secret");
        ReflectionTestUtils.setField(service, "ossPublicBaseUrl", "https://oss.example.test");
        lenient().when(badgeTemplateService.findCurrentMap(11L)).thenReturn(templateVersions());
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.invokeMethod(service, "shutdownPhotoExecutor");
    }

    @Test
    void snapshotCreatesOneAthleteBadgeAndMergesPersonalAndTeamProjects() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        List<BadgeAthleteRow> athleteRows = List.of(
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组"),
                athlete(61L, 8L, "一队", 758L, "张三", "", "团体品势"),
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组"),
                athlete(61L, 8L, "一队", 768L, "李四", "混双", "混双组")
        );
        when(dataMapper.findAthletes(11L, null, List.of())).thenReturn(athleteRows);
        when(dataMapper.findAthletes(11L, null, List.of(61L))).thenReturn(athleteRows);
        when(dataMapper.findCoaches(11L, null, List.of())).thenReturn(List.of());

        BadgeExportSnapshot snapshot = service.prepareSnapshot(request(), admin());

        assertEquals(2, snapshot.getPeople().size());
        BadgePerson first = snapshot.getPeople().stream()
                .filter(person -> person.personKey().equals("athlete-758"))
                .findFirst().orElseThrow();
        assertEquals("45KG、团体品势", first.groupText());
        String rawToken = URI.create(first.verifyUrl()).getRawQuery().substring("token=".length());
        BadgeVerifyVO verified = service.verify(URLDecoder.decode(rawToken, StandardCharsets.UTF_8));
        assertTrue(verified.getValid());
        assertEquals(List.of("45KG", "团体品势"), verified.getProjects());
        assertEquals(64, snapshot.getContentHash().length());
    }

    @Test
    void snapshotDeduplicatesCoachWithinTheSameRole() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        when(dataMapper.findAthletes(11L, null, List.of())).thenReturn(List.of(
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组")
        ));
        BadgeCoachRow coach = coach(61L, 8L, "一队", 20L, "王教练", "教练");
        when(dataMapper.findCoaches(11L, null, List.of())).thenReturn(List.of(coach, coach));

        BadgeExportSnapshot snapshot = service.prepareSnapshot(request(), admin());

        assertEquals(2, snapshot.getPeople().size());
        assertEquals(1, snapshot.getPeople().stream().filter(person -> "coach".equals(person.role())).count());
    }

    @Test
    void snapshotBlocksOnlyRolesThatActuallyHavePeopleAndLackTemplates() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        when(dataMapper.findAthletes(11L, null, List.of())).thenReturn(List.of(
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组")
        ));
        when(dataMapper.findCoaches(11L, null, List.of())).thenReturn(List.of(
                coach(61L, 8L, "一队", 20L, "王教练", "教练")
        ));
        Map<String, BadgeTemplateVersion> onlyAthlete = new java.util.LinkedHashMap<>(templateVersions());
        onlyAthlete.keySet().removeIf(role -> !"athlete".equals(role));
        when(badgeTemplateService.findCurrentMap(11L)).thenReturn(onlyAthlete);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.prepareSnapshot(request(), admin())
        );

        assertTrue(error.getMessage().contains("教练员（1人）"));
        assertTrue(!error.getMessage().contains("领队"));
        assertTrue(!error.getMessage().contains("工作人员"));
    }

    @Test
    void unitAdministratorIsAlwaysScopedToOwnUnit() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        when(dataMapper.findAthletes(11L, 8L, List.of(61L))).thenReturn(List.of(
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组")
        ));
        when(dataMapper.findCoaches(11L, 8L, List.of(61L))).thenReturn(List.of());
        BadgeExportRequest request = request();
        request.setSignupIds(List.of(61L));
        User unitAdmin = admin();
        unitAdmin.setRole("user");
        unitAdmin.setUserType("unit_admin");
        unitAdmin.setUnitId(8L);

        BadgeExportSnapshot snapshot = service.prepareSnapshot(request, unitAdmin);

        assertEquals(1, snapshot.getPeople().size());
        verify(dataMapper).findAthletes(11L, 8L, List.of(61L));
        verify(dataMapper).findCoaches(11L, 8L, List.of(61L));
        assertTrue(snapshot.getPeople().get(0).verifyUrl().startsWith("https://events.example.test/badge-verify"));
    }

    @Test
    void unavailablePhotoFallsBackToPlaceholderWithoutFailingTheArchive() throws Exception {
        Event event = event();
        BadgePerson person = new BadgePerson(
                "athlete", "张三", "一队", "45KG", "https://untrusted.example.test/photo.jpg",
                61L, "athlete-758", "https://events.example.test/badge-verify?token=test");
        BadgeExportSnapshot snapshot = new BadgeExportSnapshot(event, List.of(person), "a".repeat(64));
        snapshot.setTemplates(Map.of(
                "athlete",
                new BadgeTemplateRef(101L, "athlete", "badge-templates/11/athlete/101.png", "b".repeat(64))
        ));
        when(badgeTemplateService.read(snapshot.getTemplates().get("athlete")))
                .thenReturn(new BufferedImage(1063, 1535, BufferedImage.TYPE_INT_RGB));
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        BadgeExportServiceImpl.ArchiveResult result = service.writeArchive(snapshot, output, ignored -> { });

        assertEquals(1, result.badgeCount());
        assertEquals(1, result.skippedPhotoCount());
        assertEquals(
                List.of("一队/", "一队/运动员 张三.png"),
                zipEntryNames(output.toByteArray())
        );
        BufferedImage badge = ImageIO.read(new java.io.ByteArrayInputStream(firstPng(output.toByteArray())));
        try {
            String decodedUrl = new MultiFormatReader().decode(new BinaryBitmap(
                    new HybridBinarizer(new BufferedImageLuminanceSource(badge))
            )).getText();
            assertEquals(person.verifyUrl(), decodedUrl);
        } finally {
            badge.flush();
        }
    }

    @Test
    void archiveGroupsBadgesBySanitizedUnitFolder() throws Exception {
        Event event = event();
        List<BadgePerson> people = List.of(
                new BadgePerson(
                        "athlete", "张三", "甲/队", "", "", null,
                        61L, "athlete-758", "https://events.example.test/badge-verify?token=one"
                ),
                new BadgePerson(
                        "athlete", "李四", "乙队", "", "", null,
                        62L, "athlete-768", "https://events.example.test/badge-verify?token=two"
                )
        );
        BadgeExportSnapshot snapshot = new BadgeExportSnapshot(event, people, "a".repeat(64));
        snapshot.setTemplates(Map.of(
                "athlete",
                new BadgeTemplateRef(101L, "athlete", "badge-templates/11/athlete/101.png", "b".repeat(64))
        ));
        when(badgeTemplateService.read(snapshot.getTemplates().get("athlete")))
                .thenReturn(new BufferedImage(1063, 1535, BufferedImage.TYPE_INT_RGB));
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        service.writeArchive(snapshot, output, ignored -> { });

        assertEquals(
                List.of(
                        "乙队/",
                        "乙队/运动员 李四.png",
                        "甲_队/",
                        "甲_队/运动员 张三.png"
                ),
                zipEntryNames(output.toByteArray())
        );
    }

    @Test
    void qrPanelIsContainedInsideTheInformationArea() {
        assertTrue(BadgeLayoutSpec.QR_PANEL_X >= BadgeLayoutSpec.INFO_X);
        assertTrue(BadgeLayoutSpec.QR_PANEL_Y >= BadgeLayoutSpec.INFO_Y);
        assertTrue(BadgeLayoutSpec.QR_PANEL_X + BadgeLayoutSpec.QR_PANEL_SIZE
                <= BadgeLayoutSpec.INFO_X + BadgeLayoutSpec.INFO_WIDTH);
        assertTrue(BadgeLayoutSpec.QR_PANEL_Y + BadgeLayoutSpec.QR_PANEL_SIZE
                <= BadgeLayoutSpec.INFO_Y + BadgeLayoutSpec.INFO_HEIGHT);
        assertTrue(BadgeLayoutSpec.QR_X >= BadgeLayoutSpec.QR_PANEL_X);
        assertTrue(BadgeLayoutSpec.QR_Y >= BadgeLayoutSpec.QR_PANEL_Y);
        assertTrue(BadgeLayoutSpec.QR_X + BadgeLayoutSpec.QR_SIZE
                <= BadgeLayoutSpec.QR_PANEL_X + BadgeLayoutSpec.QR_PANEL_SIZE);
        assertTrue(BadgeLayoutSpec.QR_Y + BadgeLayoutSpec.QR_SIZE
                <= BadgeLayoutSpec.QR_PANEL_Y + BadgeLayoutSpec.QR_PANEL_SIZE);
    }

    @Test
    void templateKeepsEventBackgroundVisibleThroughInformationArea() {
        BufferedImage background = new BufferedImage(1063, 1535, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = background.createGraphics();
        Color eventColor = new Color(38, 72, 156);
        try {
            graphics.setColor(eventColor);
            graphics.fillRect(0, 0, background.getWidth(), background.getHeight());
        } finally {
            graphics.dispose();
        }

        BufferedImage rendered = ReflectionTestUtils.invokeMethod(service, "renderTemplate", background);

        assertEquals(
                eventColor.getRGB(),
                rendered.getRGB(BadgeLayoutSpec.INFO_X + 20, BadgeLayoutSpec.INFO_Y + 20)
        );
        rendered.flush();
        background.flush();
    }

    @Test
    void informationTextAutomaticallyContrastsWithLocalBackground() {
        BufferedImage dark = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        BufferedImage light = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D darkGraphics = dark.createGraphics();
        Graphics2D lightGraphics = light.createGraphics();
        try {
            darkGraphics.setColor(new Color(22, 42, 88));
            darkGraphics.fillRect(0, 0, 200, 200);
            lightGraphics.setColor(new Color(238, 244, 250));
            lightGraphics.fillRect(0, 0, 200, 200);
        } finally {
            darkGraphics.dispose();
            lightGraphics.dispose();
        }

        Color onDark = ReflectionTestUtils.invokeMethod(service, "contrastTextColor", dark, 0, 0, 200, 200);
        Color onLight = ReflectionTestUtils.invokeMethod(service, "contrastTextColor", light, 0, 0, 200, 200);

        assertEquals(Color.WHITE, onDark);
        assertEquals(new Color(15, 23, 42), onLight);
        dark.flush();
        light.flush();
    }

    @Test
    void bundledBadgeFontContainsRequiredChineseGlyphs() {
        Font font = ReflectionTestUtils.invokeMethod(service, "font", Font.PLAIN, 32);

        assertEquals(-1, font.canDisplayUpTo(
                "中国学生体育联合会赛事地点时间主办单位姓名队伍组别运动员教练员领队工作人员跆拳道公开赛"
        ));
    }

    @Test
    void badgeTextWrappingKeepsOpeningPunctuationAndAsciiWordsTogether() {
        BufferedImage image = new BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            Font font = ReflectionTestUtils.invokeMethod(service, "font", Font.PLAIN, 32);
            graphics.setFont(font);
            int titleWidth = graphics.getFontMetrics().stringWidth("测试赛事（杭");
            List<String> titleLines = ReflectionTestUtils.invokeMethod(
                    service, "wrapText", graphics, "测试赛事（杭州站）", titleWidth, 2
            );
            int groupWidth = Math.max(
                    graphics.getFontMetrics().stringWidth("男子组、"),
                    graphics.getFontMetrics().stringWidth("32KG")
            );
            List<String> groupLines = ReflectionTestUtils.invokeMethod(
                    service, "wrapText", graphics, "男子组、32KG", groupWidth, 2
            );

            assertTrue(titleLines.stream().noneMatch(line -> line.endsWith("（")));
            assertTrue(titleLines.stream().anyMatch(line -> line.startsWith("（杭州站）")));
            assertTrue(groupLines.stream().anyMatch(line -> line.contains("32KG")));
        } finally {
            graphics.dispose();
            image.flush();
        }
    }

    private BadgeExportRequest request() {
        BadgeExportRequest request = new BadgeExportRequest();
        request.setEventId(11L);
        request.setSignupIds(List.of());
        return request;
    }

    private List<String> zipEntryNames(byte[] archive) throws Exception {
        List<String> names = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(archive))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                names.add(entry.getName());
            }
        }
        return names;
    }

    private byte[] firstPng(byte[] archive) throws Exception {
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(archive))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().endsWith(".png")) {
                    return zip.readAllBytes();
                }
            }
        }
        throw new IllegalStateException("ZIP中没有名牌PNG");
    }

    private Event event() {
        Event event = new Event();
        event.setId(11L);
        event.setName("测试赛事");
        event.setCreatorId(1L);
        return event;
    }

    private User admin() {
        User user = new User();
        user.setId(1L);
        user.setRole("admin");
        user.setEnabled(1);
        return user;
    }

    private Map<String, BadgeTemplateVersion> templateVersions() {
        java.util.LinkedHashMap<String, BadgeTemplateVersion> versions = new java.util.LinkedHashMap<>();
        long id = 100;
        for (String role : List.of("athlete", "coach", "leader", "staff")) {
            BadgeTemplateVersion version = new BadgeTemplateVersion();
            version.setId(++id);
            version.setEventId(11L);
            version.setRole(role);
            version.setVersion(1);
            version.setObjectKey("badge-templates/11/" + role + "/" + id + ".png");
            version.setContentSha256(String.valueOf(id).repeat(64).substring(0, 64));
            versions.put(role, version);
        }
        return versions;
    }

    private BadgeAthleteRow athlete(Long signupId, Long unitId, String unitName, Long personId,
                                    String name, String item, String groupName) {
        BadgeAthleteRow row = new BadgeAthleteRow();
        row.setSignupId(signupId);
        row.setUnitId(unitId);
        row.setUnitName(unitName);
        row.setPersonId(personId);
        row.setName(name);
        row.setPhotoUrl("https://oss.example.test/" + personId + ".jpg");
        row.setItem(item);
        row.setGroupName(groupName);
        return row;
    }

    private BadgeCoachRow coach(Long signupId, Long unitId, String unitName, Long personId,
                                String name, String role) {
        BadgeCoachRow row = new BadgeCoachRow();
        row.setSignupId(signupId);
        row.setUnitId(unitId);
        row.setUnitName(unitName);
        row.setPersonId(personId);
        row.setName(name);
        row.setCoachRole(role);
        return row;
    }
}
