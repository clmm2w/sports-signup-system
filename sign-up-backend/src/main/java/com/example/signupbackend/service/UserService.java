package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import java.util.List;
import java.util.Map;

public interface UserService {
    Map<String, Object> login(String username, String password);
    Map<String, Object> register(String nickname, String phone, String password);
    User findById(Long id);
    User findByUsernameOrPhone(String username);
    List<User> findAll();
    List<User> findByConditions(String role, Long unitId, String keyword);
    Map<String, Object> findByConditionsWithPage(String role, Long unitId, String keyword, int page, int size);
    void createUser(User user);
    void updateUser(User user);
    void updateUserInfo(User user);
    void resetPassword(Long id, String newPassword);
    void updateRole(Long id, String role);
    void deleteUser(Long id);
    
    void deleteBatch(List<Long> ids);
    
    void updateUnitIdToNullByUnitId(Long unitId);
    
    List<User> findOrganizers();
}