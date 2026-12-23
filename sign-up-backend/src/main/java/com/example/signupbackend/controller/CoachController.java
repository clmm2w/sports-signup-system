package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Coach;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.CoachService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/coach")
public class CoachController {
    @Autowired
    private CoachService coachService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @GetMapping("/list")
    public Response<List<Coach>> getCoachList(@RequestHeader(value = "Authorization", required = false) String token,
                                              @RequestParam(required = false) Long unitId,
                                              @RequestParam(required = false) String role) {
        User currentUser = requireLogin(token);
        Long scopedUnitId = resolveReadableUnitId(currentUser, unitId);
        List<Coach> coaches;
        if (scopedUnitId != null && role != null && !role.isEmpty()) {
            coaches = coachService.findByUnitIdAndRole(scopedUnitId, role);
        } else if (scopedUnitId != null) {
            coaches = coachService.findByUnitId(scopedUnitId);
        } else {
            coaches = coachService.findAll();
        }
        return Response.success(coaches);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getCoachListWithPage(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        User currentUser = requireLogin(token);
        Long scopedUnitId = resolveReadableUnitId(currentUser, unitId);
        Map<String, Object> result = coachService.findByConditionsWithPage(scopedUnitId, role, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Coach> getCoachDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                          @PathVariable Long id) {
        User currentUser = requireLogin(token);
        Coach coach = coachService.findById(id);
        requireReadableUnit(currentUser, coach == null ? null : coach.getUnitId());
        return Response.success(coach);
    }

    @PostMapping("/create")
    public Response<?> createCoach(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody Coach coach) {
        User currentUser = requireLogin(token);
        requireWritableUnit(currentUser, coach == null ? null : coach.getUnitId());
        Coach createdCoach = coachService.createCoach(coach);
        return Response.success(createdCoach);
    }

    @PutMapping("/update")
    public Response<?> updateCoach(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody Coach coach) {
        User currentUser = requireLogin(token);
        Coach stored = coach == null || coach.getId() == null ? null : coachService.findById(coach.getId());
        if (stored == null) throw new IllegalArgumentException("教练/工作人员不存在");
        requireWritableUnit(currentUser, stored.getUnitId());
        if (!java.util.Objects.equals(stored.getUnitId(), coach.getUnitId()))
            throw new IllegalArgumentException("不能将教练/工作人员移动到其他单位");
        coachService.updateCoach(coach);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteCoach(@RequestHeader(value = "Authorization", required = false) String token,
                                   @PathVariable Long id) {
        User currentUser = requireLogin(token);
        Coach coach = coachService.findById(id);
        requireWritableUnit(currentUser, coach == null ? null : coach.getUnitId());
        coachService.deleteCoach(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        User currentUser = requireLogin(token);
        for (Long id : ids) {
            Coach coach = coachService.findById(id);
            requireWritableUnit(currentUser, coach == null ? null : coach.getUnitId());
        }
        coachService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    private User requireLogin(String token) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        return currentUser;
    }

    private Long resolveReadableUnitId(User currentUser, Long requestedUnitId) {
        if (canReadAllUnits(currentUser)) {
            return requestedUnitId;
        }
        requireUnitAdmin(currentUser);
        Long ownUnitId = currentUser.getUnitId();
        if (requestedUnitId != null && !ownUnitId.equals(requestedUnitId)) {
            throw new SecurityException("无权查看其他单位教练/工作人员");
        }
        return ownUnitId;
    }

    private void requireReadableUnit(User currentUser, Long unitId) {
        if (canReadAllUnits(currentUser)) {
            return;
        }
        requireUnitAdmin(currentUser);
        if (unitId == null || currentUser.getUnitId() == null || !currentUser.getUnitId().equals(unitId)) {
            throw new SecurityException("无权查看该教练/工作人员");
        }
    }

    private void requireWritableUnit(User currentUser, Long unitId) {
        if ("admin".equals(currentUser.getRole()) || "organizer".equals(currentUser.getRole())) {
            return;
        }
        requireUnitAdmin(currentUser);
        if (unitId == null || currentUser.getUnitId() == null || !currentUser.getUnitId().equals(unitId)) {
            throw new SecurityException("无权维护其他单位教练/工作人员");
        }
    }

    private boolean canReadAllUnits(User currentUser) {
        return "admin".equals(currentUser.getRole()) || "organizer".equals(currentUser.getRole());
    }

    private void requireUnitAdmin(User currentUser) {
        if (!"user".equals(currentUser.getRole())
                || currentUser.getUnitId() == null
                || (currentUser.getUserType() != null && !"unit_admin".equals(currentUser.getUserType()))) {
            throw new SecurityException("无权访问单位教练/工作人员管理");
        }
    }
}
