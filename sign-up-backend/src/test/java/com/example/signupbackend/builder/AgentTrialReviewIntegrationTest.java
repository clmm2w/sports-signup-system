package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Separate from the live score. Copy only matching synthetic first drafts, then use the same manual UI operations. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named = "builder.agent.review", matches = "true")
class AgentTrialReviewIntegrationTest extends BuilderDatabaseFixture {
    @Autowired AgentBuilderService v2;

    @ParameterizedTest
    @EnumSource(value = AgentTrialDocument.class, names = {"SHOAL","SILK","RIDGE","LAMP"})
    void simulatedOrganizerReview(AgentTrialDocument sample) throws Exception {
        Path root = Path.of("target","agent-trials");
        Path run;
        try (var all = Files.list(root)) {
            var matches = all.filter(d -> Files.exists(d.resolve(sample.name()+".docx"))).toList();
            assertEquals(1,matches.size(),"请单独保留待复查的一轮测试结果");
            run = matches.get(0);
        }
        String id = json.readTree(Files.readString(run.resolve("initial.json"))).get("id").asString();
        byte[] source = Files.readAllBytes(run.resolve(sample.name()+".docx"));
        var rows = jdbc.query("""
                SELECT d.state_json FROM ai_event_draft d JOIN user u ON u.id=d.owner_id
                WHERE d.id=? AND d.builder_version=2 AND d.event_id IS NULL AND d.source_file=?
                  AND d.title=? AND u.username LIKE 'test-%'
                """,(rs,i) -> json.readValue(rs.getString(1),BuilderDraft.class),id,source,sample.title);
        assertEquals(1,rows.size());
        var state = rows.get(0);
        assertEquals(DraftStore.digest(source),state.fileDigest);
        long owner = user.getId();
        var copy = store.insert(owner,"复查.docx",source,state,2);
        List<Edit> edits = new ArrayList<>();
        switch (sample) {
            case SHOAL -> edits.add(Edit.set("reviewNote","领队1人、教练2人，报到时检查证件，不占选手名额。"));
            case SILK -> {
                for (var q : state.questions) {
                    assertTrue(q.title().contains("报名截止"));
                    edits.add(Edit.answer(q.id(),"manual"));
                }
            }
            case RIDGE -> {
                edits.add(Edit.set("delegations","3"));
                edits.add(new Edit("perDelegation",8,null,""));
            }
            case LAMP -> {
                edits.add(Edit.set("unitLimit","3"));
                edits.add(Edit.set("reviewNote","经模拟主办方确认，各队共用本校三人名额。规程未规定额外证件及费用审核。"));
            }
            default -> throw new AssertionError();
        }
        edits.add(Edit.set("contact","测试组委会"));
        edits.add(Edit.set("name",sample.title+suffix));
        var prepared = v2.turn(owner,copy.id(),new Request(1,"按人工复核结果调整",edits,false),s -> {});
        assertTrue(prepared.check().ready(),prepared.check().toString());
        var confirmed = new Confirmation(prepared.revision(),true,true,null);
        var saved = builder.commit(user,copy.id(),confirmed,s -> {});
        assertEquals(saved.eventId(),builder.commit(user,copy.id(),confirmed,s -> {}).eventId());
        assertEquals("pending",events.findById(saved.eventId()).getAuditStatus());
        assertEquals(prepared.plan().count(),countItems(saved.eventId()));
        assertArrayEquals(source,store.source(owner,copy.id()).bytes());
        var checks = new AgentTrialSignups(jdbc,signups,saved.eventId(),sample);
        try {
            checks.verify();
        } finally {
            Files.writeString(run.resolve("review.json"), json.writeValueAsString(Map.of("edits",edits,
                    "attempts",checks.results,"saved",saved.eventId())));
        }
    }
}
