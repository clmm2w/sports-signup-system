package com.example.signupbackend.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHashesTest {
    @Test
    void saltsPasswordsAndFitsTheExistingColumn() {
        String first = PasswordHashes.encode("same-password");
        String second = PasswordHashes.encode("same-password");
        assertNotEquals(first, second);
        assertTrue(first.length() <= 100);
        assertTrue(PasswordHashes.isEncoded(first));
        assertTrue(PasswordHashes.matches("same-password", first));
        assertFalse(PasswordHashes.matches("wrong-password", first));
        assertFalse(PasswordHashes.matches(first, first), "a stored hash is not a login credential");
    }

    @Test
    void preservesLongUnicodeAndLegacyShortOrEmptyPasswordsExactly() {
        String longPassword = "比赛🔐口令 ".repeat(40);
        String encoded = PasswordHashes.encode(longPassword);
        assertTrue(PasswordHashes.matches(longPassword, encoded));
        assertFalse(PasswordHashes.matches(longPassword + "x", encoded));
        for (String password : new String[]{"", "t", " CaseSensitive "}) {
            assertTrue(PasswordHashes.matches(password, password));
            assertTrue(PasswordHashes.matches(password, PasswordHashes.encode(password)));
        }
        assertFalse(PasswordHashes.matches("casesensitive", "CaseSensitive"));
        assertFalse(PasswordHashes.matches("CaseSensitive", " CaseSensitive "));
    }

    @Test
    void rejectsMissingAndMalformedRecordsWithoutPlaintextFallback() {
        assertFalse(PasswordHashes.matches(null, "legacy"));
        assertFalse(PasswordHashes.matches("input", null));
        assertThrows(IllegalArgumentException.class, () -> PasswordHashes.encode(null));
        for (String malformed : new String[]{"{pbkdf2-sha256-v1}bad!", "{pbkdf2-sha256-v1}AA=="}) {
            assertFalse(PasswordHashes.matches(malformed, malformed));
        }
    }
}
