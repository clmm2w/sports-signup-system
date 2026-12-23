package com.example.signupbackend.service;

import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.service.impl.ContestGroupServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class ContestGroupServiceImplYearRangeTest {
    @Mock private ContestGroupMapper contestGroupMapper;
    @Mock private SignupDetailMapper signupDetailMapper;
    @InjectMocks private ContestGroupServiceImpl contestGroupService;

    @Test
    void normalizesValidYearRangeBeforeSaving() {
        ContestGroup group = group("2019-1-1 至 2099-12-31");

        contestGroupService.createContestGroup(group);

        ArgumentCaptor<ContestGroup> captor = ArgumentCaptor.forClass(ContestGroup.class);
        verify(contestGroupMapper).insert(captor.capture());
        assertEquals("2019-01-01 至 2099-12-31", captor.getValue().getYears());
    }

    @Test
    void rejectsMalformedYearRange() {
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> contestGroupService.createContestGroup(group("2019-01-01"))
        );

        assertEquals("出生日期范围格式不正确", error.getMessage());
    }

    @Test
    void preservesExplicitUnrestrictedGroup() {
        ContestGroup group = group("-");

        contestGroupService.createContestGroup(group);

        assertEquals("-", group.getYears());
    }

    @Test
    void invalidLaterGroupDoesNotPartiallySaveBatch() {
        ContestGroup valid = group("2019-1-1 至 2099-12-31");
        ContestGroup invalid = group("not a date range");
        assertThrows(IllegalArgumentException.class,
                () -> contestGroupService.createBatch(java.util.List.of(valid, invalid)));
        verify(contestGroupMapper, never()).insert(any());
    }

    private ContestGroup group(String years) {
        ContestGroup group = new ContestGroup();
        group.setContestId(71L);
        group.setName("测试组");
        group.setYears(years);
        return group;
    }
}
