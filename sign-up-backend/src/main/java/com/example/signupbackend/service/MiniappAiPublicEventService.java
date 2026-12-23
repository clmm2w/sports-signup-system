package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.sportsmeet.MeetIntegrationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class MiniappAiPublicEventService {
    public enum Query {
        SEARCH, DETAILS, WINDOW, REGULATION, PROJECTS, SCHEDULE, RESULTS, STANDINGS
    }

    public record EventOption(Long eventId, String name, String location, LocalDateTime gameStart) {}

    public record NamedEventMatch(boolean named, List<EventOption> options) {}

    public record Result(String answer, List<Action> actions, List<EventOption> eventOptions,
                         boolean resumeAfterEventChoice, boolean upstreamUnavailable) {
        public Result(String answer, List<Action> actions, List<EventOption> eventOptions, boolean resumeAfterEventChoice) {
            this(answer, actions, eventOptions, resumeAfterEventChoice, false);
        }
    }

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ZoneId REGISTRATION_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern STANDINGS = Pattern.compile("奖牌榜|团体榜|积分榜|团体排[名行]");
    private static final Pattern RESULTS = Pattern.compile("成绩|比赛结果|比赛名次|决赛结果|跑了(?:多快|多少)|第\\s*[一二三四五六七八九十0-9]{1,3}\\s*名|"
            + "(?:冠军|亚军|季军).{0,4}(?:谁|哪位|哪个)|(?:谁|哪位|哪个队).{0,8}(?:冠军|亚军|季军)|谁.{0,4}第[一二三123]");
    private static final Pattern SCHEDULE = Pattern.compile("赛程|对阵|比赛安排|比赛顺序|出场顺序|分组表|检录时间|第几组比赛");
    private static final Pattern REGULATION = Pattern.compile("规程|简章|赛事规则|竞赛规则|报名规则");
    private static final Pattern WINDOW = Pattern.compile("截止|报名[日时]间|(?:还|能|可以|开放|开始|停止|结束).{0,5}报(?:名|上)?|"
            + "报名.{0,6}(?:开始|开放|结束|到几号|哪天|什么时候|能报)|(?:何时|什么时候|哪天).{0,4}报名");
    private static final Pattern PROJECTS = Pattern.compile("级别|组别|报名项目|参赛项目|比赛项目|竞赛项目|可选项目|项目有哪些|(?:哪些|什么|有哪些).{0,4}项目");
    private static final Pattern DETAILS = Pattern.compile("比赛时间|赛事时间|哪天.{0,4}比赛|什么时候.{0,4}比赛|"
            + "举办地点|比赛地点|赛事地点|在哪里比赛|在哪(?:比|举行|举办)|什么时候(?:办|举行|举办)|"
            + "(?:什么时候|几点|哪天).{0,3}开赛|(?:比赛|赛事).{0,5}(?:什么时候|几点|哪天).{0,4}(?:开始|开赛)|"
            + "地点在哪|详细地址|联系方式|联系主办方|主办单位|谁主办");
    private static final Pattern SEARCH = Pattern.compile("(?:(?:找|搜|查|看)(?:找|搜|查|看|一下|一下看)?|有没有).{0,48}(?:赛事|比赛|运动会|联赛|杯|赛)|"
            + "(?:有哪些|有什么|哪里有|推荐).{0,10}(?:赛事|比赛|运动会|联赛)|(?:近期|最近|即将).{0,5}(?:赛事|比赛|运动会)");
    private static final Pattern EVENT_LIST = Pattern.compile("(?:有哪些|哪些|哪几场|有什么|哪里有|推荐).{0,10}(?:赛事|比赛|运动会|联赛)|"
            + "(?:赛事|比赛|运动会|联赛).{0,4}(?:有哪些|有什么)[？?吗呢。]*$");
    private static final Pattern PREFIX = Pattern.compile(
            "^(?:(?:麻烦|请问|请|想|我想|帮我|给我|能帮我|能不能帮我|能不能|能告诉我|想知道|有没有|我想知道|"
                    + "搜索|搜一下|搜|查找|查一下|查一查|查询|查|找一下|找|看一下|看看|看|告诉我)[\\s:：、，,]*)+");
    private static final Pattern QUOTED = Pattern.compile("[《「『“\"]([^》」』”\"]{2,80})[》」』”\"]");
    private static final Pattern NAMED_TAIL = Pattern.compile(
            "(.{2,70}?(?:运动会|锦标赛|公开赛|挑战赛|邀请赛|选拔赛|冠军赛|联赛|赛事|比赛|杯|赛))"
                    + "(?=(?:的|今天|现在|还|报名|参赛|赛程|成绩|结果|团体|奖牌|规程|简章|举办|什么时候|几点|怎么|"
                    + "哪些|什么|在哪|本单位|我们|有|在哪里|能|是否|已|$))");
    private static final Pattern SEARCH_SUFFIX = Pattern.compile("(?:有哪些|在哪里|在哪|报名情况|的详情|详情|的信息|的信息是什么)$");
    private static final Pattern GENERAL_SEARCH = Pattern.compile(
            "(?:这[个场项次]|那个|当前|对应|选中|上述|该|本场|该场|全部|所有|有哪些|哪些|哪几场|有什么|有没有|还有|最近|"
                    + "近期|今年|目前|现在|今天|明天|正在|已经|已|可|能|还|开放|即将|报名|本单位|我们单位|我们学校|本校|我们|单位|校内|本届|"
                    + "哪[个场些]|其他|未|进入|查询|开放报名|报名中|在|是|的|我|已经结束|已经开始)*"
                    + "(?:赛事|竞赛|比赛|活动|运动会|赛事信息|比赛信息|参加|赛事列表|比赛列表)?[的吗呢么]?");
    private static final Pattern OPEN_SEARCH = Pattern.compile("还能报名|可以报名|能报名|开放报名|正在报名|报名中");
    private static final Pattern UPCOMING_SEARCH = Pattern.compile("近期|最近|即将|接下来");
    private static final Pattern SPORTS_SEARCH = Pattern.compile("运动会");
    private static final Pattern TRACK_PROJECT = Pattern.compile("(?i)(?:\\d{2,5}(?:\\s*米|m)|跳远|跳高|铅球|标枪|铁饼|链球|接力|跨栏|竞走|撑杆跳|障碍赛|全能)");
    private static final Pattern TRACK_PROJECT_ONLY = Pattern.compile(
            "(?i)(?:女子|男子)?(?:" + TRACK_PROJECT.pattern() + ")(?:比赛|赛事|赛)?");
    private static final Pattern TRACK_TIME = Pattern.compile("什么时候|几点|几号|哪天|在哪");
    private static final Pattern DATE_TIME_PREFIX = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}");
    private static final Pattern TRACK_GENDER = Pattern.compile("女子|男子");
    private static final Pattern YEAR = Pattern.compile("(?<!\\d)(20\\d{2})\\s*年");
    private static final Pattern LOCATION_MARKER = Pattern.compile(
            "(?:(?:地点|赛地|场馆|赛区)\\s*(?:[：:]|是|为)|(?<![现正实所存还])在|位于)"
                    + "\\s*([^，。？！；,;?！\\n]{2,32}?)(?=(?:举办|举行|开赛|比赛|赛区|什么时候|报名|截止|规程|"
                    + "的(?:公开赛|赛事|比赛|运动会)|[,，。？！；;?]|$))");
    private static final Pattern LOCATION_PREFIX = Pattern.compile(
            "^(?:(?:地点|赛地|场馆|赛区)\\s*[：:是为]?|位于|在)?\\s*(.{2,28}?)(?:举办|举行)?[的,，:：]?$");
    private static final Pattern PLACE_NAME = Pattern.compile("[\\p{IsHan}\\p{IsLatin}0-9]+");
    private static final int OPTION_LIMIT = 5;
    private static final int CONTENT_LIMIT = 7;
    private static final int RESULT_PAGE_SIZE = 100;
    private static final int RESULT_PAGE_LIMIT = 3;

    private final EventService events;
    private final ContestService contests;
    private final ContestGroupService groups;
    private final ContestGroupItemMapper levels;
    private final MeetIntegrationService meets;
    private final Clock clock;

    @Autowired
    public MiniappAiPublicEventService(EventService events, ContestService contests, ContestGroupService groups,
                                       ContestGroupItemMapper levels, MeetIntegrationService meets) {
        this(events, contests, groups, levels, meets, Clock.system(REGISTRATION_ZONE));
    }

    MiniappAiPublicEventService(EventService events, ContestService contests, ContestGroupService groups,
                               ContestGroupItemMapper levels, MeetIntegrationService meets, Clock clock) {
        this.events = events;
        this.contests = contests;
        this.groups = groups;
        this.levels = levels;
        this.meets = meets;
        this.clock = clock;
    }

    public static Query classify(String question) {
        return classifyAll(question).stream().findFirst().orElse(null);
    }

    public static List<Query> classifyAll(String question) {
        String text = Normalizer.normalize(Objects.toString(question, ""), Normalizer.Form.NFKC);
        List<Query> topics = new ArrayList<>();
        if (STANDINGS.matcher(text).find()) topics.add(Query.STANDINGS);
        if (REGULATION.matcher(text).find()) topics.add(Query.REGULATION);
        if (RESULTS.matcher(text).find()) topics.add(Query.RESULTS);
        if (SCHEDULE.matcher(text).find() || (TRACK_PROJECT.matcher(text).find() && TRACK_TIME.matcher(text).find()
                && !text.contains("报名") && !REGULATION.matcher(text).find() && !RESULTS.matcher(text).find())) {
            topics.add(Query.SCHEDULE);
        }
        if (PROJECTS.matcher(text).find()) topics.add(Query.PROJECTS);
        boolean eventList = EVENT_LIST.matcher(text).find() && !DETAILS.matcher(text).find();
        if (eventList) topics.add(Query.SEARCH);
        if (!eventList && WINDOW.matcher(text).find()) topics.add(Query.WINDOW);
        if (DETAILS.matcher(text).find()) topics.add(Query.DETAILS);
        if (topics.isEmpty() && (SEARCH.matcher(text).find() || namedFragment(text, null) != null)) topics.add(Query.SEARCH);
        return List.copyOf(topics);
    }

    public NamedEventMatch findNamedEvent(String question) {
        return match(approved(), Objects.toString(question, ""), null);
    }

    public Result answer(Query query, Long eventId, String question) {
        Objects.requireNonNull(query, "query");
        String text = Objects.toString(question, "");
        if (query == Query.SEARCH) return search(text);

        NamedEventMatch match = match(approved(), text, query);
        if (match.named() && match.options().isEmpty()) {
            return result("未找到匹配的已公开赛事。可核对名称或从赛事列表选择。", new Action("CHOOSE_EVENT", null, null));
        }
        if (match.options().size() == 1) {
            eventId = match.options().get(0).eventId();
        } else if (match.options().size() > 1) {
            final Long selected = eventId;
            if (match.options().stream().noneMatch(option -> Objects.equals(selected, option.eventId()))) {
                return new Result("找到多场匹配的赛事，请选择要查询的一场。", List.of(), match.options(), true);
            }
        }
        if (eventId == null) {
            return result("请选择要查询的赛事。", new Action("CHOOSE_EVENT", null, null));
        }

        Event event = events.findById(eventId);
        if (!approved(event)) {
            return result("这场赛事暂不可查看，可重新选择一场已公开赛事。", new Action("CHOOSE_EVENT", null, null));
        }
        if (!matchesExplicitScope(event, text)) {
            return result("当前赛事与指定年份或地点不匹配。请重新选择赛事。", new Action("CHOOSE_EVENT", null, null));
        }
        return switch (query) {
            case DETAILS -> eventDetails(event);
            case WINDOW -> signupWindow(event);
            case REGULATION -> regulation(event);
            case PROJECTS -> projects(event, text);
            case SCHEDULE, RESULTS, STANDINGS -> publicCompetition(event, query, text);
            case SEARCH -> throw new IllegalStateException("search is resolved before event lookup");
        };
    }

    private Result search(String text) {
        List<Event> publicEvents = approved();
        NamedEventMatch match = match(publicEvents, text, Query.SEARCH);
        if (match.named()) {
            return match.options().isEmpty()
                    ? result("未找到匹配的已公开赛事。可以换个关键词，或打开赛事列表。", new Action("EVENTS", null, null))
                    : new Result("找到以下已公开赛事。", List.of(), match.options(), false);
        }
        return listEvents(publicEvents, text, OPEN_SEARCH.matcher(text).find());
    }

    Result listEvents(String question, boolean openOnly) {
        return listEvents(approved(), question, openOnly || OPEN_SEARCH.matcher(question).find());
    }

    private Result listEvents(List<Event> publicEvents, String text, boolean openOnly) {
        LocalDateTime now = LocalDateTime.now(clock);
        boolean sportsOnly = SPORTS_SEARCH.matcher(text).find();
        boolean upcomingOnly = UPCOMING_SEARCH.matcher(text).find();
        EventScope scope = eventScope(text, List.of());
        List<EventOption> options = publicEvents.stream()
                .filter(scope::matches)
                .filter(event -> !openOnly || isOpen(event, now))
                .filter(event -> !sportsOnly || sportsMeet(event))
                .filter(event -> !upcomingOnly || upcoming(event, now))
                .limit(OPTION_LIMIT).map(this::option).toList();
        if (options.isEmpty()) {
            return result(openOnly ? "当前没有查到正在报名的匹配赛事。" : "当前没有查到匹配的已公开赛事。",
                    new Action("EVENTS", null, null));
        }
        return new Result(openOnly ? "以下赛事正在报名。" : "以下是已公开的赛事。", List.of(), options, false);
    }

    private List<Event> approved() {
        LocalDateTime now = LocalDateTime.now(clock);
        return events.findApproved().stream().filter(MiniappAiPublicEventService::approved)
                .sorted(Comparator.comparing((Event event) -> !isOpen(event, now))
                        .thenComparing(Event::getGameStart, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Event::getId))
                .toList();
    }

    private NamedEventMatch match(List<Event> publicEvents, String question, Query query) {
        String normalized = normalizedEventName(question);
        List<Event> exact = publicEvents.stream()
                .filter(event -> !generalSearch(event.getName()) && normalizedEventName(event.getName()).length() >= 2
                        && normalized.contains(normalizedEventName(event.getName())))
                .toList();
        if (!exact.isEmpty()) {
            List<Event> longest = exact.stream().filter(event -> exact.stream().noneMatch(other -> {
                String name = normalizedEventName(event.getName());
                String otherName = normalizedEventName(other.getName());
                return otherName.length() > name.length() && otherName.contains(name);
            })).toList();
            return matchOptions(question, longest);
        }
        String fragment = namedFragment(question, query);
        if (fragment == null) return new NamedEventMatch(false, List.of());
        String name = normalizedEventName(fragment);
        if (name.isEmpty()) return new NamedEventMatch(false, List.of());
        List<Event> partial = publicEvents.stream()
                .filter(event -> normalizedEventName(event.getName()).contains(name)
                        || (query == Query.SEARCH && normalize(event.getLocation()).contains(name)))
                .toList();
        return matchOptions(question, partial);
    }

    private NamedEventMatch matchOptions(String question, List<Event> candidates) {
        EventScope scope = eventScope(question, candidates.stream().map(Event::getName).toList());
        return new NamedEventMatch(true, candidates.stream().filter(scope::matches)
                .limit(OPTION_LIMIT).map(this::option).toList());
    }

    public boolean matchesExplicitScope(Event event, String question) {
        return event != null && eventScope(question, List.of(Objects.toString(event.getName(), ""))).matches(event);
    }

    boolean hasExplicitScope(String question) {
        return eventScope(question, List.of()).specified();
    }

    private static EventScope eventScope(String question, List<String> eventNames) {
        String text = MiniappAiBirthdateQuestion.withoutBirthDates(question);
        List<Integer> years = YEAR.matcher(text).results().map(match -> Integer.parseInt(match.group(1))).distinct().toList();
        List<String> locations = new ArrayList<>();
        text = YEAR.matcher(QUOTED.matcher(text).replaceAll("")).replaceAll("");
        for (String eventName : eventNames) {
            String bareName = YEAR.matcher(Normalizer.normalize(eventName, Normalizer.Form.NFKC)).replaceAll("").strip();
            if (bareName.isEmpty()) continue;
            int nameAt = text.indexOf(bareName);
            if (nameAt < 0) continue;
            String prefix = PREFIX.matcher(text.substring(0, nameAt).strip()).replaceFirst("").strip();
            Matcher place = LOCATION_PREFIX.matcher(prefix);
            if (place.matches()
                    && placeName(place.group(1))) {
                locations.add(place.group(1).strip());
            }
            text = text.replace(bareName, "");
        }
        Matcher place = LOCATION_MARKER.matcher(text);
        while (place.find()) {
            String location = place.group(1).strip().replaceFirst("的$", "");
            if (placeName(location)) locations.add(location);
        }
        return new EventScope(years, locations.stream().distinct().toList());
    }

    private static boolean placeName(String text) {
        String name = text.strip();
        return name.length() >= 2 && PLACE_NAME.matcher(name).matches() && !generalSearch(name)
                && !name.matches(".*(?:哪[里儿些个]|什么|截止|报名|规程|时候|赛事|比赛|公开赛|运动会|知道|[我的这那]个).*");
    }

    private static String normalizedEventName(String value) {
        return normalize(YEAR.matcher(Normalizer.normalize(value, Normalizer.Form.NFKC)).replaceAll(""));
    }

    private record EventScope(List<Integer> years, List<String> locations) {
        private boolean specified() {
            return !years.isEmpty() || !locations.isEmpty();
        }

        private boolean matches(Event event) {
            Integer year = event.getGameStart() != null ? Integer.valueOf(event.getGameStart().getYear())
                    : event.getDate() == null ? null : event.getDate().getYear();
            return (years.isEmpty() || (years.size() == 1 && year != null && years.contains(year)))
                    && locations.stream().allMatch(location -> locationMatches(event.getLocation(), location));
        }
    }

    private static boolean locationMatches(String actual, String requested) {
        String address = normalize(actual);
        String place = normalize(requested);
        if (address.equals(place)) return true;
        int index = address.indexOf(place);
        if (index < 0) return false;
        String remainder = address.substring(index + place.length());
        return !remainder.matches("^(?:路|街|巷|弄|大道).*");
    }

    private static String namedFragment(String question, Query query) {
        Matcher quoted = QUOTED.matcher(question);
        while (quoted.find()) {
            String title = quoted.group(1);
            if (!generalSearch(title) && (query == Query.SEARCH || NAMED_TAIL.matcher(title).matches())) return title;
        }
        String text = YEAR.matcher(MiniappAiBirthdateQuestion.withoutBirthDates(question)).replaceAll("");
        text = QUOTED.matcher(text).replaceAll(" ").strip().replaceFirst("^的\\s*", "");
        text = PREFIX.matcher(text).replaceFirst("")
                .replaceFirst("[\\s?？!！。，,.]+$", "");
        Matcher tail = NAMED_TAIL.matcher(text);
        if (tail.lookingAt() && !generalSearch(tail.group(1))
                && !trackResultSubject(tail.group(1), query)) return tail.group(1);
        if (query == Query.SEARCH && !EVENT_LIST.matcher(text).find()
                && PREFIX.matcher(question.strip()).find() && text.length() >= 2 && text.length() <= 64) {
            String term = SEARCH_SUFFIX.matcher(text).replaceFirst("");
            if (!generalSearch(term)) return term;
        }
        return null;
    }

    private static boolean trackResultSubject(String fragment, Query query) {
        return (query == null || query == Query.RESULTS || query == Query.SCHEDULE)
                && fragment.matches(".*(?:比赛|赛事|预赛|初赛|决赛|复赛|资格赛)$")
                && MiniappAiTrackResultQuery.mentionsProject(fragment);
    }

    private static boolean generalSearch(String term) {
        return term.isBlank() || GENERAL_SEARCH.matcher(term).matches() || REGULATION.matcher(term).matches()
                || OPEN_SEARCH.matcher(term).matches() || RESULTS.matcher(term).matches() || SCHEDULE.matcher(term).matches()
                || TRACK_PROJECT_ONLY.matcher(term).matches();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(Objects.toString(value, ""), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{P}]+", "");
    }

    private Result eventDetails(Event event) {
        List<String> facts = new ArrayList<>();
        if (event.getGameStart() != null) {
            facts.add("比赛时间 " + date(event.getGameStart())
                    + (event.getGameEnd() == null ? "" : " 至 " + date(event.getGameEnd())));
        } else if (event.getDate() != null) {
            facts.add("比赛日期 " + event.getDate());
        }
        if (present(event.getLocation())) facts.add("地点 " + event.getLocation());
        if (present(event.getHost())) facts.add("主办方 " + event.getHost());
        if (present(event.getContact())) facts.add("主办方公开联系方式 " + event.getContact());
        String summary = facts.isEmpty() ? "暂未查询到公开的比赛时间或地点。" : String.join("\n", facts);
        return result(title(event) + "\n" + summary, action("EVENT_DETAIL", event));
    }

    private Result signupWindow(Event event) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime start = event.getSignupStart();
        LocalDateTime end = event.getSignupEnd();
        String status = "ended".equals(event.getStatus()) || afterDeadline(event, now) ? "报名已截止"
                : "upcoming".equals(event.getStatus()) || (start != null && now.isBefore(start)) ? "报名尚未开始"
                : present(event.getStatus()) && !"open".equals(event.getStatus()) ? "当前赛事不可报名"
                : isOpen(event, now) ? "当前在报名时间内" : "暂时无法确认当前是否还能报名";
        String period = start != null && end != null ? "报名时间 " + date(start) + " 至 " + date(end) + "（北京时间）。"
                : (start == null ? "报名开始时间未公布。" : "报名开始 " + date(start) + "（北京时间）。")
                + (end == null ? "报名截止时间未公布。" : "报名截止 " + date(end) + "（北京时间）。");
        return result(title(event) + status + "。" + period, action("EVENT_SIGNUP", event));
    }

    private static boolean isOpen(Event event, LocalDateTime now) {
        return "open".equals(event.getStatus()) && event.getSignupStart() != null && event.getSignupEnd() != null
                && !now.isBefore(event.getSignupStart()) && !afterDeadline(event, now);
    }

    private static boolean afterDeadline(Event event, LocalDateTime now) {
        LocalDateTime deadline = event.getSignupEnd();
        return deadline != null && (sportsMeet(event) ? !now.isBefore(deadline) : now.isAfter(deadline));
    }

    private static boolean upcoming(Event event, LocalDateTime now) {
        if (event.getGameEnd() != null) return !now.isAfter(event.getGameEnd());
        if (event.getGameStart() != null) return !now.toLocalDate().isAfter(event.getGameStart().toLocalDate());
        return event.getDate() != null && !now.toLocalDate().isAfter(event.getDate());
    }

    private Result regulation(Event event) {
        return event.hasRegulation()
                ? result(title(event) + "已发布赛事规程，可打开主办方原文件。", action("REGULATION", event))
                : result(title(event) + "暂未查询到已发布的赛事规程。", action("EVENT_DETAIL", event));
    }

    private Result projects(Event event, String question) {
        if (sportsMeet(event)) {
            if (event.hasRegulation()) {
                return result("请在主办方发布的赛事规程中核对" + title(event) + "的参赛项目和组别。",
                        action("REGULATION", event));
            }
            return result(title(event) + "的参赛项目和组别请在运动会报名页查看。",
                    action("EVENT_SIGNUP", event));
        }
        List<Contest> eventContests = contests.findByEventId(event.getId()).stream()
                .filter(item -> Objects.equals(item.getEventId(), event.getId()) && item.getId() != null && present(item.getName()))
                .toList();
        if (eventContests.isEmpty()) {
            return result(title(event) + "暂未查询到比赛项目。", action("EVENT_DETAIL", event));
        }
        String normalized = normalize(question);
        List<Contest> named = eventContests.stream().filter(item -> normalized.contains(normalize(item.getName()))).toList();
        List<Contest> chosen = named.isEmpty() ? eventContests : named;
        List<ContestGroup> eventGroups = groups.findByEventId(event.getId()).stream()
                .filter(group -> Objects.equals(group.getEventId(), event.getId()) && group.getId() != null
                        && present(group.getName()) && chosen.stream().anyMatch(item -> Objects.equals(item.getId(), group.getContestId())))
                .toList();
        List<Long> groupIds = eventGroups.stream().map(ContestGroup::getId).toList();
        Map<Long, List<ContestGroupItem>> items = groupIds.isEmpty() ? Map.of()
                : levels.findByContestGroupIds(groupIds).stream()
                .filter(item -> Objects.equals(item.getEventId(), event.getId()) && groupIds.contains(item.getContestGroupId()))
                .collect(Collectors.groupingBy(ContestGroupItem::getContestGroupId));
        List<String> lines = new ArrayList<>();
        for (Contest contest : chosen) {
            List<ContestGroup> contestGroups = eventGroups.stream()
                    .filter(group -> Objects.equals(group.getContestId(), contest.getId())).toList();
            if (contestGroups.isEmpty()) lines.add(contest.getName() + "（暂无组别配置）");
            for (ContestGroup group : contestGroups) {
                lines.add(contest.getName() + " · " + group.getName()
                        + (present(group.getYears()) && !"-".equals(group.getYears()) ? "（" + group.getYears() + "）" : "")
                        + groupLevels(group, items.getOrDefault(group.getId(), List.of())));
            }
        }
        return result(title(event) + "的项目和组别\n" + snippet(lines),
                action("EVENT_SIGNUP", event), event.hasRegulation() ? action("REGULATION", event) : null);
    }

    private String groupLevels(ContestGroup group, List<ContestGroupItem> configured) {
        if (!configured.isEmpty()) {
            List<String> labels = configured.stream().filter(item -> present(item.getItemName()))
                    .map(item -> item.getItemName().strip()).distinct().toList();
            if (!labels.isEmpty()) {
                return " · 级别 " + labels.stream().limit(4).collect(Collectors.joining("、"))
                        + (labels.size() > 4 ? "等" : "");
            }
        }
        List<String> legacy = new ArrayList<>();
        if (present(group.getMaleItems())) legacy.add("男子 " + shorten(group.getMaleItems(), 55));
        if (present(group.getFemaleItems())) legacy.add("女子 " + shorten(group.getFemaleItems(), 55));
        return legacy.isEmpty() ? "" : " · " + String.join("，", legacy);
    }

    private Result publicCompetition(Event event, Query query, String question) {
        String category = switch (query) {
            case SCHEDULE -> "赛程";
            case RESULTS -> "比赛成绩";
            case STANDINGS -> "团体榜";
            default -> throw new IllegalArgumentException("expected a public competition section");
        };
        if (!sportsMeet(event)) {
            String type = query == Query.SCHEDULE ? "EVENT_MATCHES" : "EVENT_MEDALS";
            String label = query == Query.SCHEDULE ? "对阵表" : "奖牌榜";
            return result("可在" + title(event) + "的" + label + "查看编排平台公布的信息。", action(type, event));
        }
        String section = query.name().toLowerCase(Locale.ROOT);
        Action open = action("SPORTS_MEET_" + query.name(), event);
        if (query == Query.RESULTS) return publicResults(event, question, open);
        Map<String, Object> data;
        try {
            data = meets.publicDataForAssistant(event.getId(), section, 100);
        } catch (IllegalArgumentException | IllegalStateException failure) {
            return unavailable(event, category, open);
        }
        String status = Objects.toString(data.get("status"), "");
        return switch (status) {
            case "UNLINKED" -> result(title(event) + "的" + category + "发布渠道尚未关联。", open);
            case "UNPUBLISHED" -> result(title(event) + "的" + category + "尚未公开。", open);
            case "AVAILABLE" -> published(event, query, category, question, data, open);
            default -> unavailable(event, category, open);
        };
    }

    private Result published(Event event, Query query, String category, String question, Map<String, Object> data, Action open) {
        if (!(data.get("items") instanceof List<?> items)) {
            return unavailable(event, category, open);
        }
        Matcher project = TRACK_PROJECT.matcher(question);
        String keyword = query != Query.STANDINGS && project.find() ? normalize(project.group()).replace("米", "m") : "";
        Matcher gender = TRACK_GENDER.matcher(question);
        String genderKeyword = query != Query.STANDINGS && gender.find() ? gender.group() : "";
        LocalDate day = query == Query.SCHEDULE ? scheduleDay(question) : null;
        List<String> lines = items.stream().filter(Map.class::isInstance).map(row -> (Map<?, ?>) row)
                .filter(row -> keyword.isEmpty() || normalize(field(row, "eventName")).replace("米", "m").contains(keyword))
                .filter(row -> genderKeyword.isEmpty() || field(row, "eventName").contains(genderKeyword))
                .filter(row -> day == null || field(row, "time").startsWith(day.toString()))
                .map(row -> competitionLine(query, row)).filter(line -> !line.isEmpty()).toList();
        if (lines.isEmpty()) {
            String suffix = items.isEmpty() ? "当前没有可展示的公开" + category + "条目。"
                    : "本次读取的公开" + category + "中未找到匹配条目，可打开页面继续查找。";
            return result(title(event) + suffix, open);
        }
        boolean paged = data.get("total") instanceof Number count && count.longValue() > items.size();
        String details = snippet(lines) + (paged && lines.size() <= CONTENT_LIMIT ? "\n更多条目可打开页面查看。" : "");
        return result(title(event) + "公开" + category + "\n" + details, open);
    }

    private Result publicResults(Event event, String question, Action open) {
        String text = Normalizer.normalize(question, Normalizer.Form.NFKC)
                .replace(Normalizer.normalize(event.getName(), Normalizer.Form.NFKC), "");
        text = YEAR.matcher(text).replaceAll("").replaceFirst("^[《「『“\"]?[》」』”\"]", "");
        MiniappAiTrackResultQuery query = MiniappAiTrackResultQuery.parse(text);
        if (query.unclear()) {
            return result("请确认要查的项目、轮次或选手姓名。", open);
        }
        if (query.position() > 0 && query.project().isEmpty()) {
            return result("请先告诉我比赛项目，再查询该项目的名次。", open);
        }
        List<Map<?, ?>> matches = new ArrayList<>();
        long total = -1;
        boolean complete = false;
        try {
            for (int page = 1; page <= RESULT_PAGE_LIMIT; page++) {
                Map<String, Object> data = meets.publicResultsForAssistant(event.getId(), page, RESULT_PAGE_SIZE,
                        query.sourceProjectToken(), query.sourcePersonToken());
                String status = Objects.toString(data.get("status"), "");
                if ("UNPUBLISHED".equals(status)) return result(title(event) + "的比赛成绩尚未公开。", open);
                if ("UNLINKED".equals(status)) return result(title(event) + "的比赛成绩发布渠道尚未关联。", open);
                if (!"AVAILABLE".equals(status) || !(data.get("items") instanceof List<?> items)
                        || !(data.get("total") instanceof Number count) || count.longValue() < 0
                        || !(data.get("page") instanceof Number actualPage) || actualPage.intValue() != page
                        || !(data.get("pageSize") instanceof Number actualSize) || actualSize.intValue() != RESULT_PAGE_SIZE
                        || (total >= 0 && total != count.longValue())) {
                    return unavailable(event, "比赛成绩", open);
                }
                total = count.longValue();
                long remaining = total - (long) (page - 1) * RESULT_PAGE_SIZE;
                if (remaining < 0 || items.size() != Math.min(RESULT_PAGE_SIZE, remaining)) {
                    return unavailable(event, "比赛成绩", open);
                }
                items.stream().filter(Map.class::isInstance).map(item -> (Map<?, ?>) item)
                        .filter(query::projectMatches).filter(query::participantMatches).filter(query::roundMatches)
                        .forEach(matches::add);
                complete = remaining <= RESULT_PAGE_SIZE;
                if (complete || !query.filtered() || (!query.needsCompleteQuery() && matches.size() > CONTENT_LIMIT)) break;
            }
        } catch (IllegalArgumentException | IllegalStateException failure) {
            return unavailable(event, "比赛成绩", open);
        }
        if (!complete && query.needsCompleteQuery()) {
            return result(title(event) + "公开成绩条目较多，暂时无法完整核对这项查询。可打开成绩页继续查找。", open);
        }
        if (query.position() > 0) {
            long projects = matches.stream().map(this::resultProjectKey).distinct().count();
            if (projects > 1) return result("有多个符合的比赛项目或组别，请确认要查哪一个。", open);
            List<String> rounds = matches.stream().map(row -> MiniappAiTrackResultQuery.roundKey(field(row, "round")))
                    .distinct().toList();
            if (rounds.stream().filter(MiniappAiPublicEventService::present).count() > 1) {
                return result("查到多个轮次（" + String.join("、", rounds) + "），请确认要查哪个轮次的名次。", open);
            }
            if (rounds.stream().anyMatch(round -> round.isBlank() || "—".equals(round))) {
                return result("公开成绩没有注明完整轮次，暂时无法核对该名次。", open);
            }
        }
        if (!query.person().isEmpty() && ambiguousParticipant(matches)) {
            return result("查到多个同名条目，请提供更具体的项目、组别或单位，或打开成绩页核对。", open);
        }
        List<String> lines = matches.stream().filter(query::positionMatches)
                .map(row -> competitionLine(Query.RESULTS, row)).filter(MiniappAiPublicEventService::present).toList();
        if (lines.isEmpty()) {
            String suffix = !complete ? "已读取的公开成绩中未找到匹配条目，可打开成绩页继续查找。"
                    : total == 0 && !query.filtered() ? "当前没有可展示的公开比赛成绩。"
                    : "公开比赛成绩中未找到符合条件的条目。";
            return result(title(event) + suffix, open);
        }
        return result(title(event) + "公开比赛成绩\n" + snippet(lines)
                + (!complete && lines.size() <= CONTENT_LIMIT ? "\n更多条目可打开页面查看。" : ""), open);
    }

    private String resultProjectKey(Map<?, ?> row) {
        String id = field(row, "projectId");
        return id.isEmpty() ? normalize(field(row, "eventName")).replace("米", "m") : id;
    }

    private boolean ambiguousParticipant(List<Map<?, ?>> rows) {
        if (rows.size() < 2) return false;
        List<String> identities = rows.stream().map(row -> field(row, "participantKey")).distinct().toList();
        return identities.size() != 1 || identities.get(0).isEmpty();
    }

    private LocalDate scheduleDay(String question) {
        LocalDate today = LocalDate.now(clock);
        if (question.contains("明天")) return today.plusDays(1);
        if (question.contains("后天")) return today.plusDays(2);
        return question.contains("今天") ? today : null;
    }

    private String competitionLine(Query query, Map<?, ?> row) {
        String first = field(row, query == Query.STANDINGS ? "team" : "eventName");
        if (!present(first)) return "";
        return switch (query) {
            case SCHEDULE -> join(first, field(row, "round"), field(row, "group"),
                    scheduleTime(field(row, "time")), field(row, "site"),
                    Boolean.TRUE.equals(row.get("pendingQualification")) ? "有待确认的晋级席位" : "");
            case RESULTS -> join(first, field(row, "round"), field(row, "group"), field(row, "name"),
                    field(row, "unit"), resultValue(row));
            case STANDINGS -> join(first, labeled(row, "金牌 ", "gold"), labeled(row, "银牌 ", "silver"),
                    labeled(row, "铜牌 ", "bronze"), labeled(row, "积分 ", "points"));
            default -> "";
        };
    }

    private String scheduleTime(String value) {
        Matcher match = DATE_TIME_PREFIX.matcher(value);
        return match.find() ? match.group().replace('T', ' ') : value;
    }

    private String resultValue(Map<?, ?> row) {
        return switch (field(row, "status")) {
            case "", "VALID" -> join(field(row, "result"),
                    present(field(row, "roundRank")) ? labeled(row, "本轮第 ", "roundRank") + " 名" : "",
                    present(field(row, "groupRank")) ? labeled(row, "本组第 ", "groupRank") + " 名" : "");
            case "DNS" -> "未参赛";
            case "DNF" -> "未完成";
            case "DQ", "DSQ" -> "取消资格";
            case "FOUL" -> "犯规";
            case "NM", "NH", "INVALID" -> "无有效成绩";
            case "RET", "RETIRED" -> "中途退出";
            case "WITHDRAWN" -> "退赛";
            default -> "成绩待确认";
        };
    }

    private String labeled(Map<?, ?> row, String label, String key) {
        String value = field(row, key);
        return value.isEmpty() ? "" : label + value;
    }

    private String field(Map<?, ?> row, String key) {
        Object value = row.get(key);
        return value instanceof String || value instanceof Number ? shorten(value.toString(), 80) : "";
    }

    private String join(String... parts) {
        return Arrays.stream(parts).filter(MiniappAiPublicEventService::present).collect(Collectors.joining(" · "));
    }

    private String snippet(List<String> lines) {
        return lines.stream().limit(CONTENT_LIMIT).collect(Collectors.joining("\n"))
                + (lines.size() > CONTENT_LIMIT ? "\n更多条目可打开页面查看。" : "");
    }

    private String shorten(String value, int size) {
        return value.length() > size ? value.substring(0, size) + "…" : value;
    }

    private EventOption option(Event event) {
        return new EventOption(event.getId(), event.getName(), event.getLocation(), event.getGameStart());
    }

    private Result result(String answer, Action... actions) {
        return new Result(answer, Arrays.stream(actions).filter(Objects::nonNull).toList(), List.of(), false);
    }

    private Result unavailable(Event event, String category, Action open) {
        return new Result(title(event) + "的" + category + "暂时无法读取，可稍后重试。", List.of(open), List.of(), false, true);
    }

    private Action action(String type, Event event) {
        return new Action(type, event.getId(), null);
    }

    private static boolean approved(Event event) {
        return event != null && event.getId() != null && present(event.getName()) && "approved".equals(event.getAuditStatus());
    }

    private static boolean sportsMeet(Event event) {
        return "SPORTS_MEET".equals(event.getRegistrationMode());
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private String title(Event event) {
        return "「" + event.getName() + "」";
    }

    private String date(LocalDateTime at) {
        return at.format(DATE_TIME);
    }
}
