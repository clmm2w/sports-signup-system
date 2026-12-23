package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.EventPlan.Project;
import com.example.signupbackend.builder.RegulationProposal.*;

import java.math.BigDecimal;
import java.util.*;

import static com.example.signupbackend.builder.ProposalCompiler.bounded;
import static com.example.signupbackend.builder.RegulationEvidence.*;
import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** Validates the quantities and references in a semantic proposal, then sets only supported draft fields. */
final class ProposalRules {
    private final BuilderDraft draft;
    private final EventPlan plan;
    private final RegulationEvidence evidence;
    private final Map<Integer, Project> projects = new LinkedHashMap<>();
    private final LimitCoverage coverage;
    private final RegulationAutomation automation;
    private final Map<Integer, Boolean> within = new HashMap<>();
    private final Set<Integer> uncertainWithin = new HashSet<>();
    private final Set<String> exceptions = new HashSet<>();
    private int unresolved;

    ProposalRules(BuilderDraft draft, RegulationEvidence evidence) {
        this.draft = draft;
        this.plan = draft.plan;
        this.evidence = evidence;
        this.coverage = new LimitCoverage(evidence);
        this.automation = new RegulationAutomation(draft,evidence);
        plan.projects.forEach(project -> projects.put(project.code, project));
    }

    void apply(Conditions input, RegulationProposal proposal) {
        coverage.index(proposal.limitFacts(),this::review);
        var personnel = bounded(input.quotas(),60);
        var quotas = athleteLimits(personnel,proposal.staff());
        var teamQuotas = bounded(input.teamQuotas(),60);
        delegations(bounded(input.delegations(),20),personnel,quotas,teamQuotas,proposal.event().multiTeamText());
        totals(quotas.stream().filter(q -> Integer.valueOf(-1).equals(q.code())).toList());
        quotas(quotas.stream().filter(q -> !Integer.valueOf(-1).equals(q.code())).toList(),teamQuotas);
        teams(teamQuotas);
        permissions(input);
        promotions(bounded(input.younger(),40));
        for (var scoring : bounded(input.points(), 40)) points(scoring);
        for (var declared : bounded(input.declared(), 60)) declared(declared);
        for (String quote : bounded(input.manual(), 120)) evidence.manual(draft,quote);
        int omitted = 0;
        for (var issue : bounded(input.policies(), 60)) {
            if ("内置".equals(issue.kind()) && issue.policy() != null
                    && BuilderCapabilities.FIXED_POLICIES.containsKey(issue.policy())) {
                // A built-in label is optional metadata. It can never create,
                // relax or satisfy a setting, even if its quote is authentic.
                var source = evidence.locate(issue);
                if (source == null) omitted++;
                else {
                    evidence.cite(draft,"规程条款 · Kimi 归类为" + issue.policy(),issue,source);
                    coverage.nonAdmission(issue,false);
                }
                continue;
            }
            if (!valid(issue, "特殊条款")) continue;
            coverage.account(issue,null,null);
            exception(issue.quote());
        }
        if (omitted > 0) draft.suggestions.add(omitted + " 条附加的固定规则引用未通过原文校验，已排除。");
        coverage.check(draft,proposal.limitRefs(),this::review);
        automation.apply(input,proposal.executionFacts());
        var speed = projects.get(SPEED);
        if (speed != null && !within.containsKey(SPEED) && !uncertainWithin.contains(SPEED)
                && speed.groups.stream().anyMatch(g ->
                g.male.size() > 1 || g.female.size() > 1 || g.shared.size() > 1))
            draft.ask("multiple", "电子竞速允许同一人报多个小项吗？",
                    new Choice("yes", "允许兼报"), new Choice("no", "只报一项"));
        boolean mayUseTeams = projects.values().stream().anyMatch(p -> p.perDelegation != null)
                || draft.questions.stream().anyMatch(q -> q.id().startsWith("speed:") || q.id().startsWith("quota:"));
        if (plan.delegations.isEmpty() && mayUseTeams)
            draft.ask("delegationMode", "有项目按每支代表队限额。同一单位可以派多支代表队吗？",
                    new Choice("single", "每单位只派一队"), new Choice("multi", "允许多队，各队分别限额"));
    }

    private boolean sameSource(Claim first, Claim second) {
        if (first.quote() == null || second.quote() == null
                || !clauseKey(first.quote()).equals(clauseKey(second.quote()))) return false;
        var a = evidence.locate(first);
        var b = evidence.locate(second);
        return a != null && b != null && a.firstLine() == b.firstLine() && a.lastLine() == b.lastLine();
    }

    private void permissions(Conditions input) {
        var across = bounded(input.across(),40);
        var inside = bounded(input.within(),40);
        var crossPermissions = new HashMap<Set<Integer>,Boolean>();
        var forbidden = new LinkedHashSet<Set<Integer>>();
        var disputed = new HashSet<Integer>();
        for (var rule : across) {
            if (rule.codes() != null && rule.codes().size() == 1 && inside.contains(rule)) continue;
            if (!valid(rule,"跨项兼报")) continue;
            var ids = targets(rule.codes()).stream().map(p -> p.code).toList();
            if (ids.size() < 2 || rule.allow() == null || !"硬性".equals(rule.force())) {
                disputed.addAll(ids);
                exception(rule.quote());
                continue;
            }
            for (int i=0; i<ids.size(); i++) {
                for (int j=i+1; j<ids.size(); j++) {
                    var pair = Set.of(ids.get(i),ids.get(j));
                    var previous = crossPermissions.putIfAbsent(pair,rule.allow());
                    if (previous != null && !previous.equals(rule.allow())) {
                        disputed.addAll(pair);
                        review(SHORT.get(ids.get(i)) + "与" + SHORT.get(ids.get(j)) + "的兼报条款相互矛盾");
                    }
                }
            }
            if (!rule.allow()) forbidden.add(new LinkedHashSet<>(ids));
        }
        // Overlapping exclusions cannot be encoded by one exclusiveGroup per project.
        for (var group : forbidden) {
            if (forbidden.stream().anyMatch(other -> !other.equals(group) && !Collections.disjoint(group,other))) {
                disputed.addAll(group);
                review("项目互斥范围重叠，请在项目预览中核对");
            }
        }
        for (var group : forbidden) {
            if (!Collections.disjoint(group,disputed)) continue;
            String name = String.join("与",group.stream().map(SHORT::get).toList());
            if (name.length() > 30) name = "互斥组" + group.iterator().next();
            for (int id : group) projects.get(id).exclusiveGroup = name;
            for (var rule : across) {
                if (Boolean.FALSE.equals(rule.allow()) && "硬性".equals(rule.force())
                        && rule.codes() != null && group.equals(new HashSet<>(rule.codes())))
                    for (int id : group) automation.track(rule,id,null,"exclusiveGroup",name);
            }
        }
        for (var rule : inside) {
            if (!valid(rule,"项目内兼报")) continue;
            if (across.stream().anyMatch(r -> r.codes() != null && r.codes().size() > 1 && sameSource(r,rule))) {
                review("同一条依据同时用于项目间兼报和项目内多选，请核对两种范围");
                continue;
            }
            for (var p : targets(rule.codes())) {
                if (!individual(p.code) || rule.allow() == null || !"硬性".equals(rule.force())) {
                    uncertainWithin.add(p.code);
                    exception(rule.quote());
                    continue;
                }
                Boolean old = within.putIfAbsent(p.code,rule.allow());
                if (old != null && !old.equals(rule.allow())) {
                    uncertainWithin.add(p.code);
                    review(SHORT.get(p.code) + "的兼项要求不一致");
                }
            }
        }
        within.forEach((code,value) -> {
            if (uncertainWithin.contains(code)) return;
            draft.observedMultiple.add(code);
            projects.get(code).multiple = value;
            for (var rule : inside) {
                if (rule.codes() != null && rule.codes().contains(code) && "硬性".equals(rule.force())
                        && value.equals(rule.allow())) automation.track(rule,code,null,"multiple",value);
            }
        });
        var restrictions = new LinkedHashSet<Integer>();
        var conditional = new HashSet<Integer>();
        for (var rule : bounded(input.memberOnce(),40)) {
            if (!valid(rule,"个人限项")) continue;
            var selected = targets(rule.codes());
            if (!"硬性".equals(rule.force())) {
                selected.forEach(p -> conditional.add(p.code));
                exception(rule.quote());
                continue;
            }
            if (bounded(input.policies(),60).stream().anyMatch(p -> "内置".equals(p.kind()) && sameSource(p,rule))) {
                selected.forEach(p -> conditional.add(p.code));
                review("同一条款被解释为人员归属限制和组合判重，请核对是否允许更换搭档");
                continue;
            }
            for (var p : selected) {
                if (team(p.code) || p.code == PAIR) {
                    restrictions.add(p.code);
                    automation.track(rule,p.code,null,"byMember",true);
                }
                else review(SHORT.get(p.code) + "不是团体或混双项目，请核对限项要求");
            }
        }
        restrictions.removeAll(conditional);
        restrictions.forEach(code -> projects.get(code).byMember = true);
    }

    private void promotions(List<Promotion> rules) {
        var supported = new LinkedHashMap<Integer,String>();
        var blocked = new HashSet<Integer>();
        for (var rule : rules) {
            if (!valid(rule,"越组")) continue;
            for (var p : targets(rule.codes())) {
                boolean exact = canPromote(p.code) && "硬性".equals(rule.force())
                        && "低龄上调".equals(rule.direction()) && "全项目".equals(rule.scope())
                        && Integer.valueOf(1).equals(rule.minInGroup())
                        && measured(rule.quote(),rule.minInGroup(),Unit.PERSON)
                        && rule.maxSteps() == null && rule.maxYounger() == null;
                if (exact) supported.put(p.code,rule.quote());
                else {
                    blocked.add(p.code);
                    var source = evidence.locate(rule);
                    String identity = source.firstLine() + "|" + source.lastLine() + "|" + clauseKey(rule.quote());
                    String key = DraftStore.digest(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0,16);
                    if (!draft.manual.contains(rule.quote())) draft.manual.add(rule.quote());
                    draft.ask("promotionReview:" + p.code + ":" + key,
                            SHORT.get(p.code) + "的越组条件“" + rule.quote()
                                    + "”无法完整执行。按全员适龄报名时，系统会拒绝越组选手，不能靠线下核验放行。",
                            new Choice("wait","保留原越组条件，暂停创建"),
                            new Choice("strict","主办方已同意取消该越组条件，改为全员适龄"));
                }
            }
        }
        supported.forEach((code,quote) -> {
            if (blocked.contains(code)) return;
            draft.ask("younger:" + code,SHORT.get(code) + "的“" + quote + "”是否按项目允许低龄上调？"
                            + "至少一人须符合本组年龄，超龄不能下调，不限制上调跨度和人数。",
                    new Choice("anchor","允许低龄上调，至少一人适龄"),new Choice("strict","全员须符合年龄"));
        });
    }

    // Preserve separately classified staff and roster clauses. Only athlete limits can enter the admission policy.
    private List<Quota> athleteLimits(List<Quota> rows, List<String> staff) {
        var limits = new ArrayList<Quota>();
        var unlimited = new HashSet<Integer>();
        for (var q : rows) {
            switch (Objects.toString(q.measure(), "")) {
                case "工作人员" -> {
                    if (valid(q,"工作人员名额")) {
                        evidence.manual(draft,q.quote());
                        coverage.nonAdmission(q,bounded(staff,36).stream().anyMatch(s ->
                                clauseKey(s).equals(clauseKey(q.quote())) && evidence.locate(s,q.refs()) != null));
                    }
                }
                case "组合人数" -> valid(q,"组合人数");
                case "人数不限" -> {
                    if (valid(q,"报名人数不限")) {
                        if (hasHeadcount(q.quote()) || q.n() != null || q.code() == null) {
                            review("“" + q.quote() + "”无法核实为明确的不限人数条款，请区分名额和人数统计方式");
                            continue;
                        }
                        if (q.force() != null && !"硬性".equals(q.force())) exception(q.quote());
                        unlimited.add(q.code());
                        coverage.account(q,null,null);
                    }
                }
                case "运动员名额" -> {
                    if (q.quote() == null || q.quote().isBlank()) {
                        review("运动员限额缺少原文");
                        continue;
                    }
                    boolean staffOnly = bounded(staff,36).stream().anyMatch(s ->
                            clauseKey(s).contains(clauseKey(q.quote())) && evidence.locate(s,q.refs()) != null);
                    boolean otherMeasure = rows.stream().anyMatch(other ->
                            ("工作人员".equals(other.measure()) || "组合人数".equals(other.measure())) && sameSource(q,other));
                    if (staffOnly || otherMeasure) {
                        review("同一条款同时被标为工作人员或组合人数和运动员名额，未自动套用");
                        continue;
                    }
                    limits.add(q);
                }
                default -> review("人员名额没有标明计数对象，未自动应用");
            }
        }
        limits.removeIf(q -> {
            if (!unlimited.contains(q.code())) return false;
            valid(q,"名额冲突");
            review("同一项目同时有运动员限额和人数不限的条款，未自动套用");
            return true;
        });
        return limits;
    }

    private final Set<TeamQuota> disputedTeamCounts = new HashSet<>();
    private final Set<Quota> disputedOwners = new LinkedHashSet<>();

    // Compare independently located excerpts, never a team count from another row.
    private List<TeamQuota> matchingTeamCounts(List<TeamQuota> candidates, Citation source, Integer n) {
        if (source == null) return List.of();
        String text = clauseKey(source.quote());
        return candidates.stream().filter(q -> {
            if (n != null && !n.equals(q.n()) || !singleMeasurement(q.quote(),q.n(),Unit.TEAM)
                    || !measured(source.quote(),q.n(),Unit.TEAM)) return false;
            String part = clauseKey(q.quote());
            if (!text.contains(part) && !part.contains(text)) return false;
            var other = evidence.locate(q);
            return other != null && source.lastLine() >= other.firstLine() && source.firstLine() <= other.lastLine();
        }).distinct().toList();
    }

    private boolean explicitlyQualified(String force) {
        return "原则".equals(force) || "例外".equals(force);
    }

    private boolean independentlyIndexed(List<TeamQuota> claims) {
        if (claims.size() != 1) return false;
        var q = claims.get(0);
        var p = projects.get(q.code());
        return p != null && supportsTeamQuota(p.code) && q.groups() != null && "硬性".equals(q.force())
                && coverage.indexed(q,q.n(),Unit.TEAM);
    }

    // Clipping a conditional clause down to its numeric fragment cannot turn it into a hard rule.
    private boolean nestedSource(Claim rule, Claim other) {
        if (rule.quote() == null || other.quote() == null) return false;
        String a = clauseKey(rule.quote()), b = clauseKey(other.quote());
        if (a.isEmpty() || b.isEmpty() || !a.contains(b) && !b.contains(a)) return false;
        var source = evidence.locate(rule);
        var qualifier = evidence.locate(other);
        return source != null && qualifier != null && source.lastLine() >= qualifier.firstLine()
                && qualifier.lastLine() >= source.firstLine();
    }

    private boolean conflictingOwner(Delegations rule, List<Quota> athletes) {
        if (rule.perTeam() == null || explicitlyQualified(rule.force())) return false;
        Claim proof = Objects.toString(rule.perTeamQuote(),"").isBlank() ? rule :
                new LimitFact(rule.perTeamQuote(),rule.perTeamRefs());
        if (!singleMeasurement(proof.quote(),rule.perTeam(),Unit.PERSON)) return false;
        var conflicts = athletes.stream().filter(q -> Integer.valueOf(-1).equals(q.code())
                && rule.perTeam().equals(q.n()) && "硬性".equals(q.force())
                && "单位".equals(owner(q)) && "合计".equals(q.partition())
                && Objects.toString(q.subject(),"").isBlank()
                && singleMeasurement(q.quote(),q.n(),Unit.PERSON) && nestedSource(proof,q)).toList();
        disputedOwners.addAll(conflicts);
        return !conflicts.isEmpty();
    }

    private void delegations(List<Delegations> rules, List<Quota> personnel, List<Quota> athletes,
                             List<TeamQuota> teamQuotas, String firstPass) {
        var maxima = new LinkedHashSet<Integer>();
        var caps = new LinkedHashSet<List<Integer>>();
        var maximumRules = new ArrayList<Delegations>();
        var headcountRules = new LinkedHashMap<Delegations,List<TeamCap>>();
        var numberedSizes = new LinkedHashSet<Integer>();
        var previous = new LinkedHashSet<Boolean>();
        boolean permitted = false;
        boolean disputedMax = false, disputedCaps = false, disputedPrevious = false;
        for (var rule : rules) {
            var byNumber = bounded(rule.teamCaps(),10);
            // An empty slot asserts neither a headcount nor permission for unlimited entries.
            // A mixed array still needs validation as a whole to avoid expanding any one cap.
            if (!byNumber.isEmpty() && byNumber.stream()
                    .allMatch(cap -> cap.n() == null && Boolean.FALSE.equals(cap.unlimited()))) {
                for (var cap : byNumber) {
                    if (cap.quote() != null && hasHeadcount(cap.quote())
                            && personnel.stream().noneMatch(q -> sameSource(q,cap))) {
                        review("分队人数条款缺少对应人数，请核对原文中的各队名额");
                        break;
                    }
                }
                byNumber = List.of();
            }
            boolean hasLimit = rule.maxTeams() != null || rule.perTeam() != null || !byNumber.isEmpty();
            if (rule.caps() != null && !rule.caps().isEmpty()) {
                review("各队名额缺少逐队的队号和人数依据，未按数组位置分配名额");
                continue;
            }
            if (personnel.stream().anyMatch(q -> ("工作人员".equals(q.measure()) || "组合人数".equals(q.measure()))
                    && sameSource(rule,q))) {
                if (hasLimit || Boolean.TRUE.equals(rule.previousFull()) || !Objects.toString(rule.multiTeamText(),"").isBlank())
                    review("同一条依据被同时用于代表队和工作人员或组合人数，未自动设置分队规则");
                continue;
            }
            if (!hasLimit && !Boolean.TRUE.equals(rule.previousFull()) && Objects.toString(rule.multiTeamText(),"").isBlank()
                    && athletes.stream().anyMatch(q -> "单位".equals(owner(q)) && sameSource(rule,q))) continue;
            Integer max = rule.maxTeams();
            var source = evidence.locate(rule);
            var permission = Objects.toString(rule.multiTeamText(),"").isBlank()
                    ? null : evidence.locate(rule.multiTeamText(),rule.refs());
            var shared = matchingTeamCounts(teamQuotas,source,max);
            if (max != null && !shared.isEmpty()) {
                // A genuine competition between two scopes must remain undecided.
                // If the independent index already rules out an event-wide count,
                // the project claim still has to pass its own full checks below.
                if (!singleMeasurement(rule.quote(),max,Unit.TEAM)) {
                    review("同一引文包含多项队数，无法独立核实代表队数");
                } else if (!"硬性".equals(rule.force()) || !independentlyIndexed(shared) || coverage.matches(rule,max,Unit.TEAM)) {
                    disputedTeamCounts.addAll(shared);
                    review("同一队数同时用于团体参赛组合和单位代表队，请核对适用范围");
                }
                continue;
            }
            var sharedPermission = matchingTeamCounts(teamQuotas,permission,null);
            if (!sharedPermission.isEmpty()) {
                if (!"硬性".equals(rule.force()) || !independentlyIndexed(sharedPermission)) {
                    disputedTeamCounts.addAll(sharedPermission);
                    review("同一队数被用作分队许可和团体上限，缺少独立的范围依据");
                } else if (hasLimit || Boolean.TRUE.equals(rule.previousFull()))
                    review("分队许可和团体组合数共用依据，请核实独立的分队条款");
                continue;
            }
            if (!valid(rule,"代表队限额")) continue;
            boolean ownerConflict = byNumber.isEmpty() && conflictingOwner(rule,athletes);
            disputedCaps |= ownerConflict;
            var qualifiers = rules.stream().filter(other -> !"硬性".equals(other.force())
                    && nestedSource(rule,other)).toList();
            boolean qualified = !qualifiers.isEmpty();
            boolean independentPermission = permission != null && !hasTeamCount(permission.quote())
                    && !clauseKey(permission.quote()).equals(clauseKey(rule.quote()));
            if (max != null && (!singleMeasurement(rule.quote(),max,Unit.TEAM)
                    || !coverage.matches(rule,max,Unit.TEAM))) {
                if (qualified && independentPermission && "硬性".equals(rule.force())) {
                    permission.addTo(draft,"同单位分队");
                    permitted = true;
                }
                review("最多代表队数缺少独立的队数依据或与名额索引不一致");
                continue;
            }
            var values = ownerConflict ? List.<Integer>of() : teamLimits(rule,byNumber);
            if (values == null) continue;
            if (!"硬性".equals(rule.force())) {
                disputedMax |= max != null;
                disputedCaps |= !values.isEmpty();
                disputedPrevious |= rule.previousFull() != null;
                exception(rule.quote());
                if (explicitlyQualified(rule.force())) {
                    if (max != null) coverage.account(rule,max,Unit.TEAM);
                    accountTeamLimits(rule,byNumber);
                }
                continue;
            }
            if (qualified && max != null) {
                disputedMax = true;
                if (qualifiers.stream().allMatch(other -> explicitlyQualified(other.force()))) {
                    qualifiers.forEach(other -> exception(other.quote()));
                    coverage.account(rule,max,Unit.TEAM);
                }
            }
            if (!Objects.toString(rule.multiTeamText(),"").isBlank()) {
                if (permission == null) {
                    review("同单位分队的依据缺失或位置不明确");
                    continue;
                }
                if (!qualified || independentPermission) {
                    permission.addTo(draft,"同单位分队");
                    permitted = true;
                }
            }
            if (max != null && !qualified) {
                maxima.add(max);
                maximumRules.add(rule);
            }
            if (!values.isEmpty()) {
                List<? extends Claim> sources = !byNumber.isEmpty() ? byNumber :
                        Objects.toString(rule.perTeamQuote(),"").isBlank() ? List.of(rule) :
                                List.of(new LimitFact(rule.perTeamQuote(),rule.perTeamRefs()));
                if (rules.stream().anyMatch(other -> !"硬性".equals(other.force())
                        && sources.stream().anyMatch(part -> nestedSource(part,other)))) {
                    disputedCaps = true;
                    review("分队人数的依据同时带有附加条件，未自动设置人数上限");
                }
                caps.add(values);
                if (!byNumber.isEmpty()) numberedSizes.add(byNumber.size());
                headcountRules.put(rule,byNumber);
            }
            if (rule.previousFull() != null) {
                previous.add(rule.previousFull());
                automation.track(rule,null,null,"requirePreviousFull",rule.previousFull());
            }
        }
        if (maxima.size() > 1 || (maxima.contains(1) && permitted)) {
            review("同单位分队的条款互相矛盾，请核实队数和人数");
            return;
        }
        Integer max = maxima.isEmpty() || disputedMax ? null : maxima.iterator().next();
        if (Objects.equals(max,1)) {
            if (!caps.isEmpty()) review("只派一队时请核对全场单位人数上限");
            maximumRules.forEach(rule -> coverage.account(rule,max,Unit.TEAM));
            return;
        }
        if (!permitted && max == null) {
            if (!caps.isEmpty() || previous.contains(true) || !Objects.toString(firstPass,"").isBlank())
                review("是否允许同一单位派多队尚未核实，未自动启用多队报名");
            return;
        }
        if (caps.size() > 1) review("代表队人数上限存在不同版本，请核实各队名额");
        // The registration service repeats the last cap for every subsequent team.
        // An ordinal alone cannot establish that subsequent teams share this limit.
        if (!numberedSizes.isEmpty() && (max == null || !numberedSizes.equals(Set.of(max)))) {
            disputedCaps = true;
            review("分队名额未覆盖明确的全部代表队。请核实最多派队数和后续各队人数，避免沿用最后一队名额");
        }
        if (previous.size() > 1) review("前队报满限制存在不同版本，请核实开队条件");
        boolean confirmedCaps = !disputedCaps && caps.size() == 1;
        plan.delegations.addAll(confirmedCaps ? caps.iterator().next() : Collections.singletonList(null));
        plan.maxDelegations = max;
        plan.requirePreviousFull = !disputedPrevious && previous.size() == 1 && previous.contains(true);
        if (max != null) for (var rule : maximumRules) {
            coverage.account(rule,max,Unit.TEAM);
            automation.track(rule,null,null,"maxDelegations",max);
        }
        if (confirmedCaps) headcountRules.forEach((rule,byNumber) -> {
            accountTeamLimits(rule,byNumber);
            automation.track(rule,null,null,"delegations",plan.delegations);
            for (var cap : byNumber) automation.track(cap,null,null,"delegations",plan.delegations);
            if (rule.perTeam() != null && !Objects.toString(rule.perTeamQuote(),"").isBlank())
                automation.track(evidence.locate(rule.perTeamQuote(),rule.perTeamRefs()),null,null,"delegations",plan.delegations);
        });
    }

    private void accountTeamLimits(Delegations rule, List<TeamCap> byNumber) {
        if (rule.perTeam() != null) {
            var proof = Objects.toString(rule.perTeamQuote(),"").isBlank()
                    ? evidence.locate(rule) : evidence.locate(rule.perTeamQuote(),rule.perTeamRefs());
            coverage.account(rule,proof,rule.perTeam(),Unit.PERSON);
        }
        for (var cap : byNumber) coverage.account(cap,cap.n(),Unit.PERSON);
    }

    private List<Integer> teamLimits(Delegations rule, List<TeamCap> byNumber) {
        if (byNumber.isEmpty()) {
            if (rule.perTeam() == null) return List.of();
            var proof = evidence.locate(rule);
            if (!Objects.toString(rule.perTeamQuote(),"").isBlank()) {
                proof = evidence.locate(rule.perTeamQuote(),rule.perTeamRefs());
                if (proof != null) proof.addTo(draft,"代表队运动员人数");
            }
            if (proof == null || !singleMeasurement(proof.quote(),rule.perTeam(),Unit.PERSON)
                    || !coverage.matches(rule,proof,rule.perTeam(),Unit.PERSON)) {
                review("每队人数上限没有独立、唯一的原文依据，请核实各队名额");
                return null;
            }
            return List.of(rule.perTeam());
        }
        if (rule.perTeam() != null) {
            review("同一条款同时给出统一人数和分队名额，请核实各队人数");
            return null;
        }
        var ordered = new TreeMap<Integer,Integer>();
        for (var cap : byNumber) {
            boolean clearValue = Boolean.TRUE.equals(cap.unlimited()) ? cap.n() == null
                    && cap.quote() != null && !hasHeadcount(cap.quote()) : singleMeasurement(cap.quote(),cap.n(),Unit.PERSON);
            if (!valid(cap,"分队名额") || !clearValue || cap.no() == null || cap.no() > byNumber.size()
                    || !singleMeasurement(cap.quote(),cap.no(),Unit.DELEGATION) || ordered.containsKey(cap.no())
                    || !coverage.matches(cap,cap.n(),Unit.PERSON)) {
                review("分队名额需要从一队连续列出，每队的队号和人数必须能在各自的原文中核对");
                return null;
            }
            ordered.put(cap.no(),cap.n());
        }
        return new ArrayList<>(ordered.values());
    }

    private String owner(Quota row) {
        String actor = fold(Objects.toString(row.ownerText(),""));
        if (actor.isEmpty() || actor.equals(fold(Objects.toString(row.subject(),"")))
                || !evidence.contains(row,actor)) return "未说明";
        return row.owner();
    }

    private void totals(List<Quota> rows) {
        var units = new LinkedHashSet<Integer>();
        var delegations = new LinkedHashSet<Integer>();
        var unitRows = new ArrayList<Quota>();
        var teamRows = new ArrayList<Quota>();
        boolean unitDisputed = false, teamDisputed = false;
        for (var row : rows) {
            if (coverage.accountedAsTeamCount(row)) {
                draft.suggestions.add("“" + row.quote() + "”仅核实了队数。另提议的人数没有原文依据，已排除。");
                continue;
            }
            if (!valid(row,"全场名额")) continue;
            if (!Objects.toString(row.subject(),"").isBlank()) {
                review("“" + row.quote() + "”标为全场限额但又注明了适用项目，请核实是否仅限部分项目");
                continue;
            }
            boolean team = "代表队".equals(owner(row));
            boolean unit = "单位".equals(owner(row));
            boolean matches = coverage.matches(row,row.n(),Unit.PERSON);
            boolean disputed = disputedOwners.contains(row);
            if ((disputed || !team && !unit || !matches) && ("未说明".equals(row.partition()) || "合计".equals(row.partition()))
                    && ("冲突".equals(row.force()) || "硬性".equals(row.force()) || "未说明".equals(row.force()))
                    && coverage.askEventOwner(draft,row)) continue;
            if (disputed || !singleMeasurement(row.quote(),row.n(),Unit.PERSON) || !matches) {
                review("全场人数上限缺少独立的人数依据或与名额索引不一致");
                continue;
            }
            if (!"合计".equals(row.partition())) {
                review("“" + row.quote() + "”未明确全场名额的计算范围，请核对");
                continue;
            }
            if (!"硬性".equals(row.force())) {
                teamDisputed |= team;
                unitDisputed |= unit;
                if (!"冲突".equals(row.force())) {
                    coverage.account(row,row.n(),Unit.PERSON);
                    exception(row.quote());
                    continue;
                }
            }
            if ("硬性".equals(row.force())) {
                if (unit) automation.track(row,null,null,"unitLimit",row.n());
                if (team) automation.track(row,null,null,"delegations",List.of(row.n()));
            }
            if (team) {
                delegations.add(row.n());
                teamRows.add(row);
            } else if (unit) {
                units.add(row.n());
                unitRows.add(row);
            }
            else review("全场名额没有说明由哪个单位或代表队使用");
        }
        if (units.size() > 1) {
            var choices = units.stream().map(n -> new Choice(String.valueOf(n),"每单位共 " + n + " 人"))
                    .toArray(Choice[]::new);
            draft.ask("unitConflict","原文中的全场单位人数上限不一致，请核实后选择。",choices);
        } else if (!units.isEmpty()) {
            if (unitDisputed) review("全场单位名额存在例外或冲突，未自动设置");
            else plan.unitLimit = units.iterator().next();
        }
        if (units.size() > 1 || plan.unitLimit != null)
            unitRows.forEach(row -> coverage.account(row,row.n(),Unit.PERSON));
        if (delegations.isEmpty()) return;
        if (teamDisputed || delegations.size() > 1) {
            review("各代表队的全场人数上限存在例外或冲突，未自动应用");
            return;
        }
        int limit = delegations.iterator().next();
        if (plan.delegations.isEmpty())
            review("有按代表队计算的全场人数上限，请在预览中确认是否可分队，并设置队员人数");
        else if (plan.delegations.size() == 1 && plan.delegations.get(0) == null)
            plan.delegations.set(0,limit);
        else if (plan.delegations.stream().anyMatch(n -> !Objects.equals(n,limit)))
            review("各队名额与每支代表队的统一上限不一致，请核实人数");
        if (!plan.delegations.isEmpty() && plan.delegations.stream().allMatch(n -> Objects.equals(n,limit)))
            teamRows.forEach(row -> coverage.account(row,row.n(),Unit.PERSON));
    }

    private void exception(String quote) {
        if (!exceptions.add(clauseKey(quote))) return;
        if (!draft.manual.contains(quote)) draft.manual.add(quote);
        draft.ask("exception:" + ++unresolved, "“" + quote + "”含例外或无法直接执行的条件。请核对适用范围。",
                new Choice("manual", "已核对配置，例外由主办方处理"),
                new Choice("required", "必须自动执行，暂停创建"));
    }

    private void quotas(List<Quota> quotas, List<TeamQuota> teamQuotas) {
        record Scope(int project, String owner, String partition) {}
        var limits = new LinkedHashMap<Scope,List<Quota>>();
        var questionable = new HashSet<Scope>();
        for (var q : quotas) {
            var project = projects.get(q.code());
            if (project == null) {
                review("人数限制对应的项目未找到");
                continue;
            }
            String title = SHORT.get(q.code());
            if (supportsTeamQuota(project.code) && "每小项".equals(q.partition()) && "单位".equals(q.owner())
                    && q.quote() != null && !hasHeadcount(q.quote()) && q.n() != null) {
                var shared = matchingTeamCounts(teamQuotas,evidence.locate(q),q.n());
                if (!"硬性".equals(q.force())) disputedTeamCounts.addAll(shared);
                else if (independentlyIndexed(shared) && q.code().equals(shared.get(0).code())) continue;
            }
            if (!valid(q,title + "名额")) continue;
            if (!singleMeasurement(q.quote(),q.n(),Unit.PERSON)
                    || !coverage.matches(q,q.n(),Unit.PERSON)) {
                review(title + "的限额缺少独立的人数依据或与名额索引不一致");
                continue;
            }
            if (!evidence.contains(q,q.subject())) {
                review(title + "名额限定的项目未找到原文依据");
                continue;
            }
            var scope = new Scope(project.code,owner(q),q.partition());
            if (!"硬性".equals(q.force())) {
                questionable.add(scope);
                exception(q.quote());
                if (explicitlyQualified(q.force())) coverage.account(q,q.n(),Unit.PERSON);
                continue;
            }
            if (quotas.stream().anyMatch(other -> !"硬性".equals(other.force())
                    && q.code().equals(other.code()) && nestedSource(q,other))) questionable.add(scope);
            boolean knownOwner = "单位".equals(scope.owner()) || "代表队".equals(scope.owner());
            boolean knownPartition = "合计".equals(scope.partition()) || "每小项".equals(scope.partition());
            if (!knownOwner || !knownPartition) {
                if (individual(project.code) && (knownOwner || "未说明".equals(scope.owner()))
                        && (knownPartition || "未说明".equals(scope.partition()))) {
                    askScope(q,project);
                    coverage.account(q,q.n(),Unit.PERSON);
                } else review(title + "的“" + q.quote() + "”范围待确认，请在项目预览中设置");
                continue;
            }
            limits.computeIfAbsent(scope,k -> new ArrayList<>()).add(q);
        }
        limits.forEach((scope,claims) -> {
            Project p = projects.get(scope.project());
            String title = SHORT.get(p.code);
            int n = claims.get(0).n();
            if (claims.stream().anyMatch(q -> q.n() != n) || questionable.contains(scope)) {
                review(title + "的" + scope.owner() + scope.partition() + "名额有冲突或例外，未自动应用");
                return;
            }
            boolean unit = "单位".equals(scope.owner());
            if ("合计".equals(scope.partition())) {
                if (unit) p.perUnit = n;
                else p.perDelegation = n;
            } else if (unit && individual(p.code)) p.perLevel = n;
            else {
                review(title + "的“" + scope.owner() + "每小项限" + n + "人”无法按原范围自动执行");
                return;
            }
            String field = "每小项".equals(scope.partition()) ? "perLevel" : unit ? "perUnit" : "perDelegation";
            for (var q : claims) {
                coverage.account(q,n,Unit.PERSON);
                automation.track(q,p.code,null,field,n);
            }
        });
    }

    private void askScope(Quota q, Project p) {
        var source = evidence.locate(q);
        String basis = source.firstLine() + "|" + source.lastLine() + "|" + clauseKey(q.quote())
                + "|" + (q.refs() == null ? "" : new TreeSet<>(q.refs())) + "|" + owner(q) + "|" + q.partition();
        String key = DraftStore.digest(basis.getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0,16);
        String id = (p.code == SPEED ? "speed:" : "quota:" + p.code + ":") + key + ":" + q.n();
        draft.ask(id,SHORT.get(p.code) + "在" + source.location() + "写明“" + q.quote() + "”，" + q.n() + " 人按哪个范围计算？",
                new Choice("unit","每单位共 " + q.n() + " 人"),
                new Choice("team","每支代表队共 " + q.n() + " 人"),
                new Choice("level","每单位按组别、性别及小项各 " + q.n() + " 人"),
                new Choice("ignore","已核对原文，这句不设人数上限"));
    }

    private boolean coversTeamGroups(TeamQuota q, Project project, List<String> selected) {
        Set<String> named = new HashSet<>();
        Set<String> context = new HashSet<>();
        Set<String> target = new HashSet<>(selected);
        var rows = evidence.cited(q.refs());
        for (var group : project.groups) {
            if (selected.isEmpty()) target.add(group.name);
            String name = fold(group.name);
            if (fold(q.quote()).contains(name)) named.add(group.name);
            if (rows.stream().anyMatch(row -> fold(row.original()).contains(name))) context.add(group.name);
        }
        // A local group name takes priority over a heading with multiple groups.
        // Otherwise context is useful only if it identifies the entire requested set.
        if (!named.isEmpty()) return named.equals(target);
        return context.isEmpty() ? selected.isEmpty() : context.equals(target);
    }

    private void teams(List<TeamQuota> rules) {
        record Target(Project project, EventPlan.Group group, boolean male) {}
        var limits = new LinkedHashMap<Target,Set<Integer>>();
        var disputed = new HashSet<Target>();
        var targets = new LinkedHashMap<TeamQuota,Set<Target>>();
        for (var q : rules) {
            if (!valid(q,"团体队数")) continue;
            var p = projects.get(q.code());
            if (p == null || !supportsTeamQuota(p.code) || !singleMeasurement(q.quote(),q.n(),Unit.TEAM)
                    || !coverage.matches(q,q.n(),Unit.TEAM)) {
                review("请核实团体队数上限及适用项目“" + q.quote() + "”");
                continue;
            }
            var selected = bounded(q.groups(),50);
            if (selected.stream().anyMatch(name -> p.groups.stream().noneMatch(g -> g.name.equals(name)))) {
                review(SHORT.get(p.code) + "有队数限制的年龄组未找到，未扩大到其他组别");
                continue;
            }
            boolean male = "男".equals(q.gender()) || "男女各".equals(q.gender());
            boolean female = "女".equals(q.gender()) || "男女各".equals(q.gender());
            boolean ambiguous = disputedTeamCounts.contains(q) ||
                    matchingTeamCounts(rules,evidence.locate(q),q.n()).stream().anyMatch(other ->
                            !Objects.equals(other.code(),q.code()) || !Objects.equals(other.gender(),q.gender())
                                    || !Objects.equals(other.groups(),q.groups()));
            if ("硬性".equals(q.force()) && rules.stream().anyMatch(other -> !"硬性".equals(other.force())
                    && q.code().equals(other.code()) && nestedSource(q,other))) ambiguous = true;
            boolean grounded = coversTeamGroups(q,p,selected) && (!male || evidence.contains(q,"男"))
                    && (!female || evidence.contains(q,"女"));
            boolean supported = (male || female) && "硬性".equals(q.force()) && q.groups() != null
                    && !ambiguous && grounded;
            if (!male && !female)
                review(SHORT.get(p.code) + "的“" + q.quote() + "”未按男女分别限队，不能拆成男女各自的上限");
            else if (q.groups() == null) review(SHORT.get(p.code) + "的“" + q.quote() + "”未标明适用组别");
            else if (ambiguous || !grounded)
                review(SHORT.get(p.code) + "的“" + q.quote() + "”无法核实唯一的项目、性别和组别范围");
            else if (!supported) {
                exception(q.quote());
                if (explicitlyQualified(q.force())) coverage.account(q,q.n(),Unit.TEAM);
            }
            for (var group : p.groups) {
                if (!selected.isEmpty() && !selected.contains(group.name)) continue;
                for (boolean isMale : List.of(true,false)) {
                    var target = new Target(p,group,isMale);
                    if ((male || female) && !(isMale ? male : female)) continue;
                    if (!supported) {
                        disputed.add(target);
                        continue;
                    }
                    targets.computeIfAbsent(q,k -> new LinkedHashSet<>()).add(target);
                    if ((isMale ? group.male : group.female).isEmpty()) {
                        review(SHORT.get(p.code) + group.name + "的队数上限没有相应的性别组别");
                        continue;
                    }
                    limits.computeIfAbsent(target,k -> new LinkedHashSet<>()).add(q.n());
                }
            }
        }
        var applied = new HashSet<Target>();
        limits.forEach((target,values) -> {
            if (disputed.contains(target) || values.size() > 1) {
                review(SHORT.get(target.project().code) + target.group().name + (target.male() ? "男" : "女")
                        + "队上限有冲突或例外，未自动设置");
                return;
            }
            if (target.male()) target.group().maleTeams = values.iterator().next();
            else target.group().femaleTeams = values.iterator().next();
            applied.add(target);
        });
        targets.forEach((q,requested) -> {
            if (!applied.containsAll(requested)) return;
            coverage.account(q,q.n(),Unit.TEAM);
            for (var target : requested)
                automation.track(q,q.code(),target.group().name,target.male() ? "maleTeams" : "femaleTeams",q.n());
        });
    }

    private void points(Scoring rule) {
        if (!valid(rule, "积分")) return;
        var values = rule.values();
        if (values == null || values.isEmpty() || values.size() > 8 || values.stream().anyMatch(n -> n == null
                || n.scale() > 2 || n.signum() < 0 || n.compareTo(BigDecimal.valueOf(99999)) > 0)
                || !orderedNumbers(rule.quote(),values)) {
            review("积分名次或分值与原文不一致，请核对后填写");
            return;
        }
        for (var p : targets(rule.codes())) {
            if (!p.points.isEmpty() && !p.points.equals(values)) review(SHORT.get(p.code) + "的积分存在多个版本");
            else p.points = new ArrayList<>(values);
        }
    }

    private void declared(Declared rule) {
        var p = projects.get(rule.code());
        if (p == null || rule.quote() == null || rule.quote().length() > 180) return;
        boolean items = measured(rule.quote(), rule.items(), Unit.ITEM);
        boolean groups = measured(rule.quote(), rule.groups(), Unit.GROUP);
        if ((!items && !groups) || !valid(rule,"原文声明数量")) return;
        if (items) compareDeclaration(draft.expected,p.code,rule.items(),"级别数");
        if (groups) compareDeclaration(draft.expectedGroups,p.code,rule.groups(),"组别数");
    }

    private void compareDeclaration(Map<Integer,Integer> expected, int code, int value, String label) {
        Integer previous = expected.putIfAbsent(code,value);
        if (previous != null && previous != value)
            review(SHORT.get(code) + label + "同时声明为 " + previous + " 和 " + value);
    }

    private List<Project> targets(List<Integer> codes) {
        var ids = new LinkedHashSet<>(bounded(codes, NAMES.size()));
        if (ids.isEmpty() || !projects.keySet().containsAll(ids)) {
            review("有报名规则的适用项目未明确");
            return List.of();
        }
        return ids.stream().map(projects::get).toList();
    }

    private boolean valid(Claim rule, String label) {
        var ref = evidence.locate(rule);
        if (ref != null) {
            evidence.cite(draft,label,rule,ref);
            return true;
        }
        review(label + "的引文未匹配或位置不唯一，未自动应用");
        return false;
    }

    private void review(String reason) {
        if (!exceptions.add(clauseKey(reason))) return;
        if (!draft.manual.contains(reason)) draft.manual.add(reason);
        draft.ask("exception:" + ++unresolved,reason + "。请对照原文核实最终配置和未覆盖的要求。",
                new Choice("manual","已核对配置，剩余要求由主办方人工处理"),
                new Choice("required","必须自动执行，暂停创建"));
    }
}
