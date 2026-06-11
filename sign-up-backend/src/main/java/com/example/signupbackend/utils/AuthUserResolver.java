package com.example.signupbackend.utils;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.UserService;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class AuthUserResolver {
    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private UserService userService;

    public User resolve(String token) {
        if (token == null || !token.startsWith("Bearer ")) {
            return null;
        }
        try {
            Claims claims = jwtUtils.parseToken(token.substring(7));
            String username = claims.get("username", String.class);
            if (username == null || username.isBlank()) {
                return null;
            }
            return userService.findByUsernameOrPhone(username);
        } catch (Exception e) {
            System.out.println("Failed to parse token: " + e.getMessage());
            return null;
        }
    }
}
