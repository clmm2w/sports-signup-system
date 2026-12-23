package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.math.BigDecimal;
import java.util.*;

/** The same field contract is sent to the model and checked before calling PlanEditor. */
final class ModelEdits {
    private ModelEdits() {}

    private enum Target { EVENT, PROJECT, GROUP }
    /** Keep the UI label, model-visible field and edit target in the same definition. */
    private record Field(Target target, String label, String display, String meaning, boolean count) {}
    private static final Map<String, Field> FIELDS = new LinkedHashMap<>();
    private static final Map<String, String> KEYS = new HashMap<>();
    static {
        field("name", Target.EVENT, "赛事名称", "名称", "");
        field("host", Target.EVENT, "主办单位");
        field("location", Target.EVENT, "比赛场馆", "地点", "");
        field("signupStart", Target.EVENT, "报名开始时刻", "报名开始", "");
        field("signupEnd", Target.EVENT, "报名截止时刻", "报名截止", "");
        field("gameStart", Target.EVENT, "比赛开始时刻", "比赛开始", "");
        field("gameEnd", Target.EVENT, "比赛结束时刻", "比赛结束", "");
        count("unitLimit", Target.EVENT, "全场每单位人数", "全场每单位运动员总人数上限", "跨项目、跨队共享的运动员总人数上限");
        count("maxDelegations", Target.EVENT, "代表队数上限", "最多代表队数", "每单位最多派几支代表队，需已开多队");
        field("delegations", Target.EVENT, "分队人数上限", "各队运动员人数上限", "开启多队的各队全场人数上限，逗号分隔，后队沿用末值，不限写不限，关闭多队用 clear");
        field("requirePreviousFull", Target.EVENT, "前队报满再开队", "前队必须报满", "true/false");
        count("perUnit", Target.PROJECT, "项目每单位人数", "每单位项目总人数上限", "仅本项目每单位运动员总人数上限，跨队共享");
        count("perDelegation", Target.PROJECT, "项目每队人数", "本项目每支代表队合计限报人数", "仅本项目每支代表队合计人数上限");
        count("perLevel", Target.PROJECT, "每小项人数", "每单位按年龄组性别和级别分别限报人数", "个人项目每单位每年龄组每性别每小项人数上限");
        count("members", Target.PROJECT, "组队人数", "组队人数", "每个团体组合的人数");
        field("points", Target.PROJECT, "名次积分", "从第一名起的积分，其余名次不计分", "从第一名起连续积分，逗号分隔");
        field("multiple", Target.PROJECT, "允许多选", "个人项目内部允许多项，true/false");
        field("byMember", Target.PROJECT, "限制重复组队", "团体或混双按运动员判重，true/false");
        field("exclusiveGroup", Target.PROJECT, "互斥组", "互斥的不同项目逐个写入同一名称，允许兼报则清空");
        field("start", Target.GROUP, "最早出生日期");
        field("end", Target.GROUP, "最晚出生日期");
        field("male", Target.GROUP, "男子小项", "男子", "男子全部级别或动作，逗号分隔");
        field("female", Target.GROUP, "女子小项", "女子", "女子全部级别或动作，逗号分隔");
        field("shared", Target.GROUP, "混合小项", "混合或不分男女的全部小项，逗号分隔");
        count("maleTeams", Target.GROUP, "男队上限", "每单位男队上限", "每单位男队上限");
        count("femaleTeams", Target.GROUP, "女队上限", "每单位女队上限", "每单位女队上限");
    }

    private static void field(String key, Target target, String label) {
        field(key, target, label, "");
    }

    private static void field(String key, Target target, String label, String meaning) {
        field(key, target, label, label, meaning);
    }

    private static void field(String key, Target target, String label, String display, String meaning) {
        register(key, new Field(target, label, display, meaning, false));
    }

    private static void count(String key, Target target, String label, String display, String meaning) {
        register(key, new Field(target, label, display, meaning, true));
    }

    private static void register(String key, Field field) {
        if (FIELDS.put(key, field) != null) throw new IllegalStateException("建赛字段重名");
        for (String name : List.of(field.label(),field.display())) {
            String previous = KEYS.putIfAbsent(name,key);
            if (previous != null && !key.equals(previous)) throw new IllegalStateException("建赛字段重名");
        }
    }

    static String label(String field) {
        return FIELDS.get(field).label();
    }

    static String display(String field) { return FIELDS.get(field).display(); }

    static String quotaField(String display) {
        String key = KEYS.get(display);
        var spec = FIELDS.get(key);
        return spec != null && spec.display().equals(display) && (spec.count() || key.equals("delegations"))
                ? key : null;
    }

    static boolean canRequire(String field) {
        var spec = FIELDS.get(field);
        return spec != null && (spec.count() || Set.of("requirePreviousFull", "delegations", "multiple",
                "byMember", "exclusiveGroup").contains(field));
    }

    // Translate the exact field name in the model contract only. Never parse user prose here.
    static Edit toEdit(Edit proposal) {
        if (proposal == null || proposal.field() == null) throw new IllegalArgumentException("缺少修改项目");
        return new Edit(KEYS.getOrDefault(proposal.field(), proposal.field()),
                proposal.code(), proposal.group(), proposal.value());
    }

    static boolean isSetting(Edit edit) {
        var spec = FIELDS.get(edit.field());
        return spec != null && ((spec.target != Target.EVENT) == (edit.code() != null))
                && (spec.target == Target.GROUP ? edit.group() != null && !edit.group().isBlank() : edit.group() == null);
    }

    static String agentTarget(String field) {
        return switch (FIELDS.get(field).target) {
            case EVENT -> "全场，code=-1，不传 group";
            case PROJECT -> "整个项目，必填项目 code，不传 group";
            case GROUP -> "项目内的某一组，必填项目 code 与 group 名称";
        };
    }

    static String agentScope(String key) { return FIELDS.get(key).target.name(); }

    static String agentMeaning(String key) {
        var field = FIELDS.get(key);
        return field.meaning.isBlank() ? field.label : field.meaning;
    }

    static String description() {
        var result = new StringBuilder();
        for (var target : Target.values()) {
            result.append(switch (target) {
                case EVENT -> "赛事级别，操作结构为 {\"field\":\"字段名\",\"value\":\"新值\"}。\n";
                case PROJECT -> "项目级别，操作结构为 {\"field\":\"字段名\",\"code\":项目编号,\"value\":\"新值\"}。\n";
                case GROUP -> "组别级别，操作结构为 {\"field\":\"字段名\",\"code\":项目编号,\"group\":\"组名\",\"value\":\"新值\"}。\n";
            });
            FIELDS.forEach((field,spec) -> {
                if (target == spec.target)
                    result.append("field=\"").append(spec.display).append("\"  ").append(spec.meaning)
                            .append(canRequire(field) ? "（可跟踪自动执行）" : "").append('\n');
            });
        }
        return result.toString();
    }

    /** Model vocabulary only. Approval IDs and database commands never enter this contract. */
    record Operation(String field, Integer code, String group, String value, String op, String quote, Boolean required) {
        Edit assignment() { return toEdit(new Edit(field, code, group, value)); }
        String action() { return op == null ? "set" : op; }
        boolean plainSet() { return "set".equals(action()) && !Boolean.TRUE.equals(required); }
    }

    record Batch(List<Edit> edits, List<String> evidence) {
        /** Display only. Never infer an action or change a validation decision from omitted text. */
        String uncovered(String message) {
            var covered = new BitSet(message.length());
            for (var quote : evidence) {
                int start = message.indexOf(quote);
                if (start < 0) return ""; // Normalized matches have no exact source offsets.
                covered.set(start, start + quote.length());
            }
            var parts = java.util.regex.Pattern.compile("[^，,。!！?？；;\\r\\n]+").matcher(message);
            var gaps = new ArrayList<String>();
            while (parts.find()) {
                int match = covered.nextSetBit(parts.start());
                if ((match < 0 || match >= parts.end()) && parts.group().codePoints().anyMatch(Character::isLetterOrDigit))
                    gaps.add(parts.group().strip());
            }
            return gaps.isEmpty() ? "" : "\n以下原话未列入修改依据，请核对「" + String.join("」「",gaps) + "」。";
        }
    }

    /** Resolve arithmetic against this revision. Never use a model-computed total or an earlier user message. */
    static Batch prepare(EventPlan plan, String message, String evidence, List<Operation> operations) {
        if (!currentTurn(message, evidence) || operations.isEmpty() || operations.size() > 15)
            throw new IllegalArgumentException("请明确本轮要调整的设置，每次最多修改 15 项。");
        var source = new RegulationEvidence(List.of(new RegulationLines.Line("本轮", message, message)));
        var targets = new HashSet<List<Object>>();
        var quotedNumbers = new HashMap<String, String>();
        var settings = new ArrayList<Edit>();
        var requirements = new ArrayList<Edit>();
        var quotes = new ArrayList<String>();
        for (Operation operation : operations) {
            if (operation == null) throw new IllegalArgumentException("修改操作不完整");
            Edit e = operation.assignment();
            boolean whole = operation.quote() == null && operations.size() == 1;
            String quote = whole ? evidence : operation.quote();
            if (whole) validate(message, evidence, List.of(e));
            else {
                if (source.locate(quote, null) == null)
                    throw new IllegalArgumentException("请为每项变更分别说明对象和新值。");
                validateOperand(e, quote);
            }
            if (!targets.add(Arrays.asList(e.field(), e.code(), e.group())))
                throw new IllegalArgumentException("同一个设置有多个候选值，请确认。");
            if ("automation".equals(e.field())) {
                if (!operation.plainSet()) throw new IllegalArgumentException("请核对自动校验对象。");
                requirements.add(e);
                quotes.add(quote);
                continue;
            }
            verifyTarget(plan, e, quote);
            // A short excerpt can omit the one named project or group in this request.
            if (operations.size() == 1 && !whole) verifyTarget(plan, e, message);
            if (FIELDS.get(e.field()).count() && !e.value().isBlank()) {
                String old = quotedNumbers.putIfAbsent(RegulationEvidence.clauseKey(quote), e.value());
                if (old != null && !old.equals(e.value()))
                    throw new IllegalArgumentException("同一段话中有多个数量，请分别核对各项依据。");
            }
            boolean requireOnly = "require".equals(operation.action());
            boolean required = requireOnly || Boolean.TRUE.equals(operation.required());
            if (required && (!canRequire(e.field()) || e.value().isBlank()))
                throw new IllegalArgumentException("请核对自动执行的范围和具体要求。");
            switch (operation.action()) {
                case "set", "require" -> {
                    if (e.value().isBlank()) throw new IllegalArgumentException("取消限制需要明确的清空操作。");
                    validateAgainst(plan, quote, List.of(e));
                }
                case "add", "subtract" -> e = adjust(plan, e, "add".equals(operation.action()));
                case "clear" -> {
                    if (!e.value().isEmpty() || !Set.of("unitLimit","maxDelegations","delegations","perUnit",
                            "perLevel","perDelegation","exclusiveGroup","points","maleTeams","femaleTeams").contains(e.field()))
                        throw new IllegalArgumentException("该项不能直接清空。");
                }
                default -> throw new IllegalArgumentException("无法识别修改方式。");
            }
            if (!requireOnly) settings.add(e);
            if (required) requirements.add(new Edit("require", e.code(), e.group(), e.field() + "=" + e.value()));
            quotes.add(quote);
        }
        settings.addAll(requirements);
        return new Batch(List.copyOf(settings), List.copyOf(quotes));
    }

    // Match only actual catalog/group names. Unnamed targets are still shown in the approval diff.
    static void verifyTarget(EventPlan plan, Edit e, String quote) {
        if (e.code() == null) return;
        var project = plan.find(e.code());
        if (e.group() != null) project.find(e.group());
        String text = RegulationEvidence.fold(quote);
        var projects = plan.projects.stream().filter(p -> namesProject(text, p)).toList();
        if (!projects.isEmpty() && !projects.contains(project))
            throw new IllegalArgumentException("每项变更的项目必须与本轮引文相符。");
        if (e.group() != null && !text.contains(RegulationEvidence.fold(e.group())) &&
                project.groups.stream().anyMatch(g -> text.contains(RegulationEvidence.fold(g.name))))
            throw new IllegalArgumentException("组别与本轮引文不一致。");
    }

    private static boolean namesProject(String text, EventPlan.Project p) {
        String label = TaekwondoProjects.SHORT.get(p.code);
        return label != null && text.contains(RegulationEvidence.fold(label))
                || p.name != null && !p.name.isBlank() && text.contains(RegulationEvidence.fold(p.name));
    }

    private static Edit adjust(EventPlan plan, Edit e, boolean increase) {
        int delta = positive(e.value());
        var p = e.code() == null ? null : plan.find(e.code());
        Integer base = switch (e.field()) {
            case "unitLimit" -> plan.unitLimit;
            case "maxDelegations" -> plan.maxDelegations;
            case "delegations" -> !plan.delegations.isEmpty() && plan.delegations.stream().distinct().count() == 1
                    ? plan.delegations.get(0) : null;
            case "perUnit" -> p.perUnit;
            case "perDelegation" -> p.perDelegation;
            case "perLevel" -> p.perLevel;
            case "members" -> p.members;
            case "maleTeams" -> p.find(e.group()).maleTeams;
            case "femaleTeams" -> p.find(e.group()).femaleTeams;
            default -> throw new IllegalArgumentException("该设置不支持数量增减。");
        };
        if (base == null) throw new IllegalArgumentException("当前没有唯一的数量基准，请直接指定新值。");
        int value = increase ? base + delta : base - delta;
        if (value < 1 || value > 99999) throw new IllegalArgumentException("调整后的数量应在 1 至 99999 之间。");
        String updated = String.valueOf(value);
        if ("delegations".equals(e.field()))
            updated = String.join(",", Collections.nCopies(plan.delegations.size(), updated));
        return new Edit(e.field(), e.code(), e.group(), updated);
    }

    static void validate(String message, String evidence, List<Edit> edits) {
        if (!currentTurn(message, evidence) || edits.size() != 1)
            throw new IllegalArgumentException("每项修改都需要本轮的独立依据。");
        validateOperand(edits.get(0), evidence);
    }

    private static void validateOperand(Edit e, String quote) {
        if (e == null || e.field() == null || e.value() == null || e.value().contains("已隐藏"))
            throw new IllegalArgumentException("修改内容不完整");
        if ("automation".equals(e.field())) {
            // An unsupported requirement can only raise a blocker. Waivers are explicit UI actions.
            String topic = e.group();
            if (e.code() != null || !"required".equals(e.value()) || topic == null || topic.isBlank()
                    || topic.length() > 80 || topic.contains("已隐藏")
                    || !BuilderCapabilities.manualTopics().contains(topic)
                    && (BuilderCapabilities.REQUIREMENTS.containsKey(topic) || !quote.contains(topic)))
                throw new IllegalArgumentException("请明确自动执行的具体要求，改为人工核验须在界面确认。");
            return;
        }
        if (!isSetting(e)) throw new IllegalArgumentException("该修改需要在预览中核对操作对象");
        String field = e.field();
        String value = e.value();
        if (FIELDS.get(field).count() && !value.isEmpty()) checkNumber(quote, value);
        if (Set.of("multiple","byMember","requirePreviousFull").contains(field)
                && !Set.of("true","false").contains(value))
            throw new IllegalArgumentException("请核对开关设置。");
        if (Set.of("name","host","location").contains(field) && (value.isBlank()
                || !RegulationEvidence.fold(quote).contains(RegulationEvidence.fold(value))))
            throw new IllegalArgumentException("名称或地点没有本轮依据，请提供准确内容");
        if ("start".equals(field) || "end".equals(field)) checkDate(quote, value);
        if ("points".equals(field) && !value.isBlank()) {
            var values = new ArrayList<BigDecimal>();
            for (String literal : value.split("[、，,;；]", -1)) {
                if (!literal.strip().matches("[0-9]{1,5}(?:[.][0-9]{1,2})?"))
                    throw new IllegalArgumentException("积分需要在本轮逐项给出");
                values.add(new BigDecimal(literal.strip()));
            }
            if (!RegulationEvidence.orderedNumbers(quote, values))
                throw new IllegalArgumentException("积分顺序与本轮依据不一致。");
        }
        if ("delegations".equals(field) && !value.isBlank()) {
            var values = Arrays.stream(value.split("[、，,;；]", -1)).map(String::strip)
                    .filter(v -> !"不限".equals(v)).map(v -> BigDecimal.valueOf(positive(v))).toList();
            if (!RegulationEvidence.orderedNumbers(quote, values))
                throw new IllegalArgumentException("各队人数的顺序或数值与本轮依据不一致。");
        }
    }

    static boolean currentTurn(String message, String evidence) {
        // A fragment can drop a negation, a condition, or a second decision.
        return evidence != null && !evidence.isBlank()
                && RegulationEvidence.fold(message).equals(RegulationEvidence.fold(evidence));
    }

    static void validateAgainst(EventPlan plan, String message, List<Edit> edits) {
        for (var e : edits) {
            switch (e.field()) {
                case "signupStart" -> checkTime(message, e.value(), plan.signupStart, false);
                case "signupEnd" -> checkTime(message, e.value(), plan.signupEnd, true);
                case "gameStart" -> checkTime(message, e.value(), plan.gameStart, false);
                case "gameEnd" -> checkTime(message, e.value(), plan.gameEnd, true);
                case "male", "female", "shared" -> {
                    var group = plan.find(e.code()).find(e.group());
                    var current = switch (e.field()) {
                        case "male" -> group.male;
                        case "female" -> group.female;
                        default -> group.shared;
                    };
                    var next = Arrays.stream(e.value().split("[、，,;；]")).map(String::strip).toList();
                    if (!next.containsAll(current))
                        throw new IllegalArgumentException("移除或替换现有小项需要在预览中逐项核对");
                    for (var item : next) if (!current.contains(item) && (item.isBlank() ||
                            !RegulationEvidence.fold(message).contains(RegulationEvidence.fold(item))))
                        throw new IllegalArgumentException("新增小项缺少本轮依据，请核对完整名称");
                }
            }
        }
    }

    private static void checkTime(String message, String value, String current, boolean end) {
        try {
            var proposed = LocalDateTime.parse(value);
            var day = proposed.toLocalDate();
            String excerpt = message;
            if (!RegulationDates.mentionsDay(excerpt, day) && current.startsWith(day.getYear() + "-"))
                excerpt = RegulationDates.withYearForPartialDay(message, day.getYear());
            if (RegulationDates.mentionsDay(excerpt, day)) {
                var clocks = RegulationDates.clocksOn(excerpt, day);
                if (!clocks.isEmpty() && clocks.contains(proposed.toLocalTime())) return;
                if (clocks.isEmpty() && (proposed.toLocalTime().equals(end ? LocalTime.of(23,59) : LocalTime.MIDNIGHT)
                        || !current.isBlank() && LocalDateTime.parse(current).toLocalTime().equals(proposed.toLocalTime()))) return;
            }
        } catch (DateTimeException ignored) {
            // Do not use dates inferred solely from a previous turn.
        }
        throw new IllegalArgumentException("日期或时刻与本轮要求不一致，请说明完整日期和时刻");
    }

    private static void checkDate(String evidence, String value) {
        try {
            if (RegulationDates.mentionsDay(evidence, LocalDate.parse(value))) return;
        } catch (DateTimeException ignored) {
            // Invalid days cannot be recovered by interpreting a different part of the document.
        }
        throw new IllegalArgumentException("出生日期与本轮要求不一致，请明确年、月、日");
    }

    private static int positive(String value) {
        if (!value.matches("[1-9]\\d{0,4}"))
            throw new IllegalArgumentException("人数或队数应为 1 至 99999 的整数。");
        return Integer.parseInt(value);
    }

    private static void checkNumber(String evidence, String value) {
        if (!RegulationEvidence.containsNumber(evidence, positive(value)))
            throw new IllegalArgumentException("人数或队数与本轮要求不一致，请提供具体数值。");
    }
}
