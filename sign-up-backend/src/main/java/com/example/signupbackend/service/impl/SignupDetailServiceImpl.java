package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.ParticipantMemberRow;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.entity.SignupDetailPageResult;
import com.example.signupbackend.entity.SignupDetailStats;
import com.example.signupbackend.entity.SignupDetailVO;
import com.example.signupbackend.entity.SignupParticipant;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.service.SignupDetailService;
import com.example.signupbackend.service.SignupParticipantService;
import com.example.signupbackend.service.EventDelegationRuleService;
import com.example.signupbackend.service.SignupEntryLimitService;
import com.example.signupbackend.utils.DelegationNames;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Collections;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SignupDetailServiceImpl implements SignupDetailService {
    @Autowired
    private SignupDetailMapper signupDetailMapper;

    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private AthleteMapper athleteMapper;

    @Autowired
    private ContestGroupMapper contestGroupMapper;

    @Autowired
    private ContestGroupItemMapper contestGroupItemMapper;

    @Autowired
    private SignupParticipantService signupParticipantService;

    @Autowired
    private EventDelegationRuleService eventDelegationRuleService;

    @Autowired
    private SignupEntryLimitService signupEntryLimitService;

    @Autowired
    private EventMapper eventMapper;

    @Override
    public List<SignupDetail> findBySignupId(Long signupId) {
        return attachMembers(signupDetailMapper.findBySignupId(signupId));
    }

    @Override
    public SignupDetail findById(Long id) {
        return attachMembers(signupDetailMapper.findById(id));
    }

    @Override
    public List<SignupDetail> findAll() {
        return attachMembers(signupDetailMapper.findAll());
    }

    @Override
    public List<SignupDetailVO> findFullList() {
        List<SignupDetailVO> details = signupDetailMapper.findFullList();
        if (details == null || details.isEmpty()) {
            return List.of();
        }
        decorateRows(details, signupDetailMapper.findAllParticipantMemberRows());
        return details;
    }

    @Override
    public SignupDetailPageResult findPage(Long eventId, String unitName, Long contestId, String gender,
                                           int page, int size, Long organizerId) {
        String normalizedUnitName = normalizeOptionalText(unitName);
        String normalizedGender = normalizeOptionalText(gender);
        int offset = (page - 1) * size;

        List<SignupDetailVO> items = signupDetailMapper.findPage(
                eventId, normalizedUnitName, contestId, normalizedGender, organizerId, offset, size);
        if (items == null) {
            items = new ArrayList<>();
        }

        List<Long> participantIds = items.stream()
                .map(SignupDetailVO::getParticipantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        decorateRows(items, loadParticipantMemberRows(participantIds));

        long total = signupDetailMapper.countPage(
                eventId, normalizedUnitName, contestId, normalizedGender, organizerId);
        SignupDetailStats stats = signupDetailMapper.findStats(
                eventId, normalizedUnitName, contestId, normalizedGender, organizerId);
        if (stats == null) {
            stats = new SignupDetailStats();
        }
        stats.setAthleteCount(signupDetailMapper.countDistinctAthletes(
                eventId, normalizedUnitName, contestId, normalizedGender, organizerId));

        SignupDetailPageResult result = new SignupDetailPageResult();
        result.setItems(items);
        result.setTotal(total);
        result.setPage(page);
        result.setSize(size);
        result.setPages(total == 0 ? 0 : (int) ((total + size - 1) / size));
        result.setStats(stats);
        return result;
    }

    @Override
    public SignupDetailPageResult findGroupedList(Long eventId, String unitName, Long contestId, String gender,
                                                  int page, int size, boolean includeStats, Long organizerId) {
        String normalizedUnitName = normalizeOptionalText(unitName);
        String normalizedGender = normalizeOptionalText(gender);
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 20));
        int offset = (page - 1) * size;
        List<Long> contestIds = signupDetailMapper.findGroupedContestIds(
                eventId, normalizedUnitName, contestId, normalizedGender, organizerId, offset, size);
        List<SignupDetailVO> items = contestIds == null || contestIds.isEmpty()
                ? new ArrayList<>()
                : signupDetailMapper.findGroupedList(
                        eventId, normalizedUnitName, contestId, normalizedGender, organizerId, contestIds);
        if (items == null) {
            items = new ArrayList<>();
        }

        List<Long> participantIds = items.stream()
                .map(SignupDetailVO::getParticipantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        decorateRows(items, loadParticipantMemberRows(participantIds));

        SignupDetailStats stats = null;
        if (includeStats) {
            stats = signupDetailMapper.findStats(
                    eventId, normalizedUnitName, contestId, normalizedGender, organizerId);
            if (stats == null) {
                stats = new SignupDetailStats();
            }
            stats.setAthleteCount(signupDetailMapper.countDistinctAthletes(
                    eventId, normalizedUnitName, contestId, normalizedGender, organizerId));
        }
        long total = signupDetailMapper.countGroupedContests(
                eventId, normalizedUnitName, contestId, normalizedGender, organizerId);

        SignupDetailPageResult result = new SignupDetailPageResult();
        result.setItems(items);
        result.setTotal(total);
        result.setPage(page);
        result.setSize(size);
        result.setPages(total == 0 ? 0 : (int) ((total + size - 1) / size));
        result.setStats(stats);
        return result;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void createSignupDetail(SignupDetail signupDetail) {
        Signup signup = signupMapper.findById(signupDetail.getSignupId());
        lockSignupEvent(signup);
        ensureParticipant(signupDetail, signup);
        signupDetailMapper.insert(signupDetail);
        signupMapper.bumpRevision(signup.getId());
        eventDelegationRuleService.validateEffectiveSignups(signup.getEventId());
        signupEntryLimitService.validate(signup.getEventId(), signup.getUnitId());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateSignupDetail(SignupDetail signupDetail) {
        if (signupDetail == null || signupDetail.getId() == null) throw new IllegalArgumentException("报名明细信息不完整");
        SignupDetail oldDetail = signupDetailMapper.findById(signupDetail.getId());
        if (oldDetail == null) throw new IllegalArgumentException("报名明细不存在");
        if (signupDetail.getSignupId() == null) signupDetail.setSignupId(oldDetail.getSignupId());
        if (!Objects.equals(oldDetail.getSignupId(), signupDetail.getSignupId()))
            throw new IllegalArgumentException("不能将报名明细移动到其他报名");
        Long oldParticipantId = oldDetail.getParticipantId();
        if (signupDetail.getDelegationNo() == null && oldDetail != null) {
            signupDetail.setDelegationNo(oldDetail.getDelegationNo());
        }

        Signup newSignup = signupMapper.findById(signupDetail.getSignupId());
        lockSignupEvent(newSignup);
        ensureParticipant(signupDetail, newSignup);
        signupDetailMapper.update(signupDetail);
        markForReviewIfApproved(newSignup);
        eventDelegationRuleService.validateEffectiveSignups(newSignup.getEventId());
        signupEntryLimitService.validate(newSignup.getEventId(), newSignup.getUnitId());

        if (oldParticipantId != null && !oldParticipantId.equals(signupDetail.getParticipantId())) {
            signupParticipantService.deleteIfUnused(oldParticipantId);
        }
    }

    @Override
    @Transactional
    public void deleteSignupDetail(Long id) {
        SignupDetail oldDetail = signupDetailMapper.findById(id);
        Long participantId = oldDetail == null ? null : oldDetail.getParticipantId();
        Signup signup = oldDetail == null ? null : signupMapper.findById(oldDetail.getSignupId());
        lockSignupEvent(signup);

        signupDetailMapper.delete(id);

        signupParticipantService.deleteIfUnused(participantId);
        markForReviewIfApproved(signup);
        eventDelegationRuleService.validateEffectiveSignups(signup.getEventId());
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<SignupDetail> oldDetails = signupDetailMapper.findByIds(ids);
        List<Long> signupIds = oldDetails.stream()
                .map(SignupDetail::getSignupId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<Signup> affectedSignups = signupIds.isEmpty()
                ? List.of()
                : signupMapper.findByIds(signupIds);
        List<Long> eventIds = affectedSignups.stream()
                .map(Signup::getEventId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        eventIds.forEach(eventId -> {
            if (eventMapper.findByIdForUpdate(eventId) == null) {
                throw new IllegalArgumentException("赛事不存在");
            }
        });
        Set<Long> participantIds = oldDetails.stream()
                .map(SignupDetail::getParticipantId)
                .filter(id -> id != null)
                .collect(Collectors.toCollection(HashSet::new));
        signupDetailMapper.deleteBatch(ids);

        signupParticipantService.deleteIfUnused(new ArrayList<>(participantIds));
        affectedSignups.forEach(this::markForReviewIfApproved);
        eventIds.forEach(eventDelegationRuleService::validateEffectiveSignups);
    }

    private void markForReviewIfApproved(Signup signup) {
        if (signup == null) return;
        if ("approved".equals(signup.getStatus())) {
            signupMapper.resetForSubmission(signup.getId(), false);
        } else {
            signupMapper.bumpRevision(signup.getId());
        }
    }

    private void ensureParticipant(SignupDetail detail, Signup signup) {
        if (detail == null || signup == null) {
            return;
        }
        String signupType = normalizeSignupType(detail.getSignupType());
        if (!"individual".equals(signupType)) {
            throw new IllegalArgumentException("团队和混双报名请使用整单报名接口维护");
        }
        List<Long> athleteIds = extractMemberIds(detail);
        if (athleteIds.size() != 1) {
            throw new IllegalArgumentException("个人报名必须选择 1 名运动员");
        }
        Athlete athlete = validateIndividualDetail(detail, signup, athleteIds.get(0));
        detail.setParticipantId(null);
        detail.setSignupType(signupType);

        String participantName = detail.getParticipantName();
        if ((participantName == null || participantName.trim().isEmpty()) && "individual".equals(signupType)) {
            participantName = athlete.getName();
        }

        SignupParticipant participant = signupParticipantService.getOrCreateParticipant(
                signup.getId(),
                signup.getEventId(),
                signup.getUnitId(),
                detail.getDelegationNo() == null ? 1 : detail.getDelegationNo(),
                signupType,
                participantName,
                athleteIds
        );

        detail.setParticipantId(participant.getId());
        detail.setSignupType(participant.getParticipantType());
        detail.setParticipantName(participant.getName());
        detail.setParticipantNumber(participant.getParticipantNumber());
        detail.setAthleteNumber(participant.getParticipantNumber());
        if ("individual".equals(participant.getParticipantType()) && detail.getAthleteId() == null && !athleteIds.isEmpty()) {
            detail.setAthleteId(athleteIds.get(0));
        }
    }

    private void lockSignupEvent(Signup signup) {
        if (signup == null) {
            throw new IllegalArgumentException("报名记录不存在");
        }
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(eventMapper.findByIdForUpdate(signup.getEventId()));
        if (eventMapper.findByIdForUpdate(signup.getEventId()) == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
    }

    private Athlete validateIndividualDetail(SignupDetail detail, Signup signup, Long athleteId) {
        Athlete athlete = athleteMapper.findById(athleteId);
        if (athlete == null) {
            throw new IllegalArgumentException("运动员不存在：" + athleteId);
        }
        if ("removed".equals(athlete.getStatus())) {
            throw new IllegalArgumentException("该运动员档案已移出单位，不能继续报名：" + athlete.getName());
        }
        if (!Objects.equals(athlete.getUnitId(), signup.getUnitId())) {
            throw new IllegalArgumentException("不能选择其他单位的运动员：" + athlete.getName());
        }

        ContestGroup contestGroup = contestGroupMapper.findById(detail.getContestGroupId());
        if (contestGroup == null || !Objects.equals(contestGroup.getEventId(), signup.getEventId())) {
            throw new IllegalArgumentException("项目组别不属于当前赛事");
        }
        if (detail.getItem() == null || detail.getItem().trim().isEmpty()) {
            throw new IllegalArgumentException("请选择项目级别");
        }

        List<ContestGroupItem> configuredItems = contestGroupItemMapper.findByConditions(null, contestGroup.getId(), null);
        if (configuredItems != null && !configuredItems.isEmpty()) {
            Set<String> scopes = new HashSet<>();
            scopes.add("all");
            scopes.add("女".equals(athlete.getGender()) ? "female" : "male");
            boolean allowed = configuredItems.stream().anyMatch(item ->
                    "individual".equals(item.getSignupType())
                            && containsConfiguredItem(item.getItemName(), detail.getItem().trim())
                            && scopes.contains(normalizeGenderScope(item.getGenderScope()))
            );
            if (!allowed) {
                throw new IllegalArgumentException("所选级别不支持该运动员性别");
            }
            return athlete;
        }

        String legacyItems = "女".equals(athlete.getGender()) ? contestGroup.getFemaleItems() : contestGroup.getMaleItems();
        if (!containsLegacyItem(legacyItems, detail.getItem().trim())) {
            throw new IllegalArgumentException("所选级别不支持该运动员性别");
        }
        return athlete;
    }

    private List<Long> extractMemberIds(SignupDetail detail) {
        List<Long> athleteIds = new ArrayList<>();
        if (detail.getMembers() != null) {
            for (ParticipantMemberInfo member : detail.getMembers()) {
                if (member.getAthleteId() != null && !athleteIds.contains(member.getAthleteId())) {
                    athleteIds.add(member.getAthleteId());
                }
            }
        }
        if (detail.getAthleteId() != null && !athleteIds.contains(detail.getAthleteId())) {
            athleteIds.add(detail.getAthleteId());
        }
        return athleteIds;
    }

    private String normalizeSignupType(String signupType) {
        if ("team".equals(signupType) || "mixed".equals(signupType)) {
            return signupType;
        }
        return "individual";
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

    private List<SignupDetail> attachMembers(List<SignupDetail> details) {
        if (details == null || details.isEmpty()) {
            return List.of();
        }
        List<Long> participantIds = details.stream()
                .map(SignupDetail::getParticipantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, List<ParticipantMemberInfo>> membersByParticipant =
                indexMemberRows(loadParticipantMemberRows(participantIds));
        for (SignupDetail detail : details) {
            attachMembers(detail, membersByParticipant);
        }
        return details;
    }

    private SignupDetail attachMembers(SignupDetail detail) {
        if (detail == null || detail.getParticipantId() == null) {
            return detail;
        }
        Map<Long, List<ParticipantMemberInfo>> membersByParticipant =
                indexMemberRows(loadParticipantMemberRows(List.of(detail.getParticipantId())));
        return attachMembers(detail, membersByParticipant);
    }

    private SignupDetail attachMembers(
            SignupDetail detail,
            Map<Long, List<ParticipantMemberInfo>> membersByParticipant
    ) {
        if (detail != null && detail.getParticipantId() != null) {
            detail.setMembers(membersByParticipant.getOrDefault(
                    detail.getParticipantId(),
                    Collections.emptyList()
            ));
            detail.setDelegationNo(detail.getDelegationNo() == null ? 1 : detail.getDelegationNo());
            detail.setDelegationName(DelegationNames.shortName(detail.getDelegationNo()));
            if ((detail.getAthleteNumber() == null || detail.getAthleteNumber().isEmpty()) && detail.getParticipantNumber() != null) {
                detail.setAthleteNumber(detail.getParticipantNumber());
            }
        }
        return detail;
    }

    private String calculateLevelRange(String item, String gender, String maleItems, String femaleItems) {
        if (item == null || item.isEmpty()) {
            return "无级别";
        }

        String items = "男".equals(gender) ? maleItems : femaleItems;
        if (items == null || items.isEmpty()) {
            return item;
        }

        String cleanItem = item.replace("KG", "").trim();
        try {
            int weight = Integer.parseInt(cleanItem);
            for (String level : items.split(",")) {
                if (!level.contains("-")) {
                    continue;
                }
                String[] range = level.split("-");
                if (range.length != 2) {
                    continue;
                }
                try {
                    int min = Integer.parseInt(range[0].replace("KG", "").trim());
                    int max = Integer.parseInt(range[1].replace("KG", "").trim());
                    if (weight >= min && weight <= max) {
                        return level;
                    }
                } catch (NumberFormatException ignored) {
                    // Continue checking configured levels.
                }
            }
        } catch (NumberFormatException ignored) {
            // Non-numeric items are already display-ready.
        }
        return item;
    }

    private String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private String getMemberNames(List<ParticipantMemberInfo> members) {
        return members.stream()
                .map(ParticipantMemberInfo::getName)
                .filter(name -> name != null && !name.isBlank())
                .collect(Collectors.joining("、"));
    }

    private String getSignupTypeLabel(String signupType) {
        if ("team".equals(signupType)) return "团队";
        if ("mixed".equals(signupType)) return "混双";
        return "个人";
    }

    private String normalizeOptionalText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private List<ParticipantMemberRow> loadParticipantMemberRows(List<Long> participantIds) {
        if (participantIds == null || participantIds.isEmpty()) {
            return List.of();
        }
        List<ParticipantMemberRow> rows = new ArrayList<>();
        int batchSize = 500;
        for (int start = 0; start < participantIds.size(); start += batchSize) {
            int end = Math.min(start + batchSize, participantIds.size());
            List<ParticipantMemberRow> batchRows = signupDetailMapper.findParticipantMemberRows(
                    participantIds.subList(start, end));
            if (batchRows != null) {
                rows.addAll(batchRows);
            }
        }
        return rows;
    }

    private void decorateRows(List<SignupDetailVO> details, List<ParticipantMemberRow> memberRows) {
        Map<Long, List<ParticipantMemberInfo>> membersByParticipant = indexMemberRows(memberRows);

        for (SignupDetailVO detail : details) {
            List<ParticipantMemberInfo> members = detail.getParticipantId() == null
                    ? List.of()
                    : membersByParticipant.getOrDefault(detail.getParticipantId(), Collections.emptyList());
            detail.setMembers(members);
            detail.setDelegationNo(detail.getDelegationNo() == null ? 1 : detail.getDelegationNo());
            detail.setDelegationName(DelegationNames.fullName(detail.getUnitName(), detail.getDelegationNo()));
            if (detail.getAthleteName() == null || detail.getAthleteName().isBlank()) {
                detail.setAthleteName(firstNonBlank(detail.getParticipantName(), getMemberNames(members)));
            }
            if (detail.getAthleteGender() == null || detail.getAthleteGender().isBlank()) {
                detail.setAthleteGender(getSignupTypeLabel(detail.getSignupType()));
            }
            detail.setLevelRange(calculateLevelRange(
                    detail.getItem(), detail.getAthleteGender(), detail.getMaleItems(), detail.getFemaleItems()));
        }
    }

    private Map<Long, List<ParticipantMemberInfo>> indexMemberRows(List<ParticipantMemberRow> memberRows) {
        Map<Long, List<ParticipantMemberInfo>> membersByParticipant = new HashMap<>();
        if (memberRows != null) {
            for (ParticipantMemberRow row : memberRows) {
                if (row.getParticipantId() == null) {
                    continue;
                }
                membersByParticipant.computeIfAbsent(row.getParticipantId(), ignored -> new ArrayList<>()).add(row);
            }
        }
        return membersByParticipant;
    }
}
