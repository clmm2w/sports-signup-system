package com.example.signupbackend.builder;

import com.example.signupbackend.service.SignupService;
import org.springframework.jdbc.core.JdbcTemplate;

final class BuilderSignupChecks extends BuilderSignupFixture {
    private final boolean hangzhou;

    BuilderSignupChecks(JdbcTemplate db, SignupService service, long event, boolean hangzhou) {
        super(db, service, event);
        this.hangzhou = hangzhou;
    }

    void verify() {
        unit();
        fight(1, athlete("男", "2010-01-01"));
        reject("尚未审核");
        db.update("UPDATE event SET audit_status='approved' WHERE id=?", event);
        reject("报名已结束");
        db.update("UPDATE event SET status='open',date=CURRENT_DATE+INTERVAL 2 DAY,signup_start=NOW()-INTERVAL 1 DAY,game_start=NOW()+INTERVAL 2 DAY,game_end=NOW()+INTERVAL 3 DAY,signup_end=NOW()+INTERVAL 1 DAY WHERE id=?", event);
        accept();
        int max = hangzhou ? 40 : 30;
        roster(max);
        accept();
        roster(max + 1);
        reject("最多可报" + max);
        roster(1, max + 1);
        if (hangzhou) accept(); else reject("最多可报30");
        roster(1, max);
        accept();
        roster(0, 1);
        reject("不能跳过");
        roster(1, 1, 1, 1);
        accept(); // The preferred three-team ceiling is manual.
        unit();
        fight(1, athlete("女","2010-01-01"));
        reject("性别");
        unit();
        fight(1, athlete("男",hangzhou ? "2012-01-01" : "2011-01-01"));
        reject("年龄");
        unit();
        long same = athlete("男","2010-01-01");
        fight(1, same);
        add(1, "A组", "60kg", 1, same);
        reject("重复报名");
        String group = hangzhou ? "少年甲组" : "A组";
        String form = hangzhou ? "太极6章" : "绿带·太极三章";
        unit();
        same = athlete("男","2010-01-01");
        fight(1, same);
        add(8,group,form,1,same);
        accept();
        unit();
        same = athlete("男","2010-01-01");
        fight(1, same);
        add(8,group,form,2,same);
        reject("不能同时属于");
        unit();
        add(10,group,form,1,male(),male());
        reject("1 名男");
        unit();
        add(10,group,form,1,male(),female());
        accept();
        unit();
        add(11,group,form,1,male(),hangzhou ? male() : female());
        reject("人数");
        unit();
        add(11,group,form,1,male(),male(),hangzhou ? female() : male());
        reject("性别");
        unit();
        add(11,group,form,1,male(),male(),hangzhou ? male() : female());
        accept();
        unit();
        add(10,group,form,1,male(),athlete("女","2014-01-01"));
        if (hangzhou) accept(); else reject("年龄");
        unit();
        add(11,group,form,1,male(),athlete("男","2014-01-01"),athlete(hangzhou ? "男":"女","2014-01-02"));
        if (hangzhou) accept(); else reject("年龄");
        if (hangzhou) {
            unit();
            add(11,group,form,1,athlete("男","2014-01-01"),athlete("男","2015-01-01"),athlete("男","2016-01-01"));
            reject("至少需要");
            unit();
            add(10,group,form,1,male(),athlete("女","2009-12-31"));
            reject("不能下调");
            unit();
            long anchor = male();
            add(11,group,form,1,anchor,male(),male());
            add(11,group,form,1,anchor,male(),male());
            reject("重复报名");
            unit();
            anchor = male();
            add(10,group,form,1,anchor,female());
            add(10,group,form,1,anchor,female());
            reject("重复报名");
        } else {
            unit();
            long shared = male();
            add(10,group,form,1,shared,female());
            add(10,group,form,1,shared,female());
            accept(); // No athlete-specific limit in this regulation.
            unit();
            add(8,"F组","平原",1,athlete("女","2019-01-01"));
            reject("没有该级别");
            unit();
            add(8,"F组","太极一章",1,athlete("女","2019-01-01"));
            accept();
            unit();
            same = male();
            add(8,group,form,1,same);
            add(8,group,"平原",1,same);
            reject("重复报名");
        }
    }

    private void roster(int... sizes) {
        unit();
        for (int i=0; i<sizes.length; i++)
            for (int j=0; j<sizes[i]; j++) fight(i+1, male());
    }

    private long male() { return athlete("男","2010-01-01"); }
    private long female() { return athlete("女","2010-01-01"); }
    private void fight(int no, long athlete) { add(1, "A组", "55kg", no, athlete); }

}
