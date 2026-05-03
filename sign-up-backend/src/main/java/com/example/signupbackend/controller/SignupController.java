package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.utils.Response;
import com.example.signupbackend.utils.JwtUtils;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import io.jsonwebtoken.Claims;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/signup")
public class SignupController {
    @Autowired
    private SignupService signupService;

    @Autowired
    private UserService userService;

    @Autowired
    private JwtUtils jwtUtils;

    @PostMapping("/create")
    public Response<?> createSignup(@RequestBody Signup signup) {
        signupService.createSignup(signup);
        return Response.success(signup);
    }

    @PutMapping("/update")
    public Response<?> updateSignup(@RequestBody Signup signup) {
        signupService.updateSignup(signup);
        return Response.success("更新成功");
    }

    @GetMapping("/detail/{id}")
    public Response<Signup> getSignupDetail(@PathVariable Long id) {
        Signup signup = signupService.getSignupById(id);
        return Response.success(signup);
    }

    @GetMapping("/event/{eventId}")
    public Response<List<Signup>> getSignupsByEventId(@PathVariable Long eventId) {
        List<Signup> signups = signupService.getSignupsByEventId(eventId);
        return Response.success(signups);
    }

    @GetMapping("/unit/{unitId}")
    public Response<List<Signup>> getSignupsByUnitId(@PathVariable Long unitId) {
        List<Signup> signups = signupService.getSignupsByUnitId(unitId);
        return Response.success(signups);
    }

    @GetMapping("/user/{userId}")
    public Response<List<Signup>> getSignupsByUserId(@PathVariable Long userId) {
        List<Signup> signups = signupService.getSignupsByUserId(userId);
        return Response.success(signups);
    }

    @GetMapping("/list")
    public Response<List<Signup>> getSignupList() {
        List<Signup> signups = signupService.findAll();
        return Response.success(signups);
    }

    @GetMapping("/my-signups")
    public Response<List<Signup>> getMySignups(@RequestHeader(value = "Authorization", required = false) String token) {
        if (token != null && token.startsWith("Bearer ")) {
            String jwtToken = token.substring(7);
            try {
                Claims claims = jwtUtils.parseToken(jwtToken);
                String username = claims.get("username", String.class);
                User user = userService.findByUsernameOrPhone(username);
                if (user != null) {
                    List<Signup> signups = signupService.findByEventCreatorId(user.getId());
                    return Response.success(signups);
                }
            } catch (Exception e) {
                System.out.println("Failed to parse token: " + e.getMessage());
            }
        }
        return Response.success(List.of());
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getSignupListWithPage(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = signupService.findByConditionsWithPage(eventId, unitId, status, page, size);
        return Response.success(result);
    }

    @PutMapping("/update-status/{id}")
    public Response<?> updateStatus(@PathVariable Long id, @RequestBody Map<String, String> request) {
        String status = request.get("status");
        signupService.updateStatus(id, status);
        return Response.success("状态更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteSignup(@PathVariable Long id) {
        signupService.deleteSignup(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        signupService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    @PutMapping("/approve-batch")
    public Response<?> approveBatch(@RequestBody List<Long> ids) {
        signupService.approveBatch(ids);
        return Response.success("批量审核通过成功");
    }

    @PutMapping("/reject-batch")
    public Response<?> rejectBatch(@RequestBody List<Long> ids) {
        signupService.rejectBatch(ids);
        return Response.success("批量审核拒绝成功");
    }

    @PutMapping("/audit/{id}")
    public Response<?> auditSignup(@PathVariable Long id, @RequestBody Map<String, String> request) {
        String status = request.get("status");
        signupService.updateStatus(id, status);
        return Response.success("审核成功");
    }
    
    @GetMapping("/full-info/{eventId}")
    public Response<List<SignupFullInfoVO>> getFullInfosByEventId(@PathVariable Long eventId) {
        List<SignupFullInfoVO> infos = signupService.getFullInfosByEventId(eventId);
        return Response.success(infos);
    }
}
