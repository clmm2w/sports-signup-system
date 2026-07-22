package com.example.signupbackend.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdentityDocumentUtilsTest {
    @Test
    void acceptsPassportWithIsoCountryAndNormalizesNumber() {
        IdentityDocumentUtils.IdentityDocument identity = IdentityDocumentUtils.normalizeAndValidateManual(
                IdentityDocumentUtils.PASSPORT,
                "au",
                " p 1234567 "
        );

        assertEquals(IdentityDocumentUtils.PASSPORT, identity.type());
        assertEquals("AU", identity.country());
        assertEquals("P1234567", identity.number());
    }

    @Test
    void rejectsPassportWithoutKnownCountry() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> IdentityDocumentUtils.normalizeAndValidateManual(
                        IdentityDocumentUtils.PASSPORT,
                        "XX",
                        "P1234567"
                ));

        assertEquals("请选择列表中的签发国家或地区", error.getMessage());
    }

    @Test
    void rejectsPassportWithoutExplicitType() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> IdentityDocumentUtils.normalizeAndValidateManual(null, "AU", "P1234567"));

        assertTrue(error.getMessage().contains("香港身份证号校验位不正确"));
    }

    @Test
    void assignsFixedCountryToKnownRegionalDocuments() {
        IdentityDocumentUtils.IdentityDocument identity = IdentityDocumentUtils.normalizeAndValidateManual(
                IdentityDocumentUtils.HONG_KONG_ID_CARD,
                "US",
                "A123456(3)"
        );

        assertEquals("HK", identity.country());
        assertEquals("A1234563", identity.number());
    }
}
