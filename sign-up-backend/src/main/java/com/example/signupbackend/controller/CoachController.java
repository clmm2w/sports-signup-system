package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Coach;
import com.example.signupbackend.service.CoachService;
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

    @GetMapping("/list")
    public Response<List<Coach>> getCoachList(@RequestParam(required = false) Long unitId, @RequestParam(required = false) String role) {
        List<Coach> coaches;
        if (unitId != null && role != null && !role.isEmpty()) {
            coaches = coachService.findByUnitIdAndRole(unitId, role);
        } else if (unitId != null) {
            coaches = coachService.findByUnitId(unitId);
        } else {
            coaches = coachService.findAll();
        }
        return Response.success(coaches);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getCoachListWithPage(
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = coachService.findByConditionsWithPage(unitId, role, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Coach> getCoachDetail(@PathVariable Long id) {
        Coach coach = coachService.findById(id);
        return Response.success(coach);
    }

    @PostMapping("/create")
    public Response<?> createCoach(@RequestBody Coach coach) {
        Coach createdCoach = coachService.createCoach(coach);
        return Response.success(createdCoach);
    }

    @PutMapping("/update")
    public Response<?> updateCoach(@RequestBody Coach coach) {
        coachService.updateCoach(coach);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteCoach(@PathVariable Long id) {
        coachService.deleteCoach(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        coachService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }
}
