package com.example.signupbackend.builder;

import com.example.signupbackend.service.EventRegulationDocumentService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import org.springframework.mock.web.MockMultipartFile;

import com.example.signupbackend.builder.EventPlan.Project;
import com.example.signupbackend.builder.RegulationLines.Line;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

/**
 * Replay old drafts for regression of the editor, persistence and signup. This reader is
 * test-only. Its outputs must never be scored as a first reading or an offline AI result.
 */
final class LegacyRegulationFixture {
    private LegacyRegulationFixture() {}

    static BuilderDraft read(List<Block> blocks, LocalDate date) {
        var draft = new TaekwondoReader().parse(blocks, date);
        draft.analysisMode = "历史配置回放";
        if (!draft.unsupported.isEmpty()) return draft;
        var lines = RegulationLines.from(blocks);
        new Scoring(draft).read(lines);
        new TaekwondoRules().collect(draft, lines);
        for (var q : draft.questions) {
            if (!q.id().startsWith("outside:")) continue;
            var name = q.id().substring(8);
            if (draft.sources.stream().anyMatch(s -> s.label().equals("需另外配置")
                    && s.quote().contains(name) && s.quote().contains("纸质报名表")))
                draft.paperOnly.add(name);
        }
        return draft;
    }

    static BuilderDraft.View replay(BuilderDatabaseFixture fixture, MockMultipartFile file) throws Exception {
        var input = file.getBytes();
        String name = file.getOriginalFilename();
        var blocks = new EventRegulationDocumentService(null).extractDraft(name, input);
        var d = read(blocks, BuilderWorkflowTest.TODAY);
        long owner = fixture.user.getId();
        var saved = fixture.store.insert(owner, name, input, d);
        return fixture.builder.load(owner, saved.id());
    }

    private static final class Scoring {
        private static final Pattern POINTS = Pattern.compile("积分(?:为)?[:]?([\\d.、,]+)分");
        private final BuilderDraft draft;
        private final Map<Integer,Project> projects = new LinkedHashMap<>();

        Scoring(BuilderDraft draft) {
            this.draft = draft;
            draft.plan.projects.forEach(p -> projects.put(p.code,p));
        }

        void read(List<Line> lines) {
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.get(i);
                String v = line.value();
                if (i + 1 < lines.size() && v.matches(".*各(?:小项|项目)取前[一二三四五六七八1-8]名[。,]?")
                        && lines.get(i + 1).value().startsWith("第一至第")) {
                    var next = lines.get(i + 1);
                    String joined = v.replaceFirst("[。,]?$", "。") + next.value();
                    if (readPoints(new Line(line.location(), line.original() + next.original(), joined))) {
                        if (!next.location().equals(line.location())) next.cite(draft, "积分");
                        i++;
                        continue;
                    }
                }
                readPoints(line);
            }
        }

        private boolean readPoints(Line line) {
            String v = line.value();
            Matcher m = POINTS.matcher(v);
            if (!m.find()) return false;
            // A common schedule explicitly covering every item can apply across projects.
            if (v.matches(".*各(?:小项|项目)取前[一二三四五六七八1-8]名[。,]第一至第[一二三四五六七八1-8]名积分.*")) {
                var ranks = Pattern.compile("取前(.)名[。,]第一至第(.)名").matcher(v);
                var scores = Arrays.asList(m.group(1).split("[、,]"));
                if (ranks.find() && rank(ranks.group(1)) == scores.size() && rank(ranks.group(2)) == scores.size()
                        && scores.stream().allMatch(s -> s.matches("[0-9]{1,5}(?:[.][0-9]{1,2})?"))) {
                    var values = scores.stream().map(BigDecimal::new).toList();
                    for (Project p : projects.values()) if (p.points.isEmpty()) p.points = values;
                    line.cite(draft, "各小项积分");
                } else {
                    draft.manual.add("通用积分的名次与分值数量不一致，请核对原文。");
                    line.cite(draft, "积分待核对");
                }
                return true;
            }
            int code = v.contains("团体竞技") ? TEAM : v.contains("个人竞技") ? FIGHT
                    : v.contains("团体品势") ? TEAM_FORM : v.contains("混双") ? PAIR
                    : v.contains("品势") ? FORM : v.contains("电子") ? SPEED : -1;
            if (projects.containsKey(code)) {
                var scores = Arrays.stream(m.group(1).split("[、,]", -1)).toList();
                var positions = Pattern.compile("第([1-9](?:[、,]第?[1-9])+)名(?:次)?(?:的)?$").matcher(v.substring(0, m.start()));
                if (positions.find()) {
                    String[] ranks = positions.group(1).replace("第", "").split("[、,]");
                    boolean continuous = ranks.length == scores.size();
                    for (int i = 0; i < ranks.length; i++) continuous &= Integer.parseInt(ranks[i]) == i + 1;
                    if (!continuous) {
                        draft.manual.add(SHORT.get(code) + "积分名次不连续或分值数量不符，未按连续名次保存，请核对。");
                        line.cite(draft, "积分待核对");
                        return true;
                    }
                }
                if (scores.stream().allMatch(s -> s.matches("\\d{1,5}(?:\\.\\d{1,2})?")))
                    projects.get(code).points = scores.stream().map(BigDecimal::new).toList();
                if (code == TEAM_FORM && v.contains("混双") && projects.containsKey(PAIR)
                        && v.matches(".*团体品势、混双品势(?:、跆拳舞)?第.*")) {
                    projects.get(PAIR).points = projects.get(code).points;
                    line.cite(draft, "混双积分");
                }
                line.cite(draft, SHORT.get(code) + "积分");
            }
            return true;
        }

        private int rank(String text) {
            int n = "零一二三四五六七八".indexOf(text);
            return n > 0 ? n : Integer.parseInt(text);
        }

    }
}
