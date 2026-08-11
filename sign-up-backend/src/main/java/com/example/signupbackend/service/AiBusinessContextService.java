package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiAction;
import com.example.signupbackend.entity.AiChatRequest;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AiBusinessContextService {
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Set<String> EDITABLE_SIGNUP_STATUSES =
            Set.of("draft", "pending", "approved", "rejected", "withdrawn");

    private final EventService eventService;
    private final SignupMapper signupMapper;
    private final EventUnitParticipationMapper participationMapper;

    public AiBusinessContextService(
            EventService eventService,
            SignupMapper signupMapper,
            EventUnitParticipationMapper participationMapper
    ) {
        this.eventService = eventService;
        this.signupMapper = signupMapper;
        this.participationMapper = participationMapper;
    }

    public BusinessContext build(AiChatRequest request, User user) {
        List<String> facts = new ArrayList<>();
        List<String> summaries = new ArrayList<>();
        List<AiAction> actions = new ArrayList<>();
        String role = safe(user.getRole());
        String userType = safe(user.getUserType());
        boolean unitAdmin = isUnitAdmin(user);

        facts.add("当前账号角色：" + roleLabel(role, userType));
        facts.add("当前页面：" + safePath(request.getCurrentPath()));
        if ("user".equals(role)) {
            facts.add("是否已绑定单位：" + (user.getUnitId() == null ? "否" : "是"));
            facts.add("是否为单位管理员：" + (unitAdmin ? "是" : "否"));
            if (user.getUnitId() == null) {
                summaries.add("当前账号尚未绑定已审核通过的单位，需要先完成单位创建或绑定。");
                actions.add(action("处理单位信息", "/profile"));
            } else if (!unitAdmin) {
                summaries.add("当前账号不是单位管理员，不能维护单位运动员或提交单位报名。");
            }
        }

        Event event = request.getEventId() == null ? null : eventService.findById(request.getEventId());
        Signup signup = null;
        EventUnitParticipation participation = null;
        if (event != null) {
            facts.add("当前赛事：" + event.getName());
            facts.add("赛事审核状态：" + safe(event.getAuditStatus()));
            facts.add("报名开始时间：" + format(event.getSignupStart()));
            facts.add("报名截止时间：" + format(event.getSignupEnd()));

            RegistrationPhase phase = registrationPhase(event, LocalDateTime.now());
            facts.add("当前报名阶段：" + phase.label());
            if (phase.reason() != null) {
                summaries.add(phase.reason());
            }

            if (unitAdmin) {
                signup = signupMapper.findByEventIdAndUnitId(event.getId(), user.getUnitId());
                participation = participationMapper.findByEventAndUnit(event.getId(), user.getUnitId());
                String participationStatus = participation == null ? "未确认" : safe(participation.getStatus());
                facts.add("本单位确认参赛状态：" + participationStatus);
                facts.add("本单位报名状态：" + (signup == null ? "尚无报名记录" : signupStatusLabel(signup.getStatus())));

                if (participation == null || !"confirmed".equals(participation.getStatus())) {
                    summaries.add("本单位尚未确认参加当前赛事，需要先在赛事详情点击“确认参加”。");
                    actions.add(action("前往确认参加", "/events/" + event.getId()));
                }

                if (signup != null) {
                    if (EDITABLE_SIGNUP_STATUSES.contains(safe(signup.getStatus()))) {
                        boolean withinWindow = phase == RegistrationPhase.OPEN;
                        facts.add("当前报名是否可修改：" + (withinWindow ? "是" : "状态允许编辑，但当前不在报名时间内"));
                        if (withinWindow) {
                            summaries.add("approved".equals(signup.getStatus())
                                    ? "当前报名已审核通过，仍可修改；重新提交后会回到待审核状态。"
                                    : "当前报名状态允许编辑，可以进入赛事页面修改后重新提交。");
                            actions.add(action(
                                    "修改当前报名",
                                    "/events/" + event.getId(),
                                    Map.of("resubmitSignup", "1")
                            ));
                        }
                    } else {
                        facts.add("当前报名是否可修改：否，当前状态不支持重新编辑");
                    }
                } else if (canStartSignup(event, phase, user, participation)) {
                    summaries.add("当前赛事正在报名，本单位已满足进入报名流程的基础条件。");
                    actions.add(action(
                            "开始赛事报名",
                            "/events/" + event.getId(),
                            Map.of("startSignup", "1")
                    ));
                }
            }
        } else if (request.getEventId() != null) {
            facts.add("当前赛事：未找到或已删除");
            summaries.add("没有找到当前页面对应的赛事，请返回赛事列表重新进入。");
        }

        return new BusinessContext(
                String.join("\n", facts.stream().map(item -> "- " + item).toList()),
                String.join("", summaries),
                deduplicateActions(actions),
                event,
                signup
        );
    }

    private boolean canStartSignup(
            Event event,
            RegistrationPhase phase,
            User user,
            EventUnitParticipation participation
    ) {
        return event != null
                && phase == RegistrationPhase.OPEN
                && "approved".equals(event.getAuditStatus())
                && isUnitAdmin(user)
                && participation != null
                && "confirmed".equals(participation.getStatus());
    }

    private RegistrationPhase registrationPhase(Event event, LocalDateTime now) {
        if (!"approved".equals(event.getAuditStatus())) {
            return RegistrationPhase.NOT_APPROVED;
        }
        if (event.getSignupStart() != null && now.isBefore(event.getSignupStart())) {
            return RegistrationPhase.NOT_STARTED;
        }
        if (event.getSignupEnd() != null && now.isAfter(event.getSignupEnd())) {
            return RegistrationPhase.ENDED;
        }
        return RegistrationPhase.OPEN;
    }

    private boolean isUnitAdmin(User user) {
        return user != null
                && "user".equals(user.getRole())
                && user.getUnitId() != null
                && (user.getUserType() == null || "unit_admin".equals(user.getUserType()));
    }

    private String roleLabel(String role, String userType) {
        if ("admin".equals(role)) {
            return "系统管理员";
        }
        if ("organizer".equals(role)) {
            return "赛事主办方";
        }
        if ("unit_applicant".equals(userType)) {
            return "单位申请账号（审核中）";
        }
        if ("unit_admin".equals(userType) || userType.isBlank()) {
            return "报名单位管理员";
        }
        return "普通用户";
    }

    private String signupStatusLabel(String status) {
        return switch (safe(status)) {
            case "draft" -> "草稿";
            case "pending" -> "待审核";
            case "approved" -> "审核通过";
            case "rejected" -> "已驳回";
            case "withdrawn" -> "已撤回";
            default -> safe(status);
        };
    }

    private String format(LocalDateTime value) {
        return value == null ? "未设置" : value.format(DATE_TIME_FORMATTER);
    }

    private String safePath(String path) {
        String value = safe(path);
        if (value.isBlank()) {
            return "未知页面";
        }
        return value.length() > 200 ? value.substring(0, 200) : value;
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private AiAction action(String label, String route) {
        return action(label, route, Map.of());
    }

    private AiAction action(String label, String route, Map<String, String> query) {
        return new AiAction(label, route, new LinkedHashMap<>(query));
    }

    private List<AiAction> deduplicateActions(List<AiAction> actions) {
        Map<String, AiAction> unique = new LinkedHashMap<>();
        for (AiAction action : actions) {
            unique.putIfAbsent(action.getRoute() + "|" + action.getQuery(), action);
        }
        return List.copyOf(unique.values());
    }

    public record BusinessContext(
            String promptText,
            String deterministicSummary,
            List<AiAction> actions,
            Event event,
            Signup signup
    ) {
    }

    private enum RegistrationPhase {
        NOT_APPROVED("赛事尚未审核通过", "当前赛事尚未审核通过，暂时不能报名。"),
        NOT_STARTED("报名尚未开始", "当前赛事报名尚未开始。"),
        OPEN("报名开放", null),
        ENDED("报名已截止", "当前赛事报名已经截止。");

        private final String label;
        private final String reason;

        RegistrationPhase(String label, String reason) {
            this.label = label;
            this.reason = reason;
        }

        public String label() {
            return label;
        }

        public String reason() {
            return reason;
        }
    }
}
