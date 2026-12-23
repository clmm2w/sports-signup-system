package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.entity.EventEntryPolicy;

import java.util.*;

import static com.example.signupbackend.builder.AgentField.*;
import static com.example.signupbackend.builder.RegulationEvidence.*;

/** Compose the public, independent rules only after seeing all citations. Order is immaterial. */
final class AgentTeamPolicy {
    private Boolean enabled;
    private Integer teams;
    private Integer uniform;
    private boolean previousFull;
    private boolean mandatory;
    private final SortedMap<Integer, Integer> numbered = new TreeMap<>();

    boolean collect(AgentField field, AgentProposal.Clause rule, Citation source) {
        switch (field) {
            case maxTeamsPerUnit -> teams = Integer.valueOf(rule.value());
            case requirePreviousTeamFull -> previousFull = Boolean.parseBoolean(rule.value());
            case allowMultipleTeams -> enabled = Boolean.valueOf(rule.value());
            case maxAthletesPerTeam -> {
                Integer no = rule.teamNumber();
                if (no == null) uniform = Integer.valueOf(rule.value());
                else {
                    if (no < 1 || no > 10 || !measured(source.quote(), no, Unit.DELEGATION))
                        throw new IllegalArgumentException("teamNumber 需引用第几队和对应人数，最多单独设置10队");
                    numbered.put(no, Integer.valueOf(rule.value()));
                }
            }
            default -> { return false; }
        }
        // The last two fields share one internal representation. Never pass a positional list to Kimi.
        if (field != allowMultipleTeams && field != maxAthletesPerTeam) return false;
        mandatory |= Boolean.TRUE.equals(rule.enforce());
        return true;
    }

    void apply(BuilderDraft draft, List<Edit> edits) {
        if (teams != null && teams < 2)
            throw new IllegalArgumentException("maxTeamsPerUnit 至少为 2。仅一队请用 allowMultipleTeams=false");
        if (Boolean.FALSE.equals(enabled) && teams != null)
            throw new IllegalArgumentException("允许的队数与单队设置冲突，请核对原文或提交 decision");
        if (!Boolean.TRUE.equals(enabled) && teams == null) {
            if (uniform != null || !numbered.isEmpty() || previousFull)
                throw new IllegalArgumentException("缺少允许分队的依据。请核实 allowMultipleTeams 或 maxTeamsPerUnit。归属不清用 quota，条件不全用 decision");
            if (mandatory) throw new IllegalArgumentException("必须自动执行的单队条件请保留原文并列为 blocked");
            return;
        }
        String limits;
        if (numbered.isEmpty()) limits = Objects.toString(uniform, "不限");
        else {
            if (uniform != null || teams == null || numbered.size() != teams || !numbered.lastKey().equals(teams))
                throw new IllegalArgumentException("逐队不同须有独立队数依据 maxTeamsPerUnit，按 teamNumber 给全每队人数，不混用统一上限。无法确定时用 decision");
            limits = ProposalComparison.encode(numbered.values());
        }
        var values = numbered.isEmpty() ? Collections.singletonList(uniform) : List.copyOf(numbered.values());
        new EventEntryPolicy(null, teams, previousFull).validateDefinition(values);
        edits.add(Edit.set("delegations", limits));
        if (mandatory) draft.mandatorySettings.add(AdmissionRequirement.from(draft.plan,
                Edit.set("require", "delegations=" + limits)));
    }
}
