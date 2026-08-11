package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.SignupParticipantMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.utils.IdCardUtils;
import com.example.signupbackend.utils.IdentityDocumentUtils;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;

@Service
public class AthleteServiceImpl implements AthleteService {
    @Autowired
    private AthleteMapper athleteMapper;
    @Autowired
    private SignupParticipantMapper signupParticipantMapper;
    @Autowired
    private UserUnitBindingMapper bindingMapper;
    @Autowired
    private UserMapper userMapper;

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
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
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
        Athlete existing = athleteMapper.findByUnitIdAndIdCard(athlete.getUnitId(), athlete.getIdCard());
        if (existing != null && !isRemoved(existing)) {
            throw new IllegalArgumentException("该运动员已存在于当前单位：" + athlete.getIdCard());
        }
        if (existing != null) {
            requireSafeReactivation(existing, athlete);
            athleteMapper.reactivate(existing.getId());
            return athleteMapper.findById(existing.getId());
        }
        athleteMapper.insert(athlete);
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
        if (isRemoved(existingAthlete)) {
            throw new IllegalArgumentException("该运动员档案已移出单位，如需继续管理请重新录入或通过认领审核恢复");
        }
        normalizeAndValidateAthlete(athlete);
        if (!Objects.equals(existingAthlete.getUnitId(), athlete.getUnitId())) {
            throw new IllegalArgumentException("不能将运动员档案移动到其他单位");
        }
        if (!Objects.equals(existingAthlete.getIdCard(), athlete.getIdCard())
                || (existingAthlete.getIdentityType() != null && !existingAthlete.getIdentityType().isBlank()
                    && !Objects.equals(existingAthlete.getIdentityType(), athlete.getIdentityType()))
                || (existingAthlete.getIssuingCountry() != null && !existingAthlete.getIssuingCountry().isBlank()
                    && !Objects.equals(existingAthlete.getIssuingCountry(), athlete.getIssuingCountry()))) {
            throw new IllegalArgumentException("运动员证件信息创建后不能由单位修改");
        }
        int updated = athleteMapper.update(athlete);
        if (updated == 0) {
            throw new IllegalArgumentException("运动员不存在");
        }
        if (!Objects.equals(existingAthlete.getName(), athlete.getName())) {
            signupParticipantMapper.updateIndividualNamesByAthleteId(athlete.getId(), athlete.getName());
        }
        return athleteMapper.findById(athlete.getId());
    }

    @Override
    @Transactional
    public void deleteAthlete(Long id) {
        Athlete athlete = athleteMapper.findById(id);
        if (athlete == null) {
            throw new IllegalArgumentException("运动员不存在");
        }
        UserUnitBinding activeBinding = bindingMapper.findActiveByAthleteId(id);
        bindingMapper.unbindActiveByAthleteId(id, "单位移出运动员档案");
        syncUserUnitAfterUnbind(activeBinding);
        if (athleteMapper.countRetentionReferences(id) > 0) {
            athleteMapper.markRemoved(id, "单位移出运动员档案");
            return;
        }
        athleteMapper.delete(id);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        if (ids == null) return;
        for (Long id : ids) {
            deleteAthlete(id);
        }
    }
    
    @Override
    @Transactional
    public void batchCreate(List<Athlete> athletes) {
        if (athletes == null || athletes.isEmpty()) return;
        for (Athlete athlete : athletes) {
            normalizeAndValidateBatchImportAthlete(athlete);
            Athlete existing = athleteMapper.findByUnitIdAndIdCard(athlete.getUnitId(), athlete.getIdCard());
            if (existing != null && !isRemoved(existing)) {
                throw new IllegalArgumentException("该运动员已存在于当前单位：" + athlete.getIdCard());
            }
            if (existing != null) {
                requireSafeReactivation(existing, athlete);
                athleteMapper.reactivate(existing.getId());
                continue;
            }
            athleteMapper.insert(athlete);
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

    private void syncUserUnitAfterUnbind(UserUnitBinding binding) {
        if (binding == null || binding.getUserId() == null || binding.getUnitId() == null) {
            return;
        }
        User user = userMapper.findById(binding.getUserId());
        if (user == null || !Objects.equals(user.getUnitId(), binding.getUnitId())) {
            return;
        }
        UserUnitBinding fallback = bindingMapper.findActiveByUserIdExcluding(binding.getUserId(), binding.getId());
        userMapper.updateUnitId(binding.getUserId(), fallback == null ? null : fallback.getUnitId());
    }

    private boolean isRemoved(Athlete athlete) {
        return athlete != null && "removed".equals(athlete.getStatus());
    }

    private void requireSafeReactivation(Athlete archived, Athlete incoming) {
        boolean sameIdentity = Objects.equals(archived.getIdCard(), incoming.getIdCard())
                && Objects.equals(IdentityDocumentUtils.normalizeType(archived.getIdentityType()),
                        IdentityDocumentUtils.normalizeType(incoming.getIdentityType()))
                && Objects.equals(IdentityDocumentUtils.normalizeCountry(archived.getIssuingCountry()),
                        IdentityDocumentUtils.normalizeCountry(incoming.getIssuingCountry()));
        if (!sameIdentity) {
            throw new IllegalArgumentException("该证件号存在证件类型或签发地区不一致的已移出档案，请先人工核验");
        }
        String archivedName = archived.getName() == null ? "" : archived.getName().trim();
        String incomingName = incoming.getName() == null ? "" : incoming.getName().trim();
        if (!Objects.equals(archivedName, incomingName)) {
            throw new IllegalArgumentException("该证件号存在姓名不一致的已移出档案，请先人工核验，不会自动恢复");
        }
    }

}
