package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.EventPlan.Project;
import com.example.signupbackend.builder.RegulationLines.Line;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** The counted entity (unit, delegation, roster, athlete or action) matters as much as the number. */
final class RegistrationLimits {
    private final BuilderDraft draft;
    private final EventPlan plan;
    private final List<Line> lines;
    private final String text;

    RegistrationLimits(BuilderDraft draft, List<Line> lines, String text) {
        this.draft = draft;
        this.plan = draft.plan;
        this.lines = lines;
        this.text = text;
    }

    void collect() {
        delegations();
        unitTotals();
        for (Project p : plan.projects) {
            if (p.code == FIGHT || p.code == FORM) individual(p);
            if (p.code == SPEED) speed(p);
            if (team(p.code) || p.code == PAIR) roster(p);
        }
        Matcher exclusive = find("(?:个人)?竞技(?:和|与|、)(?:个人)?品势(?:不得|不可|禁止)兼报");
        if (exclusive != null && firm(exclusive) && has(FIGHT) && has(FORM)) {
            plan.find(FIGHT).exclusiveGroup = plan.find(FORM).exclusiveGroup = "竞技与品势";
            cite(exclusive, "跨项互斥");
        } else if (find("不得兼报|不可兼报|禁止兼报|只能选择一个项目") != null
                && !text.contains("两个动作不得兼报")) {
            draft.manual.add("请核实不同大项间的兼报限制，未配置互斥组的项目仍可兼报。");
        }
    }

    private void unitTotals() {
        // A limit scoped to a named project must never become an event-wide cap.
        var matches = Pattern.compile("(团体竞技|团体品势|个人竞技|个人品势|电子竞速|混双品势|跆拳道舞|幼儿体适能|击破|竞技|品势|竞速)?"
                + "(?:项目)?(?:每校|每个?单位)(?:合计|共)?(?:最多可?报|限报)([1-9][0-9]{0,4})名?运动员").matcher(text);
        var totals = new LinkedHashMap<Integer, LinkedHashSet<Integer>>();
        while (matches.find()) {
            if (!firm(matches)) continue;
            int scope = switch (matches.group(1) == null ? "" : matches.group(1)) {
                case "竞技", "个人竞技" -> FIGHT;
                case "品势", "个人品势" -> FORM;
                case "竞速", "电子竞速" -> SPEED;
                case "团体竞技" -> TEAM;
                case "团体品势" -> TEAM_FORM;
                case "混双品势" -> PAIR;
                case "跆拳道舞" -> DANCE;
                case "幼儿体适能" -> FITNESS;
                case "击破" -> BREAK;
                default -> -1;
            };
            String prefix = text.substring(Math.max(0, matches.start() - 15), matches.start());
            if (scope == -1 && (matches.group().startsWith("项目") ||
                    prefix.matches(".*(?:组|级别|项目|竞技|品势|竞速|击破|混双|跆拳道舞|体适能)[:,、]?"))) {
                draft.manual.add("发现局部名额条款，未作为全场上限，请按原文核对项目和组别。");
                cite(matches, "名额范围待核对");
                continue;
            }
            if (scope != -1 && !has(scope)) continue;
            totals.computeIfAbsent(scope, k -> new LinkedHashSet<>()).add(Integer.valueOf(matches.group(2)));
            cite(matches, scope == -1 ? "单位总名额" : SHORT.get(scope) + "单位名额");
        }
        totals.forEach((scope, values) -> {
            if (values.size() > 1) {
                String label = scope == -1 ? "全场" : SHORT.get(scope);
                draft.ask("unitTotal:" + scope, label + "的每单位运动员上限出现多个数值 " + values + "，请按原文核实后在预览中设置。",
                        new Choice("reviewed", "已核实当前设置"));
            } else if (scope == -1) plan.unitLimit = values.iterator().next();
            else plan.find(scope).perUnit = values.iterator().next();
        });
    }

    private boolean firm(Matcher match) {
        String prefix = text.substring(Math.max(0, match.start() - 18), match.start());
        if (!prefix.matches(".*(?:原则上|一般建议|建议|尽量)[^。，,;；]{0,12}")) return true;
        String note = "规程中的原则上限或建议不作为硬性拦截，请主办方核对。";
        if (!draft.manual.contains(note)) draft.manual.add(note);
        cite(match, "建议性规则");
        return false;
    }

    private void individual(Project p) {
        String name = p.code == FIGHT ? "竞技" : "品势";
        Matcher limit = find(name + "(?:每个|各|每一?)?(?:单项|级别|公斤级)(?:每队|每单位)?限报([1-9][0-9]{0,3})人");
        if (limit == null && plan.projects.size() == 1)
            limit = find("每单位每组别[、,]每性别[、,]每级别限报([1-9][0-9]{0,3})人");
        if (limit != null && firm(limit)) {
            p.perLevel = Integer.valueOf(limit.group(1));
            cite(limit, name + "名额");
        }
    }

    private void speed(Project p) {
        Matcher unit = find("(?:每(?:个)?单位电子竞速|(?:电子)?竞速按?每(?:个)?单位)(?:总共|合计|共)限报([1-9][0-9]{0,3})人");
        Matcher team = find("(?:每支代表队电子竞速|(?:电子)?竞速按?每支代表队)(?:合计|共)?限报([1-9][0-9]{0,3})人");
        if (unit != null && firm(unit)) {
            p.perUnit = Integer.valueOf(unit.group(1));
            cite(unit, "竞速单位名额");
        }
        if (team != null && firm(team)) {
            p.perDelegation = Integer.valueOf(team.group(1));
            cite(team, "竞速代表队名额");
            if (plan.delegations.isEmpty())
                draft.ask("delegationMode", "竞速按每支代表队限额。同一单位可以派多支代表队吗？",
                        new Choice("single", "每单位只派一队"), new Choice("multi", "允许多队，各队分别限额"));
        }
        if (team == null && unit == null) {
            Matcher limit = find("电子竞[速赛](?:.{0,70}?(?:每队|每单位|每支代表队))?限报([1-9][0-9]{0,3})人");
            if (limit != null) {
                int n = Integer.parseInt(limit.group(1));
                cite(limit, "竞速名额待确认");
                draft.ask("speed:" + n, "电子竞速“限报 " + n + " 人”按哪个范围计算？兼项在总人数中只计一次。",
                        new Choice("unit", "每单位共 " + n + " 人"),
                        new Choice("team", "每支代表队共 " + n + " 人"),
                        new Choice("level", "每单位按组别、性别及小项各 " + n + " 人"));
            }
        }
        if (p.groups.stream().noneMatch(g -> g.male.size() > 1 || g.female.size() > 1 || g.shared.size() > 1)) return;
        String subject = "(?:横踢[和与、]双飞踢|双飞踢[和与、]横踢|(?:电子)?竞速(?:的)?两个动作|竞速[^。；]{0,30}两个动作)";
        Matcher yes = find(subject + "(?:允许|可以|可)兼报");
        Matcher no = find(subject + "(?:不得|不可|禁止|不允许)兼报");
        if (yes != null) cite(yes, "竞速兼报");
        if (no != null) cite(no, "竞速兼报");
        if ((yes == null) == (no == null))
            draft.ask("multiple", "电子竞速允许同一人报多个小项吗？",
                    new Choice("yes", "允许兼报"), new Choice("no", "只报一项"));
        else p.multiple = yes != null;
    }

    private void roster(Project p) {
        Matcher once = switch (p.code) {
            case TEAM -> find("每名队员只能参加一队|团体竞技每人限报一队");
            case TEAM_FORM, PAIR -> find("每人每项只能参加一个组合(?:或组别)?");
            case DANCE -> find("跆拳道舞[^。；]{0,45}不得重复组队");
            default -> null;
        };
        if (once != null && firm(once)) {
            p.byMember = true;
            cite(once, SHORT.get(p.code) + "个人限项");
        }
        if (p.code != TEAM || plan.projects.stream().filter(project -> team(project.code)).count() != 1) return;
        Matcher limit = find("每单位每个?年龄组男[、,]?女各限报([1-9][0-9]{0,2})队");
        if (limit != null && firm(limit)) {
            for (var g : p.groups) g.maleTeams = g.femaleTeams = Integer.valueOf(limit.group(1));
            cite(limit, "团体竞技队数名额");
        }
    }

    private void delegations() {
        Matcher first = find("一队限(?:报)?([1-9][0-9]{0,3})人.{0,60}?二队不限人数");
        Matcher limit = find("(?:一支队伍|每支队伍|每支代表队|每队)(?:参赛|运动员)?人数(?:不得超过|不超过|限报)([1-9][0-9]{0,3})人");
        if (limit == null) limit = find("每(?:支代表)?队最多([1-9][0-9]{0,3})名运动员");
        Matcher multi = find("(?:同一|每个?)单位(?:可|可以|允许)(?:派|报)多支代表队");
        if (first != null) {
            plan.delegations.add(Integer.valueOf(first.group(1)));
            plan.delegations.add(null);
            draft.manual.add("多队报名会沿用最后一队的人数上限。二队不限人数，请人工核对分队顺序和队数。");
            cite(first, "代表队限额");
        } else if (limit != null && firm(limit) && (multi != null || find("2队|二队|两队") != null)) {
            int n = Integer.parseInt(limit.group(1));
            boolean three = find("原则上不超过[三3]个队") != null;
            plan.delegations.addAll(three ? List.of(n, n, n) : List.of(n, n));
            cite(limit, "代表队限额");
            Matcher onlyTwo = find("(?<!原则上)(?:仅设|仅限|最多可报|最多只能报)[两二2]支?(?:代表)?队");
            if (onlyTwo != null && firm(onlyTwo)) {
                plan.maxDelegations = 2;
                cite(onlyTwo, "代表队队数");
            }
            Matcher full = find("一队报满(?:后)?(?:方可|才能|才可)(?:开|报|组建)二队");
            if (full != null && plan.maxDelegations != null && firm(full)) {
                plan.requirePreviousFull = true;
                cite(full, "前队报满");
            } else if (plan.maxDelegations == null) {
                String count = three ? "原则上不超过三队，请人工核对队数。" : "请人工核对允许队数。";
                String check = find("(?:一队|一支队伍).{0,30}满.{0,30}(?:二队|2队)") == null
                        ? "" : "请审核一队是否报满再开二队。";
                draft.manual.add("多队报名会沿用最后一队的人数上限。" + count + check);
            }
        } else if (multi != null) {
            plan.delegations.add(null);
            cite(multi, "多队报名");
        }
    }

    private boolean has(int code) {
        return plan.projects.stream().anyMatch(p -> p.code == code);
    }

    private Matcher find(String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m : null;
    }

    private void cite(Matcher match, String label) {
        RegulationLines.cite(draft, lines, match, label);
    }
}
