package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.utils.Response;
import com.example.signupbackend.utils.JwtUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;

import org.springframework.beans.factory.annotation.Autowired;
import io.jsonwebtoken.Claims;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/event")
public class EventController {
    @Autowired
    private EventService eventService;
    
    @Autowired
    private UserService userService;

    @Autowired
    private JwtUtils jwtUtils;

    @GetMapping("/list")
    public Response<List<Event>> getEventList() {
        List<Event> events = eventService.findApproved();
        return Response.success(events);
    }

    @GetMapping("/list/all")
    public Response<List<Event>> getAllEventList() {
        List<Event> events = eventService.findAll();
        return Response.success(events);
    }

    @GetMapping("/my-events")
    public Response<List<Event>> getMyEvents(@RequestHeader(value = "Authorization", required = false) String token) {
        if (token != null && token.startsWith("Bearer ")) {
            String jwtToken = token.substring(7);
            try {
                Claims claims = jwtUtils.parseToken(jwtToken);
                String username = claims.get("username", String.class);
                User user = userService.findByUsernameOrPhone(username);
                if (user != null) {
                    List<Event> events = eventService.findByOrganizerId(user.getId());
                    return Response.success(events);
                }
            } catch (Exception e) {
                System.out.println("Failed to parse token: " + e.getMessage());
            }
        }
        return Response.success(List.of());
    }
    
    @GetMapping("/organizers")
    public Response<List<User>> getOrganizers() {
        List<User> organizers = userService.findOrganizers();
        return Response.success(organizers);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getEventListWithPage(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String auditStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = eventService.findByConditionsWithPage(status, auditStatus, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Event> getEventDetail(@PathVariable Long id) {
        Event event = eventService.findById(id);
        return Response.success(event);
    }

    @PostMapping("/create")
    public Response<?> createEvent(@RequestBody Event event, @RequestHeader(value = "Authorization", required = false) String token) {
        if (token != null && token.startsWith("Bearer ")) {
            String jwtToken = token.substring(7);
            try {
                Claims claims = jwtUtils.parseToken(jwtToken);
                String username = claims.get("username", String.class);
                User user = userService.findByUsernameOrPhone(username);
                if (user != null) {
                    event.setCreatorId(user.getId());
                    event.setCreatorName(user.getNickname() != null ? user.getNickname() : user.getUsername());
                }
            } catch (Exception e) {
                System.out.println("Failed to parse token: " + e.getMessage());
            }
        }
        eventService.createEvent(event);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateEvent(@RequestBody Event event) {
        eventService.updateEvent(event);
        return Response.success("更新成功");
    }

    @PutMapping("/update-status/{id}")
    public Response<?> updateStatus(@PathVariable Long id, @RequestBody Map<String, String> request) {
        String status = request.get("status");
        eventService.updateStatus(id, status);
        return Response.success("状态更新成功");
    }

    @PutMapping("/audit/{id}")
    public Response<?> auditEvent(@PathVariable Long id, @RequestBody Map<String, String> request) {
        String auditStatus = request.get("auditStatus");
        eventService.updateAuditStatus(id, auditStatus);
        return Response.success("审核操作成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteEvent(@PathVariable Long id) {
        eventService.deleteEvent(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
        eventService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }
}