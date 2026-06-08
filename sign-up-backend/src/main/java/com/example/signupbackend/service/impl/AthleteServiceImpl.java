package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.utils.IdCardUtils;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class AthleteServiceImpl implements AthleteService {
    @Autowired
    private AthleteMapper athleteMapper;

    @Override
    public List<Athlete> findByUnitId(Long unitId) {
        return athleteMapper.findByUnitId(unitId);
    }

    @Override
    public Athlete findById(Long id) {
        return athleteMapper.findById(id);
    }

    @Override
    public List<Athlete> findAll() {
        return athleteMapper.findAll();
    }

    @Override
    public List<Athlete> findByConditions(Long unitId, String gender, String keyword) {
        return athleteMapper.findByConditions(unitId, gender, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long unitId, String gender, String keyword, int page, int size) {
        int offset = (page - 1) * size;
        List<Athlete> athletes = athleteMapper.findByConditionsWithPage(unitId, gender, keyword, offset, size);
        int total = athleteMapper.countByConditions(unitId, gender, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", athletes);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createAthlete(Athlete athlete) {
        normalizeAndValidateAthlete(athlete);
        athleteMapper.insert(athlete);
    }

    @Override
    public void updateAthlete(Athlete athlete) {
        normalizeAndValidateAthlete(athlete);
        athleteMapper.update(athlete);
    }

    @Override
    public void deleteAthlete(Long id) {
        athleteMapper.delete(id);
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        athleteMapper.deleteBatch(ids);
    }
    
    @Override
    public void deleteByUnitId(Long unitId) {
        athleteMapper.deleteByUnitId(unitId);
    }

    @Override
    public void batchCreate(List<Athlete> athletes) {
        if (athletes == null || athletes.isEmpty()) return;
        for (Athlete athlete : athletes) {
            normalizeAndValidateAthlete(athlete);
            athleteMapper.insert(athlete);
        }
    }

    private void normalizeAndValidateAthlete(Athlete athlete) {
        if (athlete == null) {
            throw new IllegalArgumentException("运动员信息不能为空");
        }
        String idCard = IdCardUtils.normalize(athlete.getIdCard());
        String idCardError = IdCardUtils.validate(idCard);
        if (!idCardError.isEmpty()) {
            throw new IllegalArgumentException(idCardError);
        }
        LocalDate idBirthdate = IdCardUtils.birthdate(idCard);
        if (athlete.getBirthdate() == null) {
            athlete.setBirthdate(idBirthdate);
        } else if (idBirthdate != null && !athlete.getBirthdate().equals(idBirthdate)) {
            throw new IllegalArgumentException("出生日期与身份证号不一致");
        }
        athlete.setIdCard(idCard);
    }
}
