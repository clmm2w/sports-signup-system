package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.SignupCoachService;
import com.example.signupbackend.service.AthleteEventNumberService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;

@Service
public class SignupServiceImpl implements SignupService {
    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private SignupCoachMapper signupCoachMapper;

    @Autowired
    private SignupDetailMapper signupDetailMapper;
    
    @Autowired
    private UnitMapper unitMapper;
    
    @Autowired
    private EventMapper eventMapper;
    
    @Autowired
    private CoachMapper coachMapper;
    
    @Autowired
    private AthleteMapper athleteMapper;
    
    @Autowired
    private ContestMapper contestMapper;
    
    @Autowired
    private ContestGroupMapper contestGroupMapper;
    
    @Autowired
    private SignupCoachService signupCoachService;
    
    @Autowired
    private AthleteEventNumberService athleteEventNumberService;

    @Override
    public void createSignup(Signup signup) {
        signupMapper.insert(signup);
    }

    @Override
    public void updateSignup(Signup signup) {
        signupMapper.update(signup);
    }

    @Override
    public void updateStatus(Long id, String status) {
        signupMapper.updateStatus(id, status);
    }

    @Override
    public Signup getSignupById(Long id) {
        return signupMapper.findById(id);
    }

    @Override
    public List<Signup> getSignupsByEventId(Long eventId) {
        return signupMapper.findByEventId(eventId);
    }

    @Override
    public List<Signup> getSignupsByUnitId(Long unitId) {
        return signupMapper.findByUnitId(unitId);
    }

    @Override
    public List<Signup> getSignupsByUserId(Long userId) {
        return signupMapper.findByUserId(userId);
    }

    @Override
    public List<Signup> findAll() {
        return signupMapper.findAll();
    }

    @Override
    public List<Signup> findByConditions(Long eventId, Long unitId, String status) {
        return signupMapper.findByConditions(eventId, unitId, status);
    }

    @Override
    public List<Signup> findByEventCreatorId(Long creatorId) {
        return signupMapper.findByEventCreatorId(creatorId);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long eventId, Long unitId, String status, int page, int size) {
        int offset = (page - 1) * size;
        List<Signup> signups = signupMapper.findByConditionsWithPage(eventId, unitId, status, offset, size);
        int total = signupMapper.countByConditions(eventId, unitId, status);

        Map<String, Object> result = new HashMap<>();
        result.put("list", signups);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    @Transactional
    public void deleteSignup(Long id) {
        Signup signup = signupMapper.findById(id);
        if (signup != null) {
            List<SignupDetail> details = signupDetailMapper.findBySignupId(id);
            for (SignupDetail detail : details) {
                AthleteEventNumber number = athleteEventNumberService.findByAthleteAndEvent(detail.getAthleteId(), signup.getEventId());
                if (number != null) {
                    athleteEventNumberService.deleteByAthleteAndEvent(detail.getAthleteId(), signup.getEventId());
                }
            }
        }
        signupCoachMapper.deleteBySignupId(id);
        signupDetailMapper.deleteBySignupId(id);
        signupMapper.delete(id);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        for (Long id : ids) {
            signupCoachMapper.deleteBySignupId(id);
            signupDetailMapper.deleteBySignupId(id);
        }
        signupMapper.deleteBatch(ids);
    }

    @Override
    public void deleteByUnitId(Long unitId) {
        List<Signup> signups = signupMapper.findByUnitId(unitId);
        for (Signup signup : signups) {
            Long signupId = signup.getId();
            signupCoachMapper.deleteBySignupId(signupId);
            signupDetailMapper.deleteBySignupId(signupId);
        }
        signupMapper.deleteByUnitId(unitId);
    }

    @Override
    public void approveBatch(List<Long> ids) {
        signupMapper.updateStatusBatch(ids, "approved");
    }

    @Override
    public void rejectBatch(List<Long> ids) {
        signupMapper.updateStatusBatch(ids, "rejected");
    }
    
    @Override
    public List<SignupFullInfoVO> getFullInfosByEventId(Long eventId) {
        List<SignupFullInfoVO> result = new ArrayList<>();
        
        List<Signup> signups = signupMapper.findByEventId(eventId);
        Event event = eventMapper.findById(eventId);
        
        for (Signup signup : signups) {
            SignupFullInfoVO vo = new SignupFullInfoVO();
            vo.setId(signup.getId());
            vo.setEventId(signup.getEventId());
            vo.setUnitId(signup.getUnitId());
            vo.setStatus(signup.getStatus());
            
            if (event != null) {
                vo.setEventName(event.getName());
            }
            
            Unit unit = unitMapper.findById(signup.getUnitId());
            if (unit != null) {
                vo.setUnitName(unit.getName());
                vo.setUnitContact(unit.getContactPerson());
                vo.setUnitContactPhone(unit.getContactPhone());
                vo.setUnitArea(unit.getArea());
            }
            
            List<SignupCoach> signupCoaches = signupCoachService.findBySignupId(signup.getId());
            List<SignupFullInfoVO.CoachInfoVO> headCoaches = new ArrayList<>();
            List<SignupFullInfoVO.CoachInfoVO> assistantCoaches = new ArrayList<>();
            List<SignupFullInfoVO.CoachInfoVO> leaders = new ArrayList<>();
            List<SignupFullInfoVO.CoachInfoVO> staff = new ArrayList<>();
            
            for (SignupCoach sc : signupCoaches) {
                Coach coach = coachMapper.findById(sc.getCoachId());
                if (coach != null) {
                    SignupFullInfoVO.CoachInfoVO coachVO = new SignupFullInfoVO.CoachInfoVO();
                    coachVO.setId(coach.getId());
                    coachVO.setName(coach.getName());
                    coachVO.setPhone(coach.getPhone());
                    coachVO.setIdCard(coach.getIdNumber());
                    coachVO.setRole(coach.getRole());
                    
                    switch (coach.getRole()) {
                        case "教练":
                            headCoaches.add(coachVO);
                            break;
                        case "领队":
                            leaders.add(coachVO);
                            break;
                        case "工作人员":
                            staff.add(coachVO);
                            break;
                    }
                }
            }
            
            vo.setHeadCoaches(headCoaches);
            vo.setAssistantCoaches(assistantCoaches);
            vo.setLeaders(leaders);
            vo.setStaff(staff);
            
            List<SignupDetail> signupDetails = signupDetailMapper.findBySignupId(signup.getId());
            List<SignupFullInfoVO.AthleteInfoVO> athletes = new ArrayList<>();
            
            for (SignupDetail detail : signupDetails) {
                SignupFullInfoVO.AthleteInfoVO athleteVO = new SignupFullInfoVO.AthleteInfoVO();
                athleteVO.setId(detail.getAthleteId());
                
                Athlete athlete = athleteMapper.findById(detail.getAthleteId());
                if (athlete != null) {
                    athleteVO.setName(athlete.getName());
                    athleteVO.setGender(athlete.getGender());
                    athleteVO.setIdCard(athlete.getIdCard());
                    athleteVO.setPhone(athlete.getPhone());
                }
                
                AthleteEventNumber athleteEventNumber = athleteEventNumberService.findByAthleteAndEvent(detail.getAthleteId(), eventId);
                if (athleteEventNumber != null) {
                    athleteVO.setAthleteNumber(athleteEventNumber.getAthleteNumber());
                }
                
                ContestGroup group = contestGroupMapper.findById(detail.getContestGroupId());
                if (group != null) {
                    athleteVO.setGroupName(group.getName());
                    Contest contest = contestMapper.findById(group.getContestId());
                    if (contest != null) {
                        athleteVO.setContestName(contest.getName());
                    }
                }
                
                athleteVO.setLevel(detail.getItem());
                athletes.add(athleteVO);
            }
            
            vo.setAthletes(athletes);
            result.add(vo);
        }
        
        return result;
    }
}
