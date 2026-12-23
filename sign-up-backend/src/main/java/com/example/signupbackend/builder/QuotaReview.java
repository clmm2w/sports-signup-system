package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.RegulationEvidence.Citation;
import com.example.signupbackend.builder.RegulationProposal.LimitFact;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.example.signupbackend.builder.RegulationEvidence.*;
import static com.example.signupbackend.builder.TaekwondoProjects.*;

/**
 * An indexed quantity that the rule pass failed to account for. A reviewer
 * chooses a concrete target and checks its value in the preview. This class
 * never sets a limit or interprets the wording of a clause.
 */
record QuotaReview(String field, Integer code, int limit, Integer ordinal, List<String> groups) {
    static final String PREFIX = "quotaReview:";

    static boolean ask(BuilderDraft draft, Citation source, LimitFact fact) {
        if (fact.code() == null || fact.n() == null || "原则".equals(fact.force()) || "例外".equals(fact.force()))
            return false;
        var targets = new ArrayList<QuotaReview>();
        int n = fact.n(), code = fact.code();
        String scope = Objects.toString(fact.scope(),"");
        boolean headcount = singleMeasurement(source.quote(),n,Unit.PERSON);
        boolean teams = singleMeasurement(source.quote(),n,Unit.TEAM);
        // An unfamiliar counter cannot justify an automatic assignment. A
        // literal number can still be checked against a manually edited field.
        boolean unverified = !headcount && !teams && n > 0 && n <= 99999 && containsNumber(source.quote(),n);
        if (unverified) {
            teams = "代表队数".equals(scope) || "团体队数".equals(scope);
            headcount = !teams;
        }
        if (code == -1) {
            if ("代表队数".equals(scope) && teams && fact.no() == null)
                targets.add(new QuotaReview("maxDelegations",null,n,null,List.of()));
            else if (headcount && "代表队".equals(scope) && fact.no() != null && fact.no() > 0 && fact.no() <= 10)
                targets.add(new QuotaReview("delegations",null,n,fact.no(),List.of()));
            else if (headcount && fact.no() == null && List.of("单位","代表队","未说明").contains(scope)) {
                if (!unverified) {
                    EventQuotaDecision.ask(draft,source,n);
                    return true;
                }
                if (!"代表队".equals(scope)) targets.add(new QuotaReview("unitLimit",null,n,null,List.of()));
                if (!"单位".equals(scope)) targets.add(new QuotaReview("delegations",null,n,null,List.of()));
            }
        } else {
            var project = draft.plan.projects.stream().filter(p -> p.code == code).findFirst().orElse(null);
            if (project == null) return false;
            if (headcount && fact.no() == null && !"团体队数".equals(scope)) {
                if ("单位".equals(scope) || "未说明".equals(scope))
                    targets.add(new QuotaReview("perUnit",code,n,null,List.of()));
                if ("代表队".equals(scope) || "未说明".equals(scope))
                    targets.add(new QuotaReview("perDelegation",code,n,null,List.of()));
                if (individual(code) && ("单位每小项".equals(scope) || "未说明".equals(scope)))
                    targets.add(new QuotaReview("perLevel",code,n,null,List.of()));
            }
            if (teams && supportsTeamQuota(code) && (!headcount || "团体队数".equals(scope)))
                teamOptions(project,fact,targets);
        }
        if (targets.isEmpty()) return false;
        String basis = source.firstLine() + "|" + source.lastLine() + "|" + clauseKey(source.quote()) + "|" + targets;
        String id = PREFIX + DraftStore.digest(basis.getBytes(StandardCharsets.UTF_8)).substring(0,16);
        draft.quotaReviews.put(id,List.copyOf(targets));
        var choices = new ArrayList<Choice>();
        for (int i=0; i<targets.size(); i++) choices.add(new Choice("verify" + i,"已设置并核实" + targets.get(i).label()));
        choices.add(new Choice("wait","等待主办方确认，暂停创建"));
        draft.ask(id,source.location() + "写明“" + source.quote()
                + "”。两次提取未能核对一致。请先在预览中核实名额和适用范围，再选择对应配置。",choices.toArray(Choice[]::new));
        return true;
    }

    private static void teamOptions(EventPlan.Project p, LimitFact fact, List<QuotaReview> targets) {
        var scopes = new ArrayList<List<String>>();
        var names = p.groups.stream().map(g -> g.name).toList();
        if (names.isEmpty() || "男女合计".equals(fact.gender())) return;
        if (fact.groups() == null) {
            // Do not default an unknown group to all groups, even with only one proposed cap.
            if (names.size() > 1) names.forEach(name -> scopes.add(List.of(name)));
            scopes.add(names);
        } else {
            var selected = ProposalCompiler.bounded(fact.groups(),50);
            if (!names.containsAll(selected)) return;
            scopes.add(selected.isEmpty() ? names : List.copyOf(selected));
        }
        String gender = Objects.toString(fact.gender(),"未说明");
        for (var group : scopes) {
            if ("男".equals(gender) || "未说明".equals(gender))
                targets.add(new QuotaReview("maleTeams",p.code,fact.n(),null,group));
            if ("女".equals(gender) || "未说明".equals(gender))
                targets.add(new QuotaReview("femaleTeams",p.code,fact.n(),null,group));
            if ("男女各".equals(gender) || "未说明".equals(gender))
                targets.add(new QuotaReview("bothTeams",p.code,fact.n(),null,group));
        }
    }

    private String label() {
        if (ordinal != null) return "第 " + ordinal + " 支代表队上限为 " + limit + " 人";
        String prefix = code == null ? "" : SHORT.get(code) + " · ";
        String name = "bothTeams".equals(field) ? "男女分别限队" : ModelEdits.label(field);
        return prefix + (groups.isEmpty() ? "" : String.join("、",groups) + " · ") + name + " = " + limit;
    }

    static boolean verified(BuilderDraft draft, String id, String choice) {
        var options = draft.quotaReviews.getOrDefault(id,List.of());
        for (int i=0; i<options.size(); i++)
            if (("verify" + i).equals(choice)) return options.get(i).matches(draft.plan);
        return false;
    }

    private boolean matches(EventPlan plan) {
        if (ordinal != null) return plan.delegations.size() >= ordinal
                && Objects.equals(plan.maxDelegations,plan.delegations.size())
                && Objects.equals(plan.delegations.get(ordinal-1),limit);
        if ("delegations".equals(field)) return !plan.delegations.isEmpty()
                && plan.delegations.stream().allMatch(n -> Objects.equals(n,limit));
        if ("maxDelegations".equals(field) && limit == 1)
            return plan.maxDelegations == null && plan.delegations.isEmpty();
        String n = String.valueOf(limit);
        if (groups.isEmpty()) return new AdmissionRequirement(field,code,null,n).satisfiedBy(plan);
        for (var group : groups) {
            if (!"femaleTeams".equals(field) && !new AdmissionRequirement("maleTeams",code,group,n).satisfiedBy(plan)) return false;
            if (!"maleTeams".equals(field) && !new AdmissionRequirement("femaleTeams",code,group,n).satisfiedBy(plan)) return false;
        }
        return true;
    }
}
