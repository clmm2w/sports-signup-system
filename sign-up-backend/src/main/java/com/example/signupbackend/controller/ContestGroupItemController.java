package com.example.signupbackend.controller;

import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.utils.Response;
import com.example.signupbackend.utils.ProjectCatalog;
import com.example.signupbackend.utils.TeamMemberRules;
import com.example.signupbackend.utils.AuthUserResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Objects;

@RestController
@RequestMapping("/contest-group-item")
public class ContestGroupItemController {
    @Autowired
    private ContestGroupItemMapper contestGroupItemMapper;
    @Autowired
    private ContestGroupMapper contestGroupMapper;
    @Autowired
    private ContestMapper contestMapper;
    @Autowired
    private SignupDetailMapper signupDetailMapper;
    @Autowired
    private ProjectCatalogService projectCatalogService;
    @Autowired
    private EventMapper eventMapper;
    @Autowired
    private AuthUserResolver authUserResolver;

    @GetMapping("/list")
    public Response<List<ContestGroupItem>> getList(@RequestParam(required = false) Long eventId,
                                                    @RequestParam(required = false) Long contestGroupId,
                                                    @RequestParam(required = false) String signupType) {
        return Response.success(contestGroupItemMapper.findByConditions(eventId, contestGroupId, signupType));
    }

    @PostMapping("/create-batch")
    @Transactional
    public Response<?> createBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<ContestGroupItem> items) {
        if (items == null || items.isEmpty()) {
            return Response.success("无可导入项目");
        }

        Set<Long> contestGroupIds = new HashSet<>();
        for (ContestGroupItem item : items) {
            if (item.getContestGroupId() != null) {
                contestGroupIds.add(item.getContestGroupId());
            }
        }
        for (ContestGroupItem item : items) {
            if (item.getContestGroupId() != null && item.getItemName() != null && !item.getItemName().isBlank()) {
                validateItem(item);
            }
        }
        for (Long contestGroupId : contestGroupIds) {
            requireManageableGroup(token, contestGroupId);
            if (signupDetailMapper.countByContestGroupId(contestGroupId) > 0) {
                throw new IllegalArgumentException("该组别已有报名数据，不能修改级别配置");
            }
            contestGroupItemMapper.deleteByContestGroupId(contestGroupId);
        }
        for (ContestGroupItem item : items) {
            if (item.getContestGroupId() != null && item.getItemName() != null && !item.getItemName().isBlank()) {
                contestGroupItemMapper.insert(item);
            }
        }

        return Response.success("批量创建成功");
    }

    @PutMapping("/replace/{contestGroupId}")
    @Transactional
    public Response<?> replace(@RequestHeader(value = "Authorization", required = false) String token,
                               @PathVariable Long contestGroupId,
                               @RequestBody(required = false) List<ContestGroupItem> items) {
        requireManageableGroup(token, contestGroupId);
        if (signupDetailMapper.countByContestGroupId(contestGroupId) > 0) {
            throw new IllegalArgumentException("该组别已有报名数据，不能修改级别配置");
        }
        List<ContestGroupItem> normalizedItems = items == null ? List.of() : items;
        for (ContestGroupItem item : normalizedItems) {
            item.setContestGroupId(contestGroupId);
            if (item.getItemName() == null || item.getItemName().isBlank()) {
                throw new IllegalArgumentException("级别名称不能为空");
            }
            item.setItemName(item.getItemName().trim());
            validateItem(item);
        }
        contestGroupItemMapper.deleteByContestGroupId(contestGroupId);
        normalizedItems.forEach(contestGroupItemMapper::insert);
        return Response.success("级别配置已保存");
    }

    private void requireManageableGroup(String token, Long contestGroupId) {
        User user = authUserResolver.resolve(token);
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        ContestGroup group = contestGroupMapper.findById(contestGroupId);
        if (group == null) {
            throw new IllegalArgumentException("组别不存在");
        }
        if ("admin".equals(user.getRole())) {
            return;
        }
        Event event = eventMapper.findById(group.getEventId());
        if ("organizer".equals(user.getRole()) && event != null
                && (Objects.equals(event.getOrganizerId(), user.getId())
                || Objects.equals(event.getCreatorId(), user.getId()))) {
            return;
        }
        throw new SecurityException("无权修改该赛事级别配置");
    }

    private void validateItem(ContestGroupItem item) {
        ContestGroup group = contestGroupMapper.findById(item.getContestGroupId());
        if (group == null) {
            throw new IllegalArgumentException("组别不存在");
        }
        Contest contest = contestMapper.findById(group.getContestId());
        if (contest == null || contest.getProjectCode() == null) {
            throw new IllegalArgumentException("请先为竞赛项目维护项目编号");
        }
        String signupType = ProjectCatalog.normalizeSignupType(item.getSignupType());
        if (!projectCatalogService.supportsSignupType(contest.getProjectCode(), signupType)) {
            throw new IllegalArgumentException("项目编号 " + contest.getProjectCode() + " 不支持报名类型：" + item.getSignupType());
        }
        item.setSignupType(signupType);
        if (!"team".equals(signupType)) {
            TeamMemberRules.clear(item);
            return;
        }
        TeamMemberRules.validateDefinition(item);
    }
}
