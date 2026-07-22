package com.example.signupbackend.service;

import com.example.signupbackend.entity.BadgeAthleteRow;
import com.example.signupbackend.entity.BadgeCoachRow;
import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeExportSnapshot;
import com.example.signupbackend.entity.BadgePerson;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportDataMapper;
import com.example.signupbackend.service.impl.BadgeExportServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.io.ByteArrayOutputStream;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BadgeExportServiceImplTest {
    @Mock
    private EventService eventService;
    @Mock
    private BadgeExportDataMapper dataMapper;

    private BadgeExportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BadgeExportServiceImpl();
        ReflectionTestUtils.setField(service, "eventService", eventService);
        ReflectionTestUtils.setField(service, "badgeExportDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "frontendBaseUrl", "https://events.example.test");
        ReflectionTestUtils.setField(service, "verifySecret", "test-secret");
        ReflectionTestUtils.setField(service, "ossPublicBaseUrl", "https://oss.example.test");
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.invokeMethod(service, "shutdownPhotoExecutor");
    }

    @Test
    void snapshotCreatesOneAthleteBadgeAndMergesPersonalAndTeamProjects() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        when(dataMapper.findAthletes(11L, null, List.of())).thenReturn(List.of(
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组"),
                athlete(61L, 8L, "一队", 758L, "张三", "", "团体品势"),
                athlete(61L, 8L, "一队", 758L, "张三", "45公斤", "男子组"),
                athlete(61L, 8L, "一队", 768L, "李四", "混双", "混双组")
        ));
        when(dataMapper.findCoaches(11L, null, List.of())).thenReturn(List.of());

        BadgeExportSnapshot snapshot = service.prepareSnapshot(request(), admin());

        assertEquals(2, snapshot.getPeople().size());
        BadgePerson first = snapshot.getPeople().stream()
                .filter(person -> person.personKey().equals("athlete-758"))
                .findFirst().orElseThrow();
        assertEquals("45KG、团体品势", first.groupText());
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
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        BadgeExportServiceImpl.ArchiveResult result = service.writeArchive(snapshot, output, ignored -> { });

        assertEquals(1, result.badgeCount());
        assertEquals(1, result.skippedPhotoCount());
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(output.toByteArray()))) {
            assertTrue(zip.getNextEntry().getName().endsWith(".png"));
        }
    }

    private BadgeExportRequest request() {
        BadgeExportRequest request = new BadgeExportRequest();
        request.setEventId(11L);
        request.setSignupIds(List.of());
        return request;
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
