package com.example.signupbackend.builder;

import java.util.*;

import static com.example.signupbackend.builder.RegulationEvidence.*;

/** Read-only trial for one unit. The model supplies the operands, never the sum or the verdict. */
record AgentRosterCheck(Integer code, List<Row> teams, Uniform uniform) {
    record Row(Integer teamNumber, Integer athletes, String quote) {}
    record Uniform(Integer teamCount, String teamQuote, Integer athletesPerTeam, String athletesQuote) {}

    String compare(EventPlan plan, String question) {
        var evidence = new RegulationEvidence(List.of(new RegulationLines.Line("本轮",question,question)));
        var counts = new TreeMap<Integer,Integer>();
        if (uniform != null) {
            if (teams != null && !teams.isEmpty()) throw new IllegalArgumentException("统一人数和逐队人数只能选一种");
            verify(evidence,uniform.teamQuote,uniform.teamCount,Unit.TEAM);
            verify(evidence,uniform.athletesQuote,uniform.athletesPerTeam,Unit.PERSON);
            if (uniform.teamCount > 100) throw new IllegalArgumentException("一次最多试算100支代表队");
            for (int i=1; i<=uniform.teamCount; i++) counts.put(i,uniform.athletesPerTeam);
        } else {
            if (teams == null || teams.isEmpty() || teams.size() > 100)
                throw new IllegalArgumentException("请提供各支代表队的队号和人数，或用 uniform 提供队数和统一人数");
            for (var row : teams) {
                if (row == null) throw new IllegalArgumentException("缺少代表队信息");
                verify(evidence,row.quote,row.teamNumber,Unit.TEAM);
                verify(evidence,row.quote,row.athletes,Unit.PERSON);
                if (counts.putIfAbsent(row.teamNumber,row.athletes) != null)
                    throw new IllegalArgumentException("一支代表队只能计入一次");
            }
            if (counts.lastKey() != counts.size())
                throw new IllegalArgumentException("从一队连续列出各队人数。只查其中一队时请用 calculate_quota");
        }

        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        String expression = uniform == null ? String.join(" + ", counts.values().stream().map(Object::toString).toList())
                : uniform.teamCount + " × " + uniform.athletesPerTeam;
        String label = "全场";
        var notes = new ArrayList<String>();
        var limits = new ArrayList<String>();
        if (code == null || code == -1) {
            if (plan.unitLimit != null) limits.add("全场每单位最多 " + plan.unitLimit + " 人");
            if (plan.maxDelegations != null) limits.add("每单位最多 " + plan.maxDelegations + " 队");
            if (plan.delegations.size() == 1 && plan.delegations.get(0) != null)
                limits.add("每队最多 " + plan.delegations.get(0) + " 人");
            if (plan.requirePreviousFull) limits.add("前队报满后才能开下一队");
            if (plan.delegations.isEmpty() && counts.size()>1) notes.add("当前未允许同一单位分队");
            for (var entry : counts.entrySet()) {
                if (plan.delegations.isEmpty()) break;
                Integer cap = plan.delegations.get(Math.min(entry.getKey(),plan.delegations.size())-1);
                if (cap != null && entry.getValue() > cap) notes.add("第 " + entry.getKey() + " 队超过本队 " + cap + " 人上限");
            }
            try {
                plan.entryPolicy().validateRoster(plan.delegations,counts);
            } catch (IllegalArgumentException failure) {
                notes.add(failure.getMessage());
            }
            if (plan.unitLimit != null && total>plan.unitLimit) notes.add("合计超出 " + (total-plan.unitLimit) + " 人");
        } else {
            var project = plan.find(code);
            String context = uniform != null ? uniform.athletesQuote : String.join("、",teams.stream().map(Row::quote).toList());
            ModelEdits.verifyTarget(plan, new BuilderDraft.Edit("perUnit",code,null,""), context);
            label = TaekwondoProjects.SHORT.get(code) + "项目";
            if (project.perUnit == null && project.perDelegation == null)
                throw new IllegalArgumentException("该项目没有按单位或代表队计算的项目人数上限。小项请用 calculate_quota");
            if (project.perUnit != null) limits.add("该项目每单位最多 " + project.perUnit + " 人");
            if (project.perDelegation != null) limits.add("该项目每队最多 " + project.perDelegation + " 人");
            if (project.perUnit != null && total > project.perUnit)
                notes.add("合计超出 " + (total-project.perUnit) + " 人");
            counts.forEach((no,n) -> {
                if (project.perDelegation != null && n>project.perDelegation)
                    notes.add("第 " + no + " 队超过该项目每队 " + project.perDelegation + " 人上限");
            });
        }
        String detail = limits.isEmpty() ? "" : String.join("，",limits) + "。";
        return "当前草稿 · " + label + "\n" + detail + "\n" + expression + " = " + total + " 人。"
                + (notes.isEmpty() ? "未超出所核对的名额。" : String.join("。",notes) + "。");
    }

    private static void verify(RegulationEvidence evidence, String quote, Integer value, Unit unit) {
        if (evidence.locate(quote,null) == null || !singleMeasurement(quote,value,unit)) {
            String name = unit == Unit.PERSON ? "运动员人数" : "队号或代表队数";
            throw new IllegalArgumentException(name + "要用本轮对应的唯一数量和量词作证，不填计算结果");
        }
    }
}
