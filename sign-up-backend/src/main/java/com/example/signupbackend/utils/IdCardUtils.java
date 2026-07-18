package com.example.signupbackend.utils;

import java.time.DateTimeException;
import java.time.LocalDate;

public final class IdCardUtils {
    private static final int[] FACTORS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECKS = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    private IdCardUtils() {
    }

    public static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase()
                .replaceAll("[\\s()（）/\\-]", "");
    }

    public static LocalDate birthdate(String value) {
        String card = normalize(value);
        try {
            if (card.matches("\\d{17}[\\dX]")) {
                return LocalDate.of(
                        Integer.parseInt(card.substring(6, 10)),
                        Integer.parseInt(card.substring(10, 12)),
                        Integer.parseInt(card.substring(12, 14))
                );
            }
            if (card.matches("\\d{15}")) {
                return LocalDate.of(
                        Integer.parseInt("19" + card.substring(6, 8)),
                        Integer.parseInt(card.substring(8, 10)),
                        Integer.parseInt(card.substring(10, 12))
                );
            }
        } catch (DateTimeException | NumberFormatException ignored) {
            return null;
        }
        return null;
    }

    public static String validate(String value) {
        String card = normalize(value);
        if (card.isEmpty()) return "证件号不能为空";
        if (isMainlandIdCardFormat(card)) {
            if (birthdate(card) == null) return "身份证号中的出生日期无效";
            if (card.length() == 18 && !isValidChecksum(card)) return "身份证号校验位不正确";
            return "";
        }
        if (isHongKongIdCardFormat(card)) {
            return isValidHongKongChecksum(card) ? "" : "香港身份证号校验位不正确";
        }
        if (isMacauIdCardFormat(card)) {
            return "";
        }
        if (isHomeReturnPermitFormat(card)) {
            return "";
        }
        return "证件号格式不正确，应为大陆居民身份证、香港身份证、澳门居民身份证或港澳居民来往内地通行证";
    }

    public static String validateMainlandForBatchImport(String value) {
        String card = normalize(value);
        if (card.isEmpty()) return "身份证号不能为空";
        if (!isMainlandIdCardFormat(card) || birthdate(card) == null) {
            return "批量导入仅支持大陆居民身份证";
        }
        if (card.length() == 18 && !isValidChecksum(card)) return "身份证号校验位不正确";
        return "";
    }

    public static String gender(String value) {
        String card = normalize(value);
        if (card.matches("\\d{17}[\\dX]")) {
            return ((card.charAt(16) - '0') % 2 == 1) ? "男" : "女";
        }
        if (card.matches("\\d{15}")) {
            return ((card.charAt(14) - '0') % 2 == 1) ? "男" : "女";
        }
        return "";
    }

    private static boolean isValidChecksum(String card) {
        int sum = 0;
        for (int i = 0; i < FACTORS.length; i++) {
            sum += (card.charAt(i) - '0') * FACTORS[i];
        }
        return CHECKS[sum % 11] == card.charAt(17);
    }

    private static boolean isMainlandIdCardFormat(String card) {
        return card.matches("\\d{15}") || card.matches("\\d{17}[\\dX]");
    }

    private static boolean isHongKongIdCardFormat(String card) {
        return card.matches("[A-Z]{1,2}\\d{6}[0-9A]");
    }

    private static boolean isMacauIdCardFormat(String card) {
        return card.matches("[157]\\d{7}");
    }

    private static boolean isHomeReturnPermitFormat(String card) {
        return card.matches("[HM]\\d{8}");
    }

    private static boolean isValidHongKongChecksum(String card) {
        String body = card.substring(0, card.length() - 1);
        int sum = 0;
        int index = 0;
        if (body.length() == 7) {
            sum += 36 * 9;
        } else {
            sum += letterValue(body.charAt(index++)) * 9;
        }
        sum += letterValue(body.charAt(index++)) * 8;
        for (int weight = 7; weight >= 2; weight--) {
            sum += (body.charAt(index++) - '0') * weight;
        }

        int check = 11 - (sum % 11);
        char expected = check == 11 ? '0' : (check == 10 ? 'A' : (char) ('0' + check));
        return expected == card.charAt(card.length() - 1);
    }

    private static int letterValue(char letter) {
        return letter - 'A' + 10;
    }
}
