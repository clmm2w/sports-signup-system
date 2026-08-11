package com.example.signupbackend.utils;

public final class UnitNames {
    private UnitNames() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.replaceAll("[\\s\\u3000]+", " ").trim();
        return normalized.isEmpty() ? null : normalized;
    }
}
