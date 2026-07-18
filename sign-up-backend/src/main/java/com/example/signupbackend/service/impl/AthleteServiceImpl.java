package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.utils.IdCardUtils;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;

@Service
public class AthleteServiceImpl implements AthleteService {
    private static final String DEFAULT_ATHLETE_PASSWORD = "123456";
    private static final String SOURCE_TYPE_BATCH_IMPORT = "athlete_batch_import";
    private static final String SOURCE_TYPE_MANUAL_CREATE = "athlete_manual_create";

    @Autowired
    private AthleteMapper athleteMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private UserUnitBindingMapper bindingMapper;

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
    @Transactional
    public Athlete createAthlete(Athlete athlete) {
        normalizeAndValidateAthlete(athlete);
        if (athleteMapper.findByIdCard(athlete.getIdCard()) != null) {
            throw new IllegalArgumentException("身份证号已存在：" + athlete.getIdCard());
        }
        athleteMapper.insert(athlete);
        ensureAthleteAccount(athlete, SOURCE_TYPE_MANUAL_CREATE);
        return athleteMapper.findById(athlete.getId());
    }

    @Override
    public Athlete updateAthlete(Athlete athlete) {
        if (athlete == null || athlete.getId() == null) {
            throw new IllegalArgumentException("运动员ID不能为空");
        }
        if (athleteMapper.findById(athlete.getId()) == null) {
            throw new IllegalArgumentException("运动员不存在");
        }
        normalizeAndValidateAthlete(athlete);
        int updated = athleteMapper.update(athlete);
        if (updated == 0) {
            throw new IllegalArgumentException("运动员不存在");
        }
        return athleteMapper.findById(athlete.getId());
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
    @Transactional
    public void batchCreate(List<Athlete> athletes) {
        if (athletes == null || athletes.isEmpty()) return;
        for (Athlete athlete : athletes) {
            normalizeAndValidateBatchImportAthlete(athlete);
            if (athleteMapper.findByIdCard(athlete.getIdCard()) != null) {
                throw new IllegalArgumentException("身份证号已存在：" + athlete.getIdCard());
            }
            athleteMapper.insert(athlete);
            ensureAthleteAccount(athlete, SOURCE_TYPE_BATCH_IMPORT);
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
        String idGender = IdCardUtils.gender(idCard);
        if (!idGender.isBlank()) {
            athlete.setGender(idGender);
        }
        if (athlete.getBirthdate() == null) {
            if (idBirthdate == null) {
                throw new IllegalArgumentException("请填写运动员出生日期");
            }
            athlete.setBirthdate(idBirthdate);
        } else if (idBirthdate != null && !athlete.getBirthdate().equals(idBirthdate)) {
            throw new IllegalArgumentException("出生日期与身份证号不一致");
        }
        if (athlete.getGender() == null || athlete.getGender().isBlank()) {
            throw new IllegalArgumentException("请填写运动员性别");
        }
        athlete.setIdCard(idCard);
    }

    private void normalizeAndValidateBatchImportAthlete(Athlete athlete) {
        if (athlete == null) {
            throw new IllegalArgumentException("运动员信息不能为空");
        }
        String idCard = IdCardUtils.normalize(athlete.getIdCard());
        String idCardError = IdCardUtils.validateMainlandForBatchImport(idCard);
        if (!idCardError.isEmpty()) {
            throw new IllegalArgumentException(idCardError);
        }
        LocalDate idBirthdate = IdCardUtils.birthdate(idCard);
        if (athlete.getBirthdate() != null && !athlete.getBirthdate().equals(idBirthdate)) {
            throw new IllegalArgumentException("出生日期与身份证号不一致");
        }
        athlete.setIdCard(idCard);
        athlete.setBirthdate(idBirthdate);
        athlete.setGender(IdCardUtils.gender(idCard));
    }

    private void ensureAthleteAccount(Athlete athlete, String sourceType) {
        String athletePhone = blankToNull(athlete.getPhone());
        User user = userMapper.findByIdCard(athlete.getIdCard());
        if (user == null) {
            User usernameOwner = userMapper.findByUsername(athlete.getIdCard());
            if (usernameOwner != null && usernameOwner.getIdCard() != null && !athlete.getIdCard().equals(usernameOwner.getIdCard())) {
                throw new IllegalArgumentException("身份证号已被其他账号作为登录账号使用：" + athlete.getIdCard());
            }
            user = usernameOwner;
        }

        if (athletePhone != null) {
            User phoneOwner = userMapper.findByPhone(athletePhone);
            if (phoneOwner != null && (user == null || !Objects.equals(phoneOwner.getId(), user.getId()))) {
                throw new IllegalArgumentException("手机号已被其他账号使用：" + athletePhone);
            }
        }

        if (user == null) {
            user = new User();
            user.setUsername(athlete.getIdCard());
            user.setPassword(DEFAULT_ATHLETE_PASSWORD);
            user.setNickname(athlete.getName());
            user.setRealName(athlete.getName());
            user.setPhone(athletePhone);
            user.setIdCard(athlete.getIdCard());
            user.setGender(athlete.getGender());
            user.setBirthdate(athlete.getBirthdate());
            user.setRole("user");
            user.setUserType("athlete");
            user.setUnitId(athlete.getUnitId());
            user.setEnabled(1);
            userMapper.insert(user);
        } else {
            if (!"user".equals(user.getRole())) {
                throw new IllegalArgumentException("身份证号对应账号不是运动员账号：" + athlete.getIdCard());
            }
            if (user.getIdCard() != null && !athlete.getIdCard().equals(user.getIdCard())) {
                throw new IllegalArgumentException("身份证号对应账号资料不一致：" + athlete.getIdCard());
            }
            boolean shouldUpdateUser = false;
            if (user.getIdCard() == null) {
                user.setIdCard(athlete.getIdCard());
                shouldUpdateUser = true;
            }
            if (user.getRealName() == null || user.getRealName().isBlank()) {
                user.setRealName(athlete.getName());
                shouldUpdateUser = true;
            }
            if (user.getGender() == null || user.getGender().isBlank()) {
                user.setGender(athlete.getGender());
                shouldUpdateUser = true;
            }
            if (user.getBirthdate() == null) {
                user.setBirthdate(athlete.getBirthdate());
                shouldUpdateUser = true;
            }
            if ((user.getPhone() == null || user.getPhone().isBlank()) && athletePhone != null) {
                user.setPhone(athletePhone);
                shouldUpdateUser = true;
            }
            if (user.getUnitId() == null) {
                user.setUnitId(athlete.getUnitId());
                shouldUpdateUser = true;
            }
            if (user.getEnabled() == null) {
                user.setEnabled(1);
                shouldUpdateUser = true;
            }
            if (shouldUpdateUser) {
                userMapper.updateProfile(user);
            }
        }

        UserUnitBinding existing = bindingMapper.findActiveByUserIdAndUnitId(user.getId(), athlete.getUnitId());
        if (existing == null) {
            UserUnitBinding binding = new UserUnitBinding();
            binding.setUserId(user.getId());
            binding.setUnitId(athlete.getUnitId());
            binding.setAthleteId(athlete.getId());
            binding.setStatus("active");
            binding.setSourceType(sourceType);
            binding.setReviewedAt(LocalDateTime.now());
            bindingMapper.insert(binding);
        } else if (existing.getAthleteId() == null) {
            bindingMapper.updateAthleteId(existing.getId(), athlete.getId(), sourceType);
        } else if (!Objects.equals(existing.getAthleteId(), athlete.getId())) {
            throw new IllegalArgumentException("该账号已绑定本单位其他运动员档案：" + athlete.getIdCard());
        }

        User refreshedUser = userMapper.findById(user.getId());
        if (refreshedUser != null && refreshedUser.getUnitId() == null) {
            userMapper.updateUnitId(user.getId(), athlete.getUnitId());
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
