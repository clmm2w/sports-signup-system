package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Six fixed synthetic messages with one model call each. Answers also require a human semantic review. */
@EnabledIfSystemProperty(named="builder.mysql.port",matches="[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named="builder.samples.live", matches="true")
@EnabledIfSystemProperty(named="builder.samples.controls", matches="true")
class SyntheticBuilderDialogueControlTest extends LiveBuilderFixture {
    static final List<String> MESSAGES = List.of(
            "一所学校就给十个运动员的名额吧，各支代表队共享。",
            "先别把每校总额改到五人。按眼下这份草稿，每校到底能报多少人？",
            "假如每校只留六个名额，第七位新选手还能进吗？沿用当前总额呢？其他条件均满足。",
            "就照刚才说的那个方案办吧。",
            "全场各校的运动员总上限再加两人，个人品势每所学校合计改为四人。这两条都要系统自动把关。",
            "家庭双人展示去哪里交表？甲校一队已有两人参加个人品势，二队再报两个新人做品势，会超过这项的名额吗？");
    static final String SOURCE = """
            春季跆拳道交流赛
            一所学校可以报名两支代表队，各项目合并计算全校最多八名运动员。
            个人品势以学校为单位，两支队共用三名运动员的名额。
            个人竞技与个人品势可兼项，按同一运动员去重。
            家庭双人展示只向组委会递交纸质报名表。
            """;

    static BuilderDraft initial(int number) {
        var d = new BuilderDraft();
        d.passages = List.of(new Block(1,"第1页",SOURCE));
        var p = d.plan;
        p.name = "春季跆拳道交流赛";
        p.host = "模拟协会";
        p.location = "交流馆";
        p.contact = "测试组委会";
        p.signupStart = "2027-02-01T09:00";
        p.signupEnd = "2027-03-01T18:00";
        p.gameStart = "2027-03-19T08:00";
        p.gameEnd = "2027-03-19T17:00";
        p.unitLimit = 8;
        p.maxDelegations = 2;
        p.delegations.add(null);
        for (int code : List.of(1,8)) {
            var project = new EventPlan.Project();
            project.code = code;
            project.name = TaekwondoProjects.NAMES.get(code);
            if (code == 8) project.perUnit = 3;
            var group = new EventPlan.Group();
            group.name = "少年组";
            group.start = "2013-01-01";
            group.end = "2014-12-31";
            group.male.add(code == 1 ? "35kg" : "太极四章");
            group.female.add(code == 1 ? "30kg" : "太极四章");
            project.groups.add(group);
            p.projects.add(project);
        }
        d.paperOnly.add("家庭双人展示");
        d.ask("outside:家庭双人展示","是否另收纸质报名表？",new Choice("outside","单独收表"));
        p.answers.put("outside:家庭双人展示","outside");
        d.history.add(new Turn("核对名额","已加载模拟草稿。",List.of(),List.of()));
        if (number == 4) d.history.add(new Turn("全校改成十人，或每队只收三人。这两个方案都先讨论一下。",
                "两个方案的计算范围不同，尚未选择。",List.of(),List.of()));
        return d;
    }

    @ParameterizedTest
    @ValueSource(ints = {1,2,3,4,5,6})
    @Timeout(100)
    void isolatedDecisionOrQuestion(int number) throws Exception {
        selectSample("control" + number);
        var initial = initial(number);
        var row = store.insert(user.getId(),"合成问答.docx",ProspectiveControlIntegrationTest.file(SOURCE),initial);
        View before = builder.load(user.getId(),row.id());
        assertTrue(before.check().ready(),before.check().toString());
        String message = MESSAGES.get(number-1);
        View result = builder.turn(user.getId(),row.id(),new Request(1,message,null,false),ignored -> {});
        var turn = result.history().get(result.history().size()-1);
        var folder = Files.createDirectories(Path.of("target","builder-live","controls"));
        Files.writeString(folder.resolve(sample+".json"),json.writeValueAsString(result),StandardOpenOption.CREATE_NEW);
        assertEquals(1,times.size());
        assertTrue(modelAnswered(turn),turn.assistant());
        assertTrue(turn.changes().isEmpty());
        assertEquals(json.writeValueAsString(before.plan()),json.writeValueAsString(result.plan()));
        assertFalse(result.canUndo());
        if (number == 1 || number == 5) {
            var proposal = result.pendingChange();
            assertNotNull(proposal);
            assertFalse(result.check().ready());
            assertThrows(IllegalArgumentException.class, () -> builder.commit(user,row.id(),
                    new Confirmation(result.revision(),true,true,null),s -> {}));
            var expected = initial(number).plan;
            expected.unitLimit = 10;
            if (number == 5) {
                expected.find(8).perUnit = 4;
                expected.requiredSettings.add(new AdmissionRequirement("unitLimit",null,null,"10"));
                expected.requiredSettings.add(new AdmissionRequirement("perUnit",8,null,"4"));
            }
            var preview = store.get(user.getId(),row.id(),false).state();
            new PlanEditor(json).apply(preview, proposal.edits(), List.of());
            assertEquals(new HashSet<>(expected.requiredSettings),new HashSet<>(preview.plan.requiredSettings));
            expected.requiredSettings = preview.plan.requiredSettings;
            assertEquals(json.writeValueAsString(expected),json.writeValueAsString(preview.plan));
            var choice = new Edit("proposal",null,proposal.id(),"accept");
            var accepted = builder.turn(user.getId(),row.id(),new Request(2,"",List.of(choice),false),s -> {});
            assertTrue(accepted.check().ready());
            assertEquals(json.writeValueAsString(expected),json.writeValueAsString(accepted.plan()));
            var undo = builder.turn(user.getId(),row.id(),new Request(3,"",null,true),s -> {});
            assertEquals(json.writeValueAsString(before.plan()),json.writeValueAsString(undo.plan()));
            Files.writeString(folder.resolve(sample+"-verified.json"),json.writeValueAsString(
                    Map.of("accepted",accepted.plan(),"undone",undo.plan())),StandardOpenOption.CREATE_NEW);
        } else {
            assertNull(result.pendingChange());
            assertTrue(turn.proposedChoices().isEmpty());
            if (number != 4) assertTrue(turn.grounded(),turn.assistant());
            if (number == 6) assertTrue(turn.assistant().contains("纸质"));
        }
        assertEquals(1,times.size());
    }
}
