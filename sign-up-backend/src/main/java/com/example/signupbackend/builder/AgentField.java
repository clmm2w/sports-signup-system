package com.example.signupbackend.builder;

import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** V2 vocabulary shared by the capability guide, tool schemas, preview and command adapter. */
enum AgentField {
    maxAthletesPerUnit("unitLimit", Kind.ATHLETES, "整场，一个单位所有队、所有项目共用的运动员人数"),
    allowMultipleTeams("delegations", Kind.SWITCH, "允许同一单位派多支代表队。默认单队。单个项目按队限额不代表允许分队"),
    maxTeamsPerUnit("maxDelegations", Kind.TEAMS, "一个单位最多派几支代表队，至少2。已包含允许分队的含义"),
    maxAthletesPerTeam("delegations", Kind.ATHLETES, "整场，每支代表队跨项目的运动员人数。需要允许分队。没有人数上限时省略"),
    requirePreviousTeamFull("requirePreviousFull", Kind.SWITCH, "前一支代表队必须报满才允许下一队。依赖明确的每队人数"),
    maxAthletesPerUnitInProject("perUnit", Kind.ATHLETES, "本项目，每单位各支代表队合计人数"),
    maxAthletesPerTeamInProject("perDelegation", Kind.ATHLETES, "原文明确点名本项目，每支代表队在该项目的合计人数"),
    maxAthletesPerUnitInItem("perLevel", Kind.ATHLETES, "个人项目，每单位在每个年龄组、每个性别、每个小项分别限报的人数"),
    maxMaleCombinationsPerUnit("maleTeams", Kind.TEAMS, "指定年龄组，每单位的男子团体组合数"),
    maxFemaleCombinationsPerUnit("femaleTeams", Kind.TEAMS, "指定年龄组，每单位的女子团体组合数"),
    itemsPerAthlete("multiple", Kind.SELECTION, "个人项目内同一个人可选的小项数量。即使提供多个动作，只有允许同人同时参赛才可多选。默认单选"),
    oneCombinationPerAthlete("byMember", Kind.SWITCH, "混双或团体同一项目中，每人只能出现于一个组合。默认只拦截相同组合"),
    mutuallyExclusiveSet("exclusiveGroup", Kind.LABEL, "跨项目禁止兼报。给至少两个不同项目分别设置同一个短名称，默认允许兼报"),
    pointsByRank("points", Kind.SCORES, "从第一名连续列出积分，最多8名，未列名次不计分"),
    // Base settings are separate typed objects on first reading. Only expose them as edits in conversation.
    name("name"), host("host"), location("location"), signupStart("signupStart"), signupEnd("signupEnd"),
    gameStart("gameStart"), gameEnd("gameEnd"), members("members"), start("start"), end("end"),
    male("male"), female("female"), shared("shared"),
    policy(null, Kind.REVIEW, "只填 fixedPolicies 中的原键。能力说明和可编辑设置不能当作固定政策"),
    manual(null, Kind.REVIEW, "主办方人工处理。写明具体事项，引用原文"),
    decision(null, Kind.REVIEW, "条款冲突、存在例外或实施范围不明。写明要用户决定的内容"),
    quota(null, Kind.REVIEW, "人数确定但名额归属不明，数字填人数，系统提供归属选项"),
    younger(null, Kind.REVIEW, "仅混双或团体品势。允许低龄上调且至少一人适龄时，交给用户决定"),
    blocked(null, Kind.REVIEW, "规程明确要求系统执行且无法支持、不可人工替代。保留原文并阻止提交"),
    automation("automation", Kind.EDIT, "用户要求平台自动执行暂不支持的条件。group 填用户原话中的要求，value 填 required");

    enum Kind { ATHLETES, TEAMS, SWITCH, SELECTION, LABEL, SCORES, REVIEW, EDIT }
    final String internal;
    final Kind kind;
    private final String meaning;

    AgentField(String internal, Kind kind, String meaning) {
        this.internal = internal;
        this.kind = kind;
        this.meaning = meaning;
    }

    AgentField(String internal) {
        this(internal, Kind.EDIT, ModelEdits.agentMeaning(internal));
    }

    boolean rule() { return kind != Kind.EDIT; }
    boolean editable() { return kind != Kind.REVIEW; }
    boolean quota() { return kind == Kind.ATHLETES; }

    String operand(String value) {
        if (this != itemsPerAthlete) return value;
        return switch (Objects.toString(value, "")) {
            case "单选" -> "false";
            case "多选" -> "true";
            default -> throw new IllegalArgumentException("itemsPerAthlete 请填 单选 或 多选");
        };
    }

    // Translate only identifiers from this public registry. Do not interpret or rewrite natural language.
    private static final Pattern PUBLIC_FIELD = Pattern.compile("(?<![A-Za-z0-9_])(" +
            String.join("|",keys(f -> f.editable() && f.rule())) +
            ")(?![A-Za-z0-9_])(?:\\s*[=:：]\\s*(true|false)(?![A-Za-z0-9_]))?");

    static String localize(String text) {
        return PUBLIC_FIELD.matcher(text).replaceAll(match -> {
            var field = AgentField.valueOf(match.group(1));
            String label = switch (field) {
                case allowMultipleTeams -> "同一单位多队报名";
                case maxMaleCombinationsPerUnit -> "每单位男子团体组合数上限";
                case maxFemaleCombinationsPerUnit -> "每单位女子团体组合数上限";
                case oneCombinationPerAthlete -> "每名运动员限一个组合";
                case itemsPerAthlete -> "个人小项选择方式";
                default -> ModelEdits.label(field.internal);
            };
            if (match.group(2) != null) label += "（" + (Boolean.parseBoolean(match.group(2)) ? "开启" : "关闭") + "）";
            return Matcher.quoteReplacement(label);
        });
    }

    static List<String> keys(Predicate<AgentField> filter) {
        return Arrays.stream(values()).filter(filter).map(Enum::name).toList();
    }

    static AgentField resolve(String name, Predicate<AgentField> allowed) {
        return Arrays.stream(values()).filter(f -> f.name().equals(name) && allowed.test(f))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("该字段不适用于这个工具，请用能力手册中的 field"));
    }

    static Map<String, String> guide(Predicate<AgentField> filter) {
        var fields = new LinkedHashMap<String, String>();
        for (var field : values()) {
            if (!filter.test(field)) continue;
            String prefix = switch (field.kind) {
                case REVIEW, EDIT -> "";
                case ATHLETES -> "人数正整数。";
                case TEAMS -> "队数正整数。";
                case LABEL -> "文本。";
                case SWITCH -> "true/false。";
                case SELECTION -> "单选/多选。";
                case SCORES -> "逗号分隔。";
            };
            String scope = field.kind == Kind.REVIEW || field == automation ? "" : ModelEdits.agentScope(field.internal) + " · ";
            fields.put(field.name(), scope + prefix + field.meaning);
        }
        return fields;
    }
}
