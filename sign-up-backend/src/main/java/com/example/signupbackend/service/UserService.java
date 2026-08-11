package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface UserService {
    Map<String, Object> login(String username, String password);
    Map<String, Object> getCurrentSession(User currentUser);
    Map<String, Object> register(String nickname, String realName, String phone, String idCard, String gender, LocalDate birthdate, String password);
    Map<String, Object> registerUnitApplicant(Map<String, String> request);
    void sendSmsCode(String phone, String purpose, String clientIp);
    void resetPasswordBySms(String phone, String smsCode, String newPassword);
    User findById(Long id);
    User findByUsernameOrPhone(String username);
    List<User> findAll();
    List<User> findByConditions(String role, Long unitId, String keyword);
    Map<String, Object> findByConditionsWithPage(String role, Long unitId, String keyword, int page, int size);
    Map<String, Object> findByConditionsWithPage(String role, Long unitId, String keyword,
                                                  String username, String nickname, String phone,
                                                  int page, int size);
    void createUser(User user);
    void updateUser(User user);
    void updateUserInfo(User user);
    User updateCurrentUserInfo(User user, User currentUser);
    void changePassword(User currentUser, String oldPassword, String newPassword);
    void resetPassword(Long id, String newPassword);
    void updateRole(Long id, String role);
    void updateUserType(Long id, String userType);
    void deleteUser(Long id);
    
    void deleteBatch(List<Long> ids);
    
    void updateUnitIdToNullByUnitId(Long unitId);
    
    List<User> findOrganizers();
}
