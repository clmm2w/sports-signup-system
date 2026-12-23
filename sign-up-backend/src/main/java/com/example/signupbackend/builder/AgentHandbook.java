package com.example.signupbackend.builder;

import java.util.*;

import static com.example.signupbackend.builder.AgentField.*;
import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** Public business views only. Keep the stored plan, private notes, question IDs and approvals local. */
final class AgentHandbook {
    private AgentHandbook() {}

    static Map<String, Object> capabilities(BuilderCapabilities.Available caps, boolean initial, boolean edits) {
        var guide = new LinkedHashMap<String, Object>();
        guide.put("scopes", Map.of(
                "EVENT", "全场。code=-1，省略 group",
                "PROJECT", "某个项目。code=项目编号，省略 group",
                "GROUP", "项目内的年龄组。code=项目编号，group=原文组名"));
        guide.put("settings", AgentField.guide(f -> f.rule() && f.editable()));
        if (initial) guide.put("review", AgentField.guide(f -> f.kind == Kind.REVIEW));
        if (edits) guide.put("additionalEdits", AgentField.guide(f -> f.kind == Kind.EDIT));
        guide.put("fixedPolicies", BuilderCapabilities.FIXED_POLICIES);
        guide.put("registration", caps.rules());
        guide.put("execution", List.of(
                "单位提交整场名单，代表队是单位在整场的分队。团体组合或混双是某项目里的参赛阵容。一支代表队可以含多个组合，组合数量按项目组别单独判断。",
                "报名系统检查名额、年龄、项目互斥、重复、组合人数和性别。实际能否报名还要校验整份名单。",
                "现场称重、团队总重、费用、工作人员名额、证件由主办方核验，不能承诺系统会拦截。",
                "例外、矛盾、归属不清先请主办方决定。必须自动执行且无法支持的条款会阻止创建。",
                "工具只读或生成预览。主办方核对并确认后才提交审核。"));
        return guide;
    }

    static List<Map<String, Object>> projects(BuilderCapabilities.Available caps) {
        var items = new ArrayList<Map<String, Object>>();
        for (var project : caps.projects()) {
            int code = project.getCode();
            if (!NAMES.containsKey(code) || !caps.supports(code)) continue;
            var item = new LinkedHashMap<String,Object>();
            item.put("code", code);
            item.put("name", project.getName());
            item.put("type", type(code));
            item.put("columns", switch (code) {
                case PAIR -> "shared，同组一男一女，固定两人，不填 members";
                case DANCE -> "shared，不分性别，填 members";
                case TEAM_FORM -> "分男、女用 male 和 female，男女混合用 shared，填 members";
                case TEAM -> "male 和 female 分列总重上限，填 members，总重需现场复核";
                case FIGHT -> "male 和 female 按体重级别分列，保留独立加号级别";
                default -> "按性别分别展开 male 和 female";
            });
            if (supportsTeamQuota(code)) item.put("combinationLimits", "可以按年龄组分别限制男、女组合数量");
            if (canPromote(code)) item.put("ageException", "可确认低龄上调，至少一人适龄");
            items.add(item);
        }
        return items;
    }

    static Map<String, Object> validation(BuilderDraft.Check check) {
        return Map.of("readyForConfirmation", check.ready(), "result", check.result(), "errors", check.errors(),
                "pending", check.pending().stream().map(q -> Map.of("question", q.title(), "choices",
                        q.choices().stream().map(BuilderDraft.Choice::label).toList())).toList(),
                "warnings", check.warnings(), "unmetAutomation", check.unmetAutomation());
    }

    static Map<String, Object> plan(EventPlan p) {
        var event = new LinkedHashMap<String, Object>();
        event.put("name", p.name);
        event.put("host", p.host);
        event.put("location", p.location);
        event.put("signupStart", p.signupStart);
        event.put("signupEnd", p.signupEnd);
        event.put("gameStart", p.gameStart);
        event.put("gameEnd", p.gameEnd);
        event.put(maxAthletesPerUnit.name(), p.unitLimit);
        event.put(allowMultipleTeams.name(), !p.delegations.isEmpty());
        if (!p.delegations.isEmpty()) {
            event.put(maxTeamsPerUnit.name(), p.maxDelegations);
            event.put(requirePreviousTeamFull.name(), p.requirePreviousFull);
            if (p.delegations.stream().distinct().count() == 1) {
                event.put(maxAthletesPerTeam.name(), p.delegations.get(0));
            } else {
                var limits = new ArrayList<Map<String,Object>>();
                for (int i = 0; i < p.delegations.size(); i++) {
                    limits.add(Map.of("teamNumber", i + 1, maxAthletesPerTeam.name(),
                            Objects.requireNonNullElse(p.delegations.get(i), "不限")));
                }
                event.put("limitsByTeam", limits);
                if (!Objects.equals(p.maxDelegations, p.delegations.size())) event.put("otherTeams", "后续队沿用末队上限");
            }
        }
        event.put("projects", p.projects.stream().map(project -> project(p,project)).toList());
        return event;
    }

    private static Map<String,Object> project(EventPlan p, EventPlan.Project project) {
        var item = new LinkedHashMap<String,Object>();
        item.put("code", project.code);
        item.put("name", project.name);
        item.put(maxAthletesPerUnitInProject.name(), project.perUnit);
        item.put(maxAthletesPerTeamInProject.name(), project.perDelegation);
        item.put(mutuallyExclusiveSet.name(), project.exclusiveGroup);
        item.put(pointsByRank.name(), project.points);
        if (individual(project.code)) {
            item.put(itemsPerAthlete.name(), project.multiple ? "多选" : "单选");
            item.put(maxAthletesPerUnitInItem.name(), project.perLevel);
        } else {
            item.put("members", project.code == PAIR ? Integer.valueOf(2) : project.members);
            item.put(oneCombinationPerAthlete.name(), p.byMember(project));
            if (canPromote(project.code)) item.put("ageRule", "anchor".equals(p.answers.get("younger:" + project.code))
                    ? "至少一人适龄，其余可低龄上调" : "全员适龄");
        }
        item.put("groups", project.groups.stream().map(g -> {
            var group = new LinkedHashMap<String, Object>();
            group.put("name", g.name);
            group.put("start", g.start);
            group.put("end", g.end);
            group.put("male", g.male);
            group.put("female", g.female);
            group.put("shared", g.shared);
            if (supportsTeamQuota(project.code)) {
                group.put(maxMaleCombinationsPerUnit.name(), g.maleTeams);
                group.put(maxFemaleCombinationsPerUnit.name(), g.femaleTeams);
            }
            return group;
        }).toList());
        return item;
    }
}
