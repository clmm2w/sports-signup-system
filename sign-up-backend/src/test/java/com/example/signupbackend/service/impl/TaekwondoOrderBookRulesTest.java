package com.example.signupbackend.service.impl;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.example.signupbackend.service.impl.TaekwondoOrderBookRules.ProjectKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaekwondoOrderBookRulesTest {

    @Test
    void resolvesEverySupportedProjectCodeIncludingElectronicSpeed() {
        assertEquals(ProjectKind.POOMSAE_PK, kind(0));
        assertEquals(ProjectKind.INDIVIDUAL_KYORUGI, kind(1));
        assertEquals(ProjectKind.INDIVIDUAL_POOMSAE, kind(8));
        assertEquals(ProjectKind.TEAM_KYORUGI, kind(9));
        assertEquals(ProjectKind.MIXED_POOMSAE, kind(10));
        assertEquals(ProjectKind.TEAM_POOMSAE, kind(11));
        assertEquals(ProjectKind.BREAKING, kind(12));
        assertEquals(ProjectKind.FITNESS, kind(13));
        assertEquals(ProjectKind.DANCE, kind(14));
        assertEquals(ProjectKind.ELECTRONIC_SPEED, kind(15));
        assertEquals(
                ProjectKind.ELECTRONIC_SPEED,
                TaekwondoOrderBookRules.resolveProjectKind(null, "电子竞速", "individual")
        );
    }

    @Test
    void normalizesProfessionalLabelsAndUnits() {
        assertEquals(
                "个人竞技男D组28kg+",
                TaekwondoOrderBookRules.buildGroupLabel(
                        ProjectKind.INDIVIDUAL_KYORUGI, "男子", "D组", "+28 KG"
                )
        );
        assertEquals(
                "品势男儿童组太极三章",
                TaekwondoOrderBookRules.buildGroupLabel(
                        ProjectKind.INDIVIDUAL_POOMSAE, "男", "儿童组", "太极3章"
                )
        );
        assertEquals("55kg+", TaekwondoOrderBookRules.normalizeWeight("55公斤以上"));
    }

    @Test
    void sortsGenderWeightPoomsaeAndActionsInCompetitionOrder() {
        List<TaekwondoOrderBookRules.GroupSortValue> kyorugi = new ArrayList<>(List.of(
                value("女", "A组", "45kg+", "女A45+"),
                value("男", "A组", "45kg+", "男A45+"),
                value("男", "A组", "45kg", "男A45"),
                value("男", "B组", "30kg", "男B30")
        ));
        kyorugi.sort(TaekwondoOrderBookRules.groupComparator(ProjectKind.INDIVIDUAL_KYORUGI));
        assertEquals(List.of("男A45", "男A45+", "男B30", "女A45+"),
                kyorugi.stream().map(TaekwondoOrderBookRules.GroupSortValue::label).toList());

        List<TaekwondoOrderBookRules.GroupSortValue> poomsae = new ArrayList<>(List.of(
                value("男", "儿童组", "太极四章", "四章"),
                value("男", "儿童组", "太极二章", "二章"),
                value("女", "儿童组", "太极一章", "女子")
        ));
        poomsae.sort(TaekwondoOrderBookRules.groupComparator(ProjectKind.INDIVIDUAL_POOMSAE));
        assertEquals(List.of("二章", "四章", "女子"),
                poomsae.stream().map(TaekwondoOrderBookRules.GroupSortValue::label).toList());

        List<TaekwondoOrderBookRules.GroupSortValue> actions = new ArrayList<>(List.of(
                value("男", "儿童组", "侧踢", "其他"),
                value("男", "儿童组", "正拳", "正拳"),
                value("男", "儿童组", "手刀", "手刀")
        ));
        actions.sort(TaekwondoOrderBookRules.groupComparator(ProjectKind.BREAKING));
        assertEquals(List.of("手刀", "正拳", "其他"),
                actions.stream().map(TaekwondoOrderBookRules.GroupSortValue::label).toList());
        assertTrue(TaekwondoOrderBookRules.naturalCompare("儿童2组", "儿童10组") < 0);
    }

    private ProjectKind kind(int code) {
        return TaekwondoOrderBookRules.resolveProjectKind(code, "任意名称", "individual");
    }

    private TaekwondoOrderBookRules.GroupSortValue value(
            String gender,
            String group,
            String level,
            String label
    ) {
        return new TaekwondoOrderBookRules.GroupSortValue(gender, group, level, label);
    }
}
