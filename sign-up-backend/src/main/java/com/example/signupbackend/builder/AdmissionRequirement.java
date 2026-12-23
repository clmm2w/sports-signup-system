package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** A separately confirmed constraint. Changing the plan never rewrites the expected value. */
public record AdmissionRequirement(String field, Integer code, String group, String expected) {
    static AdmissionRequirement from(EventPlan plan, Edit edit) {
        String[] pair = edit.value().split("=", 2);
        if (pair.length != 2 || pair[1].isBlank() || !ModelEdits.canRequire(pair[0]))
            throw new IllegalArgumentException("请指定需要自动校验的设置和具体值");
        String field = pair[0];
        String value = pair[1].strip();
        if (!ModelEdits.isSetting(new Edit(field, edit.code(), edit.group(), value)))
            throw new IllegalArgumentException("请核对自动校验的范围");
        if (edit.code() != null) {
            var project = plan.find(edit.code());
            if (edit.group() != null) project.find(edit.group());
            boolean supported = switch (field) {
                case "maleTeams", "femaleTeams" -> supportsTeamQuota(project.code);
                case "members" -> team(project.code);
                case "byMember" -> !individual(project.code);
                case "multiple", "perLevel" -> individual(project.code);
                default -> true;
            };
            if (!supported) throw new IllegalArgumentException("该项目不支持这项自动校验");
        }
        switch (field) {
            case "delegations" -> {
                var limits = Arrays.stream(value.split("[、，,;；]", -1)).map(String::strip).toList();
                if (limits.size() > 10 || limits.stream().anyMatch(n -> !"不限".equals(n) && !count(n)))
                    throw new IllegalArgumentException("请核对各代表队人数上限");
                value = String.join(",", limits);
            }
            case "requirePreviousFull", "multiple", "byMember" -> {
                if (!List.of("true","false").contains(value)) throw new IllegalArgumentException("自动校验开关无效");
            }
            case "exclusiveGroup" -> {
                if (value.length() > 30) throw new IllegalArgumentException("互斥组过长");
            }
            default -> {
                if (!count(value)) throw new IllegalArgumentException("自动校验人数或队数无效");
            }
        }
        return new AdmissionRequirement(field, edit.code(), edit.group(), value);
    }

    private static boolean count(String value) {
        return value.matches("[1-9]\\d{0,4}");
    }

    String label() {
        String target = (code == null ? "" : SHORT.get(code) + " · ") + (group == null ? "" : group + " · ");
        String value = switch (field) {
            case "requirePreviousFull", "multiple", "byMember" -> Boolean.parseBoolean(expected) ? "开启" : "关闭";
            default -> expected;
        };
        return target + ModelEdits.label(field) + " = " + value;
    }

    boolean satisfiedBy(EventPlan plan) {
        Object actual = switch (field) {
            case "unitLimit" -> plan.unitLimit;
            case "maxDelegations" -> plan.maxDelegations;
            case "requirePreviousFull" -> plan.requirePreviousFull;
            case "delegations" -> ProposalComparison.encode(plan.delegations);
            default -> projectValue(plan);
        };
        return actual != null && expected.equals(actual.toString());
    }

    private Object projectValue(EventPlan plan) {
        // Removing a project or group reopens the requirement until the organizer resolves it.
        var project = plan.projects.stream().filter(p -> Objects.equals(code, p.code)).findFirst().orElse(null);
        if (project == null) return null;
        return switch (field) {
            case "perUnit" -> project.perUnit;
            case "perDelegation" -> project.perDelegation;
            case "perLevel" -> project.perLevel;
            case "members" -> project.members;
            case "multiple" -> project.multiple;
            case "byMember" -> plan.byMember(project);
            case "exclusiveGroup" -> project.exclusiveGroup;
            case "maleTeams", "femaleTeams" -> {
                var found = project.groups.stream().filter(g -> g.name.equals(group)).findFirst().orElse(null);
                if (found == null) yield null;
                yield "maleTeams".equals(field) ? found.maleTeams : found.femaleTeams;
            }
            default -> null;
        };
    }
}
