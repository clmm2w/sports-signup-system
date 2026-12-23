package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.builder.RegulationEvidence.Citation;
import com.example.signupbackend.builder.RegulationProposal.Claim;
import com.example.signupbackend.builder.RegulationProposal.Automatic;
import com.example.signupbackend.builder.RegulationProposal.Conditions;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.example.signupbackend.builder.ProposalCompiler.bounded;
import static com.example.signupbackend.builder.RegulationEvidence.clauseKey;

/** A source mandate is linked only to settings compiled from that same, located business clause. */
final class RegulationAutomation {
    private final BuilderDraft draft;
    private final RegulationEvidence evidence;
    private final Map<Citation,Set<AdmissionRequirement>> settings = new LinkedHashMap<>();
    private final Set<Citation> unsupported = new HashSet<>();
    private final Set<Claim> linked = new HashSet<>();

    RegulationAutomation(BuilderDraft draft, RegulationEvidence evidence) {
        this.draft = draft;
        this.evidence = evidence;
    }

    void track(Claim rule, Integer code, String group, String field, Object expected) {
        linked.add(rule);
        track(evidence.locate(rule),code,group,field,expected);
    }

    void track(Citation source, Integer code, String group, String field, Object expected) {
        if (source == null || expected == null) return;
        try {
            var edit = new Edit("require",code,group,field + "=" + ProposalComparison.encode(expected));
            var constraint = AdmissionRequirement.from(draft.plan,edit);
            settings.computeIfAbsent(source,k -> new LinkedHashSet<>()).add(constraint);
        } catch (IllegalArgumentException invalid) {
            unsupported.add(source);
        }
    }

    private record Binding(Citation mandate, Citation rule) {}

    void apply(Conditions rules, List<Automatic> index) {
        var requirements = new LinkedHashMap<Binding,Boolean>();
        for (var item : bounded(rules.automatic(),60))
            requirements.merge(binding(item),item.forbidManual(),Boolean::logicalOr);
        // Keep a second reading from dropping a mandate, weakening its force or
        // redirecting it to a different, easier condition. No language inference.
        var expected = new LinkedHashMap<Binding,Boolean>();
        for (var fact : bounded(index,60))
            expected.merge(binding(fact),fact.forbidManual(),Boolean::logicalOr);
        for (var entry : expected.entrySet()) {
            var matching = requirements.keySet().stream().filter(b -> same(b,entry.getKey())).toList();
            if (matching.size() == 1 && expected.keySet().stream().filter(b -> same(b,matching.get(0))).count() == 1)
                requirements.merge(matching.get(0),entry.getValue(),Boolean::logicalOr);
            else unmet(entry.getKey(),entry.getValue());
        }
        if (requirements.isEmpty()) return;
        // A paragraph may support more than one claim. A valid setting for one
        // of them does not satisfy a mandate that also covers an unsupported one.
        for (var group : Arrays.asList(rules.delegations(),rules.quotas(),rules.teamQuotas(),rules.across(),
                rules.within(),rules.memberOnce(),rules.younger(),rules.points(),rules.declared(),rules.policies())) {
            if (group == null) continue;
            for (Claim claim : group) {
                if (!linked.contains(claim)) unsupported.add(evidence.locate(claim));
            }
        }
        for (var quote : bounded(rules.manual(),120)) unsupported.add(evidence.locate(quote,null));
        unsupported.remove(null);
        for (var entry : requirements.entrySet()) {
            var rule = entry.getKey().rule();
            var matched = settings.getOrDefault(rule,Set.of());
            if (matched.isEmpty() || unsupported.stream().anyMatch(part -> includes(rule,part))
                    || matched.stream().anyMatch(s -> !s.satisfiedBy(draft.plan))) {
                unmet(entry.getKey(),entry.getValue());
                continue;
            }
            for (var constraint : matched) {
                if (entry.getValue()) {
                    draft.plan.requiredSettings.remove(constraint);
                    if (!draft.mandatorySettings.contains(constraint)) draft.mandatorySettings.add(constraint);
                } else if (!draft.mandatorySettings.contains(constraint) && !draft.plan.requiredSettings.contains(constraint)) {
                    draft.plan.requiredSettings.add(constraint);
                }
            }
        }
    }

    private Binding binding(Automatic requirement) {
        var mandate = evidence.locate(requirement);
        var rule = evidence.locate(requirement.ruleQuote(),requirement.ruleRefs());
        if (mandate == null || rule == null || requirement.refs() == null || requirement.ruleRefs() == null
                || requirement.forbidManual() == null)
            throw new IllegalArgumentException("系统执行要求缺少明确的原文依据");
        evidence.cite(draft,"系统执行要求",requirement,mandate);
        rule.addTo(draft,"要求自动执行的条款");
        return new Binding(mandate,rule);
    }

    private boolean same(Binding a, Binding b) {
        return same(a.rule(),b.rule()) && same(a.mandate(),b.mandate());
    }

    private boolean same(Citation a, Citation b) {
        String first = clauseKey(a.quote()), second = clauseKey(b.quote());
        return a.firstLine() == b.firstLine() && a.lastLine() == b.lastLine()
                && !first.isBlank() && !second.isBlank() && (first.contains(second) || second.contains(first));
    }

    private void unmet(Binding binding, boolean mandatory) {
        String label = topic(binding.rule(),binding.mandate());
        if (mandatory) draft.plan.requiredAutomation.remove(label);
        if (draft.mandatoryAutomation.contains(label)) return;
        var missing = mandatory ? draft.mandatoryAutomation : draft.plan.requiredAutomation;
        if (!missing.contains(label)) missing.add(label);
    }

    private boolean includes(Citation rule, Citation part) {
        return rule.firstLine() <= part.firstLine() && rule.lastLine() >= part.lastLine()
                && clauseKey(rule.quote()).contains(clauseKey(part.quote()));
    }

    // A manual decision is keyed by the displayed topic. Preserve both ends of
    // long excerpts and distinguish requirements sharing the same visible text.
    private String topic(Citation rule, Citation mandate) {
        String label = "原文第" + rule.firstLine() + "行 · " + rule.quote().replaceAll("\\s+"," ");
        if (label.length() <= 80) return label;
        String key = DraftStore.digest((rule + "|" + mandate).getBytes(StandardCharsets.UTF_8)).substring(0,16);
        int start = Character.isHighSurrogate(label.charAt(37)) ? 37 : 38;
        int end = label.length()-22;
        if (Character.isLowSurrogate(label.charAt(end))) end++;
        return label.substring(0,start) + "…" + label.substring(end) + " · " + key;
    }
}
