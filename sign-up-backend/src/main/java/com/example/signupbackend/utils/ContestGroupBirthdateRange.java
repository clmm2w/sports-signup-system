package com.example.signupbackend.utils;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Objects;
import java.util.regex.Pattern;

/** The inclusive birthdate rule stored in the group configuration and used on submission. */
public record ContestGroupBirthdateRange(LocalDate start, LocalDate end) {
    private static final Pattern FORMAT = Pattern.compile(
            "^\\s*(\\d{4}-\\d{1,2}-\\d{1,2})\\s*至\\s*(\\d{4}-\\d{1,2}-\\d{1,2})\\s*$");

    public static ContestGroupBirthdateRange parse(String years) {
        var match = FORMAT.matcher(Objects.toString(years, ""));
        if (!match.matches()) return null;
        try {
            LocalDate start = date(match.group(1));
            LocalDate end = date(match.group(2));
            return start.isAfter(end) ? null : new ContestGroupBirthdateRange(start, end);
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    public static boolean isUnrestricted(String years) {
        return "-".equals(Objects.toString(years, "").trim());
    }

    public boolean contains(LocalDate birthdate) {
        return !birthdate.isBefore(start) && !birthdate.isAfter(end);
    }

    private static LocalDate date(String value) {
        String[] parts = value.split("-");
        return LocalDate.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }
}
