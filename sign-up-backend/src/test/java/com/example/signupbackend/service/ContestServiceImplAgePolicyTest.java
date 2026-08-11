package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ProjectCatalogItem;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.service.impl.ContestServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContestServiceImplAgePolicyTest {
    @Mock private ContestMapper contestMapper;
    @Mock private ContestGroupMapper contestGroupMapper;
    @Mock private SignupDetailMapper signupDetailMapper;
    @Mock private ProjectCatalogService projectCatalogService;
    @InjectMocks private ContestServiceImpl contestService;

    @Test
    void individualProjectCannotEnableYoungerWithAnchor() {
        Contest contest = contest(8, "allow_younger_with_anchor");
        when(projectCatalogService.requireByCode(8))
                .thenReturn(new ProjectCatalogItem(8, "跆拳道品势(个人)", List.of("individual")));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> contestService.createContest(contest)
        );

        assertEquals("低龄跨高年龄组规则仅适用于团体或混双项目", error.getMessage());
    }

    private Contest contest(int projectCode, String agePolicy) {
        Contest contest = new Contest();
        contest.setEventId(15L);
        contest.setProjectCode(projectCode);
        contest.setAgePolicy(agePolicy);
        return contest;
    }
}
