package db.migration;

import com.example.signupbackend.sportsmeet.MeetRoster;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import java.sql.*;
import java.util.*;

/** Runs once under Flyway; keeps every source identifier and existing audit intact. */
public class V20260914_02__SplitSportsMeetRosters extends BaseJavaMigration {
    @Override public void migrate(Context context) throws Exception {
        var db=context.getConnection(); var json=new ObjectMapper();
        boolean autoCommit=db.getAutoCommit();
        if(autoCommit)db.setAutoCommit(false);
        try {
        try(var query=db.createStatement();var rows=query.executeQuery("SELECT event_id,revision,roster_json FROM sports_meet")) {
            while(rows.next()) {
                long event=rows.getLong(1),version=rows.getLong(2);
                var roster=json.readValue(rows.getString(3),MeetRoster.class); roster.validate();
                for(Long unit:roster.unitIds()) {
                    var students=roster.students().stream().filter(s->unit.equals(s.unitId())).toList();
                    var ids=new HashSet<String>();students.forEach(s->ids.add(s.id()));
                    var part=new MeetRoster(roster.config(),List.of(unit),roster.projects(),students,
                            roster.entries().stream().filter(e->ids.contains(e.studentId())).toList(),
                            roster.relays().stream().filter(r->unit.equals(r.unitId())).toList());
                    String status=part.activeStudents().isEmpty()?"draft":"pending";
                    String reason=status.equals("pending")?"历史名单转入待审核":"历史学生名单转入草稿";
                    String content=json.writeValueAsString(part);
                    try(var insert=db.prepareStatement("INSERT INTO sports_meet_submission(event_id,unit_id,roster_json,status,reason,submitted_at) VALUES(?,?,?,?,?,?)")) {
                        insert.setLong(1,event);insert.setLong(2,unit);insert.setString(3,content);insert.setString(4,status);insert.setString(5,reason);
                        insert.setTimestamp(6,status.equals("pending")?new Timestamp(System.currentTimeMillis()):null);insert.executeUpdate();
                    }
                    try(var audit=db.prepareStatement("INSERT INTO sports_meet_submission_audit(event_id,unit_id,revision,action,status,reason,roster_json) VALUES(?,?,0,'migration',?,?,?)")) {
                        audit.setLong(1,event);audit.setLong(2,unit);audit.setString(3,status);audit.setString(4,reason);audit.setString(5,content);audit.executeUpdate();
                    }
                    try(var count=db.prepareStatement("INSERT INTO sports_meet_unit(event_id,unit_id,athlete_count,entry_count,submitted_count) VALUES(?,?,0,0,?) ON DUPLICATE KEY UPDATE athlete_count=0,entry_count=0,submitted_count=?")) {
                        int n=status.equals("pending")?part.activeStudents().size():0;
                        count.setLong(1,event);count.setLong(2,unit);count.setInt(3,n);count.setInt(4,n);count.executeUpdate();
                    }
                }
                String config=json.writeValueAsString(new MeetRoster(roster.config(),roster.unitIds(),roster.projects(),List.of(),List.of(),List.of()));
                try(var update=db.prepareStatement("UPDATE sports_meet SET roster_json=?,revision=revision+1,athlete_count=0,unit_count=0,entry_count=0 WHERE event_id=?")) {
                    update.setString(1,config);update.setLong(2,event);update.executeUpdate();
                }
                try(var audit=db.prepareStatement("INSERT INTO sports_meet_audit(event_id,revision,operator_id,reason,roster_json) VALUES(?,?,0,'历史名单按学院转入审核',?)")) {
                    audit.setLong(1,event);audit.setLong(2,version+1);audit.setString(3,rows.getString(3));audit.executeUpdate();
                }
            }
        }
        if(autoCommit)db.commit();
        } catch(Exception e) { if(autoCommit)db.rollback(); throw e; }
        finally { if(autoCommit)db.setAutoCommit(true); }
    }
}
