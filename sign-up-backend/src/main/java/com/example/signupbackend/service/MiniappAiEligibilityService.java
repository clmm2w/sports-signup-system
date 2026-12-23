package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiChatRequest.EligibilitySelection;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Assessment;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Profile;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Request;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Subject;
import com.example.signupbackend.service.MiniappAiEligibilityQuestion.Missing;
import com.example.signupbackend.service.MiniappAiRegulationEvidence.Lookup;
import com.example.signupbackend.service.MiniappAiRegulationEvidence.Status;
import com.example.signupbackend.sportsmeet.MeetService;
import com.example.signupbackend.utils.ContestGroupBirthdateRange;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

@Service
public class MiniappAiEligibilityService {
    private static final DateTimeFormatter VERSION_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String LOGIN = "请用单位管理员账号核对运动员资料、已报项目和剩余名额。";
    private final EventService events;
    private final ContestMapper contests;
    private final ContestGroupMapper groups;
    private final ContestGroupItemMapper items;
    private final EventRegulationDocumentService documents;
    private final MiniappAiRegulationEvidence regulations;
    private final MiniappAiEligibilityBusinessService business;

    public MiniappAiEligibilityService(EventService events, ContestMapper contests, ContestGroupMapper groups,
                                       ContestGroupItemMapper items, EventRegulationDocumentService documents,
                                       MiniappAiRegulationEvidence regulations, MiniappAiEligibilityBusinessService business) {
        this.events = events;
        this.contests = contests;
        this.groups = groups;
        this.items = items;
        this.documents = documents;
        this.regulations = regulations;
        this.business = business;
    }

    Result answer(Long eventId, User user, String question, Pending pending) {
        return answer(eventId, user, question, pending, null);
    }

    Result answer(Long eventId, User user, String question, Pending pending, EligibilitySelection selection) {
        if (eventId == null) return chooseEvent("请先选择要核对资格的赛事。");
        Event event = events.findById(eventId);
        if (!approved(event)) return chooseEvent("这场赛事暂不可查看，请选择已公开的赛事。");
        if (pending == null && selection != null && ResourceAccessPolicy.isUnitAdmin(user)
                && !MeetService.MODE.equals(event.getRegistrationMode())) {
            pending = editorSelection(selection);
        }

        String text = MiniappAiEligibilityQuestion.clean(question)
                .replace(MiniappAiEligibilityQuestion.clean(Objects.toString(event.getName(), "")), " ").strip();
        Missing waitingFor = pending == null ? null : pending.missing();
        var birth = MiniappAiEligibilityQuestion.birthdate(text, waitingFor);
        var names = MiniappAiEligibilityQuestion.names(text, waitingFor == Missing.SUBJECT || waitingFor == Missing.MEMBERS);
        boolean self = MiniappAiEligibilityQuestion.self(text) || names.isEmpty() && pending != null && pending.self();
        boolean ownUnit = ResourceAccessPolicy.isUnitAdmin(user);
        boolean ownAthlete = ResourceAccessPolicy.isEnabled(user) && "athlete".equals(user.getUserType()) && self;
        boolean privateCheck = (ownUnit || ownAthlete) && (self || !names.isEmpty() || pending != null
                && (!pending.athleteIds().isEmpty() || !pending.meetStudentIds().isEmpty()));
        List<Subject> subjects = privateCheck ? subjects(names, self, pending, waitingFor) : List.of();
        if (MiniappAiEligibilityQuestion.entriesOnly(text)) {
            if (!privateCheck) return result(event, LOGIN, false, null, false);
            var facts = business.assess(event, user, new Request(subjects, null, null, null, null, null, null));
            if (facts.profiles().isEmpty()) return result(event, facts.reason(), true, null, false);
            List<String> lines = new ArrayList<>();
            addRegistrationFacts(lines, facts);
            if (facts.status() == MiniappAiEligibilityBusinessService.Status.UNAVAILABLE) lines.add(facts.reason());
            return result(event, lines.isEmpty() ? "当前未查到所选运动员的报名项目。" : String.join("\n", lines), true, null, false);
        }
        if (MeetService.MODE.equals(event.getRegistrationMode())) {
            return meet(event, user, text, birth, privateCheck, subjects, pending, !names.isEmpty() || self);
        }

        Target target = resolveTarget(event, text, pending);
        boolean ageOnly = !privateCheck && names.isEmpty() && !self && (!ownUnit || birth != null
                || MiniappAiBirthdateQuestion.mentionsAge(text) || waitingFor == Missing.BIRTHDATE
                || text.matches(".*(?:年龄|周岁|几岁).*"));
        if (target.missing() == Missing.PROJECT || target.missing() == Missing.GROUP) {
            Assessment facts = privateCheck ? business.assess(event, user, request(subjects, target, null)) : null;
            if (facts != null && facts.profiles().isEmpty() && facts.reason() != null && !facts.reason().isBlank()) {
                return result(event, facts.reason(), true, pending(target, facts, self, Missing.SUBJECT), false);
            }
            List<String> lines = new ArrayList<>();
            if (facts != null) addRegistrationFacts(lines, facts);
            lines.add(requested(target.missing()));
            return result(event, String.join("\n", lines), privateCheck,
                    pending(target, facts, self, target.missing()), false);
        }

        EvidenceRead evidence = readEvidence(event, target.project().getName(), target.group().getName(), target.uniqueGroup());
        if (evidence.stale()) return chooseEvent("赛事规程或公开状态刚有变化，请重新查询当前版本。");
        if (!privateCheck) {
            if (ageOnly) return ageOnly(event, target, evidence, birth);
            String suffix = user == null || !ownUnit ? LOGIN : requested(Missing.SUBJECT);
            return result(event, evidenceSummary(evidence) + "\n" + suffix, false,
                    ownUnit ? pending(target, null, false, Missing.SUBJECT) : null, evidence.unavailable());
        }

        Assessment facts = business.assess(event, user, request(subjects, target, null));
        return personal(event, target, evidence, facts, subjects.size(), self, false, birth);
    }

    private Result meet(Event event, User user, String text, MiniappAiBirthdateQuestion birth, boolean privateCheck,
                        List<Subject> subjects, Pending previous, boolean hasSubject) {
        Missing waitingFor = previous == null ? null : previous.missing();
        String project = MiniappAiEligibilityQuestion.project(text, waitingFor);
        String group = MiniappAiEligibilityQuestion.group(text, waitingFor);
        if (project == null && previous != null) project = previous.meetProject();
        if (group == null && previous != null) group = previous.groupName();
        String gender = MiniappAiEligibilityQuestion.gender(text);
        if (gender == null && previous != null) gender = previous.gender();
        Assessment facts = privateCheck ? business.assess(event, user,
                new Request(subjects, null, null, null, null, gender, project)) : null;
        if (project == null || group == null) {
            Missing missing = project == null ? Missing.PROJECT : Missing.GROUP;
            String question = requested(missing) + " 请用「" + (project == null ? "项目" : "组别") + "：名称」补充。";
            if (facts != null && facts.profiles().isEmpty() && facts.reason() != null && facts.status() == MiniappAiEligibilityBusinessService.Status.FORBIDDEN) {
                return result(event, facts.reason(), true, null, false);
            }
            return result(event, question, privateCheck, meetPending(project, group, gender, facts, missing), false);
        }

        EvidenceRead evidence = readEvidence(event, project, group, false);
        if (evidence.stale()) return chooseEvent("赛事规程或公开状态刚有变化，请重新查询当前版本。");
        if (!privateCheck) {
            if (birth != null || waitingFor == Missing.BIRTHDATE) return ageOnly(event, null, evidence, birth);
            return result(event, evidenceSummary(evidence) + "\n" + (hasSubject || user == null ? LOGIN : requested(Missing.SUBJECT)),
                    false, meetPending(project, group, gender, null, Missing.SUBJECT), evidence.unavailable());
        }
        var answer = personal(event, null, evidence, facts, subjects.size(), false, true, birth);
        Pending continuation = answer.pending() == null ? null
                : meetPending(project, group, gender, facts, answer.pending().missing());
        return new Result(answer.answer(), answer.actions(), answer.privateContent(), continuation, answer.upstreamUnavailable());
    }

    private Result ageOnly(Event event, Target target, EvidenceRead evidence, MiniappAiBirthdateQuestion birth) {
        if (!evidence.verified()) {
            return result(event, evidenceSummary(evidence) + configuredAge(target), false, null, evidence.unavailable());
        }
        String source = evidenceSummary(evidence);
        if (configurationDisagrees(target, evidence)) {
            return result(event, source + "\n规程年龄范围与当前报名配置不一致，请向主办方核对。", false, null, false);
        }
        if (birth == null && evidence.lookup().evidence().rule().range() != null) {
            return result(event, source + "\n请提供要核对的出生日期。" + additionalConditions(evidence), false,
                    pending(target, null, false, Missing.BIRTHDATE), false);
        }
        var rule = evidence.lookup().evidence().rule();
        if (rule.range() == null) {
            return result(event, source + "\n该条款未设年龄限制。" + LOGIN + additionalConditions(evidence), false, null, false);
        }
        var outcome = rule.assess(birth.earliest(), birth.latest());
        String detail = switch (outcome) {
            case ELIGIBLE -> "按你提供的出生时间，符合这条年龄条件。" + LOGIN;
            case TOO_OLD -> "按你提供的出生时间，超出这条年龄条件的上限。";
            case TOO_YOUNG -> "按你提供的出生时间，未达到这条年龄条件的下限。";
            case NEED_BIRTHDATE -> "提供的出生时间跨过年龄边界，请补充具体出生日期。";
            case UNSUPPORTED_BIRTHDATE -> "规程未写明该出生日期的周岁计算办法，请向主办方核对。";
        };
        return result(event, source + "\n" + detail + additionalConditions(evidence), false,
                outcome == MiniappAiRegulationEvidence.Assessment.NEED_BIRTHDATE
                        ? pending(target, null, false, Missing.BIRTHDATE) : null, false);
    }

    private Result personal(Event event, Target target, EvidenceRead evidence, Assessment facts,
                            int requestedPeople, boolean self, boolean meet, MiniappAiBirthdateQuestion statedBirthdate) {
        List<String> lines = new ArrayList<>();
        lines.add(evidenceSummary(evidence));
        addRegistrationFacts(lines, facts);
        if (facts.status() == MiniappAiEligibilityBusinessService.Status.FORBIDDEN) {
            lines.add(Objects.requireNonNullElse(facts.reason(), LOGIN));
            return result(event, String.join("\n", lines), true, null, evidence.unavailable());
        }
        if (facts.profiles().size() != requestedPeople || facts.profiles().isEmpty()) {
            lines.add(Objects.requireNonNullElse(facts.reason(), requested(Missing.SUBJECT)));
            Missing missing = requestedPeople > 1 ? Missing.MEMBERS : Missing.SUBJECT;
            return result(event, String.join("\n", lines), true, pending(target, null, self, missing), evidence.unavailable());
        }
        if (statedBirthdate != null && facts.profiles().stream().map(Profile::birthdate).filter(Objects::nonNull)
                .anyMatch(date -> date.isBefore(statedBirthdate.earliest()) || date.isAfter(statedBirthdate.latest()))) {
            lines.add("你提供的出生日期与报名档案不一致，请先核对档案后再判断资格。");
            return result(event, String.join("\n", lines), true, null, evidence.unavailable());
        }

        boolean ageVerified = false;
        if (evidence.verified()) {
            if (configurationDisagrees(target, evidence)) {
                lines.add("规程年龄范围与当前报名配置不一致，请向主办方核对。");
            } else {
                ageVerified = checkProfileAge(lines, facts.profiles(), evidence, meet);
            }
        } else if (target != null) {
            String configured = configuredAge(target);
            if (!configured.isEmpty()) lines.add(configured.strip());
        }
        String additional = additionalConditions(evidence);
        if (!additional.isEmpty()) lines.add(additional.strip());

        Missing missing = target == null ? null : target.missing();
        if (missing == null && facts.nextInput() != null) {
            missing = switch (facts.nextInput()) {
                case MEMBERS -> Missing.MEMBERS;
                case DELEGATION -> Missing.DELEGATION;
            };
        }
        if (ageVerified && additional.isEmpty() && facts.status() == MiniappAiEligibilityBusinessService.Status.VERIFIED && missing == null) {
            lines.add("目前核对的年龄、报名条件和名额均符合。实际提交时会重新校验。");
        } else {
            if (facts.reason() != null && !facts.reason().isBlank()) lines.add(facts.reason());
            if (missing != null && facts.status() == MiniappAiEligibilityBusinessService.Status.NEEDS_INPUT) lines.add(requested(missing));
            if (facts.status() != MiniappAiEligibilityBusinessService.Status.INELIGIBLE) lines.add("目前无法确认完整报名资格。");
        }
        if (meet && !ageVerified && evidence.verified() && facts.profiles().stream().anyMatch(profile -> profile.birthdate() == null)) {
            lines.add("请让单位管理员核对选手的出生日期。可另问规程中的年龄条件。");
        }
        return result(event, String.join("\n", lines.stream().distinct().toList()), true,
                missing == null ? null : pending(target, facts, self, missing), evidence.unavailable());
    }

    private static boolean checkProfileAge(List<String> lines, List<Profile> profiles, EvidenceRead evidence, boolean meet) {
        var rule = evidence.lookup().evidence().rule();
        if (rule.range() == null) {
            lines.add("该规程条款未设年龄限制。");
            return true;
        }
        boolean verified = true;
        for (Profile profile : profiles) {
            if (profile.birthdate() == null) {
                if (!meet) lines.add("运动员档案缺少可用于报名的出生日期，请先核对档案。");
                verified = false;
                continue;
            }
            var age = rule.assess(profile.birthdate(), profile.birthdate());
            String outcome = switch (age) {
                case ELIGIBLE -> "符合规程中的年龄条件。";
                case TOO_OLD -> "的出生日期超出规程年龄上限。";
                case TOO_YOUNG -> "的出生日期未达到规程年龄下限。";
                case NEED_BIRTHDATE, UNSUPPORTED_BIRTHDATE -> "的年龄条件需向主办方确认。";
            };
            lines.add("「" + profile.name() + "」" + outcome);
            if (age != MiniappAiRegulationEvidence.Assessment.ELIGIBLE) verified = false;
        }
        return verified;
    }

    private static void addRegistrationFacts(List<String> lines, Assessment facts) {
        if (facts.entries() != null && !facts.entries().isEmpty()) {
            List<String> entries = facts.entries().stream().map(entry -> String.join(" · ",
                    part(entry.projectName()), part(entry.groupName()), part(entry.itemName()), entryStatus(entry.status())))
                    .distinct().limit(8).toList();
            lines.add("已有报名项目\n" + String.join("\n", entries)
                    + (facts.entries().size() > entries.size() ? "\n其余项目可打开报名区核对。" : ""));
        }
        if (facts.quotas() != null) {
            facts.quotas().forEach(quota -> lines.add("%s剩余 %d（已用 %d / %d）。"
                    .formatted(quota.label(), quota.remaining(), quota.used(), quota.maximum())));
            if (facts.status() == MiniappAiEligibilityBusinessService.Status.VERIFIED
                    && facts.quotas().stream().anyMatch(quota -> quota.remaining() == 0)) {
                lines.add("已满的运动员名额按人计数，本次兼项不重复占用。");
            }
        }
    }

    private static String entryStatus(String status) {
        return switch (Objects.toString(status, "")) {
            case "pending" -> "待审核";
            case "approved" -> "已通过";
            case "draft" -> "草稿";
            case "rejected" -> "已驳回";
            case "withdrawn" -> "已撤回";
            default -> part(status);
        };
    }

    private static String part(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private Target resolveTarget(Event event, String question, Pending pending) {
        Long eventId = event.getId();
        Missing waitingFor = pending == null ? null : pending.missing();
        List<Contest> projects = contests.findByEventId(eventId).stream()
                .filter(project -> eventId.equals(project.getEventId()) && project.getId() != null).toList();
        List<ContestGroup> eventGroups = groups.findByEventId(eventId).stream()
                .filter(group -> eventId.equals(group.getEventId()) && group.getId() != null).toList();
        String explicitProject = MiniappAiEligibilityQuestion.project(question, waitingFor);
        String explicitGroup = MiniappAiEligibilityQuestion.group(question, waitingFor);
        List<Contest> projectMatches = matches(projects, Contest::getName, question, explicitProject);
        List<ContestGroup> groupMatches = matches(eventGroups, ContestGroup::getName, question, explicitGroup);
        if (groupMatches.isEmpty() && explicitGroup == null && pending != null && waitingFor == Missing.PROJECT
                && pending.groupName() != null) {
            groupMatches = matches(eventGroups, ContestGroup::getName, question, pending.groupName());
        }
        if (projectMatches.size() > 1) return Target.incomplete(null, null, Missing.PROJECT);
        Contest project = projectMatches.size() == 1 ? projectMatches.get(0) : select(projects, Contest::getId, pending == null ? null : pending.projectId());
        if (explicitProject != null && projectMatches.isEmpty()) {
            return Target.incomplete(null, null, Missing.PROJECT);
        }
        boolean namedGroup = !groupMatches.isEmpty();
        if (project != null) {
            Long projectId = project.getId();
            groupMatches = groupMatches.stream().filter(group -> projectId.equals(group.getContestId())).toList();
        }
        if (namedGroup && groupMatches.isEmpty()) return Target.incomplete(project, null, Missing.GROUP);
        if (groupMatches.size() > 1) {
            List<String> names = groupMatches.stream().map(ContestGroup::getName).distinct().toList();
            return new Target(project, null, null, null, null, false,
                    names.size() == 1 ? Missing.PROJECT : Missing.GROUP, null, names.size() == 1 ? names.get(0) : null);
        }
        ContestGroup savedGroup = select(eventGroups, ContestGroup::getId, pending == null ? null : pending.groupId());
        ContestGroup group = groupMatches.size() == 1 ? groupMatches.get(0) : savedGroup;
        if (explicitGroup != null && groupMatches.isEmpty()
                || group == null || project != null && !project.getId().equals(group.getContestId())) {
            return Target.incomplete(project, null, Missing.GROUP);
        }
        project = select(projects, Contest::getId, group.getContestId());
        if (project == null) return Target.incomplete(null, null, Missing.PROJECT);

        boolean uniqueGroup = eventGroups.stream().filter(candidate -> sameLabel(candidate.getName(), group.getName()))
                .map(ContestGroup::getContestId).distinct().count() == 1;
        boolean sameGroup = pending != null && group.getId().equals(pending.groupId());
        String explicitType = MiniappAiEligibilityQuestion.type(question);
        String type = explicitType != null ? explicitType : sameGroup ? pending.signupType() : null;
        String explicitGender = MiniappAiEligibilityQuestion.gender(question);
        String gender = explicitGender != null ? explicitGender : sameGroup ? pending.gender() : null;
        String item = MiniappAiEligibilityQuestion.item(question, waitingFor);
        String canonicalItem = sameGroup && (explicitType == null || Objects.equals(explicitType, pending.signupType()))
                && (explicitGender == null || Objects.equals(explicitGender, pending.gender())) ? pending.itemName() : null;
        List<ContestGroupItem> available = items.findByContestGroupIds(List.of(group.getId())).stream()
                .filter(row -> eventId.equals(row.getEventId()) && group.getId().equals(row.getContestGroupId()))
                .toList();
        String selectedType = type;
        String selectedGender = gender;
        List<ContestGroupItem> applicable = available.stream()
                .filter(row -> selectedType == null || selectedType.equals(type(row.getSignupType())))
                .filter(row -> selectedGender == null || selectedGender.equals(gender(row.getGenderScope()))
                        || Set.of("", "all").contains(Objects.toString(row.getGenderScope(), ""))).toList();
        List<ContestGroupItem> matchedItems = matches(applicable, ContestGroupItem::getItemName, question, item);
        if (item == null && matchedItems.isEmpty() && canonicalItem != null) {
            matchedItems = matches(applicable, ContestGroupItem::getItemName, question, canonicalItem);
        }
        if (item == null && matchedItems.isEmpty() && applicable.size() == 1) matchedItems = applicable;
        List<String> types = matchedItems.stream().map(row -> type(row.getSignupType())).filter(Objects::nonNull).distinct().toList();
        List<String> genders = matchedItems.stream().map(row -> gender(row.getGenderScope())).filter(Objects::nonNull).distinct().toList();
        List<String> itemNames = matchedItems.stream().map(ContestGroupItem::getItemName).distinct().toList();
        if (type == null && types.size() == 1) type = types.get(0);
        if (gender == null && genders.size() == 1) gender = genders.get(0);
        if (itemNames.size() == 1) canonicalItem = itemNames.get(0);
        else if (!available.isEmpty()) canonicalItem = null;
        else if (item != null) canonicalItem = legacyItem(group, item);

        Missing missing = type == null ? Missing.TYPE : canonicalItem == null ? Missing.ITEM : null;
        if (type != null && !"mixed".equals(type) && gender == null && genders.size() > 1) missing = Missing.GENDER;
        Integer delegation = MiniappAiEligibilityQuestion.delegation(question, waitingFor);
        if (delegation == null && sameGroup) delegation = pending.delegationNo();
        return new Target(project, group, canonicalItem, type, gender, uniqueGroup, missing, delegation, group.getName());
    }

    private static String legacyItem(ContestGroup group, String requested) {
        return java.util.stream.Stream.of(group.getMaleItems(), group.getFemaleItems()).filter(Objects::nonNull)
                .flatMap(list -> java.util.Arrays.stream(list.split("[,，、;；]"))).map(String::strip)
                .filter(value -> sameLabel(value, requested)).findFirst().orElse(null);
    }

    private static boolean configurationDisagrees(Target target, EvidenceRead evidence) {
        if (target == null) return false;
        String configured = target.group().getYears();
        var ruleRange = evidence.lookup().evidence().rule().range();
        return ruleRange == null ? !ContestGroupBirthdateRange.isUnrestricted(configured)
                : !ruleRange.equals(ContestGroupBirthdateRange.parse(configured));
    }

    private static String configuredAge(Target target) {
        if (target == null) return "";
        var range = ContestGroupBirthdateRange.parse(target.group().getYears());
        return range == null ? "" : "\n当前报名配置的出生日期范围为 %s 至 %s（含首尾）。"
                .formatted(range.start(), range.end());
    }

    private EvidenceRead readEvidence(Event event, String project, String group, boolean uniqueGroup) {
        var document = documents.load(event);
        if (document.status() != EventRegulationDocumentService.Status.AVAILABLE) {
            return new EvidenceRead(document.status(), null);
        }
        Event current = events.findById(event.getId());
        return new EvidenceRead(document.status(), regulations.lookup(current, document, project, group, uniqueGroup));
    }

    private static String evidenceSummary(EvidenceRead evidence) {
        if (evidence.verified()) {
            var source = evidence.lookup().evidence().source();
            String version = source.uploadedAt() == null ? "" : "（上传于 " + VERSION_TIME.format(source.uploadedAt()) + "）";
            String context = source.scope().isEmpty() ? "" : "\n" + String.join("\n", source.scope().stream()
                    .map(scope -> scope.location() + "「" + scope.quote() + "」").toList());
            return "《" + source.fileName() + "》" + version + "，" + source.location() + "\n「" + source.quote() + "」" + context;
        }
        if (evidence.status() != EventRegulationDocumentService.Status.AVAILABLE) {
            return switch (evidence.status()) {
                case MISSING -> "这场赛事尚未发布可供核验的规程。";
                case UNREADABLE -> "暂时无法读取本场规程的文字。请打开原文件核对。";
                default -> "本场规程暂无法自动核验。请打开原文件核对。";
            };
        }
        return switch (evidence.lookup().status()) {
            case NOT_FOUND -> "当前规程中未找到能核实该项目组别年龄的明确条款。";
            case AMBIGUOUS -> "当前规程有多个可能适用的年龄条款，请向主办方核对。";
            default -> "当前规程的年龄条款含未能核实的条件，请向主办方确认。";
        };
    }

    private static String additionalConditions(EvidenceRead evidence) {
        if (!evidence.verified() || evidence.lookup().evidence().additionalConditions().isEmpty()) return "";
        var conditions = evidence.lookup().evidence().additionalConditions();
        String excerpts = String.join("\n", conditions.stream().limit(3)
                .map(citation -> citation.location() + "「" + citation.quote() + "」").toList());
        return "\n规程还列有需向主办方核对的资格条件。\n" + excerpts
                + (conditions.size() > 3 ? "\n其余条件见当前规程。" : "");
    }

    private static List<Subject> subjects(List<String> names, boolean self, Pending pending, Missing waitingFor) {
        if (self) return List.of(new Subject(null, null, true));
        List<Subject> subjects = new ArrayList<>();
        if (pending != null && (names.isEmpty() || waitingFor == Missing.MEMBERS)) {
            pending.athleteIds().forEach(id -> subjects.add(new Subject(id, null, false)));
            pending.meetStudentIds().forEach(id -> subjects.add(new Subject(null, null, false, id)));
        }
        names.forEach(name -> subjects.add(new Subject(null, name, false)));
        return List.copyOf(subjects);
    }

    private static Request request(List<Subject> subjects, Target target, String meetProject) {
        return new Request(subjects, id(target.project()), target.group() == null ? null : target.group().getId(),
                target.itemName(), target.signupType(), target.gender(), meetProject, target.delegationNo());
    }

    private static Long id(Contest project) {
        return project == null ? null : project.getId();
    }

    private static Pending pending(Target target, Assessment facts, boolean self, Missing missing) {
        return new Pending(target == null ? null : id(target.project()), target == null || target.group() == null ? null : target.group().getId(),
                target == null ? null : target.itemName(), target == null ? null : target.signupType(), target == null ? null : target.gender(),
                profileIds(facts), self, missing, null, target == null ? null : target.groupName(),
                List.of(), target == null ? null : target.delegationNo());
    }

    private static Pending meetPending(String project, String group, String gender, Assessment facts, Missing missing) {
        List<String> studentIds = facts == null ? List.of() : facts.profiles().stream().map(Profile::subjectKey)
                .filter(Objects::nonNull).distinct().toList();
        return new Pending(null, null, null, null, gender, List.of(), false, missing, project, group, studentIds, null);
    }

    private static List<Long> profileIds(Assessment facts) {
        return facts == null ? List.of() : facts.profiles().stream().map(Profile::athleteId).filter(Objects::nonNull).distinct().toList();
    }

    private static Pending editorSelection(EligibilitySelection selection) {
        List<Long> ids = selection.athleteIds();
        if (ids == null || ids.isEmpty() || ids.size() > 12 || ids.stream().anyMatch(id -> id == null || id < 1)
                || ids.stream().distinct().count() != ids.size()) return null;
        String item = selection.itemName();
        if (item != null && (item.isBlank() || item.length() > 48 || item.chars().anyMatch(Character::isISOControl))) item = null;
        Integer delegation = selection.delegationNo();
        if (delegation != null && (delegation < 1 || delegation > 999)) delegation = null;
        return new Pending(selection.projectId(), selection.groupId(), item, type(selection.signupType()), null,
                List.copyOf(ids), false, null, null, null, List.of(), delegation);
    }

    private static String requested(Missing missing) {
        return switch (missing) {
            case PROJECT -> "请提供赛事配置中的完整项目名称。";
            case GROUP -> "请提供完整组别名称。";
            case ITEM -> "请提供要报名的级别或小项。";
            case TYPE -> "这次要报个人、混双还是团体？";
            case GENDER -> "请确认报名项目的性别范围。";
            case SUBJECT -> "请提供要核对的运动员姓名。";
            case MEMBERS -> "请补充其余组合成员的姓名，一起核对报名条件。";
            case BIRTHDATE -> "请提供完整出生日期。";
            case DELEGATION -> "请说明准备报在哪一队，例如「第2队」。";
        };
    }

    private static <T> List<T> matches(List<T> choices, Function<T, String> label, String question, String explicit) {
        if (explicit != null) return choices.stream().filter(candidate -> sameLabel(label.apply(candidate), explicit)).toList();
        String text = key(question);
        List<T> mentioned = choices.stream().filter(candidate -> {
            String value = key(label.apply(candidate));
            return !value.isBlank() && text.contains(value);
        }).toList();
        return mentioned.stream().filter(candidate -> {
            String value = key(label.apply(candidate));
            String uncovered = text;
            for (T other : mentioned) {
                String otherValue = key(label.apply(other));
                if (otherValue.length() > value.length() && otherValue.contains(value)) uncovered = uncovered.replace(otherValue, " ");
            }
            return uncovered.contains(value);
        }).toList();
    }

    private static String key(String value) {
        return MiniappAiEligibilityQuestion.clean(Objects.toString(value, "")).toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static boolean sameLabel(String left, String right) {
        return !key(left).isBlank() && key(left).equals(key(right));
    }

    private static <T> T select(List<T> choices, Function<T, Long> id, Long selectedId) {
        return selectedId == null ? null : choices.stream().filter(value -> selectedId.equals(id.apply(value))).findFirst().orElse(null);
    }

    private static String type(String value) {
        return switch (Objects.toString(value, "")) {
            case "single", "individual" -> "individual";
            case "team", "mixed" -> value;
            default -> null;
        };
    }

    private static String gender(String value) {
        return switch (Objects.toString(value, "")) {
            case "men", "male" -> "male";
            case "women", "female" -> "female";
            case "mixed" -> "mixed";
            default -> null;
        };
    }

    private static boolean approved(Event event) {
        return event != null && event.getId() != null && "approved".equals(event.getAuditStatus());
    }

    private static Result chooseEvent(String answer) {
        return new Result(answer, List.of(new Action("CHOOSE_EVENT", null, null)), false, null, false);
    }

    private static Result result(Event event, String answer, boolean privateContent, Pending pending, boolean unavailable) {
        List<Action> actions = event.hasRegulation()
                ? List.of(new Action("REGULATION", event.getId(), null), new Action("EVENT_SIGNUP", event.getId(), null))
                : List.of(new Action("EVENT_SIGNUP", event.getId(), null));
        return new Result(answer, actions, privateContent, pending, unavailable);
    }

    record Pending(Long projectId, Long groupId, String itemName, String signupType, String gender,
                   List<Long> athleteIds, boolean self, Missing missing, String meetProject, String groupName,
                   List<String> meetStudentIds, Integer delegationNo) {}

    record Result(String answer, List<Action> actions, boolean privateContent, Pending pending, boolean upstreamUnavailable) {}

    private record Target(Contest project, ContestGroup group, String itemName, String signupType, String gender,
                          boolean uniqueGroup, Missing missing, Integer delegationNo, String groupName) {
        static Target incomplete(Contest project, ContestGroup group, Missing missing) {
            return new Target(project, group, null, null, null, false, missing, null, group == null ? null : group.getName());
        }
    }

    private record EvidenceRead(EventRegulationDocumentService.Status status, Lookup lookup) {
        boolean verified() { return lookup != null && lookup.status() == Status.VERIFIED; }
        boolean stale() { return lookup != null && lookup.status() == Status.STALE; }
        boolean unavailable() { return status == EventRegulationDocumentService.Status.UNREADABLE; }
    }
}
