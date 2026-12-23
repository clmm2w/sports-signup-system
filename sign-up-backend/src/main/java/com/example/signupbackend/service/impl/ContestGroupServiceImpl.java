package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.service.ContestGroupService;
import com.example.signupbackend.service.ProjectCatalogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ContestGroupServiceImpl implements ContestGroupService {
    private static final Pattern YEAR_RANGE_PATTERN = Pattern.compile(
            "^\\s*(\\d{4}-\\d{1,2}-\\d{1,2})\\s*至\\s*(\\d{4}-\\d{1,2}-\\d{1,2})\\s*$"
    );
    @Autowired
    private ContestGroupMapper contestGroupMapper;
    @Autowired
    private SignupDetailMapper signupDetailMapper;
    @Autowired
    private com.example.signupbackend.mapper.EventMapper sportsEventMapper;
    @Autowired
    private ContestMapper contestMapper;
    @Autowired
    private ProjectCatalogService projectCatalogService;

    @Override
    public List<ContestGroup> findByContestId(Long contestId) {
        return contestGroupMapper.findByContestId(contestId);
    }

    @Override
    public List<ContestGroup> findByEventId(Long eventId) {
        return contestGroupMapper.findByEventId(eventId);
    }

    @Override
    public ContestGroup findById(Long id) {
        return contestGroupMapper.findById(id);
    }

    @Override
    public List<ContestGroup> findAll() {
        return contestGroupMapper.findAll();
    }

    @Override
    public List<ContestGroup> findByConditions(Long eventId, Long contestId, String keyword) {
        return contestGroupMapper.findByConditions(eventId, contestId, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long eventId, Long contestId, String keyword, int page, int size) {
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
        int offset = (page - 1) * size;
        List<ContestGroup> groups = contestGroupMapper.findByConditionsWithPage(eventId, contestId, keyword, offset, size);
        int total = contestGroupMapper.countByConditions(eventId, contestId, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", groups);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createContestGroup(ContestGroup contestGroup) {
        normalizeAndValidateYearRange(contestGroup);
        validateTeamLimits(contestGroup);
        contestGroupMapper.insert(contestGroup);
    }

    @Override
    @Transactional
    public List<ContestGroup> createBatch(List<ContestGroup> contestGroups) {
        if (contestGroups == null || contestGroups.isEmpty()) return List.of();
        // Validate the entire import before the first write; database failures also roll back the batch.
        for (ContestGroup group : contestGroups) {
            normalizeAndValidateYearRange(group);
            validateTeamLimits(group);
        }
        for (ContestGroup group : contestGroups) {
            contestGroupMapper.insert(group);
        }
        return contestGroups;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateContestGroup(ContestGroup contestGroup) {
        if (contestGroup == null || contestGroup.getId() == null) {
            throw new IllegalArgumentException("组别信息不完整");
        }
        if (sportsEventMapper != null) {
            sportsEventMapper.findByIdForUpdate(contestGroup.getEventId());
        }
        if (signupDetailMapper.countByContestGroupId(contestGroup.getId()) > 0) {
            throw new IllegalArgumentException("该组别已有报名数据，不能修改");
        }
        normalizeAndValidateYearRange(contestGroup);
        validateTeamLimits(contestGroup);
        contestGroupMapper.update(contestGroup);
    }

    @Override
    public void deleteContestGroup(Long id) {
        if (signupDetailMapper.countByContestGroupId(id) > 0) {
            throw new IllegalArgumentException("该组别已有报名数据，不能删除");
        }
        contestGroupMapper.delete(id);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        for (Long id : ids) {
            if (signupDetailMapper.countByContestGroupId(id) > 0) {
                throw new IllegalArgumentException("存在已有报名数据的组别，不能批量删除");
            }
        }
        contestGroupMapper.deleteBatch(ids);
    }

    private void validateTeamLimits(ContestGroup group) {
        Integer maleLimit = group.getMaxMaleTeamsPerUnit();
        Integer femaleLimit = group.getMaxFemaleTeamsPerUnit();
        if (maleLimit == null && femaleLimit == null) {
            return;
        }
        if ((maleLimit != null && maleLimit < 1) || (femaleLimit != null && femaleLimit < 1)) {
            throw new IllegalArgumentException("每单位团体队数上限必须是正整数");
        }
        Contest contest = contestMapper.findById(group.getContestId());
        if (contest == null || contest.getProjectCode() == null
                || !projectCatalogService.supportsSignupType(contest.getProjectCode(), "team")) {
            throw new IllegalArgumentException("只有团队项目可以设置团体队数上限");
        }
    }

    private void normalizeAndValidateYearRange(ContestGroup contestGroup) {
        if (sportsEventMapper != null && contestGroup != null) com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(sportsEventMapper.findById(contestGroup.getEventId()));
        if (contestGroup == null) {
            throw new IllegalArgumentException("组别信息不能为空");
        }
        String years = contestGroup.getYears() == null ? "" : contestGroup.getYears().trim();
        if (years.isEmpty() || "-".equals(years)) {
            contestGroup.setYears("-");
            return;
        }
        Matcher matcher = YEAR_RANGE_PATTERN.matcher(years);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("出生日期范围格式不正确");
        }
        try {
            LocalDate start = LocalDate.parse(normalizeDate(matcher.group(1)));
            LocalDate end = LocalDate.parse(normalizeDate(matcher.group(2)));
            if (start.isAfter(end)) {
                throw new IllegalArgumentException("出生日期开始时间不能晚于结束时间");
            }
            contestGroup.setYears(start + " 至 " + end);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("出生日期范围包含无效日期");
        }
    }

    private String normalizeDate(String value) {
        String[] parts = value.split("-");
        return String.format("%s-%02d-%02d", parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }
}
