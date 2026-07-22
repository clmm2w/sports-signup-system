package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.service.impl.IncompleteSignupUnitExportServiceImpl;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncompleteSignupUnitExportServiceImplTest {
    @Mock
    private EventMapper eventMapper;
    @Mock
    private EventUnitParticipationMapper participationMapper;
    @Mock
    private SignupMapper signupMapper;
    @Mock
    private UnitMapper unitMapper;

    @InjectMocks
    private IncompleteSignupUnitExportServiceImpl service;

    @Test
    void exportsUnsubmittedDraftWithdrawnAndRejectedUnits() throws Exception {
        Event event = event(8L, 7L);
        User organizer = organizer(7L);
        when(eventMapper.findById(8L)).thenReturn(event);
        when(participationMapper.findByEventId(8L)).thenReturn(List.of(
                participation(1L, "confirmed"),
                participation(2L, "confirmed"),
                participation(3L, "confirmed"),
                participation(4L, "confirmed"),
                participation(5L, "confirmed"),
                participation(6L, "confirmed"),
                participation(7L, "cancelled")
        ));
        when(signupMapper.findByEventId(8L)).thenReturn(List.of(
                signup(11L, 2L, "pending"),
                signup(12L, 2L, "rejected"),
                signup(13L, 3L, "draft"),
                signup(14L, 4L, "withdrawn"),
                signup(15L, 5L, "pending"),
                signup(16L, 6L, "approved")
        ));
        when(unitMapper.findByIds(List.of(1L, 2L, 3L, 4L))).thenReturn(List.of(
                unit(4L, "D单位", "丁负责人", "13800000004"),
                unit(2L, "B单位", "乙负责人", "13800000002"),
                unit(1L, "A单位", "甲负责人", "13800000001"),
                unit(3L, "C单位", "丙负责人", "13800000003")
        ));

        IncompleteSignupUnitExportService.ExportFile file = service.generate(8L, organizer);

        assertEquals("测试赛事_未完成报名单位名单.docx", file.filename());
        assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document", file.contentType());
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(file.content()))) {
            assertTrue(document.getParagraphs().stream().anyMatch(paragraph -> paragraph.getText().contains("测试赛事")));
            assertTrue(document.getParagraphs().stream().anyMatch(paragraph -> paragraph.getText().contains("未完成报名单位名单")));
            assertEquals(1, document.getTables().size());
            assertEquals(5, document.getTables().get(0).getNumberOfRows());
            assertEquals("A单位", document.getTables().get(0).getRow(1).getCell(0).getText());
            assertEquals("B单位", document.getTables().get(0).getRow(2).getCell(0).getText());
            assertEquals("C单位", document.getTables().get(0).getRow(3).getCell(0).getText());
            assertEquals("D单位", document.getTables().get(0).getRow(4).getCell(0).getText());
            assertEquals("甲负责人", document.getTables().get(0).getRow(1).getCell(1).getText());
            assertEquals("13800000001", document.getTables().get(0).getRow(1).getCell(2).getText());
            assertEquals(BigInteger.valueOf(9360), document.getTables().get(0).getCTTbl().getTblPr().getTblW().getW());
            assertEquals(3, document.getTables().get(0).getCTTbl().getTblGrid().sizeOfGridColArray());
        }
    }

    @Test
    void rejectsOrganizerWhoDoesNotManageEvent() {
        when(eventMapper.findById(8L)).thenReturn(event(8L, 99L));

        SecurityException error = assertThrows(SecurityException.class, () -> service.generate(8L, organizer(7L)));

        assertEquals("无权导出该赛事的未完成报名单位名单", error.getMessage());
        verify(participationMapper, never()).findByEventId(8L);
    }

    @Test
    void rejectsExportWhenEveryConfirmedUnitHasCompletedSignup() {
        Event event = event(8L, 7L);
        when(eventMapper.findById(8L)).thenReturn(event);
        when(participationMapper.findByEventId(8L)).thenReturn(List.of(participation(1L, "confirmed")));
        when(signupMapper.findByEventId(8L)).thenReturn(List.of(signup(1L, 1L, "approved")));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.generate(8L, organizer(7L))
        );

        assertEquals("该赛事暂无未完成报名单位", error.getMessage());
        verify(unitMapper, never()).findByIds(List.of(1L));
    }

    private Event event(Long id, Long organizerId) {
        Event event = new Event();
        event.setId(id);
        event.setName("测试赛事");
        event.setOrganizerId(organizerId);
        return event;
    }

    private User organizer(Long id) {
        User user = new User();
        user.setId(id);
        user.setRole("organizer");
        user.setEnabled(1);
        return user;
    }

    private EventUnitParticipation participation(Long unitId, String status) {
        EventUnitParticipation participation = new EventUnitParticipation();
        participation.setUnitId(unitId);
        participation.setStatus(status);
        return participation;
    }

    private Signup signup(Long id, Long unitId, String status) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setUnitId(unitId);
        signup.setStatus(status);
        return signup;
    }

    private Unit unit(Long id, String name, String contactPerson, String contactPhone) {
        Unit unit = new Unit();
        unit.setId(id);
        unit.setName(name);
        unit.setContactPerson(contactPerson);
        unit.setContactPhone(contactPhone);
        return unit;
    }
}
