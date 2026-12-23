package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.service.impl.SignupServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SignupServiceImplAgePolicyTest {
    private final SignupServiceImpl signupService = new SignupServiceImpl();

    @BeforeEach
    void configureBirthdateOverride() {
        SignupBirthdateOverride overrides = new SignupBirthdateOverride();
        overrides.setEventId(49L);
        overrides.setAthletes(Map.of(
                2266L, new SignupBirthdateOverride.AthleteBirthdate(203L, LocalDate.parse("2013-11-21")),
                2317L, new SignupBirthdateOverride.AthleteBirthdate(205L, LocalDate.parse("2011-09-02"))));
        ReflectionTestUtils.setField(signupService, "signupBirthdateOverride", overrides);
    }

    @Test
    void acceptsSecondAthleteInTheFirstAgeGroup() {
        ContestGroup group = group("2011-09-01 至 2013-08-31");
        group.setEventId(49L);
        Athlete athlete = athlete("运动员", "2011-03-12");
        athlete.setId(2317L);
        athlete.setUnitId(205L);

        assertDoesNotThrow(() -> validate(contest("strict"), group, List.of(athlete), "individual"));
        assertDoesNotThrow(() -> validate(contest("strict"), group,
                List.of(athlete, athlete("队友", "2012-01-01")), "team"));
        assertEquals(LocalDate.parse("2011-03-12"), athlete.getBirthdate());
    }

    @Test
    void acceptsConfiguredBirthdateForTheAthleteInTheEvent() {
        ContestGroup group = group("2013-09-01 至 2015-08-31");
        group.setEventId(49L);
        Athlete athlete = athlete("运动员", "2010-12-18");
        athlete.setId(2266L);
        athlete.setUnitId(203L);

        assertDoesNotThrow(() -> validate(contest("strict"), group, List.of(athlete), "individual"));
        assertDoesNotThrow(() -> validate(contest("strict"), group,
                List.of(athlete, athlete("队友", "2014-05-01")), "team"));
        assertEquals(LocalDate.parse("2010-12-18"), athlete.getBirthdate());

        group.setEventId(50L);
        assertThrows(IllegalArgumentException.class, () -> validate(contest("strict"), group, List.of(athlete), "individual"));

        group.setEventId(49L);
        athlete.setUnitId(204L);
        assertThrows(IllegalArgumentException.class, () -> validate(contest("strict"), group, List.of(athlete), "individual"));

        athlete.setUnitId(203L);
        athlete.setId(2267L);
        assertThrows(IllegalArgumentException.class, () -> validate(contest("strict"), group, List.of(athlete), "individual"));
    }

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
