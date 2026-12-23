package com.example.signupbackend.builder;

import com.example.signupbackend.entity.ProjectCatalogItem;
import com.example.signupbackend.service.ProjectCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

@Service
@RequiredArgsConstructor
public class BuilderCapabilities {
    private final ProjectCatalogService catalog;

    /** A requirement survives edits and undo. Only the concrete setting can satisfy it automatically. */
    record Requirement(Predicate<EventPlan> satisfied, String guidance) {}
    private static final Requirement MANUAL = new Requirement(plan -> false, "当前只能人工核对。");
    private static final Set<String> MANUAL_TOPICS = Set.of("团体总重","工作人员人数","费用结算","称重");
    static Set<String> manualTopics() { return MANUAL_TOPICS; }
    static final Map<String,Requirement> REQUIREMENTS = requirements();

    private static Map<String,Requirement> requirements() {
        var checks = new TreeMap<String,Requirement>();
        for (String name : MANUAL_TOPICS) checks.put(name,MANUAL);
        checks.put("一队报满再开二队",new Requirement(plan -> plan.requirePreviousFull,
                "请设置每队人数上限并开启前队报满限制。"));
        SHORT.forEach((code,name) -> checks.put(name + "按代表队限额",new Requirement(
                plan -> plan.projects.stream().anyMatch(p -> p.code == code && p.perDelegation != null),
                "请在" + name + "项目中设置每支代表队的人数上限。")));
        return Map.copyOf(checks);
    }

    static Requirement requirement(String topic) {
        return REQUIREMENTS.getOrDefault(topic,MANUAL);
    }

    // Fixed invariants of the standard signup service. They do not require a new editable limit.
    static final Map<String,String> FIXED_POLICIES = Map.of(
            "年龄分组", "默认按本人出生日期严格核对组别，不允许越组",
            "单位提交", "由单位管理员提交正式报名，个人不能自行提交",
            "单一单位", "本场每名运动员只能代表一个单位",
            "组合归属", "混双和团体的全体成员必须来自同一单位",
            "混双构成", "混双为同组一男一女",
            "组合构成", "团体按项目规定人数和性别构成报名，报名名单不另设替补位",
            "单一代表队", "一名运动员只能在同一支代表队，不可跨队或共用成员",
            "队号顺序", "多支代表队必须从一队连续使用",
            "人数去重", "兼报仍按一名运动员计数，不能把兼报次数作为可报名人数");


    record Available(List<ProjectCatalogItem> projects, Map<String, String> rules) {
        Map<Integer, BuilderDraft.ProjectOption> options() {
            var options = new TreeMap<Integer, BuilderDraft.ProjectOption>();
            SHORT.forEach((code, title) -> options.put(code, new BuilderDraft.ProjectOption(
                    title, type(code), supports(code), supportsTeamQuota(code), code != PAIR && code != DANCE,
                    switch (code) {
                        case PAIR -> "混双";
                        case TEAM_FORM -> "男女混合";
                        case DANCE -> "不限性别";
                        default -> "";
                    }, code == SPEED)));
            return options;
        }

        boolean supports(int code) {
            return projects.stream().anyMatch(p -> p.getCode() == code &&
                    p.getSignupTypes().contains(type(code)));
        }
    }

    Available current() {
        return new Available(catalog.listPublicCatalog().stream()
                .filter(p -> NAMES.containsKey(p.getCode())).toList(),
                Map.of("出生日期", "含首尾，精确到日。默认严格。团体品势、混双识别到越组条款时可分别确认低龄上调，至少一人符合本组年龄，禁止超龄下调",
                        "报名名额", "分别支持整场每单位总人数、项目每单位人数、项目每支代表队人数、每单位每组每性别每小项人数，以及同组同性别团体队数。人数按运动员去重，单位上限跨队共用",
                        "兼报", "同一互斥组内的不同项目不可兼报。个人项目限一项时会自动拦截同人重复报名。团体和混双看换搭档判重设置",
                        "团体竞技", "固定人数、同一性别，总重只作提示，需人工核验",
                        "多队", "从一队连续使用，不能跳号。同一人不能跨队。各队按运动员去重，后续队沿用最后一队上限，开启前队报满或最多队数时自动拦截",
                        "积分", "每项目从第1名连续计分，最多8名，未列名次不计分。同分后的排名方式请另行核对",
                        "现场审核", "称重、证件、费用和工作人员人数由主办方核验"));
    }
}
