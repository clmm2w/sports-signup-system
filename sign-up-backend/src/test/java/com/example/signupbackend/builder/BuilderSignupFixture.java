package com.example.signupbackend.builder;

import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.entity.SignupSubmissionRequest.Item;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.SignupService;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;


abstract class BuilderSignupFixture {
    final JdbcTemplate db;
    final long event;
    private final SignupService service;
    final User actor = new User();
    final List<Item> entries = new ArrayList<>();

    BuilderSignupFixture(JdbcTemplate db, SignupService service, long event) {
        this.db = db;
        this.service = service;
        this.event = event;
    }

    // Only for synthetic events in the dedicated test schema. Preserve archived fixture dates.
    void openTestWindow() {
        assertEquals("event_builder_test",db.queryForObject("SELECT DATABASE()",String.class));
        db.update("UPDATE event SET audit_status='approved',status='open',date=CURRENT_DATE+INTERVAL 2 DAY," +
                "signup_start=NOW()-INTERVAL 1 DAY,signup_end=NOW()+INTERVAL 1 DAY," +
                "game_start=NOW()+INTERVAL 2 DAY,game_end=NOW()+INTERVAL 3 DAY WHERE id=?",event);
    }

    void unit() {
        entries.clear();
        String name = "模拟单位" + UUID.randomUUID();
        db.update("INSERT INTO unit(name,type,contact_person,contact_phone,address) VALUES (?,'测试','测试','00000000000','测试')", name);
        long id = db.queryForObject("SELECT id FROM unit WHERE name=?", Long.class, name);
        db.update("INSERT INTO user(username,nickname,password,role,user_type,unit_id) VALUES (?,'测试','unused','user','unit_admin',?)", name, id);
        actor.setId(db.queryForObject("SELECT id FROM user WHERE username=?", Long.class, name));
        actor.setUnitId(id);
        actor.setRole("user");
        actor.setUserType("unit_admin");
        actor.setEnabled(1);
    }

    long athlete(String gender, String birth) {
        String document = "TEST" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase(Locale.ROOT);
        db.update("INSERT INTO athlete(unit_id,name,identity_type,issuing_country,id_card,gender,birthdate) VALUES (?,?,'PASSPORT','CN',?,?,?)",
                actor.getUnitId(), "模拟队员" + document.substring(4, 10), document, gender, birth);
        return db.queryForObject("SELECT id FROM athlete WHERE id_card=?", Long.class, document);
    }

    void add(int code, String group, String level, int no, Long... ids) {
        var item = new Item();
        item.setContestGroupId(db.queryForObject("SELECT g.id FROM contest_group g JOIN contest c ON c.id=g.contest_id WHERE g.event_id=? AND c.project_code=? AND g.name=?",Long.class,event,code,group));
        item.setItem(level);
        item.setSignupType(TaekwondoProjects.type(code));
        item.setDelegationNo(no);
        item.setAthleteIds(List.of(ids));
        entries.add(item);
    }

    SignupSubmissionRequest request() {
        var r = new SignupSubmissionRequest();
        r.setEventId(event);
        r.setUnitId(actor.getUnitId());
        r.setItems(entries);
        r.setCoachIds(List.of());
        return r;
    }

    void accept() {
        var saved = service.saveFullSignup(request(),actor);
        assertEquals("pending", saved.getStatus());
        assertEquals(entries.size(),db.queryForObject("SELECT COUNT(*) FROM signup_detail WHERE signup_id=?",Integer.class,saved.getId()));
    }

    String reject(String reason) {
        var error = assertThrows(IllegalArgumentException.class, () -> service.saveFullSignup(request(), actor),reason);
        assertTrue(error.getMessage().contains(reason),error.getMessage());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM signup_participant WHERE event_id=? AND unit_id=?",Integer.class,event,actor.getUnitId()));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM signup WHERE event_id=? AND unit_id=?",Integer.class,event,actor.getUnitId()));
        return error.getMessage();
    }
}
