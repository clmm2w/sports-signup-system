package com.example.signupbackend.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

final class MiniappAiEligibilityQuestion {
    private static final Pattern CHECK = Pattern.compile("资格|参赛条件|报名条件|年龄要求|年龄限制|能否(?:报|参加|参赛)|"
            + "(?:能不能|可不可以|可以|能)(?:报|参加|参赛)|(?:能|可以|是否)报得上|(?:还剩|剩余|有没有|有无).{0,4}名额|"
            + "(?:已报|报了).{0,5}(?:项目|几项)|选不了|不能选|选不上|不符合");
    private static final Pattern WINDOW_ONLY = Pattern.compile("(?:还|现在|今天|明天)(?:能|可以)报名[吗么？?。！!]*$");
    private static final Pattern GENERAL_LIST = Pattern.compile("(?:哪些|什么|哪几场).{0,8}(?:赛事|比赛|运动会|项目|组别).{0,8}(?:能|可以|开放)报");
    private static final Pattern SELF = Pattern.compile("(?:^|[，,：:\\s])(?:请问|帮我查|核验|查)?(?:本人|我自己|我)(?:的(?:资料|档案|资格|已报项目|报名资格)|(?:符合|能|可以|是否|已报|报了))");
    private static final Pattern DELEGATION = Pattern.compile("(?:第|代表队[:：]?)\\s*([1-9]\\d{0,2})\\s*(?:支)?(?:代表队|队)?");
    private static final String NAME = "[\\p{IsHan}·]{2,12}|[\\p{IsLatin}][\\p{IsLatin} .'’-]{1,39}";
    private static final Pattern LABELLED_SUBJECT = Pattern.compile(
            "(?:^|[，,：:\\s])(?:运动员姓名|选手姓名|参赛者姓名|姓名|运动员|选手|参赛人员|成员|队友)"
            + "\\s*(?:分别是|分别为|为|是|[:：])\\s*([\\p{L}· .'’、，,和及与「」『』“”\\\"-]{2,96}?)"
            + "(?=\\s*(?:[。!！?？；;，,]|能否|能不能|能报|能参加|可以|是否|符合|已报|报了|$))");
    private static final Pattern NAMED_SUBJECT = Pattern.compile(
            "^(?:(?:请问|请帮我|帮我|查询|查一下|核验)\\s*)*(?:本单位的?|运动员|选手)?\\s*"
            + "[「『“\"]?(" + NAME + ")[」』”\"]?\\s*(?=能否|能不能|能报|能参加|可以|是否|符合|已报|报了)");
    private static final Pattern NON_PERSON = Pattern.compile(
            "(?:小孩|孩子|我家孩子|我家小孩|我们|大家|本单位|队员|运动员|选手|参赛者|个人|自己|本人|他自己|她自己|请问|现在|今天|明天|女生|男生|女子|男子|混双|团体|报名|参赛者)"
            + "|.*(?:组别|项目|级别|公开赛|运动会|锦标赛|邀请赛|赛事|比赛|截止|什么时候|怎么|如何|年龄|性别|出生|能不能).*");
    private static final Pattern ITEM_FIELD = field("级别|小项");
    private static final Pattern PROJECT_FIELD = field("比赛项目|参赛项目|项目");
    private static final Pattern GROUP_FIELD = field("报名组别|组别");
    private static final Pattern TYPE_FIELD = field("报名类型|参赛类型|类型");
    private static final Pattern GENDER_FIELD = field("性别范围|项目性别|性别");
    private static final Pattern ENTRIES_ONLY = Pattern.compile("(?:已报|报了|报名了)(?:哪些|什么|几个|几项).{0,4}(?:项目|小项|级别)");
    private static final Pattern UNRELATED = Pattern.compile("比赛成绩|赛程|奖牌|截止|规程|审核|驳回|名单|撤回|查赛事|怎么报名|换.*赛事");
    private static final Pattern SPLIT_NAMES = Pattern.compile("[、，,]|(?:和|以及|与|及)");

    enum Missing { SUBJECT, PROJECT, GROUP, ITEM, TYPE, GENDER, BIRTHDATE, MEMBERS, DELEGATION }

    private MiniappAiEligibilityQuestion() {}

    static boolean requestsCheck(String question) {
        String text = clean(question);
        return !WINDOW_ONLY.matcher(text).find() && !GENERAL_LIST.matcher(text).find() && CHECK.matcher(text).find();
    }

    static boolean entriesOnly(String text) {
        return ENTRIES_ONLY.matcher(text).find() && !text.matches(".*(?:资格|能否|能报|能参加|还能报|名额|符合|限制).*");
    }

    static boolean continues(String question, Missing missing) {
        String text = clean(question);
        if (missing == null || text.isBlank() || text.length() > 100 || UNRELATED.matcher(text).find()) return false;
        if (requestsCheck(text)) return false;
        return switch (missing) {
            case SUBJECT, MEMBERS -> self(text) || !names(text, true).isEmpty();
            case BIRTHDATE -> birthdate(text, missing) != null || MiniappAiBirthdateQuestion.mentionsAge(text);
            case PROJECT -> fieldValue(PROJECT_FIELD, text) != null || bareLabel(text);
            case GROUP -> fieldValue(GROUP_FIELD, text) != null || bareLabel(text);
            case ITEM -> fieldValue(ITEM_FIELD, text) != null || bareLabel(text);
            case TYPE -> fieldValue(TYPE_FIELD, text) != null || type(text) != null;
            case GENDER -> fieldValue(GENDER_FIELD, text) != null || gender(text) != null;
            case DELEGATION -> delegation(text, missing) != null;
        };
    }

    static boolean self(String question) {
        return "本人".equals(clean(question)) || SELF.matcher(clean(question)).find();
    }

    static List<String> names(String question, boolean acceptBare) {
        String text = clean(question);
        var labelled = LABELLED_SUBJECT.matcher(text);
        if (labelled.find()) return nameList(labelled.group(1));
        var named = NAMED_SUBJECT.matcher(text);
        if (named.find() && validName(named.group(1))) return List.of(named.group(1));
        return acceptBare ? nameList(text) : List.of();
    }

    private static List<String> nameList(String text) {
        List<String> names = Arrays.stream(SPLIT_NAMES.split(text, -1)).map(MiniappAiEligibilityQuestion::clean)
                .map(value -> value.replaceFirst("^[「『“\"]", "").replaceFirst("[」』”\"]$", "").strip()).toList();
        return names.size() <= 12 && names.stream().allMatch(MiniappAiEligibilityQuestion::validName)
                && names.stream().distinct().count() == names.size() ? names : List.of();
    }

    private static boolean validName(String value) {
        return value.matches(NAME) && !NON_PERSON.matcher(value).matches();
    }

    static String project(String text, Missing missing) {
        return fieldOrBare(PROJECT_FIELD, text, missing == Missing.PROJECT);
    }

    static String group(String text, Missing missing) {
        return fieldOrBare(GROUP_FIELD, text, missing == Missing.GROUP);
    }

    static String item(String text, Missing missing) {
        return fieldOrBare(ITEM_FIELD, text, missing == Missing.ITEM);
    }

    static String type(String text) {
        String labelled = fieldValue(TYPE_FIELD, text);
        String value = labelled == null ? clean(text) : labelled;
        List<String> types = List.of("个人", "混双", "团体").stream().filter(value::contains).toList();
        return types.size() != 1 ? null : switch (types.get(0)) {
            case "个人" -> "individual";
            case "混双" -> "mixed";
            default -> "team";
        };
    }

    static String gender(String text) {
        String labelled = fieldValue(GENDER_FIELD, text);
        String value = labelled == null ? clean(text) : labelled;
        if (value.equals("男") || value.contains("男子")) return value.contains("女子") ? null : "male";
        if (value.equals("女") || value.contains("女子")) return "female";
        if (value.contains("男女混合") || value.equals("混合")) return "mixed";
        return null;
    }

    static MiniappAiBirthdateQuestion birthdate(String text, Missing missing) {
        var parsed = MiniappAiBirthdateQuestion.parse(text);
        if (parsed != null || missing != Missing.BIRTHDATE) return parsed;
        String value = clean(text);
        return value.matches("(?:19|20)\\d{2}(?:[-/]\\d{1,2}(?:[-/]\\d{1,2})?|年(?:\\s*\\d{1,2}月(?:\\s*\\d{1,2}[日号])?)?)")
                ? MiniappAiBirthdateQuestion.parse("出生日期为" + value) : null;
    }

    static Integer delegation(String text, Missing missing) {
        String value = clean(text);
        var match = DELEGATION.matcher(value);
        if (match.matches()) return Integer.valueOf(match.group(1));
        return missing == Missing.DELEGATION && value.matches("[1-9]\\d{0,2}") ? Integer.valueOf(value) : null;
    }

    static String clean(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).strip().replaceFirst("[\\s。!！?？]+$", "");
    }

    private static boolean bareLabel(String value) {
        return value.matches("[\\p{L}\\p{N}·×* -]{1,32}");
    }

    private static Pattern field(String labels) {
        return Pattern.compile("(?:^|[，,；;\\s])(?:" + labels + ")\\s*(?:是|为|[:：])\\s*[「『“\"]?([^」』”\"，,；;。!?]{1,32})");
    }

    private static String fieldValue(Pattern field, String text) {
        var match = field.matcher(clean(text));
        return match.find() ? match.group(1).strip() : null;
    }

    private static String fieldOrBare(Pattern field, String text, boolean acceptBare) {
        String value = fieldValue(field, text);
        if (value != null) return value;
        String normalized = clean(text);
        return acceptBare && bareLabel(normalized) ? normalized : null;
    }
}
