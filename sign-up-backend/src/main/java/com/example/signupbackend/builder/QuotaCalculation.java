package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;

import java.math.BigDecimal;
import java.util.*;

/** A read-only comparison of one declared quota. It never grants eligibility or changes the draft. */
record QuotaCalculation(String basis, Quantity limit, Quantity total, Quantity before, Quantity added,
                        Boolean distinct, Quantity team, String group, String division, String level) {
    record Quantity(Integer value, String quote) {}

    String render(EventPlan plan, String question, String field, Integer code) {
        if ("lookup".equals(basis) && limit == null && total == null && before == null && added == null
                && team == null && group == null && division == null && level == null && distinct == null) return "";
        var target = new Edit(field, code, null, "");
        require(ModelEdits.isSetting(target));
        ModelEdits.verifyTarget(plan, target, question);
        var input = new Inputs(question);
        var project = code == null ? null : plan.find(code);
        String label = (code == null ? "" : TaekwondoProjects.SHORT.get(code) + " · ") + ModelEdits.display(field);
        boolean byTeam = field.equals("delegations") || field.equals("perDelegation");
        require(byTeam == (team != null));
        int number = 0;
        if (byTeam) {
            number = input.read(team, true, false);
            require(!plan.delegations.isEmpty() && (plan.maxDelegations == null || number <= plan.maxDelegations));
            label += " · 第" + number + "队";
        }
        if ("perLevel".equals(field)) {
            require(group != null && division != null && level != null && question.contains(group) && question.contains(level));
            var row = project.find(group);
            String category = switch (division) {
                case "male" -> row.male.contains(level) ? "男子" : null;
                case "female" -> row.female.contains(level) ? "女子" : null;
                case "shared" -> row.shared.contains(level) ? "混合" : null;
                default -> null;
            };
            require(category != null);
            label += " · " + group + " " + category + " " + level;
        } else require(group == null && division == null && level == null);

        // Take limits from the actual draft. A team count or required roster size is not a headcount ceiling.
        Integer current = switch (field) {
            case "unitLimit" -> plan.unitLimit;
            case "perUnit" -> project.perUnit;
            case "perLevel" -> project.perLevel;
            case "perDelegation" -> project.perDelegation;
            case "delegations" -> plan.delegations.get(Math.min(number,plan.delegations.size()) - 1);
            default -> throw new IllegalArgumentException("该字段不是运动员人数上限");
        };
        boolean hypothetical = "hypothesis".equals(basis);
        require(hypothetical || "draft".equals(basis));
        require(hypothetical == (limit != null));
        require(hypothetical || current != null && current > 0);
        int ceiling = hypothetical ? input.read(limit,false,false) : current;
        String equation = "";
        int count;
        if (total != null) {
            require(before == null && added == null && distinct == null);
            count = input.read(total,false,false);
        } else {
            require(Boolean.TRUE.equals(distinct));
            int existing = input.read(before,false,true);
            int extra = input.read(added,false,false);
            count = existing + extra;
            equation = "按新增人员均未计入，" + existing + " + " + extra + " = " + count + " 人。";
        }
        String result = count > ceiling ? " > " + ceiling + "，超出 " + (count - ceiling) + " 人"
                : " ≤ " + ceiling + (count == ceiling ? "，已达上限" : "，未超出此项上限");
        return (hypothetical ? "假设" : "当前草稿") + " · " + label + "\n" + equation + count + result
                + "。\n本轮数量依据「" + String.join("」「",input.quotes) + "」。";
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("核算对象或数量依据不完整");
    }

    /** Each number must have a distinct, uncut occurrence in this subquestion. */
    private static final class Inputs {
        private final String text;
        private final RegulationEvidence evidence;
        private final BitSet used = new BitSet();
        private final List<String> quotes = new ArrayList<>();

        Inputs(String text) {
            this.text = text;
            evidence = new RegulationEvidence(List.of(new RegulationLines.Line("本轮",text,text)));
        }

        int read(Quantity input, boolean team, boolean zeroAllowed) {
            require(input != null && input.value != null && input.quote != null);
            int value = input.value;
            String quote = input.quote;
            require(value >= (zeroAllowed ? 0 : 1) && value <= 99999 && evidence.locate(quote,null) != null);
            int start = text.indexOf(quote);
            require(start >= 0 && used.get(start,start + quote.length()).isEmpty());
            BigDecimal expected = BigDecimal.valueOf(value).stripTrailingZeros();
            require(RegulationEvidence.numbers(quote).equals(Set.of(expected))
                    && !RegulationEvidence.orderedNumbers(quote,List.of(expected,expected)));
            require(team ? !RegulationEvidence.hasHeadcount(quote) : !RegulationEvidence.hasTeamCount(quote));
            used.set(start,start + quote.length());
            quotes.add(quote);
            return value;
        }
    }
}
