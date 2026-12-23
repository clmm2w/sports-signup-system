package com.example.signupbackend.controller;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.service.*;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/signup-detail")
public class SignupDetailController {
    @Autowired
    private SignupDetailService signupDetailService;

    @Autowired
    private SignupService signupService;

    @Autowired
    private EventService eventService;

    @Autowired
    private UnitService unitService;

    @Autowired
    private AthleteService athleteService;

    @Autowired
    private ContestGroupService contestGroupService;

    @Autowired
    private ContestService contestService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @GetMapping("/list")
    public Response<List<SignupDetail>> getSignupDetailList(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam(required = false) Long signupId) {
        User user = requireReader(token);
        if (signupId != null) {
            requireReadableSignup(user, signupId);
            return Response.success(signupDetailService.findBySignupId(signupId));
        }
        if (!ResourceAccessPolicy.isAdmin(user)) throw new SecurityException("请选择具体报名查看明细");
        return Response.success(signupDetailService.findAll());
    }

    @GetMapping("/full-list")
    public Response<List<SignupDetailVO>> getSignupDetailFullList(
            @RequestHeader(value = "Authorization", required = false) String token) {
        User user = requireReader(token);
        if (!ResourceAccessPolicy.isAdmin(user)) throw new SecurityException("请按赛事查看报名明细");
        return Response.success(signupDetailService.findFullList());
    }

    @GetMapping("/page")
    public Response<?> getSignupDetailPage(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam Long eventId,
            @RequestParam(required = false) String unitName,
            @RequestParam(required = false) Long contestId,
            @RequestParam(required = false) String gender,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        User user = resolveCurrentUser(token);
        if (!isBackoffice(user)) {
            return Response.error(403, "无权限");
        }
        if (eventId == null || eventId <= 0) {
            return Response.error(400, "请选择赛事");
        }
        if (page < 1) {
            return Response.error(400, "页码必须大于等于 1");
        }
        if (size < 1 || size > 100) {
            return Response.error(400, "每页数量必须在 1 到 100 之间");
        }
        if (contestId != null && contestId <= 0) {
            return Response.error(400, "竞赛类型参数不正确");
        }
        if (gender != null && !gender.isBlank() && !"男".equals(gender.trim()) && !"女".equals(gender.trim())) {
            return Response.error(400, "性别只能是男或女");
        }

        Event event = eventService.findById(eventId);
        if (event == null) {
            return Response.error(404, "赛事不存在");
        }

        Long organizerId = null;
        if ("organizer".equals(user.getRole())) {
            boolean ownsEvent = ResourceAccessPolicy.canManageEvent(user, event);
            if (!ownsEvent) {
                return Response.error(403, "无权查看该赛事");
            }
            organizerId = user.getId();
        }

        return Response.success(signupDetailService.findPage(
                eventId, unitName, contestId, gender, page, size, organizerId));
    }

    @GetMapping("/grouped-list")
    public Response<?> getSignupDetailGroupedList(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam Long eventId,
            @RequestParam(required = false) String unitName,
            @RequestParam(required = false) Long contestId,
            @RequestParam(required = false) String gender,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "5") int size,
            @RequestParam(defaultValue = "true") boolean includeStats) {
        User user = resolveCurrentUser(token);
        if (!isBackoffice(user)) {
            return Response.error(403, "无权限");
        }
        if (eventId == null || eventId <= 0) {
            return Response.error(400, "请选择赛事");
        }
        if (contestId != null && contestId <= 0) {
            return Response.error(400, "竞赛类型参数不正确");
        }
        if (page < 1 || size < 1 || size > 20) {
            return Response.error(400, "项目分页参数不正确");
        }
        if (gender != null && !gender.isBlank() && !"男".equals(gender.trim()) && !"女".equals(gender.trim())) {
            return Response.error(400, "性别只能是男或女");
        }

        Event event = eventService.findById(eventId);
        if (event == null) {
            return Response.error(404, "赛事不存在");
        }

        Long organizerId = null;
        if ("organizer".equals(user.getRole())) {
            boolean ownsEvent = ResourceAccessPolicy.canManageEvent(user, event);
            if (!ownsEvent) {
                return Response.error(403, "无权查看该赛事");
            }
            organizerId = user.getId();
        }

        return Response.success(signupDetailService.findGroupedList(
                eventId, unitName, contestId, gender, page, size, includeStats, organizerId));
    }

    @GetMapping("/detail/{id}")
    public Response<SignupDetail> getSignupDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                                 @PathVariable Long id) {
        User user = requireReader(token);
        SignupDetail detail = requireStoredDetail(id);
        requireReadableSignup(user, detail.getSignupId());
        return Response.success(detail);
    }

    @PostMapping("/create")
    public Response<?> createSignupDetail() {
        return Response.error(410, "该接口已停用，请使用 /signup/save-full 一次性提交完整报名");
    }

    @PutMapping("/update")
    public Response<?> updateSignupDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                          @RequestBody SignupDetail signupDetail) {
        User user = resolveCurrentUser(token);
        if (!isBackoffice(user)) return Response.error(403, "无权限");
        SignupDetail stored = requireStoredDetail(signupDetail == null ? null : signupDetail.getId());
        requireManageableSignup(user, stored.getSignupId());
        if (signupDetail.getSignupId() == null) signupDetail.setSignupId(stored.getSignupId());
        if (!Objects.equals(stored.getSignupId(), signupDetail.getSignupId()))
            throw new IllegalArgumentException("不能将报名明细移动到其他报名");
        signupDetailService.updateSignupDetail(signupDetail);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteSignupDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                          @PathVariable Long id) {
        User user = resolveCurrentUser(token);
        if (!isBackoffice(user)) return Response.error(403, "无权限");
        requireManageableSignup(user, requireStoredDetail(id).getSignupId());
        signupDetailService.deleteSignupDetail(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        User user = resolveCurrentUser(token);
        if (!isBackoffice(user)) return Response.error(403, "无权限");
        if (ids == null || ids.isEmpty()) return Response.success("无可删除明细");
        for (Long id : ids) requireManageableSignup(user, requireStoredDetail(id).getSignupId());
        signupDetailService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }
    
    private String calculateLevelRange(String item, String gender, String maleItems, String femaleItems) {
        if (item == null || item.isEmpty()) {
            return "无级别";
        }
        
        String items = "男".equals(gender) ? maleItems : femaleItems;
        if (items == null || items.isEmpty()) {
            return item;
        }
        
        String[] levelList = items.split(",");
        String cleanItem = item.replace("KG", "").trim();
        
        try {
            int weight = Integer.parseInt(cleanItem);
            
            for (String level : levelList) {
                if (level.contains("-")) {
                    String[] range = level.split("-");
                    if (range.length == 2) {
                        String minStr = range[0].replace("KG", "").trim();
                        String maxStr = range[1].replace("KG", "").trim();
                        
                        try {
                            int min = Integer.parseInt(minStr);
                            int max = Integer.parseInt(maxStr);
                            if (weight >= min && weight <= max) {
                                return level;
                            }
                        } catch (NumberFormatException e) {
                            continue;
                        }
                    } else if (range.length == 1) {
                        if (level.endsWith("KG+")) {
                            String minStr = level.replace("KG+", "").trim();
                            try {
                                int min = Integer.parseInt(minStr);
                                if (weight >= min) {
                                    return level;
                                }
                            } catch (NumberFormatException e) {
                                continue;
                            }
                        } else if (level.endsWith("KG-")) {
                            String maxStr = level.replace("KG-", "").trim();
                            try {
                                int max = Integer.parseInt(maxStr);
                                if (weight <= max) {
                                    return level;
                                }
                            } catch (NumberFormatException e) {
                                continue;
                            }
                        }
                    }
                }
            }
        } catch (NumberFormatException e) {
            // item不是数字格式，直接返回原item
        }
        
        return item;
    }

    private String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second;
    }

    private String getMemberNames(List<ParticipantMemberInfo> members) {
        if (members == null || members.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (ParticipantMemberInfo member : members) {
            if (member.getName() != null && !member.getName().isBlank()) {
                names.add(member.getName());
            }
        }
        return String.join("、", names);
    }

    private String getSignupTypeLabel(String signupType) {
        if ("team".equals(signupType)) {
            return "团队";
        }
        if ("mixed".equals(signupType)) {
            return "混双";
        }
        return "个人";
    }

    private User resolveCurrentUser(String token) {
        return authUserResolver.resolve(token);
    }

    private User requireReader(String token) {
        User user = resolveCurrentUser(token);
        ResourceAccessPolicy.requireSignupReader(user);
        return user;
    }

    private SignupDetail requireStoredDetail(Long id) {
        SignupDetail detail = id == null ? null : signupDetailService.findById(id);
        if (detail == null) throw new IllegalArgumentException("报名明细不存在");
        return detail;
    }

    private void requireReadableSignup(User user, Long id) {
        Signup signup = id == null ? null : signupService.getSignupById(id);
        if (!ResourceAccessPolicy.canReadSignup(user, signup, eventService::findById))
            throw new SecurityException("无权查看该报名明细");
    }

    private void requireManageableSignup(User user, Long id) {
        Signup signup = id == null ? null : signupService.getSignupById(id);
        if (!ResourceAccessPolicy.canManageSignup(user, signup, eventService::findById))
            throw new SecurityException("无权修改该报名明细");
    }

    private boolean isBackoffice(User user) {
        return ResourceAccessPolicy.isBackoffice(user);
    }
}
