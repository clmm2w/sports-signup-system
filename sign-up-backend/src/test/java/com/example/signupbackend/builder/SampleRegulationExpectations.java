package com.example.signupbackend.builder;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;

/** Independently transcribed from the simulated regulations. Compare the actual labels, not just counts. */
final class SampleRegulationExpectations {
    private static final String[] DAYS = {
            "", "01-16", "01-30", "02-13", "02-27", "03-13", "03-27", "04-10", "04-24", "05-08", "05-22"
    };
    private static final String[] HOSTS = {
            "", "江汀学校体育联合会", "松浦青少年体育协会", "云津武道文化交流中心", "星港体育俱乐部联盟", "兰溪竞技体育协会",
            "青峦跆拳道运动协会", "晨屿少儿运动中心", "桐岚道馆联谊会", "南泓学生体育协会", "鹤川全民健身促进会"
    };
    private static final String[] VENUES = {
            "", "江汀实验中学体育馆", "松浦体育中心一号馆", "云津文体中心综合馆", "星港科技体育馆", "兰溪滨水体育公园训练馆",
            "青峦奥体中心主馆", "晨屿少年宫活动厅", "桐岚城北体育馆", "南泓第一中学风雨操场", "鹤川市民体育馆"
    };
    private static final List<Set<Integer>> PROJECTS = List.of(
            Set.of(), Set.of(FIGHT, FORM), Set.of(FIGHT), Set.of(FORM, PAIR, TEAM_FORM), Set.of(SPEED), Set.of(TEAM),
            Set.of(FIGHT, TEAM, FORM), Set.of(FITNESS, DANCE), Set.of(PK, BREAK, SPEED), Set.of(FIGHT, FORM), Set.of(FIGHT, FORM, SPEED)
    );
    private static final String[] STANDARD_WEIGHTS = {
            "42 48 54 60 60+ / 38 44 50 50+",
            "32 36 40 44 44+ / 30 34 38 42 42+",
            "26 29 32 35 35+ / 24 27 30 30+"
    };
    private static final String[] LONG_WEIGHTS = {
            "42 48 54 60 65 70 70+ / 38 44 50 55 60 60+",
            "32 36 40 44 49 54 54+ / 30 34 38 42 47 52 52+",
            "26 29 32 35 40 45 45+ / 24 27 30 35 40 40+",
            "22 24 26 29 34 39 39+ / 21 23 25 28 33 38 38+",
            "18 20 22 27 32 32+ / 18 20 22 27 32 32+"
    };

    static void verify(int sample, EventPlan plan, String fileName) {
        assertEquals(fileName.substring(3, fileName.lastIndexOf("竞赛规程")), plan.name);
        assertEquals(HOSTS[sample], plan.host);
        assertEquals(VENUES[sample], plan.location);
        assertEquals(PROJECTS.get(sample), Set.copyOf(plan.projects.stream().map(p -> p.code).toList()));
        assertEquals(sample == 9 ? 12 : null, plan.unitLimit);
        assertEquals(sample == 6 ? 2 : null, plan.maxDelegations);
        assertEquals(sample == 6, plan.requirePreviousFull);
        var caps = plan.delegations;
        if (sample == 6 && caps.size() == 1) caps = List.of(caps.get(0),caps.get(0)); // later teams inherit
        assertEquals(switch (sample) {
            case 4 -> java.util.Collections.singletonList(null);
            case 6 -> List.of(30, 30);
            default -> List.of();
        }, caps);
        LocalDate first = LocalDate.parse("2027-" + DAYS[sample]);
        int days = switch (sample) { case 1, 2, 6, 10 -> 2; default -> 1; };
        assertEquals(first + "T00:00", plan.gameStart);
        assertEquals(first.plusDays(days - 1) + "T23:59", plan.gameEnd);
        assertEquals(first.minusDays(12) + "T23:59", plan.signupEnd);

        for (var project : plan.projects) {
            assertEquals(sample == 4, project.multiple, project.name);
            assertEquals(sample == 4 ? 2 : null, project.perUnit, project.name);
            assertEquals(sample == 10 && project.code == SPEED ? 2 : null, project.perDelegation, project.name);
            Integer expectedLevel = switch (sample) { case 1 -> project.code == FIGHT ? 3 : null; case 2 -> 2; default -> null; };
            assertEquals(expectedLevel, project.perLevel, project.name);
            if (sample == 9) {
                assertTrue(project.exclusiveGroup != null && !project.exclusiveGroup.isBlank());
                assertEquals(plan.find(FIGHT).exclusiveGroup, project.exclusiveGroup);
            } else assertNull(project.exclusiveGroup);
            assertEquals(sample == 3 && project.code != FORM || sample == 5 || project.code == DANCE,
                    plan.byMember(project), project.name);
            for (int i = 0; i < project.groups.size(); i++) {
                var group = project.groups.get(i);
                String letter = (project.code == TEAM ? "甲乙丙" : "ABCDE").substring(i, i + 1);
                String label = sample + " " + project.name + " " + letter;
                assertEquals(letter + "组", group.name, label);
                int width = sample == 3 ? 3 : sample == 7 ? 1 : 2;
                LocalDate start = LocalDate.of((sample == 7 ? 2020 : 2012) + i * width, sample == 1 ? 9 : 1, 1);
                assertEquals(start.plusYears(width).minusDays(1).toString(), group.end, label);
                if (sample == 8 && project.code == PK && i == 0) start = LocalDate.of(1900, 1, 1);
                if (sample == 9 && project.code == FIGHT && i == 1) start = LocalDate.of(2013, 9, 1);
                assertEquals(start.toString(), group.start, label);
                switch (project.code) {
                    case FIGHT -> {
                        String[] levels = (sample == 2 ? LONG_WEIGHTS : STANDARD_WEIGHTS)[i].split(" / ");
                        assertEquals(weights(levels[0]), group.male, label);
                        assertEquals(weights(levels[1]), group.female, label);
                    }
                    case TEAM -> {
                        assertEquals(List.of("总重≤" + (156 - i * 30) + "kg"), group.male, label);
                        assertEquals(List.of("总重≤" + (144 - i * 30) + "kg"), group.female, label);
                        assertEquals(3, project.members);
                        if (sample == 5) {
                            assertEquals(1, group.maleTeams);
                            assertEquals(1, group.femaleTeams);
                        }
                    }
                    case PAIR -> assertEquals(List.of(i == 0 ? "太极五章" : "太极三章"), group.shared, label);
                    case DANCE -> {
                        assertEquals(List.of(i == 0 ? "自选舞" : "规定舞"), group.shared, label);
                        assertEquals(5, project.members);
                    }
                    default -> {
                        List<String> levels = switch (project.code) {
                            case FORM -> switch (sample) {
                                case 1 -> List.of(List.of("太极四章", "太极五章"), List.of("太极二章", "太极三章"),
                                        List.of("太极一章", "太极二章")).get(i);
                                case 6 -> List.of(i == 0 ? "太极五章" : "太极三章");
                                default -> List.of(i == 0 ? "太极六章" : "太极四章");
                            };
                            case TEAM_FORM -> List.of(i == 0 ? "太极四章" : "太极二章");
                            case PK -> List.of(i == 0 ? "太极五章" : "太极三章");
                            case FITNESS -> List.of("障碍跑", i == 0 ? "折返跑" : "跳圈");
                            case BREAK -> List.of("正拳", "手刀");
                            case SPEED -> List.of("横踢", "双飞踢");
                            default -> throw new AssertionError(label);
                        };
                        assertEquals(levels, group.male, label);
                        assertEquals(levels, group.female, label);
                    }
                }
            }
        }
    }

    private static List<String> weights(String row) {
        return Arrays.stream(row.split(" ")).map(w -> w.endsWith("+") ? w.replace("+", "kg+") : w + "kg").toList();
    }
}
