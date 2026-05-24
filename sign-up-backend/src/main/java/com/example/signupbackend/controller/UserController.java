package com.example.signupbackend.controller;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.utils.JwtUtils;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

@RestController
@RequestMapping("/user")
public class UserController {
    @Autowired
    private UserService userService;
    @Autowired
    private JwtUtils jwtUtils;

    @PostMapping("/login")
    public Response<?> login(@RequestBody Map<String, String> request) {
        String username = request.get("username");
        String password = request.get("password");
        System.out.println("Login request received: username=" + username + ", password=" + password);
        Map<String, Object> result = userService.login(username, password);
        
        String error = (String) result.get("error");
        
        if (error != null) {
            if (error.equals("ACCOUNT_DISABLED")) {
                return Response.error(403, "您的账号已被封禁，请咨询管理员");
            } else {
                return Response.error(401, "账号或密码错误");
            }
        }
        
        User user = (User) result.get("user");
        String token = jwtUtils.generateToken(user.getUsername(), user.getRole());
        Map<String, Object> data = new HashMap<>();
        data.put("token", token);
        data.put("user", user);
        data.put("unit", result.get("unit"));
        return Response.success(data);
    }

    @PostMapping("/register")
    public Response<?> register(@RequestBody Map<String, String> request) {
        String nickname = request.get("nickname");
        String phone = request.get("phone");
        String password = request.get("password");
        
        System.out.println("Register request received: nickname=" + nickname + ", phone=" + phone);
        
        Map<String, Object> result = userService.register(nickname, phone, password);
        String error = (String) result.get("error");
        
        if (error != null) {
            switch (error) {
                case "PHONE_EMPTY":
                    return Response.error(400, "手机号不能为空");
                case "PASSWORD_TOO_SHORT":
                    return Response.error(400, "密码长度不能少于6位");
                case "PHONE_EXISTS":
                    return Response.error(400, "该手机号已被注册");
                default:
                    return Response.error(500, "注册失败");
            }
        }
        
        User user = (User) result.get("user");
        String token = jwtUtils.generateToken(user.getUsername(), user.getRole());
        Map<String, Object> data = new HashMap<>();
        data.put("token", token);
        data.put("user", user);
        return Response.success(data);
    }

    @GetMapping("/list")
    public Response<List<User>> getUserList() {
        List<User> users = userService.findAll();
        return Response.success(users);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getUserListWithPage(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = userService.findByConditionsWithPage(role, unitId, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<User> getUserDetail(@PathVariable Long id) {
        User user = userService.findById(id);
        return Response.success(user);
    }

    @PostMapping("/create")
    public Response<?> createUser(@RequestBody User user) {
        userService.createUser(user);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateUser(@RequestBody User user) {
        userService.updateUser(user);
        return Response.success("更新成功");
    }

    @PutMapping("/update-info")
    public Response<?> updateUserInfo(@RequestBody User user) {
        userService.updateUserInfo(user);
        return Response.success("更新成功");
    }

    @PutMapping("/reset-password/{id}")
    public Response<?> resetPassword(@PathVariable Long id, @RequestBody Map<String, String> request) {
        String newPassword = request.get("password");
        userService.resetPassword(id, newPassword);
        return Response.success("密码重置成功");
    }

    @PutMapping("/update-role/{id}")
    public Response<?> updateRole(@PathVariable Long id, @RequestBody Map<String, String> request) {
        String role = request.get("role");
        userService.updateRole(id, role);
        return Response.success("角色更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteUser(@PathVariable Long id) {
        userService.deleteUser(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        userService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }
}
