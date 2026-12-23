package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.service.ContestService;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.entity.ProjectCatalogItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;

@Service
public class ContestServiceImpl implements ContestService {
    private static final String AGE_POLICY_STRICT = "strict";
    private static final String AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR = "allow_younger_with_anchor";

    @Autowired
    private ContestMapper contestMapper;
    @Autowired
    private com.example.signupbackend.service.SignupEntryLimitService entryLimits;
    @Autowired
    private ContestGroupMapper contestGroupMapper;
    @Autowired
    private SignupDetailMapper signupDetailMapper;
    @Autowired
    private com.example.signupbackend.mapper.EventMapper sportsEventMapper;
    @Autowired
    private ProjectCatalogService projectCatalogService;

    @Override
    public List<Contest> findByEventId(Long eventId) {
        return contestMapper.findByEventId(eventId);
    }

    @Override
    public Contest findById(Long id) {
        return contestMapper.findById(id);
    }

    @Override
    public List<Contest> findAll() {
        return contestMapper.findAll();
    }

    @Override
    public List<Contest> findByConditions(Long eventId, String keyword) {
        return contestMapper.findByConditions(eventId, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long eventId, String keyword, int page, int size) {
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
        int offset = (page - 1) * size;
        List<Contest> contests = contestMapper.findByConditionsWithPage(eventId, keyword, offset, size);
        int total = contestMapper.countByConditions(eventId, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", contests);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createContest(Contest contest) {
        normalizeAndValidateContest(contest, false);
        contestMapper.insert(contest);
    }

    @Override
    @Transactional
    public List<Contest> createBatch(List<Contest> contests) {
        validateContestBatch(contests);
        for (Contest contest : contests) {
            contestMapper.insert(contest);
        }
        return contests;
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void updateContest(Contest contest) {
        Contest existing = contestMapper.findById(contest.getId());
        if (existing == null) {
            throw new IllegalArgumentException("竞赛项目不存在");
        }
        if (sportsEventMapper != null) {
            sportsEventMapper.findByIdForUpdate(existing.getEventId());
            // A concurrent edit may have changed fields omitted by a legacy client.
            existing = contestMapper.findByIdForUpdate(contest.getId());
            if (existing == null) throw new IllegalArgumentException("竞赛项目不存在");
        }
        if (contest.getEventId() == null) {
            contest.setEventId(existing.getEventId());
        }
        if (contest.getAgePolicy() == null || contest.getAgePolicy().isBlank()) {
            contest.setAgePolicy(existing.getAgePolicy());
        }
        if (!existing.getEventId().equals(contest.getEventId())) {
            throw new IllegalArgumentException("不能将项目移动到其他赛事");
        }
        if (contest.getAllowMultipleItems() == null) {
            contest.setAllowMultipleItems(existing.getAllowMultipleItems());
            if (contest.getMaxAthletesPerUnit() == null) contest.setMaxAthletesPerUnit(existing.getMaxAthletesPerUnit());
        }
        if (!contest.isDelegationLimitSpecified()) contest.setMaxAthletesPerDelegation(existing.getMaxAthletesPerDelegation());
        if (!contest.isExclusiveGroupSpecified()) contest.setExclusiveGroup(existing.getExclusiveGroup());
        if (contest.getDeduplicateByMember() == null) contest.setDeduplicateByMember(existing.getDeduplicateByMember());
        normalizeAndValidateContest(contest, true);
        if (signupDetailMapper.countByContestId(contest.getId()) > 0 &&
                (!contest.getProjectCode().equals(existing.getProjectCode()) || !contest.getName().equals(existing.getName()))) {
            throw new IllegalArgumentException("该竞赛项目已有报名数据，不能修改项目编号或名称");
        }
        contestMapper.update(contest);
        if (contest.getMaxAthletesPerUnit() != null || contest.getMaxAthletesPerDelegation() != null
                || contest.getExclusiveGroup() != null || contest.getDeduplicateByMember() || Boolean.TRUE.equals(existing.getAllowMultipleItems())
                && !contest.getAllowMultipleItems()) {
            entryLimits.validateProjects(contest.getEventId(), null);
        }
    }

    @Override
    @Transactional
    public void deleteContest(Long id) {
        if (signupDetailMapper.countByContestId(id) > 0) {
            throw new IllegalArgumentException("该竞赛项目已有报名数据，不能删除");
        }
        contestGroupMapper.deleteByContestId(id);
        contestMapper.delete(id);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        for (Long id : ids) {
            if (signupDetailMapper.countByContestId(id) > 0) {
                throw new IllegalArgumentException("存在已有报名数据的竞赛项目，不能批量删除");
            }
            contestGroupMapper.deleteByContestId(id);
        }
        contestMapper.deleteBatch(ids);
    }

    private void validateContestBatch(List<Contest> contests) {
        if (contests == null || contests.isEmpty()) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (Contest contest : contests) {
            normalizeAndValidateContest(contest, false);
            String key = contest.getEventId() + "|" + contest.getProjectCode();
            if (!seen.add(key)) {
                throw new IllegalArgumentException("同一赛事不能重复配置项目编号：" + contest.getProjectCode());
            }
        }
    }

    private void normalizeAndValidateContest(Contest contest, boolean updating) {
        if (sportsEventMapper != null && contest != null) com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(sportsEventMapper.findById(contest.getEventId()));
        if (contest == null) {
            throw new IllegalArgumentException("竞赛项目信息不能为空");
        }
        if (contest.getEventId() == null) {
            throw new IllegalArgumentException("请选择所属赛事");
        }
        if (contest.getProjectCode() == null) {
            throw new IllegalArgumentException("项目编号不能为空");
        }
        ProjectCatalogItem catalogItem = projectCatalogService.requireByCode(contest.getProjectCode());
        String inputName = contest.getName() == null ? "" : contest.getName().trim();
        if (!inputName.isBlank() && !catalogItem.getName().equals(inputName)) {
            throw new IllegalArgumentException("项目编号 " + contest.getProjectCode() + " 对应的项目名称应为：" + catalogItem.getName());
        }
        if (contest.getMaxAthletesPerUnit() != null && contest.getMaxAthletesPerUnit() < 1) {
            throw new IllegalArgumentException("项目每单位人数上限必须是正整数");
        }
        if (contest.getMaxAthletesPerDelegation() != null && contest.getMaxAthletesPerDelegation() < 1)
            throw new IllegalArgumentException("项目每支代表队人数上限必须是正整数");
        if (contest.getExclusiveGroup() != null) {
            String group = contest.getExclusiveGroup().strip();
            if (group.length() > 30 || group.chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("互斥组名不能超过 30 个字或包含控制字符");
            contest.setExclusiveGroup(group.isEmpty() ? null : group);
        }
        contest.setAllowMultipleItems(Boolean.TRUE.equals(contest.getAllowMultipleItems()));
        contest.setDeduplicateByMember(Boolean.TRUE.equals(contest.getDeduplicateByMember()));
        contest.setName(catalogItem.getName());
        contest.setAgePolicy(normalizeAgePolicy(contest.getAgePolicy()));
        if (AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR.equals(contest.getAgePolicy()) &&
                catalogItem.getSignupTypes().stream().noneMatch(this::isMultiPersonSignupType)) {
            throw new IllegalArgumentException("低龄跨高年龄组规则仅适用于团体或混双项目");
        }

        int duplicateCount = updating
                ? contestMapper.countByEventIdAndProjectCodeExceptId(contest.getEventId(), contest.getProjectCode(), contest.getId())
                : contestMapper.countByEventIdAndProjectCode(contest.getEventId(), contest.getProjectCode());
        int duplicateNameCount = updating
                ? contestMapper.countByEventIdAndNameExceptId(contest.getEventId(), contest.getName(), contest.getId())
                : contestMapper.countByEventIdAndName(contest.getEventId(), contest.getName());
        if (duplicateCount > 0 || duplicateNameCount > 0) {
            throw new IllegalArgumentException("同一赛事不能重复配置项目编号：" + contest.getProjectCode());
        }
    }

    private String normalizeAgePolicy(String agePolicy) {
        if (agePolicy == null || agePolicy.isBlank()) {
            return AGE_POLICY_STRICT;
        }
        String normalized = agePolicy.trim();
        if (AGE_POLICY_STRICT.equals(normalized) || AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR.equals(normalized)) {
            return normalized;
        }
        throw new IllegalArgumentException("年龄规则不正确");
    }

    private boolean isMultiPersonSignupType(String signupType) {
        return "team".equals(signupType) || "mixed".equals(signupType);
    }
}
