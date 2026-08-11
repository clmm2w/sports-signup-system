package com.example.signupbackend.controller;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.utils.AuthUserResolver;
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
import org.springframework.web.bind.annotation.RequestHeader;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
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
    @Autowired
    private AuthUserResolver authUserResolver;

    @PostMapping("/login")
    public Response<?> login(@RequestBody Map<String, String> request) {
        String username = request.get("username");
        String password = request.get("password");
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

    @GetMapping("/me")
    public Response<?> getCurrentUser(@RequestHeader(value = "Authorization", required = false) String token) {
        User currentUser = authUserResolver.resolve(token);
        Map<String, Object> result = userService.getCurrentSession(currentUser);
        String error = (String) result.get("error");
        if (error != null) {
            if (error.equals("ACCOUNT_DISABLED")) {
                return Response.error(403, "您的账号已被封禁，请咨询管理员");
            }
            return Response.error(401, "请先登录");
        }

        Map<String, Object> data = new HashMap<>();
        data.put("user", result.get("user"));
        data.put("unit", result.get("unit"));
        return Response.success(data);
    }

    @PostMapping("/register")
    public Response<?> register(@RequestBody Map<String, String> request) {
        String nickname = request.get("nickname");
        String realName = request.get("realName");
        String phone = request.get("phone");
        String idCard = request.get("idCard");
        String gender = request.get("gender");
        LocalDate birthdate = parseBirthdate(request.get("birthdate"));
        String password = request.get("password");
        
        Map<String, Object> result = userService.register(nickname, realName, phone, idCard, gender, birthdate, password);
        String error = (String) result.get("error");
        
        if (error != null) {
            switch (error) {
                case "PHONE_EMPTY":
                    return Response.error(400, "手机号不能为空");
                case "REAL_NAME_EMPTY":
                    return Response.error(400, "真实姓名不能为空");
                case "ID_CARD_INVALID":
                    return Response.error(400, (String) result.getOrDefault("message", "身份证号不正确"));
                case "GENDER_EMPTY":
                    return Response.error(400, "请选择性别");
                case "BIRTHDATE_EMPTY":
                    return Response.error(400, "请填写出生日期");
                case "BIRTHDATE_MISMATCH":
                    return Response.error(400, "出生日期与身份证号不一致");
                case "PASSWORD_TOO_SHORT":
                    return Response.error(400, "密码长度不能少于6位");
                case "PHONE_EXISTS":
                    return Response.error(400, "该手机号已被注册");
                case "ID_CARD_EXISTS":
                    return Response.error(400, "该身份证号已被注册");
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

    private LocalDate parseBirthdate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("出生日期格式不正确");
        }
    }

    @PostMapping("/register-unit-applicant")
    public Response<?> registerUnitApplicant(@RequestBody Map<String, String> request) {
        Map<String, Object> result = userService.registerUnitApplicant(request);
        String error = (String) result.get("error");

        if (error != null) {
            switch (error) {
                case "REAL_NAME_EMPTY":
                    return Response.error(400, "负责人姓名不能为空");
                case "PHONE_EMPTY":
                    return Response.error(400, "手机号不能为空");
                case "PHONE_INVALID":
                    return Response.error(400, "请输入正确的手机号格式");
                case "SMS_CODE_REQUIRED":
                    return Response.error(400, "请输入短信验证码");
                case "SMS_CODE_INVALID":
                    return Response.error(400, "验证码错误或已过期");
                case "PASSWORD_TOO_SHORT":
                    return Response.error(400, "密码长度不能少于6位");
                case "UNIT_NAME_EMPTY":
                    return Response.error(400, "单位名称不能为空");
                case "CONTACT_PERSON_EMPTY":
                    return Response.error(400, "联系人不能为空");
                case "CONTACT_PHONE_EMPTY":
                    return Response.error(400, "联系电话不能为空");
                case "PHONE_EXISTS":
                    return Response.error(400, "该手机号已被注册");
                case "UNIT_EXISTS":
                    return Response.error(400, "该单位已存在，请直接登录或联系管理员");
                default:
                    return Response.error(500, "单位注册申请提交失败");
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("user", result.get("user"));
        data.put("unit", result.get("unit"));
        data.put("unitCreateRequest", result.get("unitCreateRequest"));
        data.put("status", "approved");
        return Response.success(data);
    }

    @PostMapping("/sms/send-code")
    public Response<?> sendSmsCode(@RequestBody Map<String, String> request,
                                   HttpServletRequest httpRequest) {
        String phone = request == null ? null : request.get("phone");
        String purpose = request == null ? null : request.get("purpose");
        userService.sendSmsCode(phone, purpose, httpRequest.getRemoteAddr());
        return Response.success();
    }

    @PostMapping("/reset-password-by-sms")
    public Response<?> resetPasswordBySms(@RequestBody Map<String, String> request) {
        String phone = request == null ? null : request.get("phone");
        String smsCode = request == null ? null : request.get("smsCode");
        String newPassword = request == null ? null : request.get("newPassword");
        userService.resetPasswordBySms(phone, smsCode, newPassword);
        return Response.success("密码重置成功");
    }

    @PutMapping("/profile")
    public Response<User> updateProfile(@RequestHeader(value = "Authorization", required = false) String token,
                                        @RequestBody User user) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(userService.updateCurrentUserInfo(user, currentUser));
    }

    @PutMapping("/change-password")
    public Response<?> changePassword(@RequestHeader(value = "Authorization", required = false) String token,
                                      @RequestBody Map<String, String> request) {
        User currentUser = authUserResolver.resolve(token);
        userService.changePassword(currentUser, request.get("oldPassword"), request.get("newPassword"));
        return Response.success("密码修改成功");
    }

    @GetMapping("/list")
    public Response<List<User>> getUserList(@RequestHeader(value = "Authorization", required = false) String token) {
        requireAdmin(token);
        List<User> users = userService.findAll();
        return Response.success(users);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getUserListWithPage(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String nickname,
            @RequestParam(required = false) String phone,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        requireAdmin(token);
        Map<String, Object> result = userService.findByConditionsWithPage(
                role, unitId, keyword, username, nickname, phone, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<User> getUserDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                        @PathVariable Long id) {
        requireAdmin(token);
        User user = userService.findById(id);
        return Response.success(user);
    }

    @PostMapping("/create")
    public Response<?> createUser(@RequestHeader(value = "Authorization", required = false) String token,
                                  @RequestBody User user) {
        requireAdmin(token);
        userService.createUser(user);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateUser(@RequestHeader(value = "Authorization", required = false) String token,
                                  @RequestBody User user) {
        requireAdmin(token);
        userService.updateUser(user);
        return Response.success("更新成功");
    }

    @PutMapping("/update-info")
    public Response<?> updateUserInfo(@RequestHeader(value = "Authorization", required = false) String token,
                                      @RequestBody User user) {
        requireAdmin(token);
        userService.updateUserInfo(user);
        return Response.success("更新成功");
    }

    @PutMapping("/reset-password/{id}")
    public Response<?> resetPassword(@RequestHeader(value = "Authorization", required = false) String token,
                                     @PathVariable Long id,
                                     @RequestBody Map<String, String> request) {
        requireAdmin(token);
        String newPassword = request.get("password");
        userService.resetPassword(id, newPassword);
        return Response.success("密码重置成功");
    }

    @PutMapping("/update-role/{id}")
    public Response<?> updateRole(@RequestHeader(value = "Authorization", required = false) String token,
                                  @PathVariable Long id,
                                  @RequestBody Map<String, String> request) {
        requireAdmin(token);
        String role = request.get("role");
        userService.updateRole(id, role);
        return Response.success("角色更新成功");
    }

    @PutMapping("/update-user-type/{id}")
    public Response<?> updateUserType(@RequestHeader(value = "Authorization", required = false) String token,
                                      @PathVariable Long id,
                                      @RequestBody Map<String, String> request) {
        requireAdmin(token);
        String userType = request.get("userType");
        userService.updateUserType(id, userType);
        return Response.success("用户类型更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteUser(@RequestHeader(value = "Authorization", required = false) String token,
                                  @PathVariable Long id) {
        requireAdmin(token);
        userService.deleteUser(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        requireAdmin(token);
        userService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    private User requireAdmin(String token) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        if (!"admin".equals(currentUser.getRole())) {
            throw new SecurityException("无权操作用户管理");
        }
        return currentUser;
    }
}
