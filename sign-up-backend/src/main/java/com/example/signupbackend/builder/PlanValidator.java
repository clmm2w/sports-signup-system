package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlan.*;
import com.example.signupbackend.utils.ProjectCatalog;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

@Component
public class PlanValidator {
    private static final Pattern WEIGHT = Pattern.compile("(\\d{1,3}(?:\\.\\d+)?)kg(\\+)?");

    Check check(BuilderDraft draft, BuilderCapabilities.Available available) {
        EventPlan plan = draft.plan;
        Set<String> errors = new LinkedHashSet<>(draft.unsupported);
        if (draft.incomplete != null) errors.add(draft.incomplete);
        else if ((draft.unsupported.isEmpty() && draft.coverage.stream().anyMatch(part -> !part.projects() || !part.rules()))
                || draft.questions.stream().anyMatch(q -> q.id().equals("generationFallback") || q.id().equals("ruleFallback")))
            errors.add("这份草稿的规程分析未完成，请先重新核对。");
        List<String> warnings = new ArrayList<>();
        List<Question> pending = new ArrayList<>();
        if (!errors.isEmpty()) return new Check("暂不能完整创建", List.copyOf(errors), pending, warnings, plan.unmetAutomation());
        for (String rule : draft.mandatoryAutomation)
            errors.add("规程明确要求系统执行“" + rule + "”，平台暂不能完整执行。请修订规程或补齐系统能力后重新核对。");
        for (var rule : draft.mandatorySettings) {
            if (!rule.satisfiedBy(plan)) errors.add("规程要求系统强制执行“" + rule.label() + "”，请按原文调整配置，不能改由人工核验。");
        }
        for (Question q : draft.activeQuestions()) {
            String answer = plan.answers.get(q.id());
            if (answer == null || !currentAnswer(plan,q,answer)
                    || q.id().startsWith(QuotaReview.PREFIX) && !"wait".equals(answer)
                    && !QuotaReview.verified(draft,q.id(),answer)) pending.add(q);
            if (q.id().startsWith(QuotaReview.PREFIX) && "wait".equals(answer))
                errors.add("仍有名额的适用范围或数量待核实，请对照原文确认后再创建。");
            if (q.id().startsWith("promotionReview:")) {
                if ("wait".equals(answer)) errors.add("原越组条件无法完整执行，按你的选择暂停创建。");
                if ("strict".equals(answer)) warnings.add("经主办方确认，已取消相应越组条件，报名时全员须适龄。");
            }
            if (q.id().startsWith(EventQuotaDecision.PREFIX) && "wait".equals(answer))
                errors.add("全场名额的分配方式尚未明确，待主办方澄清后再创建。");
            if (q.id().equals("offlineRules") && !"manual".equals(answer) && answer != null)
                errors.add("请在启用 Kimi 后重新核对规程，或手动核对并配置报名规则。");
            if ((q.id().startsWith("exception:") || q.id().startsWith("section:")) && "required".equals(answer))
                errors.add("所选特殊条款暂不支持自动执行。请核对规则或选择由主办方处理。");
            if ("manual".equals(answer) && (q.id().startsWith("exception:") || q.id().startsWith("section:")))
                warnings.add("已选择由主办方处理“" + q.title() + "”");
            if ("ignore".equals(answer) && (q.id().startsWith("speed:") || q.id().startsWith("quota:")))
                warnings.add("已明确该条款不设人数上限。原问题为“" + q.title() + "”");
            if (q.id().startsWith("coverage:") && answer != null) {
                int code = Integer.parseInt(q.id().substring("coverage:".length()));
                boolean present = plan.projects.stream().anyMatch(project -> project.code == code);
                if ("configured".equals(answer) != present)
                    errors.add(SHORT.get(code) + "的确认结果与预览不一致，请补齐或调整项目。");
                else if (!present) warnings.add(SHORT.get(code) + "本次不开放线上报名。");
            }
            if (q.id().startsWith("outside:")) {
                String title = q.id().substring(8);
                Integer code = draft.paperProjectCodes.getOrDefault(title, exactCode(title));
                if (draft.paperRegistration(title) && code != null && plan.projects.stream().anyMatch(p -> p.code == code))
                    errors.add("“" + title + "”另收纸质报名表，但“" + SHORT.get(code) + "”仍在本次线上报名中，请核对后移除。");
                if ("outside".equals(answer)) warnings.add(title + (draft.paperRegistration(title)
                        ? "另收纸质报名表，不在本次线上报名中。" : "不在本次报名中，由主办方另行安排。"));
                else if (answer != null) errors.add(title + "暂不能自动配置。若必须一起报名，当前不能完整建赛。");
            }
        }
        for (String label : plan.exclusions) warnings.add(label + "已从草稿移出，本次不开放该项报名。");
        for (String topic : plan.acceptedManual) warnings.add("编排员已选择由主办方人工核对“" + topic + "”。");
        for (String rule : plan.unmetAutomation()) {
            String action = plan.requiredSettings.stream().anyMatch(r -> r.label().equals(rule))
                    ? "当前配置不符合要求，请核对范围和取值。" : BuilderCapabilities.requirement(rule).guidance();
            errors.add("你要求系统自动处理“" + rule + "”。" + action + "若接受人工处理，请明确选择人工核对。");
        }
        required(plan.name, "赛事名称", 200, errors);
        required(plan.host, "主办单位", 200, errors);
        required(plan.contact, "联系方式", 50, errors);
        required(plan.location, "比赛地点", 200, errors);
        try {
            var a = LocalDateTime.parse(plan.signupStart);
            var b = LocalDateTime.parse(plan.signupEnd);
            var c = LocalDateTime.parse(plan.gameStart);
            var d = LocalDateTime.parse(plan.gameEnd);
            if (!a.isBefore(b) || !b.isBefore(c) || !c.isBefore(d))
                errors.add("时间须依次为报名开始、报名截止、比赛开始、比赛结束。");
            if (a.getYear() < 1900 || d.getYear() > 9999) errors.add("请核对报名和比赛年份。");
        } catch (DateTimeException invalid) {
            errors.add("请补齐报名和比赛的起止日期、时刻。");
        }
        try {
            plan.entryPolicy().validateDefinition(plan.delegations);
        } catch (IllegalArgumentException invalid) {
            errors.add(invalid.getMessage());
        }
        if (plan.projects.isEmpty()) errors.add("未识别到可配置的竞赛项目，请核对组别和级别表。");
        for (Project p : plan.projects) {
            if (!available.supports(p.code) || available.projects().stream().noneMatch(item ->
                    item.getCode() == p.code && ProjectCatalog.normalizeName(item.getName()).equals(ProjectCatalog.normalizeName(p.name)))) {
                errors.add(p.name + "与当前项目库不匹配，请管理员核对编号和报名类型。");
            }
            if (p.groups.isEmpty()) errors.add(p.name + "缺少组别。");
            if (p.groups.size() > 50) errors.add(p.name + "超过 50 个年龄组，请核对是否有重复。");
            if (team(p.code) && (p.members == null || p.members < 2 || p.members > 100))
                errors.add("请填写" + SHORT.get(p.code) + "每组人数（2 至 100 人）。");
            if (!individual(p.code) && p.perLevel != null) errors.add("团体或混双不能使用个人级别人数限制。");
            if (!individual(p.code) && p.multiple) errors.add(p.name + "的组合不能设置个人多选。");
            if (individual(p.code) && plan.byMember(p)) errors.add(p.name + "是个人项目，不能按组合成员判重。");
            if ((p.perUnit != null && p.perUnit < 1) || (p.perLevel != null && p.perLevel < 1))
                errors.add(p.name + "的名额必须是正整数。");
            if (p.perDelegation != null && plan.delegations.isEmpty() && !plan.answers.containsKey("delegationMode")
                    && pending.stream().noneMatch(q -> q.id().equals("delegationMode")))
                warnings.add(SHORT.get(p.code) + "按代表队限额，当前每单位只开放一队。");
            if (p.perDelegation != null && p.perDelegation < 1)
                errors.add(p.name + "每支代表队的名额必须是正整数。");
            if (p.exclusiveGroup != null && plan.projects.stream().noneMatch(other ->
                    other != p && p.exclusiveGroup.equals(other.exclusiveGroup)))
                errors.add(SHORT.get(p.code) + "的互斥组“" + p.exclusiveGroup + "”只有一个项目，请加入其他项目或清空互斥组。");
            if (!p.points.isEmpty() && (p.points.size() > 8 || p.points.stream().anyMatch(v ->
                    v.signum() < 0 || v.scale() > 2 || v.compareTo(BigDecimal.valueOf(99999)) > 0)))
                errors.add(p.name + "积分从第 1 名连续填写，最多 8 个名次，保留两位小数。");
            if ("anchor".equals(plan.answers.get("younger:" + p.code)))
                warnings.add(SHORT.get(p.code) + "允许低龄上调，至少一人符合本组年龄，超龄不能下调。");
            List<LocalDate[]> ranges = new ArrayList<>();
            Set<String> groupNames = new HashSet<>();
            for (Group g : p.groups) {
                String title = SHORT.get(p.code) + g.name;
                if (g.name.isBlank() || g.name.length() > 25) errors.add(title + "的组名需为 1 至 25 字。");
                if (!groupNames.add(g.name.strip())) errors.add(title + "组名重复，请区分不同组别。");
                if ((g.maleTeams != null || g.femaleTeams != null) && !supportsTeamQuota(p.code))
                    errors.add(title + "不能按男、女设置团体队数上限。");
                if ((g.maleTeams != null && g.maleTeams < 1) || (g.femaleTeams != null && g.femaleTeams < 1))
                    errors.add(title + "的团体队数上限必须是正整数。");
                try {
                    LocalDate start = LocalDate.parse(g.start);
                    LocalDate end = LocalDate.parse(g.end);
                    if (start.isAfter(end) || start.getYear() < 1900 || end.getYear() > 9999 ||
                            (plan.gameStart.length() >= 10 && end.isAfter(LocalDate.parse(plan.gameStart.substring(0, 10)))))
                        errors.add(title + "出生日期范围不合理，请核对。");
                    if (ranges.stream().anyMatch(r -> !start.isAfter(r[1]) && !end.isBefore(r[0])))
                        errors.add(title + "与同项目其他组的出生日期重叠。");
                    ranges.add(new LocalDate[]{start, end});
                } catch (DateTimeException invalid) {
                    errors.add(title + "需要有效的出生日期范围。");
                }
                if ((p.code == PAIR || p.code == DANCE) && (!g.male.isEmpty() || !g.female.isEmpty()))
                    errors.add(title + "只能使用共用级别。");
                if ((p.code == FIGHT || p.code == TEAM) && !g.shared.isEmpty())
                    errors.add(title + "请分别填写男子、女子级别。");
                if (!g.shared.isEmpty() || p.code == PAIR || p.code == DANCE)
                    items(title + (p.code == PAIR ? "混双" : "不限性别"), g.shared, p.code, errors);
                if (p.code != PAIR && p.code != DANCE && (g.shared.isEmpty() || !g.male.isEmpty() || !g.female.isEmpty())) {
                    items(title + "男子", g.male, p.code, errors);
                    items(title + "女子", g.female, p.code, errors);
                }
                if (!g.shared.isEmpty() && !g.male.isEmpty() && p.code != TEAM_FORM)
                    errors.add(title + "不能同时配置不分性别和男女级别，请按原文核对。");
                if ((g.maleTeams != null && g.male.isEmpty()) || (g.femaleTeams != null && g.female.isEmpty()))
                    errors.add(title + "的男女队数上限需要对应的男子或女子项目，不能用于混合组。");
            }
            ranges.sort(Comparator.comparing(a -> a[0]));
            for (int i = 1; i < ranges.size(); i++) {
                if (ranges.get(i)[0].isAfter(ranges.get(i-1)[1].plusDays(1)))
                    warnings.add(SHORT.get(p.code) + "相邻年龄组有空档，请核对 " + ranges.get(i-1)[1] + " 至 " + ranges.get(i)[0] + "。");
            }
            compareCount(plan, p, draft.expected.get(p.code), p.count(), "count", pending, warnings);
            Integer expectedGroups = draft.expectedGroups.get(p.code);
            // “组别”可能指年龄组，也可能按年龄和性别分开计数。
            if (expectedGroups != null && expectedGroups != p.groups.size()) {
                int divisions = p.groups.stream().mapToInt(g -> (g.male.isEmpty() ? 0 : 1)
                        + (g.female.isEmpty() ? 0 : 1) + (g.shared.isEmpty() ? 0 : 1)).sum();
                compareCount(plan, p, expectedGroups, divisions, "divisions", pending, warnings);
            }
        }
        if (plan.count() > 1500) errors.add("级别数量超过本次可处理的 1500 项。");
        if (draft.pendingChange != null) errors.add("有待采纳的修改，请先采纳或放弃。");
        boolean missingOnly = !errors.isEmpty() && errors.stream().allMatch(s -> s.startsWith("请补充") || s.startsWith("请补齐"));
        String result = missingOnly ? (pending.isEmpty() ? "可建，需补充基本信息" : "可建，需补充基本信息并确认规则") : !errors.isEmpty() ? "暂不能完整创建"
                : !pending.isEmpty() ? "可建，需确认部分规则"
                : draft.reviewItems().isEmpty() && warnings.isEmpty() ? "可以直接创建" : "可以创建，部分规则需人工核对";
        return new Check(result, List.copyOf(errors), pending, warnings, plan.unmetAutomation());
    }

    /** Stale or pre-upgrade answers must not silently authorize a different limit. */
    private boolean currentAnswer(EventPlan plan, Question question, String answer) {
        String id = question.id();
        boolean projectQuota = id.startsWith("quota:") || id.startsWith("speed:");
        boolean eventQuota = id.startsWith(EventQuotaDecision.PREFIX);
        if ("custom".equals(answer) && (projectQuota || id.equals("deadline") || id.equals("unitConflict")))
            return true;
        if (question.choices().stream().noneMatch(c -> answer.equals(c.key()))) return false;
        if (id.startsWith("promotionReview:") && "strict".equals(answer))
            return "strict".equals(plan.answers.get("younger:" + id.split(":")[1]));
        if (!projectQuota && !eventQuota || "wait".equals(answer) || "ignore".equals(answer)) return true;
        int count = Integer.parseInt(id.substring(id.lastIndexOf(':') + 1));
        if (eventQuota) return switch (answer) {
            case "unit" -> Objects.equals(count,plan.unitLimit);
            case "team" -> !plan.delegations.isEmpty() && plan.delegations.stream().allMatch(n -> Objects.equals(n,count));
            default -> false;
        };
        var project = plan.find(id.startsWith("speed:") ? SPEED : Integer.parseInt(id.split(":")[1]));
        return switch (answer) {
            case "unit" -> Objects.equals(count, project.perUnit);
            case "team" -> Objects.equals(count, project.perDelegation);
            case "level" -> Objects.equals(count, project.perLevel);
            default -> false;
        };
    }

    private void compareCount(EventPlan plan, Project p, Integer expected, int actual, String kind,
                              List<Question> pending, List<String> warnings) {
        if (expected == null || expected == actual) return;
        String id = kind + ":" + p.code + ":" + actual;
        String unit = "count".equals(kind) ? " 项" : " 个组别";
        String mismatch = SHORT.get(p.code) + "原文共 " + expected + unit + "，当前 " + actual + unit + "。";
        if ("override".equals(plan.answers.get(id))) warnings.add(mismatch + "已确认差异。");
        else pending.add(new Question(id, mismatch + "请补齐或明确确认这个差异。",
                List.of(new Choice("override", "已核对，按当前数量创建"))));
    }

    private void required(String value, String label, int max, Set<String> errors) {
        if (value.isBlank()) errors.add("请补充" + label + "。");
        if (value.length() > max) errors.add(label + "不能超过 " + max + " 字。");
    }

    private void items(String label, List<String> values, int code, Set<String> errors) {
        if (values.isEmpty()) errors.add(label + "缺少级别或小项。");
        if (values.stream().distinct().count() != values.size()) errors.add(label + "存在重复级别。");
        if (String.join(",", values).length() > 500 || values.stream().anyMatch(s ->
                s.isBlank() || s.length() > 100 || s.matches("(?s).*[，,、;；\\n\\r].*")))
            errors.add(label + "级别名称过长或含分隔符。");
        if (code != FIGHT) return;
        double previous = 0;
        for (int i = 0; i < values.size(); i++) {
            var m = WEIGHT.matcher(values.get(i));
            if (!m.matches()) {
                errors.add(label + "体重格式应为 40kg 或 40kg+。");
                continue;
            }
            double weight = Double.parseDouble(m.group(1));
            if (m.group(2) != null) {
                if (i != values.size() - 1 || weight != previous)
                    errors.add(label + "的加号级别应紧跟相同重量的最高级别，并排在最后。");
            } else if (weight <= previous) errors.add(label + "体重须按从轻到重排列。");
            previous = weight;
        }
    }
}
