package com.example.signupbackend.service;

import com.example.signupbackend.entity.DashboardOverviewVO;
import com.example.signupbackend.entity.DashboardOverviewVO.Stats;
import com.example.signupbackend.entity.DashboardOverviewVO.TrendPoint;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.DashboardMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DashboardService {
    private final DashboardMapper dashboardMapper;

    public DashboardService(DashboardMapper dashboardMapper) {
        this.dashboardMapper = dashboardMapper;
    }

    public DashboardOverviewVO getOverview(User user) {
        boolean organizer = "organizer".equals(user.getRole());
        Long organizerId = organizer ? user.getId() : null;

        DashboardOverviewVO overview = new DashboardOverviewVO();
        overview.setRole(user.getRole());
        overview.setGeneratedAt(LocalDateTime.now());

        Stats stats = organizer
                ? dashboardMapper.findOrganizerStats(organizerId)
                : dashboardMapper.findAdminStats();
        overview.setSummary(stats == null ? new Stats() : stats);
        overview.setFocusEvents(defaultList(dashboardMapper.findFocusEvents(organizerId)));
        overview.setRecentActivities(defaultList(dashboardMapper.findRecentActivities(organizerId)));

        Map<LocalDate, TrendPoint> pointsByDay = defaultList(dashboardMapper.findSignupTrend(organizerId))
                .stream()
                .collect(Collectors.toMap(TrendPoint::getDay, Function.identity()));
        LocalDate today = LocalDate.now();
        for (int offset = 6; offset >= 0; offset--) {
            LocalDate day = today.minusDays(offset);
            TrendPoint point = pointsByDay.get(day);
            overview.getSignupTrend().add(point == null ? new TrendPoint(day, 0) : point);
        }

        return overview;
    }

    private static <T> List<T> defaultList(List<T> values) {
        return values == null ? Collections.emptyList() : values;
    }
}
