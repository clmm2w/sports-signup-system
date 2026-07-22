package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.SignupCoachService;
import com.example.signupbackend.service.SignupParticipantService;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.utils.TeamMemberRules;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.Set;
import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class SignupServiceImpl implements SignupService {
    private static final String AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR = "allow_younger_with_anchor";
    private static final Pattern GROUP_YEAR_DATE_PATTERN = Pattern.compile("\\d{4}-\\d{1,2}-\\d{1,2}");

    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private SignupCoachMapper signupCoachMapper;

    @Autowired
    private SignupDetailMapper signupDetailMapper;
    
    @Autowired
    private UnitMapper unitMapper;
    
    @Autowired
    private EventMapper eventMapper;
    
    @Autowired
    private CoachMapper coachMapper;
    
    @Autowired
    private AthleteMapper athleteMapper;
    
    @Autowired
    private ContestMapper contestMapper;
    
    @Autowired
    private ContestGroupMapper contestGroupMapper;

    @Autowired
    private ContestGroupItemMapper contestGroupItemMapper;
    
    @Autowired
    private SignupCoachService signupCoachService;
    
    @Autowired
    private SignupParticipantService signupParticipantService;
    
    @Autowired
    private ProjectCatalogService projectCatalogService;

    @Autowired
    private SignupIntentionMapper signupIntentionMapper;

    @Value("${app.signup.require-approved-intention:true}")
    private boolean requireApprovedIntention;

    @Override
    public void createSignup(Signup signup) {
        signupMapper.insert(signup);
    }

    @Override
    @Transactional
    public Signup saveFullSignup(SignupSubmissionRequest request, User currentUser) {
        return saveFullSignupInternal(request, currentUser, false, false);
    }

    @Override
    @Transactional
    public Signup saveDraftSignup(SignupSubmissionRequest request, User currentUser) {
        return saveFullSignupInternal(request, currentUser, false, true);
    }

    @Override
    @Transactional
    public Signup appendOrCreateFullSignup(SignupSubmissionRequest request, User currentUser) {
        return saveFullSignupInternal(request, currentUser, true, false);
    }

    private Signup saveFullSignupInternal(SignupSubmissionRequest request, User currentUser, boolean appendOrCreate, boolean draftMode) {
        if (request == null || request.getEventId() == null) {
            throw new IllegalArgumentException("报名信息不完整");
        }
        if (!draftMode && (request.getItems() == null || request.getItems().isEmpty())) {
            throw new IllegalArgumentException("请至少添加一个报名项目");
        }

        Event event = eventMapper.findById(request.getEventId());
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        applySubmissionScope(request, currentUser, event);
        if (unitMapper.findById(request.getUnitId()) == null) {
            throw new IllegalArgumentException("报名单位不存在");
        }
        if (!draftMode) {
            validateUnitAdminIntentionEligibility(request, currentUser);
        }

        Signup existingSignup = signupMapper.findByEventIdAndUnitId(request.getEventId(), request.getUnitId());
        if (draftMode && existingSignup != null) {
            if ("approved".equals(existingSignup.getStatus())) {
                throw new IllegalArgumentException("该单位报名已通过审核，不能修改草稿");
            }
            if ("pending".equals(existingSignup.getStatus())) {
                throw new IllegalArgumentException("该单位已有待审核报名，请先确认重新编辑");
            }
        }
        boolean replacingExistingSubmission = existingSignup != null
                && !appendOrCreate
                && (draftMode ? isDraftEditableStatus(existingSignup.getStatus()) : isResubmittableStatus(existingSignup.getStatus()));
        if (existingSignup != null && !appendOrCreate && !replacingExistingSubmission) {
            if ("approved".equals(existingSignup.getStatus())) {
                throw new IllegalArgumentException("该单位报名已通过审核，不能重复提交");
            }
            throw new IllegalArgumentException("该单位已有待审核报名，请等待审核结果");
        }
        if (existingSignup != null && appendOrCreate && "rejected".equals(existingSignup.getStatus())) {
            throw new IllegalArgumentException("该单位已有被驳回的正式报名，请先处理原报名后再转换");
        }

        List<SignupSubmissionRequest.Item> requestItems = request.getItems() == null ? List.of() : request.getItems();
        List<SignupDetail> existingDetails = replacingExistingSubmission
                ? signupDetailMapper.findBySignupId(existingSignup.getId())
                : List.of();
        if (replacingExistingSubmission && !existingDetails.isEmpty()) {
            if (!Boolean.TRUE.equals(request.getExistingDetailsLoaded())) {
                throw new IllegalArgumentException("原报名项目尚未完整加载，为避免覆盖原数据，本次保存已取消，请刷新后重试");
            }
            if (draftMode && requestItems.stream().noneMatch(this::isCompleteSignupItem)) {
                throw new IllegalArgumentException("原报名包含项目，不能用空草稿覆盖，请刷新后重试");
            }
        }

        Signup signup = existingSignup;
        if (signup == null) {
            signup = new Signup();
            signup.setEventId(request.getEventId());
            signup.setUnitId(request.getUnitId());
            signup.setUserId(request.getUserId());
            signup.setStatus(draftMode ? "draft" : "pending");
            signupMapper.insert(signup);
        }

        Long signupId = signup.getId();
        List<SignupDetail> replacedDetails = List.of();

        Set<Long> existingCoachIds = new HashSet<>();
        if (appendOrCreate) {
            existingCoachIds = signupCoachMapper.findBySignupId(signupId).stream()
                    .map(SignupCoach::getCoachId)
                    .filter(id -> id != null)
                    .collect(Collectors.toSet());
        } else {
            if (replacingExistingSubmission) {
                replacedDetails = existingDetails;
            }
            signupCoachMapper.deleteBySignupId(signupId);
        }
        for (Long coachId : uniqueIds(request.getCoachIds())) {
            if (existingCoachIds.contains(coachId)) {
                continue;
            }
            Coach coach = coachMapper.findById(coachId);
            if (coach == null) {
                throw new IllegalArgumentException("教练/工作人员不存在：" + coachId);
            }
            if (!Objects.equals(coach.getUnitId(), request.getUnitId())) {
                throw new IllegalArgumentException("不能选择其他单位的教练/工作人员：" + coach.getName());
            }
            SignupCoach signupCoach = new SignupCoach();
            signupCoach.setSignupId(signupId);
            signupCoach.setCoachId(coachId);
            signupCoachMapper.insert(signupCoach);
        }

        Set<String> submittedProjectKeys = appendOrCreate
                ? collectExistingProjectKeys(signupId)
                : new HashSet<>();
        if (!appendOrCreate) {
            replacedDetails = existingDetails;
            signupDetailMapper.deleteBySignupId(signupId);
        }

        for (SignupSubmissionRequest.Item item : requestItems) {
            if (item == null) {
                continue;
            }
            if (draftMode && !isCompleteSignupItem(item)) {
                continue;
            }
            String signupType = normalizeSignupType(item.getSignupType());
            List<Long> athleteIds = uniqueIds(item.getAthleteIds());
            List<Athlete> itemAthletes = validateSignupItem(request.getEventId(), request.getUnitId(), signupType, athleteIds, item);
            ContestGroup contestGroup = contestGroupMapper.findById(item.getContestGroupId());
            String projectKey = buildParticipantProjectKey(signupType, athleteIds, contestGroup.getContestId());
            if (!submittedProjectKeys.add(projectKey)) {
                throw new IllegalArgumentException("同一参赛人/队伍不能重复报名同一个项目");
            }
            String participantName = normalizeParticipantName(item.getParticipantName(), signupType, itemAthletes);

            SignupParticipant participant = signupParticipantService.getOrCreateParticipant(
                    signupId,
                    request.getEventId(),
                    request.getUnitId(),
                    signupType,
                    participantName,
                    athleteIds
            );

            SignupDetail detail = new SignupDetail();
            detail.setSignupId(signupId);
            detail.setParticipantId(participant.getId());
            detail.setSignupType(participant.getParticipantType());
            detail.setAthleteId("individual".equals(participant.getParticipantType()) ? athleteIds.get(0) : null);
            detail.setContestGroupId(item.getContestGroupId());
            detail.setItem(item.getItem().trim());
            signupDetailMapper.insert(detail);
        }

        if (draftMode) {
            signupMapper.updateStatus(signupId, "draft");
        } else if (replacingExistingSubmission) {
            signupMapper.updateStatus(signupId, "pending");
        }
        if (!appendOrCreate && !replacedDetails.isEmpty()) {
            cleanupParticipantsIfUnused(replacedDetails);
        }

        return signupMapper.findById(signupId);
    }

    private boolean isResubmittableStatus(String status) {
        return "rejected".equals(status) || "withdrawn".equals(status) || "draft".equals(status);
    }

    private boolean isDraftEditableStatus(String status) {
        return "rejected".equals(status) || "withdrawn".equals(status) || "draft".equals(status);
    }

    private boolean isCompleteSignupItem(SignupSubmissionRequest.Item item) {
        return item != null
                && item.getContestGroupId() != null
                && item.getItem() != null
                && !item.getItem().trim().isEmpty()
                && item.getAthleteIds() != null
                && !uniqueIds(item.getAthleteIds()).isEmpty();
    }

    @Override
    @Transactional
    public Signup startEditSignup(Long id) {
        Signup signup = signupMapper.findById(id);
        if (signup == null) {
            throw new IllegalArgumentException("报名记录不存在");
        }
        String status = signup.getStatus();
        if ("approved".equals(status)) {
            throw new IllegalArgumentException("报名已通过审核，不能修改");
        }
        if (!"pending".equals(status) && !"rejected".equals(status) && !"withdrawn".equals(status) && !"draft".equals(status)) {
            throw new IllegalArgumentException("当前报名状态不能重新编辑");
        }
        signupMapper.updateStatus(id, "draft");
        return signupMapper.findById(id);
    }

    @Override
    public void updateSignup(Signup signup) {
        signupMapper.update(signup);
    }

    @Override
    public void updateStatus(Long id, String status) {
        signupMapper.updateStatus(id, status);
    }

    @Override
    public Signup getSignupById(Long id) {
        return signupMapper.findById(id);
    }

    @Override
    public List<Signup> getSignupsByEventId(Long eventId) {
        return signupMapper.findByEventId(eventId);
    }

    @Override
    public List<Signup> getSignupsByUnitId(Long unitId) {
        return signupMapper.findByUnitId(unitId);
    }

    @Override
    public List<Signup> getSignupsByUserId(Long userId) {
        return signupMapper.findByUserId(userId);
    }

    @Override
    public List<Signup> findAll() {
        return signupMapper.findAll();
    }

    @Override
    public List<Signup> findByConditions(Long eventId, Long unitId, String status) {
        return signupMapper.findByConditions(eventId, unitId, status);
    }

    @Override
    public List<Signup> findByEventOrganizerId(Long organizerId) {
        return signupMapper.findByEventOrganizerId(organizerId);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long eventId, Long unitId, String status, int page, int size) {
        int offset = (page - 1) * size;
        List<Signup> signups = signupMapper.findByConditionsWithPage(eventId, unitId, status, offset, size);
        int total = signupMapper.countByConditions(eventId, unitId, status);

        Map<String, Object> result = new HashMap<>();
        result.put("list", signups);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void withdrawSignup(Long id) {
        Signup signup = signupMapper.findById(id);
        if (signup == null) {
            throw new IllegalArgumentException("报名记录不存在");
        }
        if ("withdrawn".equals(signup.getStatus())) {
            return;
        }
        signupMapper.updateStatus(id, "withdrawn");
    }

    @Override
    @Transactional
    public void deleteSignup(Long id) {
        Signup signup = signupMapper.findById(id);
        List<SignupDetail> details = signup == null ? List.of() : signupDetailMapper.findBySignupId(id);

        signupCoachMapper.deleteBySignupId(id);
        signupDetailMapper.deleteBySignupId(id);
        signupMapper.delete(id);

        if (signup != null) {
            cleanupParticipantsIfUnused(details);
        }
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        Map<Long, Signup> signupMap = new HashMap<>();
        Map<Long, List<SignupDetail>> detailMap = new HashMap<>();
        for (Long id : ids) {
            Signup signup = signupMapper.findById(id);
            if (signup != null) {
                signupMap.put(id, signup);
                detailMap.put(id, signupDetailMapper.findBySignupId(id));
            }
            signupCoachMapper.deleteBySignupId(id);
            signupDetailMapper.deleteBySignupId(id);
        }
        signupMapper.deleteBatch(ids);

        for (Long id : ids) {
            Signup signup = signupMap.get(id);
            if (signup != null) {
                cleanupParticipantsIfUnused(detailMap.getOrDefault(id, List.of()));
            }
        }
    }

    @Override
    @Transactional
    public void deleteByUnitId(Long unitId) {
        List<Signup> signups = signupMapper.findByUnitId(unitId);
        Map<Long, List<SignupDetail>> detailMap = new HashMap<>();
        for (Signup signup : signups) {
            Long signupId = signup.getId();
            detailMap.put(signupId, signupDetailMapper.findBySignupId(signupId));
            signupCoachMapper.deleteBySignupId(signupId);
            signupDetailMapper.deleteBySignupId(signupId);
        }
        signupMapper.deleteByUnitId(unitId);

        for (Signup signup : signups) {
            cleanupParticipantsIfUnused(detailMap.getOrDefault(signup.getId(), List.of()));
        }
    }

    @Override
    public void approveBatch(List<Long> ids) {
        signupMapper.updateStatusBatch(ids, "approved");
    }

    @Override
    public void rejectBatch(List<Long> ids) {
        signupMapper.updateStatusBatch(ids, "rejected");
    }
    
    @Override
    public List<SignupFullInfoVO> getFullInfosByEventId(Long eventId) {
        List<SignupFullInfoVO> result = new ArrayList<>();
        List<Signup> signups = signupMapper.findByEventId(eventId);
        Event event = eventMapper.findById(eventId);

        for (Signup signup : signups) {
            result.add(buildFullInfo(signup, event));
        }

        return result;
    }

    @Override
    public SignupFullInfoVO getFullInfoBySignupId(Long signupId) {
        Signup signup = signupMapper.findById(signupId);
        if (signup == null) {
            return null;
        }
        return buildFullInfo(signup, eventMapper.findById(signup.getEventId()));
    }

    private SignupFullInfoVO buildFullInfo(Signup signup, Event event) {
        SignupFullInfoVO vo = new SignupFullInfoVO();
        vo.setId(signup.getId());
        vo.setEventId(signup.getEventId());
        vo.setUnitId(signup.getUnitId());
        vo.setStatus(signup.getStatus());

        if (event != null) {
            vo.setEventName(event.getName());
        }

        Unit unit = unitMapper.findById(signup.getUnitId());
        if (unit != null) {
            vo.setUnitName(unit.getName());
            vo.setUnitContact(unit.getContactPerson());
            vo.setUnitContactPhone(unit.getContactPhone());
            vo.setUnitArea(unit.getArea());
        }

        List<SignupCoach> signupCoaches = signupCoachService.findBySignupId(signup.getId());
        List<SignupFullInfoVO.CoachInfoVO> headCoaches = new ArrayList<>();
        List<SignupFullInfoVO.CoachInfoVO> assistantCoaches = new ArrayList<>();
        List<SignupFullInfoVO.CoachInfoVO> leaders = new ArrayList<>();
        List<SignupFullInfoVO.CoachInfoVO> staff = new ArrayList<>();

        for (SignupCoach sc : signupCoaches) {
            Coach coach = coachMapper.findById(sc.getCoachId());
            if (coach == null) {
                continue;
            }
            SignupFullInfoVO.CoachInfoVO coachVO = new SignupFullInfoVO.CoachInfoVO();
            coachVO.setId(coach.getId());
            coachVO.setName(coach.getName());
            coachVO.setPhone(coach.getPhone());
            coachVO.setIdCard(coach.getIdNumber());
            coachVO.setRole(coach.getRole());
            coachVO.setPhotoUrl(coach.getPhotoUrl());

            switch (coach.getRole()) {
                case "教练" -> headCoaches.add(coachVO);
                case "领队" -> leaders.add(coachVO);
                case "工作人员" -> staff.add(coachVO);
                default -> assistantCoaches.add(coachVO);
            }
        }

        vo.setHeadCoaches(headCoaches);
        vo.setAssistantCoaches(assistantCoaches);
        vo.setLeaders(leaders);
        vo.setStaff(staff);

        List<SignupDetail> signupDetails = signupDetailMapper.findBySignupId(signup.getId());
        List<SignupFullInfoVO.AthleteInfoVO> athletes = new ArrayList<>();

        for (SignupDetail detail : signupDetails) {
            SignupFullInfoVO.AthleteInfoVO athleteVO = new SignupFullInfoVO.AthleteInfoVO();
            athleteVO.setId(detail.getAthleteId());
            athleteVO.setParticipantId(detail.getParticipantId());
            athleteVO.setSignupType(normalizeSignupType(detail.getSignupType()));
            athleteVO.setParticipantName(detail.getParticipantName());

            String participantNumber = firstNonBlank(detail.getParticipantNumber(), detail.getAthleteNumber());
            athleteVO.setParticipantNumber(participantNumber);
            athleteVO.setAthleteNumber(participantNumber);

            List<ParticipantMemberInfo> members = signupParticipantService.findMemberInfos(detail.getParticipantId());
            athleteVO.setMembers(members);

            Athlete athlete = detail.getAthleteId() == null ? null : athleteMapper.findById(detail.getAthleteId());
            if (athlete != null) {
                athleteVO.setName(athlete.getName());
                athleteVO.setGender(athlete.getGender());
                athleteVO.setBirthdate(athlete.getBirthdate());
                athleteVO.setIdCard(athlete.getIdCard());
                athleteVO.setPhone(athlete.getPhone());
                athleteVO.setPhotoUrl(athlete.getPhotoUrl());
            } else {
                athleteVO.setName(detail.getParticipantName());
                athleteVO.setGender(getSignupTypeLabel(detail.getSignupType()));
                athleteVO.setPhotoUrl(detail.getPhotoUrl());
            }

            ContestGroup group = contestGroupMapper.findById(detail.getContestGroupId());
            if (group != null) {
                athleteVO.setGroupName(group.getName());
                Contest contest = contestMapper.findById(group.getContestId());
                if (contest != null) {
                    athleteVO.setProjectCode(contest.getProjectCode());
                    athleteVO.setContestName(contest.getName());
                }
            }

            athleteVO.setLevel(detail.getItem());
            athletes.add(athleteVO);
        }

        vo.setAthletes(athletes);
        return vo;
    }

    @Override
    public List<SignupBriefInfoVO> getBriefInfosByEventId(Long eventId) {
        List<SignupBriefInfoVO> result = new ArrayList<>();
        List<SignupFullInfoVO> fullInfos = getFullInfosByEventId(eventId);

        for (SignupFullInfoVO signup : fullInfos) {
            if (!"approved".equals(signup.getStatus())) {
                continue;
            }
            List<SignupFullInfoVO.AthleteInfoVO> athletes = signup.getAthletes();
            if (athletes == null) {
                continue;
            }

            for (SignupFullInfoVO.AthleteInfoVO athlete : athletes) {
                SignupBriefInfoVO vo = new SignupBriefInfoVO();
                vo.setUnitName(signup.getUnitName());
                vo.setSignupType(getSignupTypeLabel(athlete.getSignupType()));
                vo.setGender(firstNonBlank(joinMemberGenders(athlete.getMembers()), athlete.getGender()));
                vo.setParticipantName(firstNonBlank(athlete.getParticipantName(), athlete.getName()));
                vo.setMemberNames(joinMemberNames(athlete.getMembers()));
                vo.setMemberGenders(joinMemberGenders(athlete.getMembers()));
                vo.setProjectCode(athlete.getProjectCode());
                vo.setParticipantNumber(firstNonBlank(athlete.getParticipantNumber(), athlete.getAthleteNumber()));
                vo.setGroupName(athlete.getGroupName());
                vo.setLevel(athlete.getLevel());
                result.add(vo);
            }
        }

        return result;
    }

    private List<Long> uniqueIds(List<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        return ids.stream()
                .filter(id -> id != null)
                .distinct()
                .collect(Collectors.toList());
    }

    private void validateUnitAdminIntentionEligibility(SignupSubmissionRequest request, User currentUser) {
        if (!isUnitAdmin(currentUser)) {
            return;
        }
        if (!requireApprovedIntention) {
            return;
        }
        Set<Long> athleteIds = new HashSet<>();
        for (SignupSubmissionRequest.Item item : request.getItems()) {
            if (item == null) {
                continue;
            }
            athleteIds.addAll(uniqueIds(item.getAthleteIds()));
        }
        if (athleteIds.isEmpty()) {
            throw new IllegalArgumentException("请选择参赛运动员");
        }
        int approvedCount = signupIntentionMapper.countApprovedByEventUnitAthletes(
                request.getEventId(),
                request.getUnitId(),
                new ArrayList<>(athleteIds)
        );
        if (approvedCount != athleteIds.size()) {
            throw new IllegalArgumentException("存在未通过报名意向的运动员，不能正式报名");
        }
    }

    private String joinMemberNames(List<ParticipantMemberInfo> members) {
        if (members == null || members.isEmpty()) {
            return "";
        }
        return members.stream()
                .map(ParticipantMemberInfo::getName)
                .filter(name -> name != null && !name.isBlank())
                .collect(Collectors.joining("、"));
    }

    private String joinMemberGenders(List<ParticipantMemberInfo> members) {
        if (members == null || members.isEmpty()) {
            return "";
        }
        return members.stream()
                .map(ParticipantMemberInfo::getGender)
                .filter(gender -> gender != null && !gender.isBlank())
                .distinct()
                .collect(Collectors.joining("、"));
    }

    private void applySubmissionScope(SignupSubmissionRequest request, User currentUser, Event event) {
        if (currentUser == null || currentUser.getId() == null) {
            throw new IllegalArgumentException("请先登录");
        }

        String role = currentUser.getRole();
        if ("user".equals(role)) {
            if (!isUnitAdmin(currentUser)) {
                throw new IllegalArgumentException("运动员不能直接正式报名，请提交报名意向");
            }
            if (currentUser.getUnitId() == null) {
                throw new IllegalArgumentException("当前账号未绑定单位，无法报名");
            }
            validateUserEventOpen(event);
            request.setUnitId(currentUser.getUnitId());
            request.setUserId(currentUser.getId());
            return;
        }

        if ("organizer".equals(role)) {
            if (!Objects.equals(event.getOrganizerId(), currentUser.getId()) && !Objects.equals(event.getCreatorId(), currentUser.getId())) {
                throw new IllegalArgumentException("不能维护非本人负责赛事的报名");
            }
            request.setUserId(currentUser.getId());
            if (request.getUnitId() == null) {
                throw new IllegalArgumentException("请选择报名单位");
            }
            return;
        }

        if ("admin".equals(role)) {
            request.setUserId(currentUser.getId());
            if (request.getUnitId() == null) {
                throw new IllegalArgumentException("请选择报名单位");
            }
            return;
        }

        throw new IllegalArgumentException("当前账号无报名权限");
    }

    private boolean isUnitAdmin(User user) {
        return user != null
                && "user".equals(user.getRole())
                && user.getUnitId() != null
                && ("unit_admin".equals(user.getUserType()) || user.getUserType() == null);
    }

    private Set<String> collectExistingProjectKeys(Long signupId) {
        Set<String> keys = new HashSet<>();
        for (SignupDetail detail : signupDetailMapper.findBySignupId(signupId)) {
            ContestGroup contestGroup = contestGroupMapper.findById(detail.getContestGroupId());
            if (contestGroup == null) {
                continue;
            }
            List<Long> athleteIds = collectDetailAthleteIds(detail);
            if (athleteIds.isEmpty()) {
                continue;
            }
            keys.add(buildParticipantProjectKey(detail.getSignupType(), athleteIds, contestGroup.getContestId()));
        }
        return keys;
    }

    private List<Long> collectDetailAthleteIds(SignupDetail detail) {
        String signupType = normalizeSignupType(detail.getSignupType());
        if ("individual".equals(signupType) && detail.getAthleteId() != null) {
            return List.of(detail.getAthleteId());
        }
        return signupParticipantService.findMemberInfos(detail.getParticipantId()).stream()
                .map(ParticipantMemberInfo::getAthleteId)
                .filter(id -> id != null)
                .distinct()
                .collect(Collectors.toList());
    }

    private void validateUserEventOpen(Event event) {
        if (!"approved".equals(event.getAuditStatus())) {
            throw new IllegalArgumentException("赛事尚未审核通过，不能报名");
        }
        LocalDateTime now = LocalDateTime.now();
        if (event.getSignupStart() != null && now.isBefore(event.getSignupStart())) {
            throw new IllegalArgumentException("报名尚未开始");
        }
        if (event.getSignupEnd() != null && now.isAfter(event.getSignupEnd())) {
            throw new IllegalArgumentException("报名已结束");
        }
    }

    private List<Athlete> validateSignupItem(Long eventId, Long unitId, String signupType, List<Long> athleteIds, SignupSubmissionRequest.Item item) {
        if (item.getContestGroupId() == null || item.getItem() == null || item.getItem().trim().isEmpty()) {
            throw new IllegalArgumentException("请完整选择项目、组别和级别");
        }

        ContestGroup contestGroup = contestGroupMapper.findById(item.getContestGroupId());
        if (contestGroup == null || !Objects.equals(contestGroup.getEventId(), eventId)) {
            throw new IllegalArgumentException("项目组别不属于当前赛事");
        }
        Contest contest = contestMapper.findById(contestGroup.getContestId());
        if (contest != null && contest.getProjectCode() != null && !projectCatalogService.supportsSignupType(contest.getProjectCode(), signupType)) {
            throw new IllegalArgumentException("所选项目不支持当前报名类型");
        }

        if ("individual".equals(signupType) && athleteIds.size() != 1) {
            throw new IllegalArgumentException("个人报名必须选择 1 名运动员");
        }
        if ("team".equals(signupType) && athleteIds.size() < 2) {
            throw new IllegalArgumentException("团队报名至少需要 2 名运动员");
        }
        if ("mixed".equals(signupType) && athleteIds.size() != 2) {
            throw new IllegalArgumentException("混双报名必须选择 2 名运动员");
        }

        List<Athlete> athletes = new ArrayList<>();
        for (Long athleteId : athleteIds) {
            Athlete athlete = athleteMapper.findById(athleteId);
            if (athlete == null) {
                throw new IllegalArgumentException("运动员不存在：" + athleteId);
            }
            if (!Objects.equals(athlete.getUnitId(), unitId)) {
                throw new IllegalArgumentException("不能选择其他单位的运动员：" + athlete.getName());
            }
            athletes.add(athlete);
        }

        if ("mixed".equals(signupType)) {
            long maleCount = athletes.stream().filter(a -> "男".equals(a.getGender())).count();
            long femaleCount = athletes.stream().filter(a -> "女".equals(a.getGender())).count();
            if (maleCount != 1 || femaleCount != 1) {
                throw new IllegalArgumentException("混双报名必须包含 1 名男运动员和 1 名女运动员");
            }
        }

        validateContestGroupAgePolicy(contest, contestGroup, athletes);
        validateConfiguredItem(signupType, athletes, contestGroup, item.getItem().trim());

        return athletes;
    }

    private void validateContestGroupAgePolicy(Contest contest, ContestGroup contestGroup, List<Athlete> athletes) {
        GroupYearRange range = parseGroupYearRange(contestGroup.getYears());
        if (range == null || athletes == null || athletes.isEmpty()) {
            return;
        }
        for (Athlete athlete : athletes) {
            if (athlete.getBirthdate() == null) {
                throw new IllegalArgumentException("运动员出生日期不完整，无法校验年龄组：" + athlete.getName());
            }
        }

        if (AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR.equals(normalizeAgePolicy(contest))) {
            boolean hasAnchor = false;
            for (Athlete athlete : athletes) {
                LocalDate birthdate = athlete.getBirthdate();
                if (birthdate.isBefore(range.start())) {
                    throw new IllegalArgumentException("所选运动员年龄超过目标组别，不能下调到低年龄组：" + athlete.getName());
                }
                if (!birthdate.isBefore(range.start()) && !birthdate.isAfter(range.end())) {
                    hasAnchor = true;
                }
            }
            if (!hasAnchor) {
                throw new IllegalArgumentException("允许低龄上调的项目至少需要 1 名运动员符合所选年龄组");
            }
            return;
        }

        for (Athlete athlete : athletes) {
            LocalDate birthdate = athlete.getBirthdate();
            if (birthdate.isBefore(range.start()) || birthdate.isAfter(range.end())) {
                throw new IllegalArgumentException("所选运动员年龄不符合组别要求：" + athlete.getName());
            }
        }
    }

    private String normalizeAgePolicy(Contest contest) {
        if (contest == null || contest.getAgePolicy() == null || contest.getAgePolicy().isBlank()) {
            return "strict";
        }
        return contest.getAgePolicy().trim();
    }

    private GroupYearRange parseGroupYearRange(String years) {
        Matcher matcher = GROUP_YEAR_DATE_PATTERN.matcher(years == null ? "" : years);
        List<String> dates = new ArrayList<>();
        while (matcher.find()) {
            dates.add(matcher.group());
            if (dates.size() >= 2) {
                break;
            }
        }
        if (dates.size() < 2) {
            return null;
        }
        try {
            return new GroupYearRange(parseGroupDate(dates.get(0)), parseGroupDate(dates.get(1)));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private LocalDate parseGroupDate(String value) {
        String[] parts = value.split("-");
        if (parts.length != 3) {
            throw new IllegalArgumentException("年龄组日期格式不正确");
        }
        return LocalDate.of(
                Integer.parseInt(parts[0]),
                Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2])
        );
    }

    private record GroupYearRange(LocalDate start, LocalDate end) {
    }

    private String buildParticipantProjectKey(String signupType, List<Long> athleteIds, Long contestId) {
        List<Long> sortedAthleteIds = new ArrayList<>(athleteIds);
        Collections.sort(sortedAthleteIds);
        return normalizeSignupType(signupType) + "|" + contestId + "|" + sortedAthleteIds.stream()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }

    private void validateConfiguredItem(String signupType, List<Athlete> athletes, ContestGroup contestGroup, String itemName) {
        List<ContestGroupItem> configuredItems = contestGroupItemMapper.findByConditions(null, contestGroup.getId(), null);
        if (configuredItems != null && !configuredItems.isEmpty()) {
            Set<String> genderScopes = getAllowedGenderScopes(signupType, athletes, contestGroup);
            List<ContestGroupItem> matchedItems = configuredItems.stream().filter(item ->
                    signupType.equals(normalizeSignupType(item.getSignupType()))
                            && containsConfiguredItem(item.getItemName(), itemName)
                            && genderScopes.contains(normalizeGenderScope(item.getGenderScope()))
            ).collect(Collectors.toList());
            if (matchedItems.isEmpty()) {
                throw new IllegalArgumentException("所选级别不支持当前报名类型或成员性别");
            }
            if ("team".equals(signupType) && matchedItems.stream().noneMatch(item -> TeamMemberRules.isSatisfied(item, athletes))) {
                String ruleText = matchedItems.stream()
                        .map(TeamMemberRules::describe)
                        .filter(text -> text != null && !text.isBlank())
                        .findFirst()
                        .orElse("请检查团队人数和男女人数");
                throw new IllegalArgumentException("团队报名人数不符合该级别规则：" + ruleText);
            }
            return;
        }

        if (!"individual".equals(signupType)) {
            throw new IllegalArgumentException("团队/混双报名需要先导入对应的项目级别配置");
        }

        Athlete athlete = athletes.get(0);
        String legacyItems = "女".equals(athlete.getGender()) ? contestGroup.getFemaleItems() : contestGroup.getMaleItems();
        if (!containsLegacyItem(legacyItems, itemName)) {
            throw new IllegalArgumentException("所选级别不支持该运动员性别");
        }
    }

    private Set<String> getAllowedGenderScopes(String signupType, List<Athlete> athletes, ContestGroup contestGroup) {
        Set<String> scopes = new HashSet<>();
        if ("mixed".equals(signupType)) {
            scopes.add("all");
            scopes.add("mixed");
            return scopes;
        }

        boolean hasMale = athletes.stream().anyMatch(athlete -> "男".equals(athlete.getGender()));
        boolean hasFemale = athletes.stream().anyMatch(athlete -> "女".equals(athlete.getGender()));
        if ("team".equals(signupType) && isPoomsaeTeamGroup(contestGroup)) {
            if (hasMale && hasFemale) {
                scopes.add("all");
            } else if (hasMale) {
                scopes.add("male");
            } else if (hasFemale) {
                scopes.add("female");
            }
            return scopes;
        }

        scopes.add("all");
        if (hasMale && !hasFemale) {
            scopes.add("male");
        } else if (hasFemale && !hasMale) {
            scopes.add("female");
        }
        return scopes;
    }

    private boolean isPoomsaeTeamGroup(ContestGroup contestGroup) {
        if (contestGroup == null || contestGroup.getContestId() == null) {
            return false;
        }
        Contest contest = contestMapper.findById(contestGroup.getContestId());
        return contest != null && contest.getProjectCode() != null && contest.getProjectCode() == 11;
    }

    private String normalizeGenderScope(String genderScope) {
        if (genderScope == null || genderScope.isBlank()) {
            return "all";
        }
        return genderScope.trim();
    }

    private boolean containsLegacyItem(String items, String itemName) {
        return containsConfiguredItem(items, itemName);
    }

    private boolean containsConfiguredItem(String items, String itemName) {
        if (items == null || items.isBlank()) {
            return false;
        }
        for (String item : items.split("[,，、;；\\n\\r]+")) {
            if (itemName.equals(item.trim())) {
                return true;
            }
        }
        return false;
    }

    private String normalizeParticipantName(String name, String signupType, List<Athlete> athletes) {
        String trimmed = name == null ? "" : name.trim();
        if (!trimmed.isEmpty()) {
            return trimmed;
        }
        String memberNames = athletes.stream().map(Athlete::getName).collect(Collectors.joining("、"));
        if ("team".equals(signupType)) {
            return "团队-" + memberNames;
        }
        if ("mixed".equals(signupType)) {
            return "混双-" + memberNames;
        }
        return memberNames;
    }

    private String normalizeSignupType(String signupType) {
        if ("team".equals(signupType) || "mixed".equals(signupType)) {
            return signupType;
        }
        return "individual";
    }

    private String getSignupTypeLabel(String signupType) {
        if ("team".equals(signupType)) {
            return "团队";
        }
        if ("mixed".equals(signupType)) {
            return "混双";
        }
        return "个人";
    }

    private String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second;
    }

    private Set<Long> collectParticipantIds(List<SignupDetail> details) {
        if (details == null) {
            return Set.of();
        }
        return details.stream()
                .map(SignupDetail::getParticipantId)
                .filter(id -> id != null)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private void cleanupParticipantsIfUnused(List<SignupDetail> details) {
        for (Long participantId : collectParticipantIds(details)) {
            signupParticipantService.deleteIfUnused(participantId);
        }
    }
}
