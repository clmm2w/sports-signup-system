package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="builder.pages",matches=".+")
@EnabledIfSystemProperty(named="builder.mysql.port",matches="[1-9][0-9]{3,4}")
@EnabledIfSystemProperty(named="builder.samples.live",matches="true")
@Timeout(290)
class LiveBuilderPageTableTest extends LiveBuilderFixture {
    @Test
    void appliesTheFirstHeaderToTheNextPageAndTheAppendixToBoth() throws Exception {
        selectSample("pages");
        byte[] bytes = BuilderPageTableTest.reviewedPdf();
        var pdf = new MockMultipartFile("file","竞赛规程.pdf","application/pdf",bytes);
        var draft = builder.analyze(user.getId(),pdf,"",s -> {});
        recordProposal(draft);
        assertEquals(2,times.size());
        verifyInitial(draft);
        var p = draft.plan();
        var ready = builder.turn(user.getId(),draft.id(),new Request(draft.revision(),"",
                List.of(Edit.set("contact","测试组委会"),Edit.set("name",p.name+suffix)),false),s -> {});
        assertTrue(ready.check().ready(),ready.check().toString());
        var saved = builder.commit(user,ready.id(),new Confirmation(ready.revision(),true,true,null),s -> {});
        assertEquals(18,countItems(saved.eventId()));
        assertEquals(4,events.findById(saved.eventId()).getMaxAthletesPerUnit());
        assertArrayEquals(bytes,store.source(user.getId(),ready.id()).bytes());
        new BuilderSignupFixture(jdbc,signups,saved.eventId()) {
            void exercise() {
                openTestWindow();
                unit();
                for (int i=0; i<2; i++) add(1,"松组","48kg+",1,athlete("男","2011-01-01"));
                for (int i=0; i<2; i++) add(1,"梅组","30kg+",1,athlete("女","2016-12-31"));
                accept();
                unit();
                for (int i=0; i<3; i++) add(1,"竹组","40kg",1,athlete("男","2014-12-31"));
                reject("每单位最多可报 2");
                unit();
                for (int i=0; i<2; i++) add(1,"松组","48kg",1,athlete("男","2011-01-01"));
                for (int i=0; i<2; i++) add(1,"竹组","33kg",1,athlete("女","2014-01-01"));
                add(1,"梅组","30kg+",1,athlete("女","2016-12-31"));
                reject("本场比赛每单位最多可报 4");
                unit();
                add(1,"梅组","32kg+",1,athlete("女","2015-01-01"));
                reject("性别");
            }
        }.exercise();
        Files.writeString(Path.of("target","builder-live","pages-verified.json"),
                json.writeValueAsString(Map.of("attempts",List.of("首尾放行","按级别拒绝","按全场拒绝","按性别拒绝"))));
    }

    static void verifyInitial(BuilderDraft.View draft) {
        assertEquals("Kimi 生成 · 本地校验",draft.analysisMode());
        assertEquals(1,draft.coverage().size());
        assertTrue(draft.coverage().get(0).projects() && draft.coverage().get(0).rules());
        var p = draft.plan();
        assertEquals("2027年霁峰跆拳道分级邀请赛",p.name);
        assertEquals("霁峰市跆拳道运动协会",p.host);
        assertEquals("岚溪体育馆",p.location);
        assertEquals("2027-06-08T00:00",p.signupStart);
        assertEquals("2027-07-02T17:30",p.signupEnd);
        assertEquals("2027-07-24T00:00",p.gameStart);
        assertEquals("2027-07-25T23:59",p.gameEnd);
        assertEquals(18,p.count());
        assertEquals(4,p.unitLimit);
        assertTrue(p.delegations.isEmpty());
        assertEquals(1,p.projects.size());
        var fight = p.find(1);
        assertEquals(3,fight.groups.size());
        assertEquals(2,fight.perLevel);
        assertNull(fight.perUnit);
        assertNull(fight.perDelegation);
        assertFalse(fight.multiple);
        assertTrue(fight.points.isEmpty());
        var boys = List.of("42kg,48kg,48kg+","36kg,40kg,40kg+","28kg,32kg,32kg+");
        var girls = List.of("38kg,44kg,44kg+","33kg,37kg,37kg+","26kg,30kg,30kg+");
        for (int i=0;i<3;i++) {
            var g = fight.find("松竹梅".charAt(i)+"组");
            assertEquals((2011+2*i)+"-01-01",g.start);
            assertEquals((2012+2*i)+"-12-31",g.end);
            assertEquals(boys.get(i),String.join(",",g.male));
            assertEquals(girls.get(i),String.join(",",g.female));
        }
        assertTrue(draft.sources().stream().anyMatch(s -> s.location().contains("3 页") && s.quote().contains("四名运动员")));
        assertTrue(draft.sources().stream().anyMatch(s -> s.location().contains("2 页") && s.quote().contains("梅组")));
        var notes = String.join("",draft.manual());
        assertTrue(notes.contains("证件原件") && notes.contains("复核体重") && notes.contains("领队"));
    }
}
