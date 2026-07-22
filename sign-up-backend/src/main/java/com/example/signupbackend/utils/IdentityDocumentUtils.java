package com.example.signupbackend.utils;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public final class IdentityDocumentUtils {
    public static final String MAINLAND_ID_CARD = "MAINLAND_ID_CARD";
    public static final String HONG_KONG_ID_CARD = "HONG_KONG_ID_CARD";
    public static final String MACAU_ID_CARD = "MACAU_ID_CARD";
    public static final String HOME_RETURN_PERMIT = "HOME_RETURN_PERMIT";
    public static final String PASSPORT = "PASSPORT";
    public static final String LEGACY_UNKNOWN = "LEGACY_UNKNOWN";

    private static final Set<String> SUPPORTED_TYPES = Set.of(
            MAINLAND_ID_CARD,
            HONG_KONG_ID_CARD,
            MACAU_ID_CARD,
            HOME_RETURN_PERMIT,
            PASSPORT
    );
    private static final Set<String> ISO_COUNTRY_CODES = Arrays.stream(Locale.getISOCountries())
            .collect(Collectors.toUnmodifiableSet());

    private IdentityDocumentUtils() {
    }

    public static IdentityDocument normalizeAndValidateManual(
            String requestedType,
            String requestedCountry,
            String value
    ) {
        String type = normalizeType(requestedType);
        if (type.isEmpty()) {
            String normalized = IdCardUtils.normalize(value);
            String error = IdCardUtils.validate(normalized);
            if (!error.isEmpty()) {
                throw new IllegalArgumentException(error);
            }
            type = inferSupportedType(normalized);
        }

        if (!SUPPORTED_TYPES.contains(type)) {
            throw new IllegalArgumentException("请选择有效的证件类型");
        }

        String number = normalizeNumber(type, value);
        if (PASSPORT.equals(type)) {
            if (!number.matches("[A-Z0-9]{3,30}")) {
                throw new IllegalArgumentException("护照号应为3至30位字母或数字");
            }
            String country = normalizeCountry(requestedCountry);
            if (!ISO_COUNTRY_CODES.contains(country)) {
                throw new IllegalArgumentException("请选择列表中的签发国家或地区");
            }
            return new IdentityDocument(type, country, number);
        }

        String error = IdCardUtils.validate(number);
        if (!error.isEmpty()) {
            throw new IllegalArgumentException(error);
        }
        if (!type.equals(inferSupportedType(number))) {
            throw new IllegalArgumentException("证件号与证件类型不匹配");
        }
        return new IdentityDocument(type, fixedCountry(type), number);
    }

    public static String normalizeNumber(String type, String value) {
        if (PASSPORT.equals(normalizeType(type))) {
            return value == null ? "" : value.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        }
        return IdCardUtils.normalize(value);
    }

    public static String inferSupportedType(String value) {
        String number = IdCardUtils.normalize(value);
        if (number.matches("\\d{15}") || number.matches("\\d{17}[\\dX]")) {
            return MAINLAND_ID_CARD;
        }
        if (number.matches("[A-Z]{1,2}\\d{6}[0-9A]")) {
            return HONG_KONG_ID_CARD;
        }
        if (number.matches("[157]\\d{7}")) {
            return MACAU_ID_CARD;
        }
        if (number.matches("[HM]\\d{8}")) {
            return HOME_RETURN_PERMIT;
        }
        return "";
    }

    public static String fixedCountry(String type) {
        return switch (normalizeType(type)) {
            case HONG_KONG_ID_CARD -> "HK";
            case MACAU_ID_CARD -> "MO";
            case MAINLAND_ID_CARD, HOME_RETURN_PERMIT -> "CN";
            default -> "";
        };
    }

    public static String normalizeType(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    public static String normalizeCountry(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    public record IdentityDocument(String type, String country, String number) {
    }
}
