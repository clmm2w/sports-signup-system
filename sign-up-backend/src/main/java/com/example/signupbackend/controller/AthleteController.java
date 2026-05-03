package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/athlete")
public class AthleteController {
    @Autowired
    private AthleteService athleteService;

    @GetMapping("/list")
    public Response<List<Athlete>> getAthleteList(@RequestParam(required = false) Long unitId) {
        List<Athlete> athletes;
        if (unitId != null) {
            athletes = athleteService.findByUnitId(unitId);
        } else {
            athletes = athleteService.findAll();
        }
        return Response.success(athletes);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getAthleteListWithPage(
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = athleteService.findByConditionsWithPage(unitId, gender, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Athlete> getAthleteDetail(@PathVariable Long id) {
        Athlete athlete = athleteService.findById(id);
        return Response.success(athlete);
    }

    @PostMapping("/create")
    public Response<?> createAthlete(@RequestBody Athlete athlete) {
        athleteService.createAthlete(athlete);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateAthlete(@RequestBody Athlete athlete) {
        athleteService.updateAthlete(athlete);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteAthlete(@PathVariable Long id) {
        athleteService.deleteAthlete(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        athleteService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    @PostMapping("/batch-create")
    public Response<?> batchCreate(@RequestBody List<Athlete> athletes) {
        athleteService.batchCreate(athletes);
        return Response.success("批量创建成功");
    }
}
