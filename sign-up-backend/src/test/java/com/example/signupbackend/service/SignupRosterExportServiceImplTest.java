package com.example.signupbackend.service;

import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.service.impl.SignupRosterExportServiceImpl;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupRosterExportServiceImplTest {
    @Mock
    private SignupService signupService;

    @InjectMocks
    private SignupRosterExportServiceImpl service;

    @Test
    void generatesCompleteRosterAndDeduplicatesAthletes() throws Exception {
        SignupFullInfoVO info = signupInfo();
        when(signupService.getFullInfoBySignupId(12L)).thenReturn(info);

        SignupRosterExportService.ExportFile file = service.generateRoster(12L);

        assertEquals("测试赛事_测试单位_报名名单.docx", file.filename());
        assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document", file.contentType());
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(file.content()))) {
            String text = document.getParagraphs().stream().map(paragraph -> paragraph.getText()).reduce("", String::concat)
                    + document.getTables().stream().map(table -> table.getText()).reduce("", String::concat);
            assertTrue(text.contains("测试赛事报名名单"));
            assertTrue(text.contains("审核状态：已通过"));
            assertTrue(text.contains("测试单位"));
            assertTrue(text.contains("领队甲"));
            assertTrue(text.contains("330101201001011234"));
            assertTrue(text.contains("13800000001"));
            assertTrue(text.contains("竞技 / 少年组 / 48kg（个人）"));
            assertTrue(text.contains("品势 / 少年组 / 团体（团队）"));
            assertEquals(4, document.getTables().size());
            assertEquals(3, document.getTables().get(2).getNumberOfRows(), "运动员表应为表头加两名去重运动员");
            assertEquals(3, document.getTables().get(3).getNumberOfRows(), "项目明细应保留两条报名");
        }
    }

    @Test
    void rendersCurrentReviewStatus() throws Exception {
        SignupFullInfoVO info = signupInfo();
        info.setStatus("rejected");
        when(signupService.getFullInfoBySignupId(13L)).thenReturn(info);

        SignupRosterExportService.ExportFile file = service.generateRoster(13L);

        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(file.content()))) {
            String text = document.getParagraphs().stream()
                    .map(paragraph -> paragraph.getText())
                    .reduce("", String::concat);
            assertTrue(text.contains("审核状态：已驳回"));
        }
    }

    @Test
    void rejectsMissingSignup() {
        when(signupService.getFullInfoBySignupId(404L)).thenReturn(null);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> service.generateRoster(404L));

        assertEquals("报名记录不存在", error.getMessage());
    }

    private SignupFullInfoVO signupInfo() {
        SignupFullInfoVO info = new SignupFullInfoVO();
        info.setId(12L);
        info.setEventId(8L);
        info.setEventName("测试赛事");
        info.setUnitId(3L);
        info.setUnitName("测试单位");
        info.setUnitArea("浙江省杭州市");
        info.setUnitContact("联系人");
        info.setUnitContactPhone("13700000000");
        info.setStatus("approved");

        SignupFullInfoVO.CoachInfoVO leader = new SignupFullInfoVO.CoachInfoVO();
        leader.setName("领队甲");
        leader.setRole("领队");
        leader.setIdCard("330101198001011234");
        leader.setPhone("13900000000");
        info.setLeaders(List.of(leader));

        SignupFullInfoVO.AthleteInfoVO individual = new SignupFullInfoVO.AthleteInfoVO();
        individual.setId(101L);
        individual.setName("运动员甲");
        individual.setGender("男");
        individual.setBirthdate(LocalDate.of(2010, 1, 1));
        individual.setIdCard("330101201001011234");
        individual.setPhone("13800000001");
        individual.setSignupType("individual");
        individual.setParticipantName("运动员甲");
        individual.setContestName("竞技");
        individual.setGroupName("少年组");
        individual.setLevel("48kg");
        individual.setParticipantNumber("A001");

        SignupFullInfoVO.AthleteInfoVO team = new SignupFullInfoVO.AthleteInfoVO();
        team.setSignupType("team");
        team.setParticipantName("甲队");
        team.setContestName("品势");
        team.setGroupName("少年组");
        team.setLevel("团体");
        ParticipantMemberInfo first = member(101L, "运动员甲", "男", "330101201001011234", "13800000001");
        ParticipantMemberInfo second = member(102L, "运动员乙", "女", "330101201202021234", "13800000002");
        team.setMembers(List.of(first, second));
        info.setAthletes(List.of(individual, team));
        return info;
    }

    private ParticipantMemberInfo member(Long id, String name, String gender, String idCard, String phone) {
        ParticipantMemberInfo member = new ParticipantMemberInfo();
        member.setAthleteId(id);
        member.setName(name);
        member.setGender(gender);
        member.setBirthdate(LocalDate.of(2010, 1, 1));
        member.setIdCard(idCard);
        member.setPhone(phone);
        return member;
    }
}
