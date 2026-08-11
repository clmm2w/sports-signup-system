package com.example.signupbackend.utils;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.UserService;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

@Component
public class AuthUserResolver {
    public static final String AUTHENTICATED_USER_ATTRIBUTE =
            AuthUserResolver.class.getName() + ".authenticatedUser";

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private UserService userService;

    public User resolve(String token) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            Object authenticatedUser = attributes.getAttribute(
                    AUTHENTICATED_USER_ATTRIBUTE,
                    RequestAttributes.SCOPE_REQUEST
            );
            if (authenticatedUser instanceof User user) {
                return user;
            }
        }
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
