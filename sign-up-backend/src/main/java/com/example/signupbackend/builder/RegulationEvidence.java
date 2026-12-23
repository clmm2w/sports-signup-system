package com.example.signupbackend.builder;

import com.example.signupbackend.builder.RegulationLines.Line;
import com.example.signupbackend.builder.RegulationProposal.Claim;

import java.math.BigDecimal;
import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Resolves evidence against the same numbered, redacted text the provider saw. No rule inference. */
final class RegulationEvidence {
    private static final Pattern KG = Pattern.compile("(?<![\\d.])(\\d{1,3}(?:\\.\\d+)?)kg(\\+?)", Pattern.CASE_INSENSITIVE);
    private final List<Line> lines;
    private final int[] offsets;
    private final String text;

    RegulationEvidence(List<Line> lines) {
        this.lines = lines;
        offsets = new int[lines.size() + 1];
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String value = fold(lines.get(i).original());
            if (!joined.isEmpty() && !value.isEmpty() && Character.isDigit(joined.charAt(joined.length() - 1))
                    && Character.isDigit(value.charAt(0))) joined.append(' ');
            offsets[i] = joined.length();
            joined.append(value);
        }
        offsets[lines.size()] = joined.length();
        text = joined.toString();
    }

    record Citation(String location, String quote, int firstLine, int lastLine) {
        void addTo(BuilderDraft draft, String label) {
            draft.cite(label, location, quote);
        }
    }

    Citation resolve(String quote) {
        return find(quote,null,false);
    }

    /** Rule evidence must identify one occurrence, including when providers omit line numbers. */
    Citation locate(Claim claim) {
        return locate(claim.quote(),claim.refs());
    }

    Citation locate(String quote, List<Integer> refs) {
        if (refs != null && cited(refs).isEmpty()) return null;
        return find(quote,refs == null ? null : new LinkedHashSet<>(refs),true);
    }

    /** Offsets are relative to the normalized evidence, never to a file or the unredacted source. */
    record Match(Citation source, int start, int end) {}

    Match match(Claim claim) {
        if (cited(claim.refs()).isEmpty()) return null;
        return match(claim.quote(),new LinkedHashSet<>(claim.refs()),true);
    }

    boolean sameMeasurement(Match a, Match b, Unit unit) {
        int start = Math.max(a.start,b.start);
        int end = Math.min(a.end,b.end);
        return end > start && !numericTokens(text.substring(start,end),unit).isEmpty();
    }

    List<Integer> unaccounted(BitSet people, BitSet teams) {
        var missing = new ArrayList<Integer>();
        for (int i = 0; i < lines.size(); i++) {
            if (hasHeadcount(uncovered(i,people)) || hasTeamCount(uncovered(i,teams))) missing.add(i+1);
        }
        return missing;
    }

    private String uncovered(int line, BitSet covered) {
        int begin = offsets[line], end = offsets[line+1];
        var result = new StringBuilder(text.substring(begin,end));
        for (int i=covered.nextSetBit(begin); i>=0 && i<end; i=covered.nextSetBit(i+1)) result.setCharAt(i-begin,' ');
        return result.toString();
    }

    private Citation find(String quote, Set<Integer> refs, boolean unique) {
        var match = match(quote,refs,unique);
        return match == null ? null : match.source;
    }

    private Match match(String quote, Set<Integer> refs, boolean unique) {
        if (quote == null || quote.length() > 360) return null;
        String key = fold(quote);
        if (key.length() < 2) return null;
        Match found = null;
        for (int start = text.indexOf(key); start >= 0; start = text.indexOf(key, start + 1)) {
            int end = start + key.length();
            if (cutsNumber(start) || cutsNumber(end)) continue;
            int first = lineAt(start), last = lineAt(end - 1);
            if (refs != null && !covers(refs,first+1,last+1)) continue;
            String location = lines.get(first).location();
            if (!lines.get(last).location().equals(location)) {
                if (location.endsWith("页") && refs == null) continue;
                location += " 至 " + lines.get(last).location();
            }
            if (found != null) return null;
            found = new Match(new Citation(location, quote.strip(), first + 1, last + 1),start,end);
            if (!unique) break;
        }
        return found;
    }

    private boolean covers(Set<Integer> refs, int first, int last) {
        for (int n=first; n<=last; n++) if (!refs.contains(n)) return false;
        return true;
    }

    boolean contains(Claim claim, String value) {
        if (value == null || value.isBlank()) return false;
        String exact = fold(value);
        if (claim.quote() != null && fold(claim.quote()).contains(exact)) return true;
        var source = locate(claim);
        if (source == null || claim.refs() == null) return false;
        // Do not borrow a project or owner from a different clause of the same row.
        return claim.refs().stream().filter(id -> id < source.firstLine() || id > source.lastLine())
                .anyMatch(id -> fold(lines.get(id-1).original()).contains(exact));
    }

    void cite(BuilderDraft draft, String label, Claim claim, Citation main) {
        main.addTo(draft,label);
        if (claim.refs() == null) return;
        for (int id : new LinkedHashSet<>(claim.refs())) {
            if (id < main.firstLine() || id > main.lastLine())
                lines.get(id - 1).cite(draft,label + " · 上下文");
        }
    }

    // A paragraph assembled from multiple complete source sentences is never shown as one quotation.
    List<Citation> sentences(String text) {
        var whole = resolve(text);
        if (whole != null) return List.of(whole);
        if (text == null || text.length() > 1000) return List.of();
        var boundary = BreakIterator.getSentenceInstance(Locale.CHINA);
        boundary.setText(text);
        var result = new ArrayList<Citation>();
        int start = boundary.first();
        for (int end = boundary.next(); end != BreakIterator.DONE; start = end, end = boundary.next()) {
            if (result.size() >= 8) return List.of();
            var citation = resolve(text.substring(start,end));
            if (citation == null) return List.of();
            result.add(citation);
        }
        return result;
    }

    void manual(BuilderDraft draft, String quote) {
        var verified = sentences(quote);
        if (verified.isEmpty()) {
            String note = "有现场事项未找到连续原文，请核对原件。";
            if (!draft.suggestions.contains(note)) draft.suggestions.add(note);
            return;
        }
        for (var original : verified) addManual(draft,original);
    }

    private void addManual(BuilderDraft draft, Citation original) {
        String key = fold(original.quote());
        if (draft.manual.stream().anyMatch(text -> fold(text).contains(key))) return;
        draft.manual.removeIf(text -> key.contains(fold(text)));
        original.addTo(draft, "人工核对");
        draft.manual.add(original.quote());
    }

    private boolean cutsNumber(int offset) {
        if (offset <= 0 || offset >= text.length()) return false;
        char a = text.charAt(offset - 1), b = text.charAt(offset);
        return (Character.isDigit(a) && Character.isDigit(b))
                || (chineseNumber(a) && chineseNumber(b))
                || (a == '.' && Character.isDigit(b) && offset > 1 && Character.isDigit(text.charAt(offset - 2)));
    }

    private static boolean chineseNumber(char c) {
        return digit(c) >= 0 || c == '十' || c == '百';
    }

    private int lineAt(int offset) {
        int index = java.util.Arrays.binarySearch(offsets, offset);
        return index >= 0 ? index : -index - 2;
    }

    List<Line> cited(List<Integer> refs) {
        if (refs == null || refs.isEmpty() || refs.size() > 120) return List.of();
        var selected = new ArrayList<Line>();
        for (Integer number : new LinkedHashSet<>(refs)) {
            if (number == null || number < 1 || number > lines.size()) return List.of();
            selected.add(lines.get(number - 1));
        }
        return selected;
    }

    // Preserve numbers and punctuation. Ignore only layout differences across lines and full-width glyphs.
    static String fold(String value) {
        StringBuilder result = new StringBuilder();
        boolean space = false;
        for (char c : Normalizer.normalize(value, Normalizer.Form.NFKC).toCharArray()) {
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                space = true;
                continue;
            }
            if (space && !result.isEmpty() && Character.isDigit(c)
                    && Character.isDigit(result.charAt(result.length() - 1))) result.append(' ');
            result.append(c);
            space = false;
        }
        return result.toString().toLowerCase(Locale.ROOT);
    }

    // Used only to compare two excerpts after source validation. Do not relax resolve() with this.
    static String clauseKey(String quote) {
        String value = fold(quote);
        int end = value.length();
        while (end > 0 && Character.getType(value.charAt(end - 1)) == Character.OTHER_PUNCTUATION) end--;
        return value.substring(0, end);
    }

    static boolean containsNumber(String evidence, Number value) {
        return numbers(evidence).contains(new BigDecimal(value.toString()).stripTrailingZeros());
    }

    /** Only check explicit sex-labelled rows. Combined or unlabelled columns need separate review. */
    static boolean matchesWeightRows(List<Line> rows, EventPlan.Group group) {
        for (var row : rows) {
            String text = fold(row.value());
            boolean male = text.contains("男"), female = text.contains("女");
            if (male == female || !text.contains(fold(group.name))) continue;
            var matches = KG.matcher(text);
            var proposed = male ? group.male : group.female;
            int position = -1;
            while (matches.find()) {
                String token = matches.group(1) + "kg" + matches.group(2);
                int order = proposed.indexOf(token);
                if (order <= position) return false;
                position = order;
            }
        }
        return true;
    }

    /** Numeric tokens only. A limit of 2 cannot be supported by the year 2027 or the number 12. */
    enum Unit {
        PERSON("人名位"), TEAM("队支组"), DELEGATION("队"), ITEM("个级项"), GROUP("个组");
        final String counters;
        Unit(String counters) { this.counters = counters; }
    }

    static boolean measured(String source, Integer value, Unit unit) {
        return source != null && value != null && value > 0 && value <= 99999 &&
                numericTokens(source, unit).contains(BigDecimal.valueOf(value).stripTrailingZeros());
    }

    static boolean hasHeadcount(String source) {
        return !numericTokens(source,Unit.PERSON).isEmpty();
    }

    static boolean atMostOneHeadcount(String source) {
        return numericTokens(source,Unit.PERSON).size() <= 1;
    }

    static boolean hasTeamCount(String source) {
        return !numericTokens(source,Unit.TEAM).isEmpty();
    }

    static boolean singleMeasurement(String source, Integer value, Unit unit) {
        if (source == null || value == null || value < 1 || value > 99999) return false;
        var tokens = numericTokens(source,unit);
        return tokens.size() == 1 && tokens.get(0).compareTo(BigDecimal.valueOf(value)) == 0;
    }

    static Set<BigDecimal> numbers(String source) {
        return new LinkedHashSet<>(numericTokens(source,null));
    }

    /** Each proposed value needs its own occurrence, in the cited order. */
    static boolean orderedNumbers(String source, List<BigDecimal> expected) {
        var tokens = numericTokens(source,null).iterator();
        for (var number : expected) {
            boolean seen = false;
            while (tokens.hasNext()) {
                if (tokens.next().compareTo(number) == 0) { seen = true; break; }
            }
            if (!seen) return false;
        }
        return true;
    }

    private static List<BigDecimal> numericTokens(String source, Unit unit) {
        var result = new ArrayList<BigDecimal>();
        String text = Normalizer.normalize(source, Normalizer.Form.NFKC);
        for (int i = 0; i < text.length();) {
            char c = text.charAt(i);
            if (Character.isDigit(c)) {
                int start = i++;
                while (i < text.length() && Character.isDigit(text.charAt(i))) i++;
                if (i + 1 < text.length() && text.charAt(i) == '.' && Character.isDigit(text.charAt(i + 1))) {
                    i++;
                    while (i < text.length() && Character.isDigit(text.charAt(i))) i++;
                }
                if (i - start <= 12 && matchesUnit(text, i, unit)) result.add(new BigDecimal(text.substring(start, i)).stripTrailingZeros());
            } else if (digit(c) >= 0 || c == '十' || c == '百') {
                int total = 0, part = 0;
                while (i < text.length()) {
                    c = text.charAt(i);
                    if (digit(c) >= 0) part = Math.min(100000, part * 10 + digit(c));
                    else if (c == '十' || c == '百') {
                        total += Math.max(part, 1) * (c == '十' ? 10 : 100);
                        part = 0;
                    } else break;
                    i++;
                }
                if (matchesUnit(text, i, unit)) result.add(BigDecimal.valueOf(total + part).stripTrailingZeros());
            } else i++;
        }
        return result;
    }

    private static boolean matchesUnit(String text, int index, Unit unit) {
        if (unit == null) return true;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++;
        if (unit == Unit.DELEGATION && text.startsWith("代表队",index)) return true;
        return index < text.length() && unit.counters.indexOf(text.charAt(index)) >= 0;
    }

    private static int digit(char c) {
        return c == '两' ? 2 : c == '〇' ? 0 : "零一二三四五六七八九".indexOf(c);
    }
}
