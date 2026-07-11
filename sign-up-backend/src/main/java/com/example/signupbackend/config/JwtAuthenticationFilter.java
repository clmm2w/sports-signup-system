package com.example.signupbackend.config;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.utils.JwtUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private UserMapper userMapper;

    private static final List<String> WHITE_LIST = List.of(
            "/api/user/login",
            "/api/user/register",
            "/api/user/register-unit-applicant"
    );

    private static final List<String> PUBLIC_GET_EXACT_PATHS = List.of(
            "/api/event/list",
            "/api/contest/project-catalog",
            "/api/contest/list",
            "/api/contest-group/list",
            "/api/contest-group-item/list",
            "/api/unit/search",
            "/api/badges/verify"
    );

    private static final List<String> PUBLIC_GET_PREFIX_PATHS = List.of(
            "/api/event/detail/",
            "/api/contest/detail/",
            "/api/contest-group/detail/",
            "/api/unit/detail/"
    );

    private static final List<String> EXTERNAL_TOKEN_PATHS = List.of(
            "/api/event/organizer/active-approved"
    );

    private static final List<String> EXTERNAL_TOKEN_PREFIX_PATHS = List.of(
            "/api/signup/brief-info/"
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String path = request.getRequestURI();

        for (String whitePath : WHITE_LIST) {
            if (path.equals(whitePath) || path.startsWith(whitePath + "/")) {
                filterChain.doFilter(request, response);
                return;
            }
        }

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        if (isExternalTokenPath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        if ("GET".equalsIgnoreCase(request.getMethod()) && isPublicGetPath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            writeUnauthorized(response);
            return;
        }

        String token = authHeader.substring(7);

        try {
            if (!jwtUtils.validateToken(token)) {
                writeUnauthorized(response);
                return;
            }

            String username = (String) jwtUtils.parseToken(token).get("username");
            User user = userMapper.findByUsernameOrPhone(username);

            if (user == null || user.getEnabled() == null || user.getEnabled() == 0) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":403,\"message\":\"账号已被禁用\",\"data\":null}");
                return;
            }

            filterChain.doFilter(request, response);

        } catch (Exception e) {
            writeUnauthorized(response);
        }
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":401,\"message\":\"请先登录\",\"data\":null}");
    }

    private boolean isPublicGetPath(String path) {
        if (PUBLIC_GET_EXACT_PATHS.contains(path)) {
            return true;
        }
        for (String publicPath : PUBLIC_GET_PREFIX_PATHS) {
            if (path.startsWith(publicPath)) {
                return true;
            }
        }
        return isPublicOrderBookPath(path);
    }

    private boolean isExternalTokenPath(String path) {
        if (EXTERNAL_TOKEN_PATHS.contains(path)) {
            return true;
        }
        for (String tokenPath : EXTERNAL_TOKEN_PREFIX_PATHS) {
            if (path.startsWith(tokenPath)) {
                return true;
            }
        }
        return false;
    }

    private boolean isPublicOrderBookPath(String path) {
        return path.matches("^/api/event/\\d+/(order-book(/export)?|regulation)$");
    }
}
