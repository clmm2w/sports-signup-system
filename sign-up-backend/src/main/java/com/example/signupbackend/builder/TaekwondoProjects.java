package com.example.signupbackend.builder;

import java.util.Map;
import java.util.List;
import java.util.ArrayList;

/** Supported project identities for both input paths and the standard registration writer. */
final class TaekwondoProjects {
    private TaekwondoProjects() {}

    static final int PK = 0, FIGHT = 1, FORM = 8, TEAM = 9, PAIR = 10, TEAM_FORM = 11,
            BREAK = 12, FITNESS = 13, DANCE = 14, SPEED = 15;
    static final Map<Integer, String> NAMES = Map.of(
            PK, "跆拳道品势(PK)", PAIR, "混双", TEAM_FORM, "跆拳道品势(团体)", BREAK, "跆拳道击破",
            FITNESS, "跆拳道幼儿体适能", DANCE, "跆拳道舞",
            FIGHT, "跆拳道竞技(个人)", TEAM, "跆拳道竞技(团体)", FORM, "跆拳道品势(个人)", SPEED, "电子竞速");
    static final Map<Integer, String> SHORT = Map.of(
            PK, "品势 PK", PAIR, "混双", TEAM_FORM, "团体品势", BREAK, "击破", FITNESS, "幼儿体适能", DANCE, "跆拳道舞",
            FIGHT, "个人竞技", TEAM, "团体竞技", FORM, "个人品势", SPEED, "电子竞速");
    static Integer exactCode(String name) {
        String key = RegulationEvidence.fold(name);
        return SHORT.keySet().stream().filter(code -> key.equals(RegulationEvidence.fold(SHORT.get(code)))
                || key.equals(RegulationEvidence.fold(NAMES.get(code)))).findFirst().orElse(null);
    }

    static boolean team(int code) { return code == TEAM || code == TEAM_FORM || code == DANCE; }
    static String type(int code) { return code == PAIR ? "mixed" : team(code) ? "team" : "individual"; }
    static boolean individual(int code) { return "individual".equals(type(code)); }
    static boolean canPromote(int code) { return code == PAIR || code == TEAM_FORM; }
    static boolean supportsTeamQuota(int code) { return code == TEAM || code == TEAM_FORM; }

    static List<String> admissionFields(int code) {
        var fields = new ArrayList<>(List.of("quotas","across","declared","points"));
        fields.add(individual(code) ? "within" : "memberOnce");
        if (supportsTeamQuota(code)) fields.add("teamQuotas");
        if (canPromote(code)) fields.add("younger");
        return List.copyOf(fields);
    }
}
