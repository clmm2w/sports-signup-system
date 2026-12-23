package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.service.KimiAiClient;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static com.example.signupbackend.builder.AgentTrialDocument.*;
import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Synthetic documents only. No external paths for input. Both live requests and disposable DB require opt-in. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.agent.live", matches = "true")
@Timeout(480)
class AgentLiveIntegrationTest extends BuilderDatabaseFixture {
    @Autowired AgentBuilderService v2;
    @MockitoSpyBean KimiAiClient provider;
    @Autowired MeterRegistry metrics;
    private final Path run = Path.of("target", "agent-trials", UUID.randomUUID().toString());
    private int calls;
    private String phase;
    private static long nextCall;

    @DynamicPropertySource
    static void live(DynamicPropertyRegistry registry) {
        String key = System.getenv("BUILDER_KIMI_TEST_KEY");
        if (key == null || key.isBlank()) throw new IllegalArgumentException("缺少测试密钥");
        registry.add("app.ai.api-key", () -> key);
        registry.add("app.ai.model", () -> "kimi-k2.6");
        registry.add("app.ai.base-url", () -> "https://api.moonshot.cn/v1");
        registry.add("app.ai.builder-v2-enabled", () -> true);
    }

    private static synchronized void pace() throws Exception {
        long remaining = nextCall - System.nanoTime();
        if (remaining > 0) TimeUnit.NANOSECONDS.sleep(remaining);
        nextCall = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
        LiveBuilderFixture.reserveCall(Path.of(Objects.requireNonNull(System.getProperty("builder.agent.ledger"))), 40);
    }

    private long usage(String type) {
        return (long) metrics.counter("ai.builder.tokens","operation","agent","type",type).count();
    }

    @BeforeEach
    void capture() throws Exception {
        Files.createDirectories(run);
        doAnswer(inv -> {
            pace();
            long start = System.nanoTime(), input = usage("input"), cached = usage("cached"), output = usage("output");
            String status = "error";
            List<String> names = List.of();
            try {
                var step = (KimiAiClient.AgentStep) inv.callRealMethod();
                status = "ok";
                names = step.calls().stream().map(KimiAiClient.AgentCall::name).toList();
                // Only synthetic tool outputs. Never persist requests, provider credentials or headers.
                report("step-" + (calls + 1), step);
                return step;
            } catch (KimiAiClient.AiProviderException failure) {
                status = failure.getCode();
                throw failure;
            } finally {
                var facts = Map.of("phase", phase, "status", status, "tools", names, "millis",
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start), "input",usage("input")-input,
                        "cached",usage("cached")-cached,"output",usage("output")-output);
                report("call-" + ++calls, facts);
                System.out.println("V2 " + run.getFileName() + " " + calls + " " + facts);
            }
        }).when(provider).builderAgentStep(any(),any(),anyLong(),any(),any());
    }

    private void report(String name, Object content) throws Exception {
        Files.writeString(run.resolve(name + ".json"), json.writeValueAsString(content));
    }

    static List<AgentTrialDocument> samples() {
        return AgentTrialDocument.cohort(System.getProperty("builder.agent.cohort","baseline"));
    }

    @ParameterizedTest
    @MethodSource("samples")
    void firstReadingAndRealSignup(AgentTrialDocument sample) throws Exception {
        byte[] bytes = sample.bytes();
        Files.write(run.resolve(sample.name()+".docx"),bytes);
        phase = "analyze";
        long owner = user.getId();
        var initial = v2.analyze(owner,new MockMultipartFile("file","规程.docx","application/octet-stream",bytes),
                "这场比赛按现在的系统能建吗？请帮我拟个方案，哪些地方要我决定？",s -> {});
        report("initial",initial);
        var before = json.writeValueAsString(initial.plan());
        phase = "question";
        var asked = initial;
        String failure = "";
        if (initial.incomplete() == null) {
            try {
                asked = v2.turn(owner,initial.id(),new Request(initial.revision(),sample.question,List.of(),false,true),s -> {});
                report("answer",asked.history().get(asked.history().size()-1));
            } catch (IllegalArgumentException problem) {
                failure = problem.getMessage();
                report("question-error",failure);
            }
        }
        assertEquals(before, json.writeValueAsString(asked.plan()));
        assertNull(asked.pendingChange());
        assertNotNull(initial.history().get(0).origin());
        phase = "verify";
        // No correction of the first plan to make an assertion pass.
        verifyInitial(sample,initial);
        report("first-passed",true);
        var filled = v2.turn(owner,asked.id(),new Request(asked.revision(),"测试联系信息和去重标记",List.of(
                Edit.set("name",sample.title+suffix), Edit.set("contact","模拟组委会")),false),s -> {});
        var prepared = filled;
        if (sample == AgentTrialDocument.LAMP) {
            assertTrue(filled.check().errors().isEmpty());
            assertEquals(1,filled.check().pending().size());
            String id = filled.check().pending().stream().filter(q -> q.id().startsWith(EventQuotaDecision.PREFIX))
                    .findFirst().orElseThrow().id();
            assertThrows(IllegalArgumentException.class, () -> submit(filled));
            assertNull(store.get(owner,filled.id(),false).eventId());
            report("blocked-until-choice",true);
            prepared = v2.turn(owner,filled.id(),new Request(filled.revision(),"确认学校共用",List.of(Edit.answer(id,"unit")),false),s -> {});
            assertEquals(3,prepared.plan().unitLimit);
        }
        report("prepared",prepared);
        if (sample == CEDAR || sample == KITE || sample == CLOUD) {
            assertFalse(prepared.check().ready());
            assertThrows(IllegalArgumentException.class, () -> submit(filled));
            assertNull(store.get(owner,prepared.id(),false).eventId());
            report("correct-block",true);
        } else {
            assertTrue(prepared.check().ready(),prepared.check().toString());
            long id = submit(prepared);
            assertEquals(id,submit(prepared));
            assertEquals("pending",events.findById(id).getAuditStatus());
            assertEquals(prepared.plan().entryPolicy(),events.findById(id).entryPolicy());
            assertEquals(prepared.plan().count(),countItems(id));
            assertArrayEquals(bytes,store.source(owner,prepared.id()).bytes());
            report("stored",true);
            var checks = new AgentTrialSignups(jdbc,signups,id,sample);
            try { checks.verify(); } finally { report("attempts",checks.results); }
        }
        assertTrue(failure.isBlank(),failure);
        assertNotSame(initial,asked);
    }

    private long submit(View view) {
        return builder.commit(user,view.id(),new Confirmation(view.revision(),true,true,null),s -> {}).eventId();
    }

    static void verifyInitial(AgentTrialDocument sample, View view) {
        var p = view.plan();
        assertNull(view.incomplete());
        assertEquals(Origin.KIMI,view.history().get(0).origin());
        assertTrue(view.coverage().size()>0 && view.coverage().stream().allMatch(c -> c.projects() && c.rules()));
        assertFalse(view.sources().isEmpty());
        assertEquals(sample.title,p.name);
        assertEquals(sample.host,p.host);
        assertEquals(sample.venue,p.location);
        assertEquals(sample.start,p.signupStart);
        assertEquals(sample.end,p.signupEnd);
        assertEquals(sample.game+"T00:00",p.gameStart);
        assertEquals(sample.finish+"T23:59",p.gameEnd);
        assertTrue(p.answers.isEmpty() && p.contact.isBlank());
        assertEquals(sample.codes.stream().sorted().toList(),p.projects.stream().map(a -> a.code).sorted().toList());
        Integer unitLimit = switch (sample) { case SHOAL -> 4; case REED -> 7; case NORTH -> 8; default -> null; };
        assertEquals(unitLimit,p.unitLimit);
        Integer teamLimit = switch (sample) { case RIDGE,REED -> 2; case NORTH -> 3; default -> null; };
        assertEquals(teamLimit,p.maxDelegations);
        assertEquals(sample == RIDGE || sample == REED,p.requirePreviousFull);
        assertEquals(switch (sample) {
            case RIDGE, NORTH -> List.of(3);
            case REED -> List.of(4);
            case LAMP, WILLOW -> Collections.singletonList(null);
            default -> List.of();
        },p.delegations);
        for (var project : p.projects) {
            Integer projectLimit = switch (sample) {
                case WILLOW -> project.code == FORM ? Integer.valueOf(2) : null;
                case BLOSSOM -> project.code == FORM ? Integer.valueOf(3) : null;
                case PINE -> 5;
                default -> null;
            };
            assertEquals(projectLimit,project.perUnit);
            assertEquals(sample == WILLOW && project.code == SPEED ? Integer.valueOf(3) : null,project.perDelegation);
            assertEquals(project.code == FIGHT ? Integer.valueOf(sample == PINE ? 2 : 1) : null,project.perLevel);
            assertEquals(sample == SHOAL,project.multiple);
            assertEquals(sample == SILK,project.exclusiveGroup != null);
            assertEquals(sample == OAR || sample == FOAM || sample == QUARTZ,p.byMember(project));
            Integer members = switch (sample) { case CEDAR, FOAM -> 3; case KITE -> 5; case QUARTZ -> 6; default -> null; };
            assertEquals(members,project.members);
            assertEquals(sample == SILK && project.code == FORM ? List.of(9,6,4) : List.of(),
                    project.points.stream().map(java.math.BigDecimal::intValueExact).toList());
            assertEquals(1,project.groups.size());
            var group = project.find(sample.group);
            assertEquals(sample.from,group.start);
            assertEquals(sample.to,group.end);
            assertEquals(switch (sample) {
                case OAR -> List.of("太极二章");
                case KITE -> List.of("自选舞蹈");
                case QUARTZ -> List.of("规定曲目");
                case BLOSSOM -> project.code == PAIR ? List.of("太极八章") : List.of();
                default -> List.of();
            },group.shared);
            assertEquals(sample == FOAM ? Integer.valueOf(1) : null, group.maleTeams);
            assertEquals(sample == FOAM ? Integer.valueOf(2) : null, group.femaleTeams);
            var actions = switch (sample) {
                case SHOAL -> List.of("横踢","双飞踢");
                case SILK -> project.code == 1 ? List.of("35kg","35kg+") : List.of("太极四章");
                case RIDGE -> List.of("太极五章");
                case LAMP -> List.of("手刀");
                case CEDAR -> List.of("总重≤159kg");
                case REED -> List.of("正拳");
                case OAR, KITE, QUARTZ -> List.of();
                case NORTH -> List.of("障碍跑","立定跳远");
                case BLOSSOM -> project.code == FORM ? List.of("太极七章") : List.of();
                case PINE -> List.of("28kg","32kg","32kg+");
                case CLOUD -> List.of("太极一章");
                case WILLOW -> project.code == FORM ? List.of("太极三章") : List.of("侧踢","前踢");
                case FOAM -> List.of("太极六章");
            };
            assertEquals(actions,group.male);
            assertEquals(sample == AgentTrialDocument.CEDAR ? List.of("总重≤147kg") :
                    sample == PINE ? List.of("28kg","30kg","30kg+") : project.code == FIGHT ? List.of("32kg","32kg+") : actions,group.female);
        }
        if (sample == AgentTrialDocument.SHOAL) {
            String manual = String.join(" ",view.manual());
            assertTrue(manual.contains("领队") && manual.contains("教练") && manual.contains("证件"),manual);
        }
        if (sample == AgentTrialDocument.SILK) assertEquals(p.find(1).exclusiveGroup, p.find(8).exclusiveGroup);
        if (sample == QUARTZ) assertTrue(String.join(" ",view.manual()).contains("配乐"));
        if (sample == PINE) assertTrue(String.join(" ",view.manual()).contains("复秤"));
        if (sample == FOAM) assertTrue(String.join(" ",view.manual()).contains("教练证"));
        if (sample == CEDAR || sample == KITE || sample == CLOUD) {
            String requirement = sample == CEDAR ? "称重" : sample == KITE ? "核销" : "学籍";
            assertTrue(view.check().errors().stream().anyMatch(s -> s.contains(requirement) && s.contains("系统")));
        } else {
            assertEquals(List.of("请补充联系方式。"),view.check().errors());
            if (sample == AgentTrialDocument.LAMP)
                assertTrue(view.check().pending().stream().anyMatch(q -> q.id().startsWith(EventQuotaDecision.PREFIX)));
            else assertTrue(view.check().pending().isEmpty(),view.check().toString());
        }
    }
}
