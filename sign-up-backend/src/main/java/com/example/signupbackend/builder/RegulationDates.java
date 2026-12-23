package com.example.signupbackend.builder;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.*;

final class RegulationDates {
    private static final Pattern DATES = Pattern.compile(
            "(?<!\\d)(\\d{4})年(\\d{1,2})月(\\d{1,2})日?(?:-(?:(\\d{4})年)?(?:(\\d{1,2})月)?(\\d{1,2})日?)?");
    private static final Pattern MONTHS = Pattern.compile(
            "(\\d{4})年(\\d{1,2})月-(?:(\\d{4})年)?(\\d{1,2})月");
    private static final Pattern YEARS = Pattern.compile("(\\d{4})年?-(\\d{4})年?");
    private static final Pattern SINGLE = Pattern.compile("(\\d{4})年(?:(\\d{1,2})月)?(?:(\\d{1,2})日)?(以前|之前|及以前|以后|及以后|之后|出生)");
    private static final String CLOCK_DIGITS = "\\d零〇一二两三四五六七八九十";
    private static final String CLOCK_NUMBER = "(?:\\d{1,2}|[零〇一二两三四五六七八九十]{1,3})";
    private static final Pattern TIME = Pattern.compile(
            "(?<![" + CLOCK_DIGITS + "])(凌晨|上午|中午|下午|晚上|晚间)?(" + CLOCK_NUMBER
                    + ")[:时点](" + CLOCK_NUMBER + "|半)?(?![" + CLOCK_DIGITS + "])");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    record Period(LocalDate start, LocalDate end, boolean open) {}

    static String normalize(String value) {
        return value.replaceAll("(\\d{4})[./-](\\d{1,2})[./-](\\d{1,2})(?!\\d)", "$1年$2月$3日");
    }

    static Period range(String raw, LocalDate lastDay) {
        String text = normalize(raw).replaceAll("(?<=[年月日])-{2,}(?=\\d)", "-")
                .replace("前(含)", "以前").replace("日(含)之后", "日以后")
                .replace("日前出生", "日以前出生");
        Matcher m = DATES.matcher(text);
        if (m.find() && m.group(6) != null) {
            LocalDate start = LocalDate.of(number(m, 1), number(m, 2), number(m, 3));
            int year = m.group(4) == null ? start.getYear() : number(m, 4);
            int month = m.group(5) == null ? start.getMonthValue() : number(m, 5);
            return new Period(start, LocalDate.of(year, month, number(m, 6)), false);
        }
        m = MONTHS.matcher(text);
        if (m.find()) {
            int year = number(m, 1);
            return new Period(LocalDate.of(year, number(m, 2), 1),
                    YearMonth.of(m.group(3) == null ? year : number(m, 3), number(m, 4)).atEndOfMonth(), false);
        }
        m = YEARS.matcher(text);
        if (m.find()) return new Period(LocalDate.of(number(m, 1), 1, 1), LocalDate.of(number(m, 2), 12, 31), false);
        m = SINGLE.matcher(text);
        if (!m.find()) return null;
        int year = number(m, 1);
        YearMonth ym = YearMonth.of(year, m.group(2) == null ? 1 : number(m, 2));
        LocalDate a = ym.atDay(m.group(3) == null ? 1 : number(m, 3));
        LocalDate b = m.group(3) != null ? a : (m.group(2) == null ? LocalDate.of(year, 12, 31) : ym.atEndOfMonth());
        String direction = m.group(4);
        if (direction.endsWith("前")) return new Period(LocalDate.of(1900, 1, 1), b, true);
        if (direction.endsWith("后")) return new Period(a, lastDay, true);
        return new Period(a, b, false);
    }

    static Period game(String text) {
        Matcher m = DATES.matcher(text);
        if (!m.find()) return null;
        if (m.group(6) != null) return range(m.group(), null);
        LocalDate date = LocalDate.of(number(m, 1), number(m, 2), number(m, 3));
        return new Period(date, date, false);
    }

    /** Two explicit full days in source order take precedence over a single-date fallback. */
    static Period explicitDays(String raw) {
        var matches = DATES.matcher(normalize(raw));
        if (!matches.find() || matches.group(6) != null) return null;
        LocalDate start = LocalDate.of(number(matches,1),number(matches,2),number(matches,3));
        if (!matches.find() || matches.group(6) != null) return null;
        LocalDate end = LocalDate.of(number(matches,1),number(matches,2),number(matches,3));
        return matches.find() ? null : new Period(start,end,false);
    }

    /** A proposed correction must refer to a day in this turn, not to a previous example. */
    static boolean mentionsDay(String text, LocalDate expected) {
        var matches = DATES.matcher(normalize(RegulationEvidence.fold(text)));
        while (matches.find()) {
            var days = game(matches.group());
            if (days != null && (days.start().equals(expected) || days.end().equals(expected))) return true;
        }
        return false;
    }

    static String withYearForPartialDay(String text, int year) {
        return RegulationEvidence.fold(text).replaceAll("(?<![0-9年])(?=[0-9]{1,2}月[0-9]{1,2}日)", year + "年");
    }

    /** Verify time tokens in the excerpt selected by the model, only for the cited date. */
    static Set<LocalTime> clocksOn(String excerpt, LocalDate day) {
        return clocksOn(excerpt,day,false);
    }

    static Set<LocalTime> clocksOn(String excerpt, LocalDate day, boolean onlyUnambiguous) {
        String text = normalize(RegulationEvidence.fold(excerpt));
        Matcher date = DATES.matcher(text);
        var clocks = new LinkedHashSet<LocalTime>();
        boolean found = date.find();
        while (found) {
            Period days = game(date.group());
            int start = date.end();
            found = date.find();
            if (days == null || !days.end().equals(day)) continue;
            Matcher time = TIME.matcher(text.substring(start,found ? date.start() : text.length()));
            while (time.find()) {
                LocalTime clock = parseTime(time);
                if (!onlyUnambiguous || time.group(1) != null || clock.getHour() > 12
                        || time.group(2).startsWith("0") || time.group().contains(":"))
                    clocks.add(clock);
            }
        }
        return clocks;
    }

    static String signup(String text, boolean end) {
        Matcher m = DATES.matcher(text);
        if (!m.find()) return "";
        LocalDate date = LocalDate.of(number(m, 1), number(m, 2), number(m, 3));
        Matcher time = TIME.matcher(text.substring(m.end()));
        if (time.find()) return date.atTime(parseTime(time)).format(MINUTE);
        return date + (end ? "T23:59" : "T00:00");
    }

    private static LocalTime parseTime(Matcher token) {
        int hour = clockNumber(token.group(2));
        int minute = token.group(3) == null ? 0 : "半".equals(token.group(3)) ? 30 : clockNumber(token.group(3));
        String period = token.group(1);
        if (period != null) {
            if (("下午".equals(period) || "晚上".equals(period) || "晚间".equals(period)) && hour < 12)
                hour += 12;
            else if ("凌晨".equals(period) && hour == 12) hour = 0;
            else if ("中午".equals(period) && hour < 6) hour += 12;
            else if (("上午".equals(period) || "凌晨".equals(period)) && hour > 12)
                throw new DateTimeException("日期中的时段与小时不符");
        }
        return LocalTime.of(hour,minute);
    }

    private static int clockNumber(String token) {
        return RegulationEvidence.numbers(token).iterator().next().intValueExact();
    }

    private static int number(Matcher m, int index) { return Integer.parseInt(m.group(index)); }
}
