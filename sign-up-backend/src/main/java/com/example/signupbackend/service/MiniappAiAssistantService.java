package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiChatRequest;
import com.example.signupbackend.entity.AiUsage;
import com.example.signupbackend.entity.MiniappAiAnswer;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiAnswer.Suggestion;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.MiniappAiRoster;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.KimiAiClient.AiProviderException;
import com.example.signupbackend.service.KimiAiClient.CompletionResult;
import com.example.signupbackend.service.KimiAiClient.PublicToolSelection;
import com.example.signupbackend.service.MiniappAiConversationStore.Intent;
import com.example.signupbackend.service.MiniappAiConversationStore.State;
import com.example.signupbackend.service.MiniappAiGuidanceService.Guidance;
import com.example.signupbackend.service.MiniappAiRosterService.Filter;
import com.example.signupbackend.service.MiniappAiRosterService.QueryMode;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

@Service
public class MiniappAiAssistantService {
    private static final Duration MODEL_BUDGET = Duration.ofSeconds(6);
    private static final Duration ROUTING_BUDGET = Duration.ofSeconds(3);
    private static final Set<String> SCENES = Set.of("GENERAL", "EVENT", "EDITOR", "RECORD");
    private static final Set<String> ACTIONS = Set.of(
            "EVENT_SIGNUP", "ROSTER", "STAFF_ROSTER", "RECORDS", "RECORD", "REGULATION", "EVENTS", "CHOOSE_EVENT",
            "EVENT_DETAIL", "EVENT_MATCHES", "EVENT_MEDALS", "SPORTS_MEET_SCHEDULE", "SPORTS_MEET_RESULTS",
            "SPORTS_MEET_STANDINGS", "SPORTS_MEET_RECORD"
    );
    private static final Set<String> PUBLIC_ACTIONS = Set.of(
            "EVENT_SIGNUP", "REGULATION", "EVENTS", "CHOOSE_EVENT", "EVENT_DETAIL", "EVENT_MATCHES", "EVENT_MEDALS",
            "SPORTS_MEET_SCHEDULE", "SPORTS_MEET_RESULTS", "SPORTS_MEET_STANDINGS"
    );
    private static final Pattern CONVERSATION_ID = Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final Pattern STEP_REQUEST = Pattern.compile("一步一步|分步骤|逐步|逐条|列出?步骤|操作清单|详细说");
    private static final Pattern SENTENCE_BOUNDARY = Pattern.compile("(?<=[。！？])");
    private static final Pattern STEP_SELECTION = Pattern.compile("[1-4](?:,[1-4]){0,3}");
    private static final List<Suggestion> ROSTER_SCOPE = List.of(
            new Suggestion("查本单位报名名单", "查看本单位报名名单"),
            new Suggestion("查赛事公开名单", "查赛事公开名单"));
    private static final String ASK_ROSTER_SCOPE = "你想查本单位的报名名单，还是赛事公开名单？";
    private static final List<Suggestion> UNIT_COUNT_SCOPE = List.of(
            new Suggestion("名册运动员人数", "单位名册里有多少名运动员？"),
            new Suggestion("赛事报名人数", "本单位有多少人报名？"));
    private static final String ASK_UNIT_COUNT_SCOPE = "你想查单位名册里的运动员人数，还是本单位在某场赛事的报名人数？";
    private static final String PUBLIC_ROSTER = "赛事公开报名名单请以主办方公示为准。可以在赛事详情查看主办方发布的信息。";
    private static final String OTHER_UNIT_SIGNUPS = "暂时查不到其他单位的报名情况，请以主办方公示为准。";
    private static final String PUBLIC_CAPABILITIES = "可以查公开赛事、报名时间、赛事规程、项目和组别，以及已发布的赛程和成绩。";
    private static final String MODEL_PROMPT = """
            识别报名操作说明中描述用户应做的操作的句子，跳过仅说明条件、状态或可选性的句子。
            返回原句编号，按原顺序以英文逗号分隔，例如 1,2。不要改写句子或添加其他文字。
            """;

    private final AiAssistantService assistantService;
    private final MiniappAiGuidanceService guidanceService;
    private final MiniappAiRosterService rosterService;
    private final MiniappAiEventAnswers eventAnswers;
    private final MiniappAiConversationStore conversations;
    private final AiSensitiveDataService sensitiveDataService;
    private final KimiAiClient kimiAiClient;
    private final MeterRegistry metrics;
    private final Semaphore modelSlots = new Semaphore(4);

    public MiniappAiAssistantService(
            AiAssistantService assistantService,
            MiniappAiGuidanceService guidanceService,
            MiniappAiRosterService rosterService,
            MiniappAiEventAnswers eventAnswers,
            MiniappAiConversationStore conversations,
            AiSensitiveDataService sensitiveDataService,
            KimiAiClient kimiAiClient,
            MeterRegistry metrics
    ) {
        this.assistantService = assistantService;
        this.guidanceService = guidanceService;
        this.rosterService = rosterService;
        this.eventAnswers = eventAnswers;
        this.conversations = conversations;
        this.sensitiveDataService = sensitiveDataService;
        this.kimiAiClient = kimiAiClient;
        this.metrics = metrics;
    }

    public MiniappAiAnswer publicChat(MiniappAiChatRequest request) {
        MiniappAiChatRequest publicRequest = new MiniappAiChatRequest();
        if (request != null) {
            publicRequest.setMessage(request.getMessage());
            publicRequest.setEventId(request.getEventId());
            publicRequest.setModelRouting(request.isModelRouting());
        }
        normalize(publicRequest);
        String message = MiniappAiFollowup.completePublicQuestion(publicRequest.getMessage(), publicRequest.getEventId());
        var support = supportReply(message, null);
        if (support != null) {
            return new MiniappAiAnswer(support.text(), List.of(), null, null, null, List.of(), false, null, support.suggestions());
        }
        boolean eligibility = MiniappAiEventAnswers.asksEligibility(message);
        var signupQuestion = MiniappAiSignupQuestion.classify(message);
        if (!eligibility && signupQuestion == MiniappAiSignupQuestion.SCOPE) {
            return new MiniappAiAnswer(ASK_ROSTER_SCOPE, List.of(), null, null, null, List.of(), false, null, ROSTER_SCOPE);
        }
        PublicToolSelection plan = publicRequest.isModelRouting() && !eligibility && signupQuestion == MiniappAiSignupQuestion.NONE
                && MiniappAiFollowup.rosterQuery(message, null, publicRequest.getEventId()) == null
                ? selectPublicTools(publicRequest.getMessage()) : null;
        var result = plannedReply(plan, message, publicRequest.getEventId());
        if (result == null) result = eventAnswers.answerPublic(message, publicRequest.getEventId());
        List<Action> actions = allowedActions(result.actions(), PUBLIC_ACTIONS);
        return new MiniappAiAnswer(sensitiveDataService.redactMiniapp(result.answer()),
                actions, null, null, null, result.eventOptions(), result.resumeAfterEventChoice(), contextEvent(actions),
                List.of(), false, false, null, result.upstreamUnavailable());
    }

    public MiniappAiAnswer chat(MiniappAiChatRequest request, User user) {
        long startedAt = System.nanoTime();
        assistantService.validateUser(user);
        if (!"user".equals(user.getRole())) {
            throw new SecurityException("请使用报名者账号使用报名助手");
        }
        normalize(request);
        assistantService.enforceRateLimit(user);

        var turn = conversations.begin(user, request.getConversationId(), request.getEventId(), request.getSignupId());
        request.setConversationId(turn.conversationId());
        String originalMessage = request.getMessage();
        var support = supportReply(originalMessage, user);
        State previous = turn.state();
        boolean selectedScope = request.getEventId() != null || request.getSignupId() != null;
        if (request.getEventId() == null && previous != null) {
            request.setEventId(previous.eventId());
            request.setScene("EVENT");
        }
        boolean askingEligibility = support == null && MiniappAiEventAnswers.asksEligibility(originalMessage);
        var eligibilityPending = previous == null ? null : previous.eligibilityPending();
        boolean continuingEligibility = support == null && eligibilityPending != null
                && MiniappAiEligibilityQuestion.continues(originalMessage, eligibilityPending.missing());
        var followup = support != null || askingEligibility || continuingEligibility ? null
                : MiniappAiFollowup.rosterQuery(originalMessage, previous, request.getEventId());
        boolean explicitRosterScope = selectedScope && followup != null && followup.ownScope()
                && followup.explicitFilter() && !followup.clarifyFilter();
        if (support == null && turn.contextExpired() && (MiniappAiFollowup.needsRosterContext(originalMessage) && !explicitRosterScope
                || request.getEventId() == null && MiniappAiFollowup.refersToPreviousEvent(originalMessage))) {
            return new MiniappAiAnswer("之前的查询范围已失效。请重新说明要查的赛事和筛选条件。",
                    List.of(), null, turn.conversationId(), null, List.of(), false, null, List.of(), false, true, null);
        }
        if (support == null && followup == null && !continuingEligibility) {
            request.setMessage(MiniappAiFollowup.completePublicQuestion(originalMessage, request.getEventId()));
        }
        MiniappAiSignupQuestion question = support == null
                ? MiniappAiSignupQuestion.classify(request.getMessage()) : MiniappAiSignupQuestion.NONE;
        PublicToolSelection plan = request.isModelRouting() && support == null && !askingEligibility && !continuingEligibility
                && followup == null && question == MiniappAiSignupQuestion.NONE && request.getSignupId() == null
                && request.getEligibilitySelection() == null && !"EDITOR".equals(request.getScene())
                && (previous == null || previous.intent() != Intent.ROSTER && eligibilityPending == null)
                ? selectPublicTools(originalMessage) : null;
        var routedReply = plannedReply(plan, request.getMessage(), request.getEventId());
        MiniappAiEventAnswers.Result eventReply = routedReply != null ? routedReply : support != null ? null : continuingEligibility
                ? eventAnswers.continueEligibility(request, user, eligibilityPending) : askingEligibility
                ? eventAnswers.answerAuthenticated(request, user) : followup != null
                ? eventAnswers.resolveRosterEvent(request) : switch (question) {
            case ROSTER, COUNT -> eventAnswers.resolveRosterEvent(request);
            case SCOPE, NOT_REGISTERED -> null;
            default -> eventAnswers.answerAuthenticated(request, user);
        };
        MiniappAiRoster roster = null;
        MiniappAiRosterService.Result rosterReply = null;
        Long rosterRecordId = request.getSignupId();
        List<Suggestion> suggestions = List.of();
        Guidance guidance;
        if (support != null) {
            guidance = new Guidance(support.text(), support.actions(), null, true);
            suggestions = support.suggestions();
        } else if (eventReply != null) {
            guidance = new Guidance(eventReply.answer(), eventReply.actions(), null, true);
        } else if (followup != null) {
            if (!followup.ownScope()) {
                if (followup.mode() == QueryMode.PENDING_COUNT) {
                    guidance = new Guidance("你想查本单位报名中还有多少人待审核吗？", List.of(), null, true);
                    suggestions = List.of(new Suggestion("查本单位待审核人数", "本单位有几个人还没审核？"));
                } else {
                    guidance = new Guidance(ASK_ROSTER_SCOPE, List.of(), null, true);
                    suggestions = ROSTER_SCOPE;
                }
            } else if (followup.clarifyFilter()) {
                guidance = new Guidance("想按哪个组别或项目筛选？可以说「只看个人组」或「只看品势项目」。",
                        List.of(), null, true);
            } else {
                if (rosterRecordId == null && previous != null && previous.intent() == Intent.ROSTER) {
                    rosterRecordId = previous.signupId();
                }
                rosterReply = rosterService.read(request.getEventId(), rosterRecordId, user,
                        followup.filter(), followup.mode(), followup.person());
                roster = rosterReply.roster();
                guidance = new Guidance(rosterReply.answer(), rosterReply.actions(), null, true);
            }
        } else {
            guidance = switch (question) {
                case ROSTER, COUNT -> {
                    rosterReply = question == MiniappAiSignupQuestion.COUNT
                        ? rosterService.read(request.getEventId(), rosterRecordId, user, Filter.NONE, QueryMode.COUNT, null)
                        : rosterService.read(request.getEventId(), rosterRecordId, user);
                    roster = rosterReply.roster();
                    yield new Guidance(rosterReply.answer(), rosterReply.actions(), null, true);
                }
                case STATUS -> guidanceService.build(request, user, "本单位报名进度怎样？");
                case SCOPE -> new Guidance(ASK_ROSTER_SCOPE, List.of(), null, true);
                case NOT_REGISTERED -> new Guidance("可对照单位名册和已提交的报名记录，核对哪些运动员还没报名。",
                        List.of(new Action("RECORDS", null, null)), null, true);
                case NONE -> guidanceService.build(request, user, request.getMessage());
            };
        }
        if (question == MiniappAiSignupQuestion.SCOPE && followup == null) suggestions = ROSTER_SCOPE;
        String answer = guidance.answer() == null || guidance.answer().isBlank()
                ? "没找到相关说明。你可以试试询问报名条件、报名步骤或如何查看报名记录。" : guidance.answer();
        String safeAnswer = sensitiveDataService.redactMiniapp(answer);
        boolean trustedGuide = guidance.modelContext() != null && !guidance.modelContext().isBlank();
        boolean matched = guidance.direct() || trustedGuide;
        String source = eventReply != null || rosterReply != null
                ? "tool" : matched ? "knowledge" : "fallback";
        FormattedAnswer formatted = new FormattedAnswer(safeAnswer, source, plan == null ? null : plan.usage(), null);
        if ("EDITOR".equals(request.getScene()) && !guidance.direct() && trustedGuide
                && guidance.modelContext().equals(safeAnswer)
                && STEP_REQUEST.matcher(request.getMessage()).find()) {
            formatted = formatSteps(safeAnswer);
        }

        List<Action> actions = allowedActions(guidance.actions(), ACTIONS);
        Long contextEventId = contextEvent(actions);
        Long contextSignupId = null;
        List<MiniappAiAnswer.EventOption> options = eventReply == null ? List.of() : eventReply.eventOptions();
        var nextEligibility = eventReply == null ? null : eventReply.eligibilityPending();
        boolean eligibilityFollowup = false;
        if (nextEligibility != null && contextEventId != null) {
            eligibilityFollowup = conversations.commit(turn, new State(contextEventId, request.getSignupId(), Intent.ELIGIBILITY,
                    null, nextEligibility));
        } else if (!options.isEmpty() || support != null || question == MiniappAiSignupQuestion.SCOPE && followup == null) {
            conversations.commit(turn, null);
        } else if (rosterReply != null && rosterReply.resolved() && contextEventId != null) {
            Long resolvedSignupId = actions.stream().filter(action -> "RECORD".equals(action.type())
                            && contextEventId.equals(action.eventId()) && action.signupId() != null)
                    .map(Action::signupId).findFirst().orElse(rosterRecordId);
            if (conversations.commit(turn, new State(contextEventId, resolvedSignupId, Intent.ROSTER, rosterReply.appliedFilter()))) {
                contextSignupId = resolvedSignupId;
            }
        } else if (rosterReply != null && followup != null && followup.explicitFilter()) {
            conversations.commit(turn, null);
        } else if (rosterReply == null && contextEventId != null) {
            if (request.getSignupId() != null) {
                conversations.commit(turn, null);
            } else {
                conversations.commit(turn, new State(contextEventId, null, eventIntent(request.getMessage(), question), null));
            }
        } else if (eligibilityPending != null) {
            conversations.commit(turn, null);
        }
        AiChatRequest logRequest = new AiChatRequest();
        logRequest.setConversationId(request.getConversationId());
        logRequest.setCurrentPath("/miniapp/" + request.getScene());
        logRequest.setEventId(actions.stream().map(Action::eventId)
                .filter(id -> id != null && id > 0).findFirst().orElse(null));
        String topic = support != null ? support.topic()
                : askingEligibility || continuingEligibility ? "项目和资格" : followup != null ? "报名名单" : switch (question) {
            case ROSTER, COUNT, SCOPE, NOT_REGISTERED -> "报名名单";
            default -> MiniappAiQuestionTopic.label(request);
        };
        logRequest.setMessage("小程序 / " + topic);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
        metrics.timer("ai.miniapp.answer", "scene", request.getScene(), "source", formatted.source(),
                "provider", formatted.providerOutcome()).record(elapsed);
        // Keep support metrics and feedback without retaining either side of the conversation.
        Long logId = assistantService.saveLog(logRequest, user, null, formatted.source(), matched,
                formatted.usage(), elapsed.toMillis(), formatted.errorCode());
        boolean privateContent = support != null && support.privateContent()
                || rosterReply != null || eventReply != null && eventReply.privateContent()
                || actions.stream().anyMatch(action -> "RECORD".equals(action.type()) || "SPORTS_MEET_RECORD".equals(action.type()))
                || eventReply == null && support == null && (question == MiniappAiSignupQuestion.STATUS
                || ResourceAccessPolicy.isUnitAdmin(user) && (request.getEventId() != null || request.getSignupId() != null)
                && followup == null && question == MiniappAiSignupQuestion.NONE);
        String finalAnswer = support == null && turn.contextExpired() ? "之前的查询范围已失效。\n" + formatted.answer() : formatted.answer();
        return new MiniappAiAnswer(finalAnswer, actions, logId, request.getConversationId(), roster,
                options, eventReply != null && eventReply.resumeAfterEventChoice(), contextEventId, suggestions,
                privateContent, turn.contextExpired(), contextSignupId, eventReply != null && eventReply.upstreamUnavailable(),
                eligibilityFollowup);
    }

    private SupportReply supportReply(String message, User user) {
        if (MiniappAiSignupQuestion.ambiguousUnitCount(message)) {
            return new SupportReply(ASK_UNIT_COUNT_SCOPE, "单位人数范围", List.of(), UNIT_COUNT_SCOPE, false);
        }
        if (MiniappAiSignupQuestion.unitDirectoryCount(message)) {
            if (!ResourceAccessPolicy.isUnitAdmin(user)) {
                return new SupportReply("请用单位管理员账号查看本单位名册人数。", "单位名册人数");
            }
            var reply = rosterService.readUnitDirectoryCount(user);
            return new SupportReply(reply.answer(), "单位名册人数", reply.actions(), List.of(), true);
        }
        if (MiniappAiFollowup.capabilityQuestion(message)) {
            String answer = PUBLIC_CAPABILITIES;
            if (ResourceAccessPolicy.isUnitAdmin(user)) {
                answer += "也可以查本单位的报名进度、名单和审核意见。";
            } else if (ResourceAccessPolicy.isEnabled(user) && "athlete".equals(user.getUserType())) {
                answer += "也可以核验自己的报名资格。";
            }
            return new SupportReply(answer, "功能说明");
        }
        if (MiniappAiFollowup.otherUnitSignups(message)) {
            return new SupportReply(OTHER_UNIT_SIGNUPS, "报名名单");
        }
        return MiniappAiFollowup.publicRoster(message) ? new SupportReply(PUBLIC_ROSTER, "报名名单") : null;
    }

    private Long contextEvent(List<Action> actions) {
        List<Long> ids = actions.stream().map(Action::eventId).filter(id -> id != null && id > 0).distinct().limit(2).toList();
        return ids.size() == 1 ? ids.get(0) : null;
    }

    private Intent eventIntent(String message, MiniappAiSignupQuestion question) {
        if (question == MiniappAiSignupQuestion.STATUS) return Intent.STATUS;
        var query = MiniappAiPublicEventService.classify(message);
        if (query == null) return Intent.STATUS;
        return switch (query) {
            case WINDOW -> Intent.WINDOW;
            case REGULATION -> Intent.REGULATION;
            case PROJECTS -> Intent.PROJECTS;
            case SCHEDULE -> Intent.SCHEDULE;
            case RESULTS -> Intent.RESULTS;
            case STANDINGS -> Intent.STANDINGS;
            default -> Intent.STATUS;
        };
    }

    private List<Action> allowedActions(List<Action> actions, Set<String> allowed) {
        return actions == null ? List.of() : actions.stream()
                .filter(action -> action != null && action.type() != null && allowed.contains(action.type()))
                .distinct()
                .limit(3)
                .toList();
    }

    private PublicToolSelection selectPublicTools(String message) {
        if (!kimiAiClient.isConfigured() || !modelSlots.tryAcquire()) return null;
        try {
            PublicToolSelection plan = kimiAiClient.selectMiniappPublicTools(message, ROUTING_BUDGET);
            recordModelUsage("route_question", plan.tools().isEmpty() ? "no_tool" : "selected", plan.usage());
            return plan;
        } catch (AiProviderException failure) {
            recordModelUsage("route_question", failure.getCode(), null);
            return null;
        } finally {
            modelSlots.release();
        }
    }

    private MiniappAiEventAnswers.Result plannedReply(PublicToolSelection plan, String message, Long eventId) {
        return plan == null || plan.tools().isEmpty() ? null : eventAnswers.answerSelectedTools(plan.tools(), message, eventId);
    }

    private FormattedAnswer formatSteps(String answer) {
        List<String> sentences = Arrays.stream(SENTENCE_BOUNDARY.split(answer))
                .map(String::strip).filter(sentence -> !sentence.isEmpty()).toList();
        if (sentences.size() < 2 || sentences.size() > 4) {
            return new FormattedAnswer(answer, "knowledge", null, null);
        }
        String local = String.join("\n", sentences);
        if (!kimiAiClient.isConfigured()) {
            return new FormattedAnswer(local, "knowledge", null, "not_configured");
        }
        if (!modelSlots.tryAcquire()) {
            return new FormattedAnswer(local, "knowledge", null, "provider_busy");
        }
        try {
            StringBuilder candidates = new StringBuilder();
            for (int i = 0; i < sentences.size(); i++) {
                candidates.append(i + 1).append(". ").append(sentences.get(i)).append('\n');
            }
            CompletionResult result = kimiAiClient.complete(MODEL_PROMPT, candidates.toString(), MODEL_BUDGET);
            List<Integer> selected = parseSelection(result.answer(), sentences.size());
            recordModelUsage("format_steps", selected.isEmpty() ? "invalid_model_selection" : "selected", result.usage());
            if (selected.isEmpty()) {
                return new FormattedAnswer(local, "knowledge", result.usage(), "invalid_model_selection");
            }
            StringBuilder formatted = new StringBuilder();
            int stepNumber = 0;
            for (int i = 0; i < sentences.size(); i++) {
                if (i > 0) formatted.append('\n');
                if (selected.contains(i + 1)) formatted.append(++stepNumber).append(". ");
                formatted.append(sentences.get(i));
            }
            return new FormattedAnswer(formatted.toString(), "kimi", result.usage(), null);
        } catch (AiProviderException failure) {
            FormattedAnswer fallback = new FormattedAnswer(local, "knowledge", null, failure.getCode());
            recordModelUsage("format_steps", fallback.providerOutcome(), null);
            return fallback;
        } finally {
            modelSlots.release();
        }
    }

    private void recordModelUsage(String purpose, String outcome, AiUsage usage) {
        metrics.counter("ai.miniapp.model.calls", "purpose", purpose, "outcome", outcome).increment();
        if (usage == null) return;
        metrics.counter("ai.miniapp.model.tokens", "purpose", purpose, "kind", "input")
                .increment(Math.max(0, usage.getPromptTokens()));
        metrics.counter("ai.miniapp.model.tokens", "purpose", purpose, "kind", "output")
                .increment(Math.max(0, usage.getCompletionTokens()));
    }

    private List<Integer> parseSelection(String selection, int size) {
        if (selection == null || !STEP_SELECTION.matcher(selection).matches()) return List.of();
        List<Integer> indexes = Arrays.stream(selection.split(",")).map(Integer::parseInt).toList();
        if (indexes.stream().anyMatch(index -> index > size) || !indexes.equals(indexes.stream().distinct().sorted().toList())) {
            return List.of();
        }
        return indexes;
    }

    private void normalize(MiniappAiChatRequest request) {
        if (request == null || request.getMessage() == null || request.getMessage().isBlank()) {
            throw new IllegalArgumentException("请输入问题");
        }
        String message = request.getMessage().strip();
        if (message.length() > AiAssistantService.MAX_QUESTION_LENGTH) {
            throw new IllegalArgumentException("问题不能超过800个字符");
        }
        String scene = request.getScene();
        if (scene == null || scene.isBlank()) {
            scene = "GENERAL";
        }
        if (!SCENES.contains(scene)) {
            throw new IllegalArgumentException("当前页面不支持报名助手");
        }
        if ((request.getEventId() != null && request.getEventId() <= 0)
                || (request.getSignupId() != null && request.getSignupId() <= 0)) {
            throw new IllegalArgumentException("赛事或报名记录无效");
        }
        request.setScene(scene);
        String redacted = sensitiveDataService.redactMiniapp(message);
        if (request.isModelRouting() && !sensitiveDataService.permitsMiniappModelRouting(message, redacted)) {
            request.setModelRouting(false);
        }
        request.setMessage(redacted);
        String conversationId = request.getConversationId();
        if (conversationId == null || !CONVERSATION_ID.matcher(conversationId).matches()) {
            request.setConversationId(null);
        }
        request.setHistory(null);
    }

    private record SupportReply(String text, String topic, List<Action> actions, List<Suggestion> suggestions,
                                boolean privateContent) {
        private SupportReply(String text, String topic) {
            this(text, topic, List.of(), List.of(), false);
        }
    }

    private record FormattedAnswer(String answer, String source, AiUsage usage, String errorCode) {
        String providerOutcome() {
            if (errorCode == null) return "kimi".equals(source) ? "selected" : "not_requested";
            return switch (errorCode) {
                case "timeout", "provider_busy", "invalid_model_selection", "not_configured", "response_too_large" -> errorCode;
                default -> "failed";
            };
        }
    }

}
