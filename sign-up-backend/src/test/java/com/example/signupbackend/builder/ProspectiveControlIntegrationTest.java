package com.example.signupbackend.builder;

import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.builder.ProspectiveBuilderCases.Case;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;

/** Validate the labels and the test harness without any model or parser. Never count as extraction. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
class ProspectiveControlIntegrationTest extends BuilderDatabaseFixture {
    static List<Case> cases() { return ProspectiveBuilderCases.ALL; }

    static byte[] file(String document) throws Exception {
        try (var doc = new XWPFDocument(); var bytes = new ByteArrayOutputStream()) {
            document.lines().forEach(line -> doc.createParagraph().createRun().setText(line));
            doc.write(bytes);
            return bytes.toByteArray();
        }
    }

    static List<String> values(String s) { return s.isBlank() ? List.of() : Arrays.asList(s.split(",")); }

    @ParameterizedTest(name="人工基准 {index}")
    @MethodSource("cases")
    void referenceAndRegistration(Case test) throws Exception {
        var d = new BuilderDraft();
        var plan = d.plan;
        plan.name = test.name() + suffix;
        plan.host = test.host();
        plan.location = test.place();
        plan.contact = "测试组委会";
        plan.signupStart = test.open();
        plan.signupEnd = test.close();
        plan.gameStart = test.game() + "T00:00";
        plan.gameEnd = test.finish() + "T23:59";
        plan.unitLimit = "T".equals(test.key()) ? Integer.valueOf(7) : test.unit();
        plan.maxDelegations = test.maxTeams();
        plan.delegations.addAll(test.teams());
        plan.requirePreviousFull = test.full();
        for (var def : test.projects()) {
            var p = new EventPlan.Project();
            p.code = def.code();
            p.name = NAMES.get(p.code);
            p.byMember = def.memberOnce();
            p.multiple = def.multiple();
            p.exclusiveGroup = test.exclusive() ? "互斥" : null;
            p.perLevel = "S".equals(test.key()) ? Integer.valueOf(2) : def.level();
            p.perUnit = def.unit();
            p.perDelegation = def.team();
            p.points = new ArrayList<>(values(def.scores()).stream().map(BigDecimal::new).toList());
            var g = new EventPlan.Group();
            g.name = def.group();
            g.start = def.from();
            g.end = def.to();
            g.male.addAll(values(def.male()));
            g.female.addAll(values(def.female()));
            g.shared.addAll(values(def.shared()));
            p.groups.add(g);
            plan.projects.add(p);
        }
        var stored = store.insert(user.getId(),"人工基准.docx",file(test.document()),d);
        var v = builder.load(user.getId(),stored.id());
        assertTrue(v.check().ready(),v.check().toString());
        var result = builder.commit(user,v.id(),new Confirmation(v.revision(),true,true,null),s -> {});
        var checks = new ProspectiveSignupChecks(jdbc,signups,result.eventId(),test);
        checks.verify();
        assertFalse(checks.results.isEmpty());
        System.out.printf("Control %s registration %d%n",test.key(),checks.results.size());
    }
}
