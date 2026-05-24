package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.service.UserService;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class UserServiceImpl implements UserService {
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private UnitMapper unitMapper;

    @Override
    public Map<String, Object> login(String username, String password) {
        System.out.println("Login attempt with username: " + username + ", password: " + password);
        User user = userMapper.findByUsernameOrPhone(username);
        System.out.println("User found: " + (user != null ? user.getUsername() : "null"));
        if (user != null) {
            System.out.println("Stored password: " + user.getPassword());
            System.out.println("Password matches: " + password.equals(user.getPassword()));
        }

        Map<String, Object> result = new HashMap<>();

        if (user == null) {
            result.put("error", "INVALID_CREDENTIALS");
            return result;
        }

        if (!password.equals(user.getPassword())) {
            result.put("error", "INVALID_CREDENTIALS");
            return result;
        }

        if (user.getEnabled() == null || user.getEnabled() == 0) {
            System.out.println("User account is disabled: " + username);
            result.put("error", "ACCOUNT_DISABLED");
            return result;
        }

        result.put("user", user);

        if (user.getUnitId() != null) {
            Unit unit = unitMapper.findById(user.getUnitId());
            result.put("unit", unit);
        }

        result.put("error", null);
        return result;
    }

    @Override
    public Map<String, Object> register(String nickname, String phone, String password) {
        Map<String, Object> result = new HashMap<>();
        
        if (phone == null || phone.isEmpty()) {
            result.put("error", "PHONE_EMPTY");
            return result;
        }
        
        if (password == null || password.length() < 6) {
            result.put("error", "PASSWORD_TOO_SHORT");
            return result;
        }
        
        User existingUser = userMapper.findByUsernameOrPhone(phone);
        if (existingUser != null) {
            result.put("error", "PHONE_EXISTS");
            return result;
        }
        
        User user = new User();
        user.setUsername(phone);
        user.setPhone(phone);
        user.setPassword(password);
        user.setNickname(nickname != null ? nickname : phone);
        user.setRole("user");
        user.setEnabled(1);
        
        userMapper.insert(user);
        result.put("user", user);
        result.put("error", null);
        return result;
    }

    @Override
    public User findById(Long id) {
        return userMapper.findById(id);
    }

    @Override
    public User findByUsernameOrPhone(String username) {
        return userMapper.findByUsernameOrPhone(username);
    }

    @Override
    public List<User> findAll() {
        return userMapper.findAll();
    }

    @Override
    public List<User> findByConditions(String role, Long unitId, String keyword) {
        return userMapper.findByConditions(role, unitId, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(String role, Long unitId, String keyword, int page, int size) {
        int offset = (page - 1) * size;
        List<User> users = userMapper.findByConditionsWithPage(role, unitId, keyword, offset, size);
        int total = userMapper.countByConditions(role, unitId, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", users);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createUser(User user) {
        userMapper.insert(user);
    }

    @Override
    public void updateUser(User user) {
        userMapper.update(user);
    }

    @Override
    public void updateUserInfo(User user) {
        userMapper.updateWithoutPassword(user);
    }

    @Override
    public void resetPassword(Long id, String newPassword) {
        userMapper.updatePassword(id, newPassword);
    }

    @Override
    public void updateRole(Long id, String role) {
        userMapper.updateRole(id, role);
    }

    @Override
    public void deleteUser(Long id) {
        userMapper.delete(id);
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        userMapper.deleteBatch(ids);
    }
    
    @Override
    public void updateUnitIdToNullByUnitId(Long unitId) {
        userMapper.updateUnitIdToNullByUnitId(unitId);
    }
    
    @Override
    public List<User> findOrganizers() {
        return userMapper.findByRole("organizer");
    }
}
