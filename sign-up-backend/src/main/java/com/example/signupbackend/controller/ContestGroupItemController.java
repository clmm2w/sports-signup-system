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
import com.example.signupbackend.service.ContestGroupService;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.utils.Response;
import com.example.signupbackend.utils.ProjectCatalog;
import com.example.signupbackend.utils.TeamMemberRules;
import com.example.signupbackend.utils.AuthUserResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Objects;

@RestController
@RequestMapping("/contest-group-item")
public class ContestGroupItemController {
    @Autowired private EventReadAccess readAccess;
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
    @Autowired
    private ContestGroupService contestGroupService;

    public record GroupConfig(ContestGroup group, List<ContestGroupItem> items) {
    }

    @GetMapping("/list")
    public Response<List<ContestGroupItem>> getList(@RequestParam(required = false) Long eventId,
                                                    @RequestParam(required = false) Long contestGroupId,
                                                    @RequestParam(required = false) String signupType,
                                                    @RequestHeader(value = "Authorization", required = false) String token) {
        if (eventId != null) readAccess.require(token,eventId);
        var rows = contestGroupItemMapper.findByConditions(eventId, contestGroupId, signupType);
        return Response.success(eventId != null ? rows : readAccess.visible(token,rows,ContestGroupItem::getEventId));
    }

    @PostMapping("/create-batch")
    @Transactional(isolation = Isolation.READ_COMMITTED)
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
        contestGroupIds.stream().map(id -> requireManageableGroup(token, id))
                .map(ContestGroup::getEventId).distinct().sorted()
                .toList().forEach(eventMapper::findByIdForUpdate);
        contestGroupIds.forEach(this::requireUnusedGroup);
        for (Long contestGroupId : contestGroupIds) {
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
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response<?> replace(@RequestHeader(value = "Authorization", required = false) String token,
                               @PathVariable Long contestGroupId,
                               @RequestBody(required = false) List<ContestGroupItem> items) {
        ContestGroup group = requireManageableGroup(token, contestGroupId);
        eventMapper.findByIdForUpdate(group.getEventId());
        requireUnusedGroup(contestGroupId);
        replaceItems(contestGroupId, items == null ? List.of() : items);
        return Response.success("级别配置已保存");
    }

    @PostMapping("/save-group-config")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response<?> saveGroupConfig(@RequestHeader(value = "Authorization", required = false) String token,
                                       @RequestBody GroupConfig config) {
        if (config.group() == null || config.items() == null || config.items().isEmpty()) {
            throw new IllegalArgumentException("请填写组别信息并至少添加一个级别");
        }
        ContestGroup group = config.group();
        requireManageableGroup(token, group);
        if (group.getId() == null) {
            contestGroupService.createContestGroup(group);
        } else {
            ContestGroup stored = requireManageableGroup(token, group.getId());
            if (!Objects.equals(stored.getEventId(), group.getEventId())
                    || !Objects.equals(stored.getContestId(), group.getContestId())) {
                throw new IllegalArgumentException("不能将组别移动到其他赛事或项目");
            }
            contestGroupService.updateContestGroup(group);
        }
        replaceItems(group.getId(), config.items());
        return Response.success("组别配置已保存");
    }

    private void replaceItems(Long contestGroupId, List<ContestGroupItem> items) {
        for (ContestGroupItem item : items) {
            item.setContestGroupId(contestGroupId);
            if (item.getItemName() == null || item.getItemName().isBlank()) {
                throw new IllegalArgumentException("级别名称不能为空");
            }
            item.setItemName(item.getItemName().trim());
            validateItem(item);
        }
        contestGroupItemMapper.deleteByContestGroupId(contestGroupId);
        items.forEach(contestGroupItemMapper::insert);
    }

    private void requireUnusedGroup(Long contestGroupId) {
        if (signupDetailMapper.countByContestGroupId(contestGroupId) > 0) {
            throw new IllegalArgumentException("该组别已有报名数据，不能修改级别配置");
        }
    }

    private ContestGroup requireManageableGroup(String token, Long contestGroupId) {
        ContestGroup group = contestGroupMapper.findById(contestGroupId);
        if (group == null) {
            throw new IllegalArgumentException("组别不存在");
        }
        requireManageableGroup(token, group);
        return group;
    }

    private void requireManageableGroup(String token, ContestGroup group) {
        User user = authUserResolver.resolve(token);
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        if (group.getContestId() == null || group.getEventId() == null) {
            throw new IllegalArgumentException("请选择所属赛事和项目");
        }
        Contest contest = contestMapper.findById(group.getContestId());
        if (contest == null || !Objects.equals(group.getEventId(), contest.getEventId()))
            throw new IllegalArgumentException("组别与竞赛项目不属于同一赛事");
        if ("admin".equals(user.getRole())) {
            return;
        }
        Event event = eventMapper.findById(contest.getEventId());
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
        if (item.getMaxAthletesPerUnit() != null) {
            if (!"individual".equals(signupType) || item.getMaxAthletesPerUnit() < 1) {
                throw new IllegalArgumentException("每单位人数上限仅适用于个人级别，且必须是正整数");
            }
            item.setItemName(item.getItemName().trim());
            if (item.getItemName().matches("(?s).*[，,、;；\\n\\r].*")) {
                throw new IllegalArgumentException("设置每单位人数上限时，每行只能填写一个级别");
            }
            String scope = item.getGenderScope() == null ? "" : item.getGenderScope().trim();
            item.setGenderScope(scope.isEmpty() ? "all" : scope);
            if (!Set.of("male", "female", "all").contains(item.getGenderScope())) {
                throw new IllegalArgumentException("个人级别的性别范围无效");
            }
        }
        if (!"team".equals(signupType)) {
            TeamMemberRules.clear(item);
            return;
        }
        TeamMemberRules.validateDefinition(item);
    }
}
