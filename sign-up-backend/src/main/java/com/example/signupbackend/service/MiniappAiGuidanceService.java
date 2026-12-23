package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class MiniappAiGuidanceService {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ZoneId REGISTRATION_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> SUBMITTED = Set.of("pending", "approved");
    private static final Set<String> EDITABLE = Set.of("draft", "pending", "approved", "rejected", "withdrawn");
    private static final Set<String> WITHDRAWABLE = Set.of("pending", "approved", "rejected");
    private static final Pattern STATUS_QUESTION = Pattern.compile(
            "报名.{0,6}(进度|记录|状态|结果|怎么样|如何了|到哪|成功|了吗)|"
                    + "审核.{0,6}(进度|意见|原因|结果|通过|了吗|什么|多久|时候|到哪|了没|完了吗)|"
                    + "提交.{0,8}(了[吗没]|过了没|成功|结果|记录)|待审核|审核中|已通过|没通过|未通过|通过了吗|驳回|退回|报上|报成|报了[吗没]|有记录吗");

    private static final String LOGIN = "已有网页报名系统账号可用原账号和密码登录。忘记密码时，在登录页用手机号和短信验证码重置。新建单位请选择注册中的“单位管理员”，创建成功后登录。";
    private static final String FLOW = "单位管理员在赛事详情确认参赛。报名开放后，依次选随队人员（可选）、运动员和参赛项目，再点“核对名单”，确认后点“提交审核”。";
    private static final String STAFF = "在“随队人员”选教练、领队或工作人员，这一步可跳过。人员未录入时，先点“随队名册”添加，再回报名页勾选。";
    private static final String ATHLETES = "在“运动员”勾选参赛人员。名单为空时，打开“运动员名册”新增或批量导入。遇到“完善资料”提示，先补全该运动员资料。";
    private static final String IMPORT = "进入“我的 → 单位名册”，在运动员页点“批量导入 → 下载模板”。填好后把表格发到微信会话，再点“批量导入 → 选择表格导入”，从会话里选择文件，核对人数后确认。";
    private static final String ELIGIBILITY = "在“参赛项目”先选个人、混双或团体，再选择运动员，查看项目下方的不可选提示。按提示核对运动员资料、年龄、性别、组别、人数或限报规则。";
    private static final String REVIEW = "在“核对提交”查看随队人员和报名清单。若有校验提示，点对应条目旁的“去修改”，修正后回到本页点“提交审核”。";
    private static final String CONFLICT = "名单有更新时，点“加载最新名单”查看当前版本。本次修改会保留在备份中，加载后请核对名单再继续。";
    private static final String VERIFY_SUBMISSION = "请从赛事详情或“我的 → 单位报名记录”刷新，核对状态和名单。修改后提交时，旧报名也可能仍显示待审核，需核对名单是否已更新。";

    private final EventService eventService;
    private final SignupService signupService;
    private final SignupMapper signupMapper;
    private final EventUnitParticipationMapper participationMapper;
    private final UnitMapper unitMapper;
    private final Clock clock;

    @Autowired
    public MiniappAiGuidanceService(EventService eventService, SignupService signupService, SignupMapper signupMapper,
                                    EventUnitParticipationMapper participationMapper, UnitMapper unitMapper) {
        this(eventService, signupService, signupMapper, participationMapper, unitMapper, Clock.system(REGISTRATION_ZONE));
    }

    MiniappAiGuidanceService(EventService eventService, SignupService signupService, SignupMapper signupMapper,
                             EventUnitParticipationMapper participationMapper, UnitMapper unitMapper, Clock clock) {
        this.eventService = eventService;
        this.signupService = signupService;
        this.signupMapper = signupMapper;
        this.participationMapper = participationMapper;
        this.unitMapper = unitMapper;
        this.clock = clock;
    }

    public Guidance build(MiniappAiChatRequest request, User user, String sanitizedMessage) {
        String question = Objects.toString(sanitizedMessage, "");
        Long eventId = request.getEventId();
        Long signupId = request.getSignupId();
        boolean unitAdmin = ResourceAccessPolicy.isUnitAdmin(user) && unitMapper.findById(user.getUnitId()) != null;
        Signup requestedRecord = null;
        if (signupId != null) {
            if (!unitAdmin) return accountGuidance(user, false);
            requestedRecord = signupMapper.findById(signupId);
            if (!belongsToUnit(requestedRecord, user.getUnitId(), eventId)) {
                return direct("无法查看该报名记录。请从“我的 → 单位报名记录”打开本单位的报名。", action("RECORDS"));
            }
            eventId = requestedRecord.getEventId();
        }

        Event event = eventId == null ? null : eventService.findById(eventId);
        if (eventId != null && (event == null || !"approved".equals(event.getAuditStatus()))) {
            return direct("这场赛事暂不可查看。请返回赛事列表选择已公开的赛事。", action("EVENTS"));
        }
        if (event != null && "SPORTS_MEET".equals(event.getRegistrationMode())) {
            return direct("报名助手目前支持常规赛事。运动会请按赛事详情中的报名提示操作。", action("EVENTS"));
        }
        if (contains(question, "忘记密码", "重置密码", "收不到验证码", "短信验证码", "怎么登录", "如何登录", "网页登录", "手机号登录", "已有账号", "注册", "创建单位")) {
            return direct(LOGIN);
        }
        if (contains(question, "规程", "简章", "赛事规则", "竞赛规则", "报名规则")) {
            if (event == null) return selectEvent("请先打开对应赛事详情，再查看这场赛事的规程。");
            return event.hasRegulation()
                    ? direct("在赛事详情点“赛事规程”，可打开主办方提供的文件。", eventAction("REGULATION", event))
                    : direct("这场赛事暂未提供在线规程，请查看赛事详情中的信息。", eventAction("EVENT_SIGNUP", event));
        }
        RegistrationIntent intent = registrationIntent(question);
        if (intent == RegistrationIntent.NONE && contains(question, "截止", "什么时候开始", "何时开始", "报名开始", "报名时间", "报名开放", "报名到几号", "报名结束")) {
            return event == null ? selectEvent("请先打开对应赛事详情，查询这场赛事的报名时间。")
                    : direct(period(event).answer(), eventAction("EVENT_SIGNUP", event));
        }
        if (intent == RegistrationIntent.NONE && contains(question, "联系主办方", "联系方式", "联系赛事方", "主办方电话")) {
            if (event == null) return selectEvent("请先打开对应赛事详情，查看主办方公示的联系方式。");
            return event.getContact() == null || event.getContact().isBlank()
                    ? direct("当前赛事暂未公示联系方式。参赛安排可先请单位管理员协助确认。")
                    : direct("请在赛事详情的“赛事信息”中查看主办方公示的联系方式。");
        }
        if (contains(question, "个人能报名", "个人可以报名", "个人报名吗", "个人报名", "运动员能报名", "自己能报名", "自己可以报名", "自己报名吗")) {
            return direct("本小程序由单位管理员统一报名。运动员可在“我的 → 我的档案”完善资料，再联系单位管理员提交。单位管理员在报名表中可为运动员填写个人项目。");
        }
        if (!unitAdmin || contains(question, "切换账号", "切换账户")) {
            return accountGuidance(user, unitAdmin);
        }

        boolean editor = event != null && "EDITOR".equals(request.getScene());
        Signup current = event != null && (intent != RegistrationIntent.NONE || editor)
                ? signupMapper.findByEventIdAndUnitId(event.getId(), user.getUnitId()) : null;
        boolean formattedSteps = editor && contains(question, "一步一步", "分步骤", "逐步", "逐条", "列步骤", "列出步骤", "操作清单", "详细说");
        boolean reviewQuestion = contains(question, "核对", "去修改", "校验", "提交审核", "提交按钮");
        boolean editorNavigation = editor && (reviewQuestion || contains(question, "找不到人", "为什么选不了项目", "怎么解决", "这一步", "当前步骤", "怎么继续", "下一步"));
        boolean historical = requestedRecord != null && (current == null || !Objects.equals(current.getId(), requestedRecord.getId()));
        if (historical && (intent != RegistrationIntent.NONE || editorNavigation)) {
            return direct("这份历史报名的状态是“%s”，可以查看记录。请从单位报名记录打开当前报名办理后续操作。"
                    .formatted(statusLabel(requestedRecord)), recordAction(event, requestedRecord), action("RECORDS"));
        }

        if (intent != RegistrationIntent.NONE) {
            if (event == null) return generalRegistrationGuidance(intent);
            return eventGuidance(loadRegistration(event, current, user), user, intent);
        }
        if (editorNavigation) {
            CurrentRegistration registration = loadRegistration(event, current, user);
            if ("SUBMIT_UNKNOWN".equals(request.getIssue())) return submissionGuidance(registration);
            Guidance blocker = editingBlocker(registration);
            if (blocker != null) return blocker;
            if (requestedRecord == null && current != null && SUBMITTED.contains(registration.status())) {
                return direct("本单位已有“%s”的报名。请先核对已提交的名单，再从当前报名记录继续修改。"
                        .formatted(statusLabel(current)), recordOrList(registration));
            }
            Guidance issue = editorIssue(request.getIssue(), request.getStep());
            if (issue != null) return issue;
        }

        if (contains(question, "批量导入", "导入", "表格", "模板", "excel", "Excel")) {
            return direct(IMPORT, action("ROSTER"));
        }
        if (contains(question, "随队", "领队", "教练", "工作人员")) return stepGuidance(formattedSteps, STAFF, action("STAFF_ROSTER"));
        if (contains(question, "项目", "组别", "级别", "混双", "限报", "资格")) return stepGuidance(formattedSteps, ELIGIBILITY);
        if (contains(question, "名单为空", "找不到运动员", "没有运动员", "添加运动员", "名册", "完善资料", "选不了运动员")) {
            return stepGuidance(formattedSteps, ATHLETES, action("ROSTER"));
        }
        if (reviewQuestion) return stepGuidance(formattedSteps, REVIEW);
        if (editor && (editorNavigation || formattedSteps || contains(question, "怎么办", "怎么操作"))) {
            if (historical) return direct("这份历史报名可以查看记录。请从单位报名记录打开当前报名办理后续操作。",
                    recordAction(event, requestedRecord), action("RECORDS"));
            if (!editorNavigation) {
                Guidance blocker = editingBlocker(loadRegistration(event, current, user));
                if (blocker != null) return blocker;
            }
            return editorGuidance(request.getStep(), formattedSteps);
        }
        return new Guidance("我可以帮你了解小程序的报名流程、单位名册和报名进度。你可以描述卡住的步骤，或打开对应赛事后再问。",
                List.of(action("EVENTS")), null, false);
    }

    private Guidance generalRegistrationGuidance(RegistrationIntent intent) {
        return switch (intent) {
            case START -> selectEvent(FLOW);
            case SUBMISSION_UNCERTAIN -> direct(VERIFY_SUBMISSION, action("RECORDS"));
            case CONFLICT -> direct("请在发生冲突的报名表查看提示。若显示“名单已有更新”，可点“加载最新名单”查看最新版本。", action("RECORDS"));
            default -> direct("请到“我的 → 单位报名记录”选择对应赛事，再查看状态或可办理的操作。", action("RECORDS"));
        };
    }

    private Guidance eventGuidance(CurrentRegistration registration, User user, RegistrationIntent intent) {
        Event event = registration.event();
        Signup current = registration.signup();
        Period period = registration.period();
        Action signup = eventAction("EVENT_SIGNUP", event);
        Action record = recordOrList(registration);
        String status = registration.status();
        boolean confirmed = registration.confirmed();

        if (intent == RegistrationIntent.CANCEL_PARTICIPATION) {
            if (!confirmed) return direct("本单位当前没有已确认的参赛记录。", signup);
            if (period.ended()) return direct(period.answer() + "报名截止后请联系赛事主办方处理取消参赛。", signup);
            if (SUBMITTED.contains(status)) return direct("本单位有“%s”的正式报名。请先核对报名记录，处理报名后可回赛事详情办理取消参赛。"
                    .formatted(statusLabel(current)), record);
            return direct("在赛事详情报名区点“取消参赛”。取消后，如果要继续填报，需要重新确认参赛。", signup);
        }

        if (intent == RegistrationIntent.WITHDRAW) {
            if (WITHDRAWABLE.contains(status)) {
                String impact = "approved".equals(status) ? "撤回会移出正式名单。" : "撤回后，本次报名将结束审核。";
                String after = period.editable() ? "报名开放期间，可以修改后重新提交。" : "当前不可重新提交，请先核对影响。";
                return direct("可在赛事详情报名区点“撤回报名”。" + impact + "已填报内容会保留。" + after, signup);
            }
            return direct("当前没有可撤回的报名。请先核对单位报名记录。", record);
        }

        if (intent == RegistrationIntent.CONFIRM) {
            if (confirmed && current != null && !"draft".equals(status)) {
                return direct("本单位已确认参赛，报名状态为“%s”。请打开报名记录核对名单。".formatted(statusLabel(current)), record);
            }
            if (confirmed) return direct("本单位已确认参赛，尚未正式提交报名。" + phaseNextStep(period, "填报名单后请点“提交审核”。"), signup);
            if (period.ended()) return direct(period.answer(), record);
            return direct("在赛事详情报名区域点“确认参赛”。确认后，等报名开放即可填报名单。", signup);
        }

        if (intent == RegistrationIntent.SUBMISSION_UNCERTAIN) return submissionGuidance(registration);
        if (intent == RegistrationIntent.CONFLICT) {
            Guidance blocker = editingBlocker(registration);
            return blocker == null ? direct(CONFLICT) : blocker;
        }
        if (intent == RegistrationIntent.CHANGE_AFTER_DEADLINE) {
            String deadline = period.ended() ? period.answer() : "报名截止后，小程序关闭报名修改。";
            return direct(deadline + "可以查看已有报名，确需调整请联系赛事主办方。", record);
        }

        if ("rejected".equals(status)) {
            String next = period.editable() && confirmed
                    ? "点“修改后重新提交”进入报名表，修正后点“提交审核”。"
                    : phaseNextStep(period, "修改前请先在赛事详情确认参赛。");
            return direct("本单位报名已驳回。请在报名记录里查看审核原因。" + next, record);
        }
        if ("withdrawn".equals(status)) {
            String next = period.editable() && confirmed ? "可在报名记录点“修改后重新提交”。"
                    : phaseNextStep(period, "重新提交前请先在赛事详情确认参赛。");
            return direct("本单位报名已撤回。" + next, record);
        }

        boolean editingQuestion = intent == RegistrationIntent.CHANGE || intent == RegistrationIntent.START;
        if (editingQuestion) {
            Guidance blocker = editingBlocker(registration);
            if (blocker != null) return blocker;
        }

        if (current == null || "draft".equals(status)) {
            boolean draft = "draft".equals(status) || signupService.getDraftSummaries(event.getId(), user).stream()
                    .anyMatch(summary -> "standard".equals(summary.kind()));
            String description = draft ? "本单位有已保存的报名草稿，尚未正式提交。" : "暂未查到本单位已提交的报名。";
            if (period.editable() && confirmed) {
                return direct(description + (draft ? "可在赛事详情点“继续报名”。" : "请在赛事详情点“开始报名”，填报后提交审核。"), signup);
            }
            if (!confirmed && !period.ended()) description += " 请先在赛事详情点“确认参赛”。";
            return direct(description + " " + period.answer(), signup);
        }

        if (editingQuestion && SUBMITTED.contains(status)) {
            return direct("当前报名状态为“%s”。打开报名记录后进入修改。保存修改草稿会保留原名单和状态。重新提交成功后，将替换原名单并进入待审核。"
                    .formatted(statusLabel(current)), record);
        }
        String description = "本单位当前报名状态为“%s”。".formatted(statusLabel(current));
        if (SUBMITTED.contains(status) && signupService.getDraftSummaries(event.getId(), user).stream()
                .anyMatch(summary -> "amendment".equals(summary.kind()) && !summary.stale()
                        && Objects.equals(summary.signupId(), current.getId()))) {
            description += " 已有修改草稿，提交后才会替换原名单。";
        }
        return direct(description + " 请打开报名记录核对名单和审核信息。", record);
    }

    private CurrentRegistration loadRegistration(Event event, Signup signup, User user) {
        EventUnitParticipation participation = participationMapper.findByEventAndUnit(event.getId(), user.getUnitId());
        return new CurrentRegistration(event, signup, participation != null && "confirmed".equals(participation.getStatus()), period(event));
    }

    private Guidance editorIssue(String issue, Integer step) {
        if (issue == null) return null;
        return switch (issue) {
            case "DRAFT_CONFLICT" -> direct(CONFLICT);
            case "ROSTER_EMPTY" -> Objects.equals(step, 2) ? direct(STAFF, action("STAFF_ROSTER"))
                    : direct(ATHLETES, action("ROSTER"));
            case "ELIGIBILITY" -> direct(ELIGIBILITY);
            case "REVIEW_INVALID" -> direct(REVIEW);
            default -> null;
        };
    }

    private Guidance submissionGuidance(CurrentRegistration registration) {
        String status = registration.signup() == null ? "当前暂未查到本单位的正式报名记录。"
                : "本单位当前报名状态为“%s”。".formatted(statusLabel(registration.signup()));
        Guidance blocker = editingBlocker(registration);
        String next = blocker == null ? "仍无法确认时，回原报名页按提示重试。"
                : blocker.answer() + "当前暂不能重新提交。仍无法确认时，请联系赛事主办方。";
        return direct(status + VERIFY_SUBMISSION + next, recordOrList(registration));
    }

    private Guidance editingBlocker(CurrentRegistration registration) {
        if (!registration.period().editable()) return direct(registration.period().answer(), recordOrList(registration));
        if (!registration.confirmed()) {
            return direct("本单位尚未确认参赛。请先在赛事详情的报名区域点“确认参赛”。",
                    eventAction("EVENT_SIGNUP", registration.event()));
        }
        if (registration.signup() != null && !EDITABLE.contains(registration.status())) {
            return direct("当前暂不能修改这份报名，请在报名记录核对状态。", recordOrList(registration));
        }
        return null;
    }

    private Guidance editorGuidance(Integer step, boolean formattedSteps) {
        if (step == null) return direct(FLOW);
        return switch (step) {
            case 2 -> stepGuidance(formattedSteps, STAFF, action("STAFF_ROSTER"));
            case 3 -> stepGuidance(formattedSteps, ATHLETES, action("ROSTER"));
            case 4 -> stepGuidance(formattedSteps, ELIGIBILITY);
            case 5 -> stepGuidance(formattedSteps, REVIEW);
            default -> direct(FLOW);
        };
    }

    private Guidance accountGuidance(User user, boolean unitAdmin) {
        if (user == null) return direct("请先登录单位管理员账号，再查看本单位报名进度。" + LOGIN);
        if (unitAdmin) return direct("当前已登录单位管理员账号。需要切换单位时，可在“我的”退出当前账号，再登录对应单位的管理员账号。");
        if ("user".equals(user.getRole()) && "unit_applicant".equals(user.getUserType())) {
            return direct("当前账号还没有可管理的单位。可先确认单位是否创建成功，重新登录查看单位资料，或联系报名平台确认状态。");
        }
        if (ResourceAccessPolicy.isUnitAdmin(user)) {
            return direct("当前账号的单位资料暂不可用。请重新登录核对单位信息，或联系报名平台处理。");
        }
        return direct("小程序由单位管理员统一报名。运动员可以在“我的 → 我的档案”完善资料，联系所属单位统一提交。已有单位管理员账号时，可在“我的”退出当前账号并登录该账号。");
    }

    private Period period(Event event) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), REGISTRATION_ZONE);
        LocalDateTime start = event.getSignupStart();
        LocalDateTime end = event.getSignupEnd();
        String deadline = end == null ? "" : " 截止时间为 " + DATE_TIME.format(end) + "。";
        if (end != null && now.isAfter(end)) return new Period(false, true, "当前赛事报名已截止。" + deadline);
        if (start != null && now.isBefore(start)) {
            return new Period(false, false, "本场报名将于 " + DATE_TIME.format(start) + " 开放。" + deadline);
        }
        if (start == null || end == null || !"open".equals(event.getStatus())) {
            return new Period(false, false, "当前暂不能进入报名表，请在赛事详情查看报名安排。" + deadline);
        }
        return new Period(true, false, "当前在报名时间内。" + deadline);
    }

    private String phaseNextStep(Period period, String openMessage) {
        return period.editable() ? openMessage : period.answer();
    }

    private boolean belongsToUnit(Signup signup, Long unitId, Long eventId) {
        return signup != null && Objects.equals(unitId, signup.getUnitId()) && signup.getEventId() != null
                && (eventId == null || Objects.equals(eventId, signup.getEventId()));
    }

    private String statusLabel(Signup signup) {
        return switch (Objects.toString(signup.getStatus(), "")) {
            case "pending" -> "待审核";
            case "approved" -> "已通过";
            case "rejected" -> "已驳回";
            case "withdrawn" -> "已撤回";
            case "draft" -> "草稿中";
            default -> "请查看报名详情";
        };
    }

    private boolean contains(String question, String... terms) {
        for (String term : terms) {
            if (question.contains(term)) return true;
        }
        return false;
    }

    private RegistrationIntent registrationIntent(String question) {
        if (contains(question, "提交没反应", "提交超时", "提交时断网", "提交断网", "提交失败", "无法确认提交结果", "无法确认是否提交")) {
            return RegistrationIntent.SUBMISSION_UNCERTAIN;
        }
        if (contains(question, "名单已有更新", "名单有更新", "草稿冲突", "加载最新", "草稿被覆盖")) {
            return RegistrationIntent.CONFLICT;
        }
        if (contains(question, "取消参赛", "取消确认", "取消参加", "取消已确认")) return RegistrationIntent.CANCEL_PARTICIPATION;
        boolean change = contains(question, "修改报名", "报名怎么改", "报名后怎么改", "还能改", "能不能改", "能改吗", "还能修改", "可以修改", "如何修改", "怎么修改", "更改报名", "修改名单", "改名单", "重新报名", "重报", "重新提交", "再次提交", "补报")
                || contains(question, "提交后", "审核后", "报名后") && contains(question, "加人", "换人", "更换运动员");
        if (change && contains(question, "截止后", "截止以后", "截止之后", "超过截止", "过了截止", "报完名截止")) {
            return RegistrationIntent.CHANGE_AFTER_DEADLINE;
        }
        if (change) return RegistrationIntent.CHANGE;
        if (contains(question, "确认参赛", "确认参加")) return RegistrationIntent.CONFIRM;
        if (contains(question, "怎么撤回", "如何撤回", "能撤回", "能不能撤回", "可以撤回", "想撤回", "撤回待审核", "撤回已通过")) {
            return RegistrationIntent.WITHDRAW;
        }
        if (contains(question, "已经撤回", "已撤回", "撤回了吗", "撤回了没") || STATUS_QUESTION.matcher(question).find()) {
            return RegistrationIntent.STATUS;
        }
        if (contains(question, "撤回", "取消报名")) return RegistrationIntent.WITHDRAW;
        if (contains(question, "报名按钮", "能报名", "能不能报", "能否报名", "还能报", "可以报名", "怎么报名", "如何报名", "开始报名", "报名流程", "报名步骤", "报名入口")) {
            return RegistrationIntent.START;
        }
        if (contains(question, "草稿")) return RegistrationIntent.STATUS;
        return RegistrationIntent.NONE;
    }

    private Guidance selectEvent(String answer) {
        return direct(answer, action("EVENTS"));
    }

    private Action action(String type) {
        return new Action(type, null, null);
    }

    private Action eventAction(String type, Event event) {
        return new Action(type, event.getId(), null);
    }

    private Action recordAction(Event event, Signup signup) {
        return new Action("RECORD", event.getId(), signup.getId());
    }

    private Action recordOrList(CurrentRegistration registration) {
        return registration.signup() == null ? action("RECORDS") : recordAction(registration.event(), registration.signup());
    }

    private Guidance direct(String answer, Action... actions) {
        return new Guidance(answer, List.of(actions), "", true);
    }

    private Guidance stepGuidance(boolean formattedSteps, String answer, Action... actions) {
        return formattedSteps ? new Guidance(answer, List.of(actions), answer, false) : direct(answer, actions);
    }

    private record Period(boolean editable, boolean ended, String answer) {}

    private record CurrentRegistration(Event event, Signup signup, boolean confirmed, Period period) {
        String status() {
            return signup == null ? "" : Objects.toString(signup.getStatus(), "");
        }
    }

    private enum RegistrationIntent {
        NONE, START, STATUS, CHANGE, CHANGE_AFTER_DEADLINE, CONFIRM, WITHDRAW, CANCEL_PARTICIPATION, SUBMISSION_UNCERTAIN, CONFLICT
    }

    public record Guidance(String answer, List<Action> actions, String modelContext, boolean direct) {}
}
