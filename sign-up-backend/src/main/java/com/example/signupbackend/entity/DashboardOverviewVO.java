package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class DashboardOverviewVO {
    private String role;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime generatedAt;

    private Stats summary = new Stats();
    private List<EventCard> focusEvents = new ArrayList<>();
    private List<TrendPoint> signupTrend = new ArrayList<>();
    private List<Activity> recentActivities = new ArrayList<>();

    @Data
    public static class Stats {
        private long totalEvents;
        private long totalUsers;
        private long totalUnits;
        private long totalSignups;
        private long approvedEvents;
        private long pendingEvents;
        private long rejectedEvents;
        private long pendingSignups;
        private long signupsThisWeek;
        private long registrationOpenEvents;
        private long upcomingEvents;
        private long runningEvents;
        private long endedEvents;
        private long closingSoonEvents;
    }

    @Data
    public static class EventCard {
        private Long id;
        private String name;
        private String location;
        private String status;
        private String auditStatus;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime signupStart;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime signupEnd;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime gameStart;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime gameEnd;

        private long totalSignups;
        private long pendingSignups;
        private long unitCount;
    }

    @Data
    public static class TrendPoint {
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate day;
        private long total;

        public TrendPoint() {
        }

        public TrendPoint(LocalDate day, long total) {
            this.day = day;
            this.total = total;
        }
    }

    @Data
    public static class Activity {
        private Long id;
        private String eventName;
        private String unitName;
        private String status;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime createdAt;
    }
}
