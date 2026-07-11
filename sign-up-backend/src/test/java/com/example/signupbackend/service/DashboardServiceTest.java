package com.example.signupbackend.service;

import com.example.signupbackend.entity.DashboardOverviewVO;
import com.example.signupbackend.entity.DashboardOverviewVO.Stats;
import com.example.signupbackend.entity.DashboardOverviewVO.TrendPoint;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.DashboardMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {
    @Mock
    private DashboardMapper dashboardMapper;

    @InjectMocks
    private DashboardService dashboardService;

    @Test
    void adminOverviewUsesGlobalAggregatesAndFillsSevenDayTrend() {
        User admin = user(1L, "admin");
        Stats stats = new Stats();
        stats.setTotalEvents(12);
        LocalDate yesterday = LocalDate.now().minusDays(1);

        when(dashboardMapper.findAdminStats()).thenReturn(stats);
        when(dashboardMapper.findFocusEvents(null)).thenReturn(Collections.emptyList());
        when(dashboardMapper.findRecentActivities(null)).thenReturn(Collections.emptyList());
        when(dashboardMapper.findSignupTrend(null)).thenReturn(List.of(new TrendPoint(yesterday, 3)));

        DashboardOverviewVO overview = dashboardService.getOverview(admin);

        assertEquals("admin", overview.getRole());
        assertEquals(12, overview.getSummary().getTotalEvents());
        assertEquals(7, overview.getSignupTrend().size());
        assertEquals(3, overview.getSignupTrend().stream()
                .filter(point -> yesterday.equals(point.getDay()))
                .findFirst()
                .orElseThrow()
                .getTotal());
        assertNotNull(overview.getGeneratedAt());
        verify(dashboardMapper, never()).findOrganizerStats(admin.getId());
    }

    @Test
    void organizerOverviewScopesEveryDetailQueryToOrganizerId() {
        User organizer = user(27L, "organizer");
        Stats stats = new Stats();
        stats.setTotalEvents(4);

        when(dashboardMapper.findOrganizerStats(27L)).thenReturn(stats);
        when(dashboardMapper.findFocusEvents(27L)).thenReturn(Collections.emptyList());
        when(dashboardMapper.findRecentActivities(27L)).thenReturn(Collections.emptyList());
        when(dashboardMapper.findSignupTrend(27L)).thenReturn(Collections.emptyList());

        DashboardOverviewVO overview = dashboardService.getOverview(organizer);

        assertEquals("organizer", overview.getRole());
        assertEquals(4, overview.getSummary().getTotalEvents());
        assertEquals(7, overview.getSignupTrend().size());
        verify(dashboardMapper).findFocusEvents(27L);
        verify(dashboardMapper).findRecentActivities(27L);
        verify(dashboardMapper).findSignupTrend(27L);
        verify(dashboardMapper, never()).findAdminStats();
    }

    private static User user(Long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        return user;
    }
}
