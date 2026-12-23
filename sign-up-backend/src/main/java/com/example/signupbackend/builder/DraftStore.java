package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Summary;
import com.example.signupbackend.service.SignupConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class DraftStore {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    record Draft(String id, int revision, String fileName, Long eventId, BuilderDraft state) {
        void requireEditable(int expected) {
            if (eventId != null) throw new IllegalArgumentException("此草稿已创建赛事，不能重复编辑");
            if (revision != expected) throw conflict();
        }
    }

    void requireVersion(long owner, String id, int version) {
        if (!Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM ai_event_draft WHERE id=? AND owner_id=? AND builder_version=?)
                """, Boolean.class, id, owner, version))) throw new SecurityException("无法访问此草稿");
    }

    List<Summary> list(long owner, int version) {
        return db.query("""
                SELECT id, title, event_id, updated_at FROM ai_event_draft
                WHERE owner_id=? AND builder_version=? ORDER BY updated_at DESC LIMIT 100
                """, (r, i) -> new Summary(r.getString(1), r.getString(2), r.getObject(3, Long.class),
                r.getTimestamp(4).toLocalDateTime().toString()), owner, version);
    }

    Draft get(long owner, String id, boolean lock) {
        List<Draft> rows = db.query("""
                SELECT id, revision, file_name, event_id, state_json FROM ai_event_draft
                WHERE id=? AND owner_id=?
                """ + (lock ? " FOR UPDATE" : ""),
                (r, i) -> new Draft(r.getString(1), r.getInt(2), r.getString(3), r.getObject(4, Long.class),
                        json.readValue(r.getString(5), BuilderDraft.class)), id, owner);
        if (rows.isEmpty()) throw new SecurityException("无法访问此草稿");
        return rows.get(0);
    }

    Draft insert(long owner, String fileName, byte[] contents, BuilderDraft state) {
        return insert(owner, fileName, contents, state, 1);
    }

    Draft insert(long owner, String fileName, byte[] contents, BuilderDraft state, int version) {
        if (db.queryForObject("SELECT COUNT(*) FROM ai_event_draft WHERE owner_id=? AND builder_version=? AND event_id IS NULL",
                Integer.class, owner, version) >= 30) throw new IllegalArgumentException("最多保留 30 个未提交草稿，请先删除不需要的草稿");
        String id = UUID.randomUUID().toString();
        state.fileDigest = digest(contents);
        state.fileSize = contents.length;
        db.update("""
            INSERT INTO ai_event_draft(id,owner_id,title,file_name,source_file,state_json,builder_version)
            VALUES(?,?,?,?,?,?,?)
            """, id, owner, title(state), fileName, contents, encode(state), version);
        return new Draft(id, 1, fileName, null, state);
    }

    Draft save(long owner, Draft d) {
        if (db.update("""
                UPDATE ai_event_draft SET title=?, state_json=?, revision=revision+1, updated_at=NOW(3)
                WHERE id=? AND owner_id=? AND revision=? AND event_id IS NULL
                """, title(d.state()), encode(d.state()), d.id(), owner, d.revision()) != 1) throw conflict();
        return new Draft(d.id(), d.revision() + 1, d.fileName(), null, d.state());
    }

    void delete(long owner, String id, int revision) {
        if (db.update("DELETE FROM ai_event_draft WHERE owner_id=? AND id=? AND revision=? AND event_id IS NULL",
                owner, id, revision) != 1) throw conflict();
    }

    record SourceFile(String name, byte[] bytes) {}

    SourceFile source(long owner, String id) {
        List<SourceFile> files = db.query("""
            SELECT d.file_name, COALESCE(d.source_file, r.contents)
            FROM ai_event_draft d LEFT JOIN ai_event_regulation r ON d.event_id=r.event_id
            WHERE d.id=? AND d.owner_id=?
            """, (r, i) -> new SourceFile(r.getString(1), r.getBytes(2)), id, owner);
        if (files.isEmpty()) throw new SecurityException("无法访问此规程");
        if (files.get(0).bytes() == null) throw new IllegalArgumentException("原规程已被替换或移除");
        return files.get(0);
    }

    void checkDuplicate(EventPlan p) {
        if (db.queryForObject("SELECT COUNT(*) FROM event WHERE name=? AND date=?", Integer.class,
                p.name, p.gameStart.substring(0, 10)) > 0)
            throw new IllegalArgumentException("同名同日赛事已存在，请先核对赛事列表，避免重复创建。");
    }

    Draft complete(long owner, Draft d, long eventId) {
        EventPlan p = d.state().plan;
        String key = digest((p.name.replaceAll("\\s+", "") + "\n" + p.gameStart.substring(0, 10)).getBytes(StandardCharsets.UTF_8));
        d.state().undo.clear();
        if (db.update("""
                UPDATE ai_event_draft SET event_id=?, committed_key=?, source_file=NULL, state_json=?,
                  revision=revision+1, updated_at=NOW(3)
                WHERE id=? AND owner_id=? AND revision=? AND event_id IS NULL
                """, eventId, key, encode(d.state()), d.id(), owner, d.revision()) != 1) throw conflict();
        return new Draft(d.id(), d.revision() + 1, d.fileName(), eventId, d.state());
    }

    List<String> manual(long owner, boolean admin, long eventId) {
        var values = db.query("""
                SELECT d.state_json FROM ai_event_draft d JOIN event e ON d.event_id=e.id
                WHERE e.id=? AND (? OR e.organizer_id=? OR e.creator_id=?)
                """, (r,i) -> json.readValue(r.getString(1), BuilderDraft.class), eventId, admin, owner, owner);
        return values.isEmpty() ? List.of() : values.get(0).reviewItems();
    }

    static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private String encode(BuilderDraft state) {
        String body = json.writeValueAsString(state);
        if (body.length() > 2_000_000) throw new IllegalArgumentException("草稿内容过长，请缩短修改内容");
        return body;
    }

    private String title(BuilderDraft d) {
        String name = d.plan.name;
        return name.isBlank() ? "待核对的赛事" : name.substring(0, Math.min(200, name.length()));
    }

    private static SignupConflictException conflict() {
        return new SignupConflictException("草稿已在其他页面更新或删除，请重新打开后再操作。");
    }
}
