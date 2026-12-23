package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.EventRegulationDocumentService.Document;
import com.example.signupbackend.service.MiniappAiRegulationEvidence.Assessment;
import com.example.signupbackend.service.MiniappAiRegulationEvidence.Status;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MiniappAiRegulationEvidenceTest {
    private static final String YOUTH_CLAUSE = "青年组：截至2026年8月31日，年满16周岁、不满18周岁。";
    private final MiniappAiRegulationEvidence evidence = new MiniappAiRegulationEvidence();

    @Test
    void portsAgentLabBoundariesAndKeepsTheLiteralCitation() {
        Event event = event();
        var result = evidence.lookup(event, document(event,
                block(1, "第 1 页", "二、报名时间\n报名截止时间为2026年8月20日。"),
                block(3, "第 3 页", "三、青年组年龄条件\n" + YOUTH_CLAUSE),
                block(4, "第 4 页", "成人组：截至2026年8月31日，年满18周岁、不满40周岁。")), "品势", "青年组", true);

        assertEquals(Status.VERIFIED, result.status());
        assertEquals("第 3 页", result.evidence().source().location());
        assertEquals(YOUTH_CLAUSE, result.evidence().source().quote());
        assertEquals(event.getRegulationFileName(), result.evidence().source().fileName());
        assertEquals(event.getRegulationUploadedAt(), result.evidence().source().uploadedAt());
        assertEquals(EventRegulationDocumentService.versionFor(event), result.evidence().source().version());
        var rule = result.evidence().rule();
        assertEquals(date("2026-08-31"), rule.referenceDate());
        assertEquals(date("2008-09-01"), rule.range().start());
        assertEquals(date("2010-08-31"), rule.range().end());
        assertEquals(Assessment.TOO_OLD, assess(rule, "2008-08-31"));
        assertEquals(Assessment.ELIGIBLE, assess(rule, "2008-09-01"));
        assertEquals(Assessment.ELIGIBLE, assess(rule, "2010-08-31"));
        assertEquals(Assessment.TOO_YOUNG, assess(rule, "2010-09-01"));
        assertEquals(Assessment.NEED_BIRTHDATE, rule.assess(date("2008-08-01"), date("2008-09-30")));
    }

    @Test
    void selectsTheExactProjectAndGroupAndRetainsSeparateHeadings() {
        Event event = event();
        String rightClause = "以2026年12月31日为基准日，年龄须在16周岁（含）至18周岁（不含）之间。";
        var document = document(event,
                block(0, "第 1 段", "项目：竞技"),
                block(0, "第 2 段", YOUTH_CLAUSE),
                block(0, "第 3 段", "品势项目"),
                block(0, "第 4 段", "青年组年龄要求"),
                block(0, "第 5 段", rightClause));
        var result = evidence.lookup(event, document, "品势", "青年组");

        assertEquals(Status.VERIFIED, result.status());
        assertEquals(rightClause, result.evidence().source().quote());
        assertEquals(List.of("品势项目", "青年组年龄要求"), result.evidence().source().scope().stream()
                .map(MiniappAiRegulationEvidence.Citation::quote).toList());
        assertEquals(date("2026-12-31"), result.evidence().rule().referenceDate());
        assertEquals(Status.NOT_FOUND, evidence.lookup(event, document, "品势", "年组", true).status());
        assertEquals(Status.NOT_FOUND, evidence.lookup(event, document, "双人品势", "青年组", true).status());
    }

    @Test
    void keepsTableCellsScopedAndRequiresAnExplicitBirthdateInterval() {
        Event event = event();
        String wrongRow = "竞技\t少年组\t出生日期在2012年1月1日至2012年12月31日（含首尾）。";
        String rightRow = "品势\t少年组\t出生日期须在２０１２年９月１５日至２０１４年１２月３１日（含首尾）。";
        var result = evidence.lookup(event, document(event,
                block(0, "第 1 个表格第 2 行", wrongRow),
                block(0, "第 1 个表格第 3 行", rightRow)), "品势", "少年组");

        assertEquals(Status.VERIFIED, result.status());
        assertEquals(rightRow, result.evidence().source().quote());
        assertEquals("第 1 个表格第 3 行", result.evidence().source().location());
        var rule = result.evidence().rule();
        assertNull(rule.referenceDate());
        assertEquals(Assessment.ELIGIBLE, assess(rule, "2012-09-15"));
        assertEquals(Assessment.NEED_BIRTHDATE, rule.assess(date("2012-09-01"), date("2012-09-30")));
        assertEquals(Assessment.ELIGIBLE, assess(rule, "2012-09-30"));
        assertEquals(Assessment.TOO_YOUNG, assess(rule, "2015-01-01"));
        assertEquals(Status.UNSUPPORTED, lookup(event, "品势·青年组：出生日期在2012年9月15日至2014年12月31日。").status());
    }

    @Test
    void declinesConflictingRulesEvenWhenOneHasAValidCitation() {
        Event event = event();
        assertEquals(Status.AMBIGUOUS, lookup(event, YOUTH_CLAUSE + "\n"
                + "青年组：截至2026年8月31日，年满14周岁、不满18周岁。").status());
        assertEquals(Status.UNSUPPORTED, lookup(event, YOUTH_CLAUSE + "\n"
                + "青年组：年龄可由主办方放宽。 ").status());
        assertEquals(Status.UNSUPPORTED, lookup(event, YOUTH_CLAUSE + "\n"
                + "所有组别年龄有特殊情况可另行认定。").status());
        assertEquals(Status.NOT_FOUND, lookup(event, "成人组：截至2026年8月31日，年满16周岁、不满18周岁。").status());
        assertEquals(Status.NOT_FOUND, lookup(event, "青少年组：截至2026年8月31日，年满16周岁、不满18周岁。").status());
    }

    @Test
    void refusesToBorrowAnAgeReferenceDateFromAnUnrelatedProvision() {
        Event event = event();
        assertEquals(Status.UNSUPPORTED, lookup(event, "报名截止时间为2026年8月20日。\n青年组：年满16周岁、不满18周岁。").status());
        assertEquals(Status.UNSUPPORTED, lookup(event, "青年组：截至2026年2月30日，年满16周岁、不满18周岁。").status());
        assertEquals(Status.UNSUPPORTED, lookup(event, "青年组：截至比赛当天，年满16周岁、不满18周岁。").status());
        assertEquals(Status.UNSUPPORTED, lookup(event, "青年组：以2026年8月31日，年满16周岁、不满18周岁。").status());
    }

    @Test
    void rejectsIllustrativeRulesAndResumesAtTheNextNumberedClause() {
        Event event = event();
        assertEquals(Status.NOT_FOUND, lookup(event, "一、年龄规则举例\n" + YOUTH_CLAUSE).status());
        var result = lookup(event, "一、报名示例\n" + YOUTH_CLAUSE + "\n二、青年组年龄条件\n"
                + "青年组：截至2026年12月31日，年满16周岁、不满18周岁。");
        assertEquals(Status.VERIFIED, result.status());
        assertEquals(date("2026-12-31"), result.evidence().rule().referenceDate());
    }

    @Test
    void capturesOnlyApplicableIntrinsicQualificationsAlongsideTheVerifiedAgeClause() {
        Event event = event();
        var regulation = document(event,
                block(0, "第 1 段", "本赛事参赛者须具有本地户籍。"),
                block(0, "第 2 段", "报名须上传学籍证明，现场携带证件。"),
                block(0, "第 3 段", "项目：竞技"),
                block(0, "第 4 段", "参赛者须通过选拔。"),
                block(0, "第 5 段", "项目：品势"),
                block(0, "第 6 段", YOUTH_CLAUSE + "参赛者需持资格证。"),
                block(0, "第 7 段", "成人组参赛资格"),
                block(0, "第 8 段", "仅限在校学籍。"),
                block(0, "第 9 段", "青年组须通过主办方选拔。"));
        var result = evidence.lookup(event, regulation, "品势", "青年组");

        assertEquals(Status.VERIFIED, result.status());
        assertEquals(List.of("第 1 段", "第 6 段", "第 9 段"), result.evidence().additionalConditions().stream()
                .map(MiniappAiRegulationEvidence.Citation::location).toList());
        assertEquals("本赛事参赛者须具有本地户籍。", result.evidence().additionalConditions().get(0).quote());
        assertEquals(Assessment.ELIGIBLE, assess(result.evidence().rule(), "2008-09-01"));
    }

    @Test
    void requiresExplicitProjectWhenTheSameGroupNameMayBeShared() {
        Event event = event();
        assertEquals(Status.NOT_FOUND, evidence.lookup(event, document(event, block(1, "第 1 页", YOUTH_CLAUSE)),
                "品势", "青年组").status());
        assertEquals(Status.VERIFIED, evidence.lookup(event, document(event, block(1, "第 1 页", "品势·" + YOUTH_CLAUSE)),
                "品势", "青年组").status());
        assertEquals(Status.NOT_FOUND, evidence.lookup(event, document(event, block(1, "第 1 页", "双人品势·" + YOUTH_CLAUSE)),
                "品势", "青年组", true).status());
    }

    @Test
    void refusesTheOldDocumentVersionAndWrongEvent() {
        Event event = event();
        Document oldVersion = document(event, block(1, "第 1 页", YOUTH_CLAUSE));
        event.setRegulationObjectKey("event-regulations/7/revised.docx");
        event.setRegulationUploadedAt(event.getRegulationUploadedAt().plusDays(1));
        assertEquals(Status.STALE, evidence.lookup(event, oldVersion, "品势", "青年组", true).status());
        event.setRegulationObjectKey(null);
        assertEquals(Status.STALE, evidence.lookup(event, oldVersion, "品势", "青年组", true).status());
        event.setId(8L);
        assertEquals(Status.STALE, evidence.lookup(event, oldVersion, "品势", "青年组", true).status());
        event.setAuditStatus("pending");
        assertEquals(Status.STALE, lookup(event, YOUTH_CLAUSE).status());
    }

    @Test
    void distinguishesAnExplicitlyUnrestrictedRuleAndDoesNotGuessTheLeapBirthdayPolicy() {
        Event event = event();
        var unrestricted = lookup(event, "青年组：不设年龄限制。").evidence().rule();
        assertNull(unrestricted.range());
        assertEquals(Assessment.ELIGIBLE, unrestricted.assess(null, null));
        var rule = lookup(event, "青年组：以2026年2月28日为基准日，年满14周岁、不满18周岁。").evidence().rule();
        assertEquals(Assessment.NEED_BIRTHDATE, rule.assess(date("2012-02-01"), date("2012-02-29")));
        assertEquals(Assessment.UNSUPPORTED_BIRTHDATE, assess(rule, "2012-02-29"));
        assertEquals(Assessment.UNSUPPORTED_BIRTHDATE, assess(rule, "2026-03-01"));
        assertEquals(Assessment.ELIGIBLE, assess(rule, "2012-02-28"));
    }

    private MiniappAiRegulationEvidence.Lookup lookup(Event event, String clauses) {
        return evidence.lookup(event, document(event, block(1, "第 1 页", clauses)), "品势", "青年组", true);
    }

    private static Document document(Event event, Block... blocks) {
        return new Document(event.getId(), EventRegulationDocumentService.versionFor(event), event.getRegulationFileName(),
                event.getRegulationUploadedAt(), EventRegulationDocumentService.Status.AVAILABLE, List.of(blocks));
    }

    private static Block block(int page, String location, String text) {
        return new Block(page, location, text);
    }

    private static Event event() {
        Event event = new Event();
        event.setId(7L);
        event.setAuditStatus("approved");
        event.setRegulationObjectKey("event-regulations/7/current.docx");
        event.setRegulationFileName("赛事规程.docx");
        event.setRegulationUploadedAt(LocalDateTime.of(2026, 8, 1, 10, 30));
        return event;
    }

    private static Assessment assess(MiniappAiRegulationEvidence.AgeRule rule, String birthdate) {
        return rule.assess(date(birthdate), date(birthdate));
    }

    private static LocalDate date(String iso) {
        return LocalDate.parse(iso);
    }
}
