package com.example.signupbackend.builder;

import com.example.signupbackend.service.SignupService;
import org.springframework.jdbc.core.JdbcTemplate;

/** Boundary cases for the ten simulated tournaments. Every attempt uses a new unit. */
final class SampleSignupChecks extends BuilderSignupFixture {
    record Result(String scenario, String expectedRejection, String actual) {}
    final java.util.List<Result> results = new java.util.ArrayList<>();
    private final int sample;

    SampleSignupChecks(JdbcTemplate db, SignupService service, long event, int sample) {
        super(db, service, event);
        this.sample = sample;
    }

    private long boy() { return athlete("男", "2013-02-01"); }
    private long girl() { return athlete("女", "2013-02-01"); }
    private long child() { return athlete("男", "2020-02-01"); }
    private void one(int code, String item, long id) { add(code, "A组", item, 1, id); }
    private void dance(Long... ids) { add(14, "A组", "自选舞", 1, ids); }

    private void fights(int size, int team) {
        for (int i = 0; i < size; i++) add(1, "A组", "42kg", team, boy());
    }

    private void races(int size, int team) {
        for (int i = 0; i < size; i++) add(15, "A组", "横踢", team, boy());
    }

    private void first() {
        switch (sample) {
            case 3 -> one(8, "太极六章", boy());
            case 4, 8 -> races(1, 1);
            case 5 -> add(9, "甲组", "总重≤156kg", 1, boy(), boy(), boy());
            case 7 -> one(13, "障碍跑", child());
            default -> fights(1, 1);
        }
    }

    void verify() {
        check("审核前", "尚未审核", this::first);
        openTestWindow();
        check("常规报名", "", this::first);
        switch (sample) {
            case 1 -> {
                check("男3女1", "", () -> {
                    fights(3, 1);
                    one(1, "38kg", girl());
                });
                check("同级4人", "最多", () -> fights(4, 1));
                check("两套品势", "重复报名", () -> {
                    long same = boy();
                    one(8, "太极四章", same);
                    one(8, "太极五章", same);
                });
                check("跨项", "", () -> {
                    long same = boy();
                    one(1, "42kg", same);
                    one(8, "太极四章", same);
                });
                check("8月31日在A", "", () -> one(1, "42kg", athlete("男", "2014-08-31")));
                check("9月1日误入A", "年龄", () -> one(1, "42kg", athlete("男", "2014-09-01")));
                check("9月1日在B", "", () -> add(1, "B组", "32kg", 1, athlete("男", "2014-09-01")));
            }
            case 2 -> {
                check("两人加大级别", "", () -> {
                    fights(2, 1);
                    one(1, "70kg+", boy());
                });
                check("同级3人", "最多", () -> fights(3, 1));
                check("女报男级别", "性别", () -> one(1, "70kg+", girl()));
            }
            case 3 -> {
                check("三项兼报", "", () -> {
                    long same = boy();
                    one(8, "太极六章", same);
                    add(10, "A组", "太极五章", 1, same, girl());
                    add(11, "A组", "太极四章", 1, same, boy(), boy());
                });
                check("混双两男", "1 名男", () -> add(10, "A组", "太极五章", 1, boy(), boy()));
                check("换搭档", "重复报名", () -> {
                    long same = boy();
                    add(10, "A组", "太极五章", 1, same, girl());
                    add(10, "A组", "太极五章", 1, same, girl());
                });
                check("换队友", "重复报名", () -> {
                    long same = boy();
                    add(11, "A组", "太极四章", 1, same, boy(), boy());
                    add(11, "A组", "太极四章", 1, same, boy(), boy());
                });
                check("异性团体", "性别", () -> add(11, "A组", "太极四章", 1, boy(), boy(), girl()));
                check("团体少人", "人数", () -> add(11, "A组", "太极四章", 1, boy(), boy()));
            }
            case 4 -> {
                check("两人三项", "", () -> {
                    long same = boy();
                    one(15, "横踢", same);
                    one(15, "双飞踢", same);
                    one(15, "横踢", girl());
                });
                check("本队第3人", "最多", () -> races(3, 1));
                check("两队2人", "", () -> {
                    races(1, 1);
                    races(1, 2);
                });
                check("跨队第3人", "最多", () -> {
                    races(2, 1);
                    races(1, 2);
                });
                check("同动作重复", "重复报名", () -> {
                    long same = boy();
                    one(15, "横踢", same);
                    one(15, "横踢", same);
                });
            }
            case 5 -> {
                check("团体两人", "人数", () -> add(9, "甲组", "总重≤156kg", 1, boy(), boy()));
                check("男女各1队", "", () -> {
                    first();
                    add(9, "甲组", "总重≤144kg", 1, girl(), girl(), girl());
                });
                check("男甲2队", "最多", () -> {
                    first();
                    first();
                });
            }
            case 6 -> {
                check("30人", "", () -> fights(30, 1));
                check("31人", "最多", () -> fights(31, 1));
                check("满后开二队", "", () -> {
                    fights(30, 1);
                    fights(1, 2);
                });
                check("未满开二队", "报满", () -> {
                    fights(1, 1);
                    fights(1, 2);
                });
                check("第三队", "最多可报 2 支", () -> {
                    fights(30, 1);
                    fights(30, 2);
                    fights(1, 3);
                });
                check("报名时减员", "人数", () -> add(9, "甲组", "总重≤156kg", 1, boy(), boy()));
            }
            case 7 -> {
                check("混合舞加障碍跑", "", () -> {
                    long same = child();
                    one(13, "障碍跑", same);
                    dance(same, child(), child(), child(), athlete("女", "2020-04-03"));
                });
                check("同性别五人舞", "", () -> dance(child(), child(), child(), child(), child()));
                check("四人舞", "人数", () -> dance(child(), child(), child(), child()));
                check("同人两项体适能", "重复报名", () -> {
                    long same = child();
                    one(13, "障碍跑", same);
                    one(13, "折返跑", same);
                });
                check("舞蹈重复组队", "重复报名", () -> {
                    long same = child();
                    dance(same, child(), child(), child(), child());
                    dance(same, child(), child(), child(), child());
                });
            }
            case 8 -> {
                check("PK与击破兼报", "", () -> {
                    long same = boy();
                    one(0, "太极五章", same);
                    one(12, "正拳", same);
                });
                check("两项击破", "重复报名", () -> {
                    long same = boy();
                    one(12, "正拳", same);
                    one(12, "手刀", same);
                });
                check("分性别动作兼报", "", () -> {
                    long same = boy();
                    one(15, "横踢", same);
                    one(15, "双飞踢", same);
                    races(1, 1);
                    one(15, "横踢", girl());
                });
                check("同组动作第3人", "最多", () -> races(3, 1));
                check("出生边界", "", () -> one(0, "太极五章", athlete("男", "2013-12-31")));
            }
            case 9 -> {
                check("12人", "", () -> fights(12, 1));
                check("跨项第13人", "最多", () -> {
                    fights(12, 1);
                    one(8, "太极六章", girl());
                });
                check("竞技与品势互斥", "兼报", () -> {
                    long same = boy();
                    one(1, "42kg", same);
                    one(8, "太极六章", same);
                });
                check("纠正年龄交叠", "年龄", () -> add(1, "B组", "32kg", 1, athlete("男", "2013-12-31")));
            }
            case 10 -> {
                check("两队各两人", "", () -> {
                    races(2, 1);
                    races(2, 2);
                });
                check("同队第三人", "最多", () -> races(3, 1));
                check("二队第三人", "最多", () -> {
                    races(1, 1);
                    races(3, 2);
                });
                check("动作兼报", "重复报名", () -> {
                    long same = boy();
                    one(15, "横踢", same);
                    one(15, "双飞踢", same);
                });
                check("跨组跨动作第三人", "最多", () -> {
                    one(15, "横踢", boy());
                    one(15, "双飞踢", girl());
                    add(15, "B组", "双飞踢", 1, athlete("女", "2014-01-01"));
                });
            }
        }
    }

    private void check(String label, String rejection, Runnable scenario) {
        unit();
        scenario.run();
        try {
            if (rejection.isEmpty()) {
                accept();
                results.add(new Result(label, "", "报名已提交，待审核"));
            } else results.add(new Result(label, rejection, reject(rejection)));
        } catch (RuntimeException | AssertionError failure) {
            throw new AssertionError("样本 " + sample + " · " + label, failure);
        }
    }
}
