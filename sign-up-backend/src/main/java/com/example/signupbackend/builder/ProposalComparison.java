package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.builder.EventPlan.Group;
import com.example.signupbackend.builder.EventPlan.Project;

import java.util.*;
import java.util.stream.Collectors;

import static com.example.signupbackend.builder.TaekwondoProjects.SHORT;

/** Re-reading the same source produces choices. It never replaces the editable plan. */
final class ProposalComparison {
    private final BuilderDraft current;
    private final BuilderDraft candidate;
    private final String prefix;
    private int differences;

    ProposalComparison(BuilderDraft current, BuilderDraft candidate, int revision) {
        this.current = current;
        this.candidate = candidate;
        this.prefix = "compare:" + revision + ":";
    }

    int collect() {
        // A new reading may omit an earlier clause. Unresolved discrepancies must stay visible.
        // An explicit decision remains valid for the same field, basis and proposal.
        // A different decision on another field must not silently waive a conflict.
        for (String reason : current.unsupported)
            manual("初读提示“" + reason + "”，本次识别到可配置的项目。请先核对比赛类型及项目范围。");
        var plan = current.plan;
        var next = candidate.plan;
        field("赛事名称", "name",plan.name,next.name);
        field("主办单位","host",plan.host,next.host);
        field("比赛地点","location",plan.location,next.location);
        field("比赛开始","gameStart",plan.gameStart,next.gameStart);
        field("比赛结束","gameEnd",plan.gameEnd,next.gameEnd);
        if (!candidate.suggestedSignupStart) field("报名开始","signupStart",plan.signupStart,next.signupStart);
        field("报名截止","signupEnd",plan.signupEnd,next.signupEnd);
        field("每单位全场总人数","unitLimit",plan.unitLimit,next.unitLimit);
        field("各代表队人数上限","delegations",plan.delegations,next.delegations);
        field("最多代表队数","maxDelegations",plan.maxDelegations,next.maxDelegations);
        if (next.requirePreviousFull) field("前队报满限制","requirePreviousFull",plan.requirePreviousFull,true);
        else if (plan.requirePreviousFull) missing("前队报满限制", true);
        for (var project : next.projects) {
            var old = plan.projects.stream().filter(p -> p.code == project.code).findFirst();
            if (old.isPresent()) project(old.get(),project);
            else manual("复核发现草稿中没有的项目“" + SHORT.get(project.code) + "”。");
        }
        for (var p : plan.projects) {
            if (next.projects.stream().noneMatch(f -> f.code == p.code))
                manual("复核未识别出草稿中的“" + SHORT.get(p.code) + "”。");
        }
        for (var s : candidate.sources) {
            if (current.sources.contains(s)) continue;
            current.cite("复核 · " + s.label(), s.location(), s.quote());
        }
        candidate.quotaReviews.forEach(current.quotaReviews::putIfAbsent);
        for (var q : candidate.questions) mergeQuestion(q);
        for (String note : candidate.manual) if (!current.manual.contains(note)) current.manual.add(note);
        for (String paper : candidate.paperOnly) if (!current.paperOnly.contains(paper)) current.paperOnly.add(paper);
        candidate.paperProjectCodes.forEach((name,code) -> {
            Integer previous = current.paperProjectCodes.putIfAbsent(name, code);
            if (previous != null && !code.equals(previous)) manual("纸质报名“" + name + "”的项目对应关系有冲突。");
        });
        for (String rule : candidate.mandatoryAutomation)
            if (!current.mandatoryAutomation.contains(rule)) current.mandatoryAutomation.add(rule);
        for (var rule : candidate.mandatorySettings)
            if (!current.mandatorySettings.contains(rule)) current.mandatorySettings.add(rule);
        // Carry newly discovered requirements through undo without applying any candidate field.
        mergeRequirements(current.plan);
        current.undo.forEach(this::mergeRequirements);
        current.observedMultiple.addAll(candidate.observedMultiple);
        if (current.originalSignupEnd == null) current.originalSignupEnd = candidate.originalSignupEnd;
        mergeCounts(current.expected,candidate.expected,"级别数");
        mergeCounts(current.expectedGroups,candidate.expectedGroups,"组别数");
        return differences;
    }

    private void mergeRequirements(EventPlan plan) {
        for (var rule : candidate.plan.requiredSettings) {
            if (!plan.requiredSettings.contains(rule) && !plan.acceptedManual.contains(rule.label()))
                plan.requiredSettings.add(rule);
        }
        for (String topic : candidate.plan.requiredAutomation) {
            if (!plan.requiredAutomation.contains(topic) && !plan.acceptedManual.contains(topic))
                plan.requiredAutomation.add(topic);
        }
    }

    private void mergeQuestion(BuilderDraft.Question question) {
        String id = question.id();
        int split = id.indexOf(':');
        String family = split < 0 ? "" : id.substring(0,split);
        // Numeric sequence IDs are local to one reading, not the identity of a clause.
        if (Set.of("review","exception","source","section").contains(family)) {
            if (current.questions.stream().anyMatch(q -> q.id().startsWith(family + ":")
                    && q.title().equals(question.title()) && q.choices().equals(question.choices()))) return;
            current.ask(family + ":" + prefix + id,question.title(),question.choices().toArray(Choice[]::new));
            return;
        }
        var other = current.questions.stream().filter(q -> q.id().equals(id)).findFirst();
        if (other.isEmpty()) current.questions.add(question);
        else if (!other.get().choices().equals(question.choices()) || !other.get().title().equals(question.title()))
            manual(question.title() + "复核给出了不同的候选值“" +
                    String.join("、",question.choices().stream().map(Choice::label).toList()) + "”。");
    }

    private void mergeCounts(Map<Integer,Integer> observed, Map<Integer,Integer> fresh,String label) {
        fresh.forEach((code,value) -> {
            Integer old = observed.putIfAbsent(code,value);
            if (old != null && !old.equals(value))
                manual(SHORT.get(code) + label + "在两次提取中分别为 " + old + " 和 " + value + "。");
        });
    }

    private void project(Project a, Project b) {
        int code = b.code;
        String name = SHORT.get(code);
        field("每单位人数", "perUnit", code, null,a.perUnit,b.perUnit);
        field("每级人数", "perLevel",code,null,a.perLevel,b.perLevel);
        field("每代表队人数", "perDelegation",code,null,a.perDelegation,b.perDelegation);
        if (!exclusivePeers(current.plan,a).equals(exclusivePeers(candidate.plan,b)))
            field("互斥组", "exclusiveGroup",code,null,a.exclusiveGroup,b.exclusiveGroup);
        field("组队人数", "members",code,null,a.members,b.members);
        field("名次积分", "points",code,null,a.points,b.points);
        if (candidate.observedMultiple.contains(code))
            field("允许兼项", "multiple",code,null,a.multiple,b.multiple);
        else if (a.multiple) missing(name + "允许兼项",true);
        if (b.byMember && !current.plan.byMember(a)) {
            if (current.activeQuestions().stream().anyMatch(q -> q.id().equals("member:" + code)))
                manual(name + "复核发现限制同一运动员重复组队，请核对判重方式。");
            else field("按运动员判重", "byMember",code,null,false,true);
        } else if (!b.byMember && current.plan.byMember(a)) missing(name + "按运动员判重",true);
        for (var g : b.groups) {
            var old = a.groups.stream().filter(x -> x.name.equals(g.name)).findFirst();
            if (old.isPresent()) group(code,old.get(),g);
            else manual(name + "复核发现草稿中没有的“" + g.name + "”。");
        }
        for (var g : a.groups) if (b.groups.stream().noneMatch(x -> x.name.equals(g.name)))
            manual(name + "复核未识别出草稿中的“" + g.name + "”。");
    }

    private Set<Integer> exclusivePeers(EventPlan plan, Project project) {
        if (project.exclusiveGroup == null) return Set.of();
        return plan.projects.stream().filter(p -> project.exclusiveGroup.equals(p.exclusiveGroup))
                .map(p -> p.code).collect(Collectors.toSet());
    }

    private void group(int code, Group a, Group b) {
        field("出生起日","start",code,b.name,a.start,b.start);
        field("出生止日","end",code,b.name,a.end,b.end);
        field("男子级别","male",code,b.name,a.male,b.male);
        field("女子级别","female",code,b.name,a.female,b.female);
        field("共用小项","shared",code,b.name,a.shared,b.shared);
        field("男队上限","maleTeams",code,b.name,a.maleTeams,b.maleTeams);
        field("女队上限","femaleTeams",code,b.name,a.femaleTeams,b.femaleTeams);
    }

    private void field(String label, String field, Object old, Object value) {
        field(label,field,null,null,old,value);
    }

    private void field(String label, String field, Integer code, String group, Object old, Object value) {
        if (Objects.equals(old,value)) return;
        String name = (code == null ? "" : SHORT.get(code) + Objects.toString(group,"") + " · ") + label;
        if (value == null || encode(value).isBlank()) {
            if (!encode(old).isBlank()) missing(name,old);
            return;
        }
        String title = name + "，复核前为“" + display(old) + "”，原文候选为“" + display(value) + "”。";
        if (encode(value).length() > 650 || encode(value).chars().anyMatch(Character::isISOControl)) {
            manual(title);
            return;
        }
        var proposed = new Edit(field,code,group,encode(value));
        var previous = current.proposedEdits.entrySet().stream().filter(entry -> {
            Edit e = entry.getValue();
            return field.equals(e.field()) && Objects.equals(code,e.code()) && Objects.equals(group,e.group());
        }).findFirst();
        if (previous.isPresent()) {
            var previousId = previous.get().getKey();
            if (proposed.equals(previous.get().getValue())
                    && encode(old).equals(current.comparisonBases.get(previousId))) return;
            var oldProposal = current.proposedEdits.remove(previousId);
            current.comparisonBases.remove(previousId);
            current.questions.removeIf(q -> q.id().equals(previousId));
            if (!oldProposal.equals(proposed)) {
                manual(title + "此前还提取过“" + display(oldProposal.value()) + "”。多次核对不一致。");
                return;
            }
        }
        String id = prefix + differences++;
        current.proposedEdits.put(id,proposed);
        current.comparisonBases.put(id,encode(old));
        current.ask(id,title,new Choice("keep","保留当前设置"),new Choice("use","采用复核值"));
    }

    private void missing(String label, Object old) {
        manual(label + "当前为“" + display(old) + "”，本次复核未找到相应配置，暂保留原值。");
    }

    private void manual(String title) {
        String question = title + "请在预览中核对后确认。";
        if (current.questions.stream().noneMatch(q -> q.title().equals(question)))
            current.ask("exception:" + prefix + differences++,question,
                    new Choice("manual","保留已核对的配置，差异由主办方处理"),
                    new Choice("required","必须完整执行，暂停创建"));
    }

    static String encode(Object value) {
        if (value instanceof Collection<?> list)
            return list.stream().map(n -> Objects.toString(n,"不限")).collect(Collectors.joining(","));
        return Objects.toString(value,"");
    }

    private String display(Object value) {
        if (value instanceof Boolean enabled) return enabled ? "开启" : "关闭";
        String text = encode(value);
        if (text.isBlank()) return "未设置";
        return text.length() > 150 ? text.substring(0,150) + "…" : text;
    }
}
