package com.example.signupbackend.utils;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.ContestGroupItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamMemberRulesTest {
    @Test
    void acceptsTeamCombatTwoMaleOneOrTwoFemale() {
        ContestGroupItem item = rule(3, 4, 2, 2, 1, 2);

        assertTrue(TeamMemberRules.isSatisfied(item, athletes("男", "男", "女")));
        assertTrue(TeamMemberRules.isSatisfied(item, athletes("男", "男", "女", "女")));
        assertFalse(TeamMemberRules.isSatisfied(item, athletes("男", "女", "女")));
        assertFalse(TeamMemberRules.isSatisfied(item, athletes("男", "男", "男", "女")));
        assertFalse(TeamMemberRules.isSatisfied(item, athletes("男", "男", "女", "女", "女")));
    }

    @Test
    void acceptsSameGenderPoomsaeTeam() {
        ContestGroupItem maleTeam = rule(3, 3, 3, 3, 0, 0);
        ContestGroupItem femaleTeam = rule(3, 3, 0, 0, 3, 3);
        ContestGroupItem mixedTeam = rule(3, 3, null, null, null, null);

        assertTrue(TeamMemberRules.isSatisfied(maleTeam, athletes("男", "男", "男")));
        assertFalse(TeamMemberRules.isSatisfied(maleTeam, athletes("男", "男", "女")));
        assertTrue(TeamMemberRules.isSatisfied(femaleTeam, athletes("女", "女", "女")));
        assertTrue(TeamMemberRules.isSatisfied(mixedTeam, athletes("男", "女", "女")));
    }

    @Test
    void emptyRuleKeepsLegacyTeamBehaviorOpen() {
        ContestGroupItem item = new ContestGroupItem();

        assertTrue(TeamMemberRules.isSatisfied(item, athletes("男", "男")));
        assertEquals("", TeamMemberRules.describe(item));
    }

    @Test
    void rejectsImpossibleDefinitions() {
        assertThrows(IllegalArgumentException.class, () -> TeamMemberRules.validateDefinition(rule(4, 3, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> TeamMemberRules.validateDefinition(rule(3, 3, 2, null, 2, null)));
        assertThrows(IllegalArgumentException.class, () -> TeamMemberRules.validateDefinition(rule(4, null, null, 1, null, 1)));
        assertThrows(IllegalArgumentException.class, () -> TeamMemberRules.validateDefinition(rule(null, null, -1, null, null, null)));
        assertDoesNotThrow(() -> TeamMemberRules.validateDefinition(rule(3, 4, 2, 2, 1, 2)));
    }

    private static ContestGroupItem rule(Integer minMembers, Integer maxMembers, Integer minMale, Integer maxMale, Integer minFemale, Integer maxFemale) {
        ContestGroupItem item = new ContestGroupItem();
        item.setMinMembers(minMembers);
        item.setMaxMembers(maxMembers);
        item.setMinMale(minMale);
        item.setMaxMale(maxMale);
        item.setMinFemale(minFemale);
        item.setMaxFemale(maxFemale);
        return item;
    }

    private static List<Athlete> athletes(String... genders) {
        return java.util.Arrays.stream(genders).map(gender -> {
            Athlete athlete = new Athlete();
            athlete.setGender(gender);
            return athlete;
        }).toList();
    }
}
