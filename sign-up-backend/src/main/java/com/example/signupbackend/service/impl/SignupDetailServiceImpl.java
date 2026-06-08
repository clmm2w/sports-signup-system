package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.entity.SignupParticipant;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.service.SignupDetailService;
import com.example.signupbackend.service.SignupParticipantService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
    @Transactional
    public void createSignupDetail(SignupDetail signupDetail) {
        Signup signup = signupMapper.findById(signupDetail.getSignupId());
        ensureParticipant(signupDetail, signup);
        signupDetailMapper.insert(signupDetail);
    }

    @Override
    @Transactional
    public void updateSignupDetail(SignupDetail signupDetail) {
        SignupDetail oldDetail = signupDetailMapper.findById(signupDetail.getId());
        Long oldParticipantId = oldDetail == null ? null : oldDetail.getParticipantId();

        Signup newSignup = signupMapper.findById(signupDetail.getSignupId());
        ensureParticipant(signupDetail, newSignup);
        signupDetailMapper.update(signupDetail);

        if (oldParticipantId != null && !oldParticipantId.equals(signupDetail.getParticipantId())) {
            signupParticipantService.deleteIfUnused(oldParticipantId);
        }
    }

    @Override
    @Transactional
    public void deleteSignupDetail(Long id) {
        SignupDetail oldDetail = signupDetailMapper.findById(id);
        Long participantId = oldDetail == null ? null : oldDetail.getParticipantId();

        signupDetailMapper.delete(id);

        signupParticipantService.deleteIfUnused(participantId);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<SignupDetail> oldDetails = signupDetailMapper.findByIds(ids);
        Set<Long> participantIds = oldDetails.stream()
                .map(SignupDetail::getParticipantId)
                .filter(id -> id != null)
                .collect(Collectors.toCollection(HashSet::new));
        signupDetailMapper.deleteBatch(ids);

        for (Long participantId : participantIds) {
            signupParticipantService.deleteIfUnused(participantId);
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

    private Athlete validateIndividualDetail(SignupDetail detail, Signup signup, Long athleteId) {
        Athlete athlete = athleteMapper.findById(athleteId);
        if (athlete == null) {
            throw new IllegalArgumentException("运动员不存在：" + athleteId);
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
        if (details == null) {
            return List.of();
        }
        for (SignupDetail detail : details) {
            attachMembers(detail);
        }
        return details;
    }

    private SignupDetail attachMembers(SignupDetail detail) {
        if (detail != null && detail.getParticipantId() != null) {
            detail.setMembers(signupParticipantService.findMemberInfos(detail.getParticipantId()));
            if ((detail.getAthleteNumber() == null || detail.getAthleteNumber().isEmpty()) && detail.getParticipantNumber() != null) {
                detail.setAthleteNumber(detail.getParticipantNumber());
            }
        }
        return detail;
    }
}
