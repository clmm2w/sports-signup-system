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
import com.example.signupbackend.entity.EventStaffMember;
import com.example.signupbackend.entity.EventStaffRole;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportDataMapper;
import com.example.signupbackend.mapper.EventStaffMapper;
import com.example.signupbackend.mapper.SignupMapper;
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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;
import static org.mockito.ArgumentMatchers.anyList;
import static com.example.signupbackend.utils.BadgeLayoutSpec.EVENT_STAFF;

@ExtendWith(MockitoExtension.class)
class BadgeExportServiceImplTest {
    @Mock
    private EventService eventService;
    @Mock
    private BadgeExportDataMapper dataMapper;
    @Mock
    private EventStaffMapper eventStaffMapper;
    @Mock
    private SignupMapper signupMapper;
    @Mock
    private BadgeTemplateService badgeTemplateService;

    private BadgeExportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BadgeExportServiceImpl();
        ReflectionTestUtils.setField(service, "eventService", eventService);
        ReflectionTestUtils.setField(service, "badgeExportDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "eventStaffMapper", eventStaffMapper);
        ReflectionTestUtils.setField(service, "signupMapper", signupMapper);
        ReflectionTestUtils.setField(service, "badgeTemplateService", badgeTemplateService);
        ReflectionTestUtils.setField(service, "frontendBaseUrl", "https://events.example.test");
        ReflectionTestUtils.setField(service, "verifySecret", "test-secret");
        ReflectionTestUtils.setField(service, "ossPublicBaseUrl", "https://oss.example.test");
        lenient().when(badgeTemplateService.findCurrentMap(11L)).thenReturn(templateVersions());
        lenient().when(signupMapper.findByIds(anyList())).thenAnswer(invocation -> {
            List<Long> ids = invocation.getArgument(0);
            return ids.stream().map(id -> approvedSignup(id, 1L)).toList();
        });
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
        assertEquals(Map.of(61L, 1L), snapshot.getSignupRevisions());
        service.requireCurrentSignupRevisions(snapshot);
        when(signupMapper.findByIds(List.of(61L))).thenReturn(List.of(approvedSignup(61L, 2L)));
        assertThrows(IllegalStateException.class, () -> service.requireCurrentSignupRevisions(snapshot));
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
    void bingdaoBadgesAndVerificationShowGroupGenderAndEventClass() {
        when(eventService.findById(11L)).thenReturn(event());
        BadgeAthleteRow individual = athlete(61L, 8L, "一队", 758L, "张三", "61kg+", "甲组");
        individual.setContestName("兵道个人赛");
        individual.setProjectCode(16);
        individual.setSignupType("individual");
        individual.setGroupGender("男");
        BadgeAthleteRow team = athlete(61L, 8L, "一队", 758L, "张三", "团体赛", "甲组");
        team.setContestName("兵道团体赛");
        team.setSignupType("team");
        team.setGroupGender("男");
        List<BadgeAthleteRow> athleteRows = List.of(individual, team, team);
        when(dataMapper.findAthletes(11L, null, List.of())).thenReturn(athleteRows);
        when(dataMapper.findAthletes(11L, null, List.of(61L))).thenReturn(athleteRows);
        when(dataMapper.findCoaches(11L, null, List.of())).thenReturn(List.of());

        BadgePerson person = service.prepareSnapshot(request(), admin()).getPeople().get(0);

        assertEquals("甲组男子61KG+、甲组男子团体赛", person.groupText());
        String rawToken = URI.create(person.verifyUrl()).getRawQuery().substring("token=".length());
        BadgeVerifyVO verified = service.verify(URLDecoder.decode(rawToken, StandardCharsets.UTF_8));
        assertTrue(verified.getValid());
        assertEquals(List.of("甲组男子61KG+", "甲组男子团体赛"), verified.getProjects());
    }

    private Signup approvedSignup(Long id, Long revision) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setStatus("approved");
        signup.setRevision(revision);
        return signup;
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
    void eventStaffOnlyArchiveUsesSharedTemplateAndVerifiesTheCustomRole() throws Exception {
        Event event = event();
        event.setGameEnd(LocalDateTime.now().plusDays(1));
        when(eventService.findById(11L)).thenReturn(event);
        String longRole = "青少年跆拳道公开赛竞赛编排记录副裁判长";
        EventStaffMember member = member(72L, 89L, "林裁判", longRole);
        EventStaffMember marshal = member(73L, 90L, "陈检录", "检录员");
        when(eventStaffMapper.findMembers(11L, null)).thenReturn(List.of(member, marshal), List.of(member));
        when(eventStaffMapper.findMember(11L, 72L)).thenReturn(member, member, null);
        var eventStaffTemplate = templateVersions().get(EVENT_STAFF);
        when(badgeTemplateService.findCurrentMap(11L)).thenReturn(Map.of(EVENT_STAFF, eventStaffTemplate));

        BadgeExportRequest request = request();
        request.setRoles(List.of(EVENT_STAFF));
        BadgeExportSnapshot snapshot = service.prepareSnapshot(request, admin());
        BadgePerson person = snapshot.getPeople().get(0);

        assertEquals(List.of("林裁判", "陈检录"), snapshot.getPeople().stream().map(BadgePerson::name).toList());
        assertEquals(Set.of(EVENT_STAFF), snapshot.getTemplates().keySet());
        assertEquals("测试赛事_主办方人员_名牌.zip", service.fileName(snapshot));
        verifyNoInteractions(dataMapper);
        assertEquals(Map.of(), snapshot.getSignupRevisions());
        assertEquals(longRole, person.customRoleLabel());
        assertEquals(event.getHost(), person.unitName());
        when(badgeTemplateService.read(snapshot.getTemplates().get(EVENT_STAFF)))
                .thenReturn(new BufferedImage(1063, 1535, BufferedImage.TYPE_INT_RGB));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        service.writeArchive(snapshot, output, ignored -> { });
        assertEquals(List.of("主办单位/", "主办单位/" + longRole + " 林裁判.png", "主办单位/检录员 陈检录.png"),
                zipEntryNames(output.toByteArray()));
        assertThrows(IllegalStateException.class, () -> service.requireCurrentEventStaffRoster(snapshot, admin()));

        BufferedImage badge = ImageIO.read(new java.io.ByteArrayInputStream(firstPng(output.toByteArray())));
        try {
            String verifyUrl = new MultiFormatReader().decode(new BinaryBitmap(
                    new HybridBinarizer(new BufferedImageLuminanceSource(badge))
            )).getText();
            String rawToken = URI.create(verifyUrl).getRawQuery().substring("token=".length());
            String token = URLDecoder.decode(rawToken, StandardCharsets.UTF_8);
            BadgeVerifyVO verified = service.verify(token);
            assertTrue(verified.getValid());
            assertEquals("林裁判", verified.getName());
            assertEquals("主办单位", verified.getUnitName());
            assertEquals(longRole, verified.getRole());

            event.setGameEnd(LocalDateTime.now().minusDays(1));
            assertEquals("expired", service.verify(token).getState());
            assertEquals("invalid", service.verify(token).getState());
        } finally {
            badge.flush();
        }
    }

    @Test
    void wholeEventAndRoleFiltersUseOnlyTheirOwnRosterAndTemplates() {
        when(eventService.findById(11L)).thenReturn(event());
        when(dataMapper.findAthletes(11L, null, List.of())).thenReturn(List.of(
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组")
        ));
        EventStaffMember referee = member(72L, 89L, "林裁判", "裁判长");
        EventStaffMember marshal = member(73L, 90L, "林检录", "检录员");
        when(eventStaffMapper.findMembers(11L, null)).thenReturn(List.of(referee, marshal));
        when(eventStaffMapper.findRole(11L, 89L)).thenReturn(role(89L, "裁判长"));
        when(eventStaffMapper.findMembers(11L, 89L)).thenReturn(List.of(referee));
        var templates = templateVersions();
        when(badgeTemplateService.findCurrentMap(11L)).thenReturn(templates,
                Map.of(EVENT_STAFF, templates.get(EVENT_STAFF)), Map.of("athlete", templates.get("athlete")));

        User organizer = admin();
        organizer.setRole("organizer");
        BadgeExportSnapshot whole = service.prepareSnapshot(request(), organizer);
        assertEquals(List.of("athlete", EVENT_STAFF, EVENT_STAFF), whole.getPeople().stream().map(BadgePerson::role).toList());
        assertEquals("测试赛事_名牌.zip", service.fileName(whole));

        BadgeExportRequest staffRequest = request();
        staffRequest.setEventStaffRoleId(89L);
        BadgeExportSnapshot selectedStaff = service.prepareSnapshot(staffRequest, admin());
        assertEquals(List.of("林裁判"), selectedStaff.getPeople().stream().map(BadgePerson::name).toList());
        assertEquals("测试赛事_裁判长_名牌.zip", service.fileName(selectedStaff));

        BadgeExportRequest athleteRequest = request();
        athleteRequest.setRoles(List.of("athlete"));
        BadgeExportSnapshot selectedAthletes = service.prepareSnapshot(athleteRequest, admin());
        assertEquals(List.of("张三"), selectedAthletes.getPeople().stream().map(BadgePerson::name).toList());
        assertEquals("测试赛事_运动员_名牌.zip", service.fileName(selectedAthletes));
        assertNull(selectedAthletes.getEventStaffRosterHash());
    }

    @Test
    void staffCountsAndPreviewSearchUseActualRoleNames() {
        Event event = event();
        User admin = admin();
        when(badgeTemplateService.requireManageableEvent(11L, admin)).thenReturn(event);
        when(eventStaffMapper.findMembers(11L, null)).thenReturn(List.of(
                member(72L, 89L, "林裁判", "副裁判长"), member(73L, 90L, "刘青", "检录员")));

        var status = service.templateStatuses(11L, admin).stream()
                .filter(entry -> EVENT_STAFF.equals(entry.getRole())).findFirst().orElseThrow();
        assertEquals(2, status.getParticipantCount());
        assertTrue(status.getConfigured());
        var candidates = service.previewCandidates(11L, EVENT_STAFF, "检录", 1, 20, admin);
        assertEquals(List.of("刘青 检录员"), candidates.stream().map(item -> item.label()).toList());
    }

    @Test
    void signupAndUnitScopedRequestsOmitStaffAndCannotSelectStaffRoles() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        List<BadgeAthleteRow> athletes = List.of(athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组"));
        when(dataMapper.findAthletes(11L, null, List.of(61L))).thenReturn(athletes);
        when(dataMapper.findAthletes(11L, 8L, List.of())).thenReturn(athletes);
        User unitAdmin = admin();
        unitAdmin.setRole("user");
        unitAdmin.setUnitId(8L);
        BadgeExportRequest signupRequest = request();
        signupRequest.setSignupIds(List.of(61L));

        assertNull(service.prepareSnapshot(signupRequest, admin()).getEventStaffRosterHash());
        assertNull(service.prepareSnapshot(request(), unitAdmin).getEventStaffRosterHash());
        signupRequest.setRoles(List.of(EVENT_STAFF));
        assertThrows(IllegalArgumentException.class, () -> service.prepareSnapshot(signupRequest, admin()));
        signupRequest.setRoles(null);
        signupRequest.setEventStaffRoleId(89L);
        assertThrows(IllegalArgumentException.class, () -> service.prepareSnapshot(signupRequest, admin()));
        assertThrows(SecurityException.class, () -> service.prepareSnapshot(signupRequest, unitAdmin));
        User otherOrganizer = admin();
        otherOrganizer.setId(2L);
        otherOrganizer.setRole("organizer");
        assertThrows(SecurityException.class, () -> service.prepareSnapshot(request(), otherOrganizer));
        BadgeExportRequest allStaffRequest = request();
        allStaffRequest.setRoles(List.of(EVENT_STAFF));
        assertThrows(SecurityException.class, () -> service.prepareSnapshot(allStaffRequest, unitAdmin));
        event.setRegistrationMode("SPORTS_MEET");
        assertThrows(IllegalArgumentException.class, () -> service.prepareSnapshot(allStaffRequest, admin()));
        BadgeExportRequest staffRequest = request();
        staffRequest.setEventStaffRoleId(89L);
        assertThrows(IllegalArgumentException.class, () -> service.prepareSnapshot(staffRequest, admin()));
        verifyNoInteractions(eventStaffMapper);
    }

    @Test
    void firstStaffAdditionInvalidatesWholeEventArchiveAndEnforcesCurrentAccess() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        when(dataMapper.findAthletes(11L, null, List.of())).thenReturn(List.of(
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组")
        ));
        when(eventStaffMapper.findMembers(11L, null)).thenReturn(List.of(), List.of(), List.of(
                member(72L, 89L, "林裁判", "裁判长")
        ));
        User organizer = admin();
        organizer.setId(2L);
        organizer.setRole("organizer");
        event.setOrganizerId(2L);

        BadgeExportSnapshot beforeAddition = service.prepareSnapshot(request(), organizer);
        service.requireCurrentEventStaffRoster(beforeAddition, organizer);
        assertThrows(IllegalStateException.class, () -> service.requireCurrentEventStaffRoster(beforeAddition, organizer));
        assertNotEquals(beforeAddition.getContentHash(), service.prepareSnapshot(request(), organizer).getContentHash());
        event.setOrganizerId(3L);
        assertThrows(SecurityException.class, () -> service.requireCurrentEventStaffRoster(beforeAddition, organizer));
    }

    @Test
    void defaultTemplatesRenderAllRolesWithReadableQrWithoutStorage() throws Exception {
        Event event = event();
        event.setName("青少年田径锦标赛");
        event.setLocation("市体育中心");
        event.setGameStart(LocalDateTime.of(2026, 10, 12, 9, 0));
        for (String role : BadgeLayoutSpec.ROLE_ORDER) {
            var stored = BadgeTemplateStorageService.defaultTemplate(role);
            BadgePerson person = new BadgePerson(role, "张三", "第一代表队", "男子组", null,
                    61L, role + "-758", "https://events.example.test/badge-verify?token=test");
            BadgeExportSnapshot snapshot = new BadgeExportSnapshot(event, List.of(person), "a".repeat(64));
            snapshot.setTemplates(Map.of(role, new BadgeTemplateRef(101L, role, stored.objectKey(), stored.sha256())));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            service.writeArchive(snapshot, output, ignored -> { });
            byte[] png = firstPng(output.toByteArray());
            BufferedImage badge = ImageIO.read(new java.io.ByteArrayInputStream(png));
            assertEquals(BadgeLayoutSpec.WIDTH, badge.getWidth());
            assertEquals(BadgeLayoutSpec.HEIGHT, badge.getHeight());
            assertEquals(person.verifyUrl(), new MultiFormatReader().decode(new BinaryBitmap(
                    new HybridBinarizer(new BufferedImageLuminanceSource(badge)))).getText());
        }
        verifyNoInteractions(badgeTemplateService);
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
    void huzhouOrganizerBadgePrintsTheEventAndNameAboveTheCenteredRole() {
        Event event = event();
        event.setId(49L);
        event.setName("2026 年湖州市青少年武术（兵道）比赛");
        event.setHost("湖州市教育局、湖州市体育局");

        BufferedImage first = renderLayout(event, EVENT_STAFF, "李裁判");
        BufferedImage second = renderLayout(event, EVENT_STAFF, "王裁判");
        BufferedImage coach = renderLayout(event, "coach", "李裁判");
        BufferedImage otherCoach = renderLayout(event, "coach", "王裁判");
        event.setId(50L);
        BufferedImage otherEvent = renderLayout(event, EVENT_STAFF, "李裁判");
        BufferedImage otherEventSecondName = renderLayout(event, EVENT_STAFF, "王裁判");

        assertArrayEquals(nameRow(first), nameRow(second));
        assertTrue(hasInk(first, 985, 575, 43, 60), "The enlarged title uses the wider row");
        assertFalse(hasInk(first, 1028, 575, 35, 60), "The title stays within the print safety margin");
        assertFalse(Arrays.equals(nameRow(coach), nameRow(otherCoach)));
        assertFalse(Arrays.equals(nameRow(otherEvent), nameRow(otherEventSecondName)));
        assertTrue(hasInk(otherEvent, 548, 727, 25, 40), "Other organizer badges also print 主办单位");
        assertFalse(hasInk(coach, 548, 727, 25, 40), "Coach badges retain the shorter 单位 label");
        assertFalse(Arrays.equals(first.getRGB(550, 715, 220, 55, null, 0, 220),
                second.getRGB(550, 715, 220, 55, null, 0, 220)), "The second row prints the person's name");
        assertFalse(hasInk(first, 550, 775, 370, 40), "The custom badge has no second host line");
        assertTrue(hasInk(first, 410, 1100, 85, 96), "The enlarged role extends left of center below the QR code");
        assertTrue(hasInk(first, 570, 1100, 85, 96), "The enlarged role extends right of center below the QR code");
        assertFalse(hasInk(otherEvent, 410, 1100, 245, 96));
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
            assertEquals(List.of("甲组男子团体赛、", "甲组男子61KG+"), ReflectionTestUtils.invokeMethod(
                    service, "wrapText", graphics, "甲组男子团体赛、甲组男子61KG+", 230, 2
            ));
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

    private BufferedImage renderLayout(Event event, String role, String name) {
        BufferedImage background = new BufferedImage(BadgeLayoutSpec.WIDTH, BadgeLayoutSpec.HEIGHT,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = background.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, background.getWidth(), background.getHeight());
        } finally {
            graphics.dispose();
        }
        BadgePerson person = new BadgePerson(role, name, event.getHost(), "", "", null, null,
                "layout-test-person", "https://events.example.test/badge-verify", EVENT_STAFF.equals(role) ? "裁判员" : null);
        try {
            return ReflectionTestUtils.invokeMethod(service, "renderBadge", event, person, background, null);
        } finally {
            background.flush();
        }
    }

    private int[] nameRow(BufferedImage badge) {
        return badge.getRGB(440, 560, 540, 92, null, 0, 540);
    }

    private boolean hasInk(BufferedImage badge, int x, int y, int width, int height) {
        return Arrays.stream(badge.getRGB(x, y, width, height, null, 0, width))
                .anyMatch(color -> color != Color.WHITE.getRGB());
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
        event.setHost("主办单位");
        event.setCreatorId(1L);
        return event;
    }

    private EventStaffMember member(Long id, Long roleId, String name, String roleName) {
        EventStaffMember member = new EventStaffMember();
        member.setId(id);
        member.setRoleId(roleId);
        member.setName(name);
        member.setRoleName(roleName);
        return member;
    }

    private EventStaffRole role(Long id, String name) {
        EventStaffRole role = new EventStaffRole();
        role.setId(id);
        role.setName(name);
        return role;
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
        for (String role : BadgeLayoutSpec.ROLE_ORDER) {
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
