package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiRoster;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.MiniappAiRosterMapper;
import com.example.signupbackend.mapper.MiniappAiRosterMapper.AthleteProject;
import com.example.signupbackend.mapper.MiniappAiRosterMapper.Scope;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class MiniappAiRosterService {
    private static final int ENTRY_LIMIT = 20;
    private static final int LABEL_MAX_LENGTH = 48;
    private static final int PERSON_MAX_LENGTH = 32;
    private static final Map<String, String> SUBMITTED_STATUS = Map.of(
            "pending", "已提交，待审核",
            "approved", "已通过审核",
            "rejected", "已驳回"
    );

    private final EventService eventService;
    private final SignupMapper signupMapper;
    private final SignupService signupService;
    private final UnitMapper unitMapper;
    private final ContestMapper contestMapper;
    private final ContestGroupMapper groupMapper;
    private final MiniappAiRosterMapper rosterMapper;
    private final AthleteMapper athleteMapper;

    public MiniappAiRosterService(EventService eventService, SignupMapper signupMapper, SignupService signupService,
                                   UnitMapper unitMapper, ContestMapper contestMapper, ContestGroupMapper groupMapper,
                                   MiniappAiRosterMapper rosterMapper, AthleteMapper athleteMapper) {
        this.eventService = eventService;
        this.signupMapper = signupMapper;
        this.signupService = signupService;
        this.unitMapper = unitMapper;
        this.contestMapper = contestMapper;
        this.groupMapper = groupMapper;
        this.rosterMapper = rosterMapper;
        this.athleteMapper = athleteMapper;
    }

    @Transactional(readOnly = true)
    public Result readUnitDirectoryCount(User user) {
        if (!ResourceAccessPolicy.isUnitAdmin(user) || unitMapper.findById(user.getUnitId()) == null) {
            return result("请用单位管理员账号查看本单位名册人数。");
        }
        int count = athleteMapper.countByConditions(user.getUnitId(), null, null);
        return result("本单位名册里有 %d 名运动员。".formatted(count), new Action("ROSTER", null, null));
    }

    @Transactional(readOnly = true)
    public Result read(Long eventId, Long signupId, User user) {
        return read(eventId, signupId, user, Filter.NONE, QueryMode.ROSTER, null);
    }

    @Transactional(readOnly = true)
    public Result read(Long eventId, Long signupId, User user, Filter filter, QueryMode mode, String personName) {
        if (!ResourceAccessPolicy.isUnitAdmin(user) || unitMapper.findById(user.getUnitId()) == null) {
            return result("报名名单仅对本单位管理员可见。请用单位管理员账号查看。");
        }
        Filter requestedFilter = Objects.requireNonNullElse(filter, Filter.NONE);
        QueryMode requestedMode = Objects.requireNonNullElse(mode, QueryMode.ROSTER);
        String person = boundedText(personName, PERSON_MAX_LENGTH);
        if (personName != null && (person == null || normalize(person).length() < 2)) {
            return result("请提供完整姓名，便于在本单位的报名名单中查询。");
        }

        Signup signup = null;
        if (signupId != null) {
            signup = signupMapper.findById(signupId);
            if (signup == null || !Objects.equals(signup.getUnitId(), user.getUnitId())
                    || signup.getEventId() == null || (eventId != null && !Objects.equals(signup.getEventId(), eventId))) {
                return unavailableRecord();
            }
            eventId = signup.getEventId();
        }
        if (eventId == null) {
            return result("请选择要查询的赛事。", new Action("CHOOSE_EVENT", null, null));
        }

        Event event = eventService.findById(eventId);
        if (event == null || !"approved".equals(event.getAuditStatus())) {
            return result("这场赛事暂不可查看。", new Action("CHOOSE_EVENT", null, null));
        }
        if ("SPORTS_MEET".equals(event.getRegistrationMode())) {
            return result("请在运动会报名记录中查看本单位的参赛名单。", new Action("RECORDS", null, null));
        }

        Action eventAction = new Action("EVENT_SIGNUP", eventId, null);
        if (signup == null) {
            signup = signupMapper.findByEventIdAndUnitId(eventId, user.getUnitId());
            if (signup == null) {
                boolean hasDraft = signupService.getDraftSummaries(eventId, user).stream()
                        .anyMatch(summary -> "standard".equals(summary.kind()));
                return result(hasDraft ? "本单位有已保存的报名草稿，尚未提交。可在赛事详情打开草稿。"
                        : "暂未查到本单位已提交的报名名单。", eventAction);
            }
        }
        if (!Objects.equals(signup.getUnitId(), user.getUnitId()) || !Objects.equals(signup.getEventId(), eventId)) {
            return unavailableRecord();
        }

        if ("draft".equals(signup.getStatus())) {
            return result("本单位这份报名仍是草稿，尚未提交。可在赛事详情打开草稿。", eventAction);
        }
        Action record = new Action("RECORD", eventId, signup.getId());
        if ("withdrawn".equals(signup.getStatus())) {
            return result("这份报名已撤回，可打开报名记录查看原名单。", record);
        }
        if (signup.getStatus() == null || !SUBMITTED_STATUS.containsKey(signup.getStatus())) {
            return result("暂时无法确认这份报名的状态，可打开报名记录核对。", record);
        }

        Selection selection = selectFilters(requestedFilter, eventId);
        if (selection == null) {
            return result("没能确定你要查的组别或项目，请提供完整名称。", record);
        }
        Filter applied = selection.appliedFilter();
        String status = signup.getStatus();
        String type = applied.signupType() == null ? null : applied.signupType().code;
        Scope scope = new Scope(eventId, signup.getId(), user.getUnitId(), status, type, selection.contestIds(), selection.groupIds());
        MiniappAiRoster roster;
        if (requestedMode == QueryMode.PENDING_COUNT && !"pending".equals(status)) {
            roster = new MiniappAiRoster(SUBMITTED_STATUS.get(status), 0, List.of(), false);
        } else if (requestedMode != QueryMode.ROSTER && person == null) {
            roster = new MiniappAiRoster(SUBMITTED_STATUS.get(status), rosterMapper.countAthletes(scope), List.of(), false);
        } else {
            roster = toRoster(rosterMapper.findAthleteProjects(scope), status, person, requestedMode == QueryMode.ROSTER);
        }
        String answer = answer(status, roster, requestedMode, filterDescription(applied, person != null));
        return new Result(answer, List.of(record), requestedMode == QueryMode.ROSTER ? roster : null,
                true, applied);
    }

    private String answer(String status, MiniappAiRoster roster, QueryMode mode, String filter) {
        String state = "这份报名" + roster.status() + "。";
        if (mode == QueryMode.PENDING_COUNT) {
            String prefix = filter == null ? "本单位有" : "按%s筛选，有".formatted(filter);
            return state + "%s %d 名参赛运动员待审核。审核以整份报名为单位。".formatted(prefix, roster.count());
        }
        if (roster.count() == 0) {
            if (mode == QueryMode.COUNT) {
                return state + (filter == null ? "报名记录里共有 0 名参赛运动员。" : "按%s筛选，共有 0 名参赛运动员。".formatted(filter));
            }
            return state + (filter == null ? "报名记录里没有参赛运动员。" : "按%s筛选，没有找到匹配的参赛运动员。".formatted(filter));
        }
        String listLabel = "rejected".equals(status) ? "原提交名单" : "报名名单";
        String prefix = filter == null ? "" : "按%s筛选，".formatted(filter);
        return state + "%s%s共 %d 名参赛运动员。".formatted(prefix, listLabel, roster.count());
    }

    private Selection selectFilters(Filter filter, Long eventId) {
        String projectName = null;
        List<Long> contestIds = List.of();
        if (filter.projectName() != null) {
            List<Contest> contests = contestMapper.findByEventId(eventId).stream()
                    .filter(contest -> eventId.equals(contest.getEventId())).toList();
            projectName = resolveLabel(filter.projectName(), contests.stream().map(Contest::getName).toList());
            if (projectName == null) return null;
            String key = normalize(projectName);
            contestIds = contests.stream().filter(contest -> key.equals(normalize(contest.getName())))
                    .map(Contest::getId).distinct().toList();
        }
        SignupType signupType = filter.signupType();
        String groupName = null;
        List<Long> groupIds = List.of();
        if (filter.groupName() != null) {
            List<Long> selectedContests = contestIds;
            List<ContestGroup> groups = groupMapper.findByEventId(eventId).stream()
                    .filter(group -> eventId.equals(group.getEventId()))
                    .filter(group -> selectedContests.isEmpty() || selectedContests.contains(group.getContestId())).toList();
            groupName = resolveLabel(filter.groupName(), groups.stream().map(ContestGroup::getName).toList());
            SignupType groupType = SignupType.fromGroupName(filter.groupName());
            if (groupType != null && !normalize(filter.groupName()).equals(normalize(groupName))) {
                if (signupType != null && signupType != groupType) return null;
                signupType = groupType;
                groupName = null;
            } else {
                if (groupName == null) return null;
                String key = normalize(groupName);
                groupIds = groups.stream().filter(group -> key.equals(normalize(group.getName())))
                        .map(ContestGroup::getId).distinct().toList();
            }
        }
        return new Selection(contestIds, groupIds, new Filter(signupType, groupName, projectName));
    }

    private String resolveLabel(String requested, List<String> labels) {
        String key = normalize(requested);
        Map<String, String> matchingLabels = new LinkedHashMap<>();
        for (String label : labels) {
            String normalized = normalize(label);
            if (normalized.equals(key)) return boundedText(label, LABEL_MAX_LENGTH);
            if (normalized.contains(key)) matchingLabels.putIfAbsent(normalized, label);
        }
        return matchingLabels.size() == 1 ? boundedText(matchingLabels.values().iterator().next(), LABEL_MAX_LENGTH) : null;
    }

    private String filterDescription(Filter filter, boolean person) {
        List<String> labels = new ArrayList<>();
        if (filter.projectName() != null) labels.add("「" + filter.projectName() + "」项目");
        if (filter.groupName() != null) labels.add("「" + filter.groupName() + "」");
        if (filter.signupType() != null) labels.add(filter.signupType().label);
        if (person) labels.add("指定姓名");
        return labels.isEmpty() ? null : String.join("、", labels);
    }

    private MiniappAiRoster toRoster(List<AthleteProject> rows, String status, String person, boolean showNames) {
        Map<Long, AthleteProjects> athletes = new LinkedHashMap<>();
        for (AthleteProject row : rows) {
            addAthlete(athletes, row.athleteId(), row.athleteName(), row.projectName());
        }
        List<AthleteProjects> found = filterPeople(athletes.values().stream().toList(), person);
        List<MiniappAiRoster.Entry> entries = showNames ? found.stream()
                .limit(ENTRY_LIMIT)
                .map(athlete -> new MiniappAiRoster.Entry(athlete.name == null ? "姓名未记录" : athlete.name,
                        List.copyOf(athlete.projects)))
                .toList() : List.of();
        return new MiniappAiRoster(SUBMITTED_STATUS.get(status), found.size(), entries, showNames && found.size() > ENTRY_LIMIT);
    }

    private List<AthleteProjects> filterPeople(List<AthleteProjects> people, String person) {
        if (person == null) return people;
        String key = normalize(person);
        return people.stream().filter(athlete -> normalize(athlete.name).equals(key)).toList();
    }

    private void addAthlete(Map<Long, AthleteProjects> athletes, Long athleteId, String name, String project) {
        if (athleteId == null || athleteId <= 0) return;
        AthleteProjects athlete = athletes.computeIfAbsent(athleteId, ignored -> new AthleteProjects());
        if (athlete.name == null && name != null && !name.isBlank()) athlete.name = name.strip();
        if (project != null && !project.isBlank()) athlete.projects.add(project.strip());
    }

    private Result unavailableRecord() {
        return result("无法查看该报名记录，请打开本单位的报名记录。", new Action("RECORDS", null, null));
    }

    private Result result(String answer, Action... actions) {
        return new Result(answer, List.of(actions), null);
    }

    private static final class AthleteProjects {
        private String name;
        private final LinkedHashSet<String> projects = new LinkedHashSet<>();
    }

    private static String boundedText(String text, int limit) {
        return text == null || text.isBlank() || text.strip().length() > limit ? null : text.strip();
    }

    private static String normalize(String text) {
        return Normalizer.normalize(Objects.toString(text, ""), Normalizer.Form.NFKC)
                .replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    public enum SignupType {
        INDIVIDUAL("individual", "个人项目"), MIXED("mixed", "混双项目"), TEAM("team", "团体项目");

        private final String code;
        private final String label;

        SignupType(String code, String label) {
            this.code = code;
            this.label = label;
        }

        private static SignupType fromGroupName(String group) {
            return switch (normalize(group)) {
                case "个人组" -> INDIVIDUAL;
                case "混双组" -> MIXED;
                case "团体组" -> TEAM;
                default -> null;
            };
        }
    }

    public enum QueryMode { ROSTER, COUNT, PENDING_COUNT }

    public record Filter(SignupType signupType, String groupName, String projectName) {
        public static final Filter NONE = new Filter(null, null, null);

        public Filter {
            if ((groupName != null && boundedText(groupName, LABEL_MAX_LENGTH) == null)
                    || (projectName != null && boundedText(projectName, LABEL_MAX_LENGTH) == null)) {
                throw new IllegalArgumentException("请提供有效的组别或项目名称。");
            }
        }

        public boolean isEmpty() {
            return signupType == null && groupName == null && projectName == null;
        }
    }

    private record Selection(List<Long> contestIds, List<Long> groupIds, Filter appliedFilter) {}

    public record Result(String answer, List<Action> actions, MiniappAiRoster roster, boolean resolved, Filter appliedFilter) {
        public Result(String answer, List<Action> actions, MiniappAiRoster roster) {
            this(answer, actions, roster, roster != null, null);
        }
    }
}
