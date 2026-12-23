package com.example.signupbackend.service;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;
import java.util.regex.Pattern;

record MiniappAiBirthdateQuestion(LocalDate earliest, LocalDate latest) {
    private static final String BIRTH = "出生(?:日期|于)?|生于|生的|生人";
    private static final String DATE = "(?<![0-9])((?:19|20)[0-9]{2})(?:\\s*年(?:\\s*([0-9]{1,2})\\s*月"
            + "(?:\\s*([0-9]{1,2})\\s*[日号]?)?)?|[-/](\\d{1,2})(?:[-/](\\d{1,2}))?)(?![0-9])";
    private static final Pattern BIRTH_BEFORE = Pattern.compile("(?:" + BIRTH + ")\\s*(?:是|为|在)?\\s*[:：]?\\s*" + DATE);
    private static final Pattern BIRTH_AFTER = Pattern.compile(DATE + "\\s*(?:" + BIRTH + ")");
    private static final Pattern AGE_INPUT = Pattern.compile(BIRTH + "|(?<!\\d)\\d{1,2}\\s*周?岁");

    static boolean mentionsAge(String question) {
        return AGE_INPUT.matcher(Normalizer.normalize(Objects.toString(question, ""), Normalizer.Form.NFKC)).find();
    }

    static String withoutBirthDates(String question) {
        String text = Normalizer.normalize(Objects.toString(question, ""), Normalizer.Form.NFKC);
        return BIRTH_AFTER.matcher(BIRTH_BEFORE.matcher(text).replaceAll(" ")).replaceAll(" ");
    }

    static MiniappAiBirthdateQuestion parse(String question) {
        String text = Normalizer.normalize(Objects.toString(question, ""), Normalizer.Form.NFKC);
        MiniappAiBirthdateQuestion result = null;
        for (Pattern pattern : new Pattern[] {BIRTH_BEFORE, BIRTH_AFTER}) {
            var match = pattern.matcher(text);
            while (match.find()) {
                try {
                    int year = Integer.parseInt(match.group(1));
                    String month = Objects.requireNonNullElse(match.group(2), Objects.toString(match.group(4), ""));
                    String day = Objects.requireNonNullElse(match.group(3), Objects.toString(match.group(5), ""));
                    YearMonth first = YearMonth.of(year, month.isEmpty() ? 1 : Integer.parseInt(month));
                    var date = day.isEmpty()
                            ? new MiniappAiBirthdateQuestion(first.atDay(1), month.isEmpty()
                                    ? YearMonth.of(year, 12).atEndOfMonth() : first.atEndOfMonth())
                            : new MiniappAiBirthdateQuestion(first.atDay(Integer.parseInt(day)), first.atDay(Integer.parseInt(day)));
                    if (result != null && !result.equals(date)) return null;
                    result = date;
                } catch (DateTimeException invalid) {
                    return null;
                }
            }
        }
        return result;
    }
}
