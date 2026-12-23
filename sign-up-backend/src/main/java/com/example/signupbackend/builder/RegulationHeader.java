package com.example.signupbackend.builder;

import com.example.signupbackend.builder.RegulationLines.Line;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local-only contact extraction and explicit calendar defaults shared by both readers. */
final class RegulationHeader {
    private RegulationHeader() {}

    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    static void readPrivateContact(BuilderDraft draft, List<Line> lines) {
        var p = draft.plan;
        for (Line line : lines) {
            String v = line.value();
            if (p.contact.isBlank() && (v.contains("电话") || v.contains("联系") || v.contains("老师"))) {
                Matcher m = PHONE.matcher(v);
                if (m.find()) {
                    p.contact = m.group();
                    draft.cite("联系电话", line.location(), p.contact);
                }
            }
        }
    }

    static void finishDates(BuilderDraft draft, LocalDate today) {
        var p = draft.plan;
        if (p.signupStart.isBlank()) {
            draft.suggestedSignupStart = true;
            p.signupStart = today + "T00:00";
            draft.suggestions.add("未识别报名开始时间，暂设为 " + today + " 00:00，可在预览里修改。");
        }
        if (!p.signupEnd.isBlank() && LocalDate.parse(p.signupEnd.substring(0, 10)).isBefore(today))
            draft.suggestions.add("规程中的报名截止日期已过。如需重新开放报名，请核对并修改报名和比赛时间。");
        draft.originalSignupEnd = p.signupEnd;
        var year = Pattern.compile("(?<!\\d)(20\\d{2})年").matcher(p.name);
        if (year.find() && !p.gameStart.isBlank() && !p.gameStart.startsWith(year.group(1)))
            draft.suggestions.add("赛事名称含 " + year.group(1) + " 年，比赛时间在 " + p.gameStart.substring(0,4) + " 年。两处均按原文保留，请核实。");
        draft.suggestions.add("仅写日期时，开始按 00:00、结束按 23:59 设置，均为北京时间。");
    }
}
