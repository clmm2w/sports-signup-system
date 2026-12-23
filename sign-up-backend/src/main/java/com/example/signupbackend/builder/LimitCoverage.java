package com.example.signupbackend.builder;

import com.example.signupbackend.builder.RegulationEvidence.Citation;
import com.example.signupbackend.builder.RegulationProposal.*;

import java.util.*;
import java.util.function.Consumer;

import static com.example.signupbackend.builder.ProposalCompiler.bounded;
import static com.example.signupbackend.builder.RegulationEvidence.*;

/** Compare independently indexed facts with the quantities accounted for in the rule pass. */
final class LimitCoverage {
    private final RegulationEvidence evidence;
    private final Set<Decision> decisions = new LinkedHashSet<>();
    private final List<Indexed> index = new ArrayList<>();

    private record Indexed(Citation source, LimitFact fact) {}
    private record Decision(Citation citation, Integer value, Unit unit, Claim claim) {
        boolean overlaps(Indexed entry) {
            var fact = entry.source();
            if (citation.lastLine() < fact.firstLine() || fact.lastLine() < citation.firstLine()) return false;
            // A single excerpt may carry one team count and one independent headcount.
            // Compare like quantities without rejecting the other one for having a different scope.
            if (value != null) {
                Unit indexed = switch (Objects.toString(entry.fact().scope(),"")) {
                    case "代表队数", "团体队数" -> Unit.TEAM;
                    case "单位", "代表队", "单位每小项" -> Unit.PERSON;
                    default -> null;
                };
                if (indexed != null && unit != indexed && measured(fact.quote(),entry.fact().n(),indexed)) return false;
            }
            String a = clauseKey(citation.quote()), b = clauseKey(fact.quote());
            return !a.isBlank() && !b.isBlank() && (a.contains(b) || b.contains(a))
                    && (value == null || measured(fact.quote(),value,unit));
        }

        boolean consistent(LimitFact fact) {
            if (claim instanceof Policy) return fact.n() == null && fact.no() == null;
            if (value != null && !singleMeasurement(fact.quote(),value,unit)) return false;
            if (fact.n() != null && !fact.n().equals(value)) return false;
            Integer no = claim instanceof TeamCap cap ? cap.no() : null;
            if (fact.no() != null && !fact.no().equals(no)) return false;
            Integer code = -1;
            String scope = unit == Unit.TEAM ? "代表队数" : "代表队";
            if (claim instanceof Quota q) {
                code = q.code();
                scope = "每小项".equals(q.partition()) && "单位".equals(q.owner()) ? "单位每小项" : q.owner();
            } else if (claim instanceof TeamQuota q) {
                code = q.code();
                scope = "团体队数";
            }
            if (fact.code() != null && !fact.code().equals(code)) return false;
            return fact.scope() == null || "未说明".equals(fact.scope()) || fact.scope().equals(scope)
                    || value == null && scope == null;
        }
    }

    LimitCoverage(RegulationEvidence evidence) { this.evidence = evidence; }
    private final Set<Indexed> classified = new HashSet<>();

    /** Resolve a duplicated non-admission fact only on its own exact excerpt. */
    void nonAdmission(Claim claim, boolean staffConfirmed) {
        var source = evidence.locate(claim);
        if (source == null) return;
        if (claim instanceof Policy && (hasHeadcount(claim.quote()) || hasTeamCount(claim.quote()))) return;
        if (claim instanceof Quota && (!staffConfirmed || !atMostOneHeadcount(claim.quote()))) return;
        for (var entry : index) {
            var match = entry.source();
            if (entry.fact().n() != null || entry.fact().no() != null
                    || entry.fact().scope() != null && !"未说明".equals(entry.fact().scope())) continue;
            if (source.firstLine() == match.firstLine() && source.lastLine() == match.lastLine()
                    && clauseKey(source.quote()).equals(clauseKey(match.quote()))) classified.add(entry);
        }
    }

    void index(List<LimitFact> facts, Consumer<String> unresolved) {
        for (var fact : bounded(facts,120)) {
            var source = evidence.locate(fact);
            if (source == null || fact.refs() == null) {
                throw new IllegalArgumentException("名额索引的引文位置缺失或不唯一，请核对人数与队数限制");
            }
            var entry = new Indexed(source,fact);
            if (index.contains(entry)) unresolved.accept(source.location() + "的“" + source.quote()
                    + "”被重复用作名额索引，请核实是否漏掉不同的限制");
            else index.add(entry);
        }
    }

    boolean account(Claim claim, Integer value, Unit unit) {
        return account(claim,evidence.locate(claim),value,unit);
    }

    boolean account(Claim claim, Citation source, Integer value, Unit unit) {
        if (!matches(claim,source,value,unit)) return false;
        decisions.add(new Decision(source,value,unit,claim));
        return true;
    }

    boolean matches(Claim claim, Integer value, Unit unit) {
        return matches(claim,evidence.locate(claim),value,unit);
    }

    boolean matches(Claim claim, Citation source, Integer value, Unit unit) {
        if (source == null) return false;
        var decision = new Decision(source,value,unit,claim);
        var overlaps = index.stream().filter(decision::overlaps).toList();
        return overlaps.stream().allMatch(i -> agrees(decision,i.fact()));
    }

    boolean indexed(Claim claim, Integer value, Unit unit) {
        var source = evidence.locate(claim);
        if (source == null || value == null) return false;
        var decision = new Decision(source,value,unit,claim);
        return matches(claim,source,value,unit) && index.stream().anyMatch(i -> decision.overlaps(i) && value.equals(i.fact().n())
                && i.fact().code() != null && i.fact().scope() != null && !"未说明".equals(i.fact().scope())
                && agrees(decision,i.fact()));
    }

    /** Extra numeric suggestions are never evidence. Suppress a redundant
     * decision only when both readings already covered this exact excerpt. */
    boolean accountedAsTeamCount(Claim claim) {
        var source = evidence.locate(claim);
        return source != null && !hasHeadcount(source.quote()) && decisions.stream().anyMatch(d ->
                d.unit() == Unit.TEAM && d.value() != null && d.citation().firstLine() == source.firstLine()
                && d.citation().lastLine() == source.lastLine()
                && clauseKey(d.citation().quote()).equals(clauseKey(source.quote()))
                && indexed(d.claim(),d.value(),Unit.TEAM));
    }

    private boolean agrees(Decision decision, LimitFact fact) {
        if (!decision.consistent(fact)) return false;
        Claim claim = decision.claim();
        if (fact.force() != null) {
            boolean hard = claim instanceof Quota q && "硬性".equals(q.force())
                    || claim instanceof Delegations d && "硬性".equals(d.force())
                    || claim instanceof TeamQuota t && "硬性".equals(t.force())
                    || claim instanceof TeamCap;
            if (hard != "硬性".equals(fact.force())) return false;
        }
        if (!(claim instanceof TeamQuota team)) return true;
        // A gender or group from a different part of this row cannot be
        // substituted for the independently identified targets of this cap.
        return team.gender() != null && team.gender().equals(fact.gender())
                && team.groups() != null && fact.groups() != null
                && new HashSet<>(bounded(fact.groups(),50)).equals(new HashSet<>(bounded(team.groups(),50)));
    }

    /** Only the decision is covered. This never authorizes applying either proposed owner. */
    boolean askEventOwner(BuilderDraft draft, Quota row) {
        var source = evidence.locate(row);
        if (source == null || !Integer.valueOf(-1).equals(row.code())
                || !singleMeasurement(source.quote(),row.n(),Unit.PERSON)) return false;
        var decision = new Decision(source,row.n(),Unit.PERSON,row);
        var possible = index.stream().filter(decision::overlaps).toList();
        if (!possible.isEmpty()) {
            if (possible.size() != 1) return false;
            var entry = possible.get(0);
            var fact = entry.fact();
            if (!row.code().equals(fact.code()) || !row.n().equals(fact.n()) || fact.no() != null
                    || !singleMeasurement(fact.quote(),row.n(),Unit.PERSON)
                    || !List.of("单位","代表队","未说明").contains(Objects.toString(fact.scope(),""))
                    || "原则".equals(fact.force()) || "例外".equals(fact.force())) return false;
            classified.add(entry);
        }
        EventQuotaDecision.ask(draft,source,row.n());
        return true;
    }

    void check(BuilderDraft draft, List<Integer> refs, Consumer<String> unresolved) {
        var indexed = new LinkedHashSet<Integer>();
        var pending = new LinkedHashSet<>(index);
        pending.removeAll(classified);
        var candidates = new LinkedHashMap<Indexed,List<Decision>>();
        for (var entry : index) {
            var source = entry.source();
            for (int n=source.firstLine(); n<=source.lastLine(); n++) indexed.add(n);
            candidates.put(entry,decisions.stream()
                    .filter(d -> d.overlaps(entry) && agrees(d,entry.fact()))
                    .sorted(Comparator.comparingInt(d -> d.citation().quote().length())).toList());
        }
        var assigned = new HashMap<Decision,Indexed>();
        for (var fact : pending) assign(fact,candidates,assigned,new HashSet<>());
        pending.removeAll(assigned.values());
        for (var entry : pending) {
            var source = entry.source();
            source.addTo(draft,"待核对的名额条款");
            if (QuotaReview.ask(draft,source,entry.fact())) continue;
            if (entry.fact().n() != null && !"原则".equals(entry.fact().force()) && !"例外".equals(entry.fact().force()))
                draft.incomplete = source.location() + "的名额“" + source.quote() + "”无法核实范围或数量，请重新核对规程。";
            unresolved.accept(source.location() + "的“" + source.quote() + "”未对应到一致的名额，请核实项目、队号、范围和数量");
        }
        // A row index alone cannot establish how many independent caps were on that row.
        for (int index : new LinkedHashSet<>(bounded(refs,120))) {
            if (indexed.contains(index)) continue;
            var lines = evidence.cited(List.of(index));
            if (lines.isEmpty()) {
                unresolved.accept("名额条款的行号超出了原文范围");
                continue;
            }
            var line = lines.get(0);
            draft.incomplete = line.location() + "的名额条款未逐项提取，请重新核对规程。";
            line.cite(draft,"待核对的名额条款");
            String text = line.original();
            unresolved.accept(line.location() + "的“" + text.substring(0,Math.min(120,text.length()))
                    + (text.length() > 120 ? "…" : "") + "”缺少独立的名额条款索引");
        }
    }

    private boolean assign(Indexed fact, Map<Indexed,List<Decision>> candidates,
                           Map<Decision,Indexed> assigned, Set<Decision> seen) {
        for (var decision : candidates.get(fact)) {
            if (!seen.add(decision)) continue;
            var previous = assigned.get(decision);
            if (previous != null && !assign(previous,candidates,assigned,seen)) continue;
            assigned.put(decision,fact);
            return true;
        }
        return false;
    }
}
