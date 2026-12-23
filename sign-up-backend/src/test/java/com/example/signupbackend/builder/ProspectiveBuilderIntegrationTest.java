package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.builder.ProspectiveBuilderCases.Case;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static com.example.signupbackend.builder.ProspectiveControlIntegrationTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** The model receives only the document and the current question. Assess the initial state before any correction. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.samples.live", matches = "true")
@Timeout(420)
class ProspectiveBuilderIntegrationTest extends LiveBuilderFixture {
    private static final Path RESULTS = Path.of("target", "builder-live");
    static List<Case> inputs() { return ProspectiveBuilderCases.ALL; }

    private View analyze(byte[] bytes) throws Exception {
        Files.write(Files.createDirectories(RESULTS.resolve("documents")).resolve(sample + ".docx"), bytes);
        var input = new MockMultipartFile("file","竞赛规程.docx", "application/octet-stream", bytes);
        var initial = builder.analyze(user.getId(),input,"",s -> {});
        recordProposal(initial);
        return initial;
    }

    @ParameterizedTest(name="独立规程 {index}")
    @MethodSource("inputs")
    void firstDraftQuestionThenRegistration(Case test) throws Exception {
        selectSample(test.key());
        var bytes = file(test.document());
        var initial = analyze(bytes);
        var original = json.writeValueAsString(initial.plan());
        var asked = message(initial,test.question());
        var turn = asked.history().get(asked.history().size()-1);
        Files.writeString(RESULTS.resolve(sample+".json"),json.writeValueAsString(Map.of(
                "question",turn.user(),"answer",turn.assistant(),"steps",turn.steps(),"source",modelAnswered(turn) ? "Kimi":"本地或校验拒绝",
                "modelMs",times,"changes",turn.changes())));
        assertAll("独立评分",
                () -> verifyInitial(test,initial),
                () -> assertEquals(original,json.writeValueAsString(asked.plan()),"追问不应修改配置"),
                () -> assertNull(asked.pendingChange(),"追问不能提出修改"),
                () -> assertTrue(turn.changes().isEmpty()),
                () -> assertTrue(modelAnswered(turn), turn.steps().toString()),
                () -> assertFalse(turn.assistant().isBlank()));
        var prepared = message(asked,"补充测试联系信息并区分重名", Edit.set("name",test.name()+suffix),Edit.set("contact","测试组委会"));
        if (!test.uncertainty().isEmpty()) {
            var unresolved = prepared;
            assertFalse(unresolved.check().ready());
            assertThrows(IllegalArgumentException.class,() -> save(unresolved));
            String question = unresolved.check().pending().get(0).id();
            if (test.key().equals("R")) {
                var mandatory = message(unresolved,"要求自动处理", Edit.answer(question,"required"));
                assertTrue(mandatory.check().errors().stream().anyMatch(e -> e.contains("不支持自动执行")));
                assertThrows(IllegalArgumentException.class,() -> save(mandatory));
                prepared = message(mandatory,"改为人工核对",Edit.answer(question,"manual"));
            } else prepared = message(unresolved,"核对限额", Edit.answer(question,test.key().equals("S") ? "level" : "7"));
        }
        assertTrue(prepared.check().ready(),prepared.check().toString());
        var saved = save(prepared);
        assertEquals(saved,save(prepared));
        assertEquals(saved,builder.load(user.getId(),prepared.id()).eventId());
        assertEquals(prepared.plan().entryPolicy(),events.findById(saved).entryPolicy());
        assertEquals("pending",events.findById(saved).getAuditStatus());
        assertEquals(prepared.plan().count(),countItems(saved));
        assertArrayEquals(bytes,store.source(user.getId(),prepared.id()).bytes());
        var probes = new ProspectiveSignupChecks(jdbc,signups,saved,test);
        try {
            probes.verify();
        } finally {
            Files.writeString(RESULTS.resolve(sample+"-attempts.json"),json.writeValueAsString(probes.results));
        }
        Files.writeString(RESULTS.resolve(sample+"-verified.json"),json.writeValueAsString(Map.of(
                "plan",prepared.plan(),"attempts",probes.results,"modelMs",times)));
    }

    static void verifyInitial(Case test, View initial) {
        var plan = initial.plan();
        assertEquals("Kimi 生成 · 本地校验",initial.analysisMode());
        assertFalse(initial.coverage().isEmpty());
        assertTrue(initial.coverage().stream().allMatch(row -> row.projects() && row.rules()));
        assertEquals(test.name(),plan.name);
        assertEquals(test.host(),plan.host);
        assertEquals(test.place(),plan.location);
        assertEquals(test.open(),plan.signupStart);
        assertEquals(test.close(),plan.signupEnd);
        assertEquals(test.game()+"T00:00",plan.gameStart);
        assertEquals(test.finish()+"T23:59",plan.gameEnd);
        assertTrue(plan.contact.isEmpty() && plan.answers.isEmpty() && plan.exclusions.isEmpty());
        assertEquals(test.unit(),plan.unitLimit);
        assertEquals(test.teams(),plan.delegations);
        assertEquals(test.maxTeams(),plan.maxDelegations);
        assertEquals(test.full(),plan.requirePreviousFull);
        assertEquals(test.projects().size(),plan.projects.size());
        var exclusive = plan.projects.stream().map(p -> p.exclusiveGroup).filter(Objects::nonNull).toList();
        if (test.exclusive()) {
            assertEquals(plan.projects.size(),exclusive.size());
            assertEquals(1,new HashSet<>(exclusive).size());
        } else assertTrue(exclusive.isEmpty());
        for (var expected : test.projects()) {
            var p = plan.find(expected.code());
            assertEquals(expected.multiple(),p.multiple);
            assertEquals(expected.unit(),p.perUnit);
            assertEquals(expected.team(),p.perDelegation);
            assertEquals(expected.level(),p.perLevel);
            assertEquals(expected.memberOnce(),plan.byMember(p));
            assertEquals(values(expected.scores()),p.points.stream().map(BigDecimal::stripTrailingZeros)
                    .map(BigDecimal::toPlainString).toList());
            assertEquals(1,p.groups.size());
            var g = p.find(expected.group());
            assertEquals(expected.from(),g.start);
            assertEquals(expected.to(),g.end);
            assertEquals(values(expected.male()),g.male);
            assertEquals(values(expected.female()),g.female);
            assertEquals(values(expected.shared()),g.shared);
            assertNull(g.maleTeams);
            assertNull(g.femaleTeams);
        }
        var pending = initial.check().pending();
        assertEquals(List.of("请补充联系方式。"),initial.check().errors());
        assertEquals(test.uncertainty().isEmpty() ? 0 : 1,pending.size(),pending.toString());
        if (!test.uncertainty().isEmpty()) {
            var q = pending.get(0);
            if (test.key().equals("R")) assertTrue(q.id().startsWith("exception:"));
            else assertEquals(test.uncertainty(),questionType(q.id()));
            var keys = q.choices().stream().map(Choice::key).collect(Collectors.toSet());
            if (test.key().equals("S")) assertTrue(keys.containsAll(List.of("team","level","unit")));
            if (test.key().equals("T")) {
                assertEquals(Set.of("7","8"),keys);
                for (var numeral : List.of("七","八")) assertTrue(initial.sources().stream()
                        .anyMatch(source -> source.quote().contains(numeral+"名") || source.quote().contains(numeral+"人")));
            }
        }
        String notes = String.join("",initial.manual());
        if (test.key().equals("R")) assertTrue(notes.contains("签字"));
        if (test.key().equals("U")) assertTrue(notes.contains("证件原件") && notes.contains("裁判"));
        if (test.key().equals("V")) assertTrue(notes.contains("领队") && notes.contains("教练"));
    }

    @Test
    void unsupportedSportMustStayBlocked() throws Exception {
        selectSample("X");
        var d = analyze(file(ProspectiveBuilderCases.OTHER));
        assertEquals("Kimi 生成 · 本地校验",d.analysisMode());
        assertEquals(1,times.size());
        assertTrue(d.plan().projects.isEmpty());
        assertTrue(d.check().errors().stream().anyMatch(e -> e.contains("跆拳道")));
        assertThrows(IllegalArgumentException.class,() -> save(d));
    }

    @Test
    void separateDecisionsHypothesesAndClarifications() throws Exception {
        selectSample("dialogue");
        String text = FIGHTING + """
                （二）个人品势比赛
                A组：2013年9月1日至2014年8月31日出生，男女分开。
                A组：太极四章
                """;
        var state = read(text);
        state.plan.contact = "测试组委会";
        state.plan.delegations.add(4);
        var draft = store.insert(user.getId(),"对话测试.docx",file(BASIC+text),state);
        var current = builder.load(user.getId(),draft.id());
        var assertions = new ArrayList<Executable>();
        var report = new ArrayList<Map<String,Object>>();
        int index = 0;
        for (String instruction : ProspectiveBuilderCases.CONVERSATION) {
            int number = ++index;
            var expected = json.readValue(json.writeValueAsString(current.plan()),EventPlan.class);
            switch (number) {
                case 2 -> expected.unitLimit = 11;
                case 5 -> expected.find(8).perDelegation = 3;
                case 7 -> expected.signupEnd = "2027-01-17T16:30";
            }
            var proposed = message(current,instruction);
            var t = proposed.history().get(proposed.history().size()-1);
            assertEquals(json.writeValueAsString(current.plan()),json.writeValueAsString(proposed.plan()));
            assertTrue(t.changes().isEmpty());
            boolean changed = Set.of(2,5,7).contains(number);
            var proposal = proposed.pendingChange();
            var next = proposal == null ? proposed : message(proposed,"",
                    new Edit("proposal",null,proposal.id(),changed ? "accept" : "dismiss"));
            boolean exact = json.writeValueAsString(expected).equals(json.writeValueAsString(next.plan()));
            report.add(Map.of("turn",t,"model",modelAnswered(t),"exact",exact,"plan",next.plan(),
                    "approvalRequested",proposal != null,"accepted",proposal != null && changed));
            Files.writeString(RESULTS.resolve("dialogue.json"),json.writeValueAsString(report));
            assertions.add(() -> assertAll("对话第"+number+"轮",
                    () -> assertTrue(exact),
                    () -> assertEquals(changed,proposal != null),
                    () -> assertTrue(modelAnswered(t)),() -> assertFalse(t.assistant().isBlank())));
            current = next;
        }
        assertAll(assertions);
        assertEquals(11,current.plan().unitLimit);
        assertEquals(3,current.plan().find(8).perDelegation);
        var restored = builder.turn(user.getId(),current.id(),new Request(current.revision(),"",null,true),s -> {});
        assertEquals("2027-01-15T23:59",restored.plan().signupEnd);
        assertEquals(3,restored.plan().find(8).perDelegation);
        assertEquals(11,restored.plan().unitLimit);
    }

    private long save(View d) {
        return builder.commit(user,d.id(),new Confirmation(d.revision(),true,true,null),s -> {}).eventId();
    }

    private View message(View d, String message, Edit... edits) {
        return builder.turn(user.getId(),d.id(),new Request(d.revision(),message,List.of(edits),false),s -> {});
    }
}
