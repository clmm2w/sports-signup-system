package com.example.signupbackend.sportsmeet;

import java.util.*;

/** A versioned aggregate: one meet is saved atomically, independently of legacy signups. */
public record MeetRoster(Config config, List<Long> unitIds, List<Project> projects,
                         List<Student> students, List<Entry> entries, List<Relay> relays) {
    public record Config(int maxAthletes, int maxIndividual, int maxPerProject, int maxRelayTeams) {}
    public record Project(String id, String code, String name, String gender, String kind) {}
    public record Student(String id, String name, String gender, String studentNo, Long unitId) {}
    public record Entry(String studentId, String projectId) {}
    public record Relay(String id, Long unitId, String projectId, List<String> members) {}

    public static MeetRoster university() {
        List<Project> projects = new ArrayList<>();
        for (String gender : List.of("男", "女")) {
            String[] codes = gender.equals("男")
                    ? new String[]{"100M","200M","400M","800M","1500M","5000M","10000M","110H","HJ","LJ","TJ","SP","4X100","4X400"}
                    : new String[]{"100M","200M","400M","800M","1500M","3000M","5000M","100H","HJ","LJ","TJ","SP","4X100","4X400"};
            String[] names = gender.equals("男")
                    ? new String[]{"100米","200米","400米","800米","1500米","5000米","10000米","110米栏","跳高","跳远","三级跳远","铅球","4×100米接力","4×400米接力"}
                    : new String[]{"100米","200米","400米","800米","1500米","3000米","5000米","100米栏","跳高","跳远","三级跳远","铅球","4×100米接力","4×400米接力"};
            for (int i = 0; i < codes.length; i++) projects.add(new Project((gender.equals("男") ? "M-" : "F-") + codes[i], codes[i], names[i], gender, i >= 12 ? "relay" : "individual"));
        }
        return new MeetRoster(new Config(30, 2, 3, 1), List.of(), projects, List.of(), List.of(), List.of());
    }

    public Set<String> activeStudents() {
        Set<String> ids = new HashSet<>();
        entries.forEach(e -> ids.add(e.studentId()));
        relays.forEach(r -> ids.addAll(r.members()));
        return ids;
    }

    public void validate() { validate(false); }
    public void validateDraft() { validate(true); }
    private void validate(boolean draft) {
        require(config != null && unitIds != null && projects != null && students != null && entries != null && relays != null, "报名内容不完整");
        require(config.maxAthletes > 0 && config.maxAthletes <= 10000 && config.maxIndividual > 0 && config.maxIndividual <= 100 && config.maxPerProject > 0 && config.maxRelayTeams > 0, "名额必须是有效正整数");
        require(students.size() <= 20000 && entries.size() <= 50000 && relays.size() <= 5000 && projects.size() <= 500, "本次名单过大，请拆分赛事");
        require(new HashSet<>(unitIds).size() == unitIds.size() && unitIds.stream().noneMatch(Objects::isNull), "学院不能重复或为空");
        Map<String, Project> ps = new HashMap<>(); Set<String> disciplines = new HashSet<>();
        for (Project p : projects) {
            require(p != null, "项目不能为空"); text(p.id, "项目标识"); text(p.code, "项目代码"); text(p.name, "项目名称"); gender(p.gender);
            require(("individual".equals(p.kind) || "relay".equals(p.kind)), "报名类型错误");
            require(ps.put(p.id, p) == null && disciplines.add(p.code + ":" + p.gender), "项目重复");
        }
        Map<String, Student> ss = new HashMap<>(); Set<String> numbers = new HashSet<>();
        for (Student s : students) {
            require(s != null, "学生不能为空"); text(s.id, "学生标识"); text(s.name, "姓名"); require(s.name.length()<=50,"姓名最多50字"); text(s.studentNo, "学号"); gender(s.gender);
            require(unitIds.contains(s.unitId), "请选择学生所属学院：" + s.name);
            require(ss.put(s.id, s) == null, "学生标识重复");
            require(numbers.add(s.studentNo), "本赛事学号重复：" + s.studentNo);
        }
        Map<String, Integer> personal = new HashMap<>(), unitEntries = new HashMap<>(), relayTeams = new HashMap<>();
        Set<String> unique = new HashSet<>(), relayIds = new HashSet<>(), relayMembers = new HashSet<>();
        for (Entry e : entries) {
            require(e != null, "报名条目不能为空"); Student s = ss.get(e.studentId); Project p = ps.get(e.projectId);
            require(s != null && p != null, "报名引用的学生或项目不存在");
            require(p.kind.equals("individual") && s.gender.equals(p.gender), "个人项目或性别不匹配：" + s.name);
            require(unique.add(s.id + ":" + p.id), "重复报名：" + s.name + " / " + p.name);
            require(personal.merge(s.id, 1, Integer::sum) <= config.maxIndividual, s.name + "超过个人限报项数");
            require(unitEntries.merge(s.unitId + ":" + p.id, 1, Integer::sum) <= config.maxPerProject, p.gender + p.name + "超过学院单项名额");
        }
        for (Relay r : relays) {
            require(r != null, "接力队不能为空"); text(r.id, "接力队标识"); Project p = ps.get(r.projectId);
            require(relayIds.add(r.id), "接力队标识重复");
            require(p != null && p.kind.equals("relay") && unitIds.contains(r.unitId), "接力项目或学院错误");
            require(r.members != null && (draft ? r.members.size() <= 4 : r.members.size() == 4) && new HashSet<>(r.members).size() == r.members.size(), "接力必须选择4名不同学生");
            require(relayTeams.merge(r.unitId + ":" + p.id, 1, Integer::sum) <= config.maxRelayTeams, "超过学院接力队数上限");
            for (String id : r.members) {
                Student s = ss.get(id);
                require(s != null && s.unitId.equals(r.unitId) && s.gender.equals(p.gender), "接力成员须属于同一学院并符合项目性别");
                require(relayMembers.add(p.id + ":" + id), "同一学生不能加入同项目的两支接力队");
            }
        }
        Map<Long, Integer> athletes = new HashMap<>();
        for (String id : activeStudents()) require(athletes.merge(ss.get(id).unitId, 1, Integer::sum) <= config.maxAthletes, "学院实际参赛人数超过" + config.maxAthletes + "人");
    }
    public static void require(boolean ok, String message) { if (!ok) throw new IllegalArgumentException(message); }
    private static void text(String value, String field) { require(value != null && !value.isBlank() && value.equals(value.trim()) && value.length() <= 100, field + "须为1至100字且首尾无空格"); }
    private static void gender(String value) { require("男".equals(value) || "女".equals(value), "性别须为男或女"); }
}
