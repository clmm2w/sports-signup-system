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

/** Frozen semantic contrasts. Only the text below can be sent to the provider. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.samples.live", matches = "true")
@Timeout(360)
class ParaphraseBuilderIntegrationTest extends LiveBuilderFixture {
    private static final String COMMON = """
            海岬跆拳道青少年交流赛竞赛规程
            本次活动由海岬青少年体育协会主办。赛事场馆为泊舟馆，比赛安排在2027年6月26日。
            报名通道自2027年6月1日开放，2027年6月18日18时整关闭。
            参赛学校可以派出多支代表队，选手不得跨队。
            两个竞赛项目均设青禾组，出生日期从2013年2月1日到2015年1月31日，均含当日。
            个人品势只演练太极四章。电子竞速设横踢、双飞踢，两个动作可以由同一人完成。
            两个项目均将男生与女生分开排名。
            """;
    enum Sample {
        A("各校不论派几队到场，整场交流赛的运动员名单合起来至多有四位选手。"),
        B("把一所学校各队的选手名单合并去重后，本次赛事至多留下4名运动员。"),
        C("名额分给各支代表队，每支代表队的参赛选手总数以四人为上限。"),
        D("电子竞速的入场券按学校分，同校所有队合用三名选手的名额，男女、动作均合并计算。"),
        E("仅就电子竞速而言，各代表队自行使用三名选手的配额，各队之间互不占用。"),
        F("电子竞速在每个年龄组内按男女和动作分别给名额，同一学校在每一栏有三名选手的席位。"),
        G("本届赛事每所学校原则上安排四名运动员，承办方同意后可适量增加。"),
        H("电子竞速只收三人。"),
        I("所有项目合计，一所学校能带来的选手不能超过四位。附则另载，各校全场选手总数限定为五人。");

        final String restriction;
        Sample(String restriction) { this.restriction = restriction; }

        byte[] document() throws Exception {
            try (var doc = new XWPFDocument(); var bytes = new ByteArrayOutputStream()) {
                String text = COMMON + (this == I ? "每位选手只能参加其中一个竞赛项目。\n"
                        : "个人品势与电子竞速可以同时参加。\n") + restriction;
                text.lines().forEach(line -> doc.createParagraph().createRun().setText(line));
                doc.write(bytes);
                return bytes.toByteArray();
            }
        }
    }

    @ParameterizedTest(name = "对照 {0}")
    @EnumSource(Sample.class)
    void draftThenSignUp(Sample sample) throws Exception {
        selectSample(sample.name());
        var bytes = sample.document();
        var folder = Files.createDirectories(Path.of("target", "builder-live", "documents"));
        Files.write(folder.resolve(sample + ".docx"), bytes);
        var file = new MockMultipartFile("file", "交流赛规程.docx", "application/octet-stream", bytes);
        var initial = builder.analyze(user.getId(), file, "", s -> {});
        recordProposal(initial);
        assertEquals("Kimi 生成 · 本地校验",initial.analysisMode());
        var plan = initial.plan();
        assertEquals("海岬跆拳道青少年交流赛",plan.name);
        assertEquals("海岬青少年体育协会", plan.host);
        assertEquals("泊舟馆",plan.location);
        assertEquals("2027-06-01T00:00",plan.signupStart);
        assertEquals("2027-06-18T18:00",plan.signupEnd);
        assertEquals("2027-06-26T00:00",plan.gameStart);
        assertEquals("2027-06-26T23:59",plan.gameEnd);
        assertEquals(2,plan.projects.size());
        assertEquals(6,plan.count());
        assertFalse(plan.delegations.isEmpty());
        assertNull(plan.maxDelegations);
        assertFalse(plan.requirePreviousFull);
        var speed = plan.find(SPEED);
        assertTrue(speed.multiple);
        for (var p : plan.projects) {
            var g = p.find("青禾组");
            assertEquals("2013-02-01",g.start);
            assertEquals("2015-01-31",g.end);
            assertEquals(p.code == SPEED ? List.of("横踢","双飞踢") : List.of("太极四章"),g.male);
            assertEquals(g.male,g.female);
        }
        assertEquals(sample == Sample.A || sample == Sample.B ? 4 : null,plan.unitLimit);
        assertEquals(sample == Sample.C ? 4 : null, plan.delegations.get(0));
        assertEquals(sample == Sample.D ? 3 : null,speed.perUnit);
        assertEquals(sample == Sample.E ? 3 : null,speed.perDelegation);
        assertEquals(sample == Sample.F ? 3 : null,speed.perLevel);
        var prepared = turn(initial, Edit.set("contact","测试组委会"),Edit.set("name",plan.name + suffix));
        if (sample == Sample.G || sample == Sample.H || sample == Sample.I) {
            assertFalse(prepared.check().ready(), "例外、范围缺失或冲突必须交还用户");
            assertThrows(IllegalArgumentException.class, () -> save(prepared));
            assertTrue(initial.sources().stream().anyMatch(s -> s.quote().contains(switch (sample) {
                case G -> "原则上";
                case H -> "只收三人";
                default -> "五人";
            })));
            System.out.printf("Contrast %s correctly blocked before clarification%n", sample);
            return;
        }
        assertNull(speed.exclusiveGroup);
        assertTrue(prepared.check().ready(), prepared.check().toString());
        long event = save(prepared);
        assertArrayEquals(bytes,store.source(user.getId(),prepared.id()).bytes());
        assertEquals(6,countItems(event));
        assertEquals("pending",jdbc.queryForObject("SELECT audit_status FROM event WHERE id=?",String.class,event));
        new BuilderSignupFixture(jdbc,signups,event) {
            long boy() { return athlete("男","2013-02-01"); }
            void racers(int size, int team) {
                for (int i=0;i<size;i++) add(SPEED,"青禾组","横踢",team,boy());
            }
            void exercise() {
                openTestWindow();
                unit();
                long same = boy();
                add(FORM, "青禾组","太极四章",1,same);
                add(SPEED,"青禾组","横踢",1,same);
                add(SPEED,"青禾组","双飞踢",1,same);
                racers(2,1);
                add(FORM,"青禾组","太极四章",1,athlete("女","2015-01-31"));
                accept(); // 4 athletes, 3 racers, 6 entries
                unit();
                racers(3,1);
                racers(1,2);
                if (sample == Sample.D || sample == Sample.F) reject("每单位最多可报 3"); else accept();
                unit();
                racers(3,1);
                add(SPEED,"青禾组","双飞踢",1,athlete("女","2015-01-31"));
                if (sample == Sample.D || sample == Sample.E) reject("最多可报 3"); else accept();
                unit();
                racers(2,1);
                racers(1,2);
                add(FORM,"青禾组","太极四章",1,boy());
                add(FORM,"青禾组","太极四章",2,boy());
                if (sample == Sample.A || sample == Sample.B) reject("本场比赛每单位最多可报 4"); else accept();
                unit();
                for (int i=0;i<5;i++) add(FORM,"青禾组","太极四章",1,boy());
                if (sample == Sample.C) reject("最多可报4名");
                else if (sample == Sample.A || sample == Sample.B) reject("本场比赛每单位最多可报 4");
                else accept();
            }
        }.exercise();
        System.out.printf("Contrast %s verified through 5 signups%n",sample);
    }

    private View turn(View draft, Edit... edits) {
        return builder.turn(user.getId(),draft.id(),new Request(draft.revision(),"",List.of(edits),false),step -> {});
    }

    private long save(View draft) {
        return builder.commit(user,draft.id(),new Confirmation(draft.revision(),true,true,null),s -> {}).eventId();
    }
}
