package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.EventPlan.Group;
import com.example.signupbackend.builder.EventPlan.Project;
import com.example.signupbackend.builder.RegulationLines.Line;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;
import java.util.regex.*;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static com.example.signupbackend.builder.RegulationHeader.*;

/** Offline recovery reader. Never supplies a preliminary draft to Kimi. */
@Component
public class TaekwondoReader {
    static final Pattern GROUP = Pattern.compile("(青年|少年|少儿|儿童|幼儿|[A-Za-z甲乙丙丁戊己庚辛壬癸])组(?:\\([^)]{1,14}\\))?");
    private static final Pattern WEIGHT = Pattern.compile("(?:\\d{1,3}(?:\\.\\d+)?)kg\\+?");
    private static final Pattern COUNT = Pattern.compile("(?:共|设)(\\d{1,4})个(?:级别|组别)");
    private static final Pattern POINTS = Pattern.compile("积分(?:为)?[:]?([\\d.、,]+)分");
    static final Pattern FORM_NAME = Pattern.compile("太极[一二三四五六七八1-8]章|高丽|金刚|太白|平原|格挡术");
    private static final Pattern LEVEL = Pattern.compile("初级|中级|高级|新手级|入门级|精英级");
    private static final Pattern SPEED_EVENT = Pattern.compile("双飞踢|横踢|前踢|侧踢|后踢|下劈");
    private static final Pattern SECTION = Pattern.compile("^[一二三四五六七八九十]+[、.](竞赛方法|比赛办法|竞赛办法|录取|奖励|经费|比赛经费|赛制)");
    private static final Map<Integer, Pattern> ADDITIONAL = Map.of(
            PAIR, Pattern.compile("混双|混合双人|男女双人品势"),
            TEAM_FORM, Pattern.compile("团体品势|品势团体赛|品势\\(团体\\)"),
            BREAK, Pattern.compile("击破(?:比赛|项目|赛|组|\\(|$)|跆拳道击破"),
            DANCE, Pattern.compile("跆拳道舞|跆舞比赛"),
            FITNESS, Pattern.compile("幼儿体适能|体适能比赛"),
            PK, Pattern.compile("(?i)品势\\(?PK"));
    private static final Pattern SPECIAL = Pattern.compile("混合团体竞技|混合团体品势|自由品势|亲子品势|亲子赛|品势双人男子|品势双人女子");

    public BuilderDraft parse(List<Block> blocks, LocalDate today) {
        List<Line> lines = RegulationLines.from(blocks);
        BuilderDraft draft = new BuilderDraft();
        draft.passages = blocks;
        if (lines.stream().noneMatch(l -> l.value().contains("跆拳道"))) {
            draft.unsupported.add("这份文件未识别到跆拳道赛事。请检查是否上传了完整的跆拳道规程。");
            return draft;
        }
        basics(draft, lines, today);
        new Sections(draft).parse(lines);
        return draft;
    }

    private void basics(BuilderDraft draft, List<Line> lines, LocalDate today) {
        EventPlan p = draft.plan;
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            String v = RegulationDates.normalize(line.value())
                    .replaceFirst("^(?:[一二三四五六七八九十]+[、.]|\\d+[、.])(?=(?:比赛|竞赛|举办)?(?:时间|地点))", "");
            if (v.matches("(?:比赛|竞赛|举办)?(?:时间|地点):?") && i + 1 < lines.size()) {
                Line next = lines.get(i + 1);
                if (!next.value().matches("^(?:[一二三四五六七八九十]+[、.]|\\d+[、.]).*")) {
                    v += RegulationDates.normalize(next.value());
                    line = new Line(next.location(), line.original() + " " + next.original(), v);
                }
            }
            if (v.matches("^(?:比赛|竞赛|举办)?时间:?.*") || v.contains("报名"))
                v = v.replaceAll("(?<=\\d)号", "日").replace("日至", "日-");
            boolean timedSignup = v.contains("报名") && v.matches(".*请于(?:\\d{4}年)?\\d{1,2}月\\d{1,2}日\\d{1,2}:\\d{2}前.*");
            if (v.matches("^(?:比赛|竞赛|举办)?时间:?\\d{1,2}月.*")
                    || (timedSignup && v.matches(".*请于\\d{1,2}月.*"))
                    || v.matches(".*报名于\\d{1,2}月.*(?:截止|截至).*")) {
                Matcher year = Pattern.compile("(20\\d{2})年").matcher(p.name);
                if (year.find()) {
                    v = v.replaceFirst("(时间:?|报名于|请于)(?=\\d{1,2}月)", "$1" + year.group());
                    draft.ask("calendarYear", "部分日期只写了月日，暂按赛名中的" + year.group() + "填写。请核对比赛和报名年份。",
                            new Choice("reviewed", "已核对预览中的年份"));
                }
            }
            if (i < 32 && v.contains("跆拳道") && v.contains("赛") && !v.contains("报名表")
                    && !v.contains("通知") && !v.contains("责任书") && !v.contains("举办")
                    && (p.name.isBlank() || v.endsWith("规程"))) {
                String title = line.original().replaceAll("\\s+", "");
                if (!v.contains("年") && i > 0 && lines.get(i - 1).value().matches(".*\\d{4}年.*"))
                    title = lines.get(i - 1).original().replaceAll("\\s+", "") + title;
                if (title.matches(".{2,150}赛(?:竞赛)?(?:规程)?") && !title.contains("。")) {
                    p.name = title.replaceFirst("(?<=赛)(?:竞赛)?规程$", "");
                    draft.cite("赛事名称", line.location(), title);
                }
            }
            if (p.host.isBlank() && v.contains("主办单位")) {
                String value = line.original().replaceFirst("^.*?主办单位\\s*[:：]?\\s*", "");
                if (value.isBlank() && i + 1 < lines.size()) value = lines.get(i + 1).original();
                p.host = value.strip().replaceAll("\\s+", " ");
                draft.cite("主办单位", line.location(), p.host);
            }
            if (p.location.isBlank() && v.matches("^(比赛|竞赛|举办)?地点:?.+")) {
                p.location = v.replaceFirst("^(比赛|竞赛|举办)?地点:?", "").replaceFirst("[。;]$", "");
                line.cite(draft, "比赛地点");
            }
            try {
                if (v.matches(".*报名(?:时间|日期|期限|起止时间):?\\d{4}年.+-.*") && p.signupEnd.isBlank()) {
                    var period = RegulationDates.game(v);
                    if (period != null && !period.start().equals(period.end())) {
                        p.signupStart = period.start() + "T00:00";
                        p.signupEnd = period.end() + "T23:59";
                        line.cite(draft, "报名时间");
                    }
                }
                if (p.gameStart.isBlank() && v.matches("^(比赛|竞赛|举办)?时间:?\\d{4}年.*")) {
                    var dates = RegulationDates.game(v);
                    if (dates != null) {
                        p.gameStart = dates.start() + "T00:00";
                        p.gameEnd = dates.end() + "T23:59";
                        line.cite(draft, "比赛日期");
                    }
                }
                if (v.contains("报名") && (timedSignup || v.contains("截止") || v.contains("截至") || v.contains("日前提交名单") || v.contains("日之前提交名单")
                        || v.matches(".*日(?:之)?前(?:完成|办理|提交|网上|统一|在线)?报名.*")) && p.signupEnd.isBlank()) {
                    p.signupEnd = RegulationDates.signup(v, true);
                    if (!p.signupEnd.isEmpty()) {
                        line.cite(draft, "报名截止");
                        if (v.contains("日前") || v.contains("日之前")) draft.ask("deadline", "规程要求在指定日期前报名，请向主办方确认是否含当天。",
                                new Choice("inclusive", "含当天，23:59 截止"), new Choice("previous", "前一天 23:59 截止"));
                    }
                }
                if (v.contains("报名开始") && p.signupStart.isBlank()) {
                    p.signupStart = RegulationDates.signup(v, false);
                    if (!p.signupStart.isBlank()) line.cite(draft, "报名开始");
                }
            } catch (DateTimeException invalid) {
                line.cite(draft, "日期待核对");
            }
        }
        readPrivateContact(draft, lines);
        finishDates(draft, today);
    }

    private static final class Sections {
        private final BuilderDraft draft;
        private final Map<Integer, Project> projects = new LinkedHashMap<>();
        private final Map<String, RegulationDates.Period> common = new LinkedHashMap<>();
        private final Map<String, String> titles = new HashMap<>();
        private final Set<String> changes = new LinkedHashSet<>();
        private List<String> speedItems = List.of();
        private int section = -1;
        private boolean jointForms;
        private boolean open;
        private boolean finished;

        Sections(BuilderDraft draft) { this.draft = draft; }

        void parse(List<Line> lines) {
            var table = WordFormTable.locate(lines);
            Line danceRange = null;
            for (int i = 0; i < lines.size(); i++) {
                if (!lines.get(i).value().contains("跆拳道舞比赛")) continue;
                for (Line candidate : lines.subList(i, Math.min(lines.size(), i + 4))) {
                    if (candidate.value().matches(".*不限男女.*人数[0-9]+-[0-9]+人.*")) danceRange = candidate;
                }
            }
            for (int i = 0; i < lines.size(); i++) {
                Line line = lines.get(i);
                String v = line.value();
                if (table != null && i == table.start()) {
                    table.read(lines, draft, project(FORM), project(PAIR), project(TEAM_FORM));
                    i = table.end();
                    section = -1;
                    jointForms = false;
                    continue;
                }
                if (SECTION.matcher(v).find() && !projects.isEmpty()) finished = true;
                // A scoring paragraph is not a project table. In offline mode leave the points blank.
                if (POINTS.matcher(v).find()) continue;
                if (finished) continue;
                if (danceRange != null && (v.contains("跆拳道舞") || line == danceRange)) {
                    outside("跆拳道舞（人数区间）", danceRange);
                    section = -1;
                    continue;
                }
                if (v.contains("品势王中王")) outside("品势王中王（赛后抽签）", line);
                if (v.contains("混合团体竞技") && !v.contains("个人竞技") && !v.contains("竞赛项目") && !v.contains("比赛项目")) {
                    outside("混合团体竞技", line);
                    section = -1;
                    continue;
                }
                Matcher special = SPECIAL.matcher(v);
                while (special.find()) outside(special.group(), line);
                v = special.replaceAll("");
                Set<Integer> extra = new TreeSet<>();
                for (var entry : ADDITIONAL.entrySet()) {
                    if (entry.getValue().matcher(v).find()) extra.add(entry.getKey());
                }
                for (int code : extra) {
                    project(code);
                    line.cite(draft, SHORT.get(code));
                }
                if (v.matches(".*(?:竞赛项目|比赛项目|设项)[:、].*")) {
                    String list = v.replaceFirst("^.*?(?:竞赛项目|比赛项目|设项):", "");
                    if (!list.equals(v)) readProjectList(line, list);
                    section = -1;
                    continue;
                }
                if (extra.containsAll(Set.of(PAIR, TEAM_FORM)) && !v.contains("个人品势")
                        && v.matches("(?:混双(?:品势)?、团体品势|团体品势、混双(?:品势)?)")) {
                    jointForms = true;
                    section = -1;
                    continue;
                }
                int heading = -1;
                if (extra.size() == 1) heading = extra.iterator().next();
                else if (v.matches(".*团体竞技(?:比赛|赛|项目|组别|级别|$).*")) heading = TEAM;
                else if (v.contains("电子竞速") || v.contains("电子竞赛项目")) heading = SPEED;
                else if (v.matches(".*品势(?:比赛|级别设置|年龄设置).*") || v.endsWith("个人品势")) heading = FORM;
                else if (v.matches(".*竞技(?:比赛|级别设置|年龄设置).*") || v.endsWith("个人竞技")) heading = FIGHT;
                if (heading >= 0) {
                    jointForms = false;
                    section = heading;
                    project(section);
                }
                Matcher count = COUNT.matcher(v);
                if (section >= 0 && count.find()) {
                    int n = Integer.parseInt(count.group(1));
                    if (count.group().endsWith("组别") && section != TEAM) draft.expectedGroups.put(section, n);
                    else draft.expected.put(section, n);
                    line.cite(draft, SHORT.get(section) + "总数");
                }
                if (section == FORM && v.contains("第一指定品势") && v.contains("第二指定品势")) {
                    i = readLevelTable(lines, i);
                    continue;
                }
                if (section == SPEED && SPEED_EVENT.matcher(v).find()) {
                    // An action often appears again in the very next sentence about dual entry.
                    var actions = matches(SPEED_EVENT, v).stream().distinct().toList();
                    if (speedItems.isEmpty() || actions.size() > speedItems.size()) {
                        speedItems = actions;
                        line.cite(draft, "竞速小项");
                    }
                }
                if (team(section)) {
                    Matcher teamSize = Pattern.compile("(\\d{1,2})人(?:为|一队|组成|组队|一组|/队)").matcher(v);
                    if (teamSize.find()) {
                        project(section).members = Integer.parseInt(teamSize.group(1));
                        line.cite(draft, "团体人数");
                    }
                }
                if (section == BREAK && line.original().contains("\t") && v.contains("正拳") && v.contains("手刀")) {
                    Matcher age = Pattern.compile("^(青年|少年|少儿|儿童)男女组\\(([^)]+)\\)").matcher(v);
                    if (age.find()) {
                        String key = age.group(1) + "组";
                        readAge(line, key, key, age.group(2));
                        items(BREAK, key, true, true, List.of("正拳", "手刀"), line);
                        continue;
                    }
                }
                if (section == FITNESS && v.contains("男女幼儿组") && v.contains("场地障碍赛")) {
                    readAge(line, "幼儿组", "幼儿组", v);
                    items(FITNESS, "幼儿组", true, true, List.of("场地障碍赛"), line);
                    continue;
                }
                v = v.replaceAll("青年(男、女|男女|男|女)组", "$1青年组");
                Matcher group = GROUP.matcher(v);
                if (!group.find()) continue;
                String key = group.group(1).toUpperCase(Locale.ROOT) + "组";
                String prefix = v.substring(0, group.start());
                String value = v.substring(group.end()).replaceFirst("^:", "");
                if (value.matches(".*\\d{4}.*") && (value.contains("出生") || value.contains("年")
                        || value.matches(".*\\d{4}[-./]\\d{1,2}[-./]\\d{1,2}.*"))) {
                    readAge(line, key, group.group(), value);
                    if ((section == FORM || section == PAIR || section == TEAM_FORM) && i + 2 < lines.size()
                            && lines.get(i+1).value().startsWith("预赛:") && lines.get(i+2).value().startsWith("决赛:")) {
                        String rounds = lines.get(i+1).value() + lines.get(i+2).value();
                        if (addRounds(section, key, rounds, line)) {
                            i += 2;
                            continue;
                        }
                    }
                    if (!WEIGHT.matcher(value).find() && !FORM_NAME.matcher(value).find() && !LEVEL.matcher(value).find())
                        continue;
                }
                if (jointForms) {
                    if (matches(FORM_NAME, value).size() == 2) {
                        addRounds(PAIR, key, value, line);
                        addRounds(TEAM_FORM, key, value, line);
                    }
                    continue;
                }
                boolean female = prefix.endsWith("女") || prefix.endsWith("女子");
                boolean male = prefix.endsWith("男") || prefix.endsWith("男子");
                boolean both = prefix.endsWith("男、女") || prefix.endsWith("男女");
                if (!male && !female && value.matches(".*男(?:子)?.*女(?:子)?.*") && section == FIGHT) {
                    int sep = value.indexOf('女');
                    items(FIGHT, key, true, false, matches(WEIGHT, value.substring(0, sep)), line);
                    items(FIGHT, key, false, true, matches(WEIGHT, value.substring(sep)), line);
                    continue;
                }
                if (!male && !female) {
                    male = value.startsWith("男");
                    female = value.startsWith("女");
                }
                if ((section == FORM || ADDITIONAL.containsKey(section)) && value.isBlank() && i + 1 < lines.size()
                        && FORM_NAME.matcher(lines.get(i + 1).value()).find()) value = lines.get(i + 1).value();
                if (value.isBlank()) continue;
                if (section == TEAM && (male || female)) {
                    Matcher total = Pattern.compile("(?:不超过|不得超过|≤)(\\d{1,3}(?:\\.\\d+)?)kg").matcher(value);
                    if (total.find()) {
                        String weights = String.join("/", matches(WEIGHT, value.substring(0, total.start())));
                        String item = (weights.isBlank() ? "" : weights + " · ") + "总重≤" + total.group(1) + "kg";
                        items(TEAM, key, male, female, List.of(item), line);
                    }
                } else if (section == FORM || ADDITIONAL.containsKey(section)) {
                    List<String> labels = matches(LEVEL, value);
                    if (labels.isEmpty()) labels = matches(FORM_NAME, value);
                    if (labels.isEmpty() && (section == BREAK || section == FITNESS || section == DANCE)
                            && value.matches("[\\p{IsHan}A-Za-z0-9、,]{2,80}")) labels = Arrays.asList(value.split("[、,]"));
                    if (!labels.isEmpty()) {
                        if (section == PAIR || section == DANCE || prefix.contains("不限男女") || prefix.contains("不分男女")) {
                            getGroup(section, key).shared.addAll(labels);
                            line.cite(draft, SHORT.get(section) + key);
                        } else items(section, key, male || both || !female, female || both || !male, labels, line);
                        if (v.endsWith("组")) draft.cite("指定品势", line.location(), key + " " + value);
                    }
                } else if ((male || female) && WEIGHT.matcher(value).find() && section != SPEED) {
                    items(FIGHT, key, male || both, female || both, matches(WEIGHT, value), line);
                }
            }
            for (int code : draft.expected.keySet()) project(code);
            for (var p : projects.values()) {
                if (p.groups.isEmpty() && !common.isEmpty()) {
                    for (String key : common.keySet()) getGroup(p.code, key);
                }
            }
            if (projects.containsKey(SPEED)) {
                for (Group g : projects.get(SPEED).groups) {
                    g.male = new ArrayList<>(speedItems);
                    g.female = new ArrayList<>(speedItems);
                }
            }
            draft.plan.projects.addAll(projects.values());
            if (!changes.isEmpty()) draft.ask("years", "疑似年份笔误，" + String.join("，", changes) + "。是否采用建议？",
                    new Choice("accept", "采用建议年份"), new Choice("custom", "已手动核对并修改"));
            if (open) draft.ask("boundary", "“以前 / 以后”按含边界处理，无起点从 1900 年算，无终点到比赛日。",
                    new Choice("inclusive", "按预览的日期范围"), new Choice("custom", "已手动调整边界"));
        }

        // PDF tables with merged group cells can be extracted column by column.
        // Only associate a consecutive run of group names with the immediately following levels.
        private int readLevelTable(List<Line> lines, int header) {
            int i = header + 1;
            while (i < lines.size()) {
                int first = i;
                while (i < lines.size() && lines.get(i).value().matches("[A-Z]组")) i++;
                if (first == i) break;
                int levels = i;
                while (i < lines.size()) {
                    Line row = lines.get(i);
                    Matcher level = Pattern.compile("^(入门|初级|中级|高级|精英)(?:级)?(?=太极|高丽)").matcher(row.value());
                    if (!level.find() || matches(FORM_NAME, row.value()).size() != 2) break;
                    for (int j = first; j < levels; j++) {
                        String key = lines.get(j).value();
                        items(FORM, key, true, true, List.of(level.group()), row);
                        proposeAge(FORM, key);
                    }
                    i++;
                }
                if (levels == i) return first - 1;
                draft.ask("formLevels", "个人品势表有合并单元格，请核对各组对应的级别和男女分组。预、决赛套路不分开报名。",
                        new Choice("reviewed", "已对照原表核实"));
            }
            return i - 1;
        }

        private void proposeAge(int code, String key) {
            Group target = getGroup(code, key);
            if (!target.start.isBlank() || !projects.containsKey(FIGHT)) return;
            for (Group source : projects.get(FIGHT).groups) {
                if (source.name.equals(key) && !source.start.isBlank()) {
                    target.start = source.start;
                    target.end = source.end;
                    draft.ask("formAges", "品势表未单列出生日期，暂用竞技同名组的年龄范围，请核对。",
                            new Choice("reviewed", "已核对品势年龄"));
                }
            }
        }

        private boolean addRounds(int code, String key, String value, Line line) {
            var forms = matches(FORM_NAME, value);
            if (forms.size() != 2) return false;
            String label = "预赛" + forms.get(0) + "/决赛" + forms.get(1);
            if (code == FORM) items(code, key, true, true, List.of(label), line);
            else getGroup(code, key).shared.add(label);
            if (jointForms) proposeAge(code, key);
            if (code == TEAM_FORM)
                draft.ask("teamFormGender", "团体品势暂按男女混合报名，请核对是否需要分男子、女子组及每组人数。",
                        new Choice("reviewed", "已核对分组和人数"));
            draft.cite(SHORT.get(code) + key, line.location(), line.original() + " " + value);
            return true;
        }

        private void readProjectList(Line line, String text) {
            String list = text.split("[。;]", 2)[0]
                    .replaceAll("(竞技|品势)\\((团体|个人)\\)", "$2$1")
                    .replaceAll("(?i)品势\\(PK\\)", "品势PK")
                    .replaceAll("\\([^()]*\\)", "");
            for (String entry : list.split("[、,和及]")) {
                String item = entry.replaceFirst("^(?:\\d+[.、]|跆拳道)", "").replaceFirst("(?:比赛|个人赛|项目)$", "");
                if (item.isBlank()) continue;
                int code = switch (item) {
                    case "竞技", "个人竞技", "竞技个人" -> FIGHT;
                    case "团体竞技", "竞技团体" -> TEAM;
                    case "团体品势", "品势团体" -> TEAM_FORM;
                    case "个人品势", "品势", "品势个人" -> FORM;
                    case "电子竞速", "电子竞赛" -> SPEED;
                    case "击破" -> BREAK;
                    case "舞", "跆舞" -> DANCE;
                    default -> -1;
                };
                if (code >= 0) project(code);
                else if (ADDITIONAL.values().stream().noneMatch(pattern -> pattern.matcher(entry).find())
                        && item.matches("[\\p{IsHan}a-zA-Z0-9]{2,24}")
                        && !item.matches(".*(?:年龄|组别|级别|设置|限报|项目共|人数|规定|划分).*"))
                    outside(item, line);
            }
        }

        private void outside(String name, Line line) {
            draft.ask("outside:" + name, "“" + name + "”暂不能自动配置，需要与其他项目一起报名吗？",
                    new Choice("required", "必须一起报名，暂停创建"),
                    new Choice("outside", "另行安排，本次只建其他项目"));
            line.cite(draft, "需另外配置");
        }

        private Project project(int code) {
            return projects.computeIfAbsent(code, k -> {
                Project p = new Project();
                p.code = code;
                p.name = NAMES.get(code);
                return p;
            });
        }

        private Group getGroup(int code, String key) {
            Project p = project(code);
            for (Group group : p.groups) if (group.name.startsWith(key)) return group;
            Group g = new Group();
            g.name = titles.getOrDefault(key, key);
            if (common.containsKey(key)) setDates(g, common.get(key));
            p.groups.add(g);
            return g;
        }

        private void setDates(Group g, RegulationDates.Period period) {
            g.start = period.start().toString();
            g.end = period.end() == null ? "" : period.end().toString();
        }

        private void readAge(Line line, String key, String title, String value) {
            String label = SHORT.getOrDefault(section, "通用年龄") + key;
            line.cite(draft, label);
            if (title.contains("(")) titles.put(key, title.replace('(', '（').replace(')', '）'));
            if (value.matches(".*(?<!\\d)200\\d{2}(?!\\d).*")) {
                Matcher typo = Pattern.compile("(?<!\\d)200(\\d\\d)(?!\\d)").matcher(value);
                if (typo.find()) changes.add(label + " " + typo.group() + " → 20" + typo.group(1));
                value = typo.replaceAll("20$1");
            }
            try {
                LocalDate lastDay = draft.plan.gameStart.isBlank() ? null : LocalDate.parse(draft.plan.gameStart.substring(0, 10));
                var range = RegulationDates.range(value, lastDay);
                if (range == null) return;
                open |= range.open();
                if (section < 0) common.put(key, range);
                else setDates(getGroup(section, key), range);
            } catch (DateTimeException invalid) {
                draft.suggestions.add(label + "有无效日期，请手动补全。");
            }
        }

        private void items(int code, String key, boolean male, boolean female, List<String> labels, Line line) {
            Group g = getGroup(code, key);
            if (male) g.male.addAll(labels);
            if (female) g.female.addAll(labels);
            line.cite(draft, SHORT.get(code) + key + (male && female ? "男女" : male ? "男子" : "女子"));
        }

        private List<String> matches(Pattern pattern, String text) {
            return pattern.matcher(text).results().map(MatchResult::group).toList();
        }
    }
}
