package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.DelegationAthleteCount;
import com.example.signupbackend.entity.DelegationAthleteAssignment;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventEntryPolicy;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.entity.EventDelegationRulesVO;
import com.example.signupbackend.mapper.EventDelegationRuleMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.EventDelegationRuleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;

@Service
public class EventDelegationRuleServiceImpl implements EventDelegationRuleService {
    private final EventDelegationRuleMapper ruleMapper;
    private final EventMapper eventMapper;

    public EventDelegationRuleServiceImpl(EventDelegationRuleMapper ruleMapper, EventMapper eventMapper) {
        this.ruleMapper = ruleMapper;
        this.eventMapper = eventMapper;
    }

    @Override
    public EventDelegationRulesVO findByEventId(Long eventId) {
        Event event = eventMapper.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        return toVO(ruleMapper.findByEventId(eventId), event.entryPolicy());
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public EventDelegationRulesVO replaceRules(Long eventId, List<EventDelegationRule> requestedRules) {
        return replaceRules(eventId, requestedRules, null);
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public EventDelegationRulesVO replaceRules(Long eventId, List<EventDelegationRule> requestedRules,
                                                EventEntryPolicy requestedPolicy) {
        Event event = eventMapper.findByIdForUpdate(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        List<EventDelegationRule> rules = normalize(eventId, requestedRules);
        // Older clients only send rules. Do not silently remove an existing policy.
        EventEntryPolicy policy = requestedPolicy == null ? event.entryPolicy() : requestedPolicy;
        policy.validateDefinition(rules.stream().map(EventDelegationRule::getMaxAthletes).toList());
        validateEffectiveSignups(eventId, rules, policy);
        if (!policy.equals(event.entryPolicy())) ruleMapper.savePolicy(eventId, policy);
        ruleMapper.deleteByEventId(eventId);
        for (EventDelegationRule rule : rules) {
            ruleMapper.insert(rule);
        }
        return toVO(ruleMapper.findByEventId(eventId), policy);
    }

    @Override
    public void validateEffectiveSignups(Long eventId) {
        Event event = eventMapper.findById(eventId);
        validateEffectiveSignups(eventId, ruleMapper.findByEventId(eventId),
                event == null ? EventEntryPolicy.DEFAULT : event.entryPolicy());
    }

    @Override
    public boolean isDelegationAllowed(List<EventDelegationRule> rules, int delegationNo) {
        if (delegationNo < 1) {
            return false;
        }
        return rules != null && !rules.isEmpty() || delegationNo == 1;
    }

    @Override
    public Integer resolveMaxAthletes(List<EventDelegationRule> rules, int delegationNo) {
        if (!isDelegationAllowed(rules, delegationNo)) {
            throw new IllegalArgumentException("该赛事未启用多队报名");
        }
        EventDelegationRule matched = null;
        for (EventDelegationRule rule : rules) {
            if (rule.getDelegationNo() != null && rule.getDelegationNo() <= delegationNo) {
                matched = rule;
            } else {
                break;
            }
        }
        return matched == null ? null : matched.getMaxAthletes();
    }

    private List<EventDelegationRule> normalize(Long eventId, List<EventDelegationRule> requestedRules) {
        if (requestedRules == null || requestedRules.isEmpty()) {
            return List.of();
        }
        List<EventDelegationRule> sorted = new ArrayList<>();
        for (EventDelegationRule input : requestedRules) {
            if (input == null || input.getDelegationNo() == null) {
                throw new IllegalArgumentException("队伍规则不完整");
            }
            Integer max = input.getMaxAthletes();
            if (max != null && max < 1) {
                throw new IllegalArgumentException("每队运动员上限必须大于0");
            }
            EventDelegationRule normalized = new EventDelegationRule();
            normalized.setEventId(eventId);
            normalized.setDelegationNo(input.getDelegationNo());
            normalized.setMaxAthletes(max);
            sorted.add(normalized);
        }
        sorted.sort(Comparator.comparing(EventDelegationRule::getDelegationNo));
        for (int i = 0; i < sorted.size(); i++) {
            int expected = i + 1;
            if (sorted.get(i).getDelegationNo() != expected) {
                throw new IllegalArgumentException("队伍规则必须从一队开始连续配置");
            }
        }
        return sorted;
    }

    private void validateEffectiveSignups(Long eventId, List<EventDelegationRule> rules, EventEntryPolicy policy) {
        Map<Long, Map<Long, Integer>> athleteDelegationsBySignup = new HashMap<>();
        Map<Long, Set<Integer>> usedDelegationsBySignup = new HashMap<>();
        for (DelegationAthleteAssignment assignment : ruleMapper.findEffectiveAthleteAssignments(eventId)) {
            if (assignment.getSignupId() == null || assignment.getAthleteId() == null) {
                continue;
            }
            int delegationNo = assignment.getDelegationNo() == null ? 1 : assignment.getDelegationNo();
            Map<Long, Integer> athleteDelegations = athleteDelegationsBySignup.computeIfAbsent(
                    assignment.getSignupId(), ignored -> new HashMap<>());
            Integer existing = athleteDelegations.putIfAbsent(assignment.getAthleteId(), delegationNo);
            if (existing != null && existing != delegationNo) {
                throw new IllegalArgumentException("已有报名中同一运动员被分配到多个队伍，请先修正报名数据");
            }
            usedDelegationsBySignup.computeIfAbsent(assignment.getSignupId(), ignored -> new HashSet<>())
                    .add(delegationNo);
        }
        for (Set<Integer> usedDelegations : usedDelegationsBySignup.values()) {
            int last = usedDelegations.stream().mapToInt(Integer::intValue).max().orElse(1);
            for (int delegationNo = 1; delegationNo <= last; delegationNo++) {
                if (!usedDelegations.contains(delegationNo)) {
                    throw new IllegalArgumentException("已有报名的队伍编号不连续，不能跳过"
                            + formatDelegationName(delegationNo));
                }
            }
        }

        Map<Long, Map<Integer, Integer>> counts = new HashMap<>();
        for (DelegationAthleteCount count : ruleMapper.findEffectiveAthleteCounts(eventId)) {
            int delegationNo = count.getDelegationNo() == null ? 1 : count.getDelegationNo();
            if (!isDelegationAllowed(rules, delegationNo)) {
                throw new IllegalArgumentException("已有待审核或已通过报名正在使用"
                        + formatDelegationName(delegationNo) + "，不能停用该队伍");
            }
            counts.computeIfAbsent(count.getSignupId(), ignored -> new HashMap<>())
                    .put(delegationNo, count.getAthleteCount());
            Integer max = resolveMaxAthletes(rules, delegationNo);
            if (max != null && count.getAthleteCount() != null && count.getAthleteCount() > max) {
                throw new IllegalArgumentException("已有待审核或已通过报名的"
                        + formatDelegationName(delegationNo) + "共有"
                        + count.getAthleteCount() + "名运动员，不能将上限调整为" + max + "人");
            }
        }
        var limits = rules.stream().map(EventDelegationRule::getMaxAthletes).toList();
        counts.values().forEach(roster -> policy.validateRoster(limits, roster));
    }

    private EventDelegationRulesVO toVO(List<EventDelegationRule> rules, EventEntryPolicy policy) {
        EventDelegationRulesVO vo = new EventDelegationRulesVO();
        vo.setRules(rules == null ? List.of() : rules);
        vo.setPolicy(policy);
        vo.setEnabled(rules != null && !rules.isEmpty());
        return vo;
    }

    private String formatDelegationName(int delegationNo) {
        return switch (delegationNo) {
            case 1 -> "一队";
            case 2 -> "二队";
            case 3 -> "三队";
            case 4 -> "四队";
            case 5 -> "五队";
            case 6 -> "六队";
            case 7 -> "七队";
            case 8 -> "八队";
            case 9 -> "九队";
            case 10 -> "十队";
            default -> delegationNo + "队";
        };
    }
}
