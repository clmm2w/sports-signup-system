package com.example.signupbackend.builder;

import com.example.signupbackend.entity.EventEntryPolicy;

import java.math.BigDecimal;
import java.util.*;

/** The writable configuration is separate from file evidence, conversation and authorization. */
public final class EventPlan {
    public String name = "";
    public String host = "";
    public String contact = "";
    public String reviewNote = "";
    public String location = "";
    public String signupStart = "";
    public String signupEnd = "";
    public String gameStart = "";
    public String gameEnd = "";
    public Integer unitLimit;
    public Integer maxDelegations;
    public boolean requirePreviousFull;
    public List<Integer> delegations = new ArrayList<>();
    public Map<String,String> eventQuotaOwners = new LinkedHashMap<>();
    public List<Integer> delegationsBeforeQuota;
    public List<Project> projects = new ArrayList<>();
    public Map<String, String> answers = new LinkedHashMap<>();
    public List<String> requiredAutomation = new ArrayList<>();
    public List<AdmissionRequirement> requiredSettings = new ArrayList<>();
    public List<String> acceptedManual = new ArrayList<>();
    public List<String> exclusions = new ArrayList<>();

    public static final class Project {
        public int code;
        public String name;
        public Integer perUnit;
        public Integer perLevel;
        public Integer perDelegation;
        // Only answer-created fields have owners. An equal pre-existing value remains independent.
        public Map<String, Set<String>> quotaOwners = new LinkedHashMap<>();
        public String exclusiveGroup;
        public boolean byMember;
        public Integer members;
        public boolean multiple;
        public List<BigDecimal> points = new ArrayList<>();
        public List<Group> groups = new ArrayList<>();

        public int count() {
            return groups.stream().mapToInt(g -> g.male.size() + g.female.size() + g.shared.size()).sum();
        }

        public Group find(String group) {
            return groups.stream().filter(g -> g.name.equals(group)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("请指定已有组别"));
        }
    }

    public static final class Group {
        public String name;
        public String start = "";
        public String end = "";
        public List<String> male = new ArrayList<>();
        public List<String> female = new ArrayList<>();
        public List<String> shared = new ArrayList<>();
        public Integer maleTeams;
        public Integer femaleTeams;
    }

    public EventEntryPolicy entryPolicy() {
        return new EventEntryPolicy(unitLimit, maxDelegations, requirePreviousFull);
    }

    // Keep the requirement across edits so removing a limit or undoing it reopens the check.
    List<String> unmetAutomation() {
        var missing = new ArrayList<String>();
        for (var requirement : requiredSettings) if (!requirement.satisfiedBy(this)) missing.add(requirement.label());
        requiredAutomation.stream().filter(rule -> !BuilderCapabilities.requirement(rule).satisfied().test(this))
                .forEach(missing::add);
        return List.copyOf(missing);
    }

    public boolean byMember(Project project) {
        String choice = answers.get("member:" + project.code);
        return choice == null ? project.byMember : "athlete".equals(choice);
    }

    public Project find(int code) {
        return projects.stream().filter(p -> p.code == code).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("该草稿没有此项目"));
    }

    public int count() {
        return projects.stream().mapToInt(Project::count).sum();
    }
}
