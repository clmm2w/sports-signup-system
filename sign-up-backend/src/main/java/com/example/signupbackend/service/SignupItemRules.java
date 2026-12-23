package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.utils.ContestGroupBirthdateRange;
import com.example.signupbackend.utils.TeamMemberRules;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shared age and item rules for full submission and read-only qualification checks. */
public final class SignupItemRules {
    private static final String AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR = "allow_younger_with_anchor";

    private SignupItemRules() {
    }

    public static String normalizeSignupType(String signupType) {
        return "team".equals(signupType) || "mixed".equals(signupType) ? signupType : "individual";
    }

    public static void validateAge(Contest contest, ContestGroup contestGroup, List<Athlete> athletes,
                                   String signupType, SignupBirthdateOverride signupBirthdateOverride) {
        if (athletes == null || athletes.isEmpty()) {
            return;
        }
        ContestGroupBirthdateRange range = ContestGroupBirthdateRange.parse(contestGroup.getYears());
        if (range == null && ContestGroupBirthdateRange.isUnrestricted(contestGroup.getYears())) {
            return;
        }
        if (range == null) {
            throw new IllegalArgumentException("组别年龄范围配置不完整，请联系赛事方：" + contestGroup.getName());
        }
        Map<Athlete, LocalDate> birthdates = new LinkedHashMap<>();
        for (Athlete athlete : athletes) {
            LocalDate birthdate = signupBirthdateOverride.resolve(contestGroup.getEventId(), athlete);
            if (birthdate == null) {
                throw new IllegalArgumentException("运动员出生日期不完整，无法校验年龄组：" + athlete.getName());
            }
            birthdates.put(athlete, birthdate);
        }

        boolean isMultiPerson = "team".equals(signupType) || "mixed".equals(signupType);
        if (isMultiPerson && AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR.equals(normalizeAgePolicy(contest))) {
            boolean hasAnchor = false;
            for (var entry : birthdates.entrySet()) {
                LocalDate birthdate = entry.getValue();
                if (birthdate.isBefore(range.start())) {
                    throw new IllegalArgumentException("所选运动员年龄超过目标组别，不能下调到低年龄组：" + entry.getKey().getName());
                }
                if (range.contains(birthdate)) {
                    hasAnchor = true;
                }
            }
            if (!hasAnchor) {
                throw new IllegalArgumentException("允许低龄上调的项目至少需要 1 名运动员符合所选年龄组");
            }
            return;
        }

        for (var entry : birthdates.entrySet()) {
            LocalDate birthdate = entry.getValue();
            if (!range.contains(birthdate)) {
                throw new IllegalArgumentException("所选运动员年龄不符合组别要求：" + entry.getKey().getName());
            }
        }
    }

    private static String normalizeAgePolicy(Contest contest) {
        if (contest == null || contest.getAgePolicy() == null || contest.getAgePolicy().isBlank()) {
            return "strict";
        }
        return contest.getAgePolicy().trim();
    }

    public static List<ContestGroupItem> validateItem(
            String signupType,
            List<Athlete> athletes,
            ContestGroup contestGroup,
            Contest contest,
            String itemName,
            List<ContestGroupItem> configuredItems
    ) {
        if (configuredItems != null && !configuredItems.isEmpty()) {
            List<ContestGroupItem> matchedItems = matchItems(signupType, athletes, contestGroup, contest, itemName, configuredItems);
            if (matchedItems.isEmpty()) {
                if (configuredItems.stream().noneMatch(item -> containsConfiguredItem(item.getItemName(), itemName)))
                    throw new IllegalArgumentException("所选组别没有该级别或单项，请重新选择");
                throw new IllegalArgumentException("所选级别不支持当前报名类型或成员性别");
            }
            if ("team".equals(signupType) && matchedItems.stream().noneMatch(item -> TeamMemberRules.isSatisfied(item, athletes))) {
                String ruleText = matchedItems.stream()
                        .map(TeamMemberRules::describe)
                        .filter(text -> text != null && !text.isBlank())
                        .findFirst()
                        .orElse("请检查团队人数和男女人数");
                throw new IllegalArgumentException("团队报名人数不符合该级别规则：" + ruleText);
            }
            return matchedItems;
        }

        if (!"individual".equals(signupType)) {
            throw new IllegalArgumentException("团队/混双报名需要先导入对应的项目级别配置");
        }

        Athlete athlete = athletes.get(0);
        String legacyItems = "女".equals(athlete.getGender()) ? contestGroup.getFemaleItems() : contestGroup.getMaleItems();
        if (!containsConfiguredItem(legacyItems, itemName)) {
            throw new IllegalArgumentException("所选级别不支持该运动员性别");
        }
        return List.of();
    }

    private static List<ContestGroupItem> matchItems(String signupType, List<Athlete> athletes,
                                                     ContestGroup contestGroup, Contest contest, String itemName,
                                                     List<ContestGroupItem> configuredItems) {
        Set<String> genderScopes = getAllowedGenderScopes(signupType, athletes, contestGroup, contest);
        return configuredItems.stream().filter(item ->
                signupType.equals(normalizeSignupType(item.getSignupType()))
                        && containsConfiguredItem(item.getItemName(), itemName)
                        && genderScopes.contains(normalizeGenderScope(item.getGenderScope()))
        ).toList();
    }

    private static Set<String> getAllowedGenderScopes(
            String signupType,
            List<Athlete> athletes,
            ContestGroup contestGroup,
            Contest contest
    ) {
        Set<String> scopes = new HashSet<>();
        if ("mixed".equals(signupType)) {
            scopes.add("all");
            scopes.add("mixed");
            return scopes;
        }

        boolean hasMale = athletes.stream().anyMatch(athlete -> "男".equals(athlete.getGender()));
        boolean hasFemale = athletes.stream().anyMatch(athlete -> "女".equals(athlete.getGender()));
        if ("team".equals(signupType) && isPoomsaeTeamGroup(contestGroup, contest)) {
            if (hasMale && hasFemale) {
                scopes.add("all");
            } else if (hasMale) {
                scopes.add("male");
            } else if (hasFemale) {
                scopes.add("female");
            }
            return scopes;
        }

        scopes.add("all");
        if (hasMale && !hasFemale) {
            scopes.add("male");
        } else if (hasFemale && !hasMale) {
            scopes.add("female");
        }
        return scopes;
    }

    private static boolean isPoomsaeTeamGroup(ContestGroup contestGroup, Contest contest) {
        if (contestGroup == null || contestGroup.getContestId() == null) {
            return false;
        }
        return contest != null && contest.getProjectCode() != null && contest.getProjectCode() == 11;
    }

    private static String normalizeGenderScope(String genderScope) {
        if (genderScope == null || genderScope.isBlank()) {
            return "all";
        }
        return genderScope.trim();
    }

    private static boolean containsConfiguredItem(String items, String itemName) {
        if (items == null || items.isBlank()) {
            return false;
        }
        for (String item : items.split("[,，、;；\\n\\r]+")) {
            if (itemName.equals(item.trim())) {
                return true;
            }
        }
        return false;
    }
}
