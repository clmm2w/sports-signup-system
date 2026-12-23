package com.example.signupbackend.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

record MiniappAiTrackResultQuery(String project, String gender, String category, String round,
                                String heat, String person, String unit, int position, boolean medal, boolean unclear) {
    private static final Pattern PROJECT = Pattern.compile(
            "(?<![\\d×x*])(?:\\d+\\s*[×x*]\\s*\\d{2,5}\\s*(?:米|m)?\\s*(?:接力)?|"
                    + "\\d{2,5}\\s*(?:米|m)\\s*(?:跨栏|栏|障碍(?:赛)?)?|"
                    + "跳远|跳高|铅球|标枪|铁饼|链球|接力|跨栏|竞走|撑[杆竿]跳(?:高)?|三级跳(?:远)?|"
                    + "[十七五]项全能|(?:男子|女子)?全能|障碍赛)", Pattern.CASE_INSENSITIVE);
    private static final Pattern GENDER = Pattern.compile("男子|女子|混合");
    private static final Pattern CATEGORY = Pattern.compile(
            "(?i)U\\s*\\d{1,2}(?:组)?|(?:小学|初中|高中|大学|青少年|少年|青年|成年|儿童|公开|甲|乙|丙|丁)(?:[甲乙丙丁ABab])?组");
    private static final String NUMBER = "(?:[1-9]\\d?|[一二三四五六七八九]?十[一二三四五六七八九]?|[一二三四五六七八九])";
    private static final Pattern HEAT = Pattern.compile("第?\\s*(" + NUMBER + "|[A-Za-z])\\s*组");
    private static final Pattern ROUND_NUMBER = Pattern.compile("^第\\s*(" + NUMBER + ")\\s*轮");
    private static final Pattern ROUND = Pattern.compile(
            "(?:第\\s*" + NUMBER + "\\s*轮\\s*)?(?:半决赛|分组决赛|总决赛|决赛|预赛|初赛|复赛|资格赛)"
                    + "|第\\s*" + NUMBER + "\\s*轮");
    private static final Pattern POSITION = Pattern.compile("第\\s*(" + NUMBER + ")\\s*名|冠军|亚军|季军");
    private static final Pattern NAME_QUOTED = Pattern.compile("[「『“《\"]([^」』”》\"]{2,40})[」』”》\"]");
    private static final Pattern NAME = Pattern.compile(
            "[\\p{IsHan}·]{2,12}|[\\p{IsLatin}][\\p{IsLatin} .’'-]{1,39}");
    private static final Pattern UNIT = Pattern.compile(
            "(?:来自)?([\\p{IsHan}\\p{IsLatin}0-9]{2,24}(?:代表队|小学|中学|学校|大学|学院|俱乐部|队))的"
                    + "|[(（](?:单位[:：]\\s*)?([\\p{IsHan}\\p{IsLatin}0-9]{2,30})[)）]");
    private static final Pattern QUESTION_WORDS = Pattern.compile(
            "请问|请帮我|帮我|告诉我|给我|想知道|我想|查询|查一下|看一下|看看|公布了吗|公开了吗|出来了吗|"
                    + "公开|已公布|最新|历史|参赛选手|运动员|选手|比赛成绩|比赛结果|比赛名次|成绩单|成绩|结果|名次|排名|"
                    + "是多少|怎么样|如何|多少秒|多少米|排第几名|第几名|跑了多久|跑了多少|跑了多快|拿了第几|"
                    + "有没有|有吗|有哪些|分别是|是谁|谁是|哪一位|哪位|哪一个|哪个|哪名|什么|多少|"
                    + "这场运动会|本次运动会|这场比赛|本场比赛|比赛|项目|姓名|这届|这场|本场|当天|目前|今天");
    private static final Pattern EDGE = Pattern.compile("^[\\s\\p{P}的是在了呢吗有跑得拿获]+|[\\s\\p{P}的是在了呢吗有跑得拿获]+$");

    static boolean mentionsProject(String text) {
        return PROJECT.matcher(text).find();
    }

    static MiniappAiTrackResultQuery parse(String question) {
        String text = Normalizer.normalize(question, Normalizer.Form.NFKC);
        String project = first(PROJECT, text);
        String gender = first(GENDER, text);
        String category = first(CATEGORY, text);
        String round = first(ROUND, text);
        Matcher heat = HEAT.matcher(CATEGORY.matcher(text).replaceAll(""));
        Matcher position = POSITION.matcher(text);
        String place = position.find() ? position.group() : "";
        String heatName = heat.find() ? number(heat.group(1)) : "";
        boolean medal = !place.isEmpty() && position.group(1) == null;
        int rank = switch (place) {
            case "" -> 0;
            case "冠军" -> 1;
            case "亚军" -> 2;
            case "季军" -> 3;
            default -> Integer.parseInt(number(position.group(1)));
        };
        Matcher quotedPerson = NAME_QUOTED.matcher(text);
        String person = quotedPerson.find() ? quotedPerson.group(1).strip() : "";
        String remainder = text;
        for (Pattern selector : new Pattern[]{PROJECT, GENDER, CATEGORY, ROUND, HEAT, POSITION}) {
            remainder = selector.matcher(remainder).replaceAll(" ");
        }
        Matcher team = UNIT.matcher(remainder);
        String unit = team.find() ? Objects.toString(team.group(1), team.group(2)) : "";
        remainder = team.replaceAll(" ");
        remainder = EDGE.matcher(QUESTION_WORDS.matcher(remainder).replaceAll(" ")).replaceAll("").strip();
        if (person.isEmpty()) person = remainder;
        boolean ambiguous = PROJECT.matcher(text).results().map(MatchResult::group).map(MiniappAiTrackResultQuery::projectKey)
                .distinct().count() > 1
                || ROUND.matcher(text).results().map(MatchResult::group).map(MiniappAiTrackResultQuery::roundKey)
                .distinct().count() > 1
                || GENDER.matcher(text).results().map(MatchResult::group).distinct().count() > 1
                || CATEGORY.matcher(text).results().map(MatchResult::group).distinct().count() > 1
                || (!person.isEmpty() && (!NAME.matcher(person).matches()
                || person.matches(".{2,}(?:和|与|跟).{2,}")));
        return new MiniappAiTrackResultQuery(projectKey(project), gender, categoryKey(category), roundKey(round),
                heatName, person, unit, rank, medal, ambiguous);
    }

    boolean projectMatches(Map<?, ?> row) {
        String name = value(row, "eventName");
        String eventGender = first(GENDER, name);
        if (eventGender.isEmpty()) eventGender = switch (value(row, "gender")) {
            case "1" -> "男子";
            case "2" -> "女子";
            case "3" -> "混合";
            default -> "";
        };
        String eventCategory = first(CATEGORY, name);
        if (eventCategory.isEmpty()) eventCategory = switch (value(row, "groupType")) {
            case "1" -> "小学组";
            case "2" -> "初中组";
            case "3" -> "高中组";
            case "4" -> "大学组";
            default -> "";
        };
        return !name.isBlank() && (project.isEmpty() || projectKey(first(PROJECT, name)).equals(project))
                && (gender.isEmpty() || eventGender.equals(gender))
                && (category.isEmpty() || categoryKey(eventCategory).equals(category));
    }

    boolean participantMatches(Map<?, ?> row) {
        return (person.isEmpty() || key(person).equals(key(value(row, "name"))))
                && (unit.isEmpty() || key(unit).equals(key(value(row, "unit"))))
                && (heat.isEmpty() || heat.equals(heatKey(value(row, "group"))));
    }

    boolean roundMatches(Map<?, ?> row) {
        String name = roundKey(value(row, "round"));
        String roundType = ROUND_NUMBER.matcher(name).replaceFirst("");
        if (medal && !"决赛".equals(roundType)) return false;
        return round.isEmpty() || name.equals(round) || round.equals(roundType)
                || (ROUND_NUMBER.matcher(round).matches() && name.startsWith(round));
    }

    boolean positionMatches(Map<?, ?> row) {
        if (position == 0) return true;
        String status = value(row, "status");
        if (!status.isEmpty() && !"VALID".equals(status)) return false;
        return Integer.toString(position).equals(value(row, heat.isEmpty() ? "roundRank" : "groupRank"));
    }

    boolean needsCompleteQuery() {
        return position > 0 || !person.isEmpty();
    }

    boolean filtered() {
        return needsCompleteQuery() || !project.isEmpty() || !gender.isEmpty() || !category.isEmpty()
                || !round.isEmpty() || !heat.isEmpty() || !unit.isEmpty();
    }

    String sourceProjectToken() {
        return project.replaceFirst("^(\\d+x\\d+)m接力$", "$1").replaceFirst("^三级跳远$", "三级跳");
    }

    String sourcePersonToken() {
        return person.matches("[\\p{IsHan}]{2,12}") ? person : "";
    }

    private static String projectKey(String project) {
        String normalized = key(project).replace("米", "m").replace('×', 'x').replace('*', 'x')
                .replace("跨栏", "栏").replace("障碍赛", "障碍").replace('竿', '杆');
        if (normalized.matches("\\d+x\\d+(?:m)?(?:接力)?")) {
            return normalized.replace("m", "").replace("接力", "") + "m接力";
        }
        return switch (normalized) {
            case "三级跳" -> "三级跳远";
            case "撑杆跳高" -> "撑杆跳";
            default -> normalized;
        };
    }

    static String roundKey(String name) {
        String label = key(name).replace("初赛", "预赛").replace("总决赛", "决赛");
        Matcher roundNumber = ROUND_NUMBER.matcher(label);
        return roundNumber.find() ? "第" + number(roundNumber.group(1)) + "轮" + label.substring(roundNumber.end()) : label;
    }

    private static String heatKey(String group) {
        Matcher match = HEAT.matcher(group);
        if (match.find()) return number(match.group(1));
        String normalized = key(group);
        return normalized.matches(NUMBER + "|[a-z]") ? number(normalized) : "";
    }

    private static String categoryKey(String name) {
        return key(name).replaceFirst("^(u\\d+)(?:组)?$", "$1");
    }

    private static String number(String raw) {
        String digits = "零一二三四五六七八九";
        String number = key(raw);
        if (number.equals("十")) return "10";
        if (number.startsWith("十") && number.length() == 2) return Integer.toString(10 + digits.indexOf(number.charAt(1)));
        if (number.endsWith("十") && number.length() == 2) return Integer.toString(10 * digits.indexOf(number.charAt(0)));
        if (number.length() == 3 && number.charAt(1) == '十') {
            return Integer.toString(10 * digits.indexOf(number.charAt(0)) + digits.indexOf(number.charAt(2)));
        }
        int digit = number.length() == 1 ? digits.indexOf(number.charAt(0)) : -1;
        return digit >= 0 ? Integer.toString(digit) : number;
    }

    private static String first(Pattern pattern, String text) {
        Matcher match = pattern.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC));
        return match.find() ? match.group() : "";
    }

    static String value(Map<?, ?> row, String key) {
        return Objects.toString(row.get(key), "").strip();
    }

    private static String key(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }
}
