package com.example.signupbackend.service.impl;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SpecializedOrderBookRules {
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final Pattern TAEGEUK_PATTERN = Pattern.compile("太极\\s*([一二三四五六七八1-8])\\s*章");
    private static final List<String> AGE_ORDER = List.of(
            "幼儿", "儿童", "少儿", "小学", "少年", "青少年", "青年", "成年", "中年"
    );
    private static final List<String> POOMSAE_ORDER = List.of(
            "太极一章", "太极二章", "太极三章", "太极四章",
            "太极五章", "太极六章", "太极七章", "太极八章",
            "高丽", "金刚", "太白", "平原", "十进", "地跆", "天拳", "汉水", "一如"
    );
    private static final Collator CHINESE_COLLATOR = Collator.getInstance(Locale.CHINA);

    private SpecializedOrderBookRules() {
    }

    enum ProjectKind {
        POOMSAE_PK(0, "品势PK分组表", false),
        INDIVIDUAL_KYORUGI(1, "竞技分组表", false),
        INDIVIDUAL_POOMSAE(8, "个品分组表", false),
        TEAM_KYORUGI(9, "团体竞技分组表", true),
        MIXED_POOMSAE(10, "混双、团品分组表", true),
        TEAM_POOMSAE(11, "混双、团品分组表", true),
        BREAKING(12, "击破分组表", false),
        FITNESS(13, "幼儿体适能分组表", false),
        DANCE(14, "跆拳道舞分组表", true),
        ELECTRONIC_SPEED(15, "电子竞速分组表", false),
        INDIVIDUAL_BINGDAO(16, "兵道个人赛分组表", false),
        TEAM_BINGDAO(17, "兵道团体赛分组表", true);

        private final int code;
        private final String sectionTitle;
        private final boolean teamCount;

        ProjectKind(int code, String sectionTitle, boolean teamCount) {
            this.code = code;
            this.sectionTitle = sectionTitle;
            this.teamCount = teamCount;
        }

        int code() {
            return code;
        }

        String sectionTitle() {
            return sectionTitle;
        }

        boolean teamCount() {
            return teamCount;
        }

        boolean isBingdao() {
            return this == INDIVIDUAL_BINGDAO || this == TEAM_BINGDAO;
        }
    }

    static ProjectKind resolveProjectKind(Integer projectCode, String contestName, String signupType) {
        String name = normalizeText(contestName);
        String type = normalizeText(signupType).toLowerCase(Locale.ROOT);
        if (name.contains("兵道")) {
            if (name.contains("团体") || name.contains("团队")) {
                return ProjectKind.TEAM_BINGDAO;
            }
            if (name.contains("个人")) {
                return ProjectKind.INDIVIDUAL_BINGDAO;
            }
            return "team".equals(type) || Integer.valueOf(ProjectKind.TEAM_BINGDAO.code()).equals(projectCode)
                    ? ProjectKind.TEAM_BINGDAO
                    : ProjectKind.INDIVIDUAL_BINGDAO;
        }

        if (projectCode != null) {
            for (ProjectKind kind : ProjectKind.values()) {
                if (kind.code() == projectCode && (!kind.isBingdao() || name.isBlank())) {
                    return kind;
                }
            }
        }

        if (name.contains("电子竞速")) {
            return ProjectKind.ELECTRONIC_SPEED;
        }
        if (name.contains("幼儿体适能") || name.contains("体适能")) {
            return ProjectKind.FITNESS;
        }
        if (name.contains("跆拳道舞") || name.contains("跆舞")) {
            return ProjectKind.DANCE;
        }
        if (name.contains("击破")) {
            return ProjectKind.BREAKING;
        }
        if (name.contains("混双")) {
            return ProjectKind.MIXED_POOMSAE;
        }
        if (name.contains("团品") || (name.contains("品势") && (name.contains("团体") || "team".equals(type)))) {
            return ProjectKind.TEAM_POOMSAE;
        }
        if (name.contains("竞技") && (name.contains("团体") || "team".equals(type))) {
            return ProjectKind.TEAM_KYORUGI;
        }
        if (name.contains("品势") && (name.contains("PK") || name.contains("(PK)"))) {
            return ProjectKind.POOMSAE_PK;
        }
        if (name.contains("品势")) {
            return ProjectKind.INDIVIDUAL_POOMSAE;
        }
        if (name.contains("竞技")) {
            return ProjectKind.INDIVIDUAL_KYORUGI;
        }
        return null;
    }

    static String normalizeGender(String gender) {
        String text = normalizeText(gender);
        if (text.contains("男")) {
            return "男";
        }
        if (text.contains("女")) {
            return "女";
        }
        return "";
    }

    static String normalizeGroup(String groupName) {
        String text = normalizeText(groupName)
                .replaceFirst("^(男子|女子|男|女)", "")
                .replaceAll("\\s+", "");
        if (text.isBlank() || "未知组别".equals(text) || "无组别".equals(text)) {
            return "";
        }
        if (!text.endsWith("组") && !text.contains("组")) {
            return text + "组";
        }
        return text;
    }

    static String normalizeLevel(ProjectKind kind, String level) {
        String text = normalizeText(level)
                .replaceFirst("^(男子|女子|男|女)(甲|乙|丙|丁)?", "")
                .replaceFirst("^(甲|乙|丙|丁)(?=\\d)", "")
                .replaceAll("\\s+", "");
        if ("无级别".equals(text) || "未知级别".equals(text)) {
            return "";
        }
        if (hasWeightClasses(kind)) {
            return normalizeWeight(text);
        }
        if (kind == ProjectKind.TEAM_BINGDAO && ("团体赛".equals(text) || "兵道团体赛".equals(text))) {
            return "";
        }
        if (kind == ProjectKind.POOMSAE_PK
                || kind == ProjectKind.INDIVIDUAL_POOMSAE
                || kind == ProjectKind.MIXED_POOMSAE
                || kind == ProjectKind.TEAM_POOMSAE) {
            return normalizePoomsae(text);
        }
        return text;
    }

    static String normalizeWeight(String value) {
        String text = normalizeText(value)
                .replace("ＫＧ", "kg")
                .replace("KG", "kg")
                .replace("Kg", "kg")
                .replace("kG", "kg")
                .replace("公斤", "kg")
                .replaceAll("\\s+", "");
        boolean plus = text.startsWith("+") || text.endsWith("+")
                || text.contains("以上") || text.contains("及以上");
        text = text.replace("以上", "").replace("及以上", "").replace("+", "");
        Matcher matcher = NUMBER_PATTERN.matcher(text);
        if (!matcher.find()) {
            return text;
        }
        String number = matcher.group(1).replaceFirst("\\.0$", "");
        return number + "kg" + (plus ? "+" : "");
    }

    static String normalizePoomsae(String value) {
        String text = normalizeText(value).replaceAll("\\s+", "");
        Matcher matcher = TAEGEUK_PATTERN.matcher(text);
        if (!matcher.find()) {
            return text;
        }
        String number = matcher.group(1);
        if (number.length() == 1 && Character.isDigit(number.charAt(0))) {
            number = chineseNumber(Integer.parseInt(number));
        }
        return matcher.replaceFirst("太极" + number + "章");
    }

    static String buildGroupLabel(ProjectKind kind, String gender, String groupName, String level) {
        String normalizedGender = normalizeGender(gender);
        String group = normalizeGroup(groupName);
        String normalizedLevel = normalizeLevel(kind, level);
        return switch (kind) {
            case INDIVIDUAL_KYORUGI -> "个人竞技" + normalizedGender + group + normalizedLevel;
            case TEAM_KYORUGI -> "团体竞技" + normalizedGender + group + normalizedLevel;
            case POOMSAE_PK -> "品势PK" + normalizedGender + group + normalizedLevel;
            case INDIVIDUAL_POOMSAE -> "品势" + normalizedGender + group + normalizedLevel;
            case MIXED_POOMSAE -> "混双" + group + normalizedLevel;
            case TEAM_POOMSAE -> "团品" + normalizedGender + group + normalizedLevel;
            case BREAKING -> "击破" + normalizedGender + group + normalizedLevel;
            case ELECTRONIC_SPEED -> "电子竞速" + normalizedGender + group + normalizedLevel;
            case FITNESS -> "幼儿体适能" + normalizedGender + group + normalizedLevel;
            case DANCE -> "跆拳道舞" + group + normalizedLevel;
            case INDIVIDUAL_BINGDAO -> "兵道个人赛" + normalizedGender + group + normalizedLevel;
            case TEAM_BINGDAO -> "兵道团体赛" + normalizedGender + group + normalizedLevel;
        };
    }

    static Comparator<GroupSortValue> groupComparator(ProjectKind kind) {
        if (hasWeightClasses(kind)) {
            return Comparator
                    .comparingInt((GroupSortValue value) -> genderRank(value.gender()))
                    .thenComparingInt(value -> groupRank(value.groupName()))
                    .thenComparing(GroupSortValue::groupName, SpecializedOrderBookRules::naturalCompare)
                    .thenComparingDouble(value -> weightValue(kind, value.level()))
                    .thenComparingInt(value -> plusRank(kind, value.level()))
                    .thenComparing(GroupSortValue::label, SpecializedOrderBookRules::naturalCompare);
        }
        return Comparator
                .comparingInt((GroupSortValue value) -> genderRank(value.gender()))
                .thenComparingInt(value -> ageRank(value.groupName()))
                .thenComparingInt(value -> groupRank(value.groupName()))
                .thenComparing(GroupSortValue::groupName, SpecializedOrderBookRules::naturalCompare)
                .thenComparingInt(value -> levelRank(kind, value.level()))
                .thenComparing(GroupSortValue::label, SpecializedOrderBookRules::naturalCompare);
    }

    static int naturalCompare(String left, String right) {
        String a = normalizeText(left);
        String b = normalizeText(right);
        Matcher leftMatcher = NUMBER_PATTERN.matcher(a);
        Matcher rightMatcher = NUMBER_PATTERN.matcher(b);
        int leftStart = 0;
        int rightStart = 0;
        while (leftMatcher.find(leftStart) && rightMatcher.find(rightStart)) {
            int prefix = CHINESE_COLLATOR.compare(
                    a.substring(leftStart, leftMatcher.start()),
                    b.substring(rightStart, rightMatcher.start())
            );
            if (prefix != 0) {
                return prefix;
            }
            int number = Double.compare(
                    Double.parseDouble(leftMatcher.group(1)),
                    Double.parseDouble(rightMatcher.group(1))
            );
            if (number != 0) {
                return number;
            }
            leftStart = leftMatcher.end();
            rightStart = rightMatcher.end();
        }
        return CHINESE_COLLATOR.compare(a.substring(leftStart), b.substring(rightStart));
    }

    private static int genderRank(String gender) {
        return switch (normalizeGender(gender)) {
            case "男" -> 0;
            case "女" -> 1;
            default -> 2;
        };
    }

    private static int ageRank(String groupName) {
        String text = normalizeText(groupName);
        for (int i = 0; i < AGE_ORDER.size(); i++) {
            if (text.contains(AGE_ORDER.get(i))) {
                return i;
            }
        }
        return AGE_ORDER.size();
    }

    private static int groupRank(String groupName) {
        String text = normalizeText(groupName);
        List<String> groups = List.of("A", "甲", "B", "乙", "C", "丙", "D", "丁", "E", "戊", "F", "己");
        for (int i = 0; i < groups.size(); i++) {
            if (text.toUpperCase(Locale.ROOT).contains(groups.get(i))) {
                return i / 2;
            }
        }
        return 100;
    }

    private static boolean hasWeightClasses(ProjectKind kind) {
        return kind == ProjectKind.INDIVIDUAL_KYORUGI
                || kind == ProjectKind.TEAM_KYORUGI
                || kind == ProjectKind.INDIVIDUAL_BINGDAO;
    }

    private static double weightValue(ProjectKind kind, String level) {
        Matcher matcher = NUMBER_PATTERN.matcher(normalizeLevel(kind, level));
        return matcher.find() ? Double.parseDouble(matcher.group(1)) : Double.MAX_VALUE;
    }

    private static int plusRank(ProjectKind kind, String level) {
        return normalizeLevel(kind, level).contains("+") ? 1 : 0;
    }

    private static int levelRank(ProjectKind kind, String level) {
        String text = normalizeLevel(kind, level);
        List<String> order = switch (kind) {
            case POOMSAE_PK, INDIVIDUAL_POOMSAE, MIXED_POOMSAE, TEAM_POOMSAE -> POOMSAE_ORDER;
            case BREAKING -> List.of("手刀", "正拳");
            case ELECTRONIC_SPEED -> List.of("横踢", "前踢");
            default -> List.of();
        };
        for (int i = 0; i < order.size(); i++) {
            if (text.contains(order.get(i))) {
                return i;
            }
        }
        return order.size();
    }

    private static String chineseNumber(int number) {
        return switch (number) {
            case 1 -> "一";
            case 2 -> "二";
            case 3 -> "三";
            case 4 -> "四";
            case 5 -> "五";
            case 6 -> "六";
            case 7 -> "七";
            case 8 -> "八";
            default -> String.valueOf(number);
        };
    }

    private static String normalizeText(String value) {
        return value == null ? "" : value.trim()
                .replace('（', '(')
                .replace('）', ')');
    }

    record GroupSortValue(String gender, String groupName, String level, String label) {
    }
}
