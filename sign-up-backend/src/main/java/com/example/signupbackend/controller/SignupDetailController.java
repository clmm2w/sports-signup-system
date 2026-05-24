package com.example.signupbackend.controller;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.service.*;
import com.example.signupbackend.utils.Response;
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
    private AthleteEventNumberService athleteEventNumberService;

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

            Athlete athlete = athleteService.findById(detail.getAthleteId());
            String gender = null;
            if (athlete != null) {
                vo.setAthleteId(athlete.getId());
                vo.setAthleteName(athlete.getName());
                vo.setAthleteGender(athlete.getGender());
                gender = athlete.getGender();
                
                if (signup != null) {
                    AthleteEventNumber athleteEventNumber = athleteEventNumberService.findByAthleteAndEvent(detail.getAthleteId(), signup.getEventId());
                    if (athleteEventNumber != null) {
                        vo.setAthleteNumber(athleteEventNumber.getAthleteNumber());
                    }
                }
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
    public Response<?> createSignupDetail(@RequestBody SignupDetail signupDetail) {
        signupDetailService.createSignupDetail(signupDetail);
        return Response.success("创建成功");
    }

    @PutMapping("/update")
    public Response<?> updateSignupDetail(@RequestBody SignupDetail signupDetail) {
        signupDetailService.updateSignupDetail(signupDetail);
        return Response.success("更新成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteSignupDetail(@PathVariable Long id) {
        signupDetailService.deleteSignupDetail(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestBody List<Long> ids) {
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
}
