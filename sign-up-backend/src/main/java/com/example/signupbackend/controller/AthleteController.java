package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupBirthdateOverride;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/athlete")
public class AthleteController {
    @Autowired
    private AthleteService athleteService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @Autowired
    private SignupBirthdateOverride signupBirthdateOverride;

    @Autowired
    private EventService eventService;

    @GetMapping("/list")
    public Response<List<Athlete>> getAthleteList(@RequestHeader(value = "Authorization", required = false) String token,
                                                  @RequestParam(required = false) Long unitId,
                                                  @RequestParam(required = false) Long eventId,
                                                  @RequestParam(defaultValue = "false") boolean includeSignupBirthdate) {
        User currentUser = requireLogin(token);
        Long scopedUnitId = resolveReadableUnitId(currentUser, unitId);
        List<Athlete> athletes;
        if (scopedUnitId != null) {
            athletes = athleteService.findByUnitId(scopedUnitId);
        } else {
            athletes = athleteService.findAll();
        }
        if (eventId != null) {
            athletes.forEach(athlete -> athlete.setSignupBirthdate(signupBirthdateOverride.find(eventId, athlete)));
        } else if (includeSignupBirthdate && scopedUnitId != null) {
            for (Athlete athlete : athletes) {
                LocalDate birthdate = signupBirthdateOverride.findForAthlete(athlete);
                if (birthdate != null) {
                    Event event = eventService.findById(signupBirthdateOverride.getEventId());
                    if (event != null) {
                        athlete.setSignupBirthdate(birthdate);
                        athlete.setSignupBirthdateEventName(event.getName());
                    }
                }
            }
        }
        return Response.success(athletes);
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getAthleteListWithPage(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        User currentUser = requireLogin(token);
        Long scopedUnitId = resolveReadableUnitId(currentUser, unitId);
        Map<String, Object> result = athleteService.findByConditionsWithPage(scopedUnitId, gender, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Athlete> getAthleteDetail(@RequestHeader(value = "Authorization", required = false) String token,
                                              @PathVariable Long id) {
        User currentUser = requireLogin(token);
        Athlete athlete = athleteService.findById(id);
        requireReadableUnit(currentUser, athlete == null ? null : athlete.getUnitId());
        return Response.success(athlete);
    }

    @PostMapping("/create")
    public Response<?> createAthlete(@RequestHeader(value = "Authorization", required = false) String token,
                                     @RequestBody Athlete athlete) {
        User currentUser = requireLogin(token);
        requireWritableUnit(currentUser, athlete == null ? null : athlete.getUnitId());
        return Response.success(athleteService.createAthlete(athlete));
    }

    @PutMapping("/update")
    public Response<?> updateAthlete(@RequestHeader(value = "Authorization", required = false) String token,
                                     @RequestBody Athlete athlete) {
        User currentUser = requireLogin(token);
        requireWritableUnit(currentUser, athlete == null ? null : athlete.getUnitId());
        return Response.success(athleteService.updateAthlete(athlete));
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteAthlete(@RequestHeader(value = "Authorization", required = false) String token,
                                     @PathVariable Long id) {
        User currentUser = requireLogin(token);
        Athlete athlete = athleteService.findById(id);
        requireWritableUnit(currentUser, athlete == null ? null : athlete.getUnitId());
        athleteService.deleteAthlete(id);
        return Response.success("已完成删除或移出处理");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        User currentUser = requireLogin(token);
        for (Long id : ids) {
            Athlete athlete = athleteService.findById(id);
            requireWritableUnit(currentUser, athlete == null ? null : athlete.getUnitId());
        }
        athleteService.deleteBatch(ids);
        return Response.success("已完成批量删除或移出处理");
    }

    @PostMapping("/batch-create")
    public Response<?> batchCreate(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Athlete> athletes) {
        User currentUser = requireLogin(token);
        for (Athlete athlete : athletes) {
            requireWritableUnit(currentUser, athlete == null ? null : athlete.getUnitId());
        }
        athleteService.batchCreate(athletes);
        return Response.success("批量创建成功");
    }

    private User requireLogin(String token) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        return currentUser;
    }

    private Long resolveReadableUnitId(User currentUser, Long requestedUnitId) {
        if (canReadAllUnits(currentUser)) {
            return requestedUnitId;
        }
        requireUnitAdmin(currentUser);
        Long ownUnitId = currentUser.getUnitId();
        if (requestedUnitId != null && !ownUnitId.equals(requestedUnitId)) {
            throw new SecurityException("无权查看其他单位运动员");
        }
        return ownUnitId;
    }

    private void requireReadableUnit(User currentUser, Long unitId) {
        if (canReadAllUnits(currentUser)) {
            return;
        }
        requireUnitAdmin(currentUser);
        if (unitId == null || currentUser.getUnitId() == null || !currentUser.getUnitId().equals(unitId)) {
            throw new SecurityException("无权查看该运动员");
        }
    }

    private void requireWritableUnit(User currentUser, Long unitId) {
        if ("admin".equals(currentUser.getRole()) || "organizer".equals(currentUser.getRole())) {
            return;
        }
        requireUnitAdmin(currentUser);
        if (unitId == null || currentUser.getUnitId() == null || !currentUser.getUnitId().equals(unitId)) {
            throw new SecurityException("无权维护其他单位运动员");
        }
    }

    private boolean canReadAllUnits(User currentUser) {
        return "admin".equals(currentUser.getRole()) || "organizer".equals(currentUser.getRole());
    }

    private void requireUnitAdmin(User currentUser) {
        if (!"user".equals(currentUser.getRole())
                || currentUser.getUnitId() == null
                || (currentUser.getUserType() != null && !"unit_admin".equals(currentUser.getUserType()))) {
            throw new SecurityException("无权访问单位运动员管理");
        }
    }
}
