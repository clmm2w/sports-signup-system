package com.example.signupbackend.sportsmeet;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.sql.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Explicitly opt in with an EMPTY, disposable MySQL database; never runs against app configuration. */
@EnabledIfSystemProperty(named="sports.mysql.url",matches="jdbc:mysql://127\\.0\\.0\\.1:.*_sports_unit_test.*")
class MeetMigrationTest {
 @Test void migrateHistoricalThirteenCollegeRosterAndPreserveLegacy() throws Exception {
  String url=System.getProperty("sports.mysql.url");
  var flyway=Flyway.configure().dataSource(url,"root","").locations("classpath:db/migration").target("20260913.01").load();flyway.migrate();
  try(var db=DriverManager.getConnection(url,"root","");var stmt=db.createStatement()) {
   stmt.executeUpdate("INSERT INTO event(id,name,date,location,status,host,signup_start,signup_end,game_start,game_end,contact,audit_status,registration_mode) VALUES(100,'学院自主报名测试','2027-11-06','田径场','open','学校','2026-01-01','2027-10-19','2027-11-06','2027-11-07','测试','approved','SPORTS_MEET'),(101,'原有跆拳道测试','2027-11-06','体育馆','open','学校','2026-01-01','2027-10-19','2027-11-06','2027-11-07','测试','approved','STANDARD')");
   var base=MeetRoster.university();var units=new ArrayList<Long>();var ss=new ArrayList<MeetRoster.Student>();var es=new ArrayList<MeetRoster.Entry>();var rs=new ArrayList<MeetRoster.Relay>();
   for(long u=1;u<=13;u++) {
    units.add(u);stmt.executeUpdate("INSERT INTO unit(id,name,type) VALUES("+u+",'测试学院"+u+"','学院')");
    for(String sex:List.of("男","女")) {
     String prefix=sex.equals("男")?"M":"F";var members=new ArrayList<String>();
     for(int i=0;i<4;i++){String sid=u+"-"+prefix+"-"+i;members.add(sid);ss.add(new MeetRoster.Student(sid,"同名学生",sex,"00"+sid,u));es.add(new MeetRoster.Entry(sid,prefix+"-"+(i==3?"200M":"100M")));}
     for(String relay:List.of("4X100","4X400"))rs.add(new MeetRoster.Relay(u+"-"+prefix+relay,u,prefix+"-"+relay,members));
    }
   }
   var roster=new MeetRoster(base.config(),units,base.projects(),ss,es,rs);roster.validate();
   try(var insert=db.prepareStatement("INSERT INTO sports_meet(event_id,source_id,revision,roster_json,athlete_count,unit_count,entry_count) VALUES(100,'migration-source',7,?,104,13,156)")){insert.setString(1,new ObjectMapper().writeValueAsString(roster));insert.executeUpdate();}
   stmt.executeUpdate("INSERT INTO user(id,username,password,nickname,role,user_type,unit_id) VALUES(1,'migration-user','local-only','测试','user','unit_admin',1)");
   stmt.executeUpdate("INSERT INTO signup(event_id,unit_id,user_id,status) VALUES(101,1,1,'approved')");
  }
  var current=Flyway.configure().dataSource(url,"root","").locations("classpath:db/migration").load();
  int pending=current.info().pending().length;
  assertTrue(pending>0);
  assertEquals(pending,current.migrate().migrationsExecuted);
  try(var db=DriverManager.getConnection(url,"root","");var stmt=db.createStatement()) {
   try(var rows=stmt.executeQuery("SELECT status,roster_json FROM sports_meet_submission WHERE event_id=100")){int n=0,athletes=0,relays=0;while(rows.next()){n++;assertEquals("pending",rows.getString(1));var r=new ObjectMapper().readValue(rows.getString(2),MeetRoster.class);r.validate();athletes+=r.students().size();relays+=r.relays().size();assertTrue(r.students().stream().allMatch(s->s.studentNo().startsWith("00")));}assertEquals(13,n);assertEquals(104,athletes);assertEquals(52,relays);}
   try(var r=stmt.executeQuery("SELECT source_id,revision,athlete_count,roster_json FROM sports_meet WHERE event_id=100")){assertTrue(r.next());assertEquals("migration-source",r.getString(1));assertEquals(8,r.getLong(2));assertEquals(0,r.getInt(3));assertTrue(new ObjectMapper().readValue(r.getString(4),MeetRoster.class).students().isEmpty());}
   try(var r=stmt.executeQuery("SELECT COUNT(*) FROM sports_meet_submission_audit WHERE action='migration'")){r.next();assertEquals(13,r.getInt(1));}
   try(var r=stmt.executeQuery("SELECT e.registration_mode,s.status FROM event e JOIN signup s ON s.event_id=e.id WHERE e.id=101")){assertTrue(r.next());assertEquals("STANDARD",r.getString(1));assertEquals("approved",r.getString(2));}
  }
  assertEquals(0,current.migrate().migrationsExecuted);
 }
}
