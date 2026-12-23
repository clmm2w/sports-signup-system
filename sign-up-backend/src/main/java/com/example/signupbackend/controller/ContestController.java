package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.TeamScoringService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import com.example.signupbackend.entity.ProjectCatalogItem;
import com.example.signupbackend.service.ContestService;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/contest")
public class ContestController {
    @Autowired private EventReadAccess readAccess;
    @Autowired
    private ContestService contestService;
    @Autowired
    private ProjectCatalogService projectCatalogService;

    @Autowired private EventService eventService;
    @Autowired private AuthUserResolver authUserResolver;

    @Autowired private TeamScoringService scoring;

    @GetMapping("/scoring/{eventId}")
    public Response<?> scoring(@PathVariable Long eventId,
                               @RequestHeader(value = "Authorization", required = false) String token) {
        readAccess.require(token,eventId);
        return Response.success(scoring.load(eventId));
    }

    @PutMapping("/scoring/{eventId}")
    public Response<?> saveScoring(@RequestHeader(value = "Authorization", required = false) String token,
                                   @PathVariable Long eventId, @RequestBody List<TeamScoringService.Rule> rules) {
        requireManageableEvent(token, eventId);
        scoring.save(eventId, rules);
        return Response.success("保存成功");
    }

    @GetMapping("/project-catalog")
    public Response<List<ProjectCatalogItem>> getProjectCatalog() {
        return Response.success(projectCatalogService.listPublicCatalog());
    }

    @GetMapping("/list")
    public Response<List<Contest>> getContestList(@RequestParam(required = false) Long eventId,
            @RequestHeader(value = "Authorization", required = false) String token) {
        if (eventId == null)
            return Response.success(readAccess.visible(token,contestService.findAll(),Contest::getEventId));
        readAccess.require(token,eventId);
        return Response.success(contestService.findByEventId(eventId));
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getContestListWithPage(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        readAccess.requirePage(null,eventId);
        Map<String, Object> result = contestService.findByConditionsWithPage(eventId, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Contest> getContestDetail(@PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String token) {
        Contest contest = contestService.findById(id);
        if (contest != null) readAccess.require(token,contest.getEventId());
        return Response.success(contest);
    }

    @PostMapping("/create")
    public Response<?> createContest(@RequestHeader(value = "Authorization", required = false) String token,
                                     @RequestBody Contest contest) {
        requireManageableEvent(token, contest == null ? null : contest.getEventId());
        contestService.createContest(contest);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateContest(@RequestHeader(value = "Authorization", required = false) String token,
                                     @RequestBody Contest contest) {
        Contest stored = requireStoredContest(token, contest == null ? null : contest.getId());
        if (contest.getEventId() == null) contest.setEventId(stored.getEventId());
        if (!java.util.Objects.equals(stored.getEventId(), contest.getEventId())) {
            throw new IllegalArgumentException("不能将竞赛项目移动到其他赛事");
        }
        contestService.updateContest(contest);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteContest(@RequestHeader(value = "Authorization", required = false) String token,
                                     @PathVariable Long id) {
        requireStoredContest(token, id);
        contestService.deleteContest(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        requireManager(token);
        if (ids == null || ids.isEmpty()) return Response.success("无可删除项目");
        for (Long id : ids) requireStoredContest(token, id);
        contestService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    @PostMapping("/create-batch")
    public Response<?> createBatchContests(@RequestHeader(value = "Authorization", required = false) String token,
                                           @RequestBody List<Contest> contests) {
        requireManager(token);
        if (contests == null || contests.isEmpty()) return Response.success(List.of());
        for (Contest contest : contests) requireManageableEvent(token, contest == null ? null : contest.getEventId());
        List<Contest> savedContests = contestService.createBatch(contests);
        return Response.success(savedContests);
    }
    private User requireManager(String token) {
        User user = authUserResolver.resolve(token);
        if (!ResourceAccessPolicy.isBackoffice(user)) throw new SecurityException("无权修改赛事项目");
        return user;
    }

    private void requireManageableEvent(String token, Long eventId) {
        User user = requireManager(token);
        if (eventId == null) throw new IllegalArgumentException("请选择所属赛事");
        if (!ResourceAccessPolicy.canManageEvent(user, eventService.findById(eventId)))
            throw new SecurityException("无权修改该赛事项目");
    }

    private Contest requireStoredContest(String token, Long id) {
        requireManager(token);
        Contest contest = id == null ? null : contestService.findById(id);
        if (contest == null) throw new IllegalArgumentException("竞赛项目不存在");
        requireManageableEvent(token, contest.getEventId());
        return contest;
    }
}
