package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.service.UnitService;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/unit")
public class UnitController {
    @Autowired
    private UnitService unitService;

    @GetMapping("/list")
    public Response<List<Unit>> getUnitList() {
        List<Unit> units = unitService.findAll();
        return Response.success(units);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getUnitListWithPage(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = unitService.findByConditionsWithPage(type, area, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Unit> getUnitDetail(@PathVariable Long id) {
        Unit unit = unitService.findById(id);
        return Response.success(unit);
    }

    @PostMapping("/create")
    public Response<?> createUnit(@RequestBody Unit unit) {
        unitService.createUnit(unit);
        return Response.success(unit);
    }

    @PutMapping("/update")
    public Response<?> updateUnit(@RequestBody Unit unit) {
        unitService.updateUnit(unit);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteUnit(@PathVariable Long id) {
        unitService.deleteUnit(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        unitService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }
}
