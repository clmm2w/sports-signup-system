package com.example.signupbackend.builder;

import com.example.signupbackend.service.SignupService;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** Registration probes shared by the manually constructed control and the untouched live drafts. */
final class ProspectiveSignupChecks extends BuilderSignupFixture {
    record Result(String scenario, String expected, String actual) {}
    final List<Result> results = new ArrayList<>();
    private final ProspectiveBuilderCases.Case fixture;

    ProspectiveSignupChecks(JdbcTemplate jdbc, SignupService signups, long event, ProspectiveBuilderCases.Case fixture) {
        super(jdbc, signups, event);
        this.fixture = fixture;
    }

    void verify() {
        openTestWindow();
        switch (fixture.key()) {
            case "P" -> {
                probe("一队三人兼项加二队一人", "", () -> {
                    breakdown(1, 3);
                    add(BREAK, "先锋组", "正拳", 2, athlete("女", "2014-02-28"));
                });
                probe("一队第四人", "每支代表队最多可报 3", () -> breakdown(1, 4));
                probe("同一选手重复同一项", "重复报名", () -> {
                    long id = athlete("男", "2012-03-01");
                    add(BREAK, "先锋组", "手刀", 1, id);
                    add(BREAK, "先锋组", "手刀", 1, id);
                });
            }
            case "Q" -> {
                probe("分级五人", "", () -> combined(1));
                probe("跨项六人", "本场比赛每单位最多可报 5", () -> combined(2));
                probe("同级第三人", "每单位最多可报 2", () -> entrants(FIGHT, "36kg", 1, 3));
                probe("同人竞技品势", "兼报", () -> {
                    long id = athlete("男", "2013-06-30");
                    add(FIGHT, "初阳组", "36kg", 1, id);
                    add(FORM, "初阳组", "太极六章", 1, id);
                });
            }
            case "R" -> probe("签字例外由主办方审核，第七人可提交", "", () -> entrants(FORM, "太极七章", 1, 7));
            case "S" -> {
                probe("两人手刀，第三人正拳", "", () -> {
                    entrants(BREAK, "手刀", 1, 2);
                    entrants(BREAK, "正拳", 2, 1);
                });
                probe("跨队同项第三人", "每单位最多可报 2", () -> {
                    entrants(BREAK, "手刀", 1, 2);
                    entrants(BREAK, "手刀", 2, 1);
                });
                probe("同人兼项", "重复报名", () -> {
                    long id = athlete("女", "2016-12-31");
                    add(BREAK, "飞鸟组", "手刀", 1, id);
                    add(BREAK, "飞鸟组", "正拳", 1, id);
                });
            }
            case "T" -> {
                probe("选择七人后报满", "", () -> entrants(FIGHT, "38kg", 1, 7));
                probe("选择七人后报八名", "本场比赛每单位最多可报 7", () -> entrants(FIGHT, "38kg", 1, 8));
            }
            case "U" -> {
                probe("首尾日期各一人", "", () -> pair(athlete("女", "2015-07-31")));
                probe("换搭档", "重复报名", () -> {
                    long id = athlete("女", "2014-01-01");
                    pair(id);
                    pair(id);
                });
                probe("两名女生", "1 名男", () -> add(PAIR, "雏鹰组", "太极二章", 1,
                        athlete("女", "2014-01-01"), athlete("女", "2014-01-02")));
            }
            case "V" -> {
                probe("一队四人二队五人", "", () -> roster(4, 5, 0));
                probe("一队未满", "报满", () -> roster(3, 5, 0));
                probe("增开第三队", "最多可报 2 支", () -> roster(4, 5, 1));
                probe("一队第五人", "最多可报4名", () -> roster(5, 0, 0));
            }
            case "W" -> {
                probe("击破三人兼项另加品势", "", () -> shared(false));
                probe("第三队击破新人", "每单位最多可报 3", () -> shared(true));
            }
            default -> throw new AssertionError(fixture.key());
        }
    }

    private void shared(boolean more) {
        breakdown(1, 2);
        add(BREAK, "星火组", "手刀", 2, athlete("女", "2014-01-01"));
        add(FORM, "星火组", "太极一章", 2, athlete("男", "2014-10-02"));
        if (more) entrants(BREAK, "正拳", 3, 1);
    }

    private void breakdown(int team, int count) {
        var project = fixture.projects().stream().filter(p -> p.code() == BREAK).findFirst().orElseThrow();
        long id = athlete("男", project.from());
        add(BREAK, project.group(), "手刀", team, id);
        add(BREAK, project.group(), "正拳", team, id);
        for (int i = 1; i < count; i++) add(BREAK, project.group(), "正拳", team, athlete("女", project.to()));
    }

    private void pair(long girl) {
        add(PAIR, "雏鹰组", "太极二章", 1, athlete("男", "2012-08-01"), girl);
    }

    private void roster(int... sizes) {
        for (int i = 0; i < sizes.length; i++) entrants(FORM, "太极三章", i + 1, sizes[i]);
    }

    private void combined(int form) {
        entrants(FIGHT, "36kg", 1, 2);
        entrants(FIGHT, "41kg", 1, 2);
        entrants(FORM, "太极六章", 1, form);
    }

    private void entrants(int code, String level, int team, int count) {
        var project = fixture.projects().stream().filter(p -> p.code() == code).findFirst().orElseThrow();
        for (int i = 0; i < count; i++) add(code, project.group(), level, team, athlete("男", project.from()));
    }

    private void probe(String label, String error, Runnable fill) {
        unit();
        fill.run();
        if (error.isEmpty()) {
            accept();
            results.add(new Result(label, "待审核", "待审核"));
        } else results.add(new Result(label, error, reject(error)));
    }
}
