package com.example.signupbackend.builder;

import com.example.signupbackend.builder.DraftStore.Draft;
import com.example.signupbackend.builder.EventPlan.*;
import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.BuilderRegulationMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.service.*;
import com.example.signupbackend.utils.TeamMemberRules;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.function.Consumer;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

@Service
@RequiredArgsConstructor
class EventPlanWriter {
    private final DraftStore drafts;
    private final UserService users;
    private final BuilderCapabilities capabilities;
    private final PlanValidator validator;
    private final EventService events;
    private final ContestService contests;
    private final ContestGroupService groups;
    private final ContestGroupItemMapper items;
    private final EventDelegationRuleService delegations;
    private final TeamScoringService scoring;
    private final BuilderRegulationMapper files;
    private final EventRegulationStorageService storage;

    record Confirmation(int revision, boolean confirmed, boolean acceptManual, Long organizerId) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Draft commit(User user, String id, Confirmation request, Consumer<String> step) {
        if (!request.confirmed()) throw new IllegalArgumentException("请先确认赛事配置");
        long owner = user.getId();
        Draft d = drafts.get(owner, id, true);
        if (d.eventId() != null) return d; // A retry after a lost response is safe.
        d.requireEditable(request.revision());
        var check = validator.check(d.state(), capabilities.current());
        if (!check.ready()) throw new IllegalArgumentException("仍有未解决的规则或校验错误，请重新核对草稿");
        if (!request.acceptManual() && (!d.state().reviewItems().isEmpty() || !check.warnings().isEmpty()))
            throw new IllegalArgumentException("请确认由主办方处理人工审核事项");
        EventPlan p = d.state().plan;
        drafts.checkDuplicate(p);
        step.accept("已核对草稿版本、项目库和同名赛事");
        Long organizer = request.organizerId();
        if ("organizer".equals(user.getRole())) {
            if (organizer != null && organizer != owner) throw new SecurityException("编排员只能为自己创建赛事");
            organizer = owner;
        } else if (!"admin".equals(user.getRole())) {
            throw new SecurityException("无建赛权限");
        } else if (organizer != null) {
            User assigned = users.findById(organizer);
            if (assigned == null || !"organizer".equals(assigned.getRole()) || !Integer.valueOf(1).equals(assigned.getEnabled()))
                throw new IllegalArgumentException("请指定启用中的编排员");
        }
        Event event = eventFor(p, owner, organizer);
        long eventId = events.createEvent(event);
        String key = "event-regulations/" + eventId + "/draft-" + d.id() + storage.extensionForFileName(d.fileName());
        verify(files.attach(eventId, key, d.id(), owner) == 1, "原始规程");
        events.updateRegulation(eventId, key, d.fileName(), d.state().fileSize);
        step.accept("已写入赛事信息和原始规程");
        List<TeamScoringService.Rule> points = new ArrayList<>();
        List<Contest> expectedContests = new ArrayList<>();
        List<ContestGroup> expectedGroups = new ArrayList<>();
        List<ContestGroupItem> expectedItems = new ArrayList<>();
        for (Project project : p.projects) {
            Contest c = new Contest();
            c.setEventId(eventId);
            c.setProjectCode(project.code);
            boolean promote = (project.code == PAIR || project.code == TEAM_FORM)
                    && "anchor".equals(p.answers.get("younger:" + project.code));
            c.setAgePolicy(promote ? "allow_younger_with_anchor" : "strict");
            c.setMaxAthletesPerUnit(project.perUnit);
            c.setMaxAthletesPerDelegation(project.perDelegation);
            c.setExclusiveGroup(project.exclusiveGroup);
            c.setAllowMultipleItems(project.multiple);
            c.setDeduplicateByMember(p.byMember(project));
            contests.createContest(c);
            expectedContests.add(c);
            // Unlisted places stay unscored. They are neither zero-point awards nor inferred scores.
            var scores = new ArrayList<>(project.points);
            while (scores.size() < 8) scores.add(null);
            points.add(new TeamScoringService.Rule(c.getId(), scores, Set.of()));
            for (Group group : project.groups) {
                ContestGroup g = new ContestGroup();
                g.setEventId(eventId);
                g.setContestId(c.getId());
                g.setName(group.name);
                g.setYears(group.start + " 至 " + group.end);
                g.setMaleItems(String.join(",", group.male.isEmpty() ? group.shared : group.male));
                g.setFemaleItems(String.join(",", group.female.isEmpty() ? group.shared : group.female));
                g.setMaxMaleTeamsPerUnit(group.maleTeams);
                g.setMaxFemaleTeamsPerUnit(group.femaleTeams);
                groups.createContestGroup(g);
                expectedGroups.add(g);
                insert(project, g, "male", group.male, expectedItems);
                insert(project, g, "female", group.female, expectedItems);
                insert(project, g, project.code == PAIR ? "mixed" : "all", group.shared, expectedItems);
            }
            step.accept("已配置" + SHORT.get(project.code) + " · " + project.count() + " 项");
        }
        List<EventDelegationRule> rules = new ArrayList<>();
        for (Integer limit : p.delegations) {
            EventDelegationRule r = new EventDelegationRule();
            r.setDelegationNo(rules.size() + 1);
            r.setMaxAthletes(limit);
            rules.add(r);
        }
        if (!rules.isEmpty() || !p.entryPolicy().equals(EventEntryPolicy.DEFAULT))
            delegations.replaceRules(eventId, rules, p.entryPolicy());
        scoring.save(eventId, points);
        step.accept("已配置代表队名额、兼项和积分");
        var stored = events.findById(eventId);
        verify(stored != null && "pending".equals(stored.getAuditStatus()) && "STANDARD".equals(stored.getRegistrationMode())
                && Objects.equals(event.getOrganizerId(), stored.getOrganizerId()) && stored.getCreatorId() == owner
                && stored.entryPolicy().equals(p.entryPolicy())
                && stored.getName().equals(p.name) && stored.getHost().equals(p.host)
                && stored.getContact().equals(p.contact) && stored.getLocation().equals(p.location)
                && stored.getSignupStart().equals(event.getSignupStart()) && stored.getSignupEnd().equals(event.getSignupEnd())
                && stored.getGameStart().equals(event.getGameStart()) && stored.getGameEnd().equals(event.getGameEnd())
                && key.equals(stored.getRegulationObjectKey()) && d.fileName().equals(stored.getRegulationFileName())
                && d.state().fileDigest.equals(DraftStore.digest(files.read(key))), "赛事信息及规程");
        var actualContests = contests.findByEventId(eventId);
        actualContests.forEach(c -> { c.setCreatedAt(null); c.setUpdatedAt(null); });
        same(expectedContests, actualContests, "竞赛项目");
        var actualGroups = groups.findByEventId(eventId);
        actualGroups.forEach(g -> { g.setCreatedAt(null); g.setUpdatedAt(null); });
        same(expectedGroups, actualGroups, "年龄组");
        var actualItems = items.findByConditions(eventId, null, null);
        actualItems.forEach(i -> { i.setCreatedAt(null); i.setUpdatedAt(null); });
        same(expectedItems, actualItems, "男女级别及报名限制");
        var actualScores = scoring.load(eventId).projects().stream()
                .map(s -> new TeamScoringService.Rule(s.contestId(), s.points(), s.excluded())).toList();
        same(points, actualScores, "项目积分");
        verify(p.delegations.equals(delegations.findByEventId(eventId).getRules().stream()
                .map(EventDelegationRule::getMaxAthletes).toList()), "代表队");
        step.accept("已回读核对全部 " + p.count() + " 个级别、规则与规程文件");
        for (String warning : check.warnings()) if (!d.state().manual.contains(warning)) d.state().manual.add(warning);
        return drafts.complete(owner, d, eventId);
    }

    private Event eventFor(EventPlan p, long owner, Long organizerId) {
        var e = new Event();
        e.setRegistrationMode("STANDARD");
        e.setCreatorId(owner);
        e.setOrganizerId(organizerId);
        e.setName(p.name);
        e.setHost(p.host);
        e.setLocation(p.location);
        e.setContact(p.contact);
        e.setGameStart(LocalDateTime.parse(p.gameStart));
        e.setGameEnd(LocalDateTime.parse(p.gameEnd));
        e.setSignupStart(LocalDateTime.parse(p.signupStart));
        e.setSignupEnd(LocalDateTime.parse(p.signupEnd));
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
        e.setStatus(now.isBefore(e.getSignupStart()) ? "upcoming" : now.isAfter(e.getSignupEnd()) ? "ended" : "open");
        return e;
    }

    private void insert(Project project, ContestGroup group, String gender, List<String> levels, List<ContestGroupItem> expected) {
        for (String level : levels) {
            var item = new ContestGroupItem();
            item.setContestGroupId(group.getId());
            item.setEventId(group.getEventId());
            item.setContestId(group.getContestId());
            item.setItemName(level);
            item.setGenderScope(gender);
            item.setSignupType(type(project.code));
            item.setMaxAthletesPerUnit(project.perLevel);
            if (team(project.code)) {
                item.setMinMembers(project.members);
                item.setMaxMembers(project.members);
                TeamMemberRules.validateDefinition(item);
            }
            items.insert(item);
            expected.add(item);
        }
    }

    private void same(List<?> expected, List<?> actual, String label) {
        verify(expected.size() == actual.size() && new HashSet<>(expected).equals(new HashSet<>(actual)), label);
    }

    private void verify(boolean ok, String label) {
        if (!ok) throw new IllegalArgumentException(label + "回读校验未通过，本次创建已回滚");
    }
}
