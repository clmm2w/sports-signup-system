package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.*;
import com.example.signupbackend.service.impl.UserServiceImpl;
import com.example.signupbackend.utils.PasswordHashes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServicePasswordTest {
    @Mock private UserMapper users;
    @Mock private UnitMapper units;
    @Mock private UnitCreateRequestMapper unitRequests;
    @Mock private UserUnitBindingMapper bindings;
    @Mock private SmsVerificationService sms;
    @InjectMocks private UserServiceImpl service;

    @Test
    void successfulLegacyLoginUpgradesPasswordWithoutChangingTheResponse() {
        User user = user("old-password");
        when(users.findByUsername("athlete")).thenReturn(user);
        when(users.upgradeLegacyPassword(eq(1L), eq("old-password"), anyString())).thenReturn(1);

        Map<String, Object> response = service.login("athlete", "old-password");

        assertNull(response.get("error"));
        assertSame(user, response.get("user"));
        assertTrue(PasswordHashes.matches("old-password", user.getPassword()));
        assertTrue(PasswordHashes.isEncoded(user.getPassword()));
        verify(users, never()).updatePassword(any(), any());
    }

    @Test
    void wrongPasswordAndDisabledAccountNeverUpgradeStorage() {
        User user = user("old-password");
        when(users.findByUsername("athlete")).thenReturn(user);
        assertEquals("INVALID_CREDENTIALS", service.login("athlete", "wrong-password").get("error"));
        user.setEnabled(0);
        assertEquals("ACCOUNT_DISABLED", service.login("athlete", "old-password").get("error"));
        verify(users, never()).upgradeLegacyPassword(any(), any(), any());
    }

    @Test
    void hashedLoginDoesNotRewriteStorageOrAcceptTheStoredHash() {
        User user = user(PasswordHashes.encode("current-password"));
        when(users.findByUsername("athlete")).thenReturn(user);
        assertNull(service.login("athlete", "current-password").get("error"));
        assertEquals("INVALID_CREDENTIALS", service.login("athlete", user.getPassword()).get("error"));
        verify(users, never()).upgradeLegacyPassword(any(), any(), any());
    }

    @Test
    void concurrentPasswordResetCannotBeOverwrittenByLegacyUpgrade() {
        when(users.findByUsername("athlete")).thenReturn(user("old-password"));
        when(users.upgradeLegacyPassword(eq(1L), eq("old-password"), anyString())).thenReturn(0);
        when(users.findById(1L)).thenReturn(user(PasswordHashes.encode("new-password")));

        assertEquals("INVALID_CREDENTIALS", service.login("athlete", "old-password").get("error"));
        verify(users, never()).updatePassword(any(), any());
    }

    @Test
    void concurrentUpgradeByAnotherLoginIsRecheckedAndStillSucceeds() {
        when(users.findByUsername("athlete")).thenReturn(user("old-password"));
        when(users.upgradeLegacyPassword(eq(1L), eq("old-password"), anyString())).thenReturn(0);
        User upgraded = user(PasswordHashes.encode("old-password"));
        when(users.findById(1L)).thenReturn(upgraded);

        assertSame(upgraded, service.login("athlete", "old-password").get("user"));
        verify(users, never()).updatePassword(any(), any());
    }

    @Test
    void phoneAndIdentityCardRemainValidLoginCredentials() {
        String encoded = PasswordHashes.encode("current-password");
        User user = user(encoded);
        when(users.findByPhone("13900000001")).thenReturn(user);
        assertSame(user, service.login("13900000001", "current-password").get("user"));
        when(users.findByIdCard("11010519491231002X")).thenReturn(user);
        assertSame(user, service.login("11010519491231002x", "current-password").get("user"));
        verify(users).findByUsername("13900000001");
        verify(users).findByUsername("11010519491231002x");
    }

    @Test
    void athleteRegistrationStoresOnlyAHash() {
        Map<String, Object> response = service.register("运动员", "运动员", "13900000001",
                "11010519491231002X", "女", null, "new-password");

        assertNull(response.get("error"));
        assertInsertedPassword("new-password");
    }

    @Test
    void unitApplicantRegistrationStoresOnlyAHash() {
        when(sms.normalizePhone("13900000001")).thenReturn("13900000001");
        when(sms.verifyCode("13900000001", SmsVerificationService.PURPOSE_REGISTER, "123456"))
                .thenReturn(9L);
        Map<String, Object> response = service.registerUnitApplicant(Map.of(
                "realName", "报名人", "phone", "13900000001", "smsCode", "123456",
                "password", "new-password", "unitName", "测试学校"));

        assertNull(response.get("error"));
        assertInsertedPassword("new-password");
        verify(sms).consumeCode(9L);
    }

    @Test
    void staffCreationStoresOnlyAHash() {
        User user = user("new-password");
        user.setRole("organizer");
        user.setPhone("13900000001");
        service.createUser(user);
        assertInsertedPassword("new-password");
    }

    @Test
    void smsResetStoresOnlyAHash() {
        when(sms.normalizePhone("13900000001")).thenReturn("13900000001");
        when(sms.verifyCode("13900000001", SmsVerificationService.PURPOSE_RESET_PASSWORD, "123456"))
                .thenReturn(9L);
        when(users.findByPhone("13900000001")).thenReturn(user("old-password"));
        service.resetPasswordBySms("13900000001", "123456", "new-password");
        assertUpdatedPassword("new-password");
        verify(sms).consumeCode(9L);
    }

    @Test
    void selfPasswordChangeVerifiesLegacyAndHashedPasswordsAndStoresAHash() {
        User current = user("old-password");
        when(users.findById(1L)).thenReturn(current);
        service.changePassword(current, "old-password", "new-password");
        assertUpdatedPassword("new-password");

        clearInvocations(users);
        current.setPassword(PasswordHashes.encode("new-password"));
        assertThrows(IllegalArgumentException.class,
                () -> service.changePassword(current, current.getPassword(), "another-password"));
        verify(users, never()).updatePassword(any(), any());
        service.changePassword(current, "new-password", "another-password");
        assertUpdatedPassword("another-password");
    }

    @Test
    void administratorResetStoresOnlyAHash() {
        service.resetPassword(1L, "new-password");
        assertUpdatedPassword("new-password");
    }

    @Test
    void ordinaryEditingDoesNotCopyAStaleCredentialIntoTheUpdate() {
        String encoded = PasswordHashes.encode("existing-password");
        User stored = user(encoded);
        when(users.findById(1L)).thenReturn(stored);
        User request = new User(); request.setId(1L); request.setPassword("forged-password");
        service.updateUser(request);
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).update(saved.capture());
        assertNull(saved.getValue().getPassword());
        assertEquals(encoded, stored.getPassword());
    }

    @Test
    void ordinaryEditingSqlCannotOverwriteAConcurrentPasswordReset() throws Exception {
        var update = UserMapper.class.getMethod("update", User.class)
                .getAnnotation(org.apache.ibatis.annotations.Update.class);
        String sql = String.join(" ", update.value()).toLowerCase(java.util.Locale.ROOT);
        assertFalse(sql.contains("password"), "only dedicated credential updates may write the password column");
        assertTrue(sql.contains("where id = #{id}"));
    }

    private void assertInsertedPassword(String password) {
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).insert(saved.capture());
        assertTrue(PasswordHashes.isEncoded(saved.getValue().getPassword()));
        assertTrue(PasswordHashes.matches(password, saved.getValue().getPassword()));
    }

    private void assertUpdatedPassword(String password) {
        ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
        verify(users).updatePassword(eq(1L), saved.capture());
        assertTrue(PasswordHashes.isEncoded(saved.getValue()));
        assertTrue(PasswordHashes.matches(password, saved.getValue()));
    }

    private User user(String password) {
        User user = new User(); user.setId(1L); user.setUsername("athlete"); user.setPassword(password);
        user.setRole("user"); user.setUserType("athlete"); user.setEnabled(1); return user;
    }
}
