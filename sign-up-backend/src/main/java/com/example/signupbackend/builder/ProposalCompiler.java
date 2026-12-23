package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.RegulationLines.Line;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import static com.example.signupbackend.builder.RegulationEvidence.*;
import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** Maps an untrusted, source-based proposal onto supported project definitions. No persistence. */
final class ProposalCompiler {
    private final BuilderDraft draft = new BuilderDraft();
    private final EventPlan plan = draft.plan;
    private final RegulationEvidence evidence;
    private final BuilderCapabilities.Available catalog;

    ProposalCompiler(List<Line> numbered, BuilderCapabilities.Available catalog) {
        this.evidence = new RegulationEvidence(numbered);
        this.catalog = catalog;
    }

    BuilderDraft projects(RegulationProposal proposal, List<Block> original, LocalDate today) {
        draft.passages = original;
        draft.analysisMode = "Kimi 生成 · 本地校验";
        if (!"taekwondo".equals(proposal.sport())) {
            draft.unsupported.add("模型未识别出跆拳道赛事，请检查规程是否完整。");
            return draft;
        }
        var event = Objects.requireNonNull(proposal.event());
        plan.name = literal(event.name(), "赛事名称", 200);
        plan.host = literal(event.host(), "主办单位", 200);
        plan.location = literal(event.location(), "比赛地点", 200);
        plan.gameStart = time(event.gameStart(), false);
        plan.gameEnd = time(event.gameEnd(), true);
        plan.signupStart = time(event.signupStart(), false);
        plan.signupEnd = time(event.signupEnd(), true);
        var deadlineSource = evidence.locate(event.deadlineText(),event.refs());
        if (!plan.signupEnd.isBlank() && deadlineSource != null) validateDeadline(event,deadlineSource);
        var header = evidence.cited(event.refs());
        header.forEach(line -> line.cite(draft, "基本信息"));
        if (header.isEmpty()) verify("赛事基本信息的出处");
        else {
            if (!datesSupported(header, plan.gameStart, plan.gameEnd)) verify("比赛日期");
            if (!datesSupported(header, plan.signupStart, plan.signupEnd)) verify("报名起止日期");
        }
        RegulationHeader.readPrivateContact(draft, RegulationLines.from(original));
        RegulationHeader.finishDates(draft, today);
        if (!plan.signupEnd.isEmpty()) {
            if (deadlineSource != null) deadlineSource.addTo(draft, "报名截止");
            if ("某日前".equals(event.deadlineType())) deadline(draft);
            else if (deadlineSource == null || !("截止日".equals(event.deadlineType()) || "精确时刻".equals(event.deadlineType())))
                verify("报名截止时间及是否含当天");
        }
        for (String text : bounded(proposal.eligibility(),36)) evidence.manual(draft,text);
        for (String text : bounded(proposal.staff(),36)) evidence.manual(draft,text);
        for (String text : bounded(proposal.tiebreaks(),36)) evidence.manual(draft,text);
        var codes = new HashSet<Integer>();
        for (var project : bounded(proposal.projects(), NAMES.size())) {
            Integer code = project.code();
            if (code == null || !NAMES.containsKey(code) || !catalog.supports(code) || !codes.add(code)) {
                draft.unsupported.add("模型返回了重复或项目库中不可用的报名项目，请核对项目库及原文。");
                continue;
            }
            plan.projects.add(project(code, project));
        }
        for (var outside : bounded(proposal.outside(), 24)) outside(outside);
        return draft;
    }

    private void validateDeadline(RegulationProposal.Header event, Citation source) {
        try {
            var proposed = LocalDateTime.parse(plan.signupEnd);
            var day = proposed.toLocalDate();
            String excerpt = RegulationDates.withYearForPartialDay(source.quote(), day.getYear());
            if (!RegulationDates.mentionsDay(excerpt,day)) {
                verify("报名截止日期与所引原文");
                return;
            }
            var clocks = RegulationDates.clocksOn(excerpt,day);
            if (clocks.isEmpty() && !"精确时刻".equals(event.deadlineType())) return;
            if (clocks.size() == 1 && "精确时刻".equals(event.deadlineType())) {
                var clock = clocks.iterator().next();
                if (event.signupEnd().length() > 10 && clock.equals(proposed.toLocalTime())) return;
                // Only complete a missing time when the cited 24-hour clock has no AM/PM ambiguity.
                if (event.signupEnd().length() == 10 && RegulationDates.clocksOn(excerpt,day,true).contains(clock)) {
                    plan.signupEnd = proposed.with(clock).toString();
                    draft.suggestions.add("报名截止已按引文中的明确时刻补全为 " + clock + "。");
                    return;
                }
            }
        } catch (DateTimeException invalid) {
            // Keep the draft visible but require a human decision on malformed or conflicting times.
        }
        verify("报名截止的具体时刻");
    }

    private String literal(String input, String label, int maxLength) {
        if (input == null || input.isBlank()) return "";
        String text = field(input, maxLength);
        var found = evidence.resolve(text);
        if (found == null) {
            draft.suggestions.add(label + "没有匹配的原文，请在预览中填写。");
            return "";
        }
        found.addTo(draft, label);
        return text;
    }

    private static String time(String value, boolean end) {
        if (value == null || value.isBlank()) return "";
        try {
            if (value.length() == 10) return LocalDate.parse(value) + (end ? "T23:59" : "T00:00");
            return LocalDateTime.parse(value).truncatedTo(ChronoUnit.MINUTES).toString();
        } catch (DateTimeException invalid) {
            return ""; // A missing date will block creation until the organizer supplies it.
        }
    }

    private boolean datesSupported(List<Line> lines, String... values) {
        for (String value : values) {
            if (value.isBlank()) continue;
            var date = LocalDateTime.parse(value);
            boolean found = false;
            for (var line : lines) {
                String raw = RegulationDates.normalize(line.value());
                try {
                    var period = RegulationDates.game(raw);
                    if (period != null && (period.start().equals(date.toLocalDate())
                            || period.end().equals(date.toLocalDate()))) found = true;
                    // The same sentence can contain both the opening and closing date.
                    String full = date.getYear() + "年" + date.getMonthValue() + "月" + date.getDayOfMonth() + "日";
                    if (raw.contains(full)) found = true;
                } catch (DateTimeException invalid) {
                    // A malformed reference is not evidence.
                }
                if (found) break;
            }
            if (!found) return false;
            String clock = value.substring(11);
            if (!clock.equals("00:00") && !clock.equals("23:59") && lines.stream().noneMatch(line -> {
                try {
                    return RegulationDates.clocksOn(line.original(),date.toLocalDate()).contains(date.toLocalTime());
                } catch (DateTimeException malformed) { return false; }
            })) return false;
        }
        return true;
    }

    private EventPlan.Project project(int code, RegulationProposal.Project input) {
        var project = new EventPlan.Project();
        project.code = code;
        project.name = NAMES.get(code);
        var refs = evidence.cited(input.refs());
        if (refs.isEmpty()) verify(SHORT.get(code) + "的原文位置");
        refs.forEach(line -> line.cite(draft, SHORT.get(code)));
        if (team(code)) {
            project.members = input.members();
            if (project.members != null && refs.stream().noneMatch(line -> measured(line.original(), project.members, Unit.PERSON)))
                verify(SHORT.get(code) + "的组队人数");
        }
        var groups = new HashSet<String>();
        for (var row : bounded(input.groups(), 50)) {
            var group = new EventPlan.Group();
            group.name = field(row.name(), 25);
            if (!groups.add(group.name)) throw new IllegalArgumentException("同一项目出现重名组别");
            group.start = Objects.toString(row.start(), "");
            group.end = Objects.toString(row.end(), "");
            if (group.start.isBlank() && !group.end.isBlank()) {
                group.start = "1900-01-01";
                boundary(draft);
            }
            if (group.end.isBlank() && !group.start.isBlank() && !plan.gameStart.isBlank()) {
                group.end = plan.gameStart.substring(0, 10);
                boundary(draft);
            }
            group.male = labels(row.male());
            group.female = labels(row.female());
            group.shared = labels(row.shared());
            String name = SHORT.get(code) + group.name;
            var sources = evidence.cited(row.refs());
            sources.forEach(line -> line.cite(draft, name));
            if (!supported(sources, refs, group, code)) verify(name + "的年龄及级别");
            project.groups.add(group);
        }
        return project;
    }

    private boolean supported(List<Line> lines, List<Line> projectLines, EventPlan.Group group, int code) {
        if (lines.isEmpty()) return false;
        var body = String.join(" ", lines.stream().map(Line::original).toList());
        var context = fold(body);
        if (!context.contains(fold(group.name))) return false;
        for (String value : List.of(group.start, group.end)) {
            if (value.length() == 10 && !"1900-01-01".equals(value) && !plan.gameStart.startsWith(value)
                    && !body.contains(value.substring(0, 4))) return false;
        }
        boolean hasRange = false;
        boolean exactRange = false;
        for (var line : lines) {
            try {
                var period = RegulationDates.range(line.value(), plan.gameStart.isBlank()
                        ? null : LocalDate.parse(plan.gameStart.substring(0,10)));
                if (period == null || !period.open() && period.start().equals(period.end())) {
                    var days = RegulationDates.explicitDays(line.value());
                    if (days != null) period = days;
                }
                if (period == null || period.end() == null) continue;
                hasRange = true;
                exactRange |= period.start().toString().equals(group.start) && period.end().toString().equals(group.end);
            } catch (DateTimeException malformed) {
                return false;
            }
        }
        if (hasRange && !exactRange) return false;
        if (code == FIGHT && !matchesWeightRows(lines,group)) return false;
        // A project-wide list of actions can apply to every age row. Weights and dates still need row evidence.
        var sharedActions = projectLines.stream().map(line -> fold(line.original())).toList();
        var numbers = numbers(body);
        for (var entries : List.of(group.male, group.female, group.shared)) {
            for (String label : entries) {
                if (context.contains(fold(label))) continue;
                if (code != TEAM && code != FIGHT) {
                    if (sharedActions.stream().anyMatch(line -> line.contains(fold(label)))) continue;
                    return false;
                }
                var expected = numbers(label);
                if (expected.isEmpty() || !numbers.containsAll(expected) || label.endsWith("+") && !context.contains("+"))
                    return false;
            }
        }
        return true;
    }

    private void outside(RegulationProposal.Outside outside) {
        String name = field(outside.name(), 40);
        var ref = evidence.locate(outside);
        if (ref == null || !fold(ref.quote()).contains(fold(name))
                || !("paper".equals(outside.channel()) || "other".equals(outside.channel()))) {
            verify("线下或库外项目“" + name + "”及报名方式");
            return;
        }
        ref.addTo(draft, "需另外配置");
        Integer exact = exactCode(name);
        Integer code = outside.code() == null || outside.code() == -1 ? exact : outside.code();
        if (code != null && (!SHORT.containsKey(code) || exact != null && !exact.equals(code))) {
            verify("“" + name + "”的项目编号与报名方式");
            return;
        }
        boolean paper = "paper".equals(outside.channel());
        if (paper) {
            if (!draft.paperOnly.contains(name)) draft.paperOnly.add(name);
            if (code != null) {
                Integer previous = draft.paperProjectCodes.putIfAbsent(name,code);
                if (previous != null && !previous.equals(code)) verify("“" + name + "”对应的纸质报名项目");
            }
        } else if (code != null && catalog.supports(code)) {
            draft.ask("coverage:" + code, "项目库已有“" + SHORT.get(code) + "”，本次未完整生成。请对照原文在预览补齐，或明确不开放。",
                    new Choice("configured","已在预览中配置"),new Choice("outside","本次不开放线上报名"));
            return;
        }
        draft.ask("outside:" + name, paper ? "原文规定“" + name + "”另收纸质报名表。本次只建其他线上项目吗？"
                        : "“" + name + "”暂不能自动配置，需要与其他项目一起报名吗？",
                new Choice("required", "必须一起报名，暂停创建"),
                new Choice("outside", "另行安排，本次只建其他项目"));
    }

    static void deadline(BuilderDraft draft) {
        draft.ask("deadline", "报名截止日期是否包括当天？", new BuilderDraft.Choice("inclusive", "含当天，23:59 截止"),
                new BuilderDraft.Choice("previous", "前一天 23:59 截止"));
    }

    static void boundary(BuilderDraft draft) {
        draft.ask("boundary", "原文有单侧出生日期界限，是否包含边界当天？请核对预览中的起止日期。",
                new Choice("inclusive", "含边界，按预览"), new Choice("custom", "已手动调整日期"));
    }

    private void verify(String subject) {
        String reason = subject + "的原文依据不足，请对照原件核实当前配置。";
        if (!draft.manual.contains(reason)) draft.manual.add(reason);
        draft.ask("exception:source:" + draft.questions.size(),reason,
                new Choice("manual","采用核对后的预览配置，差异由主办方处理"),
                new Choice("required","必须完整核实，暂停创建"));
    }

    private static List<String> labels(List<String> input) {
        var values = new ArrayList<String>();
        for (String value : bounded(input, 100)) values.add(field(value, 100));
        return values;
    }

    static String field(String value, int limit) {
        if (value == null || value.isBlank() || value.length() > limit || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("模型字段不完整或超长");
        return value.strip();
    }

    static <T> List<T> bounded(List<T> values, int maximum) {
        if (values == null) return List.of();
        if (values.size() > maximum || values.stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("模型返回的条目数量或格式无效");
        return values;
    }
}
