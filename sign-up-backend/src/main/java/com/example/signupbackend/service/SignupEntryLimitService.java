package com.example.signupbackend.service;

import com.example.signupbackend.mapper.SignupEntryLimitMapper;
import org.springframework.stereotype.Service;

@Service
public class SignupEntryLimitService {
    private final SignupEntryLimitMapper mapper;

    public SignupEntryLimitService(SignupEntryLimitMapper mapper) {
        this.mapper = mapper;
    }

    public void validateProjects(Long eventId, Long unitId) {
        var project = mapper.findProjectViolation(eventId, unitId);
        if (project != null) {
            throw new IllegalArgumentException("%s每单位最多可报 %d 名运动员（兼项只计一次）".formatted(
                    project.groupName(), project.maximum()));
        }
        var delegation = mapper.findDelegationViolation(eventId, unitId);
        if (delegation != null)
            throw new IllegalArgumentException("%s每支代表队最多可报 %d 名运动员（兼项只计一次）".formatted(
                    delegation.groupName(), delegation.maximum()));
        String conflict = mapper.findExclusiveViolation(eventId, unitId);
        if (conflict != null) throw new IllegalArgumentException("同一运动员不得兼报：" + conflict);
        String duplicate = mapper.findDuplicateProject(eventId, unitId);
        if (duplicate != null) throw new IllegalArgumentException(duplicate + "存在重复报名，请检查兼项设置和单项");
    }

    // Call after writing the effective roster while still holding the event or event/unit lock.
    public void validate(Long eventId, Long unitId) {
        validateProjects(eventId, unitId);
        var individual = mapper.findIndividualViolation(eventId, unitId);
        if (individual != null) {
            throw new IllegalArgumentException("%s%s %s：每单位最多可报 %d 名运动员".formatted(
                    individual.gender(), individual.groupName(), individual.itemName(), individual.maximum()));
        }
        var team = mapper.findTeamViolation(eventId, unitId);
        if (team != null) {
            throw new IllegalArgumentException("%s%s团体：每单位最多可报 %d 支队伍".formatted(
                    team.gender(), team.groupName(), team.maximum()));
        }
    }
}
