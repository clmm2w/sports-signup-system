package com.example.signupbackend.entity;

import java.util.List;
import java.util.Map;

/** Applies to all projects in a single unit's submission. An empty limit list means one team. */
public record EventEntryPolicy(Integer maxAthletesPerUnit, Integer maxDelegations, boolean requirePreviousFull) {
    public static final EventEntryPolicy DEFAULT = new EventEntryPolicy(null, null, false);

    public void validateDefinition(List<Integer> limits) {
        if (maxAthletesPerUnit != null && maxAthletesPerUnit < 1)
            throw new IllegalArgumentException("每单位运动员总人数上限须为正整数");
        if (maxDelegations != null && (maxDelegations < 2 || limits.isEmpty() || limits.size() > maxDelegations))
            throw new IllegalArgumentException("请启用多队报名，最多队数不能小于 2 或少于已配置的队数");
        if (!requirePreviousFull) return;
        if (limits.isEmpty()) throw new IllegalArgumentException("前队报满后才能开下一队，须先设置每队人数上限");
        for (int i = 0; i < limits.size(); i++) {
            if (limits.get(i) == null && (maxDelegations == null || i + 1 < maxDelegations))
                throw new IllegalArgumentException("要求前队报满时，除最后允许的一队外都要设置人数上限");
        }
    }

    // Counts have already been deduplicated, and one athlete cannot belong to two delegations.
    public void validateRoster(List<Integer> limits, Map<Integer, Integer> counts) {
        if (maxAthletesPerUnit != null && counts.values().stream().mapToLong(Integer::longValue).sum() > maxAthletesPerUnit)
            throw new IllegalArgumentException("本场比赛每单位最多可报 " + maxAthletesPerUnit + " 名运动员（兼项只计一次）");
        for (int no : counts.keySet()) {
            if (maxDelegations != null && no > maxDelegations)
                throw new IllegalArgumentException("每单位最多可报 " + maxDelegations + " 支代表队");
            if (requirePreviousFull && no > 1) {
                int previous = no - 1;
                Integer maximum = limits.isEmpty() ? null : limits.get(Math.min(previous, limits.size()) - 1);
                if (maximum == null)
                    throw new IllegalArgumentException("要求前队报满时，请先设置第 " + previous + " 队的人数上限");
                if (counts.getOrDefault(previous, 0) < maximum)
                    throw new IllegalArgumentException("第 " + previous + " 队须报满 " + maximum + " 人才能报第 " + no + " 队");
            }
        }
    }
}
