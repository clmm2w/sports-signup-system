package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.UnitService;
import com.example.signupbackend.service.CoachService;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.service.SignupParticipantService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UnitServiceImpl implements UnitService {
    @Autowired
    private UnitMapper unitMapper;

    @Autowired
    private CoachService coachService;

    @Autowired
    private AthleteService athleteService;

    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private SignupCoachMapper signupCoachMapper;

    @Autowired
    private SignupDetailMapper signupDetailMapper;

    @Autowired
    private UserService userService;

    @Autowired
    private SignupParticipantService signupParticipantService;

    @Autowired
    private UserUnitBindingMapper userUnitBindingMapper;

    @Override
    public List<Unit> findAll() {
        return unitMapper.findAll();
    }

    @Override
    public Unit findById(Long id) {
        return unitMapper.findById(id);
    }

    @Override
    public List<Unit> findByConditions(String type, String area, String keyword) {
        return unitMapper.findByConditions(type, area, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(String type, String area, String keyword, int page, int size) {
        int offset = (page - 1) * size;
        List<Unit> units = unitMapper.findByConditionsWithPage(type, area, keyword, offset, size);
        int total = unitMapper.countByConditions(type, area, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", units);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createUnit(Unit unit) {
        unitMapper.insert(unit);
    }

    @Override
    public void updateUnit(Unit unit) {
        unitMapper.update(unit);
    }

    @Override
    public void deleteUnit(Long id) {
        userUnitBindingMapper.unbindActiveByUnitId(id, "单位已被管理员删除");
        userService.updateUnitIdToNullByUnitId(id);

        List<Signup> signups = signupMapper.findByUnitId(id);
        for (Signup signup : signups) {
            Long signupId = signup.getId();
            List<SignupDetail> details = signupDetailMapper.findBySignupId(signupId);
            signupCoachMapper.deleteBySignupId(signupId);
            signupDetailMapper.deleteBySignupId(signupId);
            cleanupParticipantsIfUnused(details);
        }
        signupMapper.deleteByUnitId(id);

        coachService.deleteByUnitId(id);
        athleteService.deleteByUnitId(id);
        unitMapper.delete(id);
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        for (Long id : ids) {
            userUnitBindingMapper.unbindActiveByUnitId(id, "单位已被管理员删除");
            userService.updateUnitIdToNullByUnitId(id);

            List<Signup> signups = signupMapper.findByUnitId(id);
            for (Signup signup : signups) {
                Long signupId = signup.getId();
                List<SignupDetail> details = signupDetailMapper.findBySignupId(signupId);
                signupCoachMapper.deleteBySignupId(signupId);
                signupDetailMapper.deleteBySignupId(signupId);
                cleanupParticipantsIfUnused(details);
            }
            signupMapper.deleteByUnitId(id);

            coachService.deleteByUnitId(id);
            athleteService.deleteByUnitId(id);
        }
        unitMapper.deleteBatch(ids);
    }

    private void cleanupParticipantsIfUnused(List<SignupDetail> details) {
        if (details == null || details.isEmpty()) {
            return;
        }
        Set<Long> participantIds = details.stream()
                .map(SignupDetail::getParticipantId)
                .filter(id -> id != null)
                .collect(Collectors.toCollection(HashSet::new));
        for (Long participantId : participantIds) {
            signupParticipantService.deleteIfUnused(participantId);
        }
    }
}
