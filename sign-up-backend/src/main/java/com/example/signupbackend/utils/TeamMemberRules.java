package com.example.signupbackend.utils;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.ContestGroupItem;

import java.util.ArrayList;
import java.util.List;

public final class TeamMemberRules {
    private TeamMemberRules() {
    }

    public static void clear(ContestGroupItem item) {
        item.setMinMembers(null);
        item.setMaxMembers(null);
        item.setMinMale(null);
        item.setMaxMale(null);
        item.setMinFemale(null);
        item.setMaxFemale(null);
    }

    public static boolean hasRule(ContestGroupItem item) {
        return item != null && (
                item.getMinMembers() != null ||
                        item.getMaxMembers() != null ||
                        item.getMinMale() != null ||
                        item.getMaxMale() != null ||
                        item.getMinFemale() != null ||
                        item.getMaxFemale() != null
        );
    }

    public static void validateDefinition(ContestGroupItem item) {
        validateNonNegative("总人数最少", item.getMinMembers());
        validateNonNegative("总人数最多", item.getMaxMembers());
        validateNonNegative("男子最少", item.getMinMale());
        validateNonNegative("男子最多", item.getMaxMale());
        validateNonNegative("女子最少", item.getMinFemale());
        validateNonNegative("女子最多", item.getMaxFemale());
        validateRange("总人数", item.getMinMembers(), item.getMaxMembers());
        validateRange("男子人数", item.getMinMale(), item.getMaxMale());
        validateRange("女子人数", item.getMinFemale(), item.getMaxFemale());

        Integer maxMembers = item.getMaxMembers();
        if (maxMembers != null) {
            if (item.getMinMale() != null && item.getMinMale() > maxMembers) {
                throw new IllegalArgumentException("男子最少不能大于总人数最多");
            }
            if (item.getMinFemale() != null && item.getMinFemale() > maxMembers) {
                throw new IllegalArgumentException("女子最少不能大于总人数最多");
            }
            if (item.getMinMale() != null && item.getMinFemale() != null
                    && item.getMinMale() + item.getMinFemale() > maxMembers) {
                throw new IllegalArgumentException("男子最少和女子最少之和不能大于总人数最多");
            }
        }

        Integer minMembers = item.getMinMembers();
        if (minMembers != null && item.getMaxMale() != null && item.getMaxFemale() != null
                && item.getMaxMale() + item.getMaxFemale() < minMembers) {
            throw new IllegalArgumentException("男子最多和女子最多之和不能小于总人数最少");
        }
    }

    public static boolean isSatisfied(ContestGroupItem item, List<Athlete> athletes) {
        if (!hasRule(item)) {
            return true;
        }
        int total = athletes == null ? 0 : athletes.size();
        int male = countGender(athletes, "男");
        int female = countGender(athletes, "女");
        return inRange(total, item.getMinMembers(), item.getMaxMembers())
                && inRange(male, item.getMinMale(), item.getMaxMale())
                && inRange(female, item.getMinFemale(), item.getMaxFemale());
    }

    public static String describe(ContestGroupItem item) {
        if (!hasRule(item)) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        appendRange(parts, "人数", item.getMinMembers(), item.getMaxMembers());
        appendRange(parts, "男", item.getMinMale(), item.getMaxMale());
        appendRange(parts, "女", item.getMinFemale(), item.getMaxFemale());
        return String.join("；", parts);
    }

    private static void validateNonNegative(String label, Integer value) {
        if (value != null && value < 0) {
            throw new IllegalArgumentException(label + "不能为负数");
        }
    }

    private static void validateRange(String label, Integer min, Integer max) {
        if (min != null && max != null && min > max) {
            throw new IllegalArgumentException(label + "最少不能大于最多");
        }
    }

    private static int countGender(List<Athlete> athletes, String gender) {
        if (athletes == null) {
            return 0;
        }
        int count = 0;
        for (Athlete athlete : athletes) {
            if (athlete != null && gender.equals(athlete.getGender())) {
                count++;
            }
        }
        return count;
    }

    private static boolean inRange(int value, Integer min, Integer max) {
        if (min != null && value < min) {
            return false;
        }
        return max == null || value <= max;
    }

    private static void appendRange(List<String> parts, String label, Integer min, Integer max) {
        if (min == null && max == null) {
            return;
        }
        if (min != null && max != null && min.equals(max)) {
            parts.add(label + "：" + min + "人");
            return;
        }
        if (min != null && max != null) {
            parts.add(label + "：" + min + "-" + max + "人");
            return;
        }
        if (min != null) {
            parts.add(label + "：不少于" + min + "人");
            return;
        }
        parts.add(label + "：不超过" + max + "人");
    }
}
