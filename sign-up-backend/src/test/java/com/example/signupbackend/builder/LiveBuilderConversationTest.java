package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Isolate conversation quality from extraction. The initial draft and all messages are synthetic. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.samples.live", matches = "true")
@Timeout(480)
class LiveBuilderConversationTest extends LiveBuilderFixture {
    private View current;

    @Test
    void tentativeAndNegativeTurnsAreReadOnlyAndFivePoliciesSurviveApproval() throws Exception {
        selectSample("chat");
        String text = FIGHTING + """
                （二）个人品势比赛
                A组：2013年9月1日至2014年8月31日出生，男女分开。
                A组：太极四章
                """;
        var state = read(text);
        state.plan.contact = "测试组委会";
        state.plan.delegations.add(4);
        assertEquals(2,state.plan.projects.size());
        try (var document = new XWPFDocument(); var bytes = new ByteArrayOutputStream()) {
            (BASIC + text).lines().forEach(line -> document.createParagraph().createRun().setText(line));
            document.write(bytes);
            var draft = store.insert(user.getId(),"问答测试.docx",bytes.toByteArray(),state);
            current = builder.load(user.getId(),draft.id());
        }
        String frozen = json.writeValueAsString(current.plan());
        ask("这次每校就给十个名额吧",true);
        assertEquals(10,current.plan().unitLimit);
        undo();
        assertEquals(frozen,json.writeValueAsString(current.plan()));
        manual(Edit.set("unitLimit","10"));

        ask("如果每校只剩八人会怎么样？",false);
        ask("别改成七人，原样保留。",false);
        ask("每校总人数七人和每支代表队三人是两种方案，各有什么影响？",false);
        ask("就按这个办。",false);
        assertEquals(10,current.plan().unitLimit);

        ask("个人品势名额在不同代表队之间分开算，每支队伍最多两人，学校总数不动。",true);
        assertEquals(2,current.plan().find(8).perDelegation);
        assertNull(current.plan().find(1).perDelegation);
        ask("各校最多带三支代表队，前面一队的人报足了才能接着往下一队加人。",true);
        assertEquals(3,current.plan().maxDelegations);
        assertTrue(current.plan().requirePreviousFull);
        assertEquals(List.of(4),current.plan().delegations);
        ask("现在个人竞技跟个人品势只能二选一，一名选手只参加其中一个项目。",true);
        String exclusive = current.plan().find(1).exclusiveGroup;
        assertTrue(exclusive != null && !exclusive.isBlank());
        assertEquals(exclusive,current.plan().find(8).exclusiveGroup);

        var byHand = read(text);
        byHand.plan.contact = "测试组委会";
        byHand.plan.delegations.add(4);
        new PlanEditor(json).apply(byHand,List.of(Edit.set("unitLimit","10"),Edit.set("maxDelegations","3"),
                Edit.set("requirePreviousFull","true"),new Edit("perDelegation",8,null,"2"),
                new Edit("exclusiveGroup",1,null,exclusive),new Edit("exclusiveGroup",8,null,exclusive)),List.of());
        assertEquals(json.writeValueAsString(byHand.plan),json.writeValueAsString(current.plan()));
        manual(Edit.set("name",current.plan().name+suffix),Edit.set("signupStart","2026-12-18T00:00"));
        assertTrue(current.check().ready(),current.check().toString());
        long id = builder.commit(user,current.id(),new Confirmation(current.revision(),true,true,null),s -> {}).eventId();
        var stored = events.findById(id);
        assertEquals(current.plan().entryPolicy(),stored.entryPolicy());
        assertEquals("pending",stored.getAuditStatus());
        var attempts = new BuilderSignupFixture(jdbc,signups,id) {
            final List<String> results = new ArrayList<>();
            @Override void accept() {
                super.accept();
                results.add("报名已提交，待审核");
            }
            @Override String reject(String reason) {
                String message = super.reject(reason);
                results.add(message);
                return message;
            }
            long boy() { return athlete("男","2013-10-01"); }
            void fight(int count,int team) {
                for (int i=0;i<count;i++) add(1,"A组","32kg",team,boy());
            }
            void form(int count,int team) {
                for (int i=0;i<count;i++) add(8,"A组","太极四章",team,boy());
            }
            void verify() {
                openTestWindow();
                unit(); fight(4,1); fight(4,2); fight(2,3); accept();
                unit(); fight(4,1); fight(4,2); fight(3,3); reject("本场比赛每单位最多可报 10");
                unit(); fight(3,1); fight(1,2); reject("报满");
                unit(); fight(4,1); fight(4,2); fight(1,3); fight(1,4); reject("最多可报 3 支");
                unit(); long id=boy(); add(1,"A组","32kg",1,id); add(8,"A组","太极四章",1,id); reject("兼报");
                unit(); form(3,1); reject("每支代表队最多可报 2");
                unit(); fight(2,1); form(2,1); form(2,2); accept();
            }
        };
        attempts.verify();
        save(Map.of("turns",current.history(),"attempts",attempts.results,"modelMs",times));
        System.out.println("Chat verified through 7 signups");
    }

    @Test
    void independentReadingCanCorrectTwoExistingValuesButNeverOverridesAnOrganizerLimit() throws Exception {
        selectSample("recheck");
        String text = FIGHTING + "全场各项目合并统计，每间学校至多可选送十二名运动员。";
        var state = read(text);
        state.plan.contact = "测试组委会";
        state.plan.host = "最初抄错的单位";
        state.plan.find(1).find("A组").start = "2013-08-31";
        state.plan.unitLimit = 8;
        try (var document = new XWPFDocument(); var bytes = new ByteArrayOutputStream()) {
            (BASIC + text).lines().forEach(line -> document.createParagraph().createRun().setText(line));
            document.write(bytes);
            var draft = store.insert(user.getId(),"复核测试.docx",bytes.toByteArray(),state);
            current = builder.recheck(user.getId(),draft.id(),1,s -> {});
        }
        recordProposal(current);
        assertEquals(2,times.size());
        assertEquals("Kimi 已重新核对",current.analysisMode());
        assertEquals(json.writeValueAsString(state.plan),json.writeValueAsString(current.plan()));
        assertThrows(IllegalArgumentException.class,() -> builder.commit(user,current.id(),
                new Confirmation(current.revision(),true,true,null),s -> {}));
        var pending = current.check().pending();
        assertEquals(3,pending.size(),pending.toString());
        var choices = new ArrayList<Edit>();
        for (var q : pending) {
            assertTrue(q.id().startsWith("compare:"));
            boolean keep = q.title().contains("每单位");
            if (keep) assertTrue(q.title().contains("12"));
            choices.add(Edit.answer(q.id(),keep ? "keep" : "use"));
        }
        choices.add(Edit.set("name",state.plan.name+suffix));
        manual(choices.toArray(Edit[]::new));
        assertEquals("示例协会",current.plan().host);
        assertEquals("2013-09-01",current.plan().find(1).find("A组").start);
        assertEquals(8,current.plan().unitLimit);
        undo();
        assertEquals(json.writeValueAsString(state.plan),json.writeValueAsString(current.plan()));
        assertEquals(pending,current.check().pending());
        manual(choices.toArray(Edit[]::new));
        long id = builder.commit(user,current.id(),new Confirmation(current.revision(),true,true,null),s -> {}).eventId();
        var event = events.findById(id);
        assertEquals("pending",event.getAuditStatus());
        assertEquals("示例协会",event.getHost());
        assertEquals(8,event.getMaxAthletesPerUnit());
        assertEquals("2013-09-01 至 2014-08-31",jdbc.queryForObject(
                "SELECT years FROM contest_group WHERE event_id=?",String.class,id));
        save(Map.of("plan",current.plan(),"decisions",current.history(),"modelMs",times));
        System.out.println("Recheck verified two corrections, one retained limit, undo and readback");
    }

    private void save(Map<String,?> report) throws Exception {
        var folder = Files.createDirectories(Path.of("target","builder-live"));
        Files.writeString(folder.resolve(sample+"-verified.json"),json.writeValueAsString(report));
    }

    private void ask(String message, boolean edit) throws Exception {
        String before = json.writeValueAsString(current.plan());
        int calls = times.size();
        current = builder.turn(user.getId(), current.id(),new Request(current.revision(),message,List.of(),false),s -> {});
        var actual = current.history().get(current.history().size()-1);
        var report = Files.createDirectories(Path.of("target","builder-live","chat"));
        Files.writeString(report.resolve((calls+1)+".json"),json.writeValueAsString(Map.of(
                "turn",actual,"expectedEdit",edit,"planChanged",!before.equals(json.writeValueAsString(current.plan())),
                "current",current.plan())));
        assertEquals(calls+1,times.size(),message);
        assertFalse(actual.steps().stream().anyMatch(s -> s.contains("暂不可用")));
        assertTrue(modelAnswered(actual),actual.assistant());
        assertTrue(actual.changes().isEmpty(), "不可在确认前修改草稿");
        assertEquals(before,json.writeValueAsString(current.plan()));
        assertEquals(edit,current.pendingChange() != null,message+" · "+actual.assistant());
        if (edit) {
            var proposal = current.pendingChange();
            Files.writeString(report.resolve((calls+1)+"-proposal.json"),json.writeValueAsString(proposal));
            manual(new Edit("proposal",null,proposal.id(),"accept"));
            assertNull(current.pendingChange());
            assertEquals(proposal.changes(),current.history().get(current.history().size()-1).changes());
            assertNotEquals(before,json.writeValueAsString(current.plan()));
        }
    }

    private void undo() {
        current = builder.turn(user.getId(), current.id(),new Request(current.revision(),"",List.of(),true),s -> {});
    }

    private void manual(Edit... edits) {
        current = builder.turn(user.getId(),current.id(),new Request(current.revision(),"",List.of(edits),false),s -> {});
    }
}
