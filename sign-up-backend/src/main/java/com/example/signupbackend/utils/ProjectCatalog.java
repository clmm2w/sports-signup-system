package com.example.signupbackend.utils;

import java.util.Locale;

public final class ProjectCatalog {
    private ProjectCatalog() {
    }

    public static String normalizeSignupType(String signupType) {
        if (signupType == null) {
            return "individual";
        }
        String value = signupType.trim().toLowerCase(Locale.ROOT);
        if ("team".equals(value) || "团队".equals(value) || "团体".equals(value)) {
            return "team";
        }
        if ("mixed".equals(value) || "混双".equals(value)) {
            return "mixed";
        }
        return "individual";
    }

    public static String normalizeName(String name) {
        return name.trim()
                .replace("（", "(")
                .replace("）", ")")
                .replaceAll("\\s+", "");
    }
}
