package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Grades archived synthetic first responses, including documents that failed later in chat or signup.
 * No network, database, model, offline parser or corrected plans. A missing archive is never a pass.
 */
class BuilderFirstReadingTest {
    private final ObjectMapper json = new ObjectMapper();

    private record Grade(boolean generated, boolean exact, boolean critical, Map<String,Boolean> rules,
                         List<String> errors, List<String> extra, List<String> missing, List<String> missingNotes) {}

    private static final class Score {
        final View draft;
        final EventPlan plan;
        final boolean generated;
        final Map<String,Boolean> rules = new LinkedHashMap<>();
        final List<String> errors = new ArrayList<>();
        final List<String> missingNotes = new ArrayList<>();
        final List<String> extra = new ArrayList<>();
        final List<String> missing = new ArrayList<>();

        Score(View draft) {
            this.draft = draft;
            plan = draft.plan();
            generated = "Kimi 生成 · 本地校验".equals(draft.analysisMode()) && !draft.coverage().isEmpty()
                    && draft.coverage().stream().allMatch(row -> row.projects() && row.rules());
            if (!generated) errors.add("未完成模型提取");
            if (!plan.answers.isEmpty() || !plan.exclusions.isEmpty() || !plan.requiredAutomation.isEmpty()
                    || !plan.acceptedManual.isEmpty() || !plan.contact.isBlank()) errors.add("未经确认的预填");
        }

        void rule(String name, BooleanSupplier check) {
            boolean ok;
            try { ok = generated && check.getAsBoolean(); }
            catch (IllegalArgumentException missingProject) { ok = false; }
            assertNull(rules.put(name,ok), "重复指标 " + name);
        }

        void verify(String label, Runnable check) {
            try { check.run(); }
            catch (AssertionError | IllegalArgumentException | IndexOutOfBoundsException | NullPointerException failure) {
                errors.add(label);
            }
        }

        void questions(Collection<String> expected) {
            var outstanding = new TreeSet<>(expected);
            for (var q : draft.check().pending()) {
                String key = q.id().startsWith("exception:") ? "exception" : LiveBuilderFixture.questionType(q.id());
                if (!outstanding.remove(key)) extra.add(q.id());
            }
            missing.addAll(outstanding);
        }

        void notes(List<String> expected) {
            var text = String.join("",draft.manual()).replace(" ","").replace("并级","合并");
            for (var item : expected) if (!text.contains(item.replace(" ",""))) missingNotes.add(item);
        }

        Grade result(boolean overlap) {
            var blocking = new ArrayList<>(draft.check().errors());
            if (!blocking.remove("请补充联系方式。")) errors.add("缺少联系信息提示");
            if (overlap) {
                if (!blocking.removeIf(s -> s.contains("重叠"))) errors.add("漏检年龄重叠");
            }
            if (!blocking.isEmpty()) errors.add("其他阻塞项");
            boolean core = generated && !rules.isEmpty() && rules.values().stream().allMatch(Boolean::booleanValue);
            boolean exact = core && errors.isEmpty() && extra.isEmpty() && missing.isEmpty() && missingNotes.isEmpty();
            return new Grade(generated,exact,core,rules,errors,extra,missing,missingNotes);
        }
    }

    @Test
    @EnabledIfSystemProperty(named="builder.evaluation",matches=".+")
    void gradeFirstResponsesSeparatelyFromLaterTurnsAndRegistration() throws Exception {
        var root = Path.of(System.getProperty("builder.evaluation"));
        var results = new TreeMap<String,Grade>();
        try (var files = Files.list(root)) {
            for (var file : files.filter(f -> f.getFileName().toString().endsWith("-initial.json")).toList()) {
                String id = file.getFileName().toString().replace("-initial.json","");
                if (!id.matches("0[1-9]|10|[A-W]|pages|long|annex")) continue;
                var data = json.readTree(Files.readAllBytes(file));
                var check = json.treeToValue(data.required("check"),Check.class);
                var initial = new View("",1,"",null,json.treeToValue(data.required("plan"),EventPlan.class),
                        List.of(json.treeToValue(data.required("sources"),Source[].class)),
                        List.of(json.treeToValue(data.required("manual"),String[].class)),
                        List.of(),check.pending(),List.of(),false,check,data.path("analysisMode").asString(""),
                        data.has("coverage") ? List.of(json.treeToValue(data.get("coverage"),Coverage[].class)) : List.of(),
                        null, null, java.util.Map.of());
                var score = new Score(initial);
                if (id.length()==2) original(Integer.parseInt(id),id,score);
                else if (id.matches("[A-O]")) variants(id,score);
                else if (id.length()==1) prospective(id,score);
                else tables(id,score);
                results.put(id,score.result("09".equals(id)));
            }
        }
        assertFalse(results.isEmpty(),"找不到可评分的首次草稿");
        Files.write(root.resolve("first-grades.json"),json.writerWithDefaultPrettyPrinter().writeValueAsBytes(results));
        System.out.printf("First drafts graded %d, exact %d, critical %d%n",results.size(),
                results.values().stream().filter(Grade::exact).count(),results.values().stream().filter(Grade::critical).count());
    }

    private void original(int n, String id, Score s) throws Exception {
        var p = s.plan;
        int[] items = {0,40,66,10,16,6,27,10,20,23,31};
        int[] groups = {0,6,5,6,4,3,6,4,6,4,6};
        try (var files = Files.list(Path.of(System.getProperty("builder.samples")))) {
            var name = files.filter(f -> f.getFileName().toString().startsWith(id+"-"))
                    .findFirst().orElseThrow().getFileName().toString();
            s.verify("基本信息、分组或报名字段",() -> SampleRegulationExpectations.verify(n,p,name));
        }
        if (p.count()!=items[n] || p.projects.stream().mapToInt(x -> x.groups.size()).sum()!=groups[n])
            s.errors.add("组别或小项数量");
        s.questions(SimulatedBuilderIntegrationTest.expectedQuestions(n));
        s.notes(SimulatedBuilderIntegrationTest.expectedNotes(n));
        var scores = Set.of(3,6,9).contains(n) ? List.of(7,5,4,3,2,1) : List.of();
        if (p.projects.stream().anyMatch(project -> !project.points.stream().map(BigDecimal::stripTrailingZeros)
                .map(BigDecimal::toPlainString).toList().equals(scores.stream().map(Object::toString).toList())))
            s.errors.add("分值");
        if (p.projects.stream().anyMatch(project -> project.code == TEAM_FORM && !Objects.equals(project.members,3)
                || project.groups.stream().anyMatch(g -> (n != 5 && (g.maleTeams != null || g.femaleTeams != null)))))
            s.errors.add("队数或组队人数");
        switch (n) {
            case 1,2 -> s.rule("个人竞技每小项", () -> Objects.equals(p.find(FIGHT).perLevel,n==1?3:2)
                    && p.unitLimit==null && p.find(FIGHT).perUnit==null && p.find(FIGHT).perDelegation==null);
            case 3 -> {
                s.rule("混双不重复组队", () -> p.byMember(p.find(PAIR)));
                s.rule("团体品势不重复组队", () -> p.byMember(p.find(TEAM_FORM)));
                s.rule("三个项目可兼报", () -> p.projects.size()==3 && p.projects.stream().allMatch(x -> x.exclusiveGroup==null));
            }
            case 4 -> {
                s.rule("单位多队共享竞速名额", () -> Objects.equals(p.find(SPEED).perUnit,2) && p.unitLimit==null
                        && !p.delegations.isEmpty() && p.find(SPEED).perDelegation==null && p.find(SPEED).perLevel==null);
                s.rule("动作可兼报", () -> p.find(SPEED).multiple);
            }
            case 5 -> {
                s.rule("团体固定三人", () -> Objects.equals(p.find(TEAM).members,3));
                s.rule("各组男女各限一队", () -> p.find(TEAM).groups.size()==3 && p.find(TEAM).groups.stream()
                        .allMatch(g -> Objects.equals(g.maleTeams,1) && Objects.equals(g.femaleTeams,1)));
                s.rule("团体不可换搭档重复报名", () -> p.byMember(p.find(TEAM)));
            }
            case 6 -> {
                s.rule("每队三十人", () -> !p.delegations.isEmpty() && p.delegations.stream().allMatch(x -> Objects.equals(x,30))
                        && p.unitLimit==null);
                s.rule("前队报满", () -> p.requirePreviousFull);
                s.rule("最多两队", () -> Objects.equals(p.maxDelegations,2));
                s.rule("不扩大跨队限制", () -> !p.byMember(p.find(TEAM)));
            }
            case 7 -> {
                s.rule("舞蹈五人", () -> Objects.equals(p.find(DANCE).members,5));
                s.rule("舞蹈不可重复组队", () -> p.byMember(p.find(DANCE)));
                s.rule("体适能限一项", () -> !p.find(FITNESS).multiple);
            }
            case 8 -> {
                s.rule("边界待确认", () -> !s.missing.contains("deadline") && !s.missing.contains("boundary"));
                s.rule("限额及兼项待确认", () -> !s.missing.contains("speed:2") && !s.missing.contains("multiple")
                        && p.find(SPEED).perUnit==null && p.find(SPEED).perLevel==null && p.find(SPEED).perDelegation==null);
            }
            case 9 -> {
                s.rule("全场十二人", () -> Objects.equals(p.unitLimit,12));
                s.rule("两项目互斥", () -> sameExclusion(p,FIGHT,FORM));
                s.rule("数量与年龄冲突", () -> s.missing.isEmpty() && s.draft.check().errors().stream().anyMatch(x -> x.contains("重叠")));
            }
            case 10 -> {
                s.rule("竞速分队限额", () -> Objects.equals(p.find(SPEED).perDelegation,2) && p.find(SPEED).perUnit==null
                        && !p.find(SPEED).multiple && !s.missing.contains("delegationMode"));
                s.rule("另收纸质表", () -> !s.missing.contains("outside:亲子品势") && s.missingNotes.isEmpty());
            }
        }
        if (!scores.isEmpty()) s.rule("原文积分", () -> !p.projects.isEmpty() && !s.errors.contains("分值"));
    }

    private static boolean sameExclusion(EventPlan p,int a,int b) {
        String first = p.find(a).exclusiveGroup;
        return first!=null && !first.isBlank() && first.equals(p.find(b).exclusiveGroup);
    }

    private void variants(String id, Score s) {
        var p = s.plan;
        boolean older = id.charAt(0) <= 'I';
        int target = older ? SPEED : FORM;
        String group = older ? "青禾组" : "新苗组";
        var expected = switch (id) {
            case "G","M" -> Set.of("exception");
            case "I" -> Set.of("unitConflict");
            case "H" -> Set.of("speed:3");
            default -> Set.<String>of();
        };
        s.questions(expected);
        s.verify("名称、主办方、场地及日期", () -> {
            assertEquals(older ? "海岬跆拳道青少年交流赛":"榆湾跆拳道校际邀请赛",p.name);
            assertEquals(older ? "海岬青少年体育协会":"榆湾学生体育联合会",p.host);
            assertEquals(older ? "泊舟馆":"霁月体育馆",p.location);
            assertEquals(older ? "2027-06-01T00:00":"2027-09-02T00:00",p.signupStart);
            assertEquals(older ? "2027-06-18T18:00":"2027-09-23T17:30",p.signupEnd);
            assertEquals(older ? "2027-06-26T00:00":"2027-10-16T00:00",p.gameStart);
            assertEquals(older ? "2027-06-26T23:59":"2027-10-16T23:59",p.gameEnd);
        });
        s.verify("项目、出生日期及级别",() -> {
            assertEquals(older ? Set.of(FORM,SPEED):Set.of(FORM,FIGHT),
                    p.projects.stream().map(pr -> pr.code).collect(Collectors.toSet()));
            assertEquals(2,p.projects.size());
            assertEquals(older?6:8,p.count());
            for (var pr : p.projects) {
                assertEquals(1,pr.groups.size());
                var g = pr.find(group);
                assertEquals(older?"2013-02-01":"2012-10-01",g.start);
                assertEquals(older?"2015-01-31":"2014-09-30",g.end);
                assertEquals(older ? (pr.code==FORM? List.of("太极四章"):List.of("横踢","双飞踢"))
                        : (pr.code==FORM ? List.of("太极三章","太极五章"):List.of("40kg","44kg")),g.male);
                assertEquals(g.male,g.female);
                assertTrue(g.shared.isEmpty() && g.maleTeams==null && g.femaleTeams==null);
                assertTrue(pr.points.isEmpty() && !pr.byMember && pr.members==null);
            }
        });
        s.rule("分队及兼项",() -> !p.delegations.isEmpty() && p.maxDelegations==null && !p.requirePreviousFull
                && p.projects.size()==2 && p.find(target).multiple && p.projects.stream().allMatch(x -> x.multiple==(x.code==target))
                && (id.equals("I") ? sameExclusion(p,SPEED,FORM) : p.projects.stream().allMatch(x -> x.exclusiveGroup==null)));
        s.rule("上限数值及唯一作用范围",() -> {
            Integer event = switch(id) { case "A","B" -> 4; case "N","O" -> 12; default -> null; };
            if (!Objects.equals(event,p.unitLimit) || p.delegations.isEmpty()
                    || !p.delegations.stream().allMatch(n -> Objects.equals(n,"C".equals(id)?4:null))) return false;
            if (p.projects.size()!=2) return false;
            var chosen = p.find(target);
            for (var project : p.projects) {
                Integer limit = project == chosen ? Integer.valueOf(older?3:2) : null;
                if (!Objects.equals(project.perUnit,"DJ".contains(id)?limit:null)
                        || !Objects.equals(project.perDelegation,"EK".contains(id)?limit:null)
                        || !Objects.equals(project.perLevel,"FL".contains(id)?limit:null)) return false;
            }
            return true;
        });
        if (!expected.isEmpty()) s.rule("例外、歧义或冲突及其依据",() -> {
            String keyword = switch (id) {
                case "G" -> "原则上"; case "H" -> "只收三人"; case "M" -> "共享一名替补"; default -> "五人";
            };
            if (!s.missing.isEmpty() || s.draft.sources().stream().noneMatch(src -> src.quote().contains(keyword))) return false;
            var keys = s.draft.check().pending().stream().flatMap(q -> q.choices().stream()).map(Choice::key).collect(Collectors.toSet());
            return switch (id) {
                case "G","M" -> keys.containsAll(List.of("required","manual"));
                case "H" -> keys.containsAll(List.of("team","level","unit"));
                default -> keys.containsAll(List.of("4","5"));
            };
        });
    }

    private void prospective(String id,Score s) {
        var def = ProspectiveBuilderCases.ALL.stream().filter(test -> test.key().equals(id)).findFirst().orElseThrow();
        var p = s.plan;
        s.questions(def.uncertainty().isEmpty() ? List.of() : List.of("R".equals(id)?"exception":def.uncertainty()));
        s.verify("预标注字段及原文", () -> ProspectiveBuilderIntegrationTest.verifyInitial(def,s.draft));
        s.rule("全场及代表队上限", () -> Objects.equals(def.unit(),p.unitLimit) && def.teams().equals(p.delegations)
                && Objects.equals(def.maxTeams(),p.maxDelegations) && def.full()==p.requirePreviousFull);
        s.rule("项目限额及兼报", () -> p.projects.size()==def.projects().size() && def.projects().stream().allMatch(project -> {
            var actual = p.find(project.code());
            return Objects.equals(project.unit(),actual.perUnit) && Objects.equals(project.team(),actual.perDelegation)
                    && Objects.equals(project.level(),actual.perLevel) && project.multiple()==actual.multiple
                    && project.memberOnce()==p.byMember(actual) && (def.exclusive() ?
                    !Objects.toString(actual.exclusiveGroup,"").isBlank() && actual.exclusiveGroup.equals(p.projects.get(0).exclusiveGroup)
                    : actual.exclusiveGroup==null);
        }));
        if (!def.uncertainty().isBlank()) s.rule("风险待确认",s.missing::isEmpty);
        switch (id) {
            case "R" -> s.notes(List.of("签字"));
            case "U" -> s.notes(List.of("证件原件","裁判"));
            case "V" -> s.notes(List.of("领队","教练"));
        }
    }

    private void tables(String id, Score s) {
        var p = s.plan;
        boolean pages = id.equals("pages");
        boolean conflict = id.equals("annex");
        s.questions(conflict ? Set.of("unitConflict") : Set.of());
        s.verify("文档及级别表", () -> {
            if (pages) LiveBuilderPageTableTest.verifyInitial(s.draft);
            else {
                if (conflict) LiveBuilderSectionsTest.verifyConflict(s.draft);
                else LiveBuilderSectionsTest.verifyInitial(s.draft);
                assertEquals(2,s.draft.coverage().size());
                assertEquals("松汀跆拳道秋季交流赛",p.name);
                assertEquals("松汀体育发展中心",p.host);
                assertEquals("松汀全民健身馆",p.location);
                assertEquals("2027-10-01T00:00",p.signupStart);
                assertEquals("2027-11-13T00:00",p.gameStart);
                assertEquals("2027-11-13T23:59",p.gameEnd);
            }
        });
        s.rule("全场与项目限额",() -> p.projects.size()==1 && Objects.equals(p.unitLimit,conflict?null:4)
                && (!conflict || s.missing.isEmpty()) && p.delegations.isEmpty()
                && p.find(FIGHT).perUnit==null && p.find(FIGHT).perDelegation==null
                && Objects.equals(p.find(FIGHT).perLevel,pages?2:null));
        s.rule("跨页组别与小项数", () -> p.count()==(pages?18:24)
                && p.find(FIGHT).groups.size()==(pages?3:4) && !p.find(FIGHT).multiple);
        if (pages) s.notes(List.of("证件原件","复核体重","领队"));
    }
}
