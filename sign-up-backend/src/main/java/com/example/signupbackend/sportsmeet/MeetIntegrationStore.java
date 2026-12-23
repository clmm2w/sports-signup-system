package com.example.signupbackend.sportsmeet;

import lombok.Data;
import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;

@Mapper
public interface MeetIntegrationStore {
    @Data class Link { private Long eventId; private String sourceId; private Long trackOwnerId; private Long trackGameId; private boolean confirmed; }
    @Data class Code { private String codeHash; private Long eventId; private LocalDateTime expiresAt; private Long claimedOwnerId; private Long claimedGameId; private LocalDateTime claimedAt; }
    @Data class Preview { private Long eventId; private String previewId; private long revision; private String documentJson; private String mappingJson; private String remoteToken; private Long createdBy; private LocalDateTime expiresAt; }

    @Select("SELECT * FROM sports_meet_link WHERE event_id=#{id}") Link link(Long id);
    @Select("SELECT * FROM sports_meet_link WHERE track_owner_id=#{owner} AND track_game_id=#{game}") Link target(@Param("owner") Long owner,@Param("game") Long game);
    @Update("UPDATE sports_meet_link SET confirmed=TRUE WHERE event_id=#{id}") int confirm(Long id);
    @Insert("INSERT INTO sports_meet_link(event_id,source_id,track_owner_id,track_game_id) VALUES(#{eventId},#{sourceId},#{trackOwnerId},#{trackGameId})") void insertLink(Link link);
    @Delete("DELETE FROM sports_meet_link WHERE event_id=#{id} AND confirmed=FALSE") int deletePending(Long id);
    @Delete("DELETE FROM sports_meet_link_code WHERE event_id=#{id}") void deleteCodes(Long id);
    @Delete("DELETE FROM sports_meet_link_code WHERE event_id=#{id} AND claimed_at IS NULL") void invalidateCodes(Long id);
    @Insert("INSERT INTO sports_meet_link_code(code_hash,event_id,expires_at,created_by) VALUES(#{hash},#{eventId},#{expires},#{userId})") void insertCode(@Param("hash") String hash,@Param("eventId") Long eventId,@Param("expires") LocalDateTime expires,@Param("userId") Long userId);
    @Insert("INSERT INTO sports_meet_link_code(code_hash,event_id,expires_at,created_by,claimed_owner_id,claimed_game_id,claimed_at) VALUES(#{hash},#{eventId},#{expires},#{userId},#{owner},#{game},NOW())") void insertRecoveryCode(@Param("hash") String hash,@Param("eventId") Long eventId,@Param("expires") LocalDateTime expires,@Param("userId") Long userId,@Param("owner") Long owner,@Param("game") Long game);
    @Select("SELECT * FROM sports_meet_link_code WHERE code_hash=#{hash} FOR UPDATE") Code lockCode(String hash);
    @Update("UPDATE sports_meet_link_code SET claimed_owner_id=#{owner},claimed_game_id=#{game},claimed_at=NOW() WHERE code_hash=#{hash} AND claimed_at IS NULL") int claimCode(@Param("hash") String hash,@Param("owner") Long owner,@Param("game") Long game);
    @Select("SELECT * FROM sports_meet_sync_preview WHERE event_id=#{id} FOR UPDATE") Preview lockPreview(Long id);
    @Insert("INSERT INTO sports_meet_sync_preview(event_id,preview_id,revision,document_json,mapping_json,remote_token,created_by,expires_at) VALUES(#{eventId},#{previewId},#{revision},#{documentJson},#{mappingJson},#{remoteToken},#{createdBy},#{expiresAt}) ON DUPLICATE KEY UPDATE preview_id=VALUES(preview_id),revision=VALUES(revision),document_json=VALUES(document_json),mapping_json=VALUES(mapping_json),remote_token=VALUES(remote_token),created_by=VALUES(created_by),expires_at=VALUES(expires_at)") void savePreview(Preview preview);
}
