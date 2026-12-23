package com.example.signupbackend.controller;

import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.ContestService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import java.util.Objects;
import com.example.signupbackend.service.ContestGroupService;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/contest-group")
public class ContestGroupController {
    @Autowired private EventReadAccess readAccess;
    @Autowired
    private ContestGroupService contestGroupService;

    @Autowired private ContestService contestService;
    @Autowired private EventService eventService;
    @Autowired private AuthUserResolver authUserResolver;

    @GetMapping("/list")
    public Response<List<ContestGroup>> getContestGroupList(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long contestId,
            @RequestHeader(value = "Authorization", required = false) String token) {
        List<ContestGroup> groups;
        if (eventId != null) {
            readAccess.require(token,eventId);
            groups = contestGroupService.findByEventId(eventId);
        } else if (contestId != null) {
            groups = contestGroupService.findByContestId(contestId);
        } else {
            groups = contestGroupService.findAll();
        }
        return Response.success(eventId != null ? groups : readAccess.visible(token,groups,ContestGroup::getEventId));
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getContestGroupListWithPage(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long contestId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Long scope = eventId;
        if (scope == null && contestId != null) {
            Contest contest = contestService.findById(contestId);
            if (contest == null) throw new IllegalArgumentException("项目不存在");
            scope = contest.getEventId();
        }
        readAccess.requirePage(null,scope);
        Map<String, Object> result = contestGroupService.findByConditionsWithPage(eventId, contestId, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<ContestGroup> getContestGroupDetail(@PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String token) {
        ContestGroup group = contestGroupService.findById(id);
        if (group != null) readAccess.require(token,group.getEventId());
        return Response.success(group);
    }

    @PostMapping("/create")
    public Response<?> createContestGroup(@RequestHeader(value = "Authorization", required = false) String token,
                                          @RequestBody ContestGroup contestGroup) {
        requireManageableGroup(token, contestGroup);
        contestGroupService.createContestGroup(contestGroup);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateContestGroup(@RequestHeader(value = "Authorization", required = false) String token,
                                          @RequestBody ContestGroup contestGroup) {
        ContestGroup stored = requireStoredGroup(token, contestGroup == null ? null : contestGroup.getId());
        if (contestGroup.getEventId() == null) contestGroup.setEventId(stored.getEventId());
        if (contestGroup.getContestId() == null) contestGroup.setContestId(stored.getContestId());
        if (!Objects.equals(stored.getEventId(), contestGroup.getEventId())
                || !Objects.equals(stored.getContestId(), contestGroup.getContestId()))
            throw new IllegalArgumentException("不能将组别移动到其他赛事或项目");
        requireManageableGroup(token, contestGroup);
        contestGroup.setMaxMaleTeamsPerUnit(stored.getMaxMaleTeamsPerUnit());
        contestGroup.setMaxFemaleTeamsPerUnit(stored.getMaxFemaleTeamsPerUnit());
        contestGroupService.updateContestGroup(contestGroup);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteContestGroup(@RequestHeader(value = "Authorization", required = false) String token,
                                          @PathVariable Long id) {
        requireStoredGroup(token, id);
        contestGroupService.deleteContestGroup(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        requireManager(token);
        if (ids == null || ids.isEmpty()) return Response.success("无可删除组别");
        for (Long id : ids) requireStoredGroup(token, id);
        contestGroupService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    @PostMapping("/create-batch")
    public Response<?> createBatchContestGroups(@RequestHeader(value = "Authorization", required = false) String token,
                                                @RequestBody List<ContestGroup> contestGroups) {
        requireManager(token);
        if (contestGroups == null || contestGroups.isEmpty()) return Response.success(List.of());
        for (ContestGroup group : contestGroups) requireManageableGroup(token, group);
        List<ContestGroup> savedGroups = contestGroupService.createBatch(contestGroups);
        return Response.success(savedGroups);
    }
    private User requireManager(String token) {
        User user = authUserResolver.resolve(token);
        if (!ResourceAccessPolicy.isBackoffice(user)) throw new SecurityException("无权修改赛事组别");
        return user;
    }

    private void requireManageableGroup(String token, ContestGroup group) {
        User user = requireManager(token);
        if (group == null || group.getContestId() == null) throw new IllegalArgumentException("请选择所属项目");
        Contest contest = contestService.findById(group.getContestId());
        if (contest == null) throw new IllegalArgumentException("竞赛项目不存在");
        if (group.getEventId() == null) group.setEventId(contest.getEventId());
        if (!Objects.equals(group.getEventId(), contest.getEventId()))
            throw new IllegalArgumentException("组别与竞赛项目不属于同一赛事");
        if (!ResourceAccessPolicy.canManageEvent(user, eventService.findById(contest.getEventId())))
            throw new SecurityException("无权修改该赛事组别");
    }

    private ContestGroup requireStoredGroup(String token, Long id) {
        requireManager(token);
        ContestGroup group = id == null ? null : contestGroupService.findById(id);
        if (group == null) throw new IllegalArgumentException("组别不存在");
        requireManageableGroup(token, group);
        return group;
    }
}
