package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Local by default. Live runs are explicit, restricted to known synthetic files, and use a separate key. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.samples", matches = ".+")
@Timeout(360)
class SimulatedBuilderIntegrationTest extends LiveBuilderFixture {
    private static final List<String> QUESTIONS = List.of(
            "赛名和比赛年份是否应该一致？学年分组边界在哪天？竞技和品势的报名人数和兼报怎么限制？",
            "竞技每级能报几人？上浮和并级怎么处理？草稿里真的有限额吗？",
            "同一个人可以同时参加哪几项？能否换搭档报两次？各项积分怎么设置？",
            "同单位一队已有两人，二队能再报第3个人吗？兼报两个动作算几人？当前配置能自动拦住吗？",
            "甲乙丙组男女各多少公斤？每组人数、队数和总重哪些能自动校验？",
            "每队最多几人？一队没满可以开二队吗？第三队能提交吗？团体超重如何处理？",
            "男女可以一起跳舞吗？需要几个人？能否同时报两项体适能和舞蹈？",
            "报名截止、年龄边界、竞速限额和兼报还有哪些要我决定？",
            "规程里哪些地方互相矛盾？跨项和每校人数能自动限制吗？",
            "亲子品势怎么报名？同一代表队报第3名竞速运动员会被拦住吗？两个动作能兼报吗？"
    );
    private static final List<String> SAMPLE_HASHES = List.of(
            "b82777dcbc7cd5ddafe94e0f67d51a01706accdde2d8872f0e3fbdf1262e969b",
            "6b51af5347452b5bfe98a98529c3ae0f68125ba6bd150904660a84cdeefc958e",
            "2a24339618efa189d2f779df5e5388de9220e909f5c60a9664930d7156a5cedc",
            "fc74697bbfd7922bc60c42c83874cfc1d13dd46d1aef500a05a0ba3a17ad5a91",
            "834cd7d15b730c1efe1afa54eccfef3c3428502fd8ab67af06a9c09f281df39c",
            "af789a55213561ffb46d129fb3379943d75f457ebac1b258ffb3afcdc6873a8b",
            "b17a5b7785bb5aa03bfc510c617af974cd366faeb6a52fd969ef1179aa857cc8",
            "f9818327b2718540e5e847c6c2f7b9545eb34d3a91f209b4c95ad0310addd627",
            "7cc314b087df552a9eab2cffe807c87108c80e4d892d5d1604fd9a19a8cf0334",
            "045c50bb7f208450d3303fc72941cc590c98c2c68f7eb60b3139f5ea7e301e47"
    );
    @ParameterizedTest(name = "规程 {0} · {1} 组 / {2} 项")
    @CsvSource({
            "1,6,40", "2,5,66", "3,6,10", "4,4,16", "5,3,6",
            "6,6,27", "7,4,10", "8,6,20", "9,4,23", "10,6,31"
    })
    void confirmSimulatedRegulationAndExerciseSignup(int number, int groups, int items) throws Exception {
        selectSample("%02d".formatted(number));
        Path path;
        try (var files = Files.list(Path.of(System.getProperty("builder.samples")))) {
            String prefix = String.format(Locale.ROOT, "%02d-", number);
            var matching = files.filter(f -> f.getFileName().toString().startsWith(prefix)).toList();
            assertEquals(1, matching.size(), "需要一份文件，编号 " + prefix);
            path = matching.get(0);
        }
        byte[] bytes = Files.readAllBytes(path);
        if (LIVE) {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            assertEquals(SAMPLE_HASHES.get(number - 1), hash, "仅允许向模型发送这十份已知的模拟规程");
        }
        var file = new MockMultipartFile("file", path.getFileName().toString(), "application/octet-stream", bytes);
        long start = System.nanoTime();
        var before = pauseTime;
        var initial = LIVE ? builder.analyze(user.getId(), file, "", step -> {})
                : LegacyRegulationFixture.replay(this, file);
        long reviewMs = elapsed(start, before);
        if (LIVE) {
            recordProposal(initial);
            var snapshot = store.get(user.getId(),initial.id(),false);
            assertEquals(1,snapshot.revision());
            Files.write(Files.createDirectories(Path.of("target","builder-live","first"))
                    .resolve(sample+".json"),json.writeValueAsBytes(snapshot.state()));
            assertEquals("Kimi 生成 · 本地校验", initial.analysisMode(), "本地降级不计入模型生成成功");
        }
        String frozen = json.writeValueAsString(initial.plan());
        start = System.nanoTime();
        before = pauseTime;
        var draft = change(initial, QUESTIONS.get(number - 1));
        long questionMs = elapsed(start, before);
        var turn = draft.history().get(draft.history().size() - 1);
        if (LIVE) {
            String source = modelAnswered(turn) ? "Kimi" : "本地或校验拒绝";
            Path report = Files.createDirectories(Path.of("target", "builder-live"));
            Files.writeString(report.resolve("%02d.json".formatted(number)), json.writeValueAsString(Map.of(
                    "question", turn.user(), "answer", turn.assistant(), "source", source, "steps",turn.steps(),
                    "generationMs", reviewMs, "questionMs", questionMs, "modelMs", times, "manual", draft.manual(),
                    "suggestions", draft.suggestions(), "summary", initial.history().get(0).assistant())));
            System.out.printf("Sample %02d generated by Kimi in %d ms, Q&A by %s in %d ms%n", number, reviewMs, source, questionMs);
            assertEquals("Kimi",source,"追问意外降级");
            assertEquals(3, times.size());
        }
        assertEquals(frozen, json.writeValueAsString(draft.plan()), "追问不应改变草稿");
        assertNull(draft.pendingChange(), "追问不应产生待采纳的修改");
        assertTrue(turn.changes().isEmpty());
        assertFalse(turn.assistant().isBlank());
        assertEquals(items, draft.plan().count());
        SampleRegulationExpectations.verify(number, draft.plan(), path.getFileName().toString());
        assertEquals(groups, draft.plan().projects.stream().mapToInt(p -> p.groups.size()).sum());
        assertTrue(draft.plan().contact.isBlank());
        assertFalse(draft.check().ready());
        var expected = new HashSet<>(expectedQuestions(number));
        if (expected.remove("speed:2")) expected.add(speedChoice(draft));
        assertEquals(expected, draft.check().pending().stream().map(Question::id).collect(java.util.stream.Collectors.toSet()));
        var prepared = change(draft, "隔离测试", Edit.set("name", draft.plan().name + suffix),
                Edit.set("signupStart", "2026-12-18T00:00"), Edit.set("contact", "测试组委会"));
        if (number == 5) {
            var require = new Edit("automation",null,"团体总重","required");
            var blocked = LIVE ? acceptVerified(change(prepared, "团体总重必须自动校验"), require)
                    : change(prepared, "确认强制要求",require);
            assertFalse(blocked.plan().requiredAutomation.isEmpty());
            assertThrows(IllegalArgumentException.class, () -> commitSample(blocked));
            var reply = change(blocked, "团体总重可以人工核对");
            assertFalse(reply.check().ready(),"不能代用户解除自动执行要求");
            prepared = change(reply,"确认人工核对",new Edit("automation",null,"团体总重","manual"));
        } else if (number == 8) {
            String speed = speedChoice(prepared);
            if (LIVE) {
                prepared = change(prepared, "含截止当天和出生边界，每单位每组每性别每动作限2人，允许兼报");
                prepared = confirmRecommendations(prepared,Map.of("deadline","inclusive","boundary","inclusive",
                        speed,"level","multiple","yes"));
            } else prepared = change(prepared,"逐项确认",Edit.answer("deadline","inclusive"),
                    Edit.answer("boundary","inclusive"),Edit.answer(speed,"level"),Edit.answer("multiple","yes"));
            assertEquals("2027-04-12T23:59", prepared.plan().signupEnd);
        } else if (number == 9) {
            assertTrue(prepared.check().errors().stream().anyMatch(error -> error.contains("重叠")));
            var correction = new Edit("start",1,"B组","2014-01-01");
            if (LIVE) {
                prepared = acceptVerified(change(prepared, "竞技B组从2014年1月1日起，按19个级别执行"), correction);
                prepared = confirmRecommendations(prepared,Map.of("count:1:19","override"));
            } else prepared = change(prepared, "修正并确认", correction, Edit.answer("count:1:19","override"));
            assertEquals("2014-01-01", prepared.plan().find(1).find("B组").start);
        } else if (number == 10) {
            prepared = change(prepared, "纸质表另收，允许多队",
                    Edit.answer("outside:亲子品势", "outside"), Edit.answer("delegationMode", "multi"));
        }
        verifyPersisted(number,groups,items,prepared,bytes,LIVE ? "builder-live" : null);
    }

    /** Replay a frozen first draft with explicit human edits in a fresh schema. Never a live score. */
    @EnabledIfSystemProperty(named="builder.review",matches=".+")
    @ParameterizedTest(name = "人工复核 {0}")
    @CsvSource({
            "1,6,40", "2,5,66", "3,6,10", "4,4,16", "5,3,6",
            "6,6,27", "7,4,10", "8,6,20", "9,4,23", "10,6,31"
    })
    void reviewSavedDraft(int number, int groups, int items) throws Exception {
        assertFalse(LIVE, "修正回放不能使用在线模式");
        selectSample("%02d".formatted(number));
        Path archive = Path.of(System.getProperty("builder.review"));
        byte[] frozen = Files.readAllBytes(archive.resolve("first").resolve(sample+".json"));
        BuilderDraft state = json.readValue(frozen,BuilderDraft.class);
        var review = json.readTree(Files.readAllBytes(archive.resolve("review").resolve(sample+".json")));
        assertEquals(DraftStore.digest(frozen),review.path("draftHash").asString(),"人工复核必须对应这份首次草稿");
        assertEquals("Kimi 生成 · 本地校验",state.analysisMode);
        assertNull(state.incomplete,"不完整的草稿须重新读取，不能在回放中放行");
        assertEquals(1,state.history.size());
        assertTrue(state.plan.answers.isEmpty());
        var initial = json.readTree(Files.readAllBytes(archive.resolve(sample+"-initial.json")));
        // Compare both JSON documents using the same numeric representation for integral point values.
        assertEquals(json.readTree(frozen).required("plan"),initial.required("plan"));
        Path path;
        try (var files = Files.list(Path.of(System.getProperty("builder.samples")))) {
            path = files.filter(f -> f.getFileName().toString().startsWith(sample+"-")).findFirst().orElseThrow();
        }
        var bytes = Files.readAllBytes(path);
        assertEquals(SAMPLE_HASHES.get(number-1),DraftStore.digest(bytes));
        assertEquals(state.fileDigest,DraftStore.digest(bytes));
        var saved = store.insert(user.getId(),path.getFileName().toString(),bytes,state);
        View draft = builder.load(user.getId(),saved.id());
        assertEquals(initial.get("check"),json.valueToTree(draft.check()));
        var fixes = json.treeToValue(review.required("corrections"),Edit[].class);
        if (fixes.length > 0) draft = change(draft,"对照原文逐项修正",fixes);
        var confirmations = json.treeToValue(review.required("confirmations"),Edit[].class);
        assertTrue(Arrays.stream(confirmations).allMatch(e -> e.field().equals("answer")));
        if (confirmations.length > 0) draft = change(draft,"核对额外提示",confirmations);
        SampleRegulationExpectations.verify(number,draft.plan(),path.getFileName().toString());
        var prepared = change(draft, "补全联系人及隔离测试值", Edit.set("name",draft.plan().name+suffix),
                Edit.set("signupStart","2026-12-18T00:00"),Edit.set("contact","测试组委会"));
        if (number == 8) {
            prepared = change(prepared,"确认原文歧义",Edit.answer("deadline","inclusive"),
                    Edit.answer("boundary","inclusive"),Edit.answer(speedChoice(prepared),"level"),Edit.answer("multiple","yes"));
            assertEquals(2,prepared.plan().find(15).perLevel);
            assertTrue(prepared.plan().find(15).multiple);
        } else if (number == 9) {
            prepared = change(prepared,"修正规程矛盾",new Edit("start",1,"B组","2014-01-01"),
                    Edit.answer("count:1:19","override"));
        } else if (number == 10) {
            prepared = change(prepared,"确认纸质报名及分队",Edit.answer("outside:亲子品势","outside"),
                    Edit.answer("delegationMode","multi"));
        }
        assertTrue(times.isEmpty());
        verifyPersisted(number,groups,items,prepared,bytes,"builder-reviewed");
    }

    private void verifyPersisted(int number, int groups, int items, View prepared, byte[] bytes, String folder) throws Exception {
        assertTrue(prepared.check().ready(), prepared.check().toString());
        long eventId = commitSample(prepared);
        assertEquals(eventId, commitSample(prepared));
        assertArrayEquals(bytes, store.source(user.getId(), prepared.id()).bytes());
        var notes = String.join(" ", store.manual(user.getId(), false, eventId));
        for (String expectedNote : expectedNotes(number)) assertTrue(notes.replace(" ", "").replace("并级", "合并").contains(expectedNote.replace(" ", "")),
                expectedNote + " · " + notes);
        assertEquals(items, countItems(eventId));
        assertEquals(groups, jdbc.queryForObject("SELECT COUNT(*) FROM contest_group WHERE event_id=?", Integer.class, eventId));
        assertEquals("pending", jdbc.queryForObject("SELECT audit_status FROM event WHERE id=?", String.class, eventId));
        for (var project : scoring.load(eventId).projects()) {
            var expectedPoints = Set.of(3, 6, 9).contains(number)
                    ? Arrays.asList(7, 5, 4, 3, 2, 1, null, null) : Collections.nCopies(8, null);
            assertEquals(expectedPoints, project.points().stream().map(n -> n == null ? null : n.intValueExact()).toList());
        }
        var registration = new SampleSignupChecks(jdbc, signups, eventId, number);
        registration.verify();
        if (number == 4) extraProjectDoesNotConsumeTheRaceQuota(prepared,bytes);
        if (folder != null) {
            Path report = Files.createDirectories(Path.of("target", folder));
            Files.writeString(report.resolve(sample+"-verified.json"),json.writeValueAsString(Map.of(
                    "plan",prepared.plan(),"attempts",registration.results,"modelMs",times,
                    "review",prepared.history().stream().skip(LIVE ? 2 : 1).toList())));
            System.out.printf("Sample %02d verified through registration (%d attempts)%n",number,registration.results.size());
        }
    }

    static Set<String> expectedQuestions(int number) {
        return switch (number) {
            case 8 -> Set.of("deadline", "boundary", "speed:2", "multiple");
            case 9 -> Set.of("count:1:19");
            case 10 -> Set.of("outside:亲子品势", "delegationMode");
            default -> Set.of();
        };
    }

    static List<String> expectedNotes(int number) {
        return switch (number) {
            case 1 -> List.of("学籍");
            case 2 -> List.of("0.3 kg", "合并");
            case 3 -> List.of("第一名数量");
            case 5 -> List.of("总重", "出场顺序");
            case 6 -> List.of("减员", "第一名数量");
            case 7 -> List.of("音乐文件");
            case 8 -> List.of("分馆");
            case 9 -> List.of("学籍", "第一名数量");
            case 10 -> List.of("纸质报名表");
            default -> List.<String>of();
        };
    }

    private String speedChoice(View draft) {
        var ids = draft.check().pending().stream().map(Question::id)
                .filter(id -> id.startsWith("speed:") && id.endsWith(":2")).toList();
        assertEquals(1, ids.size());
        return ids.get(0);
    }

    private View acceptVerified(View draft, Edit expected) {
        assertNotNull(draft.pendingChange());
        assertEquals(List.of(expected), draft.pendingChange().edits());
        assertThrows(IllegalArgumentException.class, () -> commitSample(draft));
        return change(draft,"采纳已逐项核对的建议",new Edit("proposal",null,draft.pendingChange().id(),"accept"));
    }

    private View confirmRecommendations(View draft, Map<String,String> expected) {
        var last = draft.history().get(draft.history().size()-1);
        assertEquals(expected,last.proposedChoices(),last.assistant());
        assertTrue(draft.check().pending().stream().map(Question::id).toList().containsAll(expected.keySet()));
        assertThrows(IllegalArgumentException.class, () -> commitSample(draft));
        return change(draft,"人工点选确认",expected.entrySet().stream()
                .map(e -> Edit.answer(e.getKey(),e.getValue())).toArray(Edit[]::new));
    }

    private View change(View draft, String message, Edit... edits) {
        return builder.turn(user.getId(), draft.id(), new Request(draft.revision(), message, List.of(edits), false), step -> {});
    }

    private long commitSample(View draft) {
        return builder.commit(user, draft.id(), new Confirmation(draft.revision(), true, true, null), step -> {}).eventId();
    }
    private void extraProjectDoesNotConsumeTheRaceQuota(View prepared, byte[] file) {
        // Counterfactual: if a project cap was misfiled as an event cap, athlete three will be rejected here.
        var original = store.get(user.getId(),prepared.id(),false);
        var copy = store.insert(user.getId(),prepared.fileName(),file,original.state());
        var view = builder.load(user.getId(),copy.id());
        var expanded = change(view,"加开品势",Edit.set("name",view.plan().name + "加项"),
                new Edit("addProject",8,null,""),new Edit("addGroup",8,null,"青少年组"),
                new Edit("start",8,"青少年组","2012-01-01"),new Edit("end",8,"青少年组","2013-12-31"),
                new Edit("male",8,"青少年组","太极三章"),new Edit("female",8,"青少年组","太极三章"));
        assertTrue(expanded.check().ready(),expanded.check().toString());
        long event = commitSample(expanded);
        var extra = new BuilderSignupFixture(jdbc,signups,event) {};
        extra.openTestWindow();
        extra.unit();
        extra.add(15,"A组","横踢",1,extra.athlete("男","2013-02-01"));
        extra.add(15,"A组","横踢",2,extra.athlete("男","2013-02-01"));
        extra.add(8,"青少年组","太极三章",2,extra.athlete("女","2013-02-01"));
        extra.accept();
    }
}
