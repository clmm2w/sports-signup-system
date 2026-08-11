package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.service.impl.SignupServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SignupServiceImplAgePolicyTest {
    private final SignupServiceImpl signupService = new SignupServiceImpl();

    @Test
    void individualSignupRemainsStrictWhenLegacyContestPolicyAllowsYounger() {
        Contest contest = contest("allow_younger_with_anchor");
        ContestGroup group = group("2014-01-01 至 2015-12-31");

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> validate(contest, group, List.of(athlete("低龄运动员", "2016-02-01")), "individual")
        );

        assertEquals("所选运动员年龄不符合组别要求：低龄运动员", error.getMessage());
    }

    @Test
    void teamSignupAllowsYoungerMemberWhenAnchorExists() {
        Contest contest = contest("allow_younger_with_anchor");
        ContestGroup group = group("2014-01-01 至 2015-12-31");

        assertDoesNotThrow(() -> validate(contest, group, List.of(
                athlete("锚点运动员", "2014-02-01"),
                athlete("低龄运动员", "2016-02-01")
        ), "team"));
    }

    @Test
    void malformedRangeIsBlockedButExplicitUnrestrictedRangeIsAllowed() {
        Contest contest = contest("strict");

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> validate(contest, group("2014-01-01"), List.of(athlete("甲", "2014-02-01")), "individual")
        );
        assertEquals("组别年龄范围配置不完整，请联系赛事方：测试组", error.getMessage());

        assertDoesNotThrow(() -> validate(
                contest,
                group("-"),
                List.of(athlete("甲", "2014-02-01")),
                "individual"
        ));
    }

    private void validate(Contest contest, ContestGroup group, List<Athlete> athletes, String signupType) {
        ReflectionTestUtils.invokeMethod(
                signupService,
                "validateContestGroupAgePolicy",
                contest,
                group,
                athletes,
                signupType
        );
    }

    private Contest contest(String agePolicy) {
        Contest contest = new Contest();
        contest.setAgePolicy(agePolicy);
        return contest;
    }

    private ContestGroup group(String years) {
        ContestGroup group = new ContestGroup();
        group.setName("测试组");
        group.setYears(years);
        return group;
    }

    private Athlete athlete(String name, String birthdate) {
        Athlete athlete = new Athlete();
        athlete.setName(name);
        athlete.setBirthdate(LocalDate.parse(birthdate));
        return athlete;
    }
}
