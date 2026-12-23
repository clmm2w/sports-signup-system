package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.sportsmeet.MeetRoster;
import com.example.signupbackend.sportsmeet.MeetService;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import static com.example.signupbackend.service.MiniappAiEligibilityBusinessService.*;

@Service
class MiniappAiMeetEligibility {
    private static final Set<String> EFFECTIVE_STATUSES = Set.of("pending", "approved");
    private static final Set<String> EDITABLE_STATUSES = Set.of("draft", "withdrawn", "rejected");
    private static final int ENTRY_LIMIT = 100;
    private final MeetService meets;

    MiniappAiMeetEligibility(MeetService meets) {
        this.meets = meets;
    }

    Assessment assess(Event event, User user, Request request) {
        MeetService.EligibilitySnapshot snapshot;
        try {
            snapshot = meets.readUnitEligibility(event.getId(), user);
        } catch (SecurityException denied) {
            return empty(Status.FORBIDDEN, "当前账号无法核验该运动会的学院报名名单。");
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            return empty(Status.UNAVAILABLE, "暂时无法核对这场运动会的名单或报名配置。");
        }
        MeetRoster roster = snapshot.roster();
        String status = snapshot.status();
        if (status == null || !EFFECTIVE_STATUSES.contains(status) && !EDITABLE_STATUSES.contains(status)) {
            return empty(Status.UNAVAILABLE, "当前运动会的报名状态无法确认。");
        }
        List<MeetRoster.Student> students = new ArrayList<>();
        for (Subject subject : request.subjects()) {
            if (subject.self() || subject.athleteId() != null) {
                return empty(Status.NEEDS_INPUT, "请提供运动会名单里的学生姓名。个人档案和运动会名单需分别核对。");
            }
            String name = trimmed(subject.athleteName());
            String studentId = trimmed(subject.meetStudentId());
            if (name == null && studentId == null) return empty(Status.NEEDS_INPUT, "请提供运动会名单里的学生姓名。");
            var matches = roster.students().stream().filter(student -> user.getUnitId().equals(student.unitId())
                    && (studentId == null || studentId.equals(student.id())) && (name == null || name.equals(student.name()))).toList();
            if (matches.size() != 1) {
                return empty(Status.NEEDS_INPUT, matches.isEmpty() ? "本学院该场运动会名单中未找到对应学生，请在报名页核对。"
                        : "本学院该场名单里有同名学生，请在报名页选中对应记录。");
            }
            if (students.contains(matches.get(0))) return empty(Status.NEEDS_INPUT, "接力名单中的成员不能重复，请确认完整名单。");
            students.add(matches.get(0));
        }
        List<String> ids = students.stream().map(MeetRoster.Student::id).toList();
        List<Profile> profiles = students.stream().map(student -> new Profile(null, student.name(), null, student.gender(), student.id())).toList();
        List<Entry> entries = currentEntries(roster, ids, status);
        Facts facts = new Facts(profiles, entries.stream().limit(ENTRY_LIMIT).toList());
        if (entries.size() > ENTRY_LIMIT) return facts.reply(Status.UNAVAILABLE, "当前项目记录较多，请打开报名详情核对完整名单。");

        String label = trimmed(request.meetProjectId());
        if (label == null) return facts.reply(Status.NEEDS_INPUT, "请说明运动会项目名称，必要时注明男子或女子。");
        String gender = gender(request.gender());
        if (request.gender() != null && gender == null) return facts.reply(Status.NEEDS_INPUT, "请确认运动会项目的性别组。");
        List<MeetRoster.Project> projects = matchingProjects(roster, label, gender);
        if (projects.size() != 1) {
            return facts.reply(Status.NEEDS_INPUT, projects.isEmpty() ? "找不到符合指定名称或性别的项目，请核对项目名称。"
                    : "当前有多个同名运动会项目，请补充男子或女子等条件。");
        }
        MeetRoster.Project project = projects.get(0);
        boolean relay = "relay".equals(project.kind());
        String signupType = request.signupType();
        if (signupType != null && !(relay ? Set.of("relay", "team").contains(signupType) : "individual".equals(signupType))) {
            return facts.reply(Status.INELIGIBLE, "运动会项目与指定的报名类型不一致。");
        }
        if (relay && ids.size() != 4) return facts.ask("接力需要四名不同学生，请提供完整成员名单。", NextInput.MEMBERS, List.of());
        if (!relay && ids.size() != 1) return facts.reply(Status.NEEDS_INPUT, "个人项目请指定一名学生。");
        if (students.stream().anyMatch(student -> !student.gender().equals(project.gender()))) {
            return facts.reply(Status.INELIGIBLE, "名单成员的性别与该运动会项目配置不符。");
        }
        boolean effective = EFFECTIVE_STATUSES.contains(status);
        List<Quota> quotas = quotas(roster, ids, project, effective);
        boolean sameEntry = relay ? roster.relays().stream().anyMatch(row -> row.projectId().equals(project.id())
                && row.members().size() == ids.size() && row.members().containsAll(ids))
                : roster.entries().stream().anyMatch(row -> row.projectId().equals(project.id()) && ids.contains(row.studentId()));
        if (effective) {
            return facts.reply(Status.INELIGIBLE, sameEntry ? "所查项目已在待审核或已通过的报名中。"
                    : "学院报名已提交，须先按运动会报名流程撤回后才能新增。", quotas);
        }
        String blocked = registrationWindow(event, true);
        if (blocked != null) return facts.reply(Status.INELIGIBLE, blocked, quotas);
        try {
            proposed(roster, ids, project, user.getUnitId(), sameEntry).validate();
        } catch (IllegalArgumentException rejected) {
            return facts.reply(Status.INELIGIBLE, rejected.getMessage(), quotas);
        }
        String answer = sameEntry ? "所查项目已在学院留存名单中，当前配置校验通过，仍需提交审核。"
                : "已按当前留存名单核对个人项目、人数及学院名额。";
        return facts.reply(Status.VERIFIED, answer, quotas);
    }

    private static List<MeetRoster.Project> matchingProjects(MeetRoster roster, String label, String gender) {
        String key = key(label);
        List<MeetRoster.Project> byId = roster.projects().stream().filter(project -> key(project.id()).equals(key)).toList();
        List<MeetRoster.Project> matches = byId.isEmpty() ? roster.projects().stream().filter(project ->
                key(project.name()).equals(key) || key(project.code()).equals(key)
                        || key(project.gender() + project.name()).equals(key)
                        || key(project.gender() + "子" + project.name()).equals(key)).toList() : byId;
        return matches.stream().filter(project -> gender == null || gender.equals(project.gender())).toList();
    }

    private static List<Entry> currentEntries(MeetRoster roster, List<String> ids, String status) {
        var projectById = roster.projects().stream().collect(java.util.stream.Collectors.toMap(MeetRoster.Project::id, project -> project));
        List<Entry> individual = roster.entries().stream().filter(entry -> ids.contains(entry.studentId())).map(entry ->
                new Entry(null, projectById.get(entry.projectId()).name(), null, null, "individual", status)).distinct().toList();
        List<Entry> relay = roster.relays().stream().filter(entry -> entry.members().stream().anyMatch(ids::contains)).map(entry ->
                new Entry(null, projectById.get(entry.projectId()).name(), null, null, "relay", status)).distinct().toList();
        List<Entry> result = new ArrayList<>(individual);
        result.addAll(relay);
        return result;
    }

    private static List<Quota> quotas(MeetRoster roster, List<String> ids, MeetRoster.Project project, boolean effective) {
        var config = roster.config();
        String prefix = effective ? "学院" : "按留存名单计算的学院";
        Quota athletes = Quota.of(prefix + "参赛人数", config.maxAthletes(), roster.activeStudents().size());
        if ("relay".equals(project.kind())) {
            int used = (int) roster.relays().stream().filter(row -> row.projectId().equals(project.id())).count();
            return List.of(athletes, Quota.of(prefix + "接力队名额", config.maxRelayTeams(), used));
        }
        int projectUsed = (int) roster.entries().stream().filter(row -> row.projectId().equals(project.id())).count();
        int athleteUsed = (int) roster.entries().stream().filter(row -> ids.contains(row.studentId())).count();
        return List.of(athletes, Quota.of(prefix + "单项名额", config.maxPerProject(), projectUsed),
                Quota.of(effective ? "学生个人项目名额" : "按留存名单计算的学生个人项目名额", config.maxIndividual(), athleteUsed));
    }

    private static MeetRoster proposed(MeetRoster roster, List<String> ids, MeetRoster.Project project, Long unitId, boolean alreadyInDraft) {
        if (alreadyInDraft) return roster;
        List<MeetRoster.Entry> entries = new ArrayList<>(roster.entries());
        List<MeetRoster.Relay> relays = new ArrayList<>(roster.relays());
        if ("relay".equals(project.kind())) {
            String candidate = "eligibility-preview";
            Set<String> existingIds = roster.relays().stream().map(MeetRoster.Relay::id).collect(java.util.stream.Collectors.toSet());
            for (int suffix = 1; existingIds.contains(candidate); suffix++) candidate = "eligibility-preview-" + suffix;
            relays.add(new MeetRoster.Relay(candidate, unitId, project.id(), ids));
        } else {
            entries.add(new MeetRoster.Entry(ids.get(0), project.id()));
        }
        return new MeetRoster(roster.config(), roster.unitIds(), roster.projects(), roster.students(), entries, relays);
    }

    private static String key(String value) {
        return Normalizer.normalize(Objects.toString(value, ""), Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", "");
    }
}
