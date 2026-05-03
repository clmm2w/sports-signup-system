package com.example.signupbackend.controller;

import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.service.ContestGroupService;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/contest-group")
public class ContestGroupController {
    @Autowired
    private ContestGroupService contestGroupService;

    @GetMapping("/list")
    public Response<List<ContestGroup>> getContestGroupList(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long contestId) {
        List<ContestGroup> groups;
        if (eventId != null) {
            groups = contestGroupService.findByEventId(eventId);
        } else if (contestId != null) {
            groups = contestGroupService.findByContestId(contestId);
        } else {
            groups = contestGroupService.findAll();
        }
        return Response.success(groups);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getContestGroupListWithPage(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long contestId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = contestGroupService.findByConditionsWithPage(eventId, contestId, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<ContestGroup> getContestGroupDetail(@PathVariable Long id) {
        ContestGroup group = contestGroupService.findById(id);
        return Response.success(group);
    }

    @PostMapping("/create")
    public Response<?> createContestGroup(@RequestBody ContestGroup contestGroup) {
        contestGroupService.createContestGroup(contestGroup);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateContestGroup(@RequestBody ContestGroup contestGroup) {
        contestGroupService.updateContestGroup(contestGroup);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteContestGroup(@PathVariable Long id) {
        contestGroupService.deleteContestGroup(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        contestGroupService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    @PostMapping("/create-batch")
    public Response<?> createBatchContestGroups(@RequestBody List<ContestGroup> contestGroups) {
        List<ContestGroup> savedGroups = contestGroupService.createBatch(contestGroups);
        return Response.success(savedGroups);
    }
}