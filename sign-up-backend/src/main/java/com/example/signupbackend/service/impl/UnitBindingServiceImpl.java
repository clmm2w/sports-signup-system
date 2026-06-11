package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.UnitBindingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class UnitBindingServiceImpl implements UnitBindingService {
    @Autowired
    private UserUnitBindingMapper bindingMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private AthleteMapper athleteMapper;

    @Override
    public List<UserUnitBinding> findMyBindings(User currentUser) {
        requireLogin(currentUser);
        return bindingMapper.findByUserId(currentUser.getId());
    }

    @Override
    public UserUnitBinding findActiveBinding(User currentUser) {
        requireLogin(currentUser);
        return bindingMapper.findActiveByUserId(currentUser.getId());
    }

    @Override
    @Transactional
    public void unbind(Long id, String reason, User currentUser) {
        requireLogin(currentUser);
        UserUnitBinding binding = bindingMapper.findById(id);
        if (binding == null || !Objects.equals(binding.getUserId(), currentUser.getId())) {
            throw new IllegalArgumentException("单位绑定不存在");
        }
        if (!"active".equals(binding.getStatus())) {
            throw new IllegalArgumentException("只能解绑当前生效的单位");
        }
        bindingMapper.unbindById(id, blankToDefault(reason, "用户主动解绑"));
        if (Objects.equals(currentUser.getUnitId(), binding.getUnitId())) {
            userMapper.updateUnitId(currentUser.getId(), null);
        }
        if (binding.getAthleteId() != null) {
            athleteMapper.delete(binding.getAthleteId());
        }
    }

    private void requireLogin(User currentUser) {
        if (currentUser == null || currentUser.getId() == null) {
            throw new IllegalArgumentException("请先登录");
        }
    }

    private String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}
