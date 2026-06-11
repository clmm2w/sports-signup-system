package com.example.signupbackend.utils;

import java.time.DateTimeException;
import java.time.LocalDate;

public final class IdCardUtils {
    private static final int[] FACTORS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECKS = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    private IdCardUtils() {
    }

    public static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase();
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
        if (card.isEmpty()) return "身份证号不能为空";
        if (!card.matches("\\d{15}") && !card.matches("\\d{17}[\\dX]")) {
            return "身份证号格式不正确，应为15位或18位身份证号";
        }
        if (birthdate(card) == null) return "身份证号中的出生日期无效";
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
}
