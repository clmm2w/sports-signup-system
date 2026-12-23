package com.example.signupbackend.builder;

import com.example.signupbackend.service.SignupService;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

final class AgentTrialSignups extends BuilderSignupFixture {
    record Outcome(String scenario, String expected, String actual) {}
    final List<Outcome> results = new ArrayList<>();
    private final AgentTrialDocument sample;

    AgentTrialSignups(JdbcTemplate db, SignupService service, long event, AgentTrialDocument sample) {
        super(db,service,event);
        this.sample = sample;
    }

    void verify() {
        openTestWindow();
        switch (sample) {
            case SHOAL -> {
                probe("四人、五条参赛记录","",() -> {
                    long person = athlete("男",sample.to);
                    add(SPEED,sample.group,"横踢",1,person);
                    add(SPEED,sample.group,"双飞踢",1,person);
                    roster(1,3,"横踢");
                });
                probe("俱乐部第五人","本场比赛每单位最多可报 4",() -> roster(1,5,"横踢"));
                probe("超龄一天","年龄",() -> add(SPEED,sample.group,"双飞踢",1,athlete("男","2014-03-31")));
            }
            case SILK -> {
                probe("男女独立名额","",() -> {
                    add(FIGHT,sample.group,"35kg",1,athlete("男",sample.from));
                    add(FIGHT,sample.group,"32kg",1,athlete("女",sample.to));
                });
                probe("同级第二人","每单位最多可报 1",() -> roster(1,2,"35kg"));
                probe("同一人跨两项","兼报",() -> {
                    long person = athlete("男",sample.from);
                    add(FIGHT,sample.group,"35kg",1,person);
                    add(FORM,sample.group,"太极四章",1,person);
                });
            }
            case RIDGE -> {
                probe("一队三人二队两人","",() -> { roster(1,3,"太极五章"); roster(2,2,"太极五章"); });
                probe("首队未满","报满",() -> { roster(1,2,"太极五章"); roster(2,1,"太极五章"); });
                probe("多报第三队","最多可报 2 支代表队",() -> {
                    roster(1,3,"太极五章"); roster(2,3,"太极五章"); roster(3,1,"太极五章");
                });
            }
            case LAMP -> {
                probe("分队共三人","",() -> { roster(1,2,"手刀"); roster(2,1,"手刀"); });
                probe("分队共四人","本场比赛每单位最多可报 3",() -> { roster(1,2,"手刀"); roster(2,2,"手刀"); });
            }
            case REED -> {
                probe("一队满，二队占余下三席","",() -> { roster(1,4,"正拳"); roster(2,3,"正拳"); });
                probe("两队各满但学校超额","本场比赛每单位最多可报 7",() -> { roster(1,4,"正拳"); roster(2,4,"正拳"); });
                probe("一队未满先报二队","报满",() -> { roster(1,3,"正拳"); roster(2,2,"正拳"); });
                probe("首队超过自身上限","最多可报4名",() -> roster(1,5,"正拳"));
            }
            case OAR -> {
                probe("首尾日期的一男一女","",() -> pair(athlete("男",sample.from),athlete("女",sample.to)));
                probe("两名男选手","1 名男",() -> pair(athlete("男",sample.from),athlete("男",sample.to)));
                probe("换搭档重复参赛","重复报名",() -> {
                    long boy = athlete("男",sample.to);
                    pair(boy,athlete("女",sample.from));
                    pair(boy,athlete("女",sample.to));
                });
            }
            case WILLOW -> {
                probe("品势同单位跨队合计两人","",() -> { roster(1,1,"太极三章"); roster(2,1,"太极三章"); });
                probe("品势同单位跨队超限","每单位最多可报 2",() -> { roster(1,2,"太极三章"); roster(2,2,"太极三章"); });
                probe("竞速按队各三人","",() -> { speed(1,3); speed(2,3); });
                probe("竞速按队合并动作超限","每支代表队最多可报 3",() -> speed(1,4));
                probe("两项由同一人兼报","",() -> {
                    long person = athlete("男",sample.from);
                    add(FORM,sample.group,"太极三章",1,person);
                    add(SPEED,sample.group,"侧踢",1,person);
                });
            }
            case FOAM -> {
                probe("同一代表队报一男团两女团","",() -> { trio("男"); trio("女"); trio("女"); });
                probe("男团组合超限","最多可报 1 支队伍",() -> { trio("男"); trio("男"); });
                probe("女团组合超限","最多可报 2 支队伍",() -> { trio("女"); trio("女"); trio("女"); });
                probe("组合缺人","人数",() -> add(TEAM_FORM,sample.group,"太极六章",1,
                        athlete("男",sample.from),athlete("男",sample.to)));
            }
            case NORTH -> {
                probe("三队合计八人","",() -> { roster(1,3,"障碍跑"); roster(2,3,"障碍跑"); roster(3,2,"障碍跑"); });
                probe("三队合计九人","本场比赛每单位最多可报 8",() -> {
                    for (int no=1;no<=3;no++) roster(no,3,"障碍跑");
                });
                probe("前队未满也可开后队","",() -> { roster(1,1,"障碍跑"); roster(2,2,"立定跳远"); });
                probe("第四支代表队","最多可报 3 支代表队",() -> {
                    for (int no=1;no<=4;no++) roster(no,1,"立定跳远");
                });
                probe("同一孩子两个比赛内容","重复报名",() -> {
                    long child = athlete("男",sample.from);
                    add(FITNESS,sample.group,"障碍跑",1,child);
                    add(FITNESS,sample.group,"立定跳远",1,child);
                });
            }
            case BLOSSOM -> {
                probe("换搭档及跨项目均允许","",() -> {
                    long girl = athlete("女",sample.to);
                    add(PAIR,sample.group,"太极八章",1,girl,athlete("男",sample.from));
                    add(PAIR,sample.group,"太极八章",1,girl,athlete("男",sample.to));
                    add(FORM,sample.group,"太极七章",1,girl);
                });
                probe("同一配对重复申报","重复报名",() -> {
                    long girl = athlete("女",sample.to), boy = athlete("男",sample.from);
                    add(PAIR,sample.group,"太极八章",1,girl,boy);
                    add(PAIR,sample.group,"太极八章",1,boy,girl);
                });
                probe("个人品势单位第四人","每单位最多可报 3",() -> roster(1,4,"太极七章"));
            }
            case QUARTZ -> {
                probe("男女同场六人组合","",() -> dance(6,null));
                probe("组合少一人","人数",() -> dance(5,null));
                probe("跨组合重复成员","重复报名",() -> {
                    long boy = athlete("男",sample.to);
                    dance(6,boy);
                    dance(6,boy);
                });
            }
            case PINE -> {
                probe("男女同公斤数分别计算","",() -> {
                    roster(1,2,"28kg");
                    add(FIGHT,sample.group,"28kg",1,athlete("女",sample.to));
                });
                probe("同性别公斤级第三人","每单位最多可报 2",() -> roster(1,3,"28kg"));
                probe("各级未超但项目超额","每单位最多可报 5",() -> {
                    for (String item : List.of("28kg","32kg","32kg+")) roster(1,2,item);
                });
                probe("同一选手跨级别","重复报名",() -> {
                    long child = athlete("男",sample.from);
                    add(FIGHT,sample.group,"28kg",1,child);
                    add(FIGHT,sample.group,"32kg",1,child);
                });
            }
            case CEDAR, KITE, CLOUD -> throw new AssertionError("不应创建赛事");
        }
    }

    private void dance(int size, Long first) {
        var ids = new Long[size];
        for (int i=0;i<size;i++) ids[i] = i == 0 && first != null ? first : athlete(i%2 == 0 ? "男" : "女",sample.from);
        add(DANCE,sample.group,"规定曲目",1,ids);
    }

    private void pair(long first, long second) {
        add(PAIR,sample.group,"太极二章",1,first,second);
    }

    private void speed(int no, int n) {
        for (int i=0; i<n; i++)
            add(SPEED,sample.group,i%2 == 0 ? "侧踢" : "前踢",no,athlete(i%2 == 0 ? "男" : "女",sample.from));
    }

    private void trio(String sex) {
        add(TEAM_FORM,sample.group,"太极六章",1,athlete(sex,sample.from),athlete(sex,sample.from),athlete(sex,sample.to));
    }

    private void roster(int no, int count, String item) {
        for (int i=0;i<count;i++) add(sample.codes.get(0),sample.group,item,no,athlete("男",sample.from));
    }

    private void probe(String name,String reason,Runnable arrange) {
        unit();
        arrange.run();
        String actual = "未通过断言";
        try {
            if (reason.isEmpty()) {
                accept();
                actual = "允许";
            } else actual = reject(reason);
        } finally {
            results.add(new Outcome(name,reason.isEmpty() ? "允许" : reason,actual));
        }
    }
}
