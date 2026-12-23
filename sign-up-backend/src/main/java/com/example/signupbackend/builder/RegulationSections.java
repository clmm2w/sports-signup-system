package com.example.signupbackend.builder;

import com.example.signupbackend.builder.RegulationLines.Line;

import java.util.*;

/** Document windows use global, one-based evidence numbers. Overlap is context, not a new rule. */
final class RegulationSections {
    private static final int BODY = 46_000;
    private static final int CONTEXT = 4_500;
    private final List<Line> lines;
    private final List<Section> sections;
    private final List<String> conflicts = new ArrayList<>();
    private final Set<Section> projectParts = new HashSet<>();
    private final Set<Section> ruleParts = new HashSet<>();

    record Section(int from, int until, List<Integer> context, String label) {}

    RegulationSections(List<Line> lines) {
        if (lines.isEmpty()) throw new IllegalArgumentException("规程正文为空");
        this.lines = lines;
        var sections = new ArrayList<Section>();
        for (int from = 0; from < lines.size();) {
            int until = from;
            int used = 0;
            int boundary = -1;
            while (until < lines.size()) {
                var line = lines.get(until);
                int cost = cost(line);
                if (used + cost > BODY) break;
                if (until > from && used >= BODY / 2 && !line.location().equals(lines.get(until-1).location()))
                    boundary = until;
                used += cost;
                until++;
            }
            if (until < lines.size() && boundary > from) until = boundary;
            if (until <= from) throw new IllegalArgumentException("正文段落过长");
            String start = lines.get(from).location();
            String end = lines.get(until-1).location();
            String range = start.equals(end) ? start : start + " 至 " + end;
            sections.add(new Section(from, until, context(from), range + "（原文行 " + (from+1) + "–" + until + "）"));
            from = until;
        }
        this.sections = List.copyOf(sections);
    }

    private int cost(Line line) {
        int cost = 12;
        for (int i=0; i<line.original().length(); i++) {
            char c = line.original().charAt(i);
            cost += c < 32 ? 6 : c == '"' || c == '\\' ? 2 : 1;
        }
        return cost;
    }

    /** Zero-based header of a continued Word table, shared by generation and question retrieval. */
    static int tableHeader(List<Line> lines, int index) {
        if (index <= 0 || index >= lines.size()) return -1;
        String location = lines.get(index).location();
        int row = location.indexOf("个表格第");
        if (row <= 0) return -1;
        String table = location.substring(0,row + "个表格第".length());
        int first = index;
        while (first > 0 && lines.get(first-1).location().startsWith(table)) first--;
        return first == index ? -1 : first;
    }

    private List<Integer> context(int start) {
        if (start == 0) return List.of();
        var extra = new TreeSet<Integer>();
        int header = tableHeader(lines,start);
        if (header >= 0) extra.add(header);
        int used = extra.isEmpty() ? 0 : cost(lines.get(extra.first()));
        for (int i = start - 1; i >= Math.max(start-12,0); i--) {
            if (extra.contains(i)) continue;
            if (used + cost(lines.get(i)) > CONTEXT) break;
            used += cost(lines.get(i));
            extra.add(i);
        }
        return List.copyOf(extra);
    }

    List<Line> lines() { return lines; }
    List<Section> sections() { return sections; }
    boolean split() { return sections.size() > 1; }
    List<String> conflicts() { return conflicts; }

    void projectsRead(Section part) { projectParts.add(part); }
    void rulesRead(Section part) { ruleParts.add(part); }

    List<BuilderDraft.Coverage> coverage() {
        return sections.stream().map(part -> new BuilderDraft.Coverage(
                part.label(), projectParts.contains(part), ruleParts.contains(part))).toList();
    }

    String gap() {
        return coverage().stream().filter(c -> !c.projects() || !c.rules()).findFirst()
                .map(c -> "片段“" + c.range() + "”的" + (!c.projects() ? "项目" : "报名规则") + "未读完。")
                .orElse("提取结果未通过完整性校验。");
    }

    List<List<Object>> rows(Section section) {
        var input = new ArrayList<List<Object>>();
        for (int index : section.context()) input.add(List.of(index + 1, lines.get(index).original()));
        for (int index = section.from(); index < section.until(); index++)
            input.add(List.of(index + 1, lines.get(index).original()));
        return input;
    }

    void checkReferences(Section section, RegulationProposal proposal) {
        check(section, proposal.limitRefs());
        checkClaims(section, proposal.limitFacts());
        checkClaims(section, proposal.executionFacts());
        for (var fact : ProposalCompiler.bounded(proposal.executionFacts(),60))
            checkClaims(section,List.of(new RegulationProposal.LimitFact(fact.ruleQuote(),fact.ruleRefs())));
        checkClaims(section, proposal.outside());
        // Single-window field references are also checked individually by ProposalCompiler,
        // which can retain independent valid fields when one literal has bad evidence.
        if (!split()) return;
        if (proposal.event() != null) check(section,proposal.event().refs());
        for (var p : ProposalCompiler.bounded(proposal.projects(), TaekwondoProjects.NAMES.size())) {
            check(section,p.refs());
            for (var g : ProposalCompiler.bounded(p.groups(),50)) check(section,g.refs());
        }
    }

    void checkReferences(Section section, RegulationProposal.Conditions rules) {
        checkClaims(section,rules.delegations());
        for (var rule : ProposalCompiler.bounded(rules.delegations(),20)) {
            checkClaims(section,rule.teamCaps());
            if (rule.perTeamQuote() != null && !rule.perTeamQuote().isBlank())
                checkClaims(section,List.of(new RegulationProposal.LimitFact(rule.perTeamQuote(),rule.perTeamRefs())));
        }
        checkClaims(section,rules.quotas());
        checkClaims(section,rules.teamQuotas());
        checkClaims(section,rules.across());
        checkClaims(section,rules.within());
        checkClaims(section,rules.memberOnce());
        checkClaims(section,rules.younger());
        checkClaims(section,rules.points());
        checkClaims(section,rules.declared());
        checkClaims(section,rules.policies());
        checkClaims(section,rules.automatic());
        for (var requirement : ProposalCompiler.bounded(rules.automatic(),60))
            checkClaims(section,List.of(new RegulationProposal.LimitFact(requirement.ruleQuote(),requirement.ruleRefs())));
    }

    private void checkClaims(Section section, List<? extends RegulationProposal.Claim> claims) {
        String legacyText = null;
        for (var claim : ProposalCompiler.bounded(claims,120)) {
            check(section,claim.refs());
            if (claim.refs() == null) {
                // Older providers may omit row numbers. The text must still come from this window.
                if (!split()) continue;
                if (legacyText == null) legacyText = RegulationEvidence.fold(passage(section));
                if (claim.quote() == null || !legacyText.contains(RegulationEvidence.fold(claim.quote())))
                    throw new IllegalArgumentException("引文未出现在当前片段");
            } else if (claim.refs().stream().noneMatch(id -> id > section.from() && id <= section.until())) {
                throw new IllegalArgumentException("引文仅指向重复上文或没有标明位置");
            }
        }
    }

    private void check(Section section, List<Integer> refs) {
        for (int id : ProposalCompiler.bounded(refs,120))
            if ((id <= section.from() || id > section.until()) && !section.context().contains(id-1))
                throw new IllegalArgumentException("引文超出当前片段");
    }

    String passage(Section section) {
        var text = new StringJoiner("\n");
        for (int index : section.context()) text.add(lines.get(index).original());
        for (int i = section.from(); i < section.until(); i++) text.add(lines.get(i).original());
        return text.toString();
    }

    String instruction(Section section) {
        if (!split()) return "";
        return "\n这是同一份跆拳道规程的第 " + (sections.indexOf(section) + 1) + "/" + sections.size()
                + " 个片段。只提取 " + section.label()
                + " 内有依据的设置。前方重复的表头和上文只用于解析承接关系。保留原始行号。"
                + "只返回当前步骤要求的字段，未提及的数组仍须返回空数组，缺失的单值用null，不沿用惯例补写。";
    }
}
