package com.example.signupbackend.utils;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdCardUtilsTest {
    @Test
    void validatesMainlandIdCardAndExtractsProfileFields() {
        String idCard = "11010519491231002X";

        assertEquals("", IdCardUtils.validate(idCard));
        assertEquals(LocalDate.of(1949, 12, 31), IdCardUtils.birthdate(idCard));
        assertEquals("女", IdCardUtils.gender(idCard));
    }

    @Test
    void validatesHongKongIdCardWithOptionalBrackets() {
        assertEquals("A1234563", IdCardUtils.normalize("A123456(3)"));
        assertEquals("", IdCardUtils.validate("A123456(3)"));
        assertEquals("", IdCardUtils.validate("AB9876543"));
        assertEquals("香港身份证号校验位不正确", IdCardUtils.validate("A1234564"));
        assertNull(IdCardUtils.birthdate("A123456(3)"));
        assertEquals("", IdCardUtils.gender("A123456(3)"));
    }

    @Test
    void validatesMacauIdCardAfterRemovingSeparators() {
        assertEquals("12345678", IdCardUtils.normalize("1/234567/8"));
        assertEquals("", IdCardUtils.validate("1/234567/8"));
        assertNull(IdCardUtils.birthdate("1/234567/8"));
        assertEquals("", IdCardUtils.gender("1/234567/8"));
    }

    @Test
    void validatesHomeReturnPermitWithoutProfileFields() {
        assertEquals("", IdCardUtils.validate("H60673130"));
        assertEquals("", IdCardUtils.validate("M12345678"));
        assertNull(IdCardUtils.birthdate("H60673130"));
        assertEquals("", IdCardUtils.gender("H60673130"));
    }

    @Test
    void rejectsUnknownDocumentNumberFormat() {
        assertTrue(IdCardUtils.validate("ABC123").contains("证件号格式不正确"));
    }

    @Test
    void batchImportValidationOnlyAcceptsMainlandIdCard() {
        assertEquals("", IdCardUtils.validateMainlandForBatchImport("11010519491231002X"));
        assertEquals("批量导入仅支持大陆居民身份证", IdCardUtils.validateMainlandForBatchImport("A123456(3)"));
        assertEquals("批量导入仅支持大陆居民身份证", IdCardUtils.validateMainlandForBatchImport("1/234567/8"));
        assertEquals("批量导入仅支持大陆居民身份证", IdCardUtils.validateMainlandForBatchImport("H60673130"));
        assertEquals("身份证号校验位不正确", IdCardUtils.validateMainlandForBatchImport("110105194912310021"));
    }
}
