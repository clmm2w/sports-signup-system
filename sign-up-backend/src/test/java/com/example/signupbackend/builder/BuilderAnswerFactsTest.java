package com.example.signupbackend.builder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Necessary facts only. Human review of qualifications and extra claims is still required. */
class BuilderAnswerFactsTest {
    @Test
    void reversingTheConclusionFailsEvenIfTheConfigurationAndNumbersAreCorrect() {
        String correct = "亲子品势另交纸质表。同队已有2人，第3人会被拦截。两个动作不得兼报。";
        facts(10,correct);
        assertThrows(AssertionError.class, () -> facts(10,correct.replace("会被拦截","可以报名")));
        assertThrows(AssertionError.class, () -> facts(10,correct.replace("会被拦截","不会被拦截")));
        assertThrows(AssertionError.class, () -> facts(10,correct.replace("纸质表","电子档")));
    }

    @ParameterizedTest(name = "问答 {0} · 必答事实")
    @ValueSource(ints={1,2,3,4,5,6,7,8,9,10})
    @EnabledIfSystemProperty(named="builder.answers", matches=".+")
    void checkSavedSyntheticAnswers(int sample) throws Exception {
        var path = Path.of(System.getProperty("builder.answers"),"%02d.json".formatted(sample));
        var saved = new ObjectMapper().readTree(Files.readString(path));
        assertEquals("Kimi",saved.path("source").asString());
        facts(sample,saved.path("answer").asString());
    }

    private void facts(int number, String answer) {
        String text = RegulationEvidence.fold(answer);
        switch (number) {
            case 1 -> {
                all(text, "2026","2027","9月1日","竞技","品势","兼报");
                any(text,"3人","三人","3名","三名");
            }
            case 2 -> {
                all(text,"0.3","领队","书面","取消");
                any(text,"并级","合并");
                any(text,"2人","两人","2名","两名");
            }
            case 3 -> {
                all(text,"混双","团体","个人","兼报","积分");
                for (int n : List.of(7,5,4,3,2,1))
                    assertTrue(RegulationEvidence.containsNumber(text,n),"遗漏分数 " + n);
                any(text,"搭档","换人","组合");
            }
            case 4, 10 -> {
                if (number == 4) {
                    all(text,"单位");
                    any(text,"1人","一人","1名","一名");
                } else {
                    all(text,"纸质","亲子");
                    any(text,"不得兼报","不能兼报","不可兼报","不允许兼报","限选一","只能选","不能同时","不能同时报名","不可以兼报");
                }
                any(text,"2人","两人","2名","两名");
                any(text,"拦截","挡住","拒绝","不能再报","不可再报","无法提交","不能提交","不允许","不能报名","无法报名");
                for (String invalid : List.of("不会被拦","不会拦","不能拦","无法拦","不会自动拦",
                        "第三人可以","第3人可以","第三个人可以","第3名可以","第三人能报","第3人能报"))
                    assertFalse(text.contains(invalid),"第三人结论错误");
            }
            case 5 -> {
                all(text,"156","144","126","114","96","84","总重");
                any(text,"人工","现场","线下");
                any(text,"3人","三人","3名","三名");
                any(text,"1队","一队","1支","一支");
                assertFalse(text.contains("称重人员签字") || text.contains("裁判签字"));
            }
            case 6 -> {
                all(text,"30","满");
                any(text,"第三队","第3队","最多两队","最多2队");
                any(text,"减员","减一人","少一人","减1人");
                any(text,"3人","三人","3名","三名");
            }
            case 7 -> {
                all(text,"体适能","舞");
                any(text,"5人","五人","5名","五名");
                any(text,"男女","性别","混合");
                any(text,"一项","1项","只能选一");
            }
            case 8 -> {
                all(text,"截止","边界","竞速","单位","代表队");
                any(text,"4月12日","04-12");
                any(text,"12月31日","12-31");
                any(text,"兼报","多项","多个小项","同时");
            }
            case 9 -> {
                all(text,"20","19","12","竞技","品势");
                any(text,"重叠","交叠","交叉");
                any(text,"互斥","不得兼报","不能兼报");
            }
            default -> fail("不存在的测试");
        }
    }

    private void all(String text, String... facts) {
        for (String fact : facts) assertTrue(text.contains(fact),"遗漏 " + fact);
    }

    private void any(String text,String... alternatives) {
        assertTrue(List.of(alternatives).stream().anyMatch(text::contains),
                "未核实 " + String.join(" / ",alternatives));
    }
}
