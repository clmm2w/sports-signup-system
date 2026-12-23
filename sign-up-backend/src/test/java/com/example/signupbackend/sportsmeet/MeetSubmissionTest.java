package com.example.signupbackend.sportsmeet;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MeetSubmissionTest {
    EventMapper events=mock(EventMapper.class); UnitMapper units=mock(UnitMapper.class);MeetStore store=mock(MeetStore.class);
    MeetService service=new MeetService(events,units,store);ObjectMapper json=new ObjectMapper();
    Event event=new Event();User organizer=user(1,"organizer",null),admin=user(2,"admin",null),college=user(3,"user",10L),other=user(4,"user",20L);
    Map<Long,MeetStore.Submission> db=new HashMap<>();MeetStore.Snapshot snapshot=new MeetStore.Snapshot();
    MeetRoster config;
    static User user(long id,String role,Long unit){var u=new User();u.setId(id);u.setRole(role);u.setUserType("unit_admin");u.setUnitId(unit);u.setEnabled(1);return u;}
    @BeforeEach void setup()throws Exception {
        var base=MeetRoster.university();config=new MeetRoster(base.config(),List.of(10L,20L),base.projects(),List.of(),List.of(),List.of());
        event.setId(1L);event.setRegistrationMode("SPORTS_MEET");event.setAuditStatus("approved");event.setOrganizerId(1L);event.setSignupEnd(LocalDateTime.now(MeetService.ZONE).plusDays(1));
        when(events.findByIdForUpdate(1L)).thenReturn(event);
        snapshot.setEventId(1L);snapshot.setSourceId("source");snapshot.setRosterJson(json.writeValueAsString(config));when(store.find(1L)).thenReturn(snapshot);
        List<Unit> us=new ArrayList<>();for(Long id:config.unitIds()){var u=new Unit();u.setId(id);u.setName("学院"+id);us.add(u);when(units.findById(id)).thenReturn(u);}
        when(units.findAll()).thenReturn(us);
        when(store.submissions(1L)).thenAnswer(i->new ArrayList<>(db.values()));when(store.submission(eq(1L),anyLong())).thenAnswer(i->db.get(i.<Long>getArgument(1)));
        doAnswer(i->{var s=new MeetStore.Submission();s.setEventId(1L);s.setUnitId(i.getArgument(1));s.setRosterJson(i.getArgument(2));s.setStatus("draft");s.setReason("");db.put(s.getUnitId(),s);return null;}).when(store).createSubmission(eq(1L),anyLong(),anyString());
        when(store.updateSubmission(any())).thenReturn(1);
        when(store.save(any(),anyLong(),anyString(),anyInt(),anyInt(),anyInt())).thenAnswer(i->{snapshot.setRevision(snapshot.getRevision()+1);snapshot.setRosterJson(i.getArgument(2));return 1;});
    }
    MeetRoster roster(long unit,String number,boolean relay) {
        var ss=new ArrayList<MeetRoster.Student>();for(int i=0;i<(relay?4:1);i++)ss.add(new MeetRoster.Student(unit+"-"+i,"同名学生","男",number+i,unit));
        return new MeetRoster(config.config(),List.of(unit),config.projects(),ss,List.of(new MeetRoster.Entry(unit+"-0","M-100M")),relay?List.of(new MeetRoster.Relay("r"+unit,unit,"M-4X100",ss.stream().map(MeetRoster.Student::id).toList())):List.of());
    }
    MeetService.View save(User u,MeetRoster r){service.read(1L,u);return service.saveUnit(1L,u.getUnitId(),u,new MeetService.Save(db.get(u.getUnitId()).getRevision(),r,""));}
    void submit(User u){var s=db.get(u.getUnitId());service.action(1L,u.getUnitId(),u,new MeetService.Action(s.getRevision(),""),"submit");}
    void approve(long unit){service.review(1L,organizer,new MeetService.Batch(List.of(new MeetService.Review(unit,db.get(unit).getRevision())),"approved",""));}
    @Test void isolatedViewsAndDraftsAcrossColleges(){save(college,roster(10,"001",false));save(other,roster(20,"002",false));var v=service.read(1L,college);assertEquals(1,v.roster().students().size());assertEquals(10L,v.roster().students().get(0).unitId());assertEquals(1,v.units().size());assertEquals(1,v.submissions().size());assertThrows(IllegalArgumentException.class,()->service.readUnit(1L,college,20L));assertThrows(IllegalArgumentException.class,()->service.saveUnit(1L,20L,college,new MeetService.Save(0,roster(20,"3",false),"")));}
    @Test void spoofedIdsAndDuplicateStudentNumbersRejected(){save(college,roster(10,"001",false));service.read(1L,other);assertThrows(IllegalArgumentException.class,()->save(other,roster(20,"001",false)));var spoof=new MeetRoster(config.config(),List.of(20L),config.projects(),List.of(new MeetRoster.Student("10-0","甲","男","009",20L)),List.of(),List.of());assertThrows(IllegalArgumentException.class,()->save(other,spoof));}
    @Test void completeWorkflowAndApprovedOnlyExport(){save(college,roster(10,"001",true));save(other,roster(20,"002",false));assertThrows(IllegalArgumentException.class,()->service.exportView(1L,organizer,snapshot.getRevision()));submit(college);assertEquals("pending",db.get(10L).getStatus());approve(10);var preview=service.exportPreview(1L,organizer);assertEquals(4,preview.athletes());assertEquals(1,preview.included().size());assertEquals(1,preview.excluded().size());var exported=service.exportView(1L,organizer,preview.revision());assertEquals(4,exported.roster().students().size());assertEquals(1,exported.roster().relays().size());service.action(1L,10L,college,new MeetService.Action(db.get(10L).getRevision(),""),"withdraw");assertThrows(IllegalArgumentException.class,()->service.exportView(1L,organizer,preview.revision()));assertEquals(0,service.exportPreview(1L,organizer).athletes());submit(college);approve(10);assertEquals(4,service.exportPreview(1L,organizer).athletes());}
    @Test void reviewDownloadUsesApprovedSnapshotAndRejectsStalePreviewAndCollegeAccess() throws Exception {
        event.setName("运动会核对测试");
        save(college,roster(10,"001",true));save(other,roster(20,"002",false));submit(college);approve(10);
        var preview=service.exportPreview(1L,organizer);
        var auth=mock(com.example.signupbackend.utils.AuthUserResolver.class);
        when(auth.resolve("manager")).thenReturn(organizer);when(auth.resolve("college")).thenReturn(college);
        var controller=new MeetController(service,auth);
        var response=controller.exportReview(1L,"manager",preview.revision());
        assertEquals(200,response.getStatusCode().value());
        assertEquals("运动会核对测试-核对名单-v"+preview.revision()+".xlsx",
                response.getHeaders().getContentDisposition().getFilename());
        assertEquals("运动会核对测试-编排系统文件-v"+preview.revision()+".xlsx",
                controller.export(1L,"manager",preview.revision()).getHeaders().getContentDisposition().getFilename());
        try(var book=org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(response.getBody()))) {
            assertEquals(6,book.getSheetAt(0).getLastRowNum());
            assertEquals("学院10",book.getSheetAt(0).getRow(5).getCell(1).getStringCellValue());
            assertEquals(4,book.getSheetAt(0).getRow(6).getCell(2).getNumericCellValue());
            assertEquals(8,book.getSheetAt(1).getLastRowNum());
        }
        assertThrows(IllegalArgumentException.class,()->controller.exportReview(1L,"college",preview.revision()));
        service.action(1L,10L,college,new MeetService.Action(db.get(10L).getRevision(),""),"withdraw");
        assertEquals("审核名单已变化，请重新预览后导出",assertThrows(IllegalArgumentException.class,
                ()->controller.exportReview(1L,"manager",preview.revision())).getMessage());
    }
    @Test void partialRelayDraftAllowedButSubmitBlocked(){var full=roster(10,"001",true);var partial=new MeetRoster(full.config(),full.unitIds(),full.projects(),full.students(),full.entries(),List.of(new MeetRoster.Relay("r10",10L,"M-4X100",List.of("10-0"))));save(college,partial);assertThrows(IllegalArgumentException.class,()->submit(college));}
    @Test void pendingAndApprovedCannotBeSilentlyEdited(){save(college,roster(10,"001",false));submit(college);assertThrows(IllegalArgumentException.class,()->save(college,roster(10,"001",false)));approve(10);assertThrows(IllegalArgumentException.class,()->save(college,roster(10,"001",false)));}
    @Test void staleReviewerAndStaleWriterRejected(){var v=save(college,roster(10,"001",false));submit(college);assertThrows(IllegalArgumentException.class,()->service.review(1L,organizer,new MeetService.Batch(List.of(new MeetService.Review(10L,v.unitRevision())),"approved","")));assertThrows(IllegalArgumentException.class,()->service.action(1L,10L,college,new MeetService.Action(v.unitRevision(),""),"withdraw"));}
    @Test void deadlineAllowsReviewButOnlyAdminCanEditWithReason(){save(college,roster(10,"001",false));submit(college);event.setSignupEnd(LocalDateTime.now(MeetService.ZONE).minusSeconds(1));approve(10);assertThrows(IllegalArgumentException.class,()->service.action(1L,10L,college,new MeetService.Action(db.get(10L).getRevision(),""),"withdraw"));assertThrows(IllegalArgumentException.class,()->service.action(1L,10L,organizer,new MeetService.Action(db.get(10L).getRevision(),"原因"),"withdraw"));assertThrows(IllegalArgumentException.class,()->service.action(1L,10L,admin,new MeetService.Action(db.get(10L).getRevision(),""),"withdraw"));service.action(1L,10L,admin,new MeetService.Action(db.get(10L).getRevision(),"更正学号"),"withdraw");assertEquals("withdrawn",db.get(10L).getStatus());verify(store).auditSubmission(any(),eq("withdraw"),eq(admin.getId()));}
    @Test void rejectionRequiresReasonAndAllowsResubmission(){save(college,roster(10,"001",false));submit(college);assertThrows(IllegalArgumentException.class,()->service.review(1L,organizer,new MeetService.Batch(List.of(new MeetService.Review(10L,db.get(10L).getRevision())),"rejected","")));service.review(1L,organizer,new MeetService.Batch(List.of(new MeetService.Review(10L,db.get(10L).getRevision())),"rejected","请核对学号"));assertEquals("请核对学号",service.read(1L,college).reason());save(college,roster(10,"002",false));submit(college);approve(10);}
    @Test void batchIsValidatedBeforeAnyWrite(){save(college,roster(10,"001",false));save(other,roster(20,"002",false));submit(college);submit(other);clearInvocations(store);assertThrows(IllegalArgumentException.class,()->service.review(1L,organizer,new MeetService.Batch(List.of(new MeetService.Review(10L,db.get(10L).getRevision()),new MeetService.Review(20L,0)),"approved","")));verify(store,never()).updateSubmission(any());}
    @Test void onlyOwnersReviewAndOnlyListedUnitsEnter(){assertThrows(IllegalArgumentException.class,()->service.review(1L,college,new MeetService.Batch(List.of(),"approved","")));assertThrows(IllegalArgumentException.class,()->service.read(1L,user(9,"user",99L)));assertThrows(IllegalArgumentException.class,()->service.read(1L,user(9,"organizer",null)));var athlete=user(10,"user",10L);athlete.setUserType("athlete");assertThrows(IllegalArgumentException.class,()->service.read(1L,athlete));}
    @Test void configurationLockedWhileSubmittedAndDraftReferencesValidated(){save(college,roster(10,"001",false));submit(college);assertThrows(IllegalArgumentException.class,()->service.save(1L,organizer,new MeetService.Save(0,new MeetRoster(new MeetRoster.Config(31,2,3,1),config.unitIds(),config.projects(),List.of(),List.of(),List.of()),"")));service.action(1L,10L,college,new MeetService.Action(db.get(10L).getRevision(),""),"withdraw");var broken=new MeetRoster(config.config(),config.unitIds(),List.of(),List.of(),List.of(),List.of());assertThrows(IllegalArgumentException.class,()->service.save(1L,organizer,new MeetService.Save(0,broken,"")));}

    @Test void studentAndIndividualRegistrationCanBeDeletedInOneSave(){
        var before=roster(10,"001",false);save(college,before);
        var empty=new MeetRoster(before.config(),before.unitIds(),before.projects(),List.of(),List.of(),List.of());
        var result=save(college,empty);
        assertTrue(result.roster().students().isEmpty());assertTrue(result.roster().entries().isEmpty());
        assertEquals(empty,service.read(1L,college).roster());
    }
    @Test void deletingRelayMemberPreservesTeammatesAndRequiresReplacementBeforeSubmit(){
        var before=roster(10,"001",true);save(college,before);
        var remaining=before.students().subList(1,4);
        var partial=new MeetRoster(before.config(),before.unitIds(),before.projects(),remaining,List.of(),
                List.of(new MeetRoster.Relay("r10",10L,"M-4X100",remaining.stream().map(MeetRoster.Student::id).toList())));
        save(college,partial);
        assertEquals(partial,service.read(1L,college).roster());
        assertEquals("接力必须选择4名不同学生",assertThrows(IllegalArgumentException.class,()->submit(college)).getMessage());
        var replaced=new ArrayList<>(remaining);replaced.add(new MeetRoster.Student("replacement","替补","男","009",10L));
        save(college,new MeetRoster(before.config(),before.unitIds(),before.projects(),replaced,List.of(),
                List.of(new MeetRoster.Relay("r10",10L,"M-4X100",replaced.stream().map(MeetRoster.Student::id).toList()))));
        submit(college);assertEquals("pending",db.get(10L).getStatus());
    }
    @Test void deletingStudentWithoutClearingReferencesDoesNotWrite(){
        var before=roster(10,"001",true);save(college,before);clearInvocations(store);
        var remaining=before.students().subList(1,4);
        assertThrows(IllegalArgumentException.class,()->save(college,new MeetRoster(before.config(),before.unitIds(),before.projects(),remaining,before.entries(),List.of())));
        assertThrows(IllegalArgumentException.class,()->save(college,new MeetRoster(before.config(),before.unitIds(),before.projects(),remaining,List.of(),before.relays())));
        verify(store,never()).updateSubmission(any());assertEquals(before,service.read(1L,college).roster());
    }

    MeetRoster withUnits(Long... ids){return new MeetRoster(config.config(),List.of(ids),config.projects(),List.of(),List.of(),List.of());}
    void addThirdUnit(){var u=new Unit();u.setId(30L);u.setName("新增学院");when(units.findById(30L)).thenReturn(u);}
    @Test void addingCollegeDoesNotDisturbPendingSubmission(){
        save(college,roster(10,"001",false));submit(college);addThirdUnit();long version=db.get(10L).getRevision();clearInvocations(store);
        service.save(1L,organizer,new MeetService.Save(0,withUnits(10L,20L,30L),""));
        assertEquals("pending",db.get(10L).getStatus());assertEquals(version,db.get(10L).getRevision());verify(store,never()).updateSubmission(any());
        verify(store).submittedCount(1L,10L,1);
    }
    @Test void addingCollegePreservesApprovedExportAndCounts(){
        save(college,roster(10,"001",true));submit(college);approve(10);addThirdUnit();clearInvocations(store);
        service.save(1L,organizer,new MeetService.Save(0,withUnits(10L,20L,30L),""));
        verify(store).save(eq(1L),anyLong(),anyString(),eq(4),eq(1),eq(2));verify(store).projectUnit(1L,10L,4,2);
        assertEquals(4,service.exportPreview(1L,organizer).athletes());assertEquals("approved",db.get(10L).getStatus());
    }
    @Test void reorderingCollegesPersistsPageAndPreviewOrderWithoutChangingApprovals(){
        save(college,roster(10,"001",false));submit(college);approve(10);
        save(other,roster(20,"002",false));submit(other);approve(20);
        var oldPreview=service.exportPreview(1L,organizer);
        long unitRevision=db.get(10L).getRevision();
        var saved=service.save(1L,organizer,new MeetService.Save(0,withUnits(20L,10L),"调整学院顺序"));
        assertEquals(List.of(20L,10L),saved.roster().unitIds());
        assertEquals(List.of(20L,10L),service.read(1L,organizer).submissions().stream().map(MeetService.Summary::unitId).toList());
        assertEquals(List.of(20L,10L),service.exportPreview(1L,organizer).included().stream().map(MeetService.Summary::unitId).toList());
        assertEquals("approved",db.get(10L).getStatus());assertEquals(unitRevision,db.get(10L).getRevision());
        assertThrows(IllegalArgumentException.class,()->service.exportView(1L,organizer,oldPreview.revision()));
    }
    @Test void interchangeStudentAndRelaySheetsFollowConfiguredCollegeOrder() throws Exception {
        event.setName("学院顺序交接测试");
        save(college,roster(10,"001",true));submit(college);approve(10);
        save(other,roster(20,"002",true));submit(other);approve(20);
        service.save(1L,organizer,new MeetService.Save(0,withUnits(20L,10L),"调整顺序"));
        var preview=service.exportPreview(1L,organizer);
        var auth=mock(com.example.signupbackend.utils.AuthUserResolver.class);
        when(auth.resolve("manager")).thenReturn(organizer);
        byte[] bytes=new MeetController(service,auth).export(1L,"manager",preview.revision()).getBody();
        var doc=org.boyue.exchange.MeetExchange.read(new java.io.ByteArrayInputStream(bytes));
        assertEquals(List.of("20","10"),doc.students().stream().map(org.boyue.exchange.MeetExchange.Student::unitId).distinct().toList());
        assertEquals(List.of("20","10"),doc.relays().stream().map(org.boyue.exchange.MeetExchange.Relay::unitId).toList());
    }
    @Test void removingEmptyCollegeAllowedWhileAnotherIsApproved(){
        save(college,roster(10,"001",false));submit(college);approve(10);service.read(1L,other);
        service.save(1L,organizer,new MeetService.Save(0,withUnits(10L),""));
        assertEquals(1,service.exportPreview(1L,organizer).athletes());assertThrows(IllegalArgumentException.class,()->service.read(1L,other));
    }
    @Test void removingCollegeWithDraftStudentsIsRejected(){
        save(other,roster(20,"002",false));clearInvocations(store);
        assertThrows(IllegalArgumentException.class,()->service.save(1L,organizer,new MeetService.Save(0,withUnits(10L),"")));
        verify(store,never()).save(any(),anyLong(),anyString(),anyInt(),anyInt(),anyInt());
    }
    @Test void addingCollegeCannotBypassProjectLock(){
        save(college,roster(10,"001",false));submit(college);addThirdUnit();
        var changed=new MeetRoster(config.config(),List.of(10L,20L,30L),config.projects().subList(0,2),List.of(),List.of(),List.of());
        clearInvocations(store);assertThrows(IllegalArgumentException.class,()->service.save(1L,organizer,new MeetService.Save(0,changed,"")));
        verify(store,never()).save(any(),anyLong(),anyString(),anyInt(),anyInt(),anyInt());
    }
}
