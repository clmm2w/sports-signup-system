package com.example.signupbackend.sportsmeet;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.*;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static com.example.signupbackend.sportsmeet.MeetRoster.require;

@Service
public class MeetService {
    public static final String MODE="SPORTS_MEET";
    public static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
    private final EventMapper events; private final UnitMapper units; private final MeetStore store;
    @org.springframework.beans.factory.annotation.Value("${app.sports-meet.enabled:true}") private boolean enabled=true;
    private final ObjectMapper json=new ObjectMapper();
    public MeetService(EventMapper events,UnitMapper units,MeetStore store){this.events=events;this.units=units;this.store=store;}
    public record Summary(Long unitId,String unitName,String status,long revision,int students,int athletes,int entries,int relays,String reason) {}
    public record View(Event event,long revision,long configRevision,String sourceId,MeetRoster roster,List<Unit> units,
                       boolean locked,boolean started,boolean manager,Long selectedUnitId,String status,long unitRevision,
                       String reason,List<Summary> submissions,String timeZone,List<MeetRoster.Project> templateProjects) {}
    public record Save(long revision,MeetRoster roster,String reason) {}
    public record Action(long revision,String reason) {}
    public record Review(Long unitId,long revision) {}
    public record Batch(List<Review> submissions,String status,String reason) {}
    public record ExportPreview(long revision,List<Summary> included,List<Summary> excluded,int athletes,int entries,int relays) {}
    public record EligibilitySnapshot(MeetRoster roster, String status) {}

    @Transactional(readOnly = true)
    public EligibilitySnapshot readUnitEligibility(Long eventId, User user) {
        if (!enabled) throw new IllegalStateException("运动会报名暂不可用");
        if (!ResourceAccessPolicy.isUnitAdmin(user)) throw new SecurityException("请使用本学院管理员账号");
        Event current = events.findById(eventId);
        if (current == null || !MODE.equals(current.getRegistrationMode()) || !"approved".equals(current.getAuditStatus())) {
            throw new IllegalArgumentException("当前运动会暂不可查看");
        }
        MeetStore.Snapshot snapshot = store.find(eventId);
        if (snapshot == null) throw new IllegalStateException("尚无已保存的运动会报名配置");
        MeetRoster configuration = decode(snapshot.getRosterJson());
        Long unitId = user.getUnitId();
        if (configuration.unitIds() == null) throw new IllegalStateException("运动会参赛范围无法读取");
        if (!configuration.unitIds().contains(unitId)) throw new SecurityException("本学院未在本赛事的参赛范围内");
        MeetStore.Submission row = store.submission(eventId, unitId);
        if (row != null && (!eventId.equals(row.getEventId()) || !unitId.equals(row.getUnitId()))) {
            throw new IllegalStateException("本学院报名范围无法确认");
        }
        MeetRoster roster = row == null
                ? new MeetRoster(configuration.config(), List.of(unitId), configuration.projects(), List.of(), List.of(), List.of())
                : overlay(configuration, decode(row.getRosterJson()));
        if (!List.of(unitId).equals(roster.unitIds())) throw new IllegalStateException("本学院报名范围无法确认");
        roster.validateDraft();
        return new EligibilitySnapshot(roster, row == null ? "draft" : row.getStatus());
    }

    @Transactional public View read(Long id,User user){return readUnit(id,user,null);}
    @Transactional public View readUnit(Long id,User user,Long requested) {
        Event event=event(id); login(user);
        var snapshot=initialize(id); var config=decode(snapshot.getRosterJson());
        boolean manager=canManage(event,user);
        Long selected=scope(event,user,requested,config);
        if(selected!=null) ensureSubmission(id,selected,config);
        return view(event,user,selected);
    }
    /** Configuration only. The old full-roster PUT no longer edits participant data. */
    @Transactional public View save(Long id,User user,Save request) {
        Event event=event(id);authorize(event,user);
        if(locked(event))editable(event,user,request==null?null:request.reason());
        require(request!=null && request.roster()!=null,"配置内容不完整");
        var snapshot=initialize(id);require(snapshot.getConfigRevision()==request.revision(),"赛事配置已更新，请刷新后重试");
        MeetRoster config=request.roster();config.validate();
        require(config.students().isEmpty() && config.entries().isEmpty() && config.relays().isEmpty(),"请按学院保存报名，配置接口不接受学生名单");
        var submissions=store.submissions(id);
        var previous=decode(snapshot.getRosterJson());
        boolean rulesChanged=!Objects.equals(previous.config(),config.config()) || !Objects.equals(previous.projects(),config.projects());
        require(!rulesChanged || submissions.stream().noneMatch(s->Set.of("pending","approved").contains(s.getStatus())),"存在待审核或已通过报名，请先退回后再修改项目或限额；仍可添加学院");
        for(Long unit:config.unitIds())require(units.findById(unit)!=null,"学院不存在："+unit);
        for(var s:submissions) {
            var r=decode(s.getRosterJson());
            require(config.unitIds().contains(s.getUnitId()) || (!Set.of("pending","approved").contains(s.getStatus()) && r.students().isEmpty() && r.entries().isEmpty() && r.relays().isEmpty()),"学院已有学生、接力或已提交报名，不能移除");
            if(config.unitIds().contains(s.getUnitId()))overlay(config,r).validateDraft();
        }
        var approved=combine(config,submissions.stream().filter(s->"approved".equals(s.getStatus())).toList());
        Set<String> active=approved.activeStudents();
        int approvedUnits=(int)approved.students().stream().filter(s->active.contains(s.id())).map(MeetRoster.Student::unitId).distinct().count();
        require(store.save(id,snapshot.getRevision(),encode(config),active.size(),approvedUnits,approved.entries().size()+approved.relays().size())==1,"配置版本冲突");store.bumpConfig(id);
        for(Long prior:store.unitIds(id))if(!config.unitIds().contains(prior))store.removeUnit(id,prior);
        for(Long unit:config.unitIds()) {
            var submission=submissions.stream().filter(s->unit.equals(s.getUnitId())).findFirst().orElse(null);
            var r=submission==null?null:decode(submission.getRosterJson());
            boolean passed=submission!=null&&"approved".equals(submission.getStatus());
            store.projectUnit(id,unit,passed?r.activeStudents().size():0,passed?r.entries().size()+r.relays().size():0);
            store.submittedCount(id,unit,submission!=null&&Set.of("pending","approved").contains(submission.getStatus())?r.activeStudents().size():0);
        }
        store.audit(id,snapshot.getRevision()+1,user.getId(),reason(request.reason(),"修改赛事配置"),encode(config));
        return view(event,user,null);
    }
    @Transactional public View saveUnit(Long id,Long requested,User user,Save request) {
        Event event=event(id);login(user);var config=decode(initialize(id).getRosterJson());
        Long unit=scope(event,user,requested,config);require(unit!=null,"请选择学院");
        editable(event,user,request==null?null:request.reason());
        require(request!=null&&request.roster()!=null,"报名内容不完整");
        var s=ensureSubmission(id,unit,config);version(s,request.revision());
        require(!Set.of("pending","approved").contains(s.getStatus()),"请先撤回报名再修改");
        var incoming=request.roster();
        require(Objects.equals(config.config(),incoming.config())&&Objects.equals(config.projects(),incoming.projects()),"赛事配置已变化，请刷新并核对名单");
        require(incoming.unitIds()!=null&&incoming.unitIds().equals(List.of(unit)),"只能维护所选学院");
        incoming.validateDraft();
        // Students and their registrations may be removed together; draft validation rejects dangling references.
        // Compare all colleges under the event lock, including drafts, to reserve student identifiers.
        var all=store.submissions(id);List<MeetRoster.Student> students=new ArrayList<>(incoming.students());
        List<MeetRoster.Entry> entries=new ArrayList<>(incoming.entries());List<MeetRoster.Relay> relays=new ArrayList<>(incoming.relays());
        for(var other:all)if(!unit.equals(other.getUnitId())&&config.unitIds().contains(other.getUnitId())) {
            var r=decode(other.getRosterJson());students.addAll(r.students());entries.addAll(r.entries());relays.addAll(r.relays());
        }
        new MeetRoster(config.config(),config.unitIds(),config.projects(),students,entries,relays).validateDraft();
        s.setRosterJson(encode(incoming));s.setStatus("draft");s.setReason(reason(request.reason(),"保存草稿"));
        persist(s,"save",user);refresh(id,user,"保存学院草稿");return view(event,user,unit);
    }
    @Transactional public View action(Long id,Long requested,User user,Action request,String action) {
        Event event=event(id);login(user);var config=decode(initialize(id).getRosterJson());
        Long unit=scope(event,user,requested,config);require(unit!=null,"请选择学院");
        require(request!=null,"操作内容不完整");editable(event,user,request.reason());
        var s=ensureSubmission(id,unit,config);version(s,request.revision());
        if("submit".equals(action)) {
            require(Set.of("draft","rejected","withdrawn").contains(s.getStatus()),"当前状态不能提交");
            var r=overlay(config,decode(s.getRosterJson()));r.validate();require(!r.activeStudents().isEmpty(),"请至少完成一项有效报名");
            s.setStatus("pending");s.setSubmittedBy(user.getId());s.setSubmittedAt(LocalDateTime.now(ZONE));s.setAuditedBy(null);s.setAuditedAt(null);
        } else {
            require("withdraw".equals(action)&&Set.of("pending","approved").contains(s.getStatus()),"当前状态不能撤回");s.setStatus("withdrawn");
        }
        s.setReason(reason(request.reason(),"submit".equals(action)?"提交审核":"撤回报名"));
        persist(s,action,user);refresh(id,user,s.getReason());return view(event,user,unit);
    }
    @Transactional public View review(Long id,User user,Batch request) {
        Event event=event(id);authorize(event,user);var config=decode(initialize(id).getRosterJson());
        require(request!=null&&request.submissions()!=null&&!request.submissions().isEmpty()&&request.submissions().size()<=500,"请选择待审核学院");
        require(request.status()!=null&&Set.of("approved","rejected").contains(request.status()),"审核状态错误");
        String why=reason(request.reason(),"");require(!"rejected".equals(request.status())||!why.isBlank(),"驳回或撤销通过须填写原因");
        Set<Long> seen=new HashSet<>();List<MeetStore.Submission> targets=new ArrayList<>();
        for(var item:request.submissions()) {
            require(item!=null&&config.unitIds().contains(item.unitId())&&seen.add(item.unitId()),"学院不存在或重复");
            var s=store.submission(id,item.unitId());require(s!=null,"学院尚未提交");version(s,item.revision());
            require("pending".equals(s.getStatus()) || ("rejected".equals(request.status())&&"approved".equals(s.getStatus())),"报名状态已变化，请刷新后审核");
            if("approved".equals(request.status())){var r=overlay(config,decode(s.getRosterJson()));r.validate();require(!r.activeStudents().isEmpty(),"空名单不能通过审核");}
            targets.add(s);
        }
        for(var s:targets) {
            s.setStatus(request.status());s.setReason(why);s.setAuditedBy(user.getId());s.setAuditedAt(LocalDateTime.now(ZONE));persist(s,"review",user);
        }
        refresh(id,user,why.isBlank()?"报名审核通过":why);return view(event,user,null);
    }
    @Transactional public List<MeetStore.Audit> history(Long id,Long requested,User user) {
        Event event=event(id);var config=decode(initialize(id).getRosterJson());Long unit=scope(event,user,requested,config);
        require(unit!=null,"请选择学院");return store.history(id,unit);
    }
    @Transactional public ExportPreview exportPreview(Long id,User user) {
        Event event=event(id);authorize(event,user);initialize(id);var v=view(event,user,null);
        var included=v.submissions().stream().filter(s->s.status().equals("approved")).toList();
        return new ExportPreview(v.revision(),included,v.submissions().stream().filter(s->!s.status().equals("approved")).toList(),included.stream().mapToInt(Summary::athletes).sum(),included.stream().mapToInt(Summary::entries).sum(),included.stream().mapToInt(Summary::relays).sum());
    }
    @Transactional public View exportView(Long id,User user,long revision) {
        Event event=event(id);authorize(event,user);initialize(id);var v=view(event,user,null);
        require(v.revision()==revision,"审核名单已变化，请重新预览后导出");
        var approved=store.submissions(id).stream().filter(s->"approved".equals(s.getStatus())).toList();
        var roster=combine(v.roster(),approved);roster.validate();require(!roster.activeStudents().isEmpty(),"暂无审核通过的参赛名单");
        return new View(v.event(),v.revision(),v.configRevision(),v.sourceId(),roster,v.units(),v.locked(),v.started(),true,null,"",0,"",v.submissions(),ZONE.getId(),v.templateProjects());
    }
    @Transactional public List<Map<String,Object>> mySubmissions(User user) {
        require(enabled,"运动会报名暂未开放");login(user);require(isUnitAdmin(user),"请使用单位管理员账号");
        List<Map<String,Object>> result=new ArrayList<>();
        for(var row:store.unitEvents(user.getUnitId()))result.add(row);
        return result;
    }
    private Event event(Long id){require(enabled,"运动会报名暂未开放");Event e=events.findByIdForUpdate(id);require(e!=null&&MODE.equals(e.getRegistrationMode()),"请进入对应赛事的报名页面");return e;}
    private MeetStore.Snapshot initialize(Long id){var s=store.find(id);if(s==null){store.create(id,UUID.randomUUID().toString(),encode(MeetRoster.university()));s=store.find(id);}return s;}
    private MeetStore.Submission ensureSubmission(Long id,Long unit,MeetRoster config){var s=store.submission(id,unit);if(s==null){store.createSubmission(id,unit,encode(new MeetRoster(config.config(),List.of(unit),config.projects(),List.of(),List.of(),List.of())));s=store.submission(id,unit);}return s;}
    private Long scope(Event e,User user,Long requested,MeetRoster config) {
        login(user);if(canManage(e,user)){require(requested==null||config.unitIds().contains(requested),"学院未获准参加本赛事");return requested;}
        require(isUnitAdmin(user),"请使用单位管理员账号报名");
        require("approved".equals(e.getAuditStatus()),"赛事尚未审核通过");
        require(requested==null||Objects.equals(requested,user.getUnitId()),"不能访问其他学院报名");
        require(config.unitIds().contains(user.getUnitId()),"本单位未在本赛事参赛学院范围内，请联系主办方");return user.getUnitId();
    }
    private View view(Event event,User user,Long selected) {
        var snapshot=store.find(event.getId());var config=decode(snapshot.getRosterJson());boolean manager=canManage(event,user);
        var all=store.submissions(event.getId());var visibleUnits=units.findAll().stream().filter(u->manager||Objects.equals(u.getId(),selected)).toList();
        var summaries=new ArrayList<Summary>();
        for(Long unit:config.unitIds())if(manager||unit.equals(selected)) {
            var s=all.stream().filter(x->unit.equals(x.getUnitId())).findFirst().orElse(null);
            var r=s==null?new MeetRoster(config.config(),List.of(unit),config.projects(),List.of(),List.of(),List.of()):decode(s.getRosterJson());
            String name=visibleUnits.stream().filter(u->unit.equals(u.getId())).map(Unit::getName).findFirst().orElse("未知学院");
            summaries.add(new Summary(unit,name,s==null?"draft":s.getStatus(),s==null?0:s.getRevision(),r.students().size(),r.activeStudents().size(),r.entries().size(),r.relays().size(),s==null?"":s.getReason()));
        }
        var selectedRow=all.stream().filter(s->Objects.equals(selected,s.getUnitId())).findFirst().orElse(null);
        var roster=selectedRow==null?config:overlay(config,decode(selectedRow.getRosterJson()));
        return new View(event,snapshot.getRevision(),snapshot.getConfigRevision(),snapshot.getSourceId(),roster,visibleUnits,locked(event),started(event),manager,selected,selectedRow==null?"draft":selectedRow.getStatus(),selectedRow==null?0:selectedRow.getRevision(),selectedRow==null?"":selectedRow.getReason(),summaries,ZONE.getId(),MeetRoster.university().projects());
    }
    private void persist(MeetStore.Submission s,String action,User user){require(store.updateSubmission(s)==1,"学院名单版本冲突，请刷新");s.setRevision(s.getRevision()+1);store.auditSubmission(s,action,user.getId());}
    private void refresh(Long id,User user,String reason) {
        var snapshot=store.find(id);var config=decode(snapshot.getRosterJson());var all=store.submissions(id);var approved=all.stream().filter(s->"approved".equals(s.getStatus())).toList();var exported=combine(config,approved);
        int unitCount=0;
        for(Long unit:config.unitIds()) {
            var s=all.stream().filter(x->unit.equals(x.getUnitId())).findFirst().orElse(null);var r=s==null?null:decode(s.getRosterJson());
            boolean pass=s!=null&&"approved".equals(s.getStatus());int n=pass?r.activeStudents().size():0;if(n>0)unitCount++;
            store.projectUnit(id,unit,n,pass?r.entries().size()+r.relays().size():0);
            store.submittedCount(id,unit,s!=null&&Set.of("pending","approved").contains(s.getStatus())?r.activeStudents().size():0);
        }
        require(store.save(id,snapshot.getRevision(),snapshot.getRosterJson(),exported.activeStudents().size(),unitCount,exported.entries().size()+exported.relays().size())==1,"名单版本冲突");
        store.audit(id,snapshot.getRevision()+1,user.getId(),reason,encode(combine(config,all)));
    }
    private MeetRoster combine(MeetRoster c,List<MeetStore.Submission> list){List<MeetRoster.Student> ss=new ArrayList<>();List<MeetRoster.Entry> es=new ArrayList<>();List<MeetRoster.Relay> rs=new ArrayList<>();for(var s:list)if(c.unitIds().contains(s.getUnitId())){var r=decode(s.getRosterJson());ss.addAll(r.students());es.addAll(r.entries());rs.addAll(r.relays());}return new MeetRoster(c.config(),c.unitIds(),c.projects(),ss,es,rs);}
    private MeetRoster overlay(MeetRoster c,MeetRoster r){return new MeetRoster(c.config(),r.unitIds(),c.projects(),r.students(),r.entries(),r.relays());}
    private void version(MeetStore.Submission s,long v){require(s.getRevision()==v,"学院名单或审核状态已更新，请刷新后重试");}
    private void editable(Event e,User user,String reason){if("admin".equals(user.getRole())){require(!locked(e)||!reason(reason,"").isBlank(),"截止后修改须填写原因");}else{require(!locked(e),"报名已截止，只能查看；必要修改请联系管理员");require(started(e),"报名尚未开始");}}
    private static void login(User user){require(user!=null&&user.getId()!=null,"请先登录");require(user.getEnabled()==null||user.getEnabled()==1,"账号已禁用");}
    public static boolean isUnitAdmin(User u){return u!=null&&"user".equals(u.getRole())&&u.getUnitId()!=null&&(u.getUserType()==null||"unit_admin".equals(u.getUserType()));}
    private static boolean canManage(Event e,User u){return u!=null&&("admin".equals(u.getRole())||("organizer".equals(u.getRole())&&(Objects.equals(u.getId(),e.getOrganizerId())||Objects.equals(u.getId(),e.getCreatorId()))));}
    public static boolean locked(Event e){return e.getSignupEnd()!=null&&!LocalDateTime.now(ZONE).isBefore(e.getSignupEnd());}
    public static boolean started(Event e){return e.getSignupStart()==null||!LocalDateTime.now(ZONE).isBefore(e.getSignupStart());}
    public static void authorize(Event e,User u){login(u);require(e!=null&&MODE.equals(e.getRegistrationMode()),"请进入对应赛事的报名页面");require(canManage(e,u),"无本赛事管理权限");}
    public static void rejectLegacy(Event e){require(e==null||!MODE.equals(e.getRegistrationMode()),"运动会请使用专用报名工作区");}
    private String reason(String text,String fallback){String s=text==null||text.isBlank()?fallback:text.trim();require(s.length()<=500,"原因最多500字");return s;}
    private String encode(MeetRoster r){try{String s=json.writeValueAsString(r);require(s.length()<=4_000_000,"名单内容过大");return s;}catch(IllegalArgumentException e){throw e;}catch(Exception e){throw new IllegalStateException("名单无法保存",e);}}
    private MeetRoster decode(String text){try{return json.readValue(text,MeetRoster.class);}catch(Exception e){throw new IllegalStateException("名单无法读取",e);}}
}
