package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiAnswer.EventOption;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.KimiAiClient.MiniappPublicTool;
import com.example.signupbackend.service.MiniappAiPublicEventService.Query;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class MiniappAiEventAnswers {
    private static final Pattern REJECTION = Pattern.compile(
            "审核意见|驳回原因|退回原因|(?:为什么|为何|怎么会|什么原因).{0,10}(?:驳回|退回|没通过|未通过)|(?:驳回|退回).{0,8}(?:原因|哪(?:里|儿)有问题)");
    private static final Pattern ELIGIBILITY = Pattern.compile(
            "(?:为什么|为何|怎么).{0,6}(?:选不了|不能选|选不上|不符合|不让选)|(?:项目|组别|级别).{0,8}(?:选不了|不能选|选不上)|"
                    + "(?:参赛|报名).{0,5}(?:资格|条件|限制)|(?:年龄|性别|年级).{0,5}(?:限制|要求)|"
                    + "有资格(?:参加|报名|参赛)|(?:能否|能不能|可以|能).{0,8}(?:报|参加).{0,12}(?:组|项目)|"
                    + "(?:组|组别|项目)(?:[」』”》])?(?:我|他|她|孩子)?(?:能报|可以报|能不能报|能否报名)|"
                    + "(?:[岁龄]|出生|生于|生的|生人).{0,25}(?:能报|可以报|能参加|能参赛|可以参加|可以参赛|符合|能不能报|能否报|能否参赛)");
    private static final Pattern EXPLICIT_WINDOW = Pattern.compile(
            "截止|报名(?:时间|日期)|何时.{0,4}报|什么时候.{0,4}(?:开始|开放|结束|停止|报名)|(?:开始|开放|结束|停止).{0,4}报名");
    private static final Pattern EXPLICIT_PROJECTS = Pattern.compile("(?:哪些|什么).{0,6}(?:项目|组别)|(?:项目|组别).{0,4}(?:哪些|什么)");
    private static final Pattern COMPOUND_CUE = Pattern.compile("[，,。；;？！?!](?=\\s*[\\p{L}\\d])|以及|还有|另外|同时|顺便|并且|和|与|及");
    private static final Pattern QUESTION_BOUNDARY = Pattern.compile("[？?；;。！!，,]+|(?:以及|还有|另外)");
    private static final Pattern STATUS = Pattern.compile(
            "报名.{0,6}(?:进度|状态|结果|了吗)|审核.{0,5}(?:过了|通过|进度|结果|了吗)|"
                    + "(?:提交|报上).{0,6}(?:了吗|了没)|是否通过|(?:现在|还是|还在|一直在)待审核|^待审核[？?。]?$");
    private static final Pattern WORKFLOW = Pattern.compile("撤回|重报|重新报名|重新提交|驳回.{0,5}(?:以后|后|处理|怎么办)|退回后");
    private static final Pattern MEET_HELP = Pattern.compile("(?:怎么|怎样|如何).{0,4}报名|报名.{0,4}(?:流程|步骤)|提交.{0,4}(?:入口|步骤)");
    private static final Pattern QUOTED_EVENT_TITLE = Pattern.compile("[《「『“\"][^》」』”\"]{2,100}[》」』”\"]");
    private static final Pattern GROUP_OR_PROJECT_LABEL = Pattern.compile(".*(?:组|组别|项目)[》」』”\"]$");
    private static final Pattern EDITOR_SELECTION = Pattern.compile("当前(?:选择|所选|选中|运动员)|这(?:位运动员|个组别|个项目)|选不了|不能选|选不上");
    private static final Result PUBLIC_HELP = result("可以查询公开赛事、报名时间、规程、项目组别及已发布的运动会赛程和成绩。");
    private static final Result PRIVATE_HELP = result("本单位的报名进度和审核意见请用单位管理员账号查看。");

    private final MiniappAiPublicEventService publicEvents;
    private final MiniappAiPrivateEventService privateEvents;
    private final MiniappAiEligibilityService eligibilityService;
    private final EventService events;

    public MiniappAiEventAnswers(MiniappAiPublicEventService publicEvents, MiniappAiPrivateEventService privateEvents,
                                EventService events, MiniappAiEligibilityService eligibilityService) {
        this.publicEvents = publicEvents;
        this.privateEvents = privateEvents;
        this.events = events;
        this.eligibilityService = eligibilityService;
    }

    public Result answerPublic(String question, Long eventId) {
        String intentText = QUOTED_EVENT_TITLE.matcher(question).replaceAll("");
        if (REJECTION.matcher(intentText).find() || STATUS.matcher(intentText).find() ||
                MiniappAiSignupQuestion.classify(intentText) == MiniappAiSignupQuestion.ROSTER) {
            return PRIVATE_HELP;
        }
        boolean eligibility = asksEligibility(question);
        List<Query> queries = publicQueries(question, intentText, eligibility);
        if (!eligibility) return queries.isEmpty() ? PUBLIC_HELP : answerTopics(queries, eventId, question);
        Result selection = selectNamedEvent(question, eventId);
        if (selection != null) return selection;
        Result age = convert(eligibilityService.answer(eventId, null, question, null));
        return appendTopics(age, queries, eventId, question);
    }

    Result answerSelectedTools(List<MiniappPublicTool> tools, String question, Long eventId) {
        if (tools.isEmpty()) return null;
        if (tools.contains(MiniappPublicTool.LIST_OPEN_EVENTS)) return convert(publicEvents.listEvents(question, true));
        if (tools.contains(MiniappPublicTool.LIST_EVENTS)) return convert(publicEvents.listEvents(question, false));
        if (tools.contains(MiniappPublicTool.SIGNUP_GUIDE) && tools.size() == 1) {
            Result selection = selectNamedEvent(question, eventId);
            if (selection != null) return selection;
            Event event = eventId == null ? null : events.findById(eventId);
            Action next = event != null && "approved".equals(event.getAuditStatus())
                    ? new Action("EVENT_SIGNUP", eventId, null) : new Action("CHOOSE_EVENT", null, null);
            return result("请由单位管理员在赛事详情打开报名区，按页面要求填写参赛人员和项目，核对后提交。", next);
        }
        List<Query> topics = tools.stream().filter(tool -> tool != MiniappPublicTool.SIGNUP_GUIDE)
                .map(tool -> switch (tool) {
                    case FIND_EVENTS -> Query.SEARCH;
                    case EVENT_DETAILS -> Query.DETAILS;
                    case SIGNUP_WINDOW -> Query.WINDOW;
                    case REGULATION -> Query.REGULATION;
                    case PROJECTS -> Query.PROJECTS;
                    case SCHEDULE -> Query.SCHEDULE;
                    case RESULTS -> Query.RESULTS;
                    case STANDINGS -> Query.STANDINGS;
                    default -> throw new IllegalStateException("Unexpected tool");
                }).toList();
        // Retain all explicit topics when the model returns only part of a compound request.
        List<Query> explicit = publicQueries(question, QUOTED_EVENT_TITLE.matcher(question).replaceAll(""), false);
        if (explicit.size() > 1 && !topics.containsAll(explicit)) return null;
        return answerTopics(topics, eventId, question);
    }

    public Result answerAuthenticated(MiniappAiChatRequest request, User user) {
        String question = request.getMessage();
        String intentText = QUOTED_EVENT_TITLE.matcher(question).replaceAll("");
        boolean rejection = REJECTION.matcher(intentText).find();
        boolean eligibility = asksEligibility(question);
        List<Query> queries = publicQueries(question, intentText, eligibility);
        boolean workflow = WORKFLOW.matcher(intentText).find();
        boolean status = STATUS.matcher(intentText).find();
        boolean signupHelp = MEET_HELP.matcher(intentText).find();
        if (!rejection && !eligibility && !workflow && !status && !signupHelp && queries.isEmpty()) return null;

        if (!rejection && !eligibility && !workflow && !status && !signupHelp) {
            return answerTopics(queries, request.getEventId(), question);
        }
        Long eventId = request.getEventId();
        Result selection = selectNamedEvent(question, eventId);
        if (selection != null) return selection;

        if (rejection) return appendTopics(privateReply(privateEvents.rejection(eventId, request.getSignupId(), user)),
                queries, eventId, question);
        if (eligibility) {
            var editorSelection = ResourceAccessPolicy.isUnitAdmin(user) && "EDITOR".equals(request.getScene())
                    && EDITOR_SELECTION.matcher(intentText).find() ? request.getEligibilitySelection() : null;
            Result age = convert(editorSelection == null ? eligibilityService.answer(eventId, user, question, null)
                    : eligibilityService.answer(eventId, user, question, null, editorSelection));
            return appendTopics(age, queries, eventId, question);
        }

        if (eventId != null) {
            Event event = events.findById(eventId);
            if (event != null && "approved".equals(event.getAuditStatus()) && "SPORTS_MEET".equals(event.getRegistrationMode())) {
                if (workflow) return appendTopics(privateReply(privateEvents.sportsMeetWorkflow(eventId, user, question)),
                        queries, eventId, question);
                if (status) return appendTopics(privateReply(privateEvents.sportsMeetStatus(eventId, user)),
                        queries, eventId, question);
                if (signupHelp) {
                    return result("单位管理员可在赛事详情打开运动会报名，填写参赛人员和项目，核对后提交审核。",
                            new Action("EVENT_SIGNUP", eventId, null));
                }
            }
        }
        if (!queries.isEmpty() && !workflow && !status) return answerTopics(queries, eventId, question);
        return null;
    }

    private static List<Query> publicQueries(String question, String intentText, boolean eligibility) {
        List<Query> all = MiniappAiPublicEventService.classifyAll(intentText);
        if (eligibility) return all.stream().filter(query -> query != Query.SEARCH
                && (query != Query.PROJECTS || EXPLICIT_PROJECTS.matcher(intentText).find()
                && !MiniappAiEligibilityQuestion.entriesOnly(intentText))
                && (query != Query.WINDOW || EXPLICIT_WINDOW.matcher(intentText).find())).toList();
        if (all.size() > 1 && !COMPOUND_CUE.matcher(intentText).find()
                && !(all.contains(Query.REGULATION) && all.contains(Query.WINDOW))) {
            return List.of(all.get(0));
        }
        if (!all.isEmpty()) return all;
        Query named = MiniappAiPublicEventService.classify(question);
        return named == null ? List.of() : List.of(named);
    }

    static boolean asksEligibility(String question) {
        String text = QUOTED_EVENT_TITLE.matcher(question).replaceAll(match ->
                GROUP_OR_PROJECT_LABEL.matcher(match.group()).matches() ? Matcher.quoteReplacement(match.group()) : " ");
        return ELIGIBILITY.matcher(text).find() || MiniappAiEligibilityQuestion.requestsCheck(text);
    }

    Result continueEligibility(MiniappAiChatRequest request, User user, MiniappAiEligibilityService.Pending pending) {
        var selection = selectNamedEvent(request.getMessage(), request.getEventId());
        return selection == null ? convert(eligibilityService.answer(request.getEventId(), user, request.getMessage(), pending)) : selection;
    }

    private Result answerTopics(List<Query> queries, Long eventId, String question) {
        if (queries.size() == 1) return answerPublicWithinScope(queries.get(0), eventId, question);
        Result scopeConflict = compoundScopeConflict(question);
        if (scopeConflict != null) return scopeConflict;
        List<Result> replies = new ArrayList<>();
        for (Query query : queries) {
            Result reply = answerPublicWithinScope(query, eventId, question);
            if (needsEvent(reply)) return reply;
            replies.add(reply);
        }
        return combine(replies);
    }

    private Result appendTopics(Result reply, List<Query> queries, Long eventId, String question) {
        if (queries.isEmpty() || needsEvent(reply)) return reply;
        Result other = answerTopics(queries, eventId, question);
        return needsEvent(other) ? other : combine(List.of(reply, other));
    }

    private Result compoundScopeConflict(String question) {
        String delimited = QUOTED_EVENT_TITLE.matcher(question).replaceAll(match ->
                Matcher.quoteReplacement(QUESTION_BOUNDARY.matcher(match.group()).replaceAll(" ")));
        var clauses = QUESTION_BOUNDARY.split(delimited);
        if (clauses.length < 2) return null;
        List<Long> shared = null;
        for (String clause : clauses) {
            if (MiniappAiPublicEventService.classify(clause) == null) continue;
            var match = publicEvents.findNamedEvent(clause);
            if (match == null || !match.named()) continue;
            List<Long> ids = match.options().stream().map(MiniappAiPublicEventService.EventOption::eventId).toList();
            if (shared != null && shared.stream().noneMatch(ids::contains)) {
                return result("这几项可能指向不同赛事，请分别提供每场赛事和要查的内容。");
            }
            shared = shared == null ? ids : shared.stream().filter(ids::contains).toList();
        }
        return null;
    }

    private static boolean needsEvent(Result reply) {
        return reply.resumeAfterEventChoice() || reply.actions().stream().anyMatch(action -> "CHOOSE_EVENT".equals(action.type()));
    }

    private static Result combine(List<Result> replies) {
        return new Result(String.join("\n\n", replies.stream().map(Result::answer).distinct().toList()),
                replies.stream().flatMap(reply -> reply.actions().stream()).distinct().toList(), List.of(), false,
                replies.stream().anyMatch(Result::privateContent), replies.stream().anyMatch(Result::upstreamUnavailable),
                replies.stream().map(Result::eligibilityPending).filter(java.util.Objects::nonNull).findFirst().orElse(null));
    }

    private Result answerPublicWithinScope(Query query, Long eventId, String question) {
        Result answer = convert(publicEvents.answer(query, eventId, question));
        if (query == Query.SEARCH || eventId == null || !answer.eventOptions().isEmpty()) return answer;
        Long otherEventId = answer.actions().stream().map(Action::eventId)
                .filter(id -> id != null && !id.equals(eventId)).findFirst().orElse(null);
        if (otherEventId == null) return answer;
        Event other = events.findById(otherEventId);
        if (other == null || !"approved".equals(other.getAuditStatus())) return answer;
        EventOption option = new EventOption(other.getId(), other.getName(), other.getLocation(),
                other.getGameStart() == null ? null : other.getGameStart().toString());
        return new Result("找到了另一场赛事，选中后可继续查询。", List.of(), List.of(option), true);
    }

    public Result resolveRosterEvent(MiniappAiChatRequest request) {
        return selectNamedEvent(request.getMessage(), request.getEventId());
    }

    private Result selectNamedEvent(String question, Long eventId) {
        MiniappAiPublicEventService.NamedEventMatch match = publicEvents.findNamedEvent(question);
        if (match == null || !match.named()) {
            if (eventId != null && publicEvents.hasExplicitScope(question)
                    && !publicEvents.matchesExplicitScope(events.findById(eventId), question)) {
                return result("当前赛事不符合指定的年份或地点，请重新选择赛事。", new Action("CHOOSE_EVENT", null, null));
            }
            return null;
        }
        if (match.options().stream().anyMatch(option -> option.eventId().equals(eventId))) return null;
        if (match.options().isEmpty()) {
            return result("没有找到匹配的公开赛事，可换个赛事名称再试。", new Action("CHOOSE_EVENT", null, null));
        }
        String answer = match.options().size() == 1 ? "找到了你说的赛事，选中后可继续查询。" : "找到多场匹配的赛事，请选一场。";
        return new Result(answer, List.of(), eventOptions(match.options()), true);
    }

    private static Result convert(MiniappAiEligibilityService.Result reply) {
        return new Result(reply.answer(), reply.actions(), List.of(), false, reply.privateContent(),
                reply.upstreamUnavailable(), reply.pending());
    }

    private static Result privateReply(MiniappAiPrivateEventService.Result reply) {
        return new Result(reply.answer(), reply.actions(), List.of(), false, true, false);
    }

    private static Result convert(MiniappAiPublicEventService.Result reply) {
        return new Result(reply.answer(), reply.actions(), eventOptions(reply.eventOptions()), reply.resumeAfterEventChoice(),
                false, reply.upstreamUnavailable());
    }

    private static List<EventOption> eventOptions(List<MiniappAiPublicEventService.EventOption> options) {
        return options.stream()
                .limit(5)
                .map(option -> new EventOption(option.eventId(), option.name(), option.location(),
                        option.gameStart() == null ? null : option.gameStart().toString()))
                .toList();
    }

    private static Result result(String answer, Action... actions) {
        return new Result(answer, List.of(actions), List.of(), false);
    }

    public record Result(String answer, List<Action> actions, List<EventOption> eventOptions, boolean resumeAfterEventChoice,
                         boolean privateContent, boolean upstreamUnavailable, MiniappAiEligibilityService.Pending eligibilityPending) {
        public Result(String answer, List<Action> actions, List<EventOption> eventOptions, boolean resumeAfterEventChoice) {
            this(answer, actions, eventOptions, resumeAfterEventChoice, false, false, null);
        }

        public Result(String answer, List<Action> actions, List<EventOption> eventOptions, boolean resumeAfterEventChoice,
                      boolean privateContent, boolean upstreamUnavailable) {
            this(answer, actions, eventOptions, resumeAfterEventChoice, privateContent, upstreamUnavailable, null);
        }
    }
}
