package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Source;
import com.example.signupbackend.builder.RegulationLines.Line;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;

import java.util.*;

/** Short documents fit verbatim. Long-document excerpts retain nearby rows and table headers. */
final class RegulationContext {
    private static final int BUDGET = 14_000;
    private RegulationContext() {}

    record Excerpt(String 范围, List<String> 原文) {}

    /** References identify one displayed row. No range, list, float or trailing text is a row ID. */
    static Integer lineNumber(Object ref) {
        if (ref == null) return null;
        if (ref instanceof Integer index && index > 0) return index;
        if (ref instanceof String raw) {
            String number = raw.strip();
            if (number.startsWith("[") && number.endsWith("]"))
                number = number.substring(1,number.length() - 1);
            if (number.matches("[1-9][0-9]{0,4}")) return Integer.valueOf(number);
        }
        throw new IllegalArgumentException("行号格式无效");
    }

    /** The citation boundary is exactly the rows in this call, never the entire uploaded document. */
    record Selection(List<Line> lines, boolean partial) {
        Excerpt excerpt() {
            String scope = partial ? "相关摘录，未覆盖全文。未检索到的条款不能断言不存在，缺少依据时请编排员核对原件。"
                    : lines.isEmpty() ? "未取得原文" : "全文";
            var rows = new ArrayList<String>();
            for (int i = 0; i < lines.size(); i++) rows.add("[" + (i + 1) + "] " + render(lines.get(i)));
            return new Excerpt(scope, rows);
        }

        String notice() {
            if (!partial) return "";
            return lines.isEmpty() ? "本轮未检索到相关条文，未覆盖全文。"
                    : "本轮规程依据为相关摘录，未覆盖全文。";
        }

        String cite(String quote, Integer ref) {
            if (quote == null || quote.isBlank() || quote.length() > 360) return null;
            if (ref != null && (ref < 1 || ref > lines.size())) return null;
            String hit = null;
            for (var row : ref == null ? lines : List.of(lines.get(ref - 1))) {
                if (!row.original().contains(quote)) continue;
                if (new RegulationEvidence(List.of(row)).resolve(quote) == null) continue;
                String cited = "规程 · " + row.location() + "「" + quote + "」";
                if (hit != null && !hit.equals(cited)) return null;
                hit = cited;
            }
            return hit;
        }
    }

    static Excerpt forQuestion(List<Block> masked, String message, List<Source> sources, List<String> recent) {
        return select(masked, message, sources, recent).excerpt();
    }

    static Selection select(List<Block> masked, String message, List<Source> sources, List<String> recent) {
        var rows = RegulationLines.forModel(masked);
        int total = rows.stream().mapToInt(RegulationContext::cost).sum();
        if (total <= BUDGET) return new Selection(rows, false);
        var hits = RegulationSearch.rank(rows, message, sources, recent);
        int budget = BUDGET;
        var picked = new TreeSet<Integer>();
        // Cover independent matches before spending the rest on neighboring context.
        for (var hit : hits) {
            budget = include(rows, hit.index(), picked, budget);
            if (budget <= BUDGET / 3) break;
        }
        for (var hit : hits) {
            int index = hit.index();
            budget = include(rows, index, picked, budget);
            if (picked.contains(index)) {
                budget = include(rows, index - 1, picked, budget);
                budget = include(rows, index + 1, picked, budget);
            }
            if (budget < 60) break;
        }
        return new Selection(picked.stream().map(rows::get).toList(), true);
    }

    private static int include(List<Line> rows, int index, Set<Integer> picked, int budget) {
        if (index < 0 || index >= rows.size() || picked.contains(index)) return budget;
        int header = RegulationSections.tableHeader(rows, index);
        int size = cost(rows.get(index));
        if (header >= 0 && !picked.contains(header)) size += cost(rows.get(header));
        if (size > budget) return budget;
        picked.add(index);
        if (header >= 0) picked.add(header);
        return budget - size;
    }

    private static int cost(Line line) { return render(line).length() + 11; }
    private static String render(Line line) { return line.location() + " " + line.original(); }
}
