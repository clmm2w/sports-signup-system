package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserIdentityChangeLog;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.UnitCreateRequest;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserIdentityChangeLogMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.UnitCreateRequestMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.service.SmsVerificationService;
import com.example.signupbackend.utils.IdCardUtils;
import com.example.signupbackend.utils.IdentityDocumentUtils;
import com.example.signupbackend.utils.PasswordHashes;
import com.example.signupbackend.utils.UnitNames;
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
public class UserServiceImpl implements UserService {
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private UnitMapper unitMapper;
    @Autowired
    private UnitCreateRequestMapper unitCreateRequestMapper;
    @Autowired
    private UserUnitBindingMapper bindingMapper;
    @Autowired
    private AthleteMapper athleteMapper;
    @Autowired
    private UserIdentityChangeLogMapper identityChangeLogMapper;
    @Autowired
    private SmsVerificationService smsVerificationService;

    @Override
    public Map<String, Object> login(String username, String password) {
        Map<String, Object> result = new HashMap<>();
        User user = findByLoginCredential(username);

        if (user == null) {
            result.put("error", "INVALID_CREDENTIALS");
            return result;
        }

        if (!PasswordHashes.matches(password, user.getPassword())) {
            result.put("error", "INVALID_CREDENTIALS");
            return result;
        }

        if (user.getEnabled() == null || user.getEnabled() == 0) {
            result.put("error", "ACCOUNT_DISABLED");
            return result;
        }

        if (!PasswordHashes.isEncoded(user.getPassword())) {
            String encodedPassword = PasswordHashes.encode(password);
            if (userMapper.upgradeLegacyPassword(user.getId(), user.getPassword(), encodedPassword) == 1) {
                user.setPassword(encodedPassword);
            } else {
                // Another login may have upgraded this record, or a password reset may have won the race.
                user = userMapper.findById(user.getId());
                if (user == null || !PasswordHashes.matches(password, user.getPassword())) {
                    result.put("error", "INVALID_CREDENTIALS");
                    return result;
                }
                if (user.getEnabled() == null || user.getEnabled() == 0) {
                    result.put("error", "ACCOUNT_DISABLED");
                    return result;
                }
            }
        }

        result.put("user", user);

        if (user.getUnitId() != null) {
            Unit unit = unitMapper.findById(user.getUnitId());
            result.put("unit", unit);
        }

        result.put("error", null);
        return result;
    }

    @Override
    public Map<String, Object> getCurrentSession(User currentUser) {
        Map<String, Object> result = new HashMap<>();
        if (currentUser == null || currentUser.getId() == null) {
            result.put("error", "UNAUTHORIZED");
            return result;
        }

        User user = userMapper.findById(currentUser.getId());
        if (user == null || user.getEnabled() == null || user.getEnabled() == 0) {
            result.put("error", "ACCOUNT_DISABLED");
            return result;
        }

        result.put("user", user);
        if (user.getUnitId() != null) {
            result.put("unit", unitMapper.findById(user.getUnitId()));
        } else {
            result.put("unit", null);
        }
        result.put("error", null);
        return result;
    }

    private User findByLoginCredential(String credential) {
        String normalizedCredential = blankToNull(credential);
        if (normalizedCredential == null) {
            return null;
        }

        User user = userMapper.findByUsername(normalizedCredential);
        if (user != null) {
            return user;
        }

        user = userMapper.findByPhone(normalizedCredential);
        if (user != null) {
            return user;
        }

        return userMapper.findByIdCard(IdCardUtils.normalize(normalizedCredential));
    }

    @Override
    @Transactional
    public Map<String, Object> register(String nickname, String realName, String phone, String idCard, String gender, LocalDate birthdate, String password) {
        Map<String, Object> result = new HashMap<>();

        String normalizedPhone = blankToNull(phone);
        String normalizedIdCard = IdCardUtils.normalize(idCard);
        String normalizedName = blankToNull(realName);
        String idGender = IdCardUtils.gender(normalizedIdCard);
        LocalDate idBirthdate = IdCardUtils.birthdate(normalizedIdCard);
        String normalizedGender = blankToDefault(idGender, normalizeGender(gender));
        LocalDate normalizedBirthdate = idBirthdate == null ? birthdate : idBirthdate;
        String idCardError = IdCardUtils.validate(normalizedIdCard);

        if (normalizedPhone == null) {
            result.put("error", "PHONE_EMPTY");
            return result;
        }

        if (normalizedName == null) {
            result.put("error", "REAL_NAME_EMPTY");
            return result;
        }

        if (!idCardError.isEmpty()) {
            result.put("error", "ID_CARD_INVALID");
            result.put("message", idCardError);
            return result;
        }

        if (birthdate != null && idBirthdate != null && !birthdate.equals(idBirthdate)) {
            result.put("error", "BIRTHDATE_MISMATCH");
            return result;
        }

        if (normalizedGender == null) {
            result.put("error", "GENDER_EMPTY");
            return result;
        }

        if (normalizedBirthdate == null) {
            result.put("error", "BIRTHDATE_EMPTY");
            return result;
        }

        if (password == null || password.length() < 6) {
            result.put("error", "PASSWORD_TOO_SHORT");
            return result;
        }

        if (userMapper.findByPhone(normalizedPhone) != null || userMapper.findByUsername(normalizedPhone) != null) {
            result.put("error", "PHONE_EXISTS");
            return result;
        }

        if (userMapper.findByIdCard(normalizedIdCard) != null || userMapper.findByUsername(normalizedIdCard) != null) {
            result.put("error", "ID_CARD_EXISTS");
            return result;
        }

        User user = new User();
        user.setUsername(normalizedPhone);
        user.setPhone(normalizedPhone);
        user.setPassword(PasswordHashes.encode(password));
        user.setNickname(blankToDefault(nickname, normalizedName));
        user.setRealName(normalizedName);
        String identityType = IdentityDocumentUtils.inferSupportedType(normalizedIdCard);
        user.setIdentityType(identityType);
        user.setIssuingCountry(IdentityDocumentUtils.fixedCountry(identityType));
        user.setIdCard(normalizedIdCard);
        user.setGender(normalizedGender);
        user.setBirthdate(normalizedBirthdate);
        user.setRole("user");
        user.setUserType("athlete");
        user.setEnabled(1);

        userMapper.insert(user);
        result.put("user", user);
        result.put("error", null);
        return result;
    }

    @Override
    @Transactional
    public Map<String, Object> registerUnitApplicant(Map<String, String> request) {
        return createUnitAccount(request, null);
    }

    // Only called in the WeChat binding transaction with a server-verified phone.
    Map<String, Object> createUnitAccount(Map<String, String> request, String verifiedPhone) {
        Map<String, Object> result = new HashMap<>();

        String realName = blankToNull(request == null ? null : request.get("realName"));
        String phone = verifiedPhone != null ? verifiedPhone : blankToNull(request == null ? null : request.get("phone"));
        String smsCode = blankToNull(request == null ? null : request.get("smsCode"));
        String password = request == null ? null : request.get("password");
        String unitName = UnitNames.normalize(request == null ? null : request.get("unitName"));
        String unitType = blankToDefault(request == null ? null : request.get("unitType"), "学校");
        String area = blankToNull(request == null ? null : request.get("area"));
        String address = blankToNull(request == null ? null : request.get("address"));
        String contactPerson = blankToDefault(request == null ? null : request.get("contactPerson"), realName);
        String contactPhone = blankToDefault(request == null ? null : request.get("contactPhone"), phone);

        if (realName == null) {
            result.put("error", "REAL_NAME_EMPTY");
            return result;
        }
        if (phone == null) {
            result.put("error", "PHONE_EMPTY");
            return result;
        }
        try {
            phone = smsVerificationService.normalizePhone(phone);
        } catch (IllegalArgumentException e) {
            result.put("error", "PHONE_INVALID");
            return result;
        }
        if (verifiedPhone == null && smsCode == null) {
            result.put("error", "SMS_CODE_REQUIRED");
            return result;
        }
        if (password == null || password.length() < 6) {
            result.put("error", "PASSWORD_TOO_SHORT");
            return result;
        }
        if (unitName == null) {
            result.put("error", "UNIT_NAME_EMPTY");
            return result;
        }
        if (contactPerson == null) {
            result.put("error", "CONTACT_PERSON_EMPTY");
            return result;
        }
        if (contactPhone == null) {
            result.put("error", "CONTACT_PHONE_EMPTY");
            return result;
        }
        if (userMapper.findByPhone(phone) != null || userMapper.findByUsername(phone) != null) {
            result.put("error", "PHONE_EXISTS");
            return result;
        }
        if (unitMapper.findByName(unitName) != null) {
            result.put("error", "UNIT_EXISTS");
            return result;
        }

        if (verifiedPhone == null) {
            Long verificationId = smsVerificationService.verifyCode(
                    phone, SmsVerificationService.PURPOSE_REGISTER, smsCode);
            if (verificationId == null) {
                result.put("error", "SMS_CODE_INVALID");
                return result;
            }
            smsVerificationService.consumeCode(verificationId);
        }

        User user = new User();
        user.setUsername(phone);
        user.setPhone(phone);
        user.setPassword(PasswordHashes.encode(password));
        user.setNickname(realName);
        user.setRealName(realName);
        user.setRole("user");
        user.setUserType("unit_applicant");
        user.setEnabled(1);
        userMapper.insert(user);

        UnitCreateRequest unitRequest = new UnitCreateRequest();
        unitRequest.setUserId(user.getId());
        unitRequest.setName(unitName);
        unitRequest.setType(unitType);
        unitRequest.setContactPerson(contactPerson);
        unitRequest.setContactPhone(contactPhone);
        unitRequest.setArea(area);
        unitRequest.setAddress(address);
        unitRequest.setStatus("approved");
        unitCreateRequestMapper.insert(unitRequest);
        Unit unit = createUnitForApplicant(unitRequest);
        approveUnitCreateRequest(unitRequest, unit, user);

        result.put("user", userMapper.findById(user.getId()));
        result.put("unit", unit);
        result.put("unitCreateRequest", unitCreateRequestMapper.findById(unitRequest.getId()));
        result.put("error", null);
        return result;
    }

    @Override
    public void sendSmsCode(String phone, String purpose, String clientIp) {
        smsVerificationService.sendCode(phone, purpose, clientIp);
    }

    @Override
    @Transactional
    public void resetPasswordBySms(String rawPhone, String smsCode, String newPassword) {
        String phone = smsVerificationService.normalizePhone(rawPhone);
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("密码长度不能少于6位");
        }

        Long verificationId = smsVerificationService.verifyCode(
                phone, SmsVerificationService.PURPOSE_RESET_PASSWORD, smsCode);
        if (verificationId == null) {
            throw new IllegalArgumentException("验证码错误或已过期");
        }

        User user = userMapper.findByPhone(phone);
        if (user == null) {
            throw new IllegalArgumentException("手机号或验证码不正确");
        }

        smsVerificationService.consumeCode(verificationId);
        userMapper.updatePassword(user.getId(), PasswordHashes.encode(newPassword));
    }

    private Unit createUnitForApplicant(UnitCreateRequest unitRequest) {
        Unit unit = new Unit();
        unit.setName(UnitNames.normalize(unitRequest.getName()));
        unit.setType(unitRequest.getType());
        unit.setContactPerson(unitRequest.getContactPerson());
        unit.setContactPhone(unitRequest.getContactPhone());
        unit.setArea(unitRequest.getArea());
        unit.setAddress(unitRequest.getAddress());
        unitMapper.insert(unit);
        return unit;
    }

    private void approveUnitCreateRequest(UnitCreateRequest unitRequest, Unit unit, User user) {
        LocalDateTime reviewedAt = LocalDateTime.now();
        unitRequest.setStatus("approved");
        unitRequest.setRejectReason(null);
        unitRequest.setReviewerId(user.getId());
        unitRequest.setCreatedUnitId(unit.getId());

        UserUnitBinding binding = new UserUnitBinding();
        binding.setUserId(user.getId());
        binding.setUnitId(unit.getId());
        binding.setStatus("active");
        binding.setSourceRequestId(unitRequest.getId());
        binding.setSourceType("unit_create_request");
        binding.setReviewerId(user.getId());
        binding.setReviewedAt(reviewedAt);
        bindingMapper.insert(binding);

        userMapper.updateUnitId(user.getId(), unit.getId());
        userMapper.updateUserType(user.getId(), "unit_admin");
        unitCreateRequestMapper.updateAudit(unitRequest);
    }

    @Override
    public User findById(Long id) {
        return userMapper.findById(id);
    }

    @Override
    public User findByUsernameOrPhone(String username) {
        return userMapper.findByUsernameOrPhone(username);
    }

    @Override
    public List<User> findAll() {
        return userMapper.findAll();
    }

    @Override
    public List<User> findByConditions(String role, Long unitId, String keyword) {
        return userMapper.findByConditions(role, unitId, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(String role, Long unitId, String keyword, int page, int size) {
        return findByConditionsWithPage(role, unitId, keyword, null, null, null, page, size);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(String role, Long unitId, String keyword,
                                                        String username, String nickname, String phone,
                                                        int page, int size) {
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
        int offset = (page - 1) * size;
        List<User> users = userMapper.findByConditionsWithPage(
                role, unitId, keyword, username, nickname, phone, offset, size);
        int total = userMapper.countByConditions(role, unitId, keyword, username, nickname, phone);

        Map<String, Object> result = new HashMap<>();
        result.put("list", users);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createUser(User user) {
        if (user == null) {
            throw new IllegalArgumentException("用户信息不能为空");
        }
        String role = blankToNull(user.getRole());
        if (!"admin".equals(role) && !"organizer".equals(role)) {
            throw new IllegalArgumentException("运动员和单位账号必须由本人注册或单位申请流程创建");
        }
        String phone = blankToNull(user.getPhone());
        if (phone == null) {
            throw new IllegalArgumentException("请填写手机号，手机号将作为登录账号");
        }
        assertPhoneAvailable(phone, null);
        user.setPhone(phone);
        user.setUsername(phone);
        user.setRole(role);
        user.setUserType(null);
        user.setUnitId(null);
        prepareUserForSave(user, false);
        user.setPassword(PasswordHashes.encode(user.getPassword()));
        userMapper.insert(user);
    }

    @Override
    public void updateUser(User user) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        User existing = userMapper.findById(user.getId());
        if (existing == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        if (user.getUsername() != null && !Objects.equals(user.getUsername(), existing.getUsername())) {
            throw new IllegalArgumentException("登录账号不可通过普通用户编辑修改");
        }
        if (user.getIdCard() != null && !user.getIdCard().isBlank()
                && !Objects.equals(IdCardUtils.normalize(user.getIdCard()), existing.getIdCard())) {
            throw new IllegalArgumentException("证件资料请由本人在个人信息中更正");
        }
        user.setUsername(existing.getUsername());
        // Profile edits must not restore a stale credential after a concurrent reset or login upgrade.
        user.setPassword(null);
        user.setIdentityType(existing.getIdentityType());
        user.setIssuingCountry(existing.getIssuingCountry());
        user.setIdCard(existing.getIdCard());
        user.setGender(existing.getGender());
        user.setBirthdate(existing.getBirthdate());
        user.setAvatarUrl(existing.getAvatarUrl());
        user.setRole(existing.getRole());
        user.setUserType(existing.getUserType());
        user.setEnabled(existing.getEnabled());
        // 单位归属由审核后的 user_unit_binding 维护，后台普通编辑不可直接改写。
        user.setUnitId(existing.getUnitId());
        prepareUserForSave(user, false);
        userMapper.update(user);
    }

    @Override
    public void updateUserInfo(User user) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        User existing = userMapper.findById(user.getId());
        if (existing == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        if (user.getUsername() != null && !Objects.equals(user.getUsername(), existing.getUsername())) {
            throw new IllegalArgumentException("登录账号不可通过普通用户编辑修改");
        }
        if (user.getIdCard() != null && !user.getIdCard().isBlank()
                && !Objects.equals(IdCardUtils.normalize(user.getIdCard()), existing.getIdCard())) {
            throw new IllegalArgumentException("证件资料请由本人在个人信息中更正");
        }

        String nextRole = blankToDefault(user.getRole(), existing.getRole());
        String requestedUserType = blankToNull(user.getUserType());
        String nextUserType = requestedUserType == null ? existing.getUserType() : requestedUserType;
        boolean existingAthlete = isAthleteAccount(existing);
        if (existingAthlete
                && (!"user".equals(nextRole) || (nextUserType != null && !"athlete".equals(nextUserType)))) {
            throw new IllegalArgumentException("运动员账号类型不可由后台直接调整");
        }
        if (!existingAthlete && "athlete".equals(nextUserType)) {
            throw new IllegalArgumentException("运动员账号必须由本人实名注册创建");
        }

        // 此旧接口仍允许后台维护昵称、联系方式、角色与启用状态；实名、账号类型和单位绑定保持受控。
        user.setNickname(blankToDefault(user.getNickname(), existing.getNickname()));
        user.setPhone(blankToDefault(user.getPhone(), existing.getPhone()));
        user.setRole(nextRole);
        user.setUserType(nextUserType);
        user.setEnabled(user.getEnabled() == null ? existing.getEnabled() : user.getEnabled());
        user.setUnitId(existing.getUnitId());
        userMapper.updateWithoutPassword(user);
    }

    @Override
    @Transactional
    public User updateCurrentUserInfo(User payload, User currentUser) {
        requireLogin(currentUser);
        User user = userMapper.findById(currentUser.getId());
        if (user == null) {
            throw new IllegalArgumentException("用户不存在");
        }

        String nextNickname = blankToDefault(payload == null ? null : payload.getNickname(), user.getNickname());
        String nextRealName = blankToDefault(payload == null ? null : payload.getRealName(), user.getRealName());
        String nextPhone = payload == null ? user.getPhone() : blankToNull(payload.getPhone());
        String rawNextIdCard = payload == null ? user.getIdCard() : payload.getIdCard();
        String nextIdCard = rawNextIdCard;
        String nextIdentityType = user.getIdentityType();
        String nextIssuingCountry = user.getIssuingCountry();
        String nextGender = payload == null ? user.getGender() : blankToDefault(payload.getGender(), user.getGender());
        LocalDate nextBirthdate = payload == null || payload.getBirthdate() == null ? user.getBirthdate() : payload.getBirthdate();
        boolean requiresIdentity = isAthleteAccount(user);

        if (nextNickname == null || nextNickname.isBlank()) {
            throw new IllegalArgumentException("请填写昵称");
        }
        if (requiresIdentity && (nextRealName == null || nextRealName.isBlank())) {
            throw new IllegalArgumentException("请填写真实姓名");
        }
        if (requiresIdentity || (nextIdCard != null && !nextIdCard.isBlank())) {
            if (IdentityDocumentUtils.PASSPORT.equals(user.getIdentityType())) {
                IdentityDocumentUtils.IdentityDocument identity = IdentityDocumentUtils.normalizeAndValidateManual(
                        user.getIdentityType(),
                        user.getIssuingCountry(),
                        rawNextIdCard
                );
                nextIdCard = identity.number();
                nextIdentityType = identity.type();
                nextIssuingCountry = identity.country();
            } else {
                nextIdCard = IdCardUtils.normalize(rawNextIdCard);
                String idCardError = IdCardUtils.validate(nextIdCard);
                if (!idCardError.isEmpty()) {
                    throw new IllegalArgumentException(idCardError);
                }
                nextIdentityType = IdentityDocumentUtils.inferSupportedType(nextIdCard);
                nextIssuingCountry = IdentityDocumentUtils.fixedCountry(nextIdentityType);
            }
        }
        LocalDate idBirthdate = IdCardUtils.birthdate(nextIdCard);
        String idGender = IdCardUtils.gender(nextIdCard);
        if (idBirthdate != null) {
            if (payload != null && payload.getBirthdate() != null && !payload.getBirthdate().equals(idBirthdate)) {
                throw new IllegalArgumentException("出生日期与身份证号不一致");
            }
            nextBirthdate = idBirthdate;
        }
        if (!idGender.isBlank()) {
            nextGender = idGender;
        } else {
            nextGender = normalizeGender(nextGender);
        }
        if (requiresIdentity && (nextGender == null || nextGender.isBlank())) {
            throw new IllegalArgumentException("请选择性别");
        }
        if (requiresIdentity && nextBirthdate == null) {
            throw new IllegalArgumentException("请填写出生日期");
        }
        assertPhoneAvailable(nextPhone, user.getId());
        assertIdCardAvailableForUser(nextIdCard, user.getId());

        String oldPhone = user.getPhone();
        String oldIdCard = user.getIdCard();
        String oldIdentityType = user.getIdentityType();
        String oldIssuingCountry = user.getIssuingCountry();
        String normalizedOldIdentityType = effectiveIdentityType(oldIdentityType, oldIdCard);
        String normalizedOldIssuingCountry = effectiveIssuingCountry(oldIssuingCountry, normalizedOldIdentityType);
        String normalizedNextIdentityType = effectiveIdentityType(nextIdentityType, nextIdCard);
        String normalizedNextIssuingCountry = effectiveIssuingCountry(nextIssuingCountry, normalizedNextIdentityType);
        boolean identityChanged = !Objects.equals(blankToNull(oldIdCard), blankToNull(nextIdCard))
                || !Objects.equals(normalizedOldIdentityType, normalizedNextIdentityType)
                || !Objects.equals(normalizedOldIssuingCountry, normalizedNextIssuingCountry);
        int releasedBindingCount = 0;
        boolean reLoginRequired = false;

        if (identityChanged) {
            UserIdentityChangeLog changeLog = new UserIdentityChangeLog();
            changeLog.setUserId(user.getId());
            changeLog.setOldIdentityType(oldIdentityType);
            changeLog.setOldIssuingCountry(oldIssuingCountry);
            changeLog.setOldIdCard(oldIdCard);
            changeLog.setNewIdentityType(normalizedNextIdentityType);
            changeLog.setNewIssuingCountry(normalizedNextIssuingCountry);
            changeLog.setNewIdCard(blankToNull(nextIdCard));
            changeLog.setReason("用户自助更正证件信息");
            changeLog.setReleasedBindingCount(0);
            identityChangeLogMapper.insert(changeLog);

            if (requiresIdentity) {
                releasedBindingCount = bindingMapper.unbindActiveByUserId(user.getId(), "用户自助更正证件信息");
                if (releasedBindingCount > 0) {
                    userMapper.updateUnitId(user.getId(), null);
                }
                identityChangeLogMapper.updateReleasedBindingCount(changeLog.getId(), releasedBindingCount);
            }
        }

        user.setNickname(nextNickname.trim());
        user.setRealName(nextRealName == null ? null : nextRealName.trim());
        user.setPhone(nextPhone);
        user.setIdentityType(blankToNull(nextIdCard) == null ? user.getIdentityType() : nextIdentityType);
        user.setIssuingCountry(blankToNull(nextIdCard) == null ? user.getIssuingCountry() : nextIssuingCountry);
        user.setIdCard(blankToNull(nextIdCard));
        user.setGender(blankToNull(nextIdCard) == null ? user.getGender() : nextGender);
        user.setBirthdate(blankToNull(nextIdCard) == null ? user.getBirthdate() : nextBirthdate);
        user.setAvatarUrl(blankToDefault(payload == null ? null : payload.getAvatarUrl(), user.getAvatarUrl()));
        if (oldPhone != null && oldPhone.equals(user.getUsername()) && nextPhone != null && !oldPhone.equals(nextPhone)) {
            user.setUsername(nextPhone);
        } else if (identityChanged && oldIdCard != null && oldIdCard.equals(user.getUsername())) {
            if (nextPhone == null || nextPhone.isBlank()) {
                throw new IllegalArgumentException("更正证件信息前请先填写手机号，身份证登录账号将切换为手机号登录");
            }
            user.setUsername(nextPhone);
            reLoginRequired = true;
        }

        if (!identityChanged) {
            syncActiveAthleteProfile(user);
        }
        userMapper.updateProfile(user);
        User updatedUser = userMapper.findById(user.getId());
        if (updatedUser == null) {
            updatedUser = user;
        }
        updatedUser.setReleasedBindingCount(releasedBindingCount);
        updatedUser.setReLoginRequired(reLoginRequired);
        return updatedUser;
    }

    @Override
    public void changePassword(User currentUser, String oldPassword, String newPassword) {
        requireLogin(currentUser);
        User user = userMapper.findById(currentUser.getId());
        if (user == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        if (!PasswordHashes.matches(oldPassword, user.getPassword())) {
            throw new IllegalArgumentException("旧密码不正确");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("新密码至少 6 位");
        }
        userMapper.updatePassword(user.getId(), PasswordHashes.encode(newPassword));
    }

    @Override
    public void resetPassword(Long id, String newPassword) {
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("密码长度不能少于6位");
        }
        userMapper.updatePassword(id, PasswordHashes.encode(newPassword));
    }

    @Override
    public void updateRole(Long id, String role) {
        userMapper.updateRole(id, role);
    }

    @Override
    public void updateUserType(Long id, String userType) {
        userMapper.updateUserType(id, userType);
    }

    @Override
    public void deleteUser(Long id) {
        userMapper.delete(id);
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        userMapper.deleteBatch(ids);
    }
    
    @Override
    public void updateUnitIdToNullByUnitId(Long unitId) {
        userMapper.updateUnitIdToNullByUnitId(unitId);
    }
    
    @Override
    public List<User> findOrganizers() {
        return userMapper.findByRole("organizer");
    }

    private void prepareUserForSave(User user, boolean partialUpdate) {
        if (user == null) {
            return;
        }
        if ("user".equals(user.getRole()) && user.getUserType() == null) {
            user.setUserType(user.getUnitId() == null ? "athlete" : "unit_admin");
        }
        if (!partialUpdate && user.getEnabled() == null) {
            user.setEnabled(1);
        }
        if (user.getPhone() != null) {
            user.setPhone(blankToNull(user.getPhone()));
        }
        if (user.getRealName() != null) {
            user.setRealName(user.getRealName().trim());
        }
        if (user.getIdCard() != null && !user.getIdCard().isBlank()) {
            String idCard = IdCardUtils.normalize(user.getIdCard());
            String idCardError = IdCardUtils.validate(idCard);
            if (!idCardError.isEmpty()) {
                throw new IllegalArgumentException(idCardError);
            }
            LocalDate idBirthdate = IdCardUtils.birthdate(idCard);
            String idGender = IdCardUtils.gender(idCard);
            user.setIdCard(idCard);
            String identityType = IdentityDocumentUtils.inferSupportedType(idCard);
            user.setIdentityType(identityType);
            user.setIssuingCountry(IdentityDocumentUtils.fixedCountry(identityType));
            if (!idGender.isBlank()) {
                user.setGender(idGender);
            } else {
                user.setGender(normalizeGender(user.getGender()));
            }
            if (idBirthdate != null) {
                if (user.getBirthdate() != null && !user.getBirthdate().equals(idBirthdate)) {
                    throw new IllegalArgumentException("出生日期与身份证号不一致");
                }
                user.setBirthdate(idBirthdate);
            }
        }
    }

    private void syncActiveAthleteProfile(User user) {
        if (user.getIdCard() == null || user.getIdCard().isBlank()) {
            return;
        }
        List<UserUnitBinding> allBindings = bindingMapper.findByUserId(user.getId());
        if (allBindings == null || allBindings.isEmpty()) {
            UserUnitBinding legacyBinding = bindingMapper.findActiveByUserId(user.getId());
            allBindings = legacyBinding == null ? List.of() : List.of(legacyBinding);
        }
        List<UserUnitBinding> bindings = allBindings.stream()
                .filter(binding -> (binding.getStatus() == null || "active".equals(binding.getStatus())) && binding.getAthleteId() != null)
                .toList();
        for (UserUnitBinding binding : bindings) {
            Athlete owner = athleteMapper.findByUnitIdAndIdCard(binding.getUnitId(), user.getIdCard());
            if (owner != null && !Objects.equals(owner.getId(), binding.getAthleteId())) {
                throw new IllegalArgumentException("该证件号已被当前关联单位的其他运动员档案使用");
            }
        }
        for (UserUnitBinding binding : bindings) {
            Athlete athlete = athleteMapper.findById(binding.getAthleteId());
            if (athlete == null) {
                continue;
            }
            athlete.setName(user.getRealName());
            athlete.setIdentityType(user.getIdentityType());
            athlete.setIssuingCountry(user.getIssuingCountry());
            athlete.setIdCard(user.getIdCard());
            athlete.setGender(user.getGender());
            athlete.setBirthdate(user.getBirthdate());
            athlete.setPhone(user.getPhone());
            athleteMapper.update(athlete);
        }
    }

    private void assertPhoneAvailable(String phone, Long selfId) {
        if (phone == null || phone.isBlank()) {
            return;
        }
        User byPhone = userMapper.findByPhone(phone);
        if (byPhone != null && !Objects.equals(byPhone.getId(), selfId)) {
            throw new IllegalArgumentException("该手机号已被注册");
        }
        User byUsername = userMapper.findByUsername(phone);
        if (byUsername != null && !Objects.equals(byUsername.getId(), selfId)) {
            throw new IllegalArgumentException("该手机号已被其他账号作为登录账号使用");
        }
    }

    private void assertIdCardAvailableForUser(String idCard, Long selfId) {
        if (idCard == null || idCard.isBlank()) {
            return;
        }
        User byIdCard = userMapper.findByIdCard(idCard);
        if (byIdCard != null && !Objects.equals(byIdCard.getId(), selfId)) {
            throw new IllegalArgumentException("该身份证号已被注册");
        }
        User byUsername = userMapper.findByUsername(idCard);
        if (byUsername != null && !Objects.equals(byUsername.getId(), selfId)) {
            throw new IllegalArgumentException("该身份证号已被其他账号作为登录账号使用");
        }
    }

    private void requireLogin(User currentUser) {
        if (currentUser == null || currentUser.getId() == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new IllegalArgumentException("请先登录");
        }
    }

    private boolean isAthleteAccount(User user) {
        return user != null
                && "user".equals(user.getRole())
                && !"unit_admin".equals(user.getUserType())
                && !"unit_applicant".equals(user.getUserType());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String blankToDefault(String value, String defaultValue) {
        String normalized = blankToNull(value);
        return normalized == null ? defaultValue : normalized;
    }

    private String normalizeGender(String value) {
        String normalized = blankToNull(value);
        if (normalized == null) {
            return null;
        }
        if ("男".equals(normalized) || "M".equalsIgnoreCase(normalized) || "male".equalsIgnoreCase(normalized)) {
            return "男";
        }
        if ("女".equals(normalized) || "F".equalsIgnoreCase(normalized) || "female".equalsIgnoreCase(normalized)) {
            return "女";
        }
        return normalized;
    }

    private String effectiveIdentityType(String identityType, String idCard) {
        String normalizedType = IdentityDocumentUtils.normalizeType(identityType);
        if (normalizedType.isEmpty() || IdentityDocumentUtils.LEGACY_UNKNOWN.equals(normalizedType)) {
            return IdentityDocumentUtils.inferSupportedType(idCard);
        }
        return normalizedType;
    }

    private String effectiveIssuingCountry(String issuingCountry, String identityType) {
        String fixedCountry = IdentityDocumentUtils.fixedCountry(identityType);
        return fixedCountry.isBlank()
                ? IdentityDocumentUtils.normalizeCountry(issuingCountry)
                : fixedCountry;
    }
}
