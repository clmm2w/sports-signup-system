package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupDraftMapper;
import com.example.signupbackend.mapper.SignupAmendmentMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.SignupParticipantMapper;
import com.example.signupbackend.mapper.SignupConcurrencyMapper;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.SignupConflictException;
import com.example.signupbackend.service.SignupDetailService;
import com.example.signupbackend.service.SignupBirthdateOverride;
import com.example.signupbackend.service.SignupCoachService;
import com.example.signupbackend.service.SignupParticipantService;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.service.EventAthleteUnitClaimService;
import com.example.signupbackend.service.SignupEntryLimitService;
import com.example.signupbackend.service.EventDelegationRuleService;
import com.example.signupbackend.service.SignupItemRules;
import com.example.signupbackend.utils.DelegationNames;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Set;
import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Service
public class SignupServiceImpl implements SignupService {
    @Autowired
    private SignupBirthdateOverride signupBirthdateOverride;

    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private SignupCoachMapper signupCoachMapper;

    @Autowired
    private SignupDetailMapper signupDetailMapper;

    @Autowired
    private SignupDraftMapper signupDraftMapper;

    @Autowired
    private SignupAmendmentMapper signupAmendmentMapper;

    @Autowired
    private SignupDetailService signupDetailService;

    @Autowired
    private EventUnitParticipationMapper participationMapper;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    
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
    private SignupParticipantService signupParticipantService;
    
    @Autowired
    private ProjectCatalogService projectCatalogService;

    @Autowired
    private SignupIntentionMapper signupIntentionMapper;

    @Autowired
    private EventAthleteUnitClaimService claimService;

    @Autowired
    private EventDelegationRuleService eventDelegationRuleService;

    @Autowired
    private SignupEntryLimitService signupEntryLimitService;

    @Autowired
    private SignupParticipantMapper signupParticipantMapper;

    @Autowired
    private SignupConcurrencyMapper signupConcurrencyMapper;

    @Value("${app.signup.intention-enabled:false}")
    private boolean signupIntentionEnabled;

    @Value("${app.signup.require-approved-intention:false}")
    private boolean requireApprovedIntention;

    @Value("${app.signup.draft-max-bytes:1048576}")
    private int draftMaxBytes;

    @Override
    public void createSignup(Signup signup) {
        signupMapper.insert(signup);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Signup saveFullSignup(SignupSubmissionRequest request, User currentUser) {
        Signup signup = saveFullSignupInternal(
                request,
                currentUser,
                Boolean.TRUE.equals(request == null ? null : request.getAppendExisting()),
                false
        );
        signupDraftMapper.deleteByEventIdAndUnitId(request.getEventId(), request.getUnitId());
        return signup;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SignupDraftSnapshot saveDraftSignup(SignupSubmissionRequest request, User currentUser) {
        validateDraftScope(request, currentUser, true);
        String expectedHash = request.getExpectedDraftHash();
        request.setExpectedDraftHash(null);
        String payloadJson = boundedDraftJson(request);
        String contentHash = sha256(payloadJson);
        validateDraftHash(request, expectedHash, contentHash);

        SignupDraft draft = new SignupDraft();
        draft.setEventId(request.getEventId());
        draft.setUnitId(request.getUnitId());
        draft.setUserId(request.getUserId());
        draft.setPayloadJson(payloadJson);
        draft.setContentHash(contentHash);
        boolean changed = signupDraftMapper.upsert(draft) > 0;
        return toDraftSnapshot(
                signupDraftMapper.findByEventIdAndUnitId(request.getEventId(), request.getUnitId()),
                changed
        );
    }

    private void validateDraftHash(SignupSubmissionRequest request, String expectedHash, String submittedHash) {
        if (expectedHash == null) return;
        SignupDraft existing = signupDraftMapper.findByEventIdAndUnitId(request.getEventId(), request.getUnitId());
        String currentHash = existing == null ? "" : existing.getContentHash();
        if (!Objects.equals(expectedHash, currentHash) && (submittedHash == null || !Objects.equals(submittedHash, currentHash))) {
            throw new SignupConflictException("服务器草稿已有新版本，请核对后再继续");
        }
    }

    @Override
    public SignupDraftSnapshot getDraftSignup(Long eventId, Long unitId, User currentUser) {
        SignupSubmissionRequest scope = new SignupSubmissionRequest();
        scope.setEventId(eventId);
        scope.setUnitId(unitId);
        validateDraftScope(scope, currentUser, false);
        return toDraftSnapshot(
                signupDraftMapper.findByEventIdAndUnitId(scope.getEventId(), scope.getUnitId()),
                false
        );
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteDraftSignup(Long eventId, Long unitId, User currentUser) {
        SignupSubmissionRequest scope = new SignupSubmissionRequest();
        scope.setEventId(eventId);
        scope.setUnitId(unitId);
        validateDraftScope(scope, currentUser, true);
        signupDraftMapper.deleteByEventIdAndUnitId(scope.getEventId(), scope.getUnitId());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Signup appendOrCreateFullSignup(SignupSubmissionRequest request, User currentUser) {
        Signup signup = saveFullSignupInternal(request, currentUser, true, false);
        signupDraftMapper.deleteByEventIdAndUnitId(request.getEventId(), request.getUnitId());
        return signup;
    }

    private void validateDraftScope(SignupSubmissionRequest request, User currentUser, boolean writing) {
        if (request == null || request.getEventId() == null) {
            throw new IllegalArgumentException("报名信息不完整");
        }
        Event event = writing ? eventMapper.findByIdForShare(request.getEventId()) : eventMapper.findById(request.getEventId());
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        applySubmissionScope(request, currentUser, event);
        if (unitMapper.findById(request.getUnitId()) == null) {
            throw new IllegalArgumentException("报名单位不存在");
        }
        if (writing) signupConcurrencyMapper.lockUnit(request.getEventId(), request.getUnitId());

        Signup existingSignup = signupMapper.findByEventIdAndUnitId(request.getEventId(), request.getUnitId());
        if (existingSignup == null) {
            return;
        }
        if ("approved".equals(existingSignup.getStatus())) {
            throw new IllegalArgumentException("该单位报名已通过审核，不能修改草稿");
        }
        if ("pending".equals(existingSignup.getStatus())) {
            throw new IllegalArgumentException("该单位已有待审核报名，请先确认重新编辑");
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SignupAmendment.View getAmendment(Long id, User currentUser) {
        Signup signup = findUnitSignup(id, currentUser);
        Event event = eventMapper.findById(signup.getEventId());
        validateAmendmentEvent(event);
        requireCurrentSignup(signup);
        return new SignupAmendment.View(
                signup,
                signupDetailService.findBySignupId(id),
                signupCoachMapper.findBySignupId(id),
                amendmentSnapshot(signupAmendmentMapper.findLatestDraft(id))
        );
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SignupAmendment.Draft saveAmendment(Long id, SignupAmendment.DraftWrite request, User currentUser) {
        if (request == null || request.baseRevision() == null || request.draftRevision() == null
                || request.baseRevision() < 1 || request.draftRevision() < 0) {
            throw new IllegalArgumentException("修改草稿的版本信息不完整");
        }
        Signup scope = findUnitSignup(id, currentUser);
        Event event = eventMapper.findByIdForShare(scope.getEventId());
        validateAmendmentEvent(event);
        signupConcurrencyMapper.lockUnit(scope.getEventId(), scope.getUnitId());
        Signup signup = signupMapper.findByIdForUpdate(id);
        SignupSubmissionRequest payload = prepareAmendmentPayload(request.payload(), scope, currentUser);
        validateAmendmentWrite(signup, event, request.baseRevision(), payload, currentUser);
        String payloadJson = boundedDraftJson(payload);
        SignupAmendment.StoredDraft existing = signupAmendmentMapper.findDraft(id, request.baseRevision());
        long draftRevision = existing == null ? 0 : existing.draftRevision();
        if (existing != null && Objects.equals(payloadJson, existing.payloadJson())) {
            return amendmentSnapshot(existing);
        }
        if (draftRevision != request.draftRevision()) {
            throw new SignupConflictException("修改草稿已有新版本，请核对后再继续");
        }
        if (existing == null) {
            signupAmendmentMapper.insertDraft(id, request.baseRevision(), payloadJson);
        } else {
            signupAmendmentMapper.updateDraft(id, request.baseRevision(), payloadJson);
        }
        return amendmentSnapshot(signupAmendmentMapper.findDraft(id, request.baseRevision()));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Signup resubmitAmendment(Long id, SignupAmendment.Submit request, User currentUser) {
        if (request == null || request.baseRevision() == null || request.baseRevision() < 1
                || request.draftRevision() == null || request.draftRevision() < 0
                || request.requestId() == null || !request.requestId().matches("[A-Za-z0-9_-]{12,128}")) {
            throw new IllegalArgumentException("重新提交的信息不完整");
        }
        Signup scope = findUnitSignup(id, currentUser);
        // The exclusive event lock serializes claim acquisition and release with new signups and reviews.
        Event event = eventMapper.findByIdForUpdate(scope.getEventId());
        validateAmendmentEvent(event);
        signupConcurrencyMapper.lockUnit(scope.getEventId(), scope.getUnitId());
        Signup signup = signupMapper.findByIdForUpdate(id);
        if (signup == null) throw new SignupConflictException("原报名已删除，请刷新报名记录");
        SignupSubmissionRequest payload = prepareAmendmentPayload(request.payload(), signup, currentUser);
        String payloadJson = boundedDraftJson(payload);
        String payloadHash = sha256(payloadJson);
        SignupAmendment.Receipt receipt = signupAmendmentMapper.findReceipt(id, request.requestId());
        if (receipt != null) {
            if (receipt.baseRevision() != request.baseRevision() || !Objects.equals(receipt.payloadHash(), payloadHash)) {
                throw new SignupConflictException("这次提交的内容已经变化，请重新确认提交");
            }
            return signup;
        }

        validateAmendmentWrite(signup, event, request.baseRevision(), payload, currentUser);
        SignupAmendment.StoredDraft draft = signupAmendmentMapper.findDraft(id, request.baseRevision());
        if ((draft == null ? 0 : draft.draftRevision()) != request.draftRevision()) {
            throw new SignupConflictException("修改草稿已有新版本，请核对后再提交");
        }
        List<Athlete> previousAthletes = athleteMapper.findBySignupId(id);
        Signup result = saveFullSignupInternal(readDraft(payloadJson), currentUser, false, false, id);
        claimService.releaseIfUnused(signup.getEventId(), signup.getUnitId(), previousAthletes);
        signupAmendmentMapper.insertReceipt(id, request.requestId(), request.baseRevision(), payloadHash);
        signupAmendmentMapper.deleteDraft(id, request.baseRevision());
        signupDraftMapper.deleteByEventIdAndUnitId(signup.getEventId(), signup.getUnitId());
        return result;
    }

    @Override
    public List<SignupAmendment.Summary> getDraftSummaries(Long eventId, User currentUser) {
        requireAmendmentUnit(currentUser);
        return signupAmendmentMapper.findSummaries(currentUser.getUnitId(), eventId);
    }

    private void requireAmendmentUnit(User user) {
        if (!ResourceAccessPolicy.isUnitAdmin(user)) throw new SecurityException("请使用单位管理员账号操作报名");
    }

    private Signup findUnitSignup(Long id, User user) {
        requireAmendmentUnit(user);
        Signup signup = signupMapper.findById(id);
        if (signup == null || !Objects.equals(signup.getUnitId(), user.getUnitId())) {
            throw new SecurityException("无权操作该报名");
        }
        return signup;
    }

    private void requireCurrentSignup(Signup signup) {
        Signup latest = signupMapper.findByEventIdAndUnitId(signup.getEventId(), signup.getUnitId());
        if (latest == null || !Objects.equals(signup.getId(), latest.getId())) {
            throw new SignupConflictException("该报名已有新记录，请查看当前报名");
        }
    }

    private void validateAmendmentEvent(Event event) {
        if (event == null) throw new IllegalArgumentException("赛事不存在");
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
    }

    private SignupSubmissionRequest prepareAmendmentPayload(SignupSubmissionRequest payload, Signup signup, User user) {
        if (payload == null || !Objects.equals(payload.getEventId(), signup.getEventId())
                || !Objects.equals(payload.getUnitId(), signup.getUnitId())) {
            throw new IllegalArgumentException("修改草稿的赛事或单位不匹配");
        }
        payload.setUserId(user.getId());
        payload.setAppendExisting(false);
        payload.setExpectedDraftHash(null);
        return payload;
    }

    private void validateAmendmentWrite(Signup signup, Event event, long baseRevision,
                                        SignupSubmissionRequest payload, User user) {
        if (signup == null || !Objects.equals(signup.getRevision(), baseRevision)
                || !("pending".equals(signup.getStatus()) || "approved".equals(signup.getStatus()))) {
            throw new SignupConflictException("原报名状态或名单已更新，请刷新后再修改");
        }
        requireCurrentSignup(signup);
        applySubmissionScope(payload, user, event);
        if (!"open".equals(event.getStatus())) throw new IllegalArgumentException("当前赛事暂不可报名");
        EventUnitParticipation participation = participationMapper.findByEventAndUnit(signup.getEventId(), signup.getUnitId());
        if (participation == null || !"confirmed".equals(participation.getStatus())) {
            throw new SignupConflictException("请到赛事详情确认参赛后再修改报名");
        }
    }

    private SignupAmendment.Draft amendmentSnapshot(SignupAmendment.StoredDraft draft) {
        if (draft == null) return null;
        return new SignupAmendment.Draft(readDraft(draft.payloadJson()), draft.baseRevision(), draft.draftRevision(), draft.updatedAt());
    }

    private String boundedDraftJson(SignupSubmissionRequest request) {
        String payloadJson = serializeDraft(request);
        if (payloadJson.getBytes(StandardCharsets.UTF_8).length > draftMaxBytes) {
            throw new IllegalArgumentException("报名草稿内容过大，请删除无效内容后重试");
        }
        return payloadJson;
    }

    private String serializeDraft(SignupSubmissionRequest request) {
        try {
            return objectMapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(request);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("报名草稿格式无效", e);
        }
    }

    private SignupDraftSnapshot toDraftSnapshot(SignupDraft draft, boolean changed) {
        if (draft == null) return null;
        return new SignupDraftSnapshot(readDraft(draft.getPayloadJson()), draft.getUpdatedAt(), changed, draft.getContentHash());
    }

    private SignupSubmissionRequest readDraft(String payloadJson) {
        try {
            return objectMapper.readValue(payloadJson, SignupSubmissionRequest.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("报名草稿无法读取", e);
        }
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))
            );
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", e);
        }
    }

    private Signup saveFullSignupInternal(SignupSubmissionRequest request, User currentUser, boolean appendOrCreate, boolean draftMode) {
        return saveFullSignupInternal(request, currentUser, appendOrCreate, draftMode, null);
    }

    private Signup saveFullSignupInternal(SignupSubmissionRequest request, User currentUser, boolean appendOrCreate,
                                          boolean draftMode, Long amendmentId) {
        if (request == null || request.getEventId() == null) {
            throw new IllegalArgumentException("报名信息不完整");
        }
        if (!draftMode && (request.getItems() == null || request.getItems().isEmpty())) {
            throw new IllegalArgumentException("请至少添加一个报名项目");
        }

        Event event = draftMode
                ? eventMapper.findById(request.getEventId())
                : eventMapper.findByIdForShare(request.getEventId());
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        applySubmissionScope(request, currentUser, event);
        if (unitMapper.findById(request.getUnitId()) == null) {
            throw new IllegalArgumentException("报名单位不存在");
        }
        // Serialize only the same event/unit, including first submissions with no signup row.
        // READ_COMMITTED ensures reads after waiting see the preceding submitter's commit.
        signupConcurrencyMapper.lockUnit(request.getEventId(), request.getUnitId());
        validateDraftHash(request, request.getExpectedDraftHash(), null);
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
                && ((amendmentId != null && Objects.equals(amendmentId, existingSignup.getId()))
                    || (draftMode ? isDraftEditableStatus(existingSignup.getStatus()) : isResubmittableStatus(existingSignup.getStatus())));
        if (existingSignup != null && !appendOrCreate && !replacingExistingSubmission) {
            if ("approved".equals(existingSignup.getStatus())) {
                throw new IllegalArgumentException("该单位报名已通过审核，不能重复提交");
            }
            throw new IllegalArgumentException("该单位已有待审核报名，请等待审核结果");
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
        validateDelegationAssignments(event, existingSignup, requestItems, appendOrCreate, draftMode);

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
        SubmissionLookups submissionLookups = loadSubmissionLookups(request);

        // Lock the entire request's identities in a stable order before writing details.
        // Per-item locking could deadlock when two units submit overlapping rosters
        // in opposite project order.
        if (!draftMode) {
            List<Athlete> requestedAthletes = new ArrayList<>();
            for (SignupSubmissionRequest.Item item : requestItems) {
                if (item != null) {
                    requestedAthletes.addAll(validateSignupItem(
                            request.getEventId(), request.getUnitId(), normalizeSignupType(item.getSignupType()),
                            uniqueIds(item.getAthleteIds()), item, submissionLookups));
                }
            }
            claimService.claim(request.getEventId(), request.getUnitId(), requestedAthletes);
        }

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
            Coach coach = submissionLookups.coachesById().get(coachId);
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
                ? collectExistingProjectKeys(signupId, submissionLookups.contestsById())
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
            List<Athlete> itemAthletes = validateSignupItem(
                    request.getEventId(),
                    request.getUnitId(),
                    signupType,
                    athleteIds,
                    item,
                    submissionLookups
            );
            ContestGroup contestGroup = submissionLookups.groupsById().get(item.getContestGroupId());
            String projectKey = buildParticipantProjectKey(signupType, athleteIds,
                    submissionLookups.contestsById().get(contestGroup.getContestId()), item.getItem());
            if (!submittedProjectKeys.add(projectKey)) {
                throw new IllegalArgumentException("同一参赛人/队伍不能重复报名同一项目或单项");
            }
            String participantName = normalizeParticipantName(item.getParticipantName(), signupType, itemAthletes);

            SignupParticipant participant = signupParticipantService.getOrCreateParticipant(
                    signupId,
                    request.getEventId(),
                    request.getUnitId(),
                    normalizeDelegationNo(item.getDelegationNo()),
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
        } else if (replacingExistingSubmission || (appendOrCreate && existingSignup != null)) {
            signupMapper.resetForSubmission(signupId, amendmentId != null);
        }
        if (!appendOrCreate && !replacedDetails.isEmpty()) {
            cleanupParticipantsIfUnused(replacedDetails);
        }
        if (!draftMode) {
            signupEntryLimitService.validate(signup.getEventId(), signup.getUnitId());
            if (signupIntentionEnabled) markApprovedIntentionsConverted(request, signupId);
        }

        return signupMapper.findById(signupId);
    }

    private void validateDelegationAssignments(Event event,
                                               Signup existingSignup,
                                               List<SignupSubmissionRequest.Item> requestItems,
                                               boolean appendOrCreate, boolean draftMode) {
        Map<Long, Integer> athleteDelegations = new LinkedHashMap<>();
        Map<Integer, Set<Long>> athletesByDelegation = new LinkedHashMap<>();

        if (appendOrCreate && existingSignup != null) {
            List<SignupParticipant> existingParticipants =
                    signupParticipantMapper.findUsedBySignupId(existingSignup.getId());
            List<Long> participantIds = existingParticipants.stream()
                    .map(SignupParticipant::getId)
                    .filter(Objects::nonNull)
                    .toList();
            Map<Long, List<ParticipantMemberInfo>> existingMembers =
                    indexParticipantMembers(participantIds);
            for (SignupParticipant participant : existingParticipants) {
                int delegationNo = normalizeDelegationNo(participant.getDelegationNo());
                for (ParticipantMemberInfo member :
                        existingMembers.getOrDefault(participant.getId(), List.of())) {
                    registerDelegationAthlete(
                            member.getAthleteId(),
                            delegationNo,
                            athleteDelegations,
                            athletesByDelegation
                    );
                }
            }
        }

        for (SignupSubmissionRequest.Item item : requestItems) {
            if (!isCompleteSignupItem(item)) {
                continue;
            }
            int delegationNo = normalizeDelegationNo(item.getDelegationNo());
            item.setDelegationNo(delegationNo);
            for (Long athleteId : uniqueIds(item.getAthleteIds())) {
                registerDelegationAthlete(
                        athleteId,
                        delegationNo,
                        athleteDelegations,
                        athletesByDelegation
                );
            }
        }

        if (athletesByDelegation.isEmpty()) {
            return;
        }

        List<EventDelegationRule> rules = eventDelegationRuleService.findByEventId(event.getId()).getRules();
        int lastDelegationNo = athletesByDelegation.keySet().stream().mapToInt(Integer::intValue).max().orElse(1);
        for (int delegationNo = 1; delegationNo <= lastDelegationNo; delegationNo++) {
            if (!athletesByDelegation.containsKey(delegationNo)) {
                throw new IllegalArgumentException("队伍必须从一队开始连续使用，不能跳过"
                        + DelegationNames.shortName(delegationNo));
            }
        }

        for (Map.Entry<Integer, Set<Long>> entry : athletesByDelegation.entrySet()) {
            int delegationNo = entry.getKey();
            if (!eventDelegationRuleService.isDelegationAllowed(rules, delegationNo)) {
                throw new IllegalArgumentException("该赛事未启用多队报名，不能使用"
                        + DelegationNames.shortName(delegationNo));
            }
            Integer maxAthletes = eventDelegationRuleService.resolveMaxAthletes(rules, delegationNo);
            int athleteCount = entry.getValue().size();
            if (maxAthletes != null && athleteCount > maxAthletes) {
                throw new IllegalArgumentException(DelegationNames.shortName(delegationNo)
                        + "最多可报" + maxAthletes + "名运动员，当前共" + athleteCount + "名");
            }
        }
        if (!draftMode) {
            Map<Integer, Integer> counts = new HashMap<>();
            athletesByDelegation.forEach((no, athletes) -> counts.put(no, athletes.size()));
            event.entryPolicy().validateRoster(rules.stream().map(EventDelegationRule::getMaxAthletes).toList(), counts);
        }
    }

    private void registerDelegationAthlete(Long athleteId,
                                           int delegationNo,
                                           Map<Long, Integer> athleteDelegations,
                                           Map<Integer, Set<Long>> athletesByDelegation) {
        if (athleteId == null) {
            return;
        }
        Integer existingDelegationNo = athleteDelegations.putIfAbsent(athleteId, delegationNo);
        if (existingDelegationNo != null && existingDelegationNo != delegationNo) {
            Athlete athlete = athleteMapper.findById(athleteId);
            String athleteName = athlete == null || athlete.getName() == null
                    ? "运动员" + athleteId
                    : athlete.getName();
            throw new IllegalArgumentException(athleteName + "不能同时属于"
                    + DelegationNames.shortName(existingDelegationNo) + "和"
                    + DelegationNames.shortName(delegationNo));
        }
        athletesByDelegation.computeIfAbsent(delegationNo, ignored -> new HashSet<>()).add(athleteId);
    }

    private int normalizeDelegationNo(Integer delegationNo) {
        int normalized = delegationNo == null ? 1 : delegationNo;
        if (normalized < 1) {
            throw new IllegalArgumentException("队伍编号必须大于0");
        }
        return normalized;
    }

    private void markApprovedIntentionsConverted(SignupSubmissionRequest request, Long signupId) {
        Set<Long> selectedAthleteIds = request.getItems().stream()
                .filter(Objects::nonNull)
                .flatMap(item -> uniqueIds(item.getAthleteIds()).stream())
                .collect(Collectors.toSet());
        if (selectedAthleteIds.isEmpty()) {
            return;
        }
        signupIntentionMapper.findApprovedByEventAndUnit(request.getEventId(), request.getUnitId()).stream()
                .filter(intention -> selectedAthleteIds.contains(intention.getAthleteId()))
                .forEach(intention -> signupIntentionMapper.updateConverted(intention.getId(), signupId));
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
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Signup startEditSignup(Long id) {
        Signup signup = lockSignupForMutation(id);
        if (signup == null) {
            throw new IllegalArgumentException("报名记录不存在");
        }
        String status = signup.getStatus();
        if (!"approved".equals(status) && !"pending".equals(status) && !"rejected".equals(status)
                && !"withdrawn".equals(status) && !"draft".equals(status)) {
            throw new IllegalArgumentException("当前报名状态不能重新编辑");
        }
        List<Athlete> athletes = athleteMapper.findBySignupId(id);
        signupMapper.updateStatus(id, "draft");
        claimService.releaseIfUnused(signup.getEventId(), signup.getUnitId(), athletes);
        return signupMapper.findById(id);
    }

    @Override
    public void updateSignup(Signup signup) {
        signupMapper.update(signup);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateStatus(Long id, String status) {
        updateStatus(id, status, null);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateStatus(Long id, String status, Long expectedRevision) {
        applyStatus(id, status, null, null, false, expectedRevision);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void auditStatus(Long id, String status, String rejectReason, Long auditedBy) {
        auditStatus(id, status, rejectReason, auditedBy, null);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void auditStatus(Long id, String status, String rejectReason, Long auditedBy, Long expectedRevision) {
        if (!"approved".equals(status) && !"rejected".equals(status)) {
            throw new IllegalArgumentException("审核状态不正确");
        }
        applyStatus(id, status, normalizeReason(rejectReason), auditedBy, true, expectedRevision);
    }

    private void applyStatus(Long id,
                             String status,
                             String rejectReason,
                             Long auditedBy,
                             boolean auditOperation,
                             Long expectedRevision) {
        Signup signup = lockSignupForMutation(id);
        if (signup == null) {
            throw new IllegalArgumentException("报名记录不存在");
        }
        validateAuditVersion(signup, expectedRevision);
        List<Athlete> athletes = athleteMapper.findBySignupId(id);
        if (isEffectiveStatus(status)) {
            claimService.claim(signup.getEventId(), signup.getUnitId(), athletes);
        }
        if (auditOperation) {
            signupMapper.updateAuditStatus(id, status, rejectReason, auditedBy);
        } else {
            signupMapper.updateStatus(id, status);
        }
        if (isEffectiveStatus(status)) {
            eventDelegationRuleService.validateEffectiveSignups(signup.getEventId());
            signupEntryLimitService.validate(signup.getEventId(), signup.getUnitId());
        }
        if (!isEffectiveStatus(status)) {
            claimService.releaseIfUnused(signup.getEventId(), signup.getUnitId(), athletes);
        }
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
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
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
    public Map<String, Object> findScopedPage(Long eventId, Long unitId, String status, int page, int size, Long organizerId) {
        if (page < 1 || size < 1 || size > 100 || (long) (page - 1) * size > Integer.MAX_VALUE)
            throw new IllegalArgumentException("分页参数不正确");
        int offset = (page - 1) * size;
        List<Signup> signups = signupMapper.findScopedPage(eventId, unitId, status, organizerId, offset, size);
        int total = signupMapper.countScoped(eventId, unitId, status, organizerId);
        Map<String, Object> result = new HashMap<>();
        result.put("list", signups);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (int) ((total + (long) size - 1) / size));
        return result;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void withdrawSignup(Long id) {
        Signup signup = lockSignupForMutation(id);
        if (signup == null) {
            throw new IllegalArgumentException("报名记录不存在");
        }
        if ("withdrawn".equals(signup.getStatus())) {
            return;
        }
        List<Athlete> athletes = athleteMapper.findBySignupId(id);
        signupMapper.updateStatus(id, "withdrawn");
        claimService.releaseIfUnused(signup.getEventId(), signup.getUnitId(), athletes);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteSignup(Long id) {
        Signup signup = lockSignupForMutation(id);
        List<SignupDetail> details = signup == null ? List.of() : signupDetailMapper.findBySignupId(id);
        List<Athlete> athletes = signup == null ? List.of() : athleteMapper.findBySignupId(id);

        signupCoachMapper.deleteBySignupId(id);
        signupDetailMapper.deleteBySignupId(id);
        signupMapper.delete(id);

        if (signup != null) {
            signupDraftMapper.deleteByEventIdAndUnitId(signup.getEventId(), signup.getUnitId());
            cleanupParticipantsIfUnused(details);
            claimService.releaseIfUnused(signup.getEventId(), signup.getUnitId(), athletes);
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteBatch(List<Long> ids) {
        List<Long> targetIds = uniqueIds(ids);
        if (targetIds.isEmpty()) {
            return;
        }
        List<Signup> signups = lockSignupsForMutation(signupMapper.findByIds(targetIds));
        Map<Long, List<SignupDetail>> detailsBySignupId = signupDetailMapper.findBySignupIds(targetIds).stream()
                .collect(Collectors.groupingBy(SignupDetail::getSignupId));
        Map<Long, List<Athlete>> athletesBySignupId = indexAthletesBySignupIds(targetIds);
        signups.forEach(signup -> signupDraftMapper.deleteByEventIdAndUnitId(
                signup.getEventId(),
                signup.getUnitId()
        ));

        signupCoachMapper.deleteBySignupIds(targetIds);
        signupDetailMapper.deleteBySignupIds(targetIds);
        signupMapper.deleteBatch(targetIds);

        for (Signup signup : signups) {
            cleanupParticipantsIfUnused(detailsBySignupId.getOrDefault(signup.getId(), List.of()));
            claimService.releaseIfUnused(
                    signup.getEventId(),
                    signup.getUnitId(),
                    athletesBySignupId.getOrDefault(signup.getId(), List.of())
            );
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteByUnitId(Long unitId) {
        List<Signup> signups = lockSignupsForMutation(signupMapper.findByUnitId(unitId));
        List<Long> signupIds = signups.stream().map(Signup::getId).filter(Objects::nonNull).toList();
        Map<Long, List<SignupDetail>> detailsBySignupId = signupIds.isEmpty()
                ? Map.of()
                : signupDetailMapper.findBySignupIds(signupIds).stream()
                        .collect(Collectors.groupingBy(SignupDetail::getSignupId));
        Map<Long, List<Athlete>> athletesBySignupId = indexAthletesBySignupIds(signupIds);
        if (!signupIds.isEmpty()) {
            signupCoachMapper.deleteBySignupIds(signupIds);
            signupDetailMapper.deleteBySignupIds(signupIds);
        }
        signupMapper.deleteByUnitId(unitId);
        signupDraftMapper.deleteByUnitId(unitId);

        for (Signup signup : signups) {
            cleanupParticipantsIfUnused(detailsBySignupId.getOrDefault(signup.getId(), List.of()));
            claimService.releaseIfUnused(
                    signup.getEventId(),
                    signup.getUnitId(),
                    athletesBySignupId.getOrDefault(signup.getId(), List.of())
            );
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void approveBatch(List<Long> ids, Long auditedBy) {
        approveBatch(ids, auditedBy, null);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void approveBatch(List<Long> ids, Long auditedBy, Map<Long, Long> expectedRevisions) {
        List<Long> targetIds = uniqueIds(ids);
        if (targetIds.isEmpty()) {
            return;
        }
        List<Signup> signups = lockSignupsForMutation(signupMapper.findByIds(targetIds));
        validateBatchAuditVersions(targetIds, signups, expectedRevisions);
        List<Long> eventIds = signups.stream()
                .map(Signup::getEventId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        Map<Long, List<Athlete>> athletesBySignupId = indexAthletesBySignupIds(targetIds);
        for (Signup signup : signups) {
            claimService.claim(
                    signup.getEventId(),
                    signup.getUnitId(),
                    athletesBySignupId.getOrDefault(signup.getId(), List.of())
            );
        }
        signupMapper.updateAuditStatusBatch(targetIds, "approved", null, auditedBy);
        eventIds.forEach(eventDelegationRuleService::validateEffectiveSignups);
        for (Signup signup : signups) {
            signupEntryLimitService.validate(signup.getEventId(), signup.getUnitId());
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void rejectBatch(List<Long> ids, String rejectReason, Long auditedBy) {
        rejectBatch(ids, rejectReason, auditedBy, null);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void rejectBatch(List<Long> ids, String rejectReason, Long auditedBy, Map<Long, Long> expectedRevisions) {
        List<Long> targetIds = uniqueIds(ids);
        if (targetIds.isEmpty()) {
            return;
        }
        List<Signup> signups = lockSignupsForMutation(signupMapper.findByIds(targetIds));
        validateBatchAuditVersions(targetIds, signups, expectedRevisions);
        Map<Long, List<Athlete>> athletesBySignupId = indexAthletesBySignupIds(targetIds);
        signupMapper.updateAuditStatusBatch(
                targetIds,
                "rejected",
                normalizeReason(rejectReason),
                auditedBy
        );
        signups.forEach(signup -> claimService.releaseIfUnused(
                signup.getEventId(),
                signup.getUnitId(),
                athletesBySignupId.getOrDefault(signup.getId(), List.of())
        ));
    }

    private void validateBatchAuditVersions(List<Long> targetIds, List<Signup> signups, Map<Long, Long> expectedRevisions) {
        if (expectedRevisions != null && (signups.size() != targetIds.size()
                || targetIds.stream().anyMatch(id -> expectedRevisions.get(id) == null))) {
            throw new SignupConflictException("报名记录或版本已变化，请刷新后重新选择");
        }
        for (Signup signup : signups) {
            validateAuditVersion(signup, expectedRevisions == null ? null : expectedRevisions.get(signup.getId()));
        }
    }

    private void validateAuditVersion(Signup signup, Long expectedRevision) {
        if (expectedRevision == null ? Boolean.TRUE.equals(signup.getRevisionRequired())
                : !Objects.equals(expectedRevision, signup.getRevision())) {
            throw new SignupConflictException("报名名单已更新，请刷新后重新审核");
        }
    }

    private Signup lockSignupForMutation(Long id) {
        Signup scope = signupMapper.findById(id);
        if (scope == null) {
            return null;
        }
        if (eventMapper.findByIdForUpdate(scope.getEventId()) == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        // Re-read after waiting: the submitting unit may have just changed its status/roster.
        return signupMapper.findByIdForUpdate(id);
    }

    private List<Signup> lockSignupsForMutation(List<Signup> signups) {
        if (signups.isEmpty()) {
            return List.of();
        }
        for (Long eventId : signups.stream().map(Signup::getEventId).distinct().sorted().toList()) {
            if (eventMapper.findByIdForUpdate(eventId) == null) {
                throw new IllegalArgumentException("赛事不存在");
            }
        }
        return signupMapper.findByIdsForUpdate(signups.stream().map(Signup::getId).toList());
    }

    private Map<Long, List<Athlete>> indexAthletesBySignupIds(List<Long> signupIds) {
        if (signupIds == null || signupIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Athlete>> athletesBySignupId = new HashMap<>();
        for (SignupAthleteRow row : athleteMapper.findBySignupIds(signupIds)) {
            athletesBySignupId.computeIfAbsent(row.getSignupId(), ignored -> new ArrayList<>()).add(row);
        }
        return athletesBySignupId;
    }

    private boolean isEffectiveStatus(String status) {
        return "pending".equals(status) || "approved".equals(status);
    }

    private String normalizeReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            return null;
        }
        return reason.trim();
    }
    
    @Override
    public List<SignupFullInfoVO> getFullInfosByEventId(Long eventId) {
        List<Signup> signups = signupMapper.findByEventId(eventId);
        return buildFullInfos(signups, eventMapper.findById(eventId));
    }

    @Override
    public SignupFullInfoVO getFullInfoBySignupId(Long signupId) {
        Signup signup = signupMapper.findById(signupId);
        if (signup == null) {
            return null;
        }
        return buildFullInfos(List.of(signup), eventMapper.findById(signup.getEventId())).get(0);
    }

    private List<SignupFullInfoVO> buildFullInfos(List<Signup> signups, Event event) {
        if (signups == null || signups.isEmpty()) {
            return List.of();
        }

        List<Long> signupIds = signups.stream().map(Signup::getId).filter(Objects::nonNull).toList();
        List<Long> unitIds = signups.stream().map(Signup::getUnitId).filter(Objects::nonNull).distinct().toList();
        Map<Long, Unit> unitsById = indexUnits(unitIds);
        boolean delegationEnabled = event != null && eventDelegationRuleService != null
                && eventDelegationRuleService.findByEventId(event.getId()).isEnabled();

        Map<Long, SignupFullInfoVO> infosBySignupId = new LinkedHashMap<>();
        for (Signup signup : signups) {
            SignupFullInfoVO info = new SignupFullInfoVO();
            info.setId(signup.getId());
            info.setEventId(signup.getEventId());
            info.setUnitId(signup.getUnitId());
            info.setStatus(signup.getStatus());
            info.setDelegationEnabled(delegationEnabled);
            if (event != null) {
                info.setEventName(event.getName());
            }

            Unit unit = unitsById.get(signup.getUnitId());
            if (unit != null) {
                info.setUnitName(unit.getName());
                info.setUnitContact(unit.getContactPerson());
                info.setUnitContactPhone(unit.getContactPhone());
                info.setUnitArea(unit.getArea());
            }

            info.setHeadCoaches(new ArrayList<>());
            info.setAssistantCoaches(new ArrayList<>());
            info.setLeaders(new ArrayList<>());
            info.setStaff(new ArrayList<>());
            info.setAthletes(new ArrayList<>());
            infosBySignupId.put(signup.getId(), info);
        }

        attachCoaches(infosBySignupId, signupIds);
        attachAthletes(infosBySignupId, signupIds);
        return new ArrayList<>(infosBySignupId.values());
    }

    private void attachCoaches(Map<Long, SignupFullInfoVO> infosBySignupId, List<Long> signupIds) {
        if (signupIds.isEmpty()) {
            return;
        }
        List<SignupCoach> signupCoaches = signupCoachMapper.findBySignupIds(signupIds);
        List<Long> coachIds = signupCoaches.stream()
                .map(SignupCoach::getCoachId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Coach> coachesById = indexCoaches(coachIds);

        for (SignupCoach signupCoach : signupCoaches) {
            SignupFullInfoVO info = infosBySignupId.get(signupCoach.getSignupId());
            Coach coach = coachesById.get(signupCoach.getCoachId());
            if (info == null || coach == null) {
                continue;
            }
            SignupFullInfoVO.CoachInfoVO coachInfo = new SignupFullInfoVO.CoachInfoVO();
            coachInfo.setId(coach.getId());
            coachInfo.setName(coach.getName());
            coachInfo.setPhone(coach.getPhone());
            coachInfo.setIdCard(coach.getIdNumber());
            coachInfo.setRole(coach.getRole());
            coachInfo.setPhotoUrl(coach.getPhotoUrl());

            switch (coach.getRole()) {
                case "教练" -> info.getHeadCoaches().add(coachInfo);
                case "领队" -> info.getLeaders().add(coachInfo);
                case "工作人员" -> info.getStaff().add(coachInfo);
                default -> info.getAssistantCoaches().add(coachInfo);
            }
        }
    }

    private void attachAthletes(Map<Long, SignupFullInfoVO> infosBySignupId, List<Long> signupIds) {
        if (signupIds.isEmpty()) {
            return;
        }
        List<SignupDetail> details = signupDetailMapper.findBySignupIds(signupIds);
        List<Long> athleteIds = details.stream()
                .map(SignupDetail::getAthleteId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<Long> participantIds = details.stream()
                .map(SignupDetail::getParticipantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<Long> contestGroupIds = details.stream()
                .map(SignupDetail::getContestGroupId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<Long, Athlete> athletesById = indexAthletes(athleteIds);
        Map<Long, List<ParticipantMemberInfo>> membersByParticipantId = indexParticipantMembers(participantIds);
        Map<Long, ContestGroup> groupsById = indexContestGroups(contestGroupIds);
        List<Long> contestIds = groupsById.values().stream()
                .map(ContestGroup::getContestId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Contest> contestsById = indexContests(contestIds);

        for (SignupDetail detail : details) {
            SignupFullInfoVO info = infosBySignupId.get(detail.getSignupId());
            if (info == null) {
                continue;
            }

            SignupFullInfoVO.AthleteInfoVO athleteInfo = new SignupFullInfoVO.AthleteInfoVO();
            athleteInfo.setId(detail.getAthleteId());
            athleteInfo.setParticipantId(detail.getParticipantId());
            athleteInfo.setDelegationNo(normalizeDelegationNo(detail.getDelegationNo()));
            athleteInfo.setDelegationName(DelegationNames.fullName(
                    info.getUnitName(),
                    athleteInfo.getDelegationNo()
            ));
            athleteInfo.setSignupType(normalizeSignupType(detail.getSignupType()));
            athleteInfo.setParticipantName(detail.getParticipantName());
            String participantNumber = firstNonBlank(detail.getParticipantNumber(), detail.getAthleteNumber());
            athleteInfo.setParticipantNumber(participantNumber);
            athleteInfo.setAthleteNumber(participantNumber);
            List<ParticipantMemberInfo> members = detail.getParticipantId() == null
                    ? List.of() : membersByParticipantId.getOrDefault(detail.getParticipantId(), List.of());
            athleteInfo.setMembers(members);

            Athlete athlete = detail.getAthleteId() == null ? null : athletesById.get(detail.getAthleteId());
            if (athlete != null) {
                athleteInfo.setName(athlete.getName());
                athleteInfo.setGender(athlete.getGender());
                athleteInfo.setBirthdate(athlete.getBirthdate());
                athleteInfo.setIdCard(athlete.getIdCard());
                athleteInfo.setPhone(athlete.getPhone());
                athleteInfo.setPhotoUrl(athlete.getPhotoUrl());
            } else {
                athleteInfo.setName(detail.getParticipantName());
                athleteInfo.setGender(getSignupTypeLabel(detail.getSignupType()));
                athleteInfo.setPhotoUrl(detail.getPhotoUrl());
            }

            ContestGroup group = groupsById.get(detail.getContestGroupId());
            if (group != null) {
                athleteInfo.setGroupName(group.getName());
                Contest contest = contestsById.get(group.getContestId());
                if (contest != null) {
                    athleteInfo.setProjectCode(contest.getProjectCode());
                    athleteInfo.setContestName(contest.getName());
                }
            }
            athleteInfo.setLevel(detail.getItem());
            info.getAthletes().add(athleteInfo);
        }
    }

    private Map<Long, Unit> indexUnits(List<Long> unitIds) {
        if (unitIds.isEmpty()) {
            return Map.of();
        }
        return unitMapper.findByIds(unitIds).stream()
                .collect(Collectors.toMap(Unit::getId, unit -> unit));
    }

    private Map<Long, Coach> indexCoaches(List<Long> coachIds) {
        if (coachIds.isEmpty()) {
            return Map.of();
        }
        return coachMapper.findByIds(coachIds).stream()
                .collect(Collectors.toMap(Coach::getId, coach -> coach));
    }

    private Map<Long, Athlete> indexAthletes(List<Long> athleteIds) {
        if (athleteIds.isEmpty()) {
            return Map.of();
        }
        return athleteMapper.findByIds(athleteIds).stream()
                .collect(Collectors.toMap(Athlete::getId, athlete -> athlete));
    }

    private Map<Long, ContestGroup> indexContestGroups(List<Long> groupIds) {
        if (groupIds.isEmpty()) {
            return Map.of();
        }
        return contestGroupMapper.findByIds(groupIds).stream()
                .collect(Collectors.toMap(ContestGroup::getId, group -> group));
    }

    private Map<Long, Contest> indexContests(List<Long> contestIds) {
        if (contestIds.isEmpty()) {
            return Map.of();
        }
        return contestMapper.findByIds(contestIds).stream()
                .collect(Collectors.toMap(Contest::getId, contest -> contest));
    }

    private Map<Long, List<ParticipantMemberInfo>> indexParticipantMembers(List<Long> participantIds) {
        if (participantIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<ParticipantMemberInfo>> membersByParticipantId = new HashMap<>();
        for (ParticipantMemberRow row : signupDetailMapper.findParticipantMemberRows(participantIds)) {
            ParticipantMemberInfo member = new ParticipantMemberInfo();
            member.setAthleteId(row.getAthleteId());
            member.setName(row.getName());
            member.setGender(row.getGender());
            member.setBirthdate(row.getBirthdate());
            member.setIdCard(row.getIdCard());
            member.setPhone(row.getPhone());
            member.setPhotoUrl(row.getPhotoUrl());
            member.setMemberOrder(row.getMemberOrder());
            membersByParticipantId.computeIfAbsent(row.getParticipantId(), ignored -> new ArrayList<>()).add(member);
        }
        return membersByParticipantId;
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
                vo.setDelegationNo(athlete.getDelegationNo());
                vo.setDelegationName(athlete.getDelegationName());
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
        if (!signupIntentionEnabled || !requireApprovedIntention) {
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
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
        if (currentUser == null || currentUser.getId() == null) {
            throw new IllegalArgumentException("请先登录");
        }

        String role = currentUser.getRole();
        if ("user".equals(role)) {
            if (!isUnitAdmin(currentUser)) {
                throw new IllegalArgumentException("请由单位管理员统一提交正式报名");
            }
            if (currentUser.getUnitId() == null) {
                throw new IllegalArgumentException("当前账号未绑定单位，无法报名");
            }
            if (request.getUnitId() != null && !Objects.equals(request.getUnitId(), currentUser.getUnitId())) {
                throw new SecurityException("当前账号的单位与报名单位不一致，请重新进入报名页");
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

    private Set<String> collectExistingProjectKeys(Long signupId, Map<Long, Contest> contests) {
        Set<String> keys = new HashSet<>();
        List<SignupDetail> details = signupDetailMapper.findBySignupId(signupId);
        Map<Long, ContestGroup> groupsById = indexContestGroups(details.stream()
                .map(SignupDetail::getContestGroupId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        Map<Long, List<ParticipantMemberInfo>> membersByParticipantId = indexParticipantMembers(details.stream()
                .map(SignupDetail::getParticipantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        for (SignupDetail detail : details) {
            ContestGroup contestGroup = groupsById.get(detail.getContestGroupId());
            if (contestGroup == null) {
                continue;
            }
            List<Long> athleteIds = collectDetailAthleteIds(detail, membersByParticipantId);
            if (athleteIds.isEmpty()) {
                continue;
            }
            Contest contest = contests.get(contestGroup.getContestId());
            if (contest != null) {
                keys.add(buildParticipantProjectKey(detail.getSignupType(), athleteIds, contest, detail.getItem()));
            }
        }
        return keys;
    }

    private List<Long> collectDetailAthleteIds(
            SignupDetail detail,
            Map<Long, List<ParticipantMemberInfo>> membersByParticipantId
    ) {
        String signupType = normalizeSignupType(detail.getSignupType());
        if ("individual".equals(signupType) && detail.getAthleteId() != null) {
            return List.of(detail.getAthleteId());
        }
        return membersByParticipantId.getOrDefault(detail.getParticipantId(), List.of()).stream()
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

    private SubmissionLookups loadSubmissionLookups(SignupSubmissionRequest request) {
        List<SignupSubmissionRequest.Item> items =
                request.getItems() == null ? List.of() : request.getItems();
        List<Long> athleteIds = items.stream()
                .filter(Objects::nonNull)
                .flatMap(item -> uniqueIds(item.getAthleteIds()).stream())
                .distinct()
                .toList();
        List<Long> groupIds = items.stream()
                .filter(Objects::nonNull)
                .map(SignupSubmissionRequest.Item::getContestGroupId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<Long, ContestGroup> groupsById = indexContestGroups(groupIds);
        List<Long> contestIds = groupsById.values().stream()
                .map(ContestGroup::getContestId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, List<ContestGroupItem>> itemsByGroupId = groupIds.isEmpty()
                ? Map.of()
                : contestGroupItemMapper.findByContestGroupIds(groupIds).stream()
                        .collect(Collectors.groupingBy(ContestGroupItem::getContestGroupId));

        return new SubmissionLookups(
                indexCoaches(uniqueIds(request.getCoachIds())),
                indexAthletes(athleteIds),
                groupsById,
                indexContests(contestIds),
                itemsByGroupId
        );
    }

    private record SubmissionLookups(
            Map<Long, Coach> coachesById,
            Map<Long, Athlete> athletesById,
            Map<Long, ContestGroup> groupsById,
            Map<Long, Contest> contestsById,
            Map<Long, List<ContestGroupItem>> itemsByGroupId
    ) {
    }

    private List<Athlete> validateSignupItem(
            Long eventId,
            Long unitId,
            String signupType,
            List<Long> athleteIds,
            SignupSubmissionRequest.Item item,
            SubmissionLookups lookups
    ) {
        if (item.getContestGroupId() == null || item.getItem() == null || item.getItem().trim().isEmpty()) {
            throw new IllegalArgumentException("请完整选择项目、组别和级别");
        }

        ContestGroup contestGroup = lookups.groupsById().get(item.getContestGroupId());
        if (contestGroup == null || !Objects.equals(contestGroup.getEventId(), eventId)) {
            throw new IllegalArgumentException("项目组别不属于当前赛事");
        }
        Contest contest = lookups.contestsById().get(contestGroup.getContestId());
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
            Athlete athlete = lookups.athletesById().get(athleteId);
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

        validateContestGroupAgePolicy(contest, contestGroup, athletes, signupType);
        SignupItemRules.validateItem(
                signupType,
                athletes,
                contestGroup,
                contest,
                item.getItem().trim(),
                lookups.itemsByGroupId().getOrDefault(contestGroup.getId(), List.of())
        );

        return athletes;
    }

    private void validateContestGroupAgePolicy(Contest contest, ContestGroup contestGroup,
                                               List<Athlete> athletes, String signupType) {
        SignupItemRules.validateAge(contest, contestGroup, athletes, signupType, signupBirthdateOverride);
    }

    private String buildParticipantProjectKey(String signupType, List<Long> athleteIds, Contest contest, String item) {
        List<Long> sortedAthleteIds = new ArrayList<>(athleteIds);
        Collections.sort(sortedAthleteIds);
        String key = normalizeSignupType(signupType) + "|" + contest.getId() + "|" + sortedAthleteIds;
        return Boolean.TRUE.equals(contest.getAllowMultipleItems()) ? key + "|" + Objects.toString(item, "").trim() : key;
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
        return SignupItemRules.normalizeSignupType(signupType);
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
        signupParticipantService.deleteIfUnused(new ArrayList<>(collectParticipantIds(details)));
    }
}
