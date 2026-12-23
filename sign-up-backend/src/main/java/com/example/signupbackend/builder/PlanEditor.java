package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** Whitelist of reversible draft operations. No model/client field is bound to a database entity. */
@Component
final class PlanEditor {
    private final ObjectMapper json;

    PlanEditor(ObjectMapper json) { this.json = json; }

    BuilderDraft copyForPreview(BuilderDraft draft) {
        return json.readValue(json.writeValueAsBytes(draft), BuilderDraft.class);
    }

    /**
     * Some proposals repeat the selected answers as field assignments. Test the entire batch
     * against a temporary plan. A suggestion is never permission to apply even one of its edits.
     */
    boolean repeatsChoices(BuilderDraft current, List<Question> pending, Map<String,String> choices, List<Edit> edits) {
        if (choices.isEmpty() || edits.isEmpty() || edits.size() > 15
                || !edits.stream().allMatch(ModelEdits::isSetting)) return false;
        var preview = new BuilderDraft();
        // apply() clones the plan before editing. It only reads the question definitions and comparison data.
        preview.plan = current.plan;
        preview.questions = current.questions;
        preview.quotaReviews = current.quotaReviews;
        preview.originalSignupEnd = current.originalSignupEnd;
        preview.proposedEdits = current.proposedEdits;
        preview.comparisonBases = current.comparisonBases;
        var answers = pending.stream().filter(q -> choices.containsKey(q.id()))
                .map(q -> Edit.answer(q.id(), choices.get(q.id()))).toList();
        if (answers.size() != choices.size()) return false;
        apply(preview, answers, pending);
        return apply(preview, edits, pending).isEmpty();
    }

    List<String> apply(BuilderDraft d, List<Edit> edits, List<Question> pending) {
        return apply(d, edits, pending, () -> {});
    }

    List<String> apply(BuilderDraft d, List<Edit> edits, List<Question> pending, Runnable validate) {
        if (edits == null || edits.isEmpty() || edits.size() > 80)
            throw new IllegalArgumentException("请每次修改 1 至 80 项");
        var before = d.plan;
        d.plan = json.readValue(json.writeValueAsBytes(before), EventPlan.class);
        List<String> changes = new ArrayList<>();
        try {
            for (Edit e : edits) {
                if (e == null || e.field() == null || e.value() == null || e.value().length() > 650
                        || e.value().matches("(?s).*\\p{Cc}.*"))
                    throw new IllegalArgumentException("修改内容不完整或过长");
                update(d, e, changes, pending);
            }
            validate.run();
        } catch (RuntimeException ex) {
            d.plan = before;
            if (ex instanceof DateTimeException || ex instanceof NumberFormatException)
                throw new IllegalArgumentException("日期、名额或积分格式不正确");
            throw ex;
        }
        if (changes.isEmpty()) d.plan = before;
        else {
            if (d.undo.size() >= 12) d.undo.remove(0);
            d.undo.add(before);
        }
        return changes;
    }

    List<String> undo(BuilderDraft d) {
        if (d.undo.isEmpty()) throw new IllegalArgumentException("还没有可以撤销的修改");
        d.plan = d.undo.remove(d.undo.size() - 1);
        return List.of("已恢复到上一次修改前的配置，原始规程保持不变。");
    }

    private void update(BuilderDraft draft, Edit edit, List<String> log, List<Question> pending) {
        var p = draft.plan;
        String value = edit.value().strip();
        var field = edit.field();
        switch (field) {
            case "answer" -> answer(draft, edit.group(), value, log, pending);
            case "require" -> {
                var rule = AdmissionRequirement.from(p, edit);
                if (!p.requiredSettings.contains(rule)) {
                    p.requiredSettings.add(rule);
                    p.acceptedManual.remove(rule.label());
                    log.add(rule.label() + " → 必须由系统自动校验");
                }
            }
            case "automation" -> {
                String rule = edit.group();
                if ("manual".equals(value) && p.requiredSettings.removeIf(r -> r.label().equals(rule))) {
                    if (!p.acceptedManual.contains(rule)) p.acceptedManual.add(rule);
                    log.add(rule + " → 接受人工核对");
                    break;
                }
                if (rule == null || rule.isBlank() || rule.length() > 80 || rule.chars().anyMatch(Character::isISOControl)
                        || !Set.of("required", "manual").contains(value))
                    throw new IllegalArgumentException("无法识别需核对的规则");
                if ("required".equals(value) && !p.requiredAutomation.contains(rule)) {
                    p.acceptedManual.remove(rule);
                    p.requiredAutomation.add(rule);
                    log.add(rule + " → 必须由系统自动校验");
                } else if ("manual".equals(value) && p.requiredAutomation.remove(rule)) {
                    if (!p.acceptedManual.contains(rule)) p.acceptedManual.add(rule);
                    log.add(rule + " → 接受人工核对");
                }
            }
            case "name" -> set(log, "赛事名称", p.name, limited(value, 200), s -> p.name = s);
            case "host" -> set(log, "主办单位", p.host, limited(value, 200), s -> p.host = s);
            case "contact" -> set(log, "联系方式", p.contact, limited(value, 50), s -> p.contact = s);
            case "reviewNote" -> {
                if (!Objects.equals(value, p.reviewNote)) {
                    p.reviewNote = limited(value, 300);
                    log.add(value.isBlank() ? "已清空人工审核补充说明" : "已更新人工审核补充说明");
                }
            }
            case "location" -> set(log, "比赛地点", p.location, limited(value, 200), s -> p.location = s);
            case "gameStart" -> set(log, "比赛开始", p.gameStart, minute(value), s -> p.gameStart = s);
            case "gameEnd" -> set(log, "比赛结束", p.gameEnd, minute(value), s -> p.gameEnd = s);
            case "signupStart" -> set(log, "报名开始", p.signupStart, minute(value), s -> p.signupStart = s);
            case "signupEnd" -> {
                boolean changed = !p.signupEnd.equals(value);
                set(log, "报名截止", p.signupEnd, minute(value), s -> p.signupEnd = s);
                if (changed && draft.questions.stream().anyMatch(q -> q.id().equals("deadline"))) p.answers.put("deadline", "custom");
            }
            case "unitLimit" -> {
                int before = log.size();
                set(log, "每单位运动员总人数上限", p.unitLimit, value.isBlank() ? null : limit(value), v -> p.unitLimit = v);
                if (log.size() != before) EventQuotaDecision.edited(p,"unit");
                if (log.size() != before && draft.questions.stream().anyMatch(q -> q.id().equals("unitConflict")))
                    p.answers.put("unitConflict","custom");
            }
            case "maxDelegations" -> set(log, "每单位最多队数", p.maxDelegations,
                    value.isBlank() ? null : limit(value), v -> p.maxDelegations = v);
            case "requirePreviousFull" -> set(log, "前队报满后才能开下一队", p.requirePreviousFull,
                    flag(value), v -> p.requirePreviousFull = v);
            case "delegations" -> {
                List<Integer> limits = split(value).stream().map(s -> "不限".equals(s) ? null : limit(s)).toList();
                if (limits.size() > 10) throw new IllegalArgumentException("最多单独设置 10 队名额");
                boolean changed = !p.delegations.equals(limits);
                set(log, "各队人数上限", p.delegations, limits, v -> p.delegations = new ArrayList<>(v));
                if (changed) EventQuotaDecision.edited(p,"team");
                if (changed && draft.activeQuestions().stream().anyMatch(q -> q.id().equals("delegationMode")))
                    p.answers.put("delegationMode", limits.isEmpty() ? "single" : "multi");
            }
            default -> project(draft, edit, value, log);
        }
    }

    private void project(BuilderDraft draft, Edit edit, String value, List<String> log) {
        if (edit.code() == null) throw new IllegalArgumentException("请指定项目");
        if ("addProject".equals(edit.field())) {
            if (!NAMES.containsKey(edit.code()) || draft.plan.projects.stream().anyMatch(p -> p.code == edit.code()))
                throw new IllegalArgumentException("项目不支持或已添加");
            var project = new EventPlan.Project();
            project.code = edit.code();
            project.name = NAMES.get(edit.code());
            draft.plan.projects.add(project);
            draft.plan.exclusions.remove(SHORT.get(project.code));
            log.add("新增项目 · " + SHORT.get(project.code));
            return;
        }
        var p = draft.plan.find(edit.code());
        String title = SHORT.get(p.code);
        switch (edit.field()) {
            case "omitProject", "omitGroup" -> {
                String label = title;
                if ("omitGroup".equals(edit.field())) {
                    var group = p.find(edit.group());
                    p.groups.remove(group);
                    label += " " + group.name;
                } else {
                    draft.plan.projects.remove(p);
                    draft.plan.answers.remove("younger:" + p.code);
                    draft.plan.answers.keySet().removeIf(k -> k.startsWith("promotionReview:" + p.code + ":"));
                    draft.plan.answers.remove("member:" + p.code);
                    draft.plan.answers.keySet().removeIf(k -> k.startsWith("quota:" + p.code + ":"));
                    if (p.code == SPEED) draft.plan.answers.keySet().removeIf(k ->
                            k.equals("multiple") || k.startsWith("speed:") || k.equals("delegationMode"));
                }
                if (!draft.plan.exclusions.contains(label)) draft.plan.exclusions.add(label);
                log.add("移出本场报名 · " + label);
            }
            case "exclusiveGroup" -> set(log, title + " · 互斥组", p.exclusiveGroup,
                    value.isBlank() ? null : limited(value, 30), v -> p.exclusiveGroup = v);
            case "byMember" -> {
                if (!team(p.code) && p.code != PAIR) throw new IllegalArgumentException("只可调整团体或混双的判重方式");
                if (draft.activeQuestions().stream().anyMatch(q -> q.id().equals("member:" + p.code)))
                    throw new IllegalArgumentException("请在规则确认中选择判重方式");
                set(log, title + " · 按运动员判重", p.byMember, flag(value), v -> p.byMember = v);
            }
            case "perUnit", "perLevel", "perDelegation" -> {
                if ("perLevel".equals(edit.field()) && !individual(p.code))
                    throw new IllegalArgumentException("每级别人数上限仅适用于个人项目");
                Integer n = value.isEmpty() ? null : limit(value);
                int before = log.size();
                if ("perUnit".equals(edit.field())) set(log, title + " · 每单位总人数", p.perUnit, n, v -> p.perUnit = v);
                else if ("perDelegation".equals(edit.field())) set(log, title + " · 每支代表队", p.perDelegation, n, v -> p.perDelegation = v);
                else set(log, title + " · 每单位每级别", p.perLevel, n, v -> p.perLevel = v);
                if (log.size() != before) {
                    String scope = switch (edit.field()) {
                        case "perUnit" -> "unit";
                        case "perDelegation" -> "team";
                        default -> "level";
                    };
                    // Only invalidate the answer that placed a value in this exact field.
                    // A different limit on the same project cannot resolve an unanswered scope.
                    p.quotaOwners.remove(scope);
                    draft.plan.answers.replaceAll((id, answer) -> scope.equals(answer)
                            && (id.startsWith("quota:" + p.code + ":") || p.code == SPEED && id.startsWith("speed:"))
                            ? "custom" : answer);
                }
            }
            case "members" -> {
                if (!team(p.code)) throw new IllegalArgumentException("仅团体项目可设置组队人数");
                set(log, title + " · 每组人数", p.members, limit(value), v -> p.members = v);
            }
            case "multiple" -> {
                if (!individual(p.code)) throw new IllegalArgumentException("只有个人项目可以设置个人多选");
                if (!Set.of("true", "false").contains(value)) throw new IllegalArgumentException("兼报选项无效");
                set(log, title + " · 兼项", p.multiple, Boolean.valueOf(value), v -> p.multiple = v);
                if (p.code == SPEED) draft.plan.answers.put("multiple", p.multiple ? "yes" : "no");
            }
            case "points" -> set(log, title + " · 积分", p.points,
                    split(value).stream().map(s -> {
                        if (!s.matches("\\d{1,5}(?:\\.\\d{1,2})?")) throw new IllegalArgumentException("积分只能填写非负数，最多两位小数");
                        return new BigDecimal(s);
                    }).toList(), v -> p.points = v);
            case "addGroup" -> {
                if (p.groups.size() >= 50 || value.isBlank() || value.length() > 25
                        || p.groups.stream().anyMatch(g -> g.name.equals(value)))
                    throw new IllegalArgumentException("组名重复、过长或组数超出限制");
                var g = new EventPlan.Group();
                g.name = value;
                p.groups.add(g);
                draft.plan.exclusions.remove(title + " " + value);
                log.add(title + " · 新增 " + value);
            }
            case "male", "female", "shared", "start", "end", "maleTeams", "femaleTeams" -> {
                var g = p.find(edit.group());
                String label = title + " " + g.name;
                switch (edit.field()) {
                    case "start" -> set(log, label + " · 出生起日", g.start, LocalDate.parse(value).toString(), v -> g.start = v);
                    case "end" -> set(log, label + " · 出生止日", g.end, LocalDate.parse(value).toString(), v -> g.end = v);
                    case "male" -> set(log, label + " · 男子", g.male, split(value), v -> g.male = v);
                    case "female" -> set(log, label + " · 女子", g.female, split(value), v -> g.female = v);
                    case "shared" -> set(log, label + " · 共用级别", g.shared, split(value), v -> g.shared = v);
                    case "maleTeams", "femaleTeams" -> {
                        if (!supportsTeamQuota(p.code)) throw new IllegalArgumentException("队数上限仅限按男、女分组的团体项目");
                        Integer max = value.isEmpty() ? null : limit(value);
                        if ("maleTeams".equals(edit.field())) set(log, label + " · 男子队数", g.maleTeams, max, v -> g.maleTeams = v);
                        else set(log, label + " · 女子队数", g.femaleTeams, max, v -> g.femaleTeams = v);
                    }
                }
            }
            default -> throw new IllegalArgumentException("暂不支持修改该字段");
        }
    }

    private void answer(BuilderDraft draft, String id, String value, List<String> log, List<Question> pending) {
        var q = java.util.stream.Stream.concat(draft.activeQuestions().stream(), pending.stream())
                .filter(item -> item.id().equals(id)).findFirst().orElseThrow(() -> new IllegalArgumentException("问题已变化，请刷新"));
        var choice = q.choices().stream().filter(c -> c.key().equals(value)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("请使用有效的确认选项"));
        var p = draft.plan;
        String old = p.answers.get(id);
        if (value.equals(old) && pending.stream().noneMatch(item -> item.id().equals(id))) return;
        if (id.startsWith("compare:") && value.equals("use")) {
            Edit proposal = draft.proposedEdits.get(id);
            if (proposal == null || "answer".equals(proposal.field()))
                throw new IllegalArgumentException("复核项已变化，请重新核对");
            Object target = p;
            if (proposal.code() != null) {
                var project = p.find(proposal.code());
                target = proposal.group() == null ? project : project.find(proposal.group());
            }
            var fields = json.convertValue(target, Map.class);
            if (!fields.containsKey(proposal.field()) ||
                    !ProposalComparison.encode(fields.get(proposal.field())).equals(draft.comparisonBases.get(id)))
                throw new IllegalArgumentException("复核后该设置已变化。请保留当前设置或重新核对，避免覆盖后续修改。");
            update(draft,proposal,log,pending);
        } else if (id.startsWith("promotionReview:") && "strict".equals(value)) {
            p.answers.put("younger:" + id.split(":")[1],"strict");
        } else if (id.startsWith(QuotaReview.PREFIX)) {
            if (!"wait".equals(value) && !QuotaReview.verified(draft,id,value))
                throw new IllegalArgumentException("预览中的名额与核对选项不一致，请先在预览中补齐对应的范围和数值。");
        } else if (id.startsWith(EventQuotaDecision.PREFIX)) {
            EventQuotaDecision.apply(p,id,value);
        } else if (id.startsWith("speed:") || id.startsWith("quota:")) {
            var project = p.find(id.startsWith("speed:") ? SPEED : Integer.parseInt(id.split(":")[1]));
            int n = Integer.parseInt(id.substring(id.lastIndexOf(':') + 1));
            // Unknown provenance (including older drafts) must never authorize deleting a cap.
            var owners = project.quotaOwners.get(old);
            if (owners != null && owners.remove(id) && owners.isEmpty()) {
                project.quotaOwners.remove(old);
                if ("unit".equals(old) && Objects.equals(project.perUnit,n)) project.perUnit = null;
                if ("level".equals(old) && Objects.equals(project.perLevel,n)) project.perLevel = null;
                if ("team".equals(old) && Objects.equals(project.perDelegation,n)) project.perDelegation = null;
            }
            switch (value) {
                case "unit" -> project.perUnit = assignQuota(project, project.perUnit, n, value, id);
                case "level" -> project.perLevel = assignQuota(project, project.perLevel, n, value, id);
                case "team" -> project.perDelegation = assignQuota(project, project.perDelegation, n, value, id);
                case "ignore" -> { /* Explicit decision, no new cap. */ }
                default -> throw new IllegalArgumentException("请核对人数范围");
            }
        } else if ("unitConflict".equals(id)) {
            if (!Objects.equals(p.unitLimit, Integer.valueOf(value))) EventQuotaDecision.edited(p,"unit");
            p.unitLimit = Integer.valueOf(value);
        } else if ("delegationMode".equals(id)) {
            if ("multi".equals(value) && p.delegations.isEmpty()) p.delegations.add(null);
            if ("single".equals(value)) {
                EventQuotaDecision.edited(p,"team");
                p.delegations.clear();
                p.maxDelegations = null;
                p.requirePreviousFull = false;
            }
        } else if ("multiple".equals(id)) {
            p.find(SPEED).multiple = "yes".equals(value);
        } else if ("deadline".equals(id)) {
            var date = LocalDateTime.parse(Objects.requireNonNullElse(draft.originalSignupEnd, p.signupEnd)).toLocalDate();
            if (draft.originalSignupEnd == null && "previous".equals(old)) date = date.plusDays(1);
            if ("previous".equals(value)) date = date.minusDays(1);
            p.signupEnd = date + "T23:59";
        }
        p.answers.put(id, value);
        log.add(q.title() + " → " + choice.label());
    }

    private int assignQuota(EventPlan.Project project, Integer current, int value, String scope, String id) {
        if (current != null && current != value)
            throw new IllegalArgumentException("该范围已有 " + current + " 人的限制，请先在预览中核对。");
        if (current == null || project.quotaOwners.containsKey(scope))
            project.quotaOwners.computeIfAbsent(scope, key -> new LinkedHashSet<>()).add(id);
        return value;
    }

    private String minute(String value) {
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}")) throw new IllegalArgumentException("请填写日期和时刻");
        return LocalDateTime.parse(value).toString();
    }

    private String limited(String value, int max) {
        if (value.length() > max) throw new IllegalArgumentException("内容不能超过 " + max + " 字");
        return value;
    }

    private boolean flag(String s) {
        if (!Set.of("true", "false").contains(s)) throw new IllegalArgumentException("开关值无效");
        return Boolean.parseBoolean(s);
    }

    private Integer limit(String s) {
        if (!s.matches("[1-9]\\d{0,4}")) throw new IllegalArgumentException("名额必须是 1 至 99999 的整数");
        return Integer.valueOf(s);
    }

    private List<String> split(String value) {
        if (value.isBlank()) return List.of();
        return Arrays.stream(value.split("[、，,;；]", -1)).map(String::strip).toList();
    }

    private <T> void set(List<String> log, String label, T old, T next, Consumer<T> write) {
        if (Objects.equals(old, next)) return;
        write.accept(next);
        log.add(label + "  " + describe(old) + " → " + describe(next));
    }

    private String describe(Object v) {
        if (v == null || "".equals(v) || List.of().equals(v)) return "未设置";
        if (v instanceof Boolean b) return b ? "启用" : "关闭";
        if (v instanceof List<?> values) return String.join("、", values.stream().map(item -> Objects.toString(item, "不限")).toList());
        return v.toString().replaceFirst("(?<=\\d)T(?=\\d)", " ");
    }
}
