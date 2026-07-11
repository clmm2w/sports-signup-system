package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Contest;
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
    @Autowired
    private ContestService contestService;
    @Autowired
    private ProjectCatalogService projectCatalogService;

    @GetMapping("/project-catalog")
    public Response<List<ProjectCatalogItem>> getProjectCatalog() {
        return Response.success(projectCatalogService.listPublicCatalog());
    }

    @GetMapping("/list")
    public Response<List<Contest>> getContestList(@RequestParam(required = false) Long eventId) {
        List<Contest> contests;
        if (eventId != null) {
            contests = contestService.findByEventId(eventId);
        } else {
            contests = contestService.findAll();
        }
        return Response.success(contests);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getContestListWithPage(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = contestService.findByConditionsWithPage(eventId, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Contest> getContestDetail(@PathVariable Long id) {
        Contest contest = contestService.findById(id);
        return Response.success(contest);
    }

    @PostMapping("/create")
    public Response<?> createContest(@RequestBody Contest contest) {
        contestService.createContest(contest);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateContest(@RequestBody Contest contest) {
        contestService.updateContest(contest);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteContest(@PathVariable Long id) {
        contestService.deleteContest(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        contestService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    @PostMapping("/create-batch")
    public Response<?> createBatchContests(@RequestBody List<Contest> contests) {
        List<Contest> savedContests = contestService.createBatch(contests);
        return Response.success(savedContests);
    }
}
