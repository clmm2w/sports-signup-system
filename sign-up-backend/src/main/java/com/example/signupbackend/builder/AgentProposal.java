package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.builder.RegulationProposal.*;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static com.example.signupbackend.builder.ProposalCompiler.*;
import static com.example.signupbackend.builder.RegulationEvidence.*;
import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** A complete candidate for the current upload. No saved draft, authorization or server IDs are bindable. */
record AgentProposal(String sport, Header event, List<Entry> projects, List<Outside> outside,
                     List<Clause> rules, Integer reviewedThrough) {
    record Entry(Integer code, Integer members, String membersQuote, List<Group> groups,
                 List<Integer> refs) implements Claim {
        public String quote() { return membersQuote; }
    }
    record Clause(String field, Integer code, String group, String value, String quote, List<Integer> refs,
                  String ownerText, Boolean enforce, Integer teamNumber) implements Claim {
        Clause {
            if (Objects.equals(code, -1)) code = null;
            if (value != null) value = value.strip();
            if (group != null && group.isBlank()) group = null;
        }
    }

    // A correction may reclassify evidence, but cannot silently lose earlier constraints.
    void retain(AgentProposal previous, BuilderDraft before, BuilderDraft after) {
        if (!after.mandatoryAutomation.containsAll(before.mandatoryAutomation)
                || !after.mandatorySettings.containsAll(before.mandatorySettings))
            throw new IllegalArgumentException("补交内容不能删除或放宽规程中已确认的强制自动执行要求");
        for (var prior : previous.rules) {
            String old = clauseKey(prior.quote);
            if (rules.stream().noneMatch(next -> {
                if (next.quote == null || next.refs == null || Collections.disjoint(next.refs,prior.refs)) return false;
                String revised = clauseKey(next.quote);
                return prior.field.equals(next.field) && Objects.equals(prior.code,next.code)
                        && Objects.equals(prior.group,next.group) && Objects.equals(prior.teamNumber,next.teamNumber)
                        || revised.contains(old) || old.contains(revised);
            })) throw new IllegalArgumentException("缺少先前引用第 " + prior.refs + " 行的条款。请保留原有要求，重新提交完整清单");
        }
    }

    BuilderDraft compile(List<Block> original, List<RegulationLines.Line> lines, LocalDate today,
                         BuilderCapabilities.Available caps, PlanEditor editor) {
        if (!Objects.equals(reviewedThrough, lines.size()) || lines.isEmpty())
            throw new IllegalArgumentException("请完整检查原文至第 " + lines.size() + " 行");
        if (!Set.of("taekwondo", "other").contains(Objects.toString(sport, "")))
            throw new IllegalArgumentException("请说明比赛运动类型");
        if (projects == null || rules == null || outside == null || event == null)
            throw new IllegalArgumentException("缺少基本信息、项目、线下项目或报名规则清单");
        if ("taekwondo".equals(sport)) {
            if (event.signupStart() == null || event.signupEnd() == null || event.gameStart() == null || event.gameEnd() == null)
                throw new IllegalArgumentException("请完整核对 event 中的报名、比赛起止四个日期，原文缺失才写空字符串");
            if (!"缺失".equals(event.deadlineType()) && event.signupEnd().isBlank())
                throw new IllegalArgumentException("有截止依据但 signupEnd 为空，请完整重交报名日期和引文");
        }
        var entries = new ArrayList<Project>();
        for (var entry : bounded(projects, NAMES.size())) {
            if (entry.groups == null || entry.groups.isEmpty())
                throw new IllegalArgumentException("项目缺少组别，无法在线配置的项目请放入 outside");
            entries.add(new Project(entry.code, entry.members, entry.groups, entry.refs, null, null));
        }
        var header = new RegulationProposal(sport, event, entries, outside, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of());
        var draft = new ProposalCompiler(lines, caps).projects(header, original, today);
        draft.analysisMode = "V2 · Kimi 自主建赛";
        draft.coverage.add(new BuilderDraft.Coverage("正文第 1–" + lines.size() + " 行", true, true));
        if (!draft.unsupported.isEmpty()) return draft;
        var evidence = new RegulationEvidence(lines);
        // Account for quantities independently of their interpretation. A headcount might describe
        // a roster, staff, or a quota. Only the model decides which, with a cited disposition.
        var coverage = new Quantities(evidence);
        for (var entry : projects) {
            if (entry.members == null) continue;
            if (!team(entry.code))
                throw new IllegalArgumentException("仅团体项目可设置固定组合人数 members，混双自动限定一男一女");
            var proof = evidence.match(entry);
            if (proof == null || !singleMeasurement(proof.source().quote(),entry.members,Unit.PERSON))
                throw new IllegalArgumentException("请在 projects 的 membersQuote 中引用单个组合的固定人数，refs 含对应行。保留原有 rules，重交完整方案");
            coverage.account(AgentField.members, proof);
            proof.source().addTo(draft, SHORT.get(entry.code) + " · 每个组合人数");
        }
        var edits = new ArrayList<Edit>();
        var targets = new HashSet<List<Object>>();
        var teams = new AgentTeamPolicy();
        var clauses = bounded(rules, 160);
        for (int i = 0; i < clauses.size(); i++) {
            var clause = clauses.get(i);
            try {
                var key = AgentField.resolve(clause.field, AgentField::rule);
                var match = evidence.match(clause);
                if (match == null)
                    throw new IllegalArgumentException("quote 需逐字摘自 refs 指定的行，含完整数量和量词");
                if (clause.teamNumber != null && key != AgentField.maxAthletesPerTeam)
                    throw new IllegalArgumentException("teamNumber 只表示逐队不同人数时的队号");
                var source = match.source();
                coverage.account(key, match);
                var value = key.operand(field(clause.value, 300));
                boolean required = Boolean.TRUE.equals(clause.enforce);
                if (!key.editable()) {
                    review(draft, clause, key, value, source, required);
                    continue;
                }
                var edit = new Edit(key.internal, clause.code, clause.group, value);
                if (!ModelEdits.isSetting(edit))
                    throw new IllegalArgumentException(ModelEdits.agentTarget(key.internal)
                            + "。可用项目 " + draft.plan.projects.stream().map(p -> SHORT.get(p.code) + "=" + p.code).toList());
                if (!targets.add(Arrays.asList(key, clause.code, clause.group, clause.teamNumber)))
                    throw new IllegalArgumentException("设置目标重复，冲突应单列为待确认问题");
                ModelEdits.verifyTarget(draft.plan, edit, source.quote());
                verifyValue(key, value, source.quote());
                if (key.quota() && !hasOwner(clause, source)) {
                    review(draft, clause, AgentField.quota, value, source, required);
                    continue;
                }
                source.addTo(draft, key == AgentField.allowMultipleTeams ? "允许多队" : ModelEdits.label(key.internal));
                if (teams.collect(key, clause, source)) continue;
                edits.add(edit);
                if (required) draft.mandatorySettings.add(AdmissionRequirement.from(draft.plan,
                        new Edit("require", clause.code, clause.group, key.internal + "=" + value)));
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("rules[" + i + "] " + invalid.getMessage());
            }
        }
        teams.apply(draft, edits);
        if (!edits.isEmpty()) editor.apply(draft, edits, List.of());
        var omitted = evidence.unaccounted(coverage.people,coverage.teams);
        if (!omitted.isEmpty()) {
            draft.incomplete = "第 " + omitted.stream().limit(24).toList() + " 行仍有数量未核对，请补全限制或说明对应的组队、人工或固定规则。";
            draft.coverage.set(0, new BuilderDraft.Coverage(draft.coverage.get(0).range(), true, false));
        }
        draft.undo.clear();
        // PlanEditor also handles explicit UI answers. Initial proposals never answer a question.
        draft.plan.answers.clear();
        return draft;
    }

    private static boolean hasOwner(Clause clause, Citation source) {
        String owner = fold(Objects.toString(clause.ownerText, ""));
        return owner.length() >= 2 && owner.length() <= 50 && fold(source.quote()).contains(owner)
                && !hasHeadcount(owner);
    }

    private static void verifyValue(AgentField field, String value, String quote) {
        boolean valid;
        try {
            valid = switch (field.kind) {
                case ATHLETES -> singleMeasurement(quote, Integer.valueOf(value), Unit.PERSON);
                case TEAMS -> singleMeasurement(quote, Integer.valueOf(value), Unit.TEAM);
                case SCORES -> {
                    var numbers = Arrays.stream(value.split("[、，,;；]", -1)).map(String::strip).map(BigDecimal::new).toList();
                    yield orderedNumbers(quote, numbers);
                }
                case LABEL -> value.length() <= 30;
                case SWITCH, SELECTION -> Set.of("true", "false").contains(value);
                default -> false;
            };
        } catch (NumberFormatException invalid) {
            valid = false;
        }
        if (!valid) throw new IllegalArgumentException(field.name() + " 的值或量词与引文不符，请单独引用该项或列为待确认");
    }

    // Track people and teams separately. Overlapping quotes are common in tables and compound sentences.
    private static final class Quantities {
        private final RegulationEvidence evidence;
        private final BitSet people = new BitSet();
        private final BitSet teams = new BitSet();
        private final Map<Match,AgentField> owners = new LinkedHashMap<>();

        Quantities(RegulationEvidence evidence) { this.evidence = evidence; }

        void account(AgentField key, Match claim) {
            if (key.quota() || key == AgentField.quota || key == AgentField.members) {
                for (var prior : owners.entrySet()) {
                    if (prior.getValue() != key && evidence.sameMeasurement(prior.getKey(),claim,Unit.PERSON))
                        throw new IllegalArgumentException("第 " + claim.source().firstLine() + " 行同一处人数同时用于 "
                                + prior.getValue() + " 与 " + key + "。同一数值只归入一个计数范围，核对主体，无法确定时只列 quota");
                }
                owners.put(claim,key);
            }
            if (key.quota() || key.kind == AgentField.Kind.REVIEW || key == AgentField.members) people.set(claim.start(),claim.end());
            if (key.kind == AgentField.Kind.TEAMS || key.kind == AgentField.Kind.REVIEW
                    || key == AgentField.requirePreviousTeamFull || key == AgentField.maxAthletesPerTeam)
                teams.set(claim.start(),claim.end());
        }
    }

    private static void manual(BuilderDraft draft, Citation source) {
        String item = source.location() + " · " + source.quote();
        if (!draft.manual.contains(item)) draft.manual.add(item);
    }

    private static void review(BuilderDraft draft, Clause clause, AgentField key, String value, Citation source,
                               boolean required) {
        source.addTo(draft, "条款核对");
        String note = value + "（" + source.location() + "，原文“" + source.quote() + "”）";
        if (required || key == AgentField.blocked) {
            draft.mandatoryAutomation.add(source.quote());
            return;
        }
        switch (key) {
            case manual -> manual(draft, source);
            case policy -> {
                // A free-form assertion about the platform is never proof of automatic enforcement.
                if (!BuilderCapabilities.FIXED_POLICIES.containsKey(value)) manual(draft, source);
                else draft.suggestions.add("平台规则 · " + BuilderCapabilities.FIXED_POLICIES.get(value));
            }
            case decision -> {
                draft.manual.add(note);
                draft.ask("section:agent:" + draft.questions.size(), note,
                        new Choice("manual", "已核对预览配置，剩余要求由主办方处理"),
                        new Choice("required", "需要系统完整执行，暂停创建"));
            }
            case quota -> {
                if (!value.matches("[1-9][0-9]{0,4}") || !singleMeasurement(source.quote(), Integer.valueOf(value), Unit.PERSON))
                    throw new IllegalArgumentException("待确认的名额请引用单一明确人数，其他冲突用 decision");
                int number = Integer.parseInt(value);
                if (clause.code == null) EventQuotaDecision.ask(draft, source, number);
                else {
                    var project = draft.plan.find(clause.code);
                    var choices = new ArrayList<Choice>();
                    choices.add(new Choice("unit", "本项目每单位共 " + number + " 人"));
                    choices.add(new Choice("team", "本项目每支代表队 " + number + " 人"));
                    if (individual(project.code)) choices.add(new Choice("level", "每单位每个小项 " + number + " 人"));
                    String id = "quota:" + project.code + ":" + source.firstLine() + ":" + number;
                    draft.ask(id, SHORT.get(project.code) + "的“" + source.quote() + "”按什么范围计算？", choices.toArray(Choice[]::new));
                }
            }
            case younger -> {
                if (clause.code == null || !canPromote(draft.plan.find(clause.code).code))
                    throw new IllegalArgumentException("该项目不支持低龄上调，请列为待确认");
                draft.ask("younger:" + clause.code, note, new Choice("anchor","允许低龄上调，至少一人适龄"),
                        new Choice("strict","全员须符合年龄"));
            }
            default -> throw new IllegalArgumentException("不支持的条款字段 " + key);
        }
    }
}
