package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.entity.EventEntryPolicy;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventAthleteUnitClaimMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.MiniappAiEligibilityMapper;
import com.example.signupbackend.mapper.SignupEntryLimitMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.sportsmeet.MeetService;
import com.example.signupbackend.utils.ContestGroupBirthdateRange;
import com.example.signupbackend.utils.DelegationNames;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class MiniappAiEligibilityBusinessService {
    private static final Set<String> SIGNUP_TYPES = Set.of("individual", "mixed", "team");
    private static final int ENTRY_LIMIT = 100;
    private static final int SUBJECT_LIMIT = 30;

    private final MiniappAiEligibilityMapper data;
    private final SignupEntryLimitMapper limits;
    private final UnitMapper units;
    private final ContestMapper contests;
    private final ContestGroupMapper groups;
    private final ContestGroupItemMapper items;
    private final EventUnitParticipationMapper participations;
    private final EventAthleteUnitClaimMapper claims;
    private final SignupIntentionMapper intentions;
    private final SignupBirthdateOverride birthdates;
    private final ProjectCatalogService catalog;
    private final EventDelegationRuleService delegations;
    private final MiniappAiMeetEligibility meetEligibility;
    private final boolean intentionEnabled;
    private final boolean approvedIntentionRequired;

    public MiniappAiEligibilityBusinessService(MiniappAiEligibilityMapper data, SignupEntryLimitMapper limits,
                                             UnitMapper units, ContestMapper contests, ContestGroupMapper groups,
                                             ContestGroupItemMapper items, EventUnitParticipationMapper participations,
                                             EventAthleteUnitClaimMapper claims, SignupIntentionMapper intentions,
                                             SignupBirthdateOverride birthdates, ProjectCatalogService catalog,
                                             EventDelegationRuleService delegations, MiniappAiMeetEligibility meetEligibility,
                                             @Value("${app.signup.intention-enabled:false}") boolean intentionEnabled,
                                             @Value("${app.signup.require-approved-intention:false}") boolean approvedIntentionRequired) {
        this.data = data;
        this.limits = limits;
        this.units = units;
        this.contests = contests;
        this.groups = groups;
        this.items = items;
        this.participations = participations;
        this.claims = claims;
        this.intentions = intentions;
        this.birthdates = birthdates;
        this.catalog = catalog;
        this.delegations = delegations;
        this.meetEligibility = meetEligibility;
        this.intentionEnabled = intentionEnabled;
        this.approvedIntentionRequired = approvedIntentionRequired;
    }

    public enum Status { VERIFIED, INELIGIBLE, NEEDS_INPUT, UNAVAILABLE, FORBIDDEN }
    public enum NextInput { MEMBERS, DELEGATION }

    public record Subject(Long athleteId, String athleteName, boolean self, String meetStudentId) {
        public Subject(Long athleteId, String athleteName, boolean self) {
            this(athleteId, athleteName, self, null);
        }
    }

    /** Project and group ids come from the current event configuration. */
    public record Request(List<Subject> subjects, Long projectId, Long groupId, String itemName,
                          String signupType, String gender, String meetProjectId, Integer delegationNo) {
        public Request(List<Subject> subjects, Long projectId, Long groupId, String itemName,
                       String signupType, String gender, String meetProjectId) {
            this(subjects, projectId, groupId, itemName, signupType, gender, meetProjectId, null);
        }
    }

    public record Profile(Long athleteId, String name, LocalDate birthdate, String gender, String subjectKey) {
    }
    public record Entry(Long athleteId, String projectName, String groupName, String itemName,
                        String signupType, String status) {
    }
    public record Quota(String label, int maximum, int used, int remaining) {
        static Quota of(String label, int maximum, int used) {
            return new Quota(label, maximum, used, Math.max(0, maximum - used));
        }
    }
    public record Assessment(Status status, String reason, List<Profile> profiles, List<Entry> entries,
                             List<Quota> quotas, NextInput nextInput) {
        public Assessment(Status status, String reason, List<Profile> profiles, List<Entry> entries, List<Quota> quotas) {
            this(status, reason, profiles, entries, quotas, null);
        }

        public boolean needsDelegation() {
            return nextInput == NextInput.DELEGATION;
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Assessment assess(Event event, User user, Request request) {
        if (event == null || event.getId() == null || !"approved".equals(event.getAuditStatus())) {
            return empty(Status.UNAVAILABLE, "当前赛事暂不可核验报名资格。");
        }
        if (!ResourceAccessPolicy.isEnabled(user) || user.getId() == null || !"user".equals(user.getRole())) {
            return empty(Status.FORBIDDEN, "请登录运动员或单位管理员账号后核验资料和报名。");
        }
        if (request == null || request.subjects() == null || request.subjects().isEmpty()) {
            return empty(Status.NEEDS_INPUT, "请说明要核验哪位运动员。团队项目请提供全部成员。");
        }
        if (request.subjects().size() > SUBJECT_LIMIT || request.subjects().stream().anyMatch(Objects::isNull)) {
            return empty(Status.NEEDS_INPUT, "请在报名页核对完整的参赛成员名单。");
        }
        boolean unitAdmin = ResourceAccessPolicy.isUnitAdmin(user) && units.findById(user.getUnitId()) != null;
        if (MeetService.MODE.equals(event.getRegistrationMode())) {
            return unitAdmin ? meetEligibility.assess(event, user, request)
                    : empty(Status.FORBIDDEN, "运动会的名单和名额需由本学院管理员核验。");
        }
        return standard(event, user, request, unitAdmin);
    }

    private Assessment standard(Event event, User user, Request request, boolean unitAdmin) {
        Subjects subjects = unitAdmin ? unitSubjects(request.subjects(), user.getUnitId()) : selfSubject(request.subjects(), user);
        if (subjects.status() != null) return empty(subjects.status(), subjects.reason());
        List<Athlete> athletes = subjects.athletes();
        Long unitId = athletes.get(0).getUnitId();
        List<Long> athleteIds = athletes.stream().map(Athlete::getId).toList();
        List<Profile> profiles = athletes.stream().map(athlete -> new Profile(athlete.getId(), athlete.getName(),
                birthdates.resolve(event.getId(), athlete), athlete.getGender(), null)).toList();
        List<MiniappAiEligibilityMapper.PersonEntry> rows = data.findEffectiveEntries(event.getId(), unitId, athleteIds);
        List<Entry> entries = rows.stream().limit(ENTRY_LIMIT).map(row -> new Entry(row.athleteId(), row.projectName(),
                row.groupName(), row.itemName(), row.signupType(), row.status())).toList();
        var context = new Facts(profiles, entries);
        if (rows.size() > ENTRY_LIMIT) {
            return context.reply(Status.UNAVAILABLE, "已报项目较多，当前无法列出完整项目，请打开报名详情核对。");
        }

        Long groupId = request.groupId();
        if (groupId == null) return context.reply(Status.NEEDS_INPUT, "请补充要核验的项目和组别。");
        ContestGroup group = groups.findById(groupId);
        if (group == null || !event.getId().equals(group.getEventId()) || group.getContestId() == null
                || request.projectId() != null && !group.getContestId().equals(request.projectId())) {
            return context.reply(Status.NEEDS_INPUT, "请从当前赛事中确认匹配的项目和组别。");
        }
        Contest contest = contests.findById(group.getContestId());
        if (contest == null || !event.getId().equals(contest.getEventId())) {
            return context.reply(Status.UNAVAILABLE, "当前组别的项目配置无法核对，请联系主办方。");
        }
        String type = request.signupType();
        if (type == null || !SIGNUP_TYPES.contains(type)) {
            return context.reply(Status.NEEDS_INPUT, "请确认是个人、团体还是混双报名。");
        }
        String itemName = trimmed(request.itemName());
        if (itemName == null) return context.reply(Status.NEEDS_INPUT, "请补充拟报名的具体级别。");
        if ("team".equals(type) && athletes.size() < 2 || "mixed".equals(type) && athletes.size() != 2) {
            return context.ask("请补全团体或混双的成员名单。", NextInput.MEMBERS, List.of());
        }
        String memberProblem = memberProblem(request.gender(), type, athletes);
        if (memberProblem != null) return context.reply(Status.NEEDS_INPUT, memberProblem);
        if (contest.getProjectCode() != null && !catalog.supportsSignupType(contest.getProjectCode(), type)) {
            return context.reply(Status.INELIGIBLE, "当前项目配置不支持这个报名类型。");
        }
        if (!ContestGroupBirthdateRange.isUnrestricted(group.getYears())) {
            if (ContestGroupBirthdateRange.parse(group.getYears()) == null) {
                return context.reply(Status.UNAVAILABLE, "当前组别的报名年龄配置不完整，请联系主办方核对。");
            }
            if (profiles.stream().anyMatch(profile -> profile.birthdate() == null)) {
                return context.reply(Status.NEEDS_INPUT, "请补全运动员档案中的出生日期后核验。");
            }
        }
        List<ContestGroupItem> configured = items.findByContestGroupIds(List.of(groupId));
        if (configured.stream().anyMatch(item -> !groupId.equals(item.getContestGroupId()) || !event.getId().equals(item.getEventId())
                || !group.getContestId().equals(item.getContestId()))) {
            return context.reply(Status.UNAVAILABLE, "当前组别的级别配置无法确认，请联系主办方核对。");
        }
        List<ContestGroupItem> matched;
        try {
            SignupItemRules.validateAge(contest, group, athletes, type, birthdates);
            matched = SignupItemRules.validateItem(type, athletes, group, contest, itemName, configured);
        } catch (IllegalArgumentException rejected) {
            return context.reply(Status.INELIGIBLE, rejected.getMessage());
        }
        if (data.alreadyRegistered(event.getId(), unitId, contest.getId(), type, athleteIds, athleteIds.size(), itemName)) {
            return context.reply(Status.INELIGIBLE, "已有待审核或已通过的记录，不能重复报名，请核对运动员和组队名单。");
        }
        if (!unitAdmin) return context.reply(Status.NEEDS_INPUT, "已核对本人档案和报名项目。单位剩余名额需由单位管理员核验。");
        var participation = participations.findByEventAndUnit(event.getId(), unitId);
        if (participation == null || !"confirmed".equals(participation.getStatus())) {
            return context.reply(Status.INELIGIBLE, "本单位尚未确认参赛，请先在赛事报名区确认。");
        }
        String blocked = registrationWindow(event, false);
        if (blocked != null) return context.reply(Status.INELIGIBLE, blocked);
        if (intentionEnabled && approvedIntentionRequired
                && intentions.countApprovedByEventUnitAthletes(event.getId(), unitId, athleteIds) != athleteIds.size()) {
            return context.reply(Status.INELIGIBLE, "名单中有运动员的报名意向尚未通过。");
        }
        for (Athlete athlete : athletes) {
            String identity = trimmed(athlete.getIdCard());
            if (identity != null && claims.findOtherEffectiveUnit(event.getId(), unitId, identity, intentionEnabled) != null) {
                return context.reply(Status.INELIGIBLE, "名单中有运动员已代表其他单位参加本赛事，请核对参赛名单。");
            }
        }
        if (contest.getExclusiveGroup() != null && data.hasExclusiveConflict(event.getId(), unitId,
                contest.getId(), contest.getExclusiveGroup(), athleteIds)) {
            return context.reply(Status.INELIGIBLE, "名单中有运动员已报互斥项目，不能兼报本项目。");
        }
        return checkQuotas(event.getId(), contest, group, type, itemName, matched, athletes, unitId, request.delegationNo(), context);
    }

    private Assessment checkQuotas(Long eventId, Contest contest, ContestGroup group, String type, String itemName,
                                   List<ContestGroupItem> items, List<Athlete> athletes, Long unitId,
                                   Integer delegationNo, Facts context) {
        List<Quota> quotas = new ArrayList<>();
        if ("individual".equals(type)) {
            for (ContestGroupItem item : items) {
                if (item.getMaxAthletesPerUnit() == null) continue;
                if (item.getMaxAthletesPerUnit() < 1 || item.getId() == null || !itemName.equals(item.getItemName())
                        || !Set.of("all", "male", "female").contains(Objects.toString(item.getGenderScope(), ""))) {
                    return context.reply(Status.UNAVAILABLE, "当前级别的单位名额配置无法精确核对，请联系主办方。");
                }
                String quotaLabel = switch (item.getGenderScope()) {
                    case "male" -> "单位男子级别名额";
                    case "female" -> "单位女子级别名额";
                    default -> "单位级别名额";
                };
                quotas.add(Quota.of(quotaLabel, item.getMaxAthletesPerUnit(), limits.countIndividualUsed(eventId, unitId, item.getId())));
            }
        }
        if ("team".equals(type)) {
            boolean maleTeam = athletes.stream().allMatch(athlete -> "男".equals(athlete.getGender()));
            boolean femaleTeam = athletes.stream().allMatch(athlete -> "女".equals(athlete.getGender()));
            Integer maximum = maleTeam ? group.getMaxMaleTeamsPerUnit() : femaleTeam ? group.getMaxFemaleTeamsPerUnit() : null;
            if (maximum != null) {
                if (maximum < 1) return context.reply(Status.UNAVAILABLE, "当前组别的团体名额配置无法核对，请联系主办方。");
                String gender = maleTeam ? "男子" : "女子";
                quotas.add(Quota.of("单位" + gender + "团体名额", maximum, limits.countTeamUsed(eventId, unitId, group.getId(), gender)));
            }
        }
        if (quotas.stream().anyMatch(quota -> quota.remaining() == 0)) {
            return context.reply(Status.INELIGIBLE, "当前单位的相应级别或团体名额已满。", quotas);
        }
        // Roster quotas count distinct athletes. A full roster can still take an additional
        // allowed entry from someone who already occupies a place in that same scope.
        List<Long> athleteIds = athletes.stream().map(Athlete::getId).toList();
        if (contest.getMaxAthletesPerUnit() != null) {
            int limit = contest.getMaxAthletesPerUnit();
            var proposed = new HashSet<>(data.projectAthleteIds(eventId, unitId, contest.getId()));
            quotas.add(Quota.of("该项目每单位运动员名额", limit, proposed.size()));
            proposed.addAll(athleteIds);
            if (proposed.size() > limit) {
                return context.reply(Status.INELIGIBLE, "该项目每单位最多可报 " + limit + " 人，兼项只计一次。", quotas);
            }
        }
        var config = delegations.findByEventId(eventId);
        var rules = config.getRules();
        var policy = Objects.requireNonNullElse(config.getPolicy(), EventEntryPolicy.DEFAULT);
        if (!rules.isEmpty() && delegationNo == null) {
            return context.ask("当前赛事支持多队报名，请说明准备报在哪一队。", NextInput.DELEGATION, quotas);
        }
        int team = delegationNo == null ? 1 : delegationNo;
        if (rules.isEmpty() ? team != 1 : !delegations.isDelegationAllowed(rules, team)) {
            return context.reply(Status.INELIGIBLE, "当前配置不允许使用该队伍。", quotas);
        }
        if (contest.getMaxAthletesPerDelegation() != null) {
            var proposed = new HashSet<>(data.delegationProjectAthleteIds(eventId, unitId, contest.getId(), team));
            int limit = contest.getMaxAthletesPerDelegation();
            quotas.add(Quota.of("该项目每支代表队名额", limit, proposed.size()));
            proposed.addAll(athleteIds);
            if (proposed.size() > limit) {
                return context.reply(Status.INELIGIBLE, "该项目每支代表队最多可报 " + limit + " 人，兼项只计一次。", quotas);
            }
        }
        if (rules.isEmpty() && policy.equals(EventEntryPolicy.DEFAULT)) return context.verified(quotas);
        var usage = data.delegationUsage(eventId, unitId, athleteIds);
        if (usage.stream().anyMatch(row -> row.delegationNo() != team && row.subjectCount() > 0)) {
            return context.reply(Status.INELIGIBLE, "有人已报名到其他队，同一运动员不能同时分在多个队伍。", quotas);
        }
        if (usage.stream().filter(row -> row.delegationNo() < team).count() != (long) team - 1) {
            return context.reply(Status.INELIGIBLE, "队伍须从一队连续使用，请核对前序队伍的报名。", quotas);
        }
        var counts = new HashMap<Integer, Integer>();
        usage.forEach(row -> counts.put(row.delegationNo(), row.athleteCount()));
        if (policy.maxAthletesPerUnit() != null) {
            quotas.add(Quota.of("全场每单位运动员名额", policy.maxAthletesPerUnit(),
                    counts.values().stream().mapToInt(Integer::intValue).sum()));
        }
        int additional = athletes.size() - usage.stream().filter(row -> row.delegationNo() == team)
                .mapToInt(MiniappAiEligibilityMapper.DelegationUsage::subjectCount).sum();
        Integer maximum = rules.isEmpty() ? null : delegations.resolveMaxAthletes(rules, team);
        if (maximum != null) {
            Quota quota = Quota.of(DelegationNames.shortName(team) + "运动员名额", maximum, counts.getOrDefault(team, 0));
            quotas.add(quota);
            if (additional > quota.remaining()) {
                return context.reply(Status.INELIGIBLE, "该队伍剩余的运动员名额不足。", quotas);
            }
        }
        counts.merge(team, additional, Integer::sum);
        try {
            policy.validateRoster(rules.stream().map(EventDelegationRule::getMaxAthletes).toList(), counts);
        } catch (IllegalArgumentException rejected) {
            return context.reply(Status.INELIGIBLE, rejected.getMessage(), quotas);
        }
        return context.verified(quotas);
    }

    private Subjects unitSubjects(List<Subject> selections, Long unitId) {
        List<Athlete> athletes = new ArrayList<>();
        for (Subject selection : selections) {
            String name = trimmed(selection.athleteName());
            Long id = selection.athleteId();
            if (selection.self() || id == null && name == null) {
                return Subjects.missing("请提供本单位运动员的完整姓名，或在报名页选中对应档案。");
            }
            List<Athlete> selected = data.findUnitAthletes(unitId, id, name).stream()
                    .filter(athlete -> unitId.equals(athlete.getUnitId()) && "active".equals(athlete.getStatus())
                            && athlete.getId() != null && (id == null || id.equals(athlete.getId()))
                            && (name == null || name.equals(athlete.getName()))).toList();
            if (selected.size() != 1) {
                return Subjects.missing(selected.isEmpty() ? "在本单位可用档案中未找到对应运动员，请核对完整姓名。"
                        : "本单位有同名运动员，请在报名页明确选中对应档案。");
            }
            Athlete resolved = selected.get(0);
            if (athletes.stream().anyMatch(athlete -> resolved.getId().equals(athlete.getId()))) {
                return Subjects.missing("检测到重复成员，请确认完整且不重复的组队名单。");
            }
            athletes.add(resolved);
        }
        return new Subjects(List.copyOf(athletes), null, null);
    }

    private Subjects selfSubject(List<Subject> selections, User user) {
        if (!"athlete".equals(user.getUserType()) || selections.size() != 1 || !selections.get(0).self()) {
            return new Subjects(List.of(), Status.FORBIDDEN, "运动员账号只能核验本人档案和已报项目。");
        }
        Subject selection = selections.get(0);
        List<Athlete> candidates = data.findOwnBoundAthletes(user.getId(), user.getUnitId());
        if (candidates.size() != 1) {
            return Subjects.missing("无法确认本人在当前单位的报名档案，请在个人资料中核对单位关联。");
        }
        Athlete athlete = candidates.get(0);
        if (athlete.getId() == null || athlete.getUnitId() == null || !"active".equals(athlete.getStatus())
                || user.getUnitId() != null && !user.getUnitId().equals(athlete.getUnitId())
                || selection.athleteId() != null && !selection.athleteId().equals(athlete.getId())
                || trimmed(selection.athleteName()) != null && !selection.athleteName().strip().equals(athlete.getName())) {
            return Subjects.missing("本人档案暂无法核验，请重新确认单位关联。");
        }
        return new Subjects(candidates, null, null);
    }

    static String registrationWindow(Event event, boolean meet) {
        LocalDateTime now = LocalDateTime.now(MeetService.ZONE);
        if (event.getSignupStart() != null && now.isBefore(event.getSignupStart())) return "当前赛事报名尚未开始。";
        if (event.getSignupEnd() != null && (meet ? !now.isBefore(event.getSignupEnd()) : now.isAfter(event.getSignupEnd()))) {
            return "当前赛事报名已截止。";
        }
        return null;
    }

    private static String memberProblem(String requestedGender, String type, List<Athlete> athletes) {
        if ("individual".equals(type) && athletes.size() != 1) return "个人报名请确认一位运动员。";
        if (athletes.stream().anyMatch(athlete -> !"男".equals(athlete.getGender()) && !"女".equals(athlete.getGender()))) {
            return "请先补全运动员档案中的性别，以核对当前级别。";
        }
        String gender = gender(requestedGender);
        if (requestedGender != null && gender == null) return "请确认所选级别的性别要求。";
        if ("混合".equals(gender) && athletes.stream().map(Athlete::getGender).distinct().count() < 2
                || gender != null && !"混合".equals(gender) && athletes.stream().anyMatch(athlete -> !gender.equals(athlete.getGender()))) {
            return "所给性别范围与运动员档案不一致，请确认成员及级别。";
        }
        if ("mixed".equals(type) && athletes.stream().map(Athlete::getGender).distinct().count() < 2) {
            return "混双报名须包含一名男子和一名女子，请确认成员。";
        }
        return null;
    }

    static String gender(String value) {
        return switch (Objects.toString(value, "").strip()) {
            case "男子", "男", "male", "men" -> "男";
            case "女子", "女", "female", "women" -> "女";
            case "混合", "男女混合", "mixed" -> "混合";
            default -> null;
        };
    }

    static String trimmed(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    static Assessment empty(Status status, String message) {
        return new Assessment(status, message, List.of(), List.of(), List.of());
    }

    record Facts(List<Profile> profiles, List<Entry> entries) {
        Assessment reply(Status status, String reason) {
            return reply(status, reason, List.of());
        }
        Assessment reply(Status status, String reason, List<Quota> quotas) {
            return new Assessment(status, reason, profiles, entries, List.copyOf(quotas));
        }
        Assessment ask(String reason, NextInput nextInput, List<Quota> quotas) {
            return new Assessment(Status.NEEDS_INPUT, reason, profiles, entries, List.copyOf(quotas), nextInput);
        }
        Assessment verified(List<Quota> quotas) {
            return reply(Status.VERIFIED, "已核对当前报名配置、档案、已报项目和适用名额。", quotas);
        }
    }

    private record Subjects(List<Athlete> athletes, Status status, String reason) {
        static Subjects missing(String message) {
            return new Subjects(List.of(), Status.NEEDS_INPUT, message);
        }
    }
}
