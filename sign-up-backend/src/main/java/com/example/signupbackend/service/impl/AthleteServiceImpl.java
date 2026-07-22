package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.utils.IdCardUtils;
import com.example.signupbackend.utils.IdentityDocumentUtils;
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
    private static final String SOURCE_TYPE_PROFILE_SYNC = "athlete_profile_sync";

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
            throw new IllegalArgumentException("证件号已存在：" + athlete.getIdCard());
        }
        athleteMapper.insert(athlete);
        ensureAthleteAccount(athlete, SOURCE_TYPE_MANUAL_CREATE);
        return athleteMapper.findById(athlete.getId());
    }

    @Override
    @Transactional
    public Athlete updateAthlete(Athlete athlete) {
        if (athlete == null || athlete.getId() == null) {
            throw new IllegalArgumentException("运动员ID不能为空");
        }
        Athlete existingAthlete = athleteMapper.findById(athlete.getId());
        if (existingAthlete == null) {
            throw new IllegalArgumentException("运动员不存在");
        }
        normalizeAndValidateAthlete(athlete);
        Athlete idCardOwner = athleteMapper.findByIdCard(athlete.getIdCard());
        if (idCardOwner != null && !Objects.equals(idCardOwner.getId(), athlete.getId())) {
            throw new IllegalArgumentException("证件号已存在：" + athlete.getIdCard());
        }
        validateLinkedAccountUpdate(athlete, existingAthlete);
        int updated = athleteMapper.update(athlete);
        if (updated == 0) {
            throw new IllegalArgumentException("运动员不存在");
        }
        syncLinkedAccountAfterUpdate(athlete, existingAthlete);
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
        IdentityDocumentUtils.IdentityDocument identity = IdentityDocumentUtils.normalizeAndValidateManual(
                athlete.getIdentityType(),
                athlete.getIssuingCountry(),
                athlete.getIdCard()
        );
        String idCard = identity.number();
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
            throw new IllegalArgumentException("出生日期与证件号不一致");
        }
        if (athlete.getGender() == null || athlete.getGender().isBlank()) {
            throw new IllegalArgumentException("请填写运动员性别");
        }
        athlete.setIdentityType(identity.type());
        athlete.setIssuingCountry(identity.country());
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
        athlete.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        athlete.setIssuingCountry("CN");
        athlete.setBirthdate(idBirthdate);
        athlete.setGender(IdCardUtils.gender(idCard));
    }

    private void ensureAthleteAccount(Athlete athlete, String sourceType) {
        String athletePhone = blankToNull(athlete.getPhone());
        User user = userMapper.findByIdCard(athlete.getIdCard());
        if (user == null) {
            User usernameOwner = userMapper.findByUsername(athlete.getIdCard());
            if (usernameOwner != null && usernameOwner.getIdCard() != null && !athlete.getIdCard().equals(usernameOwner.getIdCard())) {
                throw new IllegalArgumentException("证件号已被其他账号作为登录账号使用：" + athlete.getIdCard());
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
            user.setIdentityType(athlete.getIdentityType());
            user.setIssuingCountry(athlete.getIssuingCountry());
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
                throw new IllegalArgumentException("证件号对应账号不是运动员账号：" + athlete.getIdCard());
            }
            if (user.getIdCard() != null && !athlete.getIdCard().equals(user.getIdCard())) {
                throw new IllegalArgumentException("证件号对应账号资料不一致：" + athlete.getIdCard());
            }
            boolean shouldUpdateUser = false;
            if (user.getIdCard() == null) {
                user.setIdCard(athlete.getIdCard());
                shouldUpdateUser = true;
            }
            if (user.getIdentityType() == null || user.getIdentityType().isBlank()) {
                user.setIdentityType(athlete.getIdentityType());
                shouldUpdateUser = true;
            } else if (!Objects.equals(user.getIdentityType(), athlete.getIdentityType())) {
                throw new IllegalArgumentException("证件号对应账号的证件类型不一致：" + athlete.getIdCard());
            }
            if (user.getIssuingCountry() == null || user.getIssuingCountry().isBlank()) {
                user.setIssuingCountry(athlete.getIssuingCountry());
                shouldUpdateUser = true;
            } else if (!Objects.equals(user.getIssuingCountry(), athlete.getIssuingCountry())) {
                throw new IllegalArgumentException("证件号对应账号的签发国家或地区不一致：" + athlete.getIdCard());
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

    private void validateLinkedAccountUpdate(Athlete athlete, Athlete existingAthlete) {
        UserUnitBinding binding = bindingMapper.findActiveByAthleteId(athlete.getId());
        User user = findLinkedUser(binding, athlete, existingAthlete);
        if (user == null) {
            return;
        }
        if (!"user".equals(user.getRole())) {
            throw new IllegalArgumentException("运动员关联账号类型不正确：" + athlete.getIdCard());
        }

        User idCardOwner = userMapper.findByIdCard(athlete.getIdCard());
        if (idCardOwner != null && !Objects.equals(idCardOwner.getId(), user.getId())) {
            throw new IllegalArgumentException("证件号已被其他账号使用：" + athlete.getIdCard());
        }

        String athletePhone = blankToNull(athlete.getPhone());
        if (athletePhone != null) {
            User phoneOwner = userMapper.findByPhone(athletePhone);
            if (phoneOwner != null && !Objects.equals(phoneOwner.getId(), user.getId())) {
                throw new IllegalArgumentException("手机号已被其他账号使用：" + athletePhone);
            }
        }

        if (Objects.equals(user.getUsername(), existingAthlete.getIdCard())
                && !Objects.equals(existingAthlete.getIdCard(), athlete.getIdCard())) {
            User usernameOwner = userMapper.findByUsername(athlete.getIdCard());
            if (usernameOwner != null && !Objects.equals(usernameOwner.getId(), user.getId())) {
                throw new IllegalArgumentException("新证件号已被其他账号作为登录名使用：" + athlete.getIdCard());
            }
        }

        if (binding != null && !Objects.equals(binding.getUnitId(), athlete.getUnitId())) {
            UserUnitBinding targetBinding = bindingMapper.findActiveByUserIdAndUnitId(user.getId(), athlete.getUnitId());
            if (targetBinding != null && !Objects.equals(targetBinding.getId(), binding.getId())) {
                throw new IllegalArgumentException("该账号在目标单位已存在有效绑定，请先处理原绑定");
            }
        } else if (binding == null) {
            UserUnitBinding targetBinding = bindingMapper.findActiveByUserIdAndUnitId(user.getId(), athlete.getUnitId());
            if (targetBinding != null && targetBinding.getAthleteId() != null
                    && !Objects.equals(targetBinding.getAthleteId(), athlete.getId())) {
                throw new IllegalArgumentException("该账号已绑定本单位其他运动员档案：" + athlete.getIdCard());
            }
        }
    }

    private void syncLinkedAccountAfterUpdate(Athlete athlete, Athlete existingAthlete) {
        UserUnitBinding binding = bindingMapper.findActiveByAthleteId(athlete.getId());
        User user = findLinkedUser(binding, athlete, existingAthlete);
        if (user == null) {
            ensureAthleteAccount(athlete, SOURCE_TYPE_PROFILE_SYNC);
            return;
        }

        if (Objects.equals(user.getUsername(), existingAthlete.getIdCard())
                && !Objects.equals(existingAthlete.getIdCard(), athlete.getIdCard())) {
            user.setUsername(athlete.getIdCard());
        }
        if (user.getNickname() == null || user.getNickname().isBlank()) {
            user.setNickname(athlete.getName());
        }
        user.setRealName(athlete.getName());
        user.setPhone(blankToNull(athlete.getPhone()));
        user.setIdentityType(athlete.getIdentityType());
        user.setIssuingCountry(athlete.getIssuingCountry());
        user.setIdCard(athlete.getIdCard());
        user.setGender(athlete.getGender());
        user.setBirthdate(athlete.getBirthdate());
        user.setUnitId(athlete.getUnitId());
        userMapper.updateProfile(user);

        if (binding == null) {
            UserUnitBinding targetBinding = bindingMapper.findActiveByUserIdAndUnitId(user.getId(), athlete.getUnitId());
            if (targetBinding == null) {
                UserUnitBinding newBinding = new UserUnitBinding();
                newBinding.setUserId(user.getId());
                newBinding.setUnitId(athlete.getUnitId());
                newBinding.setAthleteId(athlete.getId());
                newBinding.setStatus("active");
                newBinding.setSourceType(SOURCE_TYPE_PROFILE_SYNC);
                newBinding.setReviewedAt(LocalDateTime.now());
                bindingMapper.insert(newBinding);
            } else if (targetBinding.getAthleteId() == null) {
                bindingMapper.updateAthleteId(targetBinding.getId(), athlete.getId(), SOURCE_TYPE_PROFILE_SYNC);
            }
        } else if (!Objects.equals(binding.getUnitId(), athlete.getUnitId())) {
            bindingMapper.updateUnitId(binding.getId(), athlete.getUnitId());
        }
    }

    private User findLinkedUser(UserUnitBinding binding, Athlete athlete, Athlete existingAthlete) {
        if (binding != null) {
            User user = userMapper.findById(binding.getUserId());
            if (user == null) {
                throw new IllegalArgumentException("运动员关联账号不存在");
            }
            return user;
        }
        User user = userMapper.findByIdCard(existingAthlete.getIdCard());
        return user == null ? userMapper.findByIdCard(athlete.getIdCard()) : user;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
