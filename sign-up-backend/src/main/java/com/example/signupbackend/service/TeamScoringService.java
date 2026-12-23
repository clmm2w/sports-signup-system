package com.example.signupbackend.service;

import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TeamScoringService {
    private final EventMapper events;
    private final ContestMapper contests;
    private final ContestGroupMapper groups;
    private final ObjectMapper json;

    public record Rule(Long contestId, List<BigDecimal> points, Set<Long> excluded) {}
    public record Group(Long id, String name) {}
    public record Project(Long contestId, Integer projectCode, String name, List<Group> groups,
                          List<BigDecimal> points, Set<Long> excluded) {}
    public record Config(boolean legacy, List<Project> projects) {}

    @Transactional(readOnly = true)
    public Config load(Long eventId) {
        String raw = events.getTeamScoring(eventId);
        Map<Long, Rule> rules = new HashMap<>();
        if (raw != null) {
            for (Rule rule : json.readValue(raw, Rule[].class)) rules.put(rule.contestId(), rule);
        }
        Map<Long, List<Group>> byContest = new HashMap<>();
        for (var group : groups.findByEventId(eventId)) {
            byContest.computeIfAbsent(group.getContestId(), k -> new ArrayList<>())
                    .add(new Group(group.getId(), group.getName()));
        }
        return new Config(raw == null, contests.findByEventId(eventId).stream().map(contest -> {
            var rule = rules.get(contest.getId());
            var current = byContest.getOrDefault(contest.getId(), List.of());
            Set<Long> excluded = new HashSet<>();
            if (rule != null) {
                for (Group g : current) if (rule.excluded().contains(g.id())) excluded.add(g.id());
            }
            return new Project(contest.getId(), contest.getProjectCode(), contest.getName(), current,
                    rule == null ? Collections.nCopies(8, null) : rule.points(), excluded);
        }).toList());
    }

    @Transactional
    public void save(Long eventId, List<Rule> rules) {
        Map<Long, Set<Long>> available = new HashMap<>();
        for (Project project : load(eventId).projects()) {
            Set<Long> ids = new HashSet<>();
            project.groups().forEach(g -> ids.add(g.id()));
            available.put(project.contestId(), ids);
        }
        for (Rule rule : rules) {
            Set<Long> ids = rule == null ? null : available.remove(rule.contestId());
            if (ids == null || rule.excluded() == null || !ids.containsAll(rule.excluded()))
                throw new IllegalArgumentException("项目或组别已变更，请重新打开积分设置");
            if (rule.points() == null || rule.points().size() != 8)
                throw new IllegalArgumentException("请提供第1至8名的分值，未设置的名次留空");
            for (BigDecimal value : rule.points()) {
                if (value != null && (value.signum() < 0 || value.scale() > 2 || value.compareTo(BigDecimal.valueOf(99999)) > 0))
                    throw new IllegalArgumentException("分值范围为0至99999，最多两位小数");
            }
        }
        if (!available.isEmpty()) throw new IllegalArgumentException("项目已变更，请重新打开积分设置");
        events.saveTeamScoring(eventId, json.writeValueAsString(rules));
    }
}
