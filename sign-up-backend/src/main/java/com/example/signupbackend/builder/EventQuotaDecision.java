package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.RegulationEvidence.Citation;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** A confirmed global count whose owner is still undecided. Never infer whether teams share it. */
final class EventQuotaDecision {
    private EventQuotaDecision() {}
    static final String PREFIX = "eventQuota:";

    static void ask(BuilderDraft draft, Citation source, int count) {
        String basis = source.firstLine() + "|" + source.lastLine() + "|" + RegulationEvidence.clauseKey(source.quote());
        String key = DraftStore.digest(basis.getBytes(StandardCharsets.UTF_8)).substring(0,16);
        String id = PREFIX + key + ":" + count;
        draft.ask(id, source.location() + "写明“" + source.quote() + "”。全场的 " + count + " 人名额如何分配？",
                new Choice("unit","同一单位的所有代表队共用 " + count + " 人"),
                new Choice("team","允许分队，每支代表队各 " + count + " 人"),
                new Choice("wait","等主办方澄清，暂停创建"));
    }

    static void apply(EventPlan plan, String id, String answer) {
        int count = Integer.parseInt(id.substring(id.lastIndexOf(':') + 1));
        String old = plan.answers.get(id);
        var owners = plan.eventQuotaOwners;
        if (owners.remove(id) != null && !owners.containsValue(old)) {
            if ("unit".equals(old) && Objects.equals(plan.unitLimit,count)) plan.unitLimit = null;
            if ("team".equals(old)) {
                if (plan.delegations.equals(List.of(count)) && plan.delegationsBeforeQuota != null)
                    plan.delegations = plan.delegationsBeforeQuota;
                plan.delegationsBeforeQuota = null;
            }
        }
        switch (answer) {
            case "unit" -> {
                if (plan.unitLimit != null && plan.unitLimit != count)
                    throw new IllegalArgumentException("与已有的全场单位名额冲突，请先核实原有上限。");
                if (plan.unitLimit == null || owners.containsValue("unit")) owners.put(id,"unit");
                plan.unitLimit = count;
            }
            case "team" -> {
                if (plan.delegations.stream().allMatch(Objects::isNull)) {
                    plan.delegationsBeforeQuota = new ArrayList<>(plan.delegations);
                    plan.delegations = new ArrayList<>(List.of(count));
                    owners.put(id,"team");
                } else if (plan.delegations.stream().anyMatch(n -> !Objects.equals(n,count))) {
                    throw new IllegalArgumentException("与已有的各队人数上限冲突，请先核实各支代表队的名额。");
                } else if (owners.containsValue("team")) owners.put(id,"team");
            }
            case "wait" -> { /* Keep the decision open without inventing a limit. */ }
            default -> throw new IllegalArgumentException("请核实全场名额的适用范围。");
        }
    }

    /** Changing a previously chosen field requires a fresh scope decision even after a manual override. */
    static void edited(EventPlan plan, String scope) {
        plan.eventQuotaOwners.values().removeIf(scope::equals);
        if ("team".equals(scope)) plan.delegationsBeforeQuota = null;
        plan.answers.entrySet().removeIf(e -> e.getKey().startsWith(PREFIX) && scope.equals(e.getValue()));
    }
}
