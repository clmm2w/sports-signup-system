package com.example.signupbackend.builder;

import com.example.signupbackend.builder.RegulationProposal.*;

import java.util.*;
import java.util.function.Function;

import static com.example.signupbackend.builder.ProposalCompiler.bounded;
import static com.example.signupbackend.builder.TaekwondoProjects.SHORT;

/** Merge only compatible claims. Preserve alternatives for an explicit organizer decision. */
final class ProposalJoin {
    private final List<String> conflicts;
    private final Map<String,Set<String>> disputed = new HashMap<>();

    ProposalJoin(List<String> conflicts) { this.conflicts = conflicts; }

    RegulationProposal projects(List<RegulationProposal> sections) {
        if (sections.size() == 1) return sections.get(0);
        Header header = null;
        var projects = new LinkedHashMap<Integer,Project>();
        var outside = new LinkedHashSet<Outside>();
        for (var part : sections) {
            if (!"taekwondo".equals(part.sport()))
                throw new IllegalArgumentException("规程片段的比赛类型无法核对");
            if (part.event() != null) header = header == null ? part.event() : header(header,part.event());
            var unique = new HashSet<Integer>();
            for (var project : bounded(part.projects(),SHORT.size())) {
                if (project.code() == null || !unique.add(project.code()))
                    throw new IllegalArgumentException("同一片段包含重复或未知的项目");
                projects.merge(project.code(),project,this::project);
            }
            outside.addAll(bounded(part.outside(),24));
        }
        return new RegulationProposal("taekwondo",header,List.copyOf(projects.values()),List.copyOf(outside),
                collect(sections,RegulationProposal::eligibility),collect(sections,RegulationProposal::staff),
                collect(sections,RegulationProposal::tiebreaks),collect(sections,RegulationProposal::limitRefs),
                // Repeating an identical limit within one window may conceal two separate facts.
                // Preserve multiplicity for the evidence coverage check.
                sections.stream().flatMap(part -> bounded(part.limitFacts(),120).stream()).toList(),
                collect(sections,RegulationProposal::executionFacts));
    }

    private Header header(Header a, Header b) {
        return new Header(choose("赛名",a.name(),b.name()),choose("主办单位",a.host(),b.host()),
                choose("比赛地点",a.location(),b.location()),choose("报名开始",a.signupStart(),b.signupStart()),
                choose("报名截止",a.signupEnd(),b.signupEnd()),choose("比赛开始",a.gameStart(),b.gameStart()),
                choose("比赛结束",a.gameEnd(),b.gameEnd()),
                choose("截止依据",a.deadlineText(),b.deadlineText()),
                choose("截止口径",missing(a.deadlineType()),missing(b.deadlineType())),
                choose("同单位分队依据",a.multiTeamText(),b.multiTeamText()),refs(a.refs(),b.refs()));
    }

    private String missing(String kind) { return "缺失".equals(kind) ? null : kind; }

    private Project project(Project a, Project b) {
        String name = SHORT.get(a.code());
        var groups = new LinkedHashMap<String,Group>();
        for (var part : List.of(a,b)) {
            var unique = new HashSet<String>();
            for (var group : bounded(part.groups(),50)) {
                if (!unique.add(group.name())) throw new IllegalArgumentException("同一片段重复列出同名组别");
                groups.merge(group.name(),group,(x,y) -> group(name + x.name(),x,y));
            }
        }
        return new Project(a.code(),choose(name + "组队人数", a.members(),b.members()),
                List.copyOf(groups.values()),refs(a.refs(),b.refs()),
                choose(name + "兼项",a.multiple(),b.multiple()),a.multiple() == null ? b.multipleQuote() : a.multipleQuote());
    }

    private Group group(String name, Group a, Group b) {
        String start = choose(name + "出生起日",a.start(),b.start());
        String end = choose(name + "出生止日",a.end(),b.end());
        // A disputed bound must not look like an intentionally open-ended age range.
        if (disputed.containsKey(name + "出生起日") || disputed.containsKey(name + "出生止日")) start = end = null;
        return new Group(a.name(),start,end,choose(name + "男子级别",a.male(),b.male()),
                choose(name + "女子级别",a.female(),b.female()),choose(name + "共用小项",a.shared(),b.shared()),
                refs(a.refs(),b.refs()));
    }

    private List<Integer> refs(List<Integer> a,List<Integer> b) {
        var all = new LinkedHashSet<>(bounded(a,120));
        all.addAll(bounded(b,120));
        return List.copyOf(all);
    }

    private <T> T choose(String title, T a, T b) {
        if (disputed.containsKey(title)) {
            if (!empty(b) && disputed.get(title).add(excerpt(b)))
                conflicts.add(title + "在其他片段还有候选“" + excerpt(b) + "”。请逐项核定。");
            return null;
        }
        if (empty(a)) return b;
        if (empty(b) || Objects.equals(a,b)) return a;
        if (a instanceof String x && b instanceof String y && RegulationEvidence.fold(x).equals(RegulationEvidence.fold(y))) return a;
        disputed.put(title,new HashSet<>(List.of(excerpt(a),excerpt(b))));
        String note = title + "在不同片段分别为“" + excerpt(a) + "”和“" + excerpt(b) + "”。未自动选择，请对照原文补齐配置。";
        if (!conflicts.contains(note)) conflicts.add(note);
        return null;
    }

    private boolean empty(Object value) {
        return value == null || value instanceof String text && text.isBlank() || value instanceof List<?> list && list.isEmpty();
    }

    private String excerpt(Object value) {
        String text = value.toString();
        return text.length() > 90 ? text.substring(0,90) + "…" : text;
    }

    Conditions rules(List<Conditions> parts) {
        if (parts.size() == 1) return parts.get(0);
        return new Conditions(collect(parts,Conditions::delegations),collect(parts,Conditions::quotas),
                collect(parts,Conditions::teamQuotas),collect(parts,Conditions::across),collect(parts,Conditions::within),
                collect(parts,Conditions::memberOnce),collect(parts,Conditions::younger),collect(parts,Conditions::points),
                collect(parts,Conditions::declared),collect(parts,Conditions::manual),collect(parts,Conditions::policies),
                collect(parts,Conditions::automatic));
    }

    private <S,T> List<T> collect(List<S> parts, Function<S,List<T>> field) {
        return parts.stream().flatMap(part -> bounded(field.apply(part),120).stream()).distinct().toList();
    }
}
