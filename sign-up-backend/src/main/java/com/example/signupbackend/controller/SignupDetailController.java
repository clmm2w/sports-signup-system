package com.example.signupbackend.controller;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.service.*;
import com.example.signupbackend.utils.JwtUtils;
import com.example.signupbackend.utils.Response;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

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
    private UserService userService;

    @Autowired
    private JwtUtils jwtUtils;

    @GetMapping("/list")
    public Response<List<SignupDetail>> getSignupDetailList(@RequestParam(required = false) Long signupId) {
        List<SignupDetail> details;
        if (signupId != null) {
            details = signupDetailService.findBySignupId(signupId);
        } else {
            details = signupDetailService.findAll();
        }
        return Response.success(details);
    }

    @GetMapping("/full-list")
    public Response<List<SignupDetailVO>> getSignupDetailFullList() {
        List<SignupDetail> details = signupDetailService.findAll();
        List<SignupDetailVO> voList = new ArrayList<>();

        for (SignupDetail detail : details) {
            SignupDetailVO vo = new SignupDetailVO();
            vo.setId(detail.getId());
            vo.setSignupId(detail.getSignupId());
            vo.setItem(detail.getItem());
            vo.setCreatedAt(detail.getCreatedAt());
            vo.setUpdatedAt(detail.getUpdatedAt());
            vo.setParticipantId(detail.getParticipantId());
            vo.setSignupType(detail.getSignupType());
            vo.setParticipantName(detail.getParticipantName());
            vo.setParticipantNumber(detail.getParticipantNumber());
            vo.setPhotoUrl(detail.getPhotoUrl());
            vo.setMembers(detail.getMembers());
            vo.setAthleteNumber(firstNonBlank(detail.getParticipantNumber(), detail.getAthleteNumber()));

            Signup signup = signupService.getSignupById(detail.getSignupId());
            if (signup != null) {
                vo.setEventId(signup.getEventId());
                vo.setUnitId(signup.getUnitId());
                vo.setStatus(signup.getStatus());

                Event event = eventService.findById(signup.getEventId());
                if (event != null) {
                    vo.setEventName(event.getName());
                }

                Unit unit = unitService.findById(signup.getUnitId());
                if (unit != null) {
                    vo.setUnitName(unit.getName());
                }
            }

            Athlete athlete = detail.getAthleteId() == null ? null : athleteService.findById(detail.getAthleteId());
            String gender = null;
            if (athlete != null) {
                vo.setAthleteId(athlete.getId());
                vo.setAthleteName(athlete.getName());
                vo.setAthleteGender(athlete.getGender());
                vo.setPhotoUrl(athlete.getPhotoUrl());
                gender = athlete.getGender();
            } else {
                vo.setAthleteId(detail.getAthleteId());
                vo.setAthleteName(firstNonBlank(detail.getParticipantName(), getMemberNames(detail.getMembers())));
                vo.setAthleteGender(getSignupTypeLabel(detail.getSignupType()));
            }

            ContestGroup contestGroup = contestGroupService.findById(detail.getContestGroupId());
            if (contestGroup != null) {
                vo.setContestGroupId(contestGroup.getId());
                vo.setContestGroupName(contestGroup.getName());
                vo.setLevelName(contestGroup.getName());

                Contest contest = contestService.findById(contestGroup.getContestId());
                if (contest != null) {
                    vo.setMatchTypeName(contest.getName());
                }
                
                vo.setLevelRange(calculateLevelRange(detail.getItem(), gender, contestGroup.getMaleItems(), contestGroup.getFemaleItems()));
            }

            voList.add(vo);
        }

        return Response.success(voList);
    }

    @GetMapping("/detail/{id}")
    public Response<SignupDetail> getSignupDetail(@PathVariable Long id) {
        SignupDetail detail = signupDetailService.findById(id);
        return Response.success(detail);
    }

    @PostMapping("/create")
    public Response<?> createSignupDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                          @RequestBody SignupDetail signupDetail) {
        if (!isBackoffice(resolveCurrentUser(token))) {
            return Response.error(403, "无权限");
        }
        signupDetailService.createSignupDetail(signupDetail);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateSignupDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                          @RequestBody SignupDetail signupDetail) {
        if (!isBackoffice(resolveCurrentUser(token))) {
            return Response.error(403, "无权限");
        }
        signupDetailService.updateSignupDetail(signupDetail);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteSignupDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                          @PathVariable Long id) {
        if (!isBackoffice(resolveCurrentUser(token))) {
            return Response.error(403, "无权限");
        }
        signupDetailService.deleteSignupDetail(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        if (!isBackoffice(resolveCurrentUser(token))) {
            return Response.error(403, "无权限");
        }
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
            return null;
        }
    }

    private boolean isBackoffice(User user) {
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            return false;
        }
        return "admin".equals(user.getRole()) || "organizer".equals(user.getRole());
    }
}
