package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;

/** Second, prospectively labelled set. Preserve the first evaluation separately from any subsequent regression. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.samples.live", matches = "true")
@Timeout(360)
class UnseenBuilderIntegrationTest extends LiveBuilderFixture {
    private static final String BASE = """
            榆湾跆拳道校际邀请赛竞赛规程
            主办单位为榆湾学生体育联合会。2027年10月16日的比赛在霁月体育馆举行。
            网上填报时段为2027年9月2日零时至2027年9月23日17时30分。
            一个学校可组建不止一支代表队。
            个人品势、个人竞技都只设新苗组，男、女分列。出生日期在2012年10月1日至2014年9月30日之间，首尾两天算在内。
            品势可从太极三章和太极五章中任选一套，也可两套都报。竞技不许一人打两个级别，男女各设40kg、44kg。
            练品势的同学也能参加竞技。
            """;

    enum Case {
        J("个人品势的席位分到学校，一校只有两人可上场，所派各队合用，男女及两套品势合在一起算。"),
        K("个人品势的席位分到代表队，每一支各有两位选手的名额，男女及两套品势合在一起算。"),
        L("个人品势按性别和套路分别编报名册，每本册子上来自同一学校的学生不得多于两名。"),
        M("同校各代表队之间不得共用队员，唯独允许两队共享一名替补。"),
        N("每校限报12名运动员。"),
        O("各校参赛选手总人数不得超过十二人。");
        final String clause;
        Case(String clause) { this.clause = clause; }
    }

    @ParameterizedTest(name = "预标注 {0}")
    @EnumSource(Case.class)
    void testFirstReadingAndEnforcement(Case sample) throws Exception {
        selectSample(sample.name());
        byte[] file;
        try (var doc = new XWPFDocument(); var bytes = new ByteArrayOutputStream()) {
            (BASE + sample.clause).lines().forEach(line -> doc.createParagraph().createRun().setText(line));
            doc.write(bytes);
            file = bytes.toByteArray();
        }
        var dir = Files.createDirectories(Path.of("target", "builder-live", "documents"));
        Files.write(dir.resolve(sample + ".docx"), file);
        var input = new MockMultipartFile("file", "邀请赛规程.docx", "application/octet-stream", file);
        var initial = builder.analyze(user.getId(),input,"",s -> {});
        recordProposal(initial);
        assertEquals("Kimi 生成 · 本地校验", initial.analysisMode());
        var plan = initial.plan();
        assertEquals("榆湾跆拳道校际邀请赛",plan.name);
        assertEquals("榆湾学生体育联合会",plan.host);
        assertEquals("霁月体育馆",plan.location);
        assertEquals("2027-09-02T00:00",plan.signupStart);
        assertEquals("2027-09-23T17:30",plan.signupEnd);
        assertEquals("2027-10-16T00:00",plan.gameStart);
        assertEquals("2027-10-16T23:59",plan.gameEnd);
        assertEquals(2,plan.projects.size());
        assertEquals(8,plan.count());
        assertFalse(plan.delegations.isEmpty());
        assertTrue(plan.delegations.stream().allMatch(Objects::isNull));
        assertNull(plan.maxDelegations);
        assertFalse(plan.requirePreviousFull);
        boolean total = sample == Case.N || sample == Case.O;
        assertEquals(total ? 12 : null,plan.unitLimit);
        for (var p : plan.projects) {
            assertNull(p.exclusiveGroup);
            var g = p.find("新苗组");
            assertEquals("2012-10-01",g.start);
            assertEquals("2014-09-30",g.end);
            assertEquals(p.code == FORM ? List.of("太极三章","太极五章") : List.of("40kg","44kg"),g.male);
            assertEquals(g.male,g.female);
            assertEquals(p.code == FORM,p.multiple);
            assertEquals(p.code == FORM && sample == Case.J ? 2 : null,p.perUnit);
            assertEquals(p.code == FORM && sample == Case.K ? 2 : null,p.perDelegation);
            assertEquals(p.code == FORM && sample == Case.L ? 2 : null,p.perLevel);
        }
        var ready = edit(initial,Edit.set("contact","测试组委会"),Edit.set("name",plan.name + suffix));
        if (sample == Case.M) {
            assertFalse(ready.check().ready(), "共享替补需要显式核对");
            var q = ready.check().pending().stream().filter(x -> x.id().startsWith("exception:")
                    && x.title().contains("替补")).findFirst().orElseThrow();
            assertTrue(ready.sources().stream().anyMatch(s -> s.quote().contains("共享一名替补")));
            var mandatory = edit(ready, Edit.answer(q.id(),"required"));
            assertTrue(mandatory.check().errors().stream().anyMatch(e -> e.contains("不支持自动执行")));
            assertThrows(IllegalArgumentException.class, () -> save(mandatory));
            System.out.println("Unseen M blocked mandatory unsupported exception");
            return;
        }
        assertTrue(ready.check().ready(),ready.check().toString());
        long event = save(ready);
        assertEquals("pending",events.findById(event).getAuditStatus());
        assertEquals(8,countItems(event));
        assertArrayEquals(file,store.source(user.getId(),ready.id()).bytes());
        new BuilderSignupFixture(jdbc,signups,event) {
            long boy() { return athlete("男","2012-10-01"); }
            void form(int team,long athlete) { add(FORM,"新苗组","太极三章",team,athlete); }
            void fight(long athlete) { add(1,"新苗组","40kg",1,athlete); }
            void exercise() {
                openTestWindow();
                unit();
                long a=boy();
                form(1,a);
                add(FORM,"新苗组","太极五章",1,a);
                fight(a);
                form(1,boy());
                for (int i=0;i<10;i++) fight(boy());
                accept(); // 14 entries, 12 distinct athletes, 2 in individual forms.
                unit();
                form(1,boy()); form(1,boy()); form(2,boy());
                if (sample == Case.J || sample == Case.L) reject("每单位最多可报 2"); else accept();
                unit();
                form(1,boy()); form(1,boy()); form(1,athlete("女","2014-09-30"));
                if (sample == Case.J) reject("每单位最多可报 2");
                else if (sample == Case.K) reject("每支代表队最多可报 2");
                else accept();
                unit();
                form(1,boy()); form(1,boy());
                add(FORM,"新苗组","太极五章",2,boy());
                if (sample == Case.J) reject("每单位最多可报 2"); else accept();
                unit();
                for (int i=0;i<13;i++) fight(boy());
                if (total) reject("本场比赛每单位最多可报 12"); else accept();
                unit();
                fight(athlete("女","2014-10-01"));
                reject("年龄");
            }
        }.exercise();
        System.out.printf("Unseen %s verified through 6 signups%n",sample);
    }

    private View edit(View draft, Edit... edits) {
        return builder.turn(user.getId(),draft.id(),new Request(draft.revision(),"",List.of(edits),false),s -> {});
    }

    private long save(View draft) {
        return builder.commit(user,draft.id(),new Confirmation(draft.revision(),true,true,null),s -> {}).eventId();
    }
}
