package com.example.signupbackend.utils;

public final class DelegationNames {
    private DelegationNames() {
    }

    public static String shortName(Integer delegationNo) {
        int normalized = delegationNo == null || delegationNo < 1 ? 1 : delegationNo;
        return switch (normalized) {
            case 1 -> "一队";
            case 2 -> "二队";
            case 3 -> "三队";
            case 4 -> "四队";
            case 5 -> "五队";
            case 6 -> "六队";
            case 7 -> "七队";
            case 8 -> "八队";
            case 9 -> "九队";
            case 10 -> "十队";
            default -> normalized + "队";
        };
    }

    public static String fullName(String unitName, Integer delegationNo) {
        String prefix = unitName == null ? "" : unitName.trim();
        return prefix + shortName(delegationNo);
    }
}
