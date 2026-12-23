package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.sportsmeet.MeetService;
import com.example.signupbackend.utils.ContestGroupBirthdateRange;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import com.example.signupbackend.utils.TeamMemberRules;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class MiniappAiPrivateEventService {
    private static final int GROUP_LIMIT = 3;
    private static final int ITEM_LIMIT = 4;
    private static final int REASON_LIMIT = 250;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Map<String, String> STATUSES = Map.of(
            "draft", "仍是草稿，尚未提交审核",
            "pending", "待审核",
            "approved", "已通过审核",
            "rejected", "已驳回",
            "withdrawn", "已撤回"
    );

    private final EventService events;
    private final UnitMapper units;
    private final SignupMapper signups;
    private final EventUnitParticipationMapper participations;
    private final ContestMapper contests;
    private final ContestGroupMapper groups;
    private final ContestGroupItemMapper items;
    private final MeetService meets;
    private final AiSensitiveDataService sensitiveData;
    private final Clock clock;

    @Autowired
    public MiniappAiPrivateEventService(EventService events, UnitMapper units, SignupMapper signups,
                                      EventUnitParticipationMapper participations, ContestMapper contests,
                                      ContestGroupMapper groups, ContestGroupItemMapper items,
                                      MeetService meets, AiSensitiveDataService sensitiveData) {
        this(events, units, signups, participations, contests, groups, items, meets, sensitiveData,
                Clock.system(MeetService.ZONE));
    }

    MiniappAiPrivateEventService(EventService events, UnitMapper units, SignupMapper signups,
                                 EventUnitParticipationMapper participations, ContestMapper contests,
                                 ContestGroupMapper groups, ContestGroupItemMapper items,
                                 MeetService meets, AiSensitiveDataService sensitiveData, Clock clock) {
        this.events = events;
        this.units = units;
        this.signups = signups;
        this.participations = participations;
        this.contests = contests;
        this.groups = groups;
        this.items = items;
        this.meets = meets;
        this.sensitiveData = sensitiveData;
        this.clock = clock;
    }

    public Result rejection(Long eventId, Long signupId, User user) {
        if (!isCurrentUnitAdmin(user)) return requireUnitAdmin();
        Signup signup = null;
        if (signupId != null) {
            signup = signups.findById(signupId);
            if (!ownsSignup(signup, user) || (eventId != null && !eventId.equals(signup.getEventId()))) {
                return unavailableRecord();
            }
            eventId = signup.getEventId();
        }
        if (eventId == null) return chooseEvent("请先选择要查询审核意见的赛事。");
        Event event = events.findById(eventId);
        if (event == null || !"approved".equals(event.getAuditStatus())) return unavailableEvent();
        if (MeetService.MODE.equals(event.getRegistrationMode())) {
            return signupId == null ? meetStatus(event, user) : unavailableRecord();
        }
        if (signup == null) signup = signups.findByEventIdAndUnitId(eventId, user.getUnitId());
        if (signup == null) {
            return result("暂未查到本单位的报名记录，可在赛事报名区核对当前进度。", action("EVENT_SIGNUP", eventId));
        }
        if (!ownsSignup(signup, user) || !eventId.equals(signup.getEventId())) return unavailableRecord();
        return status(signup.getStatus(), signup.getRejectReason(), new Action("RECORD", eventId, signup.getId()));
    }

    public Result sportsMeetStatus(Long eventId, User user) {
        if (!isCurrentUnitAdmin(user)) return requireUnitAdmin();
        if (eventId == null) return chooseEvent("请先选择要查询的运动会。");
        Event event = events.findById(eventId);
        if (event == null || !"approved".equals(event.getAuditStatus())) return unavailableEvent();
        if (!MeetService.MODE.equals(event.getRegistrationMode())) {
            return result("这是常规赛事，可打开本单位的报名记录核对进度。", action("RECORDS", null));
        }
        return meetStatus(event, user);
    }

    public Result sportsMeetWorkflow(Long eventId, User user, String question) {
        if (!isCurrentUnitAdmin(user)) return requireUnitAdmin();
        if (eventId == null) return chooseEvent("请先选择要办理报名的运动会。");
        Event event = events.findById(eventId);
        if (event == null || !"approved".equals(event.getAuditStatus())) return unavailableEvent();
        if (!MeetService.MODE.equals(event.getRegistrationMode())) {
            return result("这是常规赛事，可打开本单位的报名记录核对可办理的操作。", action("RECORDS", null));
        }
        Action record = action("SPORTS_MEET_RECORD", eventId);
        Action signup = action("EVENT_SIGNUP", eventId);
        return withMeetSubmission(event, user, registration -> {
            LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), MeetService.ZONE);
            if (event.getSignupStart() != null && now.isBefore(event.getSignupStart())) {
                return result("报名将于 %s 开放，届时可在赛事报名区办理。"
                        .formatted(DATE_TIME.format(event.getSignupStart())), record);
            }
            if (event.getSignupEnd() != null && !now.isBefore(event.getSignupEnd())) {
                return result("报名已于 %s 截止，现在只能查看记录。如需调整，可联系主办方。"
                        .formatted(DATE_TIME.format(event.getSignupEnd())), record);
            }
            String text = Objects.toString(question, "");
            boolean awaitingOrApproved = "pending".equals(registration.status()) || "approved".equals(registration.status());
            if (awaitingOrApproved && (text.contains("驳回") || text.contains("退回"))) {
                return result("当前报名%s。如果后续被驳回，可打开保留的名单，按审核意见修改后重新提交。"
                        .formatted(STATUSES.get(registration.status())), record);
            }
            boolean askingToWithdraw = text.contains("撤回") && !text.matches("(?s).*(撤回后|撤回以后|重新|重报|再次|补报).*");
            String answer = switch (registration.status()) {
                case "pending", "approved" -> askingToWithdraw
                        ? "可在赛事报名区点「撤回报名」。" + ("approved".equals(registration.status())
                                ? "撤回会移出正式名单。" : "撤回会退出审核。") + "已填名单会保留，报名开放期间可修改后重新提交。"
                        : "请先在赛事报名区撤回当前报名，再修改保留的名单，最后重新提交审核。";
                case "draft" -> "当前是草稿，可在赛事报名区继续填写，核对后提交审核。";
                case "rejected", "withdrawn" -> "可在赛事报名区打开已保存的名单，修改并核对后重新提交审核。";
                default -> "可打开赛事报名区查看当前状态和可办理的操作。";
            };
            return result(answer, signup);
        });
    }

    public Result eligibility(Long eventId, User user, String question) {
        if (!isCurrentUnitAdmin(user)) return requireUnitAdmin();
        if (eventId == null) return chooseEvent("请先选择要查询组别条件的赛事。");
        Event event = events.findById(eventId);
        if (event == null || !"approved".equals(event.getAuditStatus())) return unavailableEvent();
        return eligibilityForEvent(event, user, question);
    }

    public Result publicEligibility(Long eventId, String question) {
        if (eventId == null) return chooseEvent("请先选择要查询组别条件的赛事。");
        Event event = events.findById(eventId);
        if (event == null || !"approved".equals(event.getAuditStatus())) return unavailableEvent();
        return eligibilityForEvent(event, null, question);
    }

    private Result eligibilityForEvent(Event event, User user, String question) {
        Long eventId = event.getId();
        boolean checkingBirthdate = MiniappAiBirthdateQuestion.mentionsAge(question);
        List<Action> actions = event.hasRegulation()
                ? List.of(action("EVENT_SIGNUP", eventId), action("REGULATION", eventId))
                : List.of(action("EVENT_SIGNUP", eventId));
        if (MeetService.MODE.equals(event.getRegistrationMode())) {
            return new Result("当前无法核验这场运动会的年龄条款。请查看赛事规程或向主办方确认。", actions);
        }
        String blocker = user == null || checkingBirthdate ? null : editingBlocker(event, user);
        if (blocker != null) return result(blocker, action("EVENT_SIGNUP", eventId));

        List<ContestGroup> eventGroups = groups.findByEventId(eventId).stream()
                .filter(group -> eventId.equals(group.getEventId()) && group.getId() != null)
                .toList();
        if (eventGroups.isEmpty()) {
            return result("这场赛事还没有可选的组别配置，可联系主办方确认。", action("EVENT_SIGNUP", eventId));
        }
        Map<Long, Contest> projects = contests.findByEventId(eventId).stream()
                .filter(contest -> eventId.equals(contest.getEventId()) && contest.getId() != null)
                .collect(Collectors.toMap(Contest::getId, Function.identity()));
        String groupQuestion = Objects.toString(question, "").replace(Objects.toString(event.getName(), ""), "");
        List<ContestGroup> matchingGroups = matchingGroups(eventGroups, projects, groupQuestion, checkingBirthdate);
        if (matchingGroups.isEmpty()) {
            return result("请告诉我项目和组别名称，我可以查该组别的实际报名条件。"
                            + "如果已经选择运动员，可在报名表的项目下方查看这次选择的校验提示。",
                    action("EVENT_SIGNUP", eventId));
        }

        if (checkingBirthdate) {
            if (matchingGroups.size() != 1) {
                return new Result("查到多个同名或匹配的组别，请补充具体项目名称。", actions);
            }
            ContestGroup group = matchingGroups.get(0);
            return new Result(ageAnswer(group, projects.get(group.getContestId()), question), actions);
        }

        List<ContestGroup> displayed = matchingGroups.stream().limit(GROUP_LIMIT).toList();
        Map<Long, List<ContestGroupItem>> groupItems = items.findByContestGroupIds(displayed.stream()
                        .map(ContestGroup::getId).toList()).stream()
                .filter(item -> eventId.equals(item.getEventId()) && item.getContestGroupId() != null)
                .collect(Collectors.groupingBy(ContestGroupItem::getContestGroupId));
        String answer = displayed.stream()
                .map(group -> groupRequirements(group, projects.get(group.getContestId()),
                        groupItems.getOrDefault(group.getId(), List.of())))
                .collect(Collectors.joining("\n"));
        if (matchingGroups.size() > displayed.size()) answer += "\n其他组别可在赛事报名区查看。";
        answer += "\n还要结合所选运动员、已报项目和剩余名额，具体原因可查看报名表中的校验提示。";
        return new Result(answer, actions);
    }

    private Result meetStatus(Event event, User user) {
        return withMeetSubmission(event, user, registration -> status(registration.status(), registration.reason(),
                action("SPORTS_MEET_RECORD", event.getId())));
    }

    private Result withMeetSubmission(Event event, User user, Function<MeetRegistration, Result> answer) {
        List<Map<String, Object>> submissions;
        try {
            submissions = meets.mySubmissions(user);
        } catch (IllegalArgumentException availability) {
            if (!"运动会报名暂未开放".equals(availability.getMessage())) throw availability;
            return result("运动会报名暂未开放，可在赛事详情了解安排。", action("EVENT_SIGNUP", event.getId()));
        }
        var own = submissions.stream().filter(row -> row.get("eventId") instanceof Number number
                && event.getId().equals(number.longValue())).findFirst().orElse(null);
        if (own == null) {
            return result("暂未查到本单位在这场运动会的报名记录，可到赛事报名区核对填报安排。",
                    action("EVENT_SIGNUP", event.getId()));
        }
        return answer.apply(new MeetRegistration(Objects.toString(own.get("status"), ""),
                Objects.toString(own.get("reason"), "")));
    }

    private String editingBlocker(Event event, User user) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), MeetService.ZONE);
        if (event.getSignupStart() != null && now.isBefore(event.getSignupStart())) {
            return "本场报名将于 %s 开放。".formatted(DATE_TIME.format(event.getSignupStart()));
        }
        if (event.getSignupEnd() != null && now.isAfter(event.getSignupEnd())) {
            return "本场报名已于 %s 截止。".formatted(DATE_TIME.format(event.getSignupEnd()));
        }
        if (event.getSignupStart() == null || event.getSignupEnd() == null || !"open".equals(event.getStatus())) {
            return "当前暂不能进入报名表，请在赛事详情查看报名安排。";
        }
        var participation = participations.findByEventAndUnit(event.getId(), user.getUnitId());
        if (participation == null || !"confirmed".equals(participation.getStatus())) {
            return "本单位尚未确认参赛。请先在赛事详情的报名区点「确认参赛」。";
        }
        return null;
    }

    private static List<ContestGroup> matchingGroups(List<ContestGroup> eventGroups, Map<Long, Contest> projects,
                                                     String question, boolean requireNamedGroup) {
        String text = Objects.toString(question, "");
        var namedProjects = mostSpecificNames(projects.values(), Contest::getName, text).stream()
                .map(Contest::getId).collect(Collectors.toSet());
        List<ContestGroup> candidates = namedProjects.isEmpty() ? eventGroups
                : eventGroups.stream().filter(group -> namedProjects.contains(group.getContestId())).toList();
        var namedGroups = mostSpecificNames(candidates, ContestGroup::getName, text);
        if (!namedGroups.isEmpty()) return namedGroups;
        if (!requireNamedGroup && (!namedProjects.isEmpty() || candidates.size() == 1)) return candidates;
        return List.of();
    }

    private static <T> List<T> mostSpecificNames(Collection<T> candidates, Function<T, String> name, String text) {
        List<T> mentioned = candidates.stream().filter(candidate -> {
            String value = Objects.toString(name.apply(candidate), "").strip();
            return !value.isEmpty() && text.contains(value);
        }).toList();
        return mentioned.stream().filter(candidate -> {
            String value = name.apply(candidate).strip();
            String uncovered = text;
            for (T other : mentioned) {
                String otherValue = name.apply(other).strip();
                if (otherValue.length() > value.length() && otherValue.contains(value)) {
                    uncovered = uncovered.replace(otherValue, " ");
                }
            }
            return uncovered.contains(value);
        }).toList();
    }

    private static String ageAnswer(ContestGroup group, Contest project, String question) {
        String label = "「" + groupLabel(group, project) + "」";
        String years = group.getYears();
        if (ContestGroupBirthdateRange.isUnrestricted(years)) {
            return label + "的当前组别配置未限制出生日期。完整报名资格还要核对项目条件和限报项数。";
        }
        ContestGroupBirthdateRange range = ContestGroupBirthdateRange.parse(years);
        if (range == null) return "当前无法核实" + label + "的出生日期范围。请查看赛事规程或向主办方确认。";
        String evidence = label + "的当前组别配置要求出生日期在 " + range.start() + " 至 " + range.end() + "（含首尾）。";
        MiniappAiBirthdateQuestion birth = MiniappAiBirthdateQuestion.parse(question);
        if (birth == null) return evidence + "请提供一名参赛者的有效出生日期。";
        if (birth.latest().isBefore(range.start())) return evidence + "按你提供的日期，超出该组别的年龄上限。";
        if (birth.earliest().isAfter(range.end())) {
            if (project != null && "allow_younger_with_anchor".equals(project.getAgePolicy())) {
                return evidence + "该日期只可能适用团体或混双的低龄上调规则，且组合中至少一人须符合本组年龄。请确认报名类型及组合成员。";
            }
            return evidence + "按你提供的日期，未达到该组别的最低年龄要求。";
        }
        if (!range.contains(birth.earliest()) || !range.contains(birth.latest())) {
            return evidence + "你提供的出生时间跨过了组别年龄边界，请补充具体出生日期。";
        }
        return evidence + "按你提供的日期，符合该组别的年龄条件。完整报名资格还要核对项目条件、已报项目和剩余名额。";
    }

    private String groupRequirements(ContestGroup group, Contest project, List<ContestGroupItem> levels) {
        String label = groupLabel(group, project);
        List<String> rules = new ArrayList<>();
        String years = Objects.toString(group.getYears(), "").strip();
        if (!years.isEmpty()) rules.add("-".equals(years) ? "组别未限定出生日期" : "组别配置的出生日期范围 " + years);
        if (!years.isEmpty() && !"-".equals(years) && project != null && "allow_younger_with_anchor".equals(project.getAgePolicy())) {
            rules.add("团体和混双可由较低年龄成员上调，组合中至少一人须符合本组年龄，超龄成员不可下调");
        }
        levels.stream().map(this::describeLevel).distinct().limit(ITEM_LIMIT).forEach(rules::add);
        if (levels.isEmpty()) {
            addLegacyLevels(rules, "男子个人", group.getMaleItems());
            addLegacyLevels(rules, "女子个人", group.getFemaleItems());
        }
        if (levels.size() > ITEM_LIMIT) rules.add("更多级别可在报名表查看");
        return "「" + label + "」" + (rules.isEmpty() ? "暂无可展示的组别条件。" : "\n" + String.join("\n", rules));
    }

    private static String groupLabel(ContestGroup group, Contest project) {
        return project == null || project.getName() == null ? group.getName() : project.getName() + " · " + group.getName();
    }

    private String describeLevel(ContestGroupItem item) {
        String type = switch (Objects.toString(item.getSignupType(), "")) {
            case "individual", "single" -> "个人";
            case "mixed" -> "混双";
            case "team" -> "团体";
            default -> "";
        };
        String gender = switch (Objects.toString(item.getGenderScope(), "")) {
            case "male", "men" -> "男子";
            case "female", "women" -> "女子";
            case "mixed" -> "男女混合";
            default -> "";
        };
        List<String> limits = new ArrayList<>();
        String team = TeamMemberRules.describe(item);
        if (!team.isBlank()) limits.add(team);
        if (item.getMaxAthletesPerUnit() != null && item.getMaxAthletesPerUnit() > 0) {
            limits.add("每单位限报 " + item.getMaxAthletesPerUnit() + " 人");
        }
        String typeAndGender = String.join(" ", nonBlank(List.of(gender, type)));
        String level = Objects.toString(item.getItemName(), "").strip();
        return String.join(" ", nonBlank(List.of(typeAndGender, level, String.join("，", limits))));
    }

    private static void addLegacyLevels(Collection<String> rules, String label, String levels) {
        if (levels != null && !levels.isBlank()) rules.add(label + "级别 " + levels.strip());
    }

    private static List<String> nonBlank(List<String> values) {
        return values.stream().filter(value -> !value.isBlank()).toList();
    }

    private Result status(String status, String reason, Action record) {
        String label = STATUSES.get(Objects.toString(status, ""));
        if (label == null) return result("暂时无法确认这份报名的当前状态，可打开报名记录核对。", record);
        String answer = "本单位这份报名" + label + "。";
        if ("rejected".equals(status)) {
            String safeReason = sensitiveData.redactMiniapp(reason).strip();
            if (safeReason.isBlank()) {
                answer += "当前记录没有填写审核意见，可打开报名详情核对。";
            } else {
                int length = safeReason.codePointCount(0, safeReason.length());
                if (length > REASON_LIMIT) safeReason = safeReason.substring(0, safeReason.offsetByCodePoints(0, REASON_LIMIT)) + "…";
                answer += "\n审核意见为「" + safeReason + "」。";
            }
        }
        return result(answer, record);
    }

    private boolean isCurrentUnitAdmin(User user) {
        return ResourceAccessPolicy.isUnitAdmin(user) && units.findById(user.getUnitId()) != null;
    }

    private static boolean ownsSignup(Signup signup, User user) {
        return signup != null && signup.getId() != null && signup.getEventId() != null
                && user.getUnitId().equals(signup.getUnitId());
    }

    private static Result requireUnitAdmin() {
        return result("请使用本单位管理员账号查询这项信息。");
    }

    private static Result unavailableRecord() {
        return result("无法查看该报名记录，请打开本单位的报名记录。", action("RECORDS", null));
    }

    private static Result unavailableEvent() {
        return chooseEvent("这场赛事暂不可查看，请选择已公开的赛事。");
    }

    private static Result chooseEvent(String answer) {
        return result(answer, action("CHOOSE_EVENT", null));
    }

    private static Action action(String type, Long eventId) {
        return new Action(type, eventId, null);
    }

    private static Result result(String answer, Action... actions) {
        return new Result(answer, List.of(actions));
    }

    public record Result(String answer, List<Action> actions) {
    }

    private record MeetRegistration(String status, String reason) {
    }
}
