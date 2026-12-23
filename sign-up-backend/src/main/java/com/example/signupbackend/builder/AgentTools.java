package com.example.signupbackend.builder;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.*;

/** Only these typed operations can be proposed by Kimi. No commit, lookup by user ID or arbitrary API. */
enum AgentTools {
    list_projects("查询当前项目库", "返回可用项目的 code、名称、报名方式及组队能力。", Empty.class),
    get_registration_rules("核对平台报名能力", "查询设置作用范围、名额计数、依赖、固定政策及必须人工核验的边界。", Empty.class),
    read_regulation("查阅规程原文", "按行号 lookupId 重读脱敏原文，含起止行，最多 100 行。对用户引用时只用返回的出处和原文，不将行号当作条款编号。", Excerpt.class),
    get_current_draft("查看当前配置", "查看当前方案、待确认选项、人工事项和校验结果。", Empty.class),
    validate_event("校验建赛方案", "检查可否提交、错误、待确认和警告，不写入赛事。", Empty.class),
    check_roster("核对多支代表队的名单", """
            一个单位分队报人时优先用本工具，由系统从原始人数计算合计并核对上限。全场 code=-1，核对单个项目的名额须用该项目 code，多项目分别调用。
            逐队列举时用 teams，每行 teamNumber 是队号，athletes 是该队运动员人数，quote 逐字包含这两个数量及量词，从一队连续填写。
            多队人数相同时也可只填 uniform。teamCount 为队数，teamQuote 引用队数原话，athletesPerTeam 为每队人数，athletesQuote 引用对应人数和项目原话。
            只使用本轮明确的去重人数和队数。不能将动作、报名次数、组合个数或组合人数代入代表队。""",AgentRosterCheck.class),
    calculate_quota("按草稿核算人数", """
            用系统核算本轮提问的单项运动员名额。全场填 code=-1，项目填编号。只比较一个上限，不保证整份名单可报。
            calculation.basis 为 draft；假设另外一个上限时用 hypothesis 并提供 limit。
            total 只填用户本轮直接说出的去重总人数。多支代表队用 check_roster。两批不同的人用 before、added 和 distinct=true。
            每个数量含 value 和仅含该数量的用户原话 quote。禁止自行算总数。按队时给 team 队号，小项给 group、division(male/female/shared)、level。""", Calculation.class),
    save_event_draft("生成并校验建赛方案", """
            仅首读，提交一份完整候选供预览。赛名与项目名不能当作具体小项内容。返回校验结果，可依据错误重新提交完整方案。sport 为 taekwondo 或 other。
            event 填原文基本信息，deadlineText 为报名截止原句；deadlineType 为 精确时刻/截止日/某日前/缺失。
            projects 列全部网上项目；outside 为纸质或另办项目，channel 为 paper 或 other，库外编号 -1。
            各组按性别展开完整小项，竞技用 40kg、40kg+，团体竞技用 总重≤数字kg。混双、舞蹈使用 shared。
            rules 为全部限制、积分及人工事项。reviewedThrough 填实际审阅的最后一行编号。""", AgentProposal.class),
    set_registration_rules("完善方案中的报名条款", """
            只用于首读期间，保留赛事与组别，重新提交完整 rules 数组，含原有规则和遗漏的条款。
            每条独立限制分别引用。保留已经核对的依据，不得删除原有要求或代替用户回答。""", Rules.class),
    propose_edits("核对修改依据和差异", """
            仅用户本轮明确要求修改时调用。一次提交所有操作，最多15条；只生成待用户采纳的差异。
            每条 quote 逐字引用本轮用户原话，op 为 set、add、subtract、clear 或 require。value 为字符串，增减写变化量，
            clear 用空字符串。要求自动执行时 enforce=true；平台不支持时 field=automation，group 为原话中的要求，value=required。
            不得修改用户的确认、审核、联系方式或权限。""", Changes.class);

    record Rules(List<AgentProposal.Clause> rules) {}
    record Empty() {}
    record Excerpt(Integer start, Integer end) {}
    record Calculation(String field, Integer code, QuotaCalculation calculation) {
        String render(EventPlan plan, String message) {
            if (calculation == null || "lookup".equals(calculation.basis()))
                throw new IllegalArgumentException("请提供要核算的范围、人数和依据");
            var key = AgentField.resolve(field, AgentField::quota);
            return calculation.render(plan, message, key.internal, Objects.equals(code,-1) ? null : code);
        }
    }

    record Operation(String field, Integer code, String group, String value, String op, String quote, Boolean enforce) {
        Operation {
            if (Objects.equals(code, -1)) code = null;
            if (group != null && group.isBlank()) group = null;
            if (op == null) op = "set";
        }

        ModelEdits.Operation edit(String key, String operand, String action) {
            return new ModelEdits.Operation(key, code, group, operand, action, quote, enforce);
        }
    }

    record Changes(List<Operation> operations) {
        ModelEdits.Batch prepare(EventPlan plan, String message) {
            if (operations == null || operations.isEmpty() || operations.size() > 15
                    || operations.stream().anyMatch(op -> op == null || op.quote == null || op.value == null))
                throw new IllegalArgumentException("每项修改都需要本轮原话和明确取值，一次最多 15 项");
            var changes = new ArrayList<ModelEdits.Operation>();
            Operation enable = null;
            Operation teamCount = null;
            boolean capacity = false;
            for (var op : operations) {
                var key = AgentField.resolve(op.field, AgentField::editable);
                if (key == AgentField.allowMultipleTeams) {
                    if (op.code != null || op.group != null || !op.op.equals("set") || Boolean.TRUE.equals(op.enforce)
                            || !Set.of("true","false").contains(op.value) || enable != null || op.quote.isBlank()
                            || !message.contains(op.quote)) throw new IllegalArgumentException("允许分队只可按明确原话设置 true/false");
                    enable = op;
                    continue;
                }
                if (key == AgentField.maxTeamsPerUnit && op.op.equals("set") && plan.delegations.isEmpty()
                        && op.code == null && op.group == null) {
                    // A stated maximum of two or more teams also authorizes a multi-team proposal.
                    if (!op.value.matches("[1-9][0-9]{0,4}") || Integer.parseInt(op.value) < 2) throw new IllegalArgumentException("允许多队的队数至少为2");
                    teamCount = op;
                }
                if (key == AgentField.maxAthletesPerTeam) {
                    capacity = true;
                    if (op.op.equals("clear") && op.value.isEmpty()) {
                        if (plan.delegations.isEmpty()) throw new IllegalArgumentException("当前未启用多队");
                        changes.add(op.edit(key.internal, "不限","set"));
                        continue;
                    }
                    if (!op.value.matches("[1-9][0-9]{0,4}"))
                        throw new IllegalArgumentException("每队人数只填一个正整数，逐队不同请到预览调整");
                }
                changes.add(op.edit(key.internal, key.operand(op.value), op.op));
            }
            if (teamCount != null && enable == null)
                enable = new Operation("allowMultipleTeams",null,null,"true","set",teamCount.quote,false);
            if (enable != null && enable.value.equals("false")) {
                if (capacity || teamCount != null) throw new IllegalArgumentException("关闭多队与设置每队人数冲突");
                changes.add(enable.edit("delegations", "", "clear"));
                if (plan.maxDelegations != null) changes.add(enable.edit("maxDelegations","","clear"));
                if (plan.requirePreviousFull) changes.add(enable.edit("requirePreviousFull","false","set"));
            } else if (enable != null && !capacity && plan.delegations.isEmpty()) {
                changes.add(enable.edit("delegations","不限","set"));
            } else if (capacity && enable == null && plan.delegations.isEmpty()) {
                throw new IllegalArgumentException("当前未启用多队，需确认同一单位能否派多支代表队");
            }
            if (changes.isEmpty()) throw new IllegalArgumentException("已允许多队，无需变更");
            return ModelEdits.prepare(plan, message, message, changes);
        }
    }

    final String label;
    final Class<?> input;
    final Map<String, Object> definition;

    AgentTools(String label, String description, Class<?> input) {
        this.label = label;
        this.input = input;
        this.definition = Map.of("type", "function", "function", Map.of("name", name(),
                "description", description, "parameters", schema(input)));
    }

    static List<AgentTools> allowed(boolean initial, boolean readOnly) {
        return Arrays.stream(values()).filter(t -> switch (t) {
            case save_event_draft, set_registration_rules -> initial;
            case calculate_quota, check_roster -> !initial;
            case propose_edits -> !initial && !readOnly;
            default -> true;
        }).toList();
    }

    // Generate the provider's field vocabulary from the same records that decode the calls.
    private static Map<String, Object> schema(Type type) {
        if (type instanceof ParameterizedType list && list.getRawType() == List.class)
            return Map.of("type", "array", "items", schema(list.getActualTypeArguments()[0]));
        if (type == String.class) return Map.of("type", "string");
        if (type == Boolean.class) return Map.of("type", "boolean");
        if (type == Integer.class) return Map.of("type", "integer");
        if (!(type instanceof Class<?> record) || !record.isRecord())
            throw new IllegalStateException("Unsupported tool argument " + type);
        var props = new LinkedHashMap<String, Object>();
        for (var field : record.getRecordComponents()) props.put(field.getName(), schema(field.getGenericType()));
        if (record == AgentProposal.Clause.class) {
            props.put("field", Map.of("type", "string", "enum", AgentField.keys(AgentField::rule)));
            props.put("value", Map.of("type","string","description","每条只填一个值。人数和队数填单个正整数，itemsPerAthlete 填 单选 或 多选，开关填 true 或 false，只有名次积分可写逗号分隔列表"));
            props.put("teamNumber", Map.of("type","integer","minimum",1,"maximum",10,
                    "description","仅各队人数不同时使用，必须明确队数，逐队各写一条 maxAthletesPerTeam 并引用队号和人数。统一上限不要填队号"));
            props.put("ownerText", Map.of("type", "string", "description",
                    "人数名额所属的单位或每支代表队的原文短语，只摘同一条款中明确的主体。没有则空字符串。"));
            props.put("code", Map.of("type", "integer", "description", "全场填 -1，项目或组别填项目库编号"));
            props.put("group", Map.of("type", "string", "description", "仅 GROUP 限制填组名，其他字段不要传"));
        }
        if (record == Operation.class) {
            props.put("field", Map.of("type","string","enum",AgentField.keys(AgentField::editable)));
            props.put("op", Map.of("type","string","enum",List.of("set","add","subtract","clear","require")));
        }
        if (record == Calculation.class)
            props.put("field", Map.of("type","string","enum",AgentField.keys(AgentField::quota)));
        if (record == QuotaCalculation.class)
            props.put("basis", Map.of("type","string","enum",List.of("draft","hypothesis")));
        if (record == RegulationProposal.Header.class) {
            props.remove("multiTeamText");
            props.put("deadlineType", Map.of("type","string","enum",List.of("精确时刻","截止日","某日前","缺失")));
        }
        if (record == RegulationProposal.Group.class) {
            for (String column : List.of("male","female","shared")) {
                String division = switch (column) { case "male" -> "男子"; case "female" -> "女子"; default -> "共用"; };
                props.put(column,Map.of("type","array","items",schema(String.class),"description",
                        division + "小项。列全原文的动作、套路、指定比赛内容或级别，不可用项目名称代替。无此列填 []"));
            }
        }
        if (record == AgentProposal.Entry.class) {
            props.put("membersQuote",Map.of("type","string","description","填 members 时一并逐字引用每个组合的固定人数，包含量词。refs 中列对应行"));
            props.put("members",Map.of("type","integer","minimum",2,"maximum",100,"description","只填团体参赛组合的固定人数，不含替补或工作人员，个人和混双省略"));
        }
        List<String> required = switch (record.getSimpleName()) {
            case "Entry" -> List.of("code", "groups", "refs");
            case "Clause" -> List.of("field", "code", "value", "quote", "refs", "ownerText");
            case "Operation" -> List.of("field", "value", "quote");
            case "Calculation" -> List.of("field", "calculation");
            case "QuotaCalculation" -> List.of("basis");
            case "AgentRosterCheck" -> List.of("code");
            case "Header" -> List.of("refs","deadlineText","deadlineType","signupStart","signupEnd","gameStart","gameEnd");
            default -> List.copyOf(props.keySet());
        };
        return Map.of("type", "object", "additionalProperties", false, "properties", props, "required", required);
    }
}
