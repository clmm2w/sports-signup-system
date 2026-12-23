package com.example.signupbackend.builder;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.example.signupbackend.builder.BuilderDraft.*;
import static org.junit.jupiter.api.Assertions.*;

/** A synthetic stress document. The venue directory pushes the weight table across two model inputs. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.samples.live", matches = "true")
class LiveBuilderSectionsTest extends LiveBuilderFixture {
    private static final String END = "各校在整场比赛中合计只能选派四名运动员。";
    private static final String BODY_CAP = "各校本届赛事的运动员总人数不得超过六人。";

    static byte[] document() throws Exception {
        return document(false);
    }

    static byte[] document(boolean contradictory) throws Exception {
        try (var word = new XWPFDocument(); var bytes = new ByteArrayOutputStream()) {
            String start = """
                    松汀跆拳道秋季交流赛竞赛规程
                    主办单位：松汀体育发展中心
                    比赛地点：松汀全民健身馆
                    比赛时间：2027年11月13日
                    报名自2027年10月1日开始，2027年11月3日17时30分截止。
                    本届举办个人竞技，各年龄组男女分开，每人只能报名一个体重级别。分组及名额见文末附件。
                    附件一 场馆导览图例（中英文印刷用，全部为场馆区域索引）
                    """;
            if (contradictory) start = start.replace("附件一 场馆", BODY_CAP+"\n附件一 场馆");
            start.lines().forEach(line -> word.createParagraph().createRun().setText(line));
            int prefix = start.lines().mapToInt(line -> line.length()+12).sum();
            StringBuilder guide = new StringBuilder();
            for (int x=1; x<=300; x++) {
                guide.append("松汀场馆图例 ").append(x)
                        .append(" 区。南门通往看台，北门通往服务台。")
                        .append("Entrance from the south lobby leads to spectator seating. ")
                        .append("The information desk is in the north lobby. Accessible seating is next to the lift. ");
            }
            int remaining = 45720 - prefix;
            while (remaining > 0) {
                int cost = Math.min(remaining,760);
                word.createParagraph().createRun().setText(guide.substring(0,cost-12));
                guide.delete(0,cost-12);
                remaining -= cost;
            }
            String[][] rows = {
                    {"附件二 个人竞技组别","出生日期（含首尾）","男子体重级别","女子体重级别"},
                    {"甲组","2011年1月1日至2012年12月31日","44kg、48kg、48kg+","42kg、46kg、46kg+"},
                    {"乙组","2013年1月1日至2014年12月31日","40kg、44kg、44kg+","38kg、42kg、42kg+"},
                    {"丙组","2015年1月1日至2016年12月31日","36kg、40kg、40kg+","34kg、38kg、38kg+"},
                    {"丁组","2017年1月1日至2018年12月31日","32kg、36kg、36kg+","30kg、34kg、34kg+"}
            };
            var table = word.createTable(rows.length,4);
            for (int i=0;i<rows.length;i++) for (int j=0;j<4;j++)
                table.getRow(i).getCell(j).setText(rows[i][j]);
            word.createParagraph().createRun().setText("附件三 报名人数\n" + END);
            word.write(bytes);
            return bytes.toByteArray();
        }
    }

    @Test
    @Timeout(420)
    void conflictingCapsInDifferentWindowsRequireAnExplicitChoiceBeforeAnyWrite() throws Exception {
        selectSample("annex");
        var bytes = document(true);
        Files.write(Files.createDirectories(Path.of("target","builder-live","documents")).resolve("annex.docx"),bytes);
        var file = new MockMultipartFile("file","交流赛及补充附件.docx","application/octet-stream",bytes);
        var initial = builder.analyze(user.getId(),file,"",s -> {});
        recordProposal(initial);
        assertEquals(4,times.size());
        verifyConflict(initial);
        var prepared = builder.turn(user.getId(),initial.id(),new Request(initial.revision(),"",
                List.of(Edit.set("contact","测试组委会"),Edit.set("name",initial.plan().name+suffix)),false),s -> {});
        assertThrows(IllegalArgumentException.class,() -> builder.commit(user,initial.id(),
                new EventPlanWriter.Confirmation(prepared.revision(),true,true,null),s -> {}));
        var choice = builder.turn(user.getId(),initial.id(),new Request(prepared.revision(),"根据主办方确认采用附件",
                List.of(Edit.answer("unitConflict","4")),false),s -> {});
        assertTrue(choice.check().ready(),choice.check().toString());
        long id = builder.commit(user,choice.id(),new EventPlanWriter.Confirmation(
                choice.revision(),true,true,null),s -> {}).eventId();
        assertEquals(4,events.findById(id).getMaxAthletesPerUnit());
        assertArrayEquals(bytes,store.source(user.getId(),choice.id()).bytes());
        verifyLimit(id);
        System.out.println("Annex conflict verified through 2 signups");
    }

    static void verifyConflict(BuilderDraft.View initial) {
        assertEquals("Kimi 生成 · 本地校验",initial.analysisMode());
        assertNull(initial.plan().unitLimit);
        assertTrue(initial.coverage().size()==2 && initial.coverage().stream().allMatch(s -> s.projects() && s.rules()));
        assertTrue(initial.sources().stream().anyMatch(s -> s.quote().contains("六人")));
        assertTrue(initial.sources().stream().anyMatch(s -> s.quote().contains("四名运动员")));
        var questions = initial.check().pending();
        assertEquals(1,questions.size(),questions.toString());
        assertEquals("unitConflict",questions.get(0).id());
        assertEquals(List.of("4","6"),questions.get(0).choices().stream().map(Choice::key).sorted().toList());
        verifyTable(initial);
    }

    @Test
    @Timeout(420)
    void reconstructsWeightTableAndEnforcesOnlyRosterClauseAtEndOfSecondWindow() throws Exception {
        selectSample("long");
        byte[] bytes = document();
        Path out = Files.createDirectories(Path.of("target","builder-live","documents"));
        Files.write(out.resolve("long.docx"),bytes);
        var file = new MockMultipartFile("file","松汀交流赛规程.docx","application/octet-stream",bytes);
        var initial = builder.analyze(user.getId(),file,"",step -> {});
        recordProposal(initial);
        assertEquals(4,times.size());
        verifyInitial(initial);
        var reviewed = builder.turn(user.getId(),initial.id(),new Request(initial.revision(),"",
                List.of(Edit.set("contact","测试组委会"),Edit.set("name",initial.plan().name + suffix)),false),s -> {});
        assertTrue(reviewed.check().ready(),reviewed.check().toString());
        long id = builder.commit(user,initial.id(),new EventPlanWriter.Confirmation(
                reviewed.revision(),true,true,null),s -> {}).eventId();
        assertEquals(24,countItems(id));
        assertEquals(4,events.findById(id).getMaxAthletesPerUnit());
        assertArrayEquals(bytes,store.source(user.getId(),initial.id()).bytes());
        verifyLimit(id);
        System.out.println("Long table verified through 2 signups");
    }

    private void verifyLimit(long id) {
        new BuilderSignupFixture(jdbc,signups,id) {
            void exercise() {
                openTestWindow();
                for (int count : List.of(4,5)) {
                    unit();
                    add(1,"甲组","44kg",1,athlete("男","2011-01-01"));
                    for (int i=1;i<count;i++) add(1,"丁组","34kg+",1,athlete("女","2018-12-31"));
                    if (count==4) accept(); else reject("本场比赛每单位最多可报 4");
                }
            }
        }.exercise();
    }

    static void verifyInitial(BuilderDraft.View initial) {
        assertEquals("Kimi 生成 · 本地校验",initial.analysisMode());
        assertEquals(4,initial.plan().unitLimit);
        assertTrue(initial.sources().stream().anyMatch(s -> s.quote().contains("四名运动员")));
        verifyTable(initial);
    }

    private static void verifyTable(BuilderDraft.View initial) {
        assertEquals(24,initial.plan().count());
        assertEquals("2027-11-03T17:30",initial.plan().signupEnd);
        var project = initial.plan().find(1);
        assertEquals(4,project.groups.size());
        for (int i=0;i<4;i++) {
            var group = project.find("甲乙丙丁".charAt(i) + "组");
            assertEquals((2011+i*2)+"-01-01",group.start);
            assertEquals((2012+i*2)+"-12-31",group.end);
            assertEquals(List.of((44-i*4)+"kg",(48-i*4)+"kg",(48-i*4)+"kg+"),group.male);
            assertEquals(List.of((42-i*4)+"kg",(46-i*4)+"kg",(46-i*4)+"kg+"),group.female);
        }
    }
}
