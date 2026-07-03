package com.example.signupbackend.utils;

import com.example.signupbackend.entity.ProjectCatalogItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public final class ProjectCatalog {
    private static final List<ProjectCatalogItem> ITEMS = List.of(
            new ProjectCatalogItem(0, "跆拳道品势(PK)", List.of("individual")),
            new ProjectCatalogItem(1, "跆拳道竞技(个人)", List.of("individual")),
            new ProjectCatalogItem(2, "中国跤", List.of("individual")),
            new ProjectCatalogItem(3, "国际跤", List.of("individual")),
            new ProjectCatalogItem(4, "拳击", List.of("individual")),
            new ProjectCatalogItem(5, "柔道", List.of("individual")),
            new ProjectCatalogItem(6, "柔术", List.of("individual")),
            new ProjectCatalogItem(7, "空手道", List.of("individual")),
            new ProjectCatalogItem(8, "跆拳道品势(个人)", List.of("individual")),
            new ProjectCatalogItem(9, "跆拳道竞技(团体)", List.of("team")),
            new ProjectCatalogItem(10, "混双", List.of("mixed")),
            new ProjectCatalogItem(11, "跆拳道品势(团体)", List.of("team")),
            new ProjectCatalogItem(12, "跆拳道击破", List.of("individual")),
            new ProjectCatalogItem(13, "跆拳道幼儿体适能", List.of("individual")),
            new ProjectCatalogItem(14, "跆拳道舞", List.of("team"))
    );

    private static final Map<Integer, ProjectCatalogItem> BY_CODE = ITEMS.stream()
            .collect(Collectors.toUnmodifiableMap(ProjectCatalogItem::getCode, item -> item));

    private static final Map<String, ProjectCatalogItem> BY_NAME = ITEMS.stream()
            .collect(Collectors.toUnmodifiableMap(item -> normalizeName(item.getName()), item -> item));

    private ProjectCatalog() {
    }

    public static List<ProjectCatalogItem> list() {
        return new ArrayList<>(ITEMS);
    }

    public static Optional<ProjectCatalogItem> findByCode(Integer code) {
        return Optional.ofNullable(BY_CODE.get(code));
    }

    public static Optional<ProjectCatalogItem> findByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_NAME.get(normalizeName(name)));
    }

    public static ProjectCatalogItem requireByCode(Integer code) {
        ProjectCatalogItem item = BY_CODE.get(code);
        if (item == null) {
            throw new IllegalArgumentException("项目编号必须在 " + minCode() + "-" + maxCode() + " 范围内");
        }
        return item;
    }

    public static boolean supportsSignupType(Integer code, String signupType) {
        ProjectCatalogItem item = BY_CODE.get(code);
        if (item == null || signupType == null) {
            return false;
        }
        return item.getSignupTypes().contains(normalizeSignupType(signupType));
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

    private static String normalizeName(String name) {
        return name.trim()
                .replace("（", "(")
                .replace("）", ")")
                .replaceAll("\\s+", "");
    }

    private static int minCode() {
        return ITEMS.stream().mapToInt(ProjectCatalogItem::getCode).min().orElse(0);
    }

    private static int maxCode() {
        return ITEMS.stream().mapToInt(ProjectCatalogItem::getCode).max().orElse(0);
    }
}
