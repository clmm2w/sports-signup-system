package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.UnitService;
import com.example.signupbackend.utils.AuthUserResolver;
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
    @Autowired
    private AuthUserResolver authUserResolver;

    @GetMapping("/list")
    public Response<List<Unit>> getUnitList() {
        List<Unit> units = unitService.findAll();
        return Response.success(units);
    }

    @GetMapping("/search")
    public Response<List<Unit>> searchUnits(@RequestParam(required = false) String keyword) {
        return Response.success(unitService.findByConditions(null, null, keyword));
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
    public Response<?> createUnit(@RequestHeader(value = "Authorization", required = false) String token,
                                  @RequestBody Unit unit) {
        requireAdmin(token);
        unitService.createUnit(unit);
        return Response.success(unit);
    }

    @PutMapping("/update")
    public Response<?> updateUnit(@RequestHeader(value = "Authorization", required = false) String token,
                                  @RequestBody Unit unit) {
        requireAdminOrOwnUnitAdmin(token, unit == null ? null : unit.getId());
        unitService.updateUnit(unit);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteUnit(@RequestHeader(value = "Authorization", required = false) String token,
                                  @PathVariable Long id) {
        requireAdmin(token);
        unitService.deleteUnit(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        requireAdmin(token);
        unitService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    private User requireLogin(String token) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        return currentUser;
    }

    private User requireAdmin(String token) {
        User currentUser = requireLogin(token);
        if (!"admin".equals(currentUser.getRole())) {
            throw new SecurityException("无权操作单位管理");
        }
        return currentUser;
    }

    private User requireAdminOrOwnUnitAdmin(String token, Long unitId) {
        User currentUser = requireLogin(token);
        if ("admin".equals(currentUser.getRole())) {
            return currentUser;
        }
        if ("user".equals(currentUser.getRole())
                && (currentUser.getUserType() == null || "unit_admin".equals(currentUser.getUserType()))
                && currentUser.getUnitId() != null
                && currentUser.getUnitId().equals(unitId)) {
            return currentUser;
        }
        throw new SecurityException("无权修改该单位");
    }
}
