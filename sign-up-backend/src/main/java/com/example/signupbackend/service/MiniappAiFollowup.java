package com.example.signupbackend.service;

import com.example.signupbackend.service.MiniappAiConversationStore.Intent;
import com.example.signupbackend.service.MiniappAiConversationStore.State;
import com.example.signupbackend.service.MiniappAiRosterService.Filter;
import com.example.signupbackend.service.MiniappAiRosterService.QueryMode;
import com.example.signupbackend.service.MiniappAiRosterService.SignupType;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MiniappAiFollowup {
    private static final Pattern OWN = Pattern.compile("本单位|我们单位|我单位|本队|我们队|本校|我们|咱们");
    private static final String OWN_UNIT = "(?:(?:本|我)(?:单位|校|队)|(?:(?:我们|咱们)的?|我(?:的|所在的?|家))"
            + "(?:单位|学校|学院|队伍|俱乐部|道馆|队)|我们|咱们)";
    private static final Pattern OWN_SIGNUP_UNIT = Pattern.compile(OWN_UNIT);
    private static final Pattern OWN_EXCLUDED = Pattern.compile(
            "^(?:(?:除(?:了|去)?|排除|不算|不含)" + OWN_UNIT + "(?:以外|之外|外)?|"
                    + OWN_UNIT + "(?:以外|之外|除外))[，,、]?");
    private static final Pattern OTHER_SCOPE = Pattern.compile("公开(?![赛组])|公示|主办方|全场|全部单位|所有单位|"
            + "(?:其他|其它|别的)(?:单位|队伍|学校|赛事|比赛)|另一(?:个|所|支|家)?(?:单位|学校|队伍|队)|另外一场|另一场|换一场|换个赛事|换个比赛");
    private static final Pattern PUBLIC_ROSTER = Pattern.compile(
            "(?:公开(?![赛组])|公示|主办方).{0,12}(?:报名|参赛)?名单|名单.{0,10}(?:公开(?![赛组])|公示)|^(?:查看|查|看)?赛事公开名单[？?。！!]*$");
    private static final String UNIT = "(?:单位|学校|校队|球队|队伍|代表队|代表团|俱乐部|培训机构|机构|道馆|幼儿园|小学|中学|学院|大学|院系|团队|协会|社团|队)";
    private static final String OTHER_UNIT = "(?:其他|其它|其余|别的|非本|另外(?:的|[一两几]?[个家所支])?|另[一两几]?[个家所支]?"
            + "|更多的?|外(?:地|省|市)的?)(?:参赛)?" + UNIT + "|外校|别校|别家(?:单位)?|别队|外单位|外队";
    private static final Pattern EXPLICIT_OTHER_UNIT = Pattern.compile(OTHER_UNIT);
    private static final Pattern PUBLIC_UNIT_SCOPE = Pattern.compile(OTHER_UNIT
            + "|(?:哪(?:些|几[个家所支]?|[个家所支])|(?:多少|几)[个家所支]?|各个?|所有|全部)(?:参赛)?" + UNIT);
    private static final Pattern UNIT_REGISTRATION = Pattern.compile(
            "报名|参赛|参报|报(?:了(?:名|参赛)?|没报|名没|过名?|上(?:名)?|的名)|"
                    + "(?:已经|已|都|也|有|没)报|(?:已|有|没)提交|提交(?:了|过)?审核|(?:确认|提交)(?:了)?参赛|"
                    + "参加(?:了|过|这场|本场|这个|比赛|赛事)|(?:审核|过审|通过)(?:了|没|了吗)|(?:^|有|的)名单|(?:有没有|有无)报");
    private static final String REGISTERED_UNITS = "(?:已报名|报名|参赛|报(?:过|了)(?:这(?:场|次)|本(?:场|次))(?:比赛|赛事)?)(?:的)?" + UNIT;
    private static final Pattern UNIT_LIST = Pattern.compile(
            REGISTERED_UNITS + "(?:(?:都|总共|一共)?(?:名单|列表|数量|总数|统计|有谁|有哪些|有哪几|有多少|有几|是谁))"
                    + "|(?:查询|查看|看看|看下|查一下|看一下|查|列出|列一下).{0,8}" + REGISTERED_UNITS + "(?:[吗么嘛呢]?$)"
                    + "|(?:哪(?:些|几[个家所支]?)|多少|几)[个家所支]?" + REGISTERED_UNITS);
    private static final Pattern NAMED_UNIT_SIGNUP = Pattern.compile(
            "[\\p{IsHan}a-zA-Z0-9·]{2,28}(?:学校|俱乐部|幼儿园|小学|中学|学院|大学|道馆|体校)"
                    + "(?:的|有没有|是否|已经|已|目前|现在|到底|也|都){0,4}"
                    + "(?:报名(?:情况|名单|人数|进度|状态|记录|了吗|了没有|了没|没有|没|吗)|报(?:没报|过名?|上名?|了名?)|参赛了吗|提交报名了吗)[吗么嘛呢]?$");
    private static final Pattern UNIT_SIGNUP_RULE = Pattern.compile(
            "(?:怎么|怎样|如何|何时|什么时候|几号)(?!(?:查|看|了解|确认|核对)).{0,8}(?:报名|参赛|参加|提交)(?!名单|情况|人数)"
                    + "|(?:是否可以|是否能|能否|能不能|可否|可不可以|是否允许|允不允许|允许|能|可以|有资格|有机会)"
                    + "(?:自行|直接|自己|单独|继续|同时|一起|再|在此|补|正常|也|还|提前){0,2}(?:报(?:名)?|参赛|参加|提交)"
                    + "|(?:接受|允许|支持|面向|开放给|仅限).{0,8}" + UNIT + "(?:的)?(?:报名|参赛)"
                    + "|报名.{0,4}(?:时间|日期|开始|开放|结束|关闭|截止|流程|入口|步骤|费用|资格|条件|限制|要求|材料|填|改|表格)|(?:报名|参赛)后"
                    + "|(?:参加|参赛|报名).{0,8}(?:需要|有什么|有啥).{0,4}(?:资格|条件|规则|要求|材料)"
                    + "|(?:参赛|报名)(?:资格|条件|规则|要求)|(?:单位|学校|团队)填(?:写)?|(?:如何|怎么|怎样)(?:登记|填|选择)");
    private static final String CAPABILITY_ACTION = "(?:问|查(?:得到|询|看)?|咨询|解答|回答|了解|提供|做|处理)";
    private static final String CAPABILITY_TOPIC = "(?:问题|查询|信息|内容|事情|话题|功能|服务|东西|事)";
    private static final String UNSPECIFIED_TOPIC = "(?:其他|其它|别的|其余|另外)";
    private static final String WHAT = "(?:什么|哪些|啥)";
    private static final List<Pattern> CAPABILITIES = List.of(
            Pattern.compile("(?:(?:还|都|具体|一共)*(?:能(?:够|不能)?|可以|会|支持)(?:帮(?:我|我们)|替我)?)?"
                    + CAPABILITY_ACTION + "些?" + WHAT + "(?:(?:类型|种类|样)的?)?" + UNSPECIFIED_TOPIC + "?(?:的?" + CAPABILITY_TOPIC + ")?"),
            Pattern.compile("(?:还|都)?(?:能|可以|支持)(?:帮我)?" + WHAT + CAPABILITY_TOPIC + "?"),
            Pattern.compile("(?:还)?有(?:没有)?(?:" + WHAT + UNSPECIFIED_TOPIC + "?|" + UNSPECIFIED_TOPIC + ")(?:的?"
                    + CAPABILITY_TOPIC + ")?(?:可以|能|可供)" + CAPABILITY_ACTION + "的?"),
            Pattern.compile(UNSPECIFIED_TOPIC + "(?:的?" + CAPABILITY_TOPIC + ")?(?:都|就|也|还)?(?:不能|不可以|可以|能)" + CAPABILITY_ACTION),
            Pattern.compile("(?:还?(?:能(?:够|不能)?|可以|可不可以|支持))?" + CAPABILITY_ACTION + "(?:你(?:们)?)?(?:点|些)?"
                    + UNSPECIFIED_TOPIC + "(?:的?" + CAPABILITY_TOPIC + ")?(?:行|可以)?"),
            Pattern.compile("(?:是不是|难道)?(?:就)?(?:只|仅)(?:能|可以|支持)" + CAPABILITY_ACTION
                    + "(?:这些|这个|这几[个种项]|报名(?:相关|那点事|的?(?:问题|事|步骤|时间|流程|条件))?)"),
            Pattern.compile("(?:有)?" + WHAT + "(?:可查的)?(?:功能|用处|能力|用)|(?:能|可以|支持)?" + CAPABILITY_ACTION + "的(?:范围|类型)(?:是)?"
                    + WHAT + "|怎么用|(?:使用|答疑|查询|提问)范围"),
            Pattern.compile("(?:(?:能|可以)(?:帮我)?)?(?:介绍|说明)(?:一下)?(?:你|自己|这个助手|(?i:AI)?报名助手)?的?(?:功能|能做什么|能查什么)"));
    private static final Pattern QUOTED_EVENT = Pattern.compile(
            "[《「『“\"][^》」』”\"]{0,96}(?:公开赛|锦标赛|邀请赛|运动会|联赛|赛事|杯)[^》」』”\"]{0,96}[》」』”\"]");
    private static final String COUNT_WORDS = "(?:多少(?:个)?人|几(?:个|名|位)?(?:人|运动员|队员|选手)|人数|"
            + "多少(?:个|名|位)(?:运动员|队员|选手))";
    private static final Pattern COUNT = Pattern.compile(COUNT_WORDS);
    private static final Pattern SHORT_COUNT = Pattern.compile("^(?:(?:那|现在|当前|筛选后|这组|这个组|本组|本单位|我们|一共|总共|"
            + "合计|大概|还剩|还有|剩|有))*" + COUNT_WORDS + "(?:(?:已|已经)?报名了?|参赛|了|呢|是多少|还有多少)?$");
    private static final Pattern PENDING = Pattern.compile("没(?:有)?审核|未审核|待审核|审核中|等(?:待)?审核|还在审核");
    private static final Pattern TOTAL = Pattern.compile("^(?:那)?(?:总共|一共|合计)(?:呢|是多少)?$");
    private static final Pattern RESET = Pattern.compile("^(?:那)?(?:看全部|看所有人|全部|全部名单|取消筛选|清除筛选|不筛选)(?:呢|吧)?$");
    private static final Pattern REPEAT = Pattern.compile("^(?:那)?(?:名单呢|报名名单呢|还有谁|都有谁)$");
    private static final Pattern OUTSIDE_ROSTER = Pattern.compile(
            "赛程|规程|简章|截止|地点|报名时间|成绩|名次|获奖|奖牌|资格|出生|能报|可以报|晋级|团体榜|没报名|未报名|没报上|迟到|退赛|"
                    + "审核意见|驳回原因|退回原因|怎么|如何|撤回|登录|名册|导出|模板");
    private static final Pattern FILTER_PREFIX = Pattern.compile(
            "^(?:的|那|请问|请帮我|帮我|查一下|看看|查看|只看|仅看|筛选|切换到|换成|按|本单位|我们单位|我单位|本队|我们队|本校|我们|咱们)+");
    private static final String LABEL = "[\\p{IsHan}0-9A-Za-z· -]{1,22}?";
    private static final Pattern EXPLICIT_FILTER = Pattern.compile(
            "^[「『“《]?((?:个人|混双|团体)(?:组|项目|赛)|" + LABEL + "(?:组别|组|项目))[」』”》]?"
                    + "(?!别)(?=有|还|待|未|已|报|参|的|名单|人数|呢|就|及|和|[、,，:：\\s]|$)");
    private static final Pattern FILTER = Pattern.compile(
            "^(?:那)?(?:(?:只|仅)看|筛选|看一下|看|查看|切换到|换成)?[「『“《]?([\\p{IsHan}0-9A-Za-z· -]{1,22}?)"
                    + "[」』”》]?(?:有(?:多少人|几个人)|多少人|呢|就行|就好)?$");
    private static final Pattern SHORT_TYPE_OR_GROUP = Pattern.compile(
            "^(?:那)?(?:个人(?:组|项目|赛)?|混双(?:组|项目)?|团体(?:组|项目|赛)?|[\\p{IsHan}0-9A-Za-z· -]{1,18}组)(?:呢)?$");
    private static final Pattern FILTER_COMMAND = Pattern.compile("^(?:那)?(?:只看|仅看|筛选|切换到|换成).+");
    private static final Pattern PERSON = Pattern.compile(
            "^(?:那|看看|查一下|名单里有)([\\p{IsHan}·]{2,8})(?:呢|吗|有没有报名|报了什么项目)$");
    private static final Pattern REF_EVENT = Pattern.compile("^(?:那|这场|这场赛事|这个赛事)?(?:什么时候截止|还来得及吗|还来得及报名吗|截止了没|还能报吗|"
            + "什么时候比赛|什么时候开赛|几点开赛|规程呢|规则呢|成绩呢|赛程呢|结果呢|组别呢|项目呢)(?:呢)?$");

    private MiniappAiFollowup() {
    }

    static boolean publicRoster(String question) {
        return PUBLIC_ROSTER.matcher(QUOTED_EVENT.matcher(question).replaceAll("")).find();
    }

    static boolean otherUnitSignups(String question) {
        String text = QUOTED_EVENT.matcher(question).replaceAll("").replaceAll("\\s+", "");
        String outsideOwn = OWN_EXCLUDED.matcher(text).replaceFirst("");
        boolean excludesOwnUnit = !outsideOwn.equals(text);
        for (String clause : outsideOwn.split("[，,。；;？！!?]")) {
            if (UNIT_SIGNUP_RULE.matcher(clause).find() || asksCompetition(clause)) continue;
            if (excludesOwnUnit && clause.matches("(?:还有|另有|有谁).*(?:报名|参赛|报了|报过|报上).*")) return true;
            boolean own = OWN_SIGNUP_UNIT.matcher(clause).find();
            if (!own && (UNIT_LIST.matcher(clause).find() || NAMED_UNIT_SIGNUP.matcher(clause).find())) {
                return true;
            }
            Matcher scope = (own ? EXPLICIT_OTHER_UNIT : PUBLIC_UNIT_SCOPE).matcher(clause);
            if (scope.find() && UNIT_REGISTRATION.matcher(scope.replaceAll(" ")).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean asksCompetition(String text) {
        return MiniappAiPublicEventService.classifyAll(text).stream().anyMatch(query -> switch (query) {
            case SCHEDULE, RESULTS, STANDINGS -> true;
            default -> false;
        });
    }

    static boolean capabilityQuestion(String question) {
        String text = question.replaceAll("\\s+", "")
                .replaceFirst("[。？！?!吗嘛呢啊呀吧]+$", "").replaceFirst("([^什怎])么$", "$1")
                .replaceFirst("^(?:请问(?:一下)?|想问一下|我想知道|请)[，,：:]?", "")
                .replaceFirst("^(?:那|所以|对了|另外)[，,]?", "")
                .replaceFirst("^(?:除了[^，,]{1,32}?|[^，,]{1,32}(?:之外|以外))[，,]?(?=你|我|还|其他|其它|别的)", "")
                .replaceFirst("^(?:你们?|我|这里|这儿|这个(?:报名)?助手|(?i:AI)?报名助手)", "")
                .replaceFirst("[，,、](?:不能|不可以|不支持)(?:查|查询|问|回答)(?:什么|哪些)(?:内容|信息|问题)?$", "");
        return CAPABILITIES.stream().anyMatch(pattern -> pattern.matcher(text).matches());
    }

    static RosterQuery rosterQuery(String question, State state, Long eventId) {
        String text = compact(QUOTED_EVENT.matcher(question).replaceAll(""));
        if (OTHER_SCOPE.matcher(text).find() || OUTSIDE_ROSTER.matcher(text).find()) return null;
        boolean inRoster = state != null && state.intent() == Intent.ROSTER;
        boolean ownScope = inRoster || OWN.matcher(text).find();
        Filter previous = inRoster && state.filter() != null ? state.filter() : Filter.NONE;
        boolean count = COUNT.matcher(text).find() || inRoster && TOTAL.matcher(text).matches();
        ExplicitFilter explicit = explicitFilter(text, previous);
        Filter current = explicit == null ? previous : explicit.filter();
        boolean ambiguous = explicit != null && explicit.ambiguous();
        if (count && PENDING.matcher(text).find()) {
            return new RosterQuery(QueryMode.PENDING_COUNT, current, null, ownScope, ambiguous, explicit != null);
        }
        if (inRoster && RESET.matcher(text).matches()) return new RosterQuery(QueryMode.ROSTER, Filter.NONE, null, true, false, true);
        if (inRoster && REPEAT.matcher(text).matches()) return new RosterQuery(QueryMode.ROSTER, previous, null, true, false, false);
        if (explicit != null && (count || text.contains("名单"))) {
            return new RosterQuery(count ? QueryMode.COUNT : QueryMode.ROSTER, current, null, ownScope, ambiguous, true);
        }
        if (!text.contains("名单") && (FILTER_COMMAND.matcher(text).matches() || SHORT_TYPE_OR_GROUP.matcher(text).matches())) {
            Matcher matcher = FILTER.matcher(text);
            if (matcher.matches()) {
                String value = matcher.group(1).strip();
                Filter changed = filter(value, previous);
                if (!inRoster) {
                    return changed == null ? null : new RosterQuery(QueryMode.ROSTER, changed, null, ownScope, false, true);
                }
                return new RosterQuery(count ? QueryMode.COUNT : QueryMode.ROSTER,
                        changed == null ? previous : changed, null, true, changed == null, changed != null);
            }
        }
        if (inRoster && (SHORT_COUNT.matcher(text).matches() || TOTAL.matcher(text).matches())) {
            return new RosterQuery(QueryMode.COUNT, previous, null, true, false, false);
        }
        if (inRoster && eventId != null) {
            Matcher person = PERSON.matcher(text);
            if (person.matches() && plausiblePerson(person.group(1))) {
                return new RosterQuery(QueryMode.ROSTER, previous, person.group(1), true, false, false);
            }
        }
        return null;
    }

    static boolean needsRosterContext(String question) {
        String text = compact(question);
        if (OTHER_SCOPE.matcher(text).find() || OUTSIDE_ROSTER.matcher(text).find()) return false;
        return RESET.matcher(text).matches() || REPEAT.matcher(text).matches() || TOTAL.matcher(text).matches()
                || PERSON.matcher(text).matches() || FILTER_COMMAND.matcher(text).matches()
                || SHORT_TYPE_OR_GROUP.matcher(text).matches() || SHORT_COUNT.matcher(text).matches()
                || COUNT.matcher(text).find() && PENDING.matcher(text).find();
    }

    static boolean refersToPreviousEvent(String question) {
        return REF_EVENT.matcher(compact(question)).matches();
    }

    static String completePublicQuestion(String question, Long eventId) {
        if (eventId == null) return question;
        String text = compact(question);
        if (!REF_EVENT.matcher(text).matches()) return question;
        if (text.contains("截止") || text.contains("来得及") || text.contains("还能报")) return "这场赛事什么时候报名截止？";
        if (text.contains("比赛") || text.contains("开赛")) return "这场赛事什么时候比赛？";
        if (text.contains("规程") || text.contains("规则")) return "这场赛事的规程在哪里？";
        if (text.contains("赛程")) return "这场赛事的赛程是什么？";
        if (text.contains("成绩") || text.contains("结果")) return "这场赛事的比赛成绩是什么？";
        return "这场赛事有哪些项目和组别？";
    }

    private static Filter filter(String value, Filter previous) {
        return switch (value) {
            case "这个组", "那个组", "当前组", "该组", "这个项目", "那个项目", "当前项目" -> null;
            case "个人", "个人项目", "个人赛" -> new Filter(SignupType.INDIVIDUAL, null, previous.projectName());
            case "混双", "混双项目" -> new Filter(SignupType.MIXED, null, previous.projectName());
            case "团体", "团体项目", "团体赛" -> new Filter(SignupType.TEAM, null, previous.projectName());
            default -> value.endsWith("组") || value.endsWith("组别")
                    ? new Filter(null, value.endsWith("组别") ? value.substring(0, value.length() - 2) : value, previous.projectName())
                    : value.endsWith("项目") && value.length() > 2
                    ? new Filter(previous.signupType(), previous.groupName(), value.substring(0, value.length() - 2))
                    : null;
        };
    }

    private static ExplicitFilter explicitFilter(String text, Filter previous) {
        Filter group = null;
        String project = null;
        for (String clause : text.split("[、,，：:；;]")) {
            String candidate = FILTER_PREFIX.matcher(clause.strip()).replaceFirst("");
            Matcher matcher = EXPLICIT_FILTER.matcher(candidate);
            while (matcher.find()) {
                Filter matched = filter(matcher.group(1).strip(), Filter.NONE);
                if (matched != null && matched.projectName() != null) {
                    if (project != null && !project.equals(matched.projectName())) return new ExplicitFilter(previous, true);
                    project = matched.projectName();
                } else if (matched != null) {
                    if (group != null && !group.equals(matched)) return new ExplicitFilter(previous, true);
                    group = matched;
                }
                String tail = candidate.substring(matcher.end()).stripLeading();
                if (!tail.startsWith("和") && !tail.startsWith("及")) break;
                candidate = tail.substring(1).stripLeading();
                matcher = EXPLICIT_FILTER.matcher(candidate);
            }
        }
        if (project == null && group == null) return null;
        Filter grouped = group == null ? previous : group;
        return new ExplicitFilter(new Filter(grouped.signupType(), grouped.groupName(),
                project == null ? previous.projectName() : project), false);
    }

    private static boolean plausiblePerson(String value) {
        return !value.matches(".*(?:报名|项目|还有|剩下|其他|规程|规则|成绩|审核|赛程|然后|组别|下一个|接下来|什么|这场).*");
    }

    private static String compact(String question) {
        return question.strip().replaceAll("[？?。！!\\s]+$", "");
    }

    record RosterQuery(QueryMode mode, Filter filter, String person, boolean ownScope, boolean clarifyFilter,
                       boolean explicitFilter) {
    }

    private record ExplicitFilter(Filter filter, boolean ambiguous) {}
}
