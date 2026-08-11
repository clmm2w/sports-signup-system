package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;

import java.util.List;

public interface UnitBindingService {
    List<UserUnitBinding> findMyBindings(User currentUser);
    UserUnitBinding findActiveBinding(User currentUser);
    UserUnitBinding select(Long id, User currentUser);
    void unbind(Long id, String reason, User currentUser);
}
