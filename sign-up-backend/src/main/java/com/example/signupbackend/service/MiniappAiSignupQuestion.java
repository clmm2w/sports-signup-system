package com.example.signupbackend.service;

import java.util.regex.Pattern;

enum MiniappAiSignupQuestion {
    NONE, ROSTER, COUNT, STATUS, SCOPE, NOT_REGISTERED;

    private static final String OWN = "(?:本单位|我们单位|咱们单位|我单位|本队|我们队|咱们队|我们这边|本校|我方|我(?:所在|的)(?:单位|学校|队)|我们|咱们)";
    private static final String PEOPLE = "(?:哪些人|哪些运动员|哪几个人|哪几位|都有谁|谁|什么人)";
    private static final String COUNT_WORDS = "(?:多少(?:个|名|位)?(?:人|运动员)|几(?:个|名|位)?(?:人|运动员)|人数)";
    private static final Pattern OWN_UNIT = Pattern.compile(OWN);
    private static final Pattern QUOTED_EVENT = Pattern.compile("[《「『“\"][^》」』”\"]{2,100}[》」』”\"]");
    private static final Pattern FOREIGN_SCOPE = Pattern.compile(
            "(?:其他|其它)(?:参赛)?(?:单位|学校|队伍)|别的(?:单位|学校|队)|另一(?:个|所|支|家)?(?:单位|学校|队伍|队)|"
                    + "所有单位|全场|全体选手|全体运动员|公开(?![赛组]).*名单|主办方.*名单");
    private static final Pattern NOT_SUBMITTED = Pattern.compile("没(?:有)?报名|未报名|没(?:有)?报上(?:名)?|尚未报名");
    private static final Pattern HOW_TO = Pattern.compile(
            "(怎么|怎样|如何|在哪里|在哪|能不能|可以).{0,4}(填|改|添加|导入|导出|下载|打印|提交|上传)");
    private static final Pattern ROSTER_CUE = Pattern.compile(
            "报名名单|参赛名单|(?:名单|人员).{0,5}(?:已报名|报名了)|"
                    + "(?:报名|报了|报上|参赛|已报|已提交).{0,8}(?:" + PEOPLE + "|名单)|"
                    + PEOPLE + ".{0,8}(?:报名|报了|报上|参赛|参加|已报|提交)");
    private static final Pattern COUNT_CUE = Pattern.compile(
            "(?:报名|报了|参赛|已报|已提交).{0,8}" + COUNT_WORDS + "|" + COUNT_WORDS + ".{0,8}(?:报名|报了|参赛|已报|提交)");
    private static final String PREFIX = "(?:请问|帮我查一下|帮我看看|麻烦查一下|我想知道)?(?:这场赛事|本场比赛)?";
    private static final String SUFFIX = "[？?。！!]*";
    private static final Pattern TOOL_ROSTER = Pattern.compile(PREFIX + OWN
            + "(?:有?(?:哪些人|哪些运动员|哪几位|谁)报名了?|(?:已经|已)报名的名单|本场报名名单|报名名单|报名都有谁|都报了谁|参赛名单)"
            + SUFFIX);
    private static final Pattern TOOL_STATUS = Pattern.compile(PREFIX + OWN
            + "(?:报名进度(?:怎样|怎么样|如何|到哪了)?|报名状态(?:是什么|怎么样)?|报名审核了吗|报名审核通过了吗|报上了吗|已经提交审核了吗)"
            + SUFFIX);
    private static final String COUNT_END = "(?:现在|目前|一共|总共|共有|有|共)*" + COUNT_WORDS
            + "(?:是多少|有多少|多少|呢|吗|啊)?" + SUFFIX;
    private static final Pattern UNIT_PEOPLE = Pattern.compile(PREFIX + OWN + "(?:里(?:面)?|中|的)?" + COUNT_END);
    private static final Pattern UNIT_DIRECTORY = Pattern.compile(
            PREFIX + "(?:" + OWN + "的?)?(?:单位名册|运动员名册|名册)(?:里(?:面)?|中|上|的)?" + COUNT_END);

    static boolean ambiguousUnitCount(String question) {
        return UNIT_PEOPLE.matcher(question.replaceAll("\\s+", "")).matches();
    }

    static boolean unitDirectoryCount(String question) {
        return UNIT_DIRECTORY.matcher(question.replaceAll("\\s+", "")).matches();
    }

    static MiniappAiSignupQuestion classify(String question) {
        question = QUOTED_EVENT.matcher(question).replaceAll("");
        if (HOW_TO.matcher(question).find()) return NONE;
        boolean own = OWN_UNIT.matcher(question).find();
        if (TOOL_STATUS.matcher(question).matches()) return STATUS;
        boolean roster = ROSTER_CUE.matcher(question).find() || TOOL_ROSTER.matcher(question).matches();
        boolean count = COUNT_CUE.matcher(question).find();
        if (!roster && !count) return NONE;
        if (NOT_SUBMITTED.matcher(question).find()) return NOT_REGISTERED;
        if (!own || FOREIGN_SCOPE.matcher(question).find()) return SCOPE;
        return count ? COUNT : ROSTER;
    }

}
