package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.EventPlan.Group;
import com.example.signupbackend.builder.EventPlan.Project;
import com.example.signupbackend.builder.RegulationLines.Line;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static com.example.signupbackend.builder.TaekwondoReader.FORM_NAME;

/** Three-column Word tables with one age list for individual, pair and team forms. */
record WordFormTable(int start, int header, int end, boolean belts) {
    private static final Pattern AGE = Pattern.compile(
            "(小学社团[A-Z]|青年|少年[甲乙]|少儿[甲乙]|儿童|幼儿|[A-Z])组");
    private static final Pattern TOTAL = Pattern.compile("共(\\d{1,4})个(?:级别|组别)");

    static WordFormTable locate(List<Line> lines) {
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            String v = line.value();
            if (v.matches("^(?:\\([一二三四五六七八九十]+\\))?品势比赛:?$")
                    || v.matches("^(?:\\([一二三四五六七八九十]+\\))?个人品势、团体品势、混双品势赛?$")) start = i;
            if (start < 0) continue;
            if (i > start && (v.matches("^[一二三四五六七八九十]+[、.].*")
                    || v.matches("^\\([一二三四五六七八九十]+\\)(?!品势).*"))) start = -1;
            if (start < 0 || !line.location().contains("个表格第")) continue;
            boolean belts = v.equals("分组色带指定品势");
            if (!belts && !v.equals("组别个人比赛品势混双、团体比赛品势")) continue;
            if (belts && !lines.get(start).value().contains("混双")) continue;
            String table = line.location().split("个表格第", 2)[0] + "个表格第";
            int end = i;
            while (end + 1 < lines.size() && lines.get(end + 1).location().startsWith(table)) end++;
            if (end > i) return new WordFormTable(start, i, end, belts);
        }
        return null;
    }

    void read(List<Line> lines, BuilderDraft draft, Project individual, Project pair, Project team) {
        var projects = List.of(individual, pair, team);
        LocalDate last = draft.plan.gameStart.isBlank() ? null : LocalDate.parse(draft.plan.gameStart.substring(0, 10));
        for (Line line : lines.subList(start, header)) {
            String v = line.value();
            if (v.contains("同性别三名队员")) {
                team.members = 3;
                line.cite(draft, "团体品势人数");
            }
            var count = TOTAL.matcher(v);
            if (count.find()) {
                int code = v.contains("团体品势") ? TEAM_FORM : v.contains("混双") ? PAIR : FORM;
                draft.expected.put(code, Integer.valueOf(count.group(1)));
                line.cite(draft, SHORT.get(code) + "总数");
            }
            var age = AGE.matcher(v.replace("青年(大学)", "青年").replace("男女", "").replace("男、女", ""));
            if (!v.contains("出生") || !age.find()) continue;
            String name = age.group();
            String text = v;
            if (v.matches(".*年\\d{1,2}月\\d{1,2}日-\\d{4}年31日出生.*")) {
                text = v.replaceFirst("年31日出生", "年12月31日出生");
                draft.ask("formMonth", "品势" + name + "出生止日缺少月份，暂按该年 12 月 31 日填写，请核实三个品势项目。",
                        new Choice("reviewed", "已核实出生止日"));
            }
            line.cite(draft, "品势年龄 · " + name);
            RegulationDates.Period dates = null;
            try {
                dates = RegulationDates.range(text, last);
            } catch (DateTimeException invalid) {
                draft.suggestions.add("请手动核对品势" + name + "出生日期。");
            }
            for (Project project : projects) {
                Group g = group(project, name);
                if (dates != null) {
                    g.start = dates.start().toString();
                    g.end = dates.end() == null ? "" : dates.end().toString();
                }
            }
        }
        lines.get(header).cite(draft, "品势表头");
        if (belts) {
            draft.ask("beltScope", "暂将色带表用于个人、混双和团体品势，个人分男女，团体暂按男女混合。请核对适用项目、性别和组队人数。",
                    new Choice("reviewed", "已对照原表核实"));
        }
        int expanded = 0;
        for (Line row : lines.subList(header + 1, end + 1)) {
            String[] cells = Normalizer.normalize(row.original(), Normalizer.Form.NFKC)
                    .replaceAll("[\\p{Z}\\r\\n\\u200e\\u200f]", "").split("\t", -1);
            var names = AGE.matcher(cells[0]).results().map(MatchResult::group).distinct().toList();
            if (cells.length != 3 || names.isEmpty() || !knownForms(cells[2]) || (!belts && !knownForms(cells[1]))) {
                row.cite(draft, "品势表待核对");
                draft.ask("formRow", "品势表中有未识别的组别或套路，请依据原表补齐级别。", new Choice("reviewed", "已核对并补齐"));
                continue;
            }
            List<String> solo = forms(cells[1]), joint = forms(cells[2]);
            if (belts) {
                String belt = cells[1].replaceFirst("\\(.*\\)$", "");
                if (belt.isBlank() && names.size() > 1) {
                    draft.ask("blankBelt", "“" + cells[2] + "”所在行未写色带，暂单列为报名项。请确认是否独立报名或调整归属。",
                            new Choice("reviewed", "已核实空白色带行"));
                }
                joint = joint.stream().map(f -> belt.isBlank() ? f : belt + "·" + f).toList();
                solo = joint;
            }
            expanded += names.size() * (2 * solo.size() + (belts ? 2 : 3) * joint.size());
            if (expanded > 1500) throw new IllegalArgumentException("品势表展开超过 1500 个报名项，请核对分组。");
            row.cite(draft, "指定品势");
            for (String name : names) {
                Group g = group(individual, name);
                g.male.addAll(solo);
                g.female.addAll(solo);
                group(pair, name).shared.addAll(joint);
                Group t = group(team, name);
                if (belts) t.shared.addAll(joint);
                else {
                    t.male.addAll(joint);
                    t.female.addAll(joint);
                }
            }
        }
    }

    private static boolean knownForms(String cell) {
        return !cell.isBlank() && FORM_NAME.matcher(cell).replaceAll("").matches("[、,*]*");
    }

    private static List<String> forms(String cell) {
        return FORM_NAME.matcher(cell).results().map(MatchResult::group).toList();
    }

    private static Group group(Project p, String name) {
        for (Group g : p.groups) if (g.name.equals(name)) return g;
        var g = new Group();
        g.name = name;
        p.groups.add(g);
        return g;
    }
}
