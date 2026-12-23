package com.example.signupbackend.builder;

import com.example.signupbackend.service.AiSensitiveDataService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.KimiAiClient;
import com.example.signupbackend.utils.RequestRateLimiter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises the real HTTP client against a loopback fixture. No keys or documents leave the machine. */
class BuilderModelTest {
    private final ObjectMapper json = new ObjectMapper();
    private final MockEnvironment environment = new MockEnvironment();
    private final PlanValidator validator = new PlanValidator();
    private HttpServer server;
    private volatile JsonNode request;
    private volatile String reply;
    private volatile String conditions;
    private volatile JsonNode first;
    private BuilderModel model;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                request = json.readTree(exchange.getRequestBody().readAllBytes());
                if (first == null) first = request;
                boolean rules = request.path("messages").path(0).path("content").asString().startsWith(RegulationProposal.RULES);
                byte[] bytes = json.writeValueAsBytes(Map.of("choices", List.of(Map.of(
                        "finish_reason","stop","message", Map.of("content", rules ? conditions : reply)))));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var client = new KimiAiClient("test-only", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                "loopback", 300, 10);
        model = new BuilderModel(client,new AiSensitiveDataService(),json,environment,new RequestRateLimiter());
    }

    @AfterEach
    void stop() { server.stop(0); }

    static final String PROJECTS = """
            {"sport":"taekwondo","outside":[],"eligibility":[],"staff":[],"tiebreaks":[],
             "limitRefs":[],"limitFacts":[],"executionFacts":[],"event":{"name":"2027年春季跆拳道邀请赛","host":"示例协会","location":"学校体育馆",
             "signupStart":"2026-12-15","signupEnd":"2027-01-15","gameStart":"2027-02-12","gameEnd":"2027-02-13",
             "deadlineText":"报名时间：2026年12月15日至2027年1月15日","deadlineType":"截止日","refs":[1,2,4,5,6]},"projects":[{"code":1,"refs":[7],"groups":[{"name":"A组",
             "start":"2013-09-01","end":"2014-08-31","male":["32kg","32kg+"],"female":["30kg","30kg+"],"refs":[8,9,10]}]}]}
            """;
    private static final String LIMIT = "各学校派出的所有选手加在一起最多十二名。";
    static final String RULES = """
            {"delegations":[],"quotas":[{"quote":"各学校派出的所有选手加在一起最多十二名。","measure":"运动员名额","code":-1,"n":12,"ownerText":"各学校","owner":"单位","partition":"合计","force":"硬性"}],
             "teamQuotas":[],"across":[],"within":[],"memberOnce":[],"younger":[],"points":[],
             "declared":[],"manual":[],"policies":[],"automatic":[]}
            """;

    private BuilderDraft propose(TaekwondoReader parser, String extra) {
        var service = new EventBuilderService(null,null,parser,null,validator,null,model,null);
        return service.propose(3, List.of(new Block(1, "第 1 页", BASIC + FIGHTING + extra)), TODAY, CAPS, step -> {});
    }

    @Test
    void disabledUsesLocalParserWithoutSendingADocument() {
        var draft = propose(new TaekwondoReader(), LIMIT);
        assertNull(request);
        assertTrue(draft.analysisMode.contains("本地预填"));
        assertNull(draft.plan.unitLimit);
        assertTrue(draft.questions.stream().anyMatch(q -> q.id().equals("offlineRules")));
        assertEquals(4, draft.plan.count());
    }

    @Test
    void generatesFromRedactedOriginalWithoutCallingTheLegacyParserOrReceivingItsPlan() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var parser = org.mockito.Mockito.mock(TaekwondoReader.class);
        reply = PROJECTS;
        conditions = RULES;
        var draft = propose(parser, LIMIT);
        org.mockito.Mockito.verifyNoInteractions(parser);
        assertEquals("Kimi 生成 · 本地校验", draft.analysisMode);
        assertEquals("json_object", first.path("response_format").path("type").asString());
        assertEquals(8192, first.path("max_completion_tokens").asInt());
        for (var sent : List.of(first,request)) {
            String payload = sent.path("messages").path(1).path("content").asString();
            assertFalse(payload.contains("13800000000"));
            assertFalse(json.readTree(payload).has("plan"));
            assertTrue(payload.contains(LIMIT));
        }
        assertEquals("13800000000", draft.plan.contact);
        assertEquals(12, draft.plan.unitLimit);
        assertTrue(draft.sources.stream().anyMatch(source -> source.quote().equals(LIMIT)));
        assertTrue(validator.check(draft,CAPS).ready(), () -> validator.check(draft,CAPS).toString());
    }

    @Test
    void checksUnknownFieldsMissingEvidenceUnitsAndUnsupportedCatalogIds() {
        environment.setProperty("app.ai.builder-model-enabled", "true");
        var parser = new TaekwondoReader();
        for (String bad : List.of("bad response", PROJECTS
                .replace("\"sport\"", "\"organizerId\":23,\"sport\""))) {
            reply = bad;
            var draft = propose(parser, LIMIT);
            assertTrue(draft.analysisMode.contains("未完成"));
            assertFalse(validator.check(draft, CAPS).ready());
        }
        reply = PROJECTS.replace("\"code\":1", "\"code\":900");
        assertFalse(propose(parser, LIMIT).unsupported.isEmpty());
        reply = PROJECTS.replace("示例协会", "不存在的主办方").replace("8,9,10", "99");
        conditions = RULES.replace("十二名", "十二队");
        var draft = propose(parser, LIMIT.replace("十二名","十二队"));
        assertTrue(draft.plan.host.isEmpty());
        assertNull(draft.plan.unitLimit);
        assertFalse(draft.questions.isEmpty());
        assertTrue(draft.plan.answers.isEmpty());
    }

    @Test
    void malformedConditionsPreserveOnlyProjectsAndRequireSuccessfulRecheck() {
        environment.setProperty("app.ai.builder-model-enabled", "true");
        reply = PROJECTS;
        conditions = RULES.replace("\"points\":[]", "\"points\":[null]");
        var draft = propose(new TaekwondoReader(), LIMIT);
        assertEquals(4, draft.plan.count());
        assertNull(draft.plan.unitLimit);
        assertNotNull(draft.incomplete);
        assertFalse(draft.coverage.get(0).rules());
        assertTrue(draft.coverage.get(0).projects());
        draft.plan.answers.put("ruleFallback", "reviewed");
        assertFalse(validator.check(draft,CAPS).ready());
    }

    @Test
    void masksLineWrappedContactsNamesAfterPhonesAndPaymentDetails() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = "{\"sport\":\"other\"}";
        var block = new Block(1, "第 1 页", """
                联
                系人：张小明（电话：13800000001）。报名后不得更改。
                电话：13800000002李小华；联系人：13800000003王小刚。食宿费自理。
                账户名称：某某协会
                账号：1234567890123456789 开户行名称：某某银行
                男子甲组总重不超过150公斤。""");
        model.generate(3,model.document(List.of(block)),CAPS,step -> {});
        var context = json.readTree(request.path("messages").path(1).path("content").asString());
        String body = context.path("原文行").toString();
        for (var token : List.of("张小明", "李小华", "王小刚", "1380000", "某某协会", "12345678", "某某银行"))
            assertFalse(body.contains(token));
        assertTrue(body.contains("报名后不得更改") && body.contains("食宿费自理") && body.contains("150公斤"));
    }

    @Test
    void masksBeforeSlicingPagesAndBeforeReusingTextInChat() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var blocks = List.of(new Block(1,"第 1 页","竞赛规程\n联"),
                new Block(2,"第 2 页","系人：张小明 电话：１３８００"),
                new Block(3,"第 3 页","０００００１李小华。甲组自备护具。\n账户名称："),
                new Block(4,"第 4 页","测试基金会\n级别上限 35kg"));
        reply = "{\"sport\":\"other\"}";
        model.generate(3,model.document(blocks),CAPS,s -> {});
        var firstPayload = request.toString();
        var draft = read(FIGHTING);
        draft.passages = blocks;
        draft.history.add(new BuilderDraft.Turn("修改联系人","",List.of("联系方式 → 王老师"),List.of()));
        reply = """
                {"intent":"answer","reply":"甲组自备护具。","edits":[],"sources":[{"type":"regulation","quote":"甲组自备护具。"}]}
                """;
        model.chat(3,"材料有哪些？",draft,validator.check(draft,CAPS),CAPS,false,s -> {});
        for (var sent : List.of(firstPayload,request.toString())) {
            for (var word : List.of("张小明","李小华","测试基金会","王老师","１３８００","０００００１"))
                assertFalse(sent.contains(word),word);
            assertTrue(sent.contains("自备护具") && sent.contains("35kg"));
        }
    }

    @Test
    void resolvesLineWrapsButRejectsCrossPageSplicingAndPartialNumbers() {
        var blocks = List.of(new Block(1, "第 1 页", "A 组自备护\n手套。限额1\n2人。参赛证件"),
                new Block(2, "第 2 页", "现场查验。"));
        var evidence = new RegulationEvidence(RegulationLines.from(blocks));
        assertEquals("第 1 页", evidence.resolve("A组自备护手套").location());
        assertNull(evidence.resolve("限额12人"));
        assertNull(evidence.resolve("参赛证件现场查验"));
        assertNull(evidence.resolve("自备手套"));
        assertFalse(RegulationEvidence.measured("12名",2,RegulationEvidence.Unit.PERSON));
        assertTrue(RegulationEvidence.measured("十二人",12,RegulationEvidence.Unit.PERSON));
    }

    @Test
    void priorAdviceCannotBecomeEvidenceForAdditionalPaperwork() {
        environment.setProperty("app.ai.builder-model-enabled", "true");
        String text = "未成年人须由监护人签字。三人总重超出上限的队伍取消该组资格，不得临时替换队员。";
        reply = PROJECTS;
        conditions = RULES.replace("\"manual\":[]", "\"manual\":[\"未成年人须由监护人签字\",\"称重人员需签字\"]");
        var draft = propose(new TaekwondoReader(), LIMIT + text);
        assertEquals(List.of("未成年人须由监护人签字"),draft.manual);
        draft.manual.add("AI 提醒，需核实 · 称重人员需签字");
        draft.suggestions.add("AI 建议 · 称重人员需书面确认");
        draft.history.add(new BuilderDraft.Turn("总重怎么核对", "应由称重裁判签章", List.of(), List.of()));
        reply = """
                {"intent":"clarify","reply":"","edits":[]}
                """;
        model.chat(3, "刚才说的是规程原话吗？", draft, validator.check(draft,CAPS), CAPS, false,s -> {});
        String payload = request.path("messages").path(1).path("content").asString();
        assertFalse(payload.contains("称重人员需签字") || payload.contains("称重人员需书面确认") || payload.contains("称重裁判签章"));
        assertTrue(payload.contains("未成年人须由监护人签字"));
        assertTrue(payload.contains("总重怎么核对"));
    }

    @Test
    void modelMayProposeAWhitelistedEditButCannotConfirmOrChangeOwnership() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var draft = read(FIGHTING);
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        var turn = new BuilderDraft.Request(1,"把举办场馆调整至新馆",null,false);
        reply = """
                {"intent":"edit","evidence":"把举办场馆调整至新馆","reply":"更新地点","edits":[{"field":"location","value":"新馆"}]}
                """;
        assertTrue(chat.respond(3,draft,turn,CAPS,v -> {}).changes().isEmpty());
        assertEquals("学校体育馆",draft.plan.location);
        assertFalse(accept(chat,draft).changes().isEmpty());
        assertEquals("新馆",draft.plan.location);
        var context = json.readTree(request.path("messages").path(1).path("content").asString());
        assertTrue(context.path("plan").path("项目").isArray());
        assertEquals(1,context.path("plan").path("项目").get(0).path("项目编号").asInt());
        assertTrue(context.path("suggestions").isArray());
        reply = """
                {"reply":"已创建","edits":[{"field":"organizerId","value":"3"}]}
                """;
        assertTrue(chat.respond(3,draft,turn,CAPS,v -> {}).changes().isEmpty());
        reply = """
                {"reply":"","edits":[{"field":"answer","value":"accept","group":"years"}]}
                """;
        assertThrows(IllegalArgumentException.class, () -> model.chat(3,"确认",draft,validator.check(draft,CAPS),CAPS,false,s -> {}));
        reply = """
                {"reply":"建议修改","edits":[{"field":"location","value":"另一个地方"}]}
                """;
        for (String query : List.of("不要修改地点","是否可以改地点？")) {
            var r = chat.respond(3,draft,new BuilderDraft.Request(1,query,null,false),CAPS,x -> {});
            assertTrue(r.changes().isEmpty());
        }
        assertEquals("新馆",draft.plan.location);
        assertEquals(1,draft.undo.size());
        draft.plan.reviewNote = "人工核实临时报到材料";
        var onlyAsk = new BuilderDraft.Request(1,"把举办场馆调整至另一个地方",null,false,true);
        assertTrue(chat.respond(3,draft,onlyAsk,CAPS,x -> {}).changes().isEmpty());
        assertEquals("新馆",draft.plan.location);
        var prompts = request.path("messages");
        var question = json.readTree(prompts.path(1).path("content").asString());
        assertEquals(4,question.path("plan").path("项目").path(0).path("报名小项数").asInt());
        assertFalse(prompts.toString().contains("perLevel"));
        assertFalse(question.path("plan").has("contact"));
        assertFalse(prompts.toString().contains(draft.plan.reviewNote));
    }

    @Test
    void sendsQuestionLabelsWithoutInternalIdentifiers() throws Exception {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var draft = read(FIGHTING);
        draft.ask("calendarYear", "请确认年份", new BuilderDraft.Choice("reviewed", "已确认"));
        reply = "{\"intent\":\"clarify\",\"reply\":\"\",\"edits\":[]}";
        model.chat(3, "还有什么需要确认？", draft, validator.check(draft,CAPS), CAPS, false,s -> {});
        String prompt = request.path("messages").toString();
        assertTrue(prompt.contains("请确认年份"));
        assertFalse(prompt.contains("calendarYear") || prompt.contains("check.pending"));
    }
    private BuilderConversation.Result accept(BuilderConversation chat, BuilderDraft draft) {
        assertNotNull(draft.pendingChange);
        var id = draft.pendingChange.id();
        var decision = new BuilderDraft.Edit("proposal", null, id, "accept");
        var result = chat.respond(3,draft,new BuilderDraft.Request(1,"",List.of(decision),false),CAPS,x -> {});
        assertNull(draft.pendingChange);
        return result;
    }

    @Test
    void understandsAnInstructionWithoutEditVerbsButDoesNotReuseHypotheticalNumbers() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var draft = read(FIGHTING);
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        String instruction = "这次每校就给十个名额吧";
        reply = """
                {"intent":"edit","evidence":"这次每校就给十个名额吧","reply":"","edits":[{"field":"unitLimit","value":"10"}]}
                """;
        var change = chat.respond(3,draft,new BuilderDraft.Request(1,instruction,null,false),CAPS,x -> {});
        assertTrue(change.changes().isEmpty());
        assertNull(draft.plan.unitLimit);
        assertTrue(draft.undo.isEmpty());
        assertEquals(1, accept(chat, draft).changes().size());
        assertEquals(10, draft.plan.unitLimit);
        assertNull(draft.plan.find(1).perUnit);
        String frozen = json.writeValueAsString(draft.plan);
        for (String message : List.of("如果每校十人会怎样","别改成十人","就按这个办","五个行吗？")) {
            var answer = chat.respond(3,draft,new BuilderDraft.Request(1,message,null,false),CAPS,x -> {});
            assertTrue(answer.changes().isEmpty());
            assertEquals(frozen, json.writeValueAsString(draft.plan));
        }
        reply = """
                {"intent":"edit","evidence":"只给五个","reply":"","edits":[{"field":"unitLimit","value":"8"}]}
                """;
        chat.respond(3,draft,new BuilderDraft.Request(1,"只给五个",null,false),CAPS,x -> {});
        assertEquals(frozen, json.writeValueAsString(draft.plan));
        assertEquals(1,draft.undo.size());
        chat.respond(3,draft,new BuilderDraft.Request(1,"",null,true),CAPS,x -> {});
        assertNull(draft.plan.unitLimit);
    }

    @Test
    void rejectedChangesAreAtomicAndDoNotLeaveUndoFrames() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var d = read(FIGHTING);
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        String frozen = json.writeValueAsString(d.plan);
        reply = """
                {"intent":"edit","evidence":"整场每所学校共五人，只有前一队满才能开下一队","reply":"",
                 "edits":[{"field":"unitLimit","value":"5","quote":"整场每所学校共五人"},
                          {"field":"requirePreviousFull","value":"true","quote":"只有前一队满才能开下一队"}]}
                """;
        var result = chat.respond(3,d,new BuilderDraft.Request(1,"整场每所学校共五人，只有前一队满才能开下一队",null,false),CAPS,x -> {});
        assertEquals(frozen, json.writeValueAsString(d.plan));
        assertTrue(result.text().contains("人数上限"));
        assertTrue(result.changes().isEmpty());
        assertTrue(d.undo.isEmpty());
    }

    @Test
    void eventLimitWithAnExceptionOrConflictingEvidenceIsNotAConfirmedHardCap() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS;
        String soft = "经审批的单位可突破十二名限制。";
        conditions = RULES.replace(LIMIT,soft).replace("硬性","例外");
        var d = propose(new TaekwondoReader(),soft);
        assertNull(d.plan.unitLimit);
        assertEquals(List.of(soft), d.manual);
        var check = validator.check(d,CAPS);
        assertEquals(1,check.pending().size());
        new PlanEditor(json).apply(d,List.of(BuilderDraft.Edit.answer(check.pending().get(0).id(),"required")),check.pending());
        assertFalse(validator.check(d,CAPS).ready());

        String other = "补充通知另载：各校限十四人。";
        conditions = RULES.replace("\"硬性\"}]", "\"硬性\"},{\"quote\":\""+other+"\",\"measure\":\"运动员名额\",\"code\":-1,\"n\":14,\"ownerText\":\"各校\",\"owner\":\"单位\",\"partition\":\"合计\",\"force\":\"硬性\"}]");
        d = propose(new TaekwondoReader(),LIMIT + other);
        assertNull(d.plan.unitLimit);
        check = validator.check(d,CAPS);
        assertTrue(check.pending().stream().anyMatch(q -> q.id().equals("unitConflict")));
        new PlanEditor(json).apply(d,List.of(BuilderDraft.Edit.answer("unitConflict","14")),check.pending());
        assertEquals(14,d.plan.unitLimit);
        assertTrue(validator.check(d,CAPS).ready());
    }

    @Test
    void explicitMorningAndAfternoonClocksAreBoundToTheCitedDayOnly() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        conditions = RULES;
        for (var trial : Map.of("上午九时", "09:00", "下午5点半", "17:30", "09:45", "09:45",
                "中午12:30", "12:30", "下午两点十五分", "14:15", "二十一时零五分", "21:05").entrySet()) {
            String source = "2027年1月15日" + trial.getKey() + "停止受理";
            reply = PROJECTS.replace("报名时间：2026年12月15日至2027年1月15日",source)
                    .replace("截止日","精确时刻").replace("[1,2,4,5,6]","[1,2,4,5,6,11]");
            var draft = propose(new TaekwondoReader(),source + "\n" + LIMIT);
            assertEquals("2027-01-15T" + trial.getValue(),draft.plan.signupEnd);
            assertTrue(validator.check(draft,CAPS).ready());
        }
    }

    @Test
    void aDeadlineMustMatchTheDayInTheCitedSentence() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        conditions = RULES;
        reply = PROJECTS.replace("报名时间：2026年12月15日至2027年1月15日","报名时间：2026年12月15日");
        var wrongDate = propose(new TaekwondoReader(),LIMIT);
        assertTrue(validator.check(wrongDate,CAPS).pending().stream()
                .anyMatch(question -> question.title().contains("报名截止日期")));
    }

    @Test
    void aGenderSwapOrAReorderedScoringTableCannotBeProvedByTheSameNumbers() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS.replace("32kg","33kg").replace("30kg","32kg").replace("33kg","30kg");
        conditions = RULES.replace("\"points\":[]","\"points\":[{\"quote\":\"积分依次9、6、4分\",\"codes\":[1],\"values\":[9,4,6]}]");
        var draft = propose(new TaekwondoReader(), LIMIT + "\n积分依次9、6、4分");
        var pending = validator.check(draft,CAPS).pending();
        assertTrue(pending.stream().anyMatch(q -> q.title().contains("年龄及级别")));
        assertTrue(pending.stream().anyMatch(q -> q.title().contains("积分")));
        assertTrue(draft.plan.find(1).points.isEmpty());
        assertFalse(RegulationEvidence.orderedNumbers("9、6、4分",List.of(java.math.BigDecimal.valueOf(9),
                java.math.BigDecimal.valueOf(9))));
    }

    @Test
    void preciseDeadlineCannotSilentlyFallBackToTheEndOfTheDay() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        conditions = RULES;
        String source = "2027年1月15日17时30分关闭报名通道";
        String dateOnly = PROJECTS.replace("报名时间：2026年12月15日至2027年1月15日",source)
                .replace("截止日","精确时刻").replace("[1,2,4,5,6]","[1,2,4,5,6,11]");
        reply = dateOnly;
        var completed = propose(new TaekwondoReader(),source + "\n" + LIMIT);
        assertEquals("2027-01-15T17:30",completed.plan.signupEnd);
        assertTrue(validator.check(completed,CAPS).ready());
        reply = dateOnly.replace("2027-01-15\"","2027-01-15T16:30\"");
        var conflict = propose(new TaekwondoReader(),source + "\n" + LIMIT);
        assertTrue(validator.check(conflict,CAPS).pending().stream().anyMatch(q -> q.title().contains("具体时刻")));
        String ambiguous = "2027年1月15日17时初审、20时停止受理";
        reply = dateOnly.replace(source,ambiguous);
        var multiple = propose(new TaekwondoReader(),ambiguous + "\n" + LIMIT);
        assertFalse(validator.check(multiple,CAPS).ready());
        assertEquals(java.util.Set.of(java.time.LocalTime.of(18,0)),RegulationDates.clocksOn(
                "2027年1月11日9时开放，2027年1月15日18时整关闭",java.time.LocalDate.parse("2027-01-15")));
    }

    @Test
    void missingRuleSectionsDoNotImplyNoRestrictionsAndNonexistentDatesRequireReview() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS;
        conditions = "{}";
        var d = propose(new TaekwondoReader(), LIMIT);
        assertTrue(d.analysisMode.contains("未完成"));
        assertFalse(validator.check(d,CAPS).ready());
        reply = PROJECTS.replace("2014-08-31","2014-08-30").replace("2027-02-13","2027-02-14");
        conditions = RULES;
        var pending = validator.check(propose(new TaekwondoReader(), LIMIT),CAPS).pending();
        assertTrue(pending.stream().anyMatch(q -> q.title().contains("比赛日期")));
        assertTrue(pending.stream().anyMatch(q -> q.title().contains("年龄及级别")));
    }

    @Test
    void detectsAClauseBeyondTwentySixThousandCharactersAndRejectsTruncatedNumberEvidence() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS;
        conditions = RULES;
        String padding = ("附录内容".repeat(90) + "。\n").repeat(75);
        var draft = propose(new TaekwondoReader(),padding + LIMIT);
        assertTrue(first.toString().contains(LIMIT));
        assertTrue(request.toString().contains(LIMIT));
        assertEquals(12,draft.plan.unitLimit);
        assertEquals("Kimi 生成 · 本地校验",draft.analysisMode);
        var refs = new RegulationEvidence(RegulationLines.from(List.of(new Block(0,"附件","限12人或十二名，0.3公斤"))));
        for (var cut : List.of("2人","二名","3公斤")) assertNull(refs.resolve(cut));
    }

    @Test
    void disjointSentencesHaveSeparateLocationsAndCannotHideAnInventedClause() {
        var refs = new RegulationEvidence(RegulationLines.from(List.of(
                new Block(1,"第 1 页","双人展示仅限家庭参加。"),
                new Block(2,"第 2 页","其他规定。双人展示另交纸质材料。"))));
        String both = "双人展示仅限家庭参加。双人展示另交纸质材料。";
        assertNull(refs.resolve(both));
        assertEquals(List.of("第 1 页","第 2 页"),refs.sentences(both).stream()
                .map(RegulationEvidence.Citation::location).toList());
        assertTrue(refs.sentences(both+"须缴费。").isEmpty());
    }

    @Test
    void assignmentsRepeatingProposedChoicesRemainSuggestionsAndNeverChangeThePlan() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var draft = read(FIGHTING);
        ProposalCompiler.deadline(draft);
        draft.ask("quota:1:5","名额范围",new BuilderDraft.Choice("level","每小项"));
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        String frozen = json.writeValueAsString(draft.plan);
        var command = new BuilderDraft.Request(1,"不包含当天，名额分开算到每个体重级",null,false);
        reply = """
                {"intent":"edit","evidence":"不包含当天，名额分开算到每个体重级","reply":"","edits":[
                {"field":"报名截止时刻","value":"2027-01-14T23:59"},
                {"field":"最早出生日期","code":1,"group":"A组","value":"2013-09-01"},
                {"field":"每小项人数","code":1,"value":"5"}],
                "proposedChoices":{"deadline":"previous","quota:1:5":"level"}}
                """;
        var result = chat.respond(3,draft,command,CAPS,x -> {});
        assertEquals(Map.of("deadline","previous","quota:1:5","level"),result.proposedChoices());
        assertTrue(result.changes().isEmpty());
        assertEquals(frozen,json.writeValueAsString(draft.plan));
        assertTrue(draft.undo.isEmpty());
        assertFalse(validator.check(draft,CAPS).ready());
        reply = reply.replace("2027-01-14", "2027-01-12");
        var conflicting = chat.respond(3,draft,command,CAPS,x -> {});
        assertEquals(BuilderDraft.Origin.BLOCKED, conflicting.origin());
        assertTrue(conflicting.proposedChoices().isEmpty());
        assertEquals(frozen,json.writeValueAsString(draft.plan));
    }

    @Test
    void onlyTheOrganizerCanCommitARecommendedChoiceEvenWithAFreeTextAnswer() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var draft = read(FIGHTING);
        ProposalCompiler.deadline(draft);
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        String frozen = json.writeValueAsString(draft.plan);
        String text = "含截止当天";
        var command = new BuilderDraft.Request(1,text,null,false);
        reply = """
                {"intent":"suggest","evidence":"含截止当天","reply":"","edits":[],"proposedChoices":{"deadline":"inclusive"}}
                """;
        var result = chat.respond(3,draft,command,CAPS,x -> {});
        assertEquals(Map.of("deadline","inclusive"),result.proposedChoices());
        assertEquals(frozen,json.writeValueAsString(draft.plan));
        assertTrue(request.toString().contains("proposedChoices"));
        assertFalse(validator.check(draft,CAPS).ready());
        reply = reply.replace("inclusive","force");
        assertTrue(chat.respond(3,draft,command,CAPS,x -> {}).proposedChoices().isEmpty());
        reply = """
                {"intent":"edit","evidence":"含截止当天","reply":"","edits":[{"field":"signupEnd","value":"2027-01-13T23:59"}]}
                """;
        assertTrue(chat.respond(3,draft,command,CAPS,x -> {}).changes().isEmpty());
        assertEquals(frozen,json.writeValueAsString(draft.plan));
        assertTrue(draft.undo.isEmpty());
        chat.respond(3,draft,new BuilderDraft.Request(1,"确认",List.of(
                BuilderDraft.Edit.answer("deadline","inclusive")),false),CAPS,x -> {});
        assertTrue(validator.check(draft,CAPS).ready());
        assertEquals("inclusive",draft.plan.answers.get("deadline"));
    }

    @Test
    void modelCanRaiseAMandatoryRequirementButCannotWaiveIt() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var draft = read(TEAM_EVENT);
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        String text = "队员合起来有多重，得让系统把关。";
        var command = new BuilderDraft.Request(1,text,null,false);
        reply = """
                {"intent":"edit","evidence":"队员合起来有多重，得让系统把关。","reply":"",
                 "edits":[{"field":"automation","group":"团体总重","value":"required"}]}
                """;
        assertTrue(chat.respond(3,draft,command,CAPS,x -> {}).changes().isEmpty());
        assertTrue(draft.plan.requiredAutomation.isEmpty());
        assertFalse(accept(chat, draft).changes().isEmpty());
        var blocked = validator.check(draft,CAPS);
        assertFalse(blocked.ready());
        assertEquals(List.of("团体总重"),blocked.unmetAutomation());
        reply = reply.replace("required","manual").replace(text,"团体总重可以人工核对");
        var waiver = new BuilderDraft.Request(1,"团体总重可以人工核对",null,false);
        assertTrue(chat.respond(3,draft,waiver,CAPS,x -> {}).changes().isEmpty());
        assertEquals(blocked,validator.check(draft,CAPS));
        var explicit = new BuilderDraft.Edit("automation",null,"团体总重","manual");
        chat.respond(3,draft,new BuilderDraft.Request(1,"确认",List.of(explicit),false),CAPS,x -> {});
        assertTrue(validator.check(draft,CAPS).ready());
    }

    @Test
    void repeatedIndependentReadsKeepUnansweredDisputesAndDoNotReuseEarlierExceptionDecisions() {
        var draft = read(FIGHTING);
        var initial = read(FIGHTING);
        initial.plan.unitLimit = 12;
        var choice = new BuilderDraft.Choice("manual","人工处理");
        initial.ask("exception:1","首次的例外",choice);
        assertEquals(1,new ProposalComparison(draft,initial,1).collect());
        var issue = draft.questions.stream().filter(q -> q.id().startsWith("exception:")).findFirst().orElseThrow();
        new PlanEditor(json).apply(draft,List.of(BuilderDraft.Edit.answer(issue.id(),"manual")),draft.activeQuestions());
        assertEquals(0,new ProposalComparison(draft,initial,2).collect());
        assertEquals(1,validator.check(draft,CAPS).pending().size());
        var other = read(FIGHTING);
        other.ask("exception:1","另一条例外",choice);
        new ProposalComparison(draft,other,3).collect();
        var outstanding = validator.check(draft,CAPS).pending();
        assertTrue(outstanding.stream().anyMatch(q -> q.title().contains("另一条")));
        assertTrue(outstanding.stream().anyMatch(q -> q.title().contains("12")));
        var third = read(FIGHTING);
        third.plan.unitLimit = 15;
        new ProposalComparison(draft,third,4).collect();
        assertTrue(draft.proposedEdits.isEmpty());
        assertTrue(validator.check(draft,CAPS).pending().stream()
                .anyMatch(q -> q.title().contains("12") && q.title().contains("15")));
        assertNull(draft.plan.unitLimit);
    }

    @Test
    void onlyExplicitAthleteHeadcountsAffectRosterSize() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS;
        String staff = "各校配备两名随队教师。";
        String quote = "参赛人数不限。";
        String personnel = """
                {"quote":"各校配备两名随队教师。","measure":"工作人员","code":-1,"n":2,"owner":"单位","partition":"合计","force":"硬性"},
                {"quote":"参赛人数不限。","measure":"人数不限","code":1}
                """;
        conditions = RULES.replace("\"quotas\":[","\"quotas\":[" + personnel + ",");
        var first = propose(new TaekwondoReader(),LIMIT + staff + quote);
        assertEquals(12,first.plan.unitLimit);
        assertTrue(first.manual.contains(staff));
        assertTrue(validator.check(first,CAPS).ready());
        String complete = conditions;
        conditions = complete.replace("\"delegations\":[]", """
                "delegations":[{"quote":"各校配备两名随队教师","caps":[],"multiTeamText":""}]
                """);
        var staffOnly = propose(new TaekwondoReader(),LIMIT + staff + quote);
        assertTrue(staffOnly.plan.delegations.isEmpty());
        assertTrue(validator.check(staffOnly,CAPS).ready());
        conditions = conditions.replace("\"caps\":[]","\"perTeam\":2");
        var mistakenLimit = propose(new TaekwondoReader(),LIMIT + staff + quote);
        assertTrue(mistakenLimit.plan.delegations.isEmpty());
        assertFalse(validator.check(mistakenLimit,CAPS).ready());
        conditions = complete;
        conditions = conditions.replace("\"code\":1}","\"code\":-1}");
        var conflict = propose(new TaekwondoReader(),LIMIT + staff + quote);
        assertNull(conflict.plan.unitLimit);
        assertFalse(validator.check(conflict,CAPS).ready());
        conditions = RULES.replace("运动员名额","未知类型");
        var invalid = propose(new TaekwondoReader(),LIMIT);
        assertNull(invalid.plan.unitLimit);
        assertFalse(validator.check(invalid,CAPS).ready());
    }

    @Test
    void aNumberAloneDoesNotProveTheScopeAndOneUnitIsNotADelegation() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS;
        conditions = RULES.replace("\"delegations\":[]","\"delegations\":[{\"quote\":\"" + LIMIT +
                "\",\"perTeam\":12,\"previousFull\":false}]");
        var original = propose(new TaekwondoReader(),LIMIT);
        assertNull(original.plan.unitLimit);
        assertTrue(original.plan.delegations.isEmpty());
        var decisions = validator.check(original,CAPS).pending();
        var owner = decisions.stream().filter(q -> q.id().startsWith(EventQuotaDecision.PREFIX)).findFirst().orElseThrow();
        assertFalse(validator.check(original,CAPS).ready());
        new PlanEditor(json).apply(original,List.of(BuilderDraft.Edit.answer(owner.id(),"unit")),decisions);
        assertEquals(12,original.plan.unitLimit);
        assertTrue(original.plan.delegations.isEmpty());
        String ambiguous = "个人竞技限报十二名。";
        conditions = RULES.replace(LIMIT,ambiguous).replace("\"code\":-1","\"code\":1,\"subject\":\"个人竞技\"");
        var result = propose(new TaekwondoReader(),ambiguous);
        assertNull(result.plan.find(1).perUnit);
        var pending = validator.check(result,CAPS).pending();
        var id = quotaId(pending, 12);
        new PlanEditor(json).apply(result,List.of(BuilderDraft.Edit.answer(id,"level")),pending);
        assertEquals(12,result.plan.find(1).perLevel);
    }

    @Test
    void throttledFollowupIsMarkedAsLocalAndAnEditCannotFallThroughToAnOfflineCommand() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        environment.setProperty("app.ai.rate-limit-per-minute","1");
        var state = read(FIGHTING);
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        String old = state.plan.location;
        reply = """
                {"intent":"clarify","reply":"","edits":[]}
                """;
        chat.respond(3,state,new BuilderDraft.Request(1,"需要核对什么？",null,false),CAPS,x -> {});
        var result = chat.respond(3,state,new BuilderDraft.Request(1,"场馆在哪里？",null,false),CAPS,x -> {});
        assertTrue(result.text().contains("调用已达上限"));
        assertTrue(result.text().contains("本地核对"));
        result = chat.respond(3,state,new BuilderDraft.Request(1,"地点改为新场馆",null,false),CAPS,x -> {});
        assertTrue(result.text().contains("调用已达上限"));
        assertEquals(old,state.plan.location);
        assertTrue(state.undo.isEmpty());
    }

    @Test
    void theFieldCatalogUsesReadableNamesAndTheServerStillChecksTheirTarget() {
        assertTrue(ModelEdits.description().contains("field=\"全场每单位运动员总人数上限\""));
        assertFalse(ModelEdits.description().contains("perLevel"));
        assertEquals(BuilderDraft.Edit.set("unitLimit", "10"),
                ModelEdits.toEdit(BuilderDraft.Edit.set("全场每单位人数","10")));
        assertEquals(new BuilderDraft.Edit("perLevel",1,null,"3"),
                ModelEdits.toEdit(new BuilderDraft.Edit("每小项人数",1,null,"3")));
        var quoted = "每个单位用十个名额";
        assertThrows(IllegalArgumentException.class,() -> ModelEdits.validate(quoted,quoted,List.of(
                new BuilderDraft.Edit("unitLimit",1,null,"10"))));
        assertThrows(IllegalArgumentException.class,() -> ModelEdits.validate(quoted,quoted,List.of(
                BuilderDraft.Edit.set("EVENT unitLimit","10"))));
    }

    @Test
    void aSupportedProjectMisclassifiedAsOutsideNeedsAnActualChoiceMatchingThePreview() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        String source = "电子竞速设两个动作。";
        reply = PROJECTS.replace("\"outside\":[]", """
               "outside":[{"name":"电子竞速","code":15,"channel":"other","quote":"电子竞速设两个动作。"}]
               """);
        conditions = RULES;
        var d = propose(new TaekwondoReader(),LIMIT + source);
        var check = validator.check(d,CAPS);
        var question = check.pending().stream().filter(q -> q.id().equals("coverage:15")).findFirst().orElseThrow();
        var editor = new PlanEditor(json);
        editor.apply(d,List.of(BuilderDraft.Edit.answer(question.id(),"configured")),check.pending());
        assertFalse(validator.check(d,CAPS).ready());
        editor.apply(d,List.of(BuilderDraft.Edit.answer(question.id(),"outside")),d.activeQuestions());
        var result = validator.check(d,CAPS);
        assertTrue(result.ready());
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("电子竞速")));
    }

    @Test
    void fixedUnitRulesNeedNoDecisionButAnExceptionStillBlocksCreation() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS;
        String text = "正式报名由学校统一提交。首发选手不得跨队，但两队可以共用一名替补。";
        conditions = RULES.replace("\"policies\":[]","""
                "policies":[{"quote":"正式报名由学校统一提交。","policy":"单位提交","kind":"内置"},
                {"quote":"首发选手不得跨队，但两队可以共用一名替补。","policy":"单一代表队","kind":"例外"}]
                """);
        var d = propose(new TaekwondoReader(),LIMIT + text);
        assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("规程条款 · Kimi 归类为单位提交")
                && s.quote().contains("正式报名由学校统一提交")));
        var pending = validator.check(d,CAPS).pending();
        assertEquals(1,pending.size());
        var exception = pending.get(0);
        assertTrue(exception.id().startsWith("exception:"));
        assertTrue(exception.title().contains("共用一名替补"));
        new PlanEditor(json).apply(d,List.of(BuilderDraft.Edit.answer(exception.id(),"required")),pending);
        assertFalse(validator.check(d,CAPS).ready());
        assertTrue(request.path("messages").toString().contains("单一代表队"));
    }

    @Test
    void aCorrectionCanChangeTheDateAndSuggestAnIndependentChoiceWithoutAnsweringThePriorQuestion() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        var d = read(FIGHTING);
        d.ask("sample", "采用表中四项吗？",new BuilderDraft.Choice("table","采用表格"));
        d.history.add(new BuilderDraft.Turn("有什么问题？","请先核实日期。",List.of(),List.of()));
        var chat = new BuilderConversation(model,new PlanEditor(json),validator);
        String decision = "竞技A组起始日定在2013年10月1日，以表格为准";
        var turn = new BuilderDraft.Request(1,decision,null,false);
        reply = """
                {"intent":"edit","evidence":"竞技A组起始日定在2013年10月1日，以表格为准","reply":"",
                 "edits":[{"field":"start","code":1,"group":"A组","value":"2013-10-02"}],
                 "proposedChoices":{"sample":"table"}}
                """;
        assertTrue(chat.respond(3,d,turn,CAPS,x -> {}).changes().isEmpty());
        assertEquals("2013-09-01",d.plan.find(1).find("A组").start);
        reply = reply.replace("2013-10-02","2013-10-01");
        var result = chat.respond(3,d,turn,CAPS,x -> {});
        var context = request.path("messages").path(1).path("content").asString();
        assertTrue(context.indexOf("有什么问题") < context.indexOf(decision));
        assertEquals("2013-09-01",d.plan.find(1).find("A组").start);
        assertEquals(Map.of("sample","table"),result.proposedChoices());
        assertTrue(result.changes().isEmpty());
        assertEquals(1,accept(chat,d).changes().size());
        assertEquals("2013-10-01",d.plan.find(1).find("A组").start);
        assertFalse(d.plan.answers.containsKey("sample"));
    }

    @Test
    void crossProjectPermissionDoesNotUnlockMultipleItemsEvenWhenOnlyOneExcerptEndsWithPunctuation() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        String text = """
                个人品势 A组：2013年9月1日至2014年8月31日出生，男女均为太极三章和太极五章。
                个人品势与个人竞技可同时参加。
                品势的两套动作可同时参加。
                """;
        String form = """
                {"code":8,"refs":[11],"multiple":true,"multipleQuote":"个人品势与个人竞技可同时参加。",
                 "groups":[{"name":"A组","start":"2013-09-01","end":"2014-08-31",
                 "male":["太极三章","太极五章"],"female":["太极三章","太极五章"],"refs":[11]}]}
                """;
        reply = PROJECTS.replace("\"projects\":[","\"projects\":[" + form + ",");
        conditions = RULES.replace("\"across\":[]","""
                "across":[{"quote":"个人品势与个人竞技可同时参加","codes":[8,1],"allow":true,"force":"硬性"}]
                """);
        var crossOnly = propose(new TaekwondoReader(),text.lines().limit(2).collect(java.util.stream.Collectors.joining("\n")) + "\n" + LIMIT);
        assertFalse(crossOnly.plan.find(8).multiple);
        assertFalse(crossOnly.plan.find(1).multiple);
        assertNull(crossOnly.plan.find(8).exclusiveGroup);
        conditions = conditions.replace("\"within\":[]","""
                "within":[{"quote":"品势的两套动作可同时参加。","codes":[8],"allow":true,"force":"硬性"}]
                """);
        var both = propose(new TaekwondoReader(),text + LIMIT);
        assertTrue(both.plan.find(8).multiple);
        assertFalse(both.plan.find(1).multiple);
    }

    @Test
    void oneConfirmedHeadcountWithUndecidedOwnershipNeedsAnActualScopeOrWaitDecision() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        String quote = "总名册暂记十二位，合并计数或按队拆算待定。";
        reply = PROJECTS;
        conditions = RULES.replace(LIMIT,quote).replace("\"各学校\"","\"\"")
                .replace("\"单位\"","\"未说明\"").replace("\"合计\"","\"未说明\"")
                .replace("\"硬性\"","\"冲突\"");
        var draft = propose(new TaekwondoReader(),quote);
        var pending = validator.check(draft,CAPS).pending();
        assertEquals(1,pending.size(),draft.incomplete);
        String id = pending.get(0).id();
        assertTrue(id.startsWith("eventQuota:"), pending.toString());
        assertEquals(List.of("unit","team","wait"), pending.get(0).choices().stream().map(BuilderDraft.Choice::key).toList());
        assertNull(draft.plan.unitLimit);
        assertTrue(draft.plan.delegations.isEmpty());
        var editor = new PlanEditor(json);
        editor.apply(draft, List.of(BuilderDraft.Edit.answer(id,"wait")),pending);
        assertFalse(validator.check(draft,CAPS).ready());
        editor.apply(draft, List.of(BuilderDraft.Edit.answer(id,"unit")),pending);
        assertTrue(validator.check(draft,CAPS).ready());
        assertEquals(12,draft.plan.unitLimit);
        editor.apply(draft,List.of(BuilderDraft.Edit.answer(id,"team")),pending);
        assertNull(draft.plan.unitLimit);
        assertEquals(List.of(12),draft.plan.delegations);
        assertTrue(validator.check(draft,CAPS).ready());
        editor.undo(draft);
        assertTrue(draft.plan.delegations.isEmpty());
        assertEquals(12,draft.plan.unitLimit);
    }

    @Test
    void missingFirstPassListsDoNotMeanThereAreNoSpecialConditions() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        conditions = RULES;
        var parser = org.mockito.Mockito.mock(TaekwondoReader.class);
        for (String field : List.of("eligibility","staff","tiebreaks","outside","limitFacts","executionFacts")) {
            reply = PROJECTS.replace("\"" + field + "\":[],", "");
            var draft = propose(parser,LIMIT + "每队限教练两人。");
            assertNotNull(draft.incomplete, field);
            assertTrue(draft.awaitingFirstReading && draft.plan.projects.isEmpty());
            assertFalse(draft.passages.isEmpty());
            org.mockito.Mockito.verifyNoInteractions(parser);
            assertFalse(validator.check(draft,CAPS).ready());
        }
    }

    @Test
    void aQuoteAboutAnotherActivityDoesNotProveTheRegistrationChannel() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        conditions = RULES;
        reply = PROJECTS.replace("\"outside\":[]", """
               "outside":[{"name":"亲子表演","code":-1,"channel":"paper","quote":"团体合影请提交纸质报名表。"}]
               """);
        var draft = propose(new TaekwondoReader(),LIMIT + "亲子表演待定。团体合影请提交纸质报名表。");
        assertNull(draft.incomplete);
        assertTrue(draft.paperProjects().isEmpty());
        assertTrue(validator.check(draft,CAPS).pending().stream().anyMatch(q -> q.id().startsWith("exception:")));
    }

    @Test
    void organizerCannotConfirmPaperOnlyAndLeaveTheSameProjectOpenOnline() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        conditions = RULES;
        for (String name : List.of("个人竞技","个人实战")) {
            String quote = name + "只收纸质报名表。";
            reply = PROJECTS.replace("\"outside\":[]", """
                    "outside":[{"name":"%s","code":1,"channel":"paper","quote":"%s"}]
                    """.formatted(name,quote));
            var draft = propose(new TaekwondoReader(),LIMIT + quote);
            assertEquals(List.of(name),draft.paperProjects());
            new PlanEditor(json).apply(draft,List.of(BuilderDraft.Edit.answer("outside:" + name,"outside")),
                    draft.activeQuestions());
            var stored = json.readValue(json.writeValueAsBytes(draft),BuilderDraft.class);
            assertTrue(validator.check(stored,CAPS).errors().stream().anyMatch(error -> error.contains("仍在")));
            assertFalse(validator.check(stored,CAPS).ready());
        }
    }

    private static String quotaId(List<BuilderDraft.Question> pending, int n) {
        var ids = pending.stream().map(BuilderDraft.Question::id)
                .filter(id -> id.startsWith("quota:1:") && id.endsWith(":" + n)).toList();
        assertEquals(1, ids.size());
        assertEquals(4, ids.get(0).split(":").length);
        return ids.get(0);
    }

    @Test
    void anAnswerForAnAmbiguousNumberCannotEraseAnIndependentCap() {
        environment.setProperty("app.ai.builder-model-enabled","true");
        reply = PROJECTS;
        String quote = "个人竞技只收三人。";
        conditions = RULES.replace(LIMIT, quote).replace("\"code\":-1","\"code\":1,\"subject\":\"个人竞技\"")
                .replace("\"n\":12","\"n\":3");
        var d = propose(new TaekwondoReader(),quote);
        d.plan.find(1).perUnit=10;
        var editor = new PlanEditor(json);
        var pending=validator.check(d,CAPS).pending();
        String id = quotaId(pending, 3);
        assertThrows(IllegalArgumentException.class,() -> editor.apply(d,List.of(
                BuilderDraft.Edit.answer(id,"unit")),pending));
        assertEquals(10,d.plan.find(1).perUnit);
        editor.apply(d,List.of(BuilderDraft.Edit.answer(id,"level")),pending);
        assertEquals(10,d.plan.find(1).perUnit);
        assertEquals(3,d.plan.find(1).perLevel);
        editor.apply(d,List.of(BuilderDraft.Edit.answer(id,"ignore")),pending);
        assertEquals(10,d.plan.find(1).perUnit);
        assertNull(d.plan.find(1).perLevel);
        assertTrue(validator.check(d,CAPS).warnings().stream().anyMatch(note -> note.contains("不设人数上限")));
        var chooseTeam = propose(new TaekwondoReader(),quote);
        assertEquals(List.of(id),validator.check(chooseTeam,CAPS).pending().stream().map(BuilderDraft.Question::id).toList());
        editor.apply(chooseTeam,List.of(BuilderDraft.Edit.answer(id,"team")),pending);
        var followUp = validator.check(chooseTeam,CAPS).pending();
        assertEquals(List.of("delegationMode"),followUp.stream().map(BuilderDraft.Question::id).toList());
        assertEquals(3,chooseTeam.plan.find(1).perDelegation);
        assertTrue(chooseTeam.plan.delegations.isEmpty());
        editor.apply(chooseTeam,List.of(BuilderDraft.Edit.answer("delegationMode","multi")),followUp);
        assertFalse(chooseTeam.plan.delegations.isEmpty());
        assertTrue(validator.check(chooseTeam,CAPS).ready());
    }
}
