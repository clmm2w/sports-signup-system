package com.example.signupbackend.builder;

import com.example.signupbackend.service.EventRegulationDocumentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** Reads local originals when present. No remote file requests or account needed. */
class RegulationSamplesTest {
    private BuilderDraft parse(String property) throws Exception {
        Path file = Path.of(System.getProperty(property));
        var blocks = new EventRegulationDocumentService(null).extractDraft(file.getFileName().toString(), Files.readAllBytes(file));
        return LegacyRegulationFixture.read(blocks, LocalDate.of(2026, 12, 18));
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.qiantang", matches = ".+")
    void qianTang() throws Exception {
        var d = parse("builder.qiantang");
        var p = d.plan;
        assertAll(
            () -> assertEquals("“奔跑吧·少年”2026年钱塘区青少年（儿童）跆拳道公开赛", p.name),
            () -> assertEquals("杭州市钱塘区体育总会", p.host),
            () -> assertEquals("钱塘区轮滑馆", p.location),
            () -> assertEquals("2027-01-02T00:00", p.gameStart),
            () -> assertEquals("2027-01-03T23:59", p.gameEnd),
            () -> assertEquals("2026-12-25T23:59", p.signupEnd),
            () -> assertEquals(11, p.contact.length()),
            () -> assertEquals(2, p.projects.size()),
            () -> assertEquals(116, p.find(1).count()),
            () -> assertEquals(42, p.find(8).count()),
            () -> assertEquals(3, p.find(1).perLevel),
            () -> assertNull(p.find(8).perLevel),
            () -> assertEquals("2012-09-01", p.find(1).groups.get(0).start),
            () -> assertEquals("2021-08-31", p.find(8).groups.get(6).end),
            () -> assertEquals("66kg+", p.find(1).groups.get(0).male.get(7)),
            () -> assertTrue(d.questions.isEmpty()),
            () -> assertTrue(d.unsupported.isEmpty()));
        assertWeights(p.find(1), """
                40 43 46 50 55 60 66 / 38 41 44 48 53 58 63
                30 33 36 39 42 46 50 54 / 28 31 34 37 40 43 46 50
                26 28 30 32 35 38 41 44 / 24 26 28 30 32 35 38 41
                23 25 27 30 33 36 39 43 / 22 24 26 28 30 32 35 38
                22 24 26 28 30 32 35 / 20 22 24 26 28 30 33
                20 22 24 26 28 30 32 / 18 20 22 24 26 28 30
                18 20 22 24 26 28 / 16 18 20 22 24 26
                """);
        var starts = List.of(2012,2014,2016,2017,2018,2019,2020,2021);
        for (int i = 0; i < 7; i++) {
            var form = p.find(8).groups.get(i);
            assertEquals(List.of("初级","中级","高级"),form.male);
            assertEquals(form.male,form.female);
            for (var project : p.projects) {
                var g = project.groups.get(i);
                assertEquals(starts.get(i)+"-09-01",g.start);
                assertEquals(starts.get(i+1)+"-08-31",g.end);
            }
        }
        assertTrue(d.suggestions.stream().anyMatch(s -> s.contains("2026 年") && s.contains("2027 年")));
        assertTrue(d.manual.stream().anyMatch(s -> s.contains("领队1人、教练2人、队医1人")));
        assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("并级") && s.quote().contains("取消")));
        var rounds = RegulationSearch.find(d.passages,"比赛是几局？");
        assertTrue(rounds.stream().anyMatch(s -> s.quote().contains("每局") && s.location().contains("5")));
        assertTrue(rounds.stream().noneMatch(s -> s.quote().contains("弃权")));
        assertTrue(new PlanValidator().check(d, BuilderWorkflowTest.CAPS).ready());
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.lishui", matches = ".+")
    void liShui() throws Exception {
        var d = parse("builder.lishui");
        var p = d.plan;
        assertAll(
            () -> assertEquals("2027年首届两岸（丽水）跆拳道精英赛", p.name),
            () -> assertEquals("丽水学院体育馆", p.location),
            () -> assertEquals("2027-01-25T00:00", p.gameStart),
            () -> assertEquals("2027-01-27T23:59", p.gameEnd),
            () -> assertEquals("2026-12-31T23:59", p.signupEnd),
            () -> assertEquals(11, p.contact.length()),
            () -> assertEquals(List.of(30,30), p.delegations),
            () -> assertTrue(d.manual.stream().anyMatch(s -> s.contains("报满再开二队"))),
            () -> assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("代表队限额") && s.quote().contains("不得超过30人"))),
            () -> assertEquals(4, p.projects.size()),
            () -> assertEquals(138, p.find(1).count()),
            () -> assertEquals(16, p.find(8).count()),
            () -> assertEquals(6, p.find(9).count()),
            () -> assertEquals(3, p.find(9).members),
            () -> assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("超重减员") && s.quote().contains("减少一名"))),
            () -> assertTrue(d.manual.stream().anyMatch(s -> s.contains("减员参赛"))),
            () -> assertEquals(20, p.find(15).count()),
            () -> assertEquals("2012-01-01", p.find(8).groups.get(1).start),
            () -> assertEquals("2012-12-31", p.find(15).groups.get(0).end),
            () -> assertEquals("太极5章", p.find(8).groups.get(0).male.get(0)),
            () -> assertTrue(p.find(9).groups.get(2).female.get(0).contains("84kg")),
            () -> assertEquals("5.5", p.find(1).points.get(2).toString()),
            () -> assertTrue(p.projects.stream().allMatch(project -> project.points.size() == 8)),
            () -> assertEquals(5, d.questions.size()),
            () -> assertTrue(d.unsupported.isEmpty()));
        assertWeights(p.find(1), """
                48 53 56 60 68 / 42 46 52 58 64
                42 45 50 55 68 / 40 44 48 55 60
                33 36 39 42 45 48 51 54 57 60 / 30 33 36 39 42 45 48 51 54 57
                24 26 28 30 32 34 36 38 40 42 44 / 22 24 26 28 30 32 34 36 38 40 42
                22 24 26 28 30 32 34 36 38 40 / 20 22 24 26 28 30 32 34 36 38
                22 24 26 28 30 32 34 36 / 20 22 24 26 28 30 32 34
                18 22 24 26 28 30 / 20 22 24 26 28 30
                18 20 22 24 26 28 / 18 20 22 24 26 28
                """);
        var starts = List.of(1900,2012,2014,2016,2018,2019,2020,2021);
        var forms = List.of(5,4,3,2,2,1,1,1);
        for (int i = 0; i < 8; i++) {
            var form = p.find(8).groups.get(i);
            assertEquals(List.of("太极"+forms.get(i)+"章"),form.male);
            assertEquals(form.male,form.female);
            for (int code : List.of(1,8)) {
                var g = p.find(code).groups.get(i);
                assertEquals(starts.get(i)+"-01-01",g.start);
                assertEquals(i == 7 ? "2027-01-25" : (starts.get(i+1)-1)+"-12-31",g.end);
            }
        }
        for (int i = 0; i < 5; i++) {
            var speed = p.find(15).groups.get(i);
            assertEquals(List.of("横踢","双飞踢"),speed.male);
            assertEquals(speed.male,speed.female);
            assertEquals((2011+2*i)+"-01-01",speed.start);
            assertEquals((2012+2*i)+"-12-31",speed.end);
        }
        for (int i = 0; i < 3; i++) {
            var teams = p.find(9).groups.get(i);
            assertEquals((2012+2*i)+"-01-01",teams.start);
            assertEquals((2013+2*i)+"-12-31",teams.end);
            assertTrue(teams.male.get(0).endsWith("≤"+List.of(150,111,90).get(i)+"kg"));
            assertTrue(teams.female.get(0).endsWith("≤"+List.of(147,117,84).get(i)+"kg"));
        }
        assertEquals("[9, 7, 5.5, 5.5, 2.5, 2.5, 2.5, 2.5]", p.find(1).points.toString());
        assertEquals(p.find(1).points,p.find(15).points);
        assertEquals("[9, 7, 6, 5, 4, 3, 2, 1]",p.find(8).points.toString());
        assertEquals("[16, 12, 10, 10, 5, 5, 5, 5]",p.find(9).points.toString());
        assertFalse(new PlanValidator().check(d, BuilderWorkflowTest.CAPS).ready());
    }

    /** Each row describes both sexes including the last open-ended division. */
    private void assertWeights(EventPlan.Project project, String text) {
        var rows = text.lines().toList();
        assertEquals(rows.size(), project.groups.size());
        for (int row = 0; row < rows.size(); row++) {
            var g = project.groups.get(row);
            assertTrue(g.name.startsWith((char)('A'+row)+"组"));
            String[] sexes = rows.get(row).split(" / ");
            for (int sex = 0; sex < 2; sex++) {
                var weights = Arrays.stream(sexes[sex].split(" ")).map(w -> w+"kg")
                        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
                weights.add(weights.get(weights.size()-1)+"+");
                assertEquals(weights,sex == 0 ? g.male : g.female, g.name);
            }
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.delta", matches = ".+")
    void yangtzeDelta() throws Exception {
        var d = parse("builder.delta");
        var p = d.plan;
        assertEquals("海盐竞技体育中心", p.location);
        assertEquals("2026-12-25T00:00", p.gameStart);
        assertEquals("2026-12-27T23:59", p.gameEnd);
        assertEquals("2026-12-15T23:59", p.signupEnd);
        assertEquals(List.of(60, 60, 60), p.delegations);
        assertEquals(98, p.find(1).count());
        assertEquals(44, p.find(8).count());
        assertEquals(List.of("入门"), p.find(8).find("G组").male);
        assertEquals(List.of("初级","中级","高级","精英"), p.find(8).find("E组").female);
        for (int code : List.of(10, 11)) {
            assertEquals(6, p.find(code).count());
            assertEquals(8, p.find(code).points.size());
            assertEquals(List.of("预赛高丽/决赛太白"), p.find(code).find("A组").shared);
        }
        assertNull(p.find(11).members);
        assertTrue(d.activeQuestions().stream().map(BuilderDraft.Question::id).toList()
                .containsAll(List.of("calendarYear", "boundary", "deadline", "formLevels", "formAges", "teamFormGender")));
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.ouhai", matches = ".+")
    void ouhai() throws Exception {
        var d = parse("builder.ouhai");
        var p = d.plan;
        assertEquals("温州市学生实践学校", p.location);
        assertEquals("2026-08-15T00:00", p.gameStart);
        assertEquals("2026-08-16T23:59", p.gameEnd);
        assertEquals("2026-08-02T23:59", p.signupEnd);
        assertEquals(84, p.find(1).count());
        assertEquals(8, p.find(8).count());
        assertEquals(4, p.find(10).count());
        assertEquals(4, p.find(11).count());
        assertTrue(d.activeQuestions().stream().anyMatch(q -> q.id().equals("outside:亲子品势")));
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.hangzhou", matches = ".+")
    void hangzhou() throws Exception {
        var d = parse("builder.hangzhou");
        var p = d.plan;
        assertEquals(1, d.passages.stream().filter(b -> b.text().equals("报名请扫二维码")
                && b.location().contains("文本框")).count());
        assertEquals("浙江理工大学下沙校区体育馆", p.location);
        assertEquals("2026-07-31T00:00", p.gameStart);
        assertEquals("2026-08-02T23:59", p.gameEnd);
        assertEquals("2026-07-20T20:00", p.signupEnd);
        assertEquals(Arrays.asList(40, null), p.delegations);
        assertEquals(251, p.count());
        assertOpenWeights(p.find(1), "2009-12-31", """
                18 20 22 24 27 30 / 19 21 23 26 29
                18 20 22 25 / 18 20 22
                """);
        assertEquals(72, p.find(8).count());
        assertEquals(List.of("格挡术", "太极1章", "太极2章"), p.find(8).find("幼儿组").female);
        assertEquals("2019-12-31", p.find(8).find("儿童组").end);
        assertEquals(13, p.find(10).count());
        assertEquals(List.of("太极3章", "太极5章"), p.find(10).find("少儿甲组").shared);
        assertEquals(26, p.find(11).count());
        assertEquals(3, p.find(11).members);
        assertEquals("2013-09-01", p.find(11).find("小学社团A组").start);
        assertEquals(16, p.find(12).count());
        assertEquals(List.of("正拳","手刀"), p.find(12).find("儿童组").male);
        assertEquals(2, p.find(13).count());
        assertEquals(8, p.find(15).count());
        assertEquals(List.of("前踢"), p.find(15).find("幼儿组").female);
        assertTrue(d.activeQuestions().stream().anyMatch(q -> q.id().equals("formMonth")));
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.quzhou", matches = ".+")
    void quzhou() throws Exception {
        var d = parse("builder.quzhou");
        var p = d.plan;
        assertEquals("衢州市衢江区体育馆", p.location);
        assertEquals("2026-08-21T00:00", p.gameStart);
        assertEquals("2026-08-23T23:59", p.gameEnd);
        assertEquals("2026-08-07T23:59", p.signupEnd);
        assertEquals(List.of(30,30,30), p.delegations);
        assertOpenWeights(p.find(1), "2008-12-31", """
                18 20 22 24 27 / 18 20 22 24 26
                18 20 22 25 / 18 20 22 24
                """);
        var belts = List.of("黄带·太极二章","绿带·太极三章","蓝带·太极五章","红带·太极七章",
                "品位·高丽","段位·金刚","高段·太白","平原");
        for (var key : List.of("青年组","A组","B组","C组","D组","E组")) {
            assertEquals(belts, p.find(8).find(key).male);
            assertEquals(belts, p.find(8).find(key).female);
            assertEquals(belts, p.find(10).find(key).shared);
            assertEquals(belts, p.find(11).find(key).shared);
        }
        assertEquals(List.of("太极一章"), p.find(10).find("F组").shared);
        assertEquals("2019-01-01", p.find(8).find("F组").start);
        assertEquals(310, p.count());
        assertTrue(d.activeQuestions().stream().map(BuilderDraft.Question::id).toList()
                .containsAll(List.of("blankBelt", "beltScope", "deadline", "boundary")));
    }

    private void assertOpenWeights(EventPlan.Project fight, String youthEnd, String lastRows) {
        assertEquals(114, fight.count());
        var youth = fight.find("青年组");
        assertEquals(youthEnd, youth.end);
        assertEquals(List.of("58kg","68kg","80kg"), youth.male);
        assertEquals(List.of("49kg","57kg","67kg"), youth.female);
        var letters = new EventPlan.Project();
        letters.groups = fight.groups.subList(1, fight.groups.size());
        assertWeights(letters, """
                55 60 66 73 / 48 53 60
                42 46 50 55 60 65 / 44 48 52 56 60
                28 31 34 37 41 45 49 54 / 26 29 32 35 39 43 47 52
                24 26 28 30 32 35 38 41 44 / 22 24 26 28 30 33 36 40
                22 24 26 29 32 35 / 21 23 25 28 32
                20 22 24 26 29 32 / 19 21 23 26 29 32
                """ + lastRows);
    }
}
