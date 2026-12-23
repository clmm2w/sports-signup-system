package com.example.signupbackend.builder;

import com.example.signupbackend.service.EventRegulationDocumentService.Block;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Preserve document locations when folding wrapped weight lists and table cells. */
final class RegulationLines {
    record Line(String location, String original, String value) {
        void cite(BuilderDraft draft, String label) { draft.cite(label, location, original); }
    }
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern WEIGHT_CONTINUATION = Pattern.compile("(?i)^\\d+(?:\\.\\d+)?(?:kg|公斤)");

    static List<Line> from(List<Block> blocks) { return lines(blocks,true); }

    static List<Line> forModel(List<Block> blocks) { return lines(blocks,false); }

    private static List<Line> lines(List<Block> blocks, boolean legacy) {
        List<Line> lines = new ArrayList<>();
        for (Block block : blocks) {
            // Keep cell paragraphs together when a Word table lists multiple groups in column one.
            String[] rows = block.location().contains("个表格第") && block.text().contains("\t")
                    ? new String[]{block.text()} : block.text().split("\\R");
            for (String raw : rows) {
                String original = raw.strip();
                String value = WHITESPACE.matcher(Normalizer.normalize(original, Normalizer.Form.NFKC)).replaceAll("")
                        .replaceAll("[\\u200e\\u200f]", "").replace('˙', '·').replaceAll("[—–－~～]", "-")
                        .replaceAll("(?<=[年日月\\d])至(?=\\d)", "-")
                        .replaceAll("(?i)kg|公斤|千克", "kg");
                if (value.isEmpty() || legacy && value.matches("(?:第)?\\d{1,3}页?")) continue;
                if (value.length() > 4096 || lines.size() >= 3500)
                    throw new IllegalArgumentException("规程行数或段落过长，请上传分段清晰的正文");
                if (legacy && !lines.isEmpty() && WEIGHT_CONTINUATION.matcher(value).find()) {
                    Line prev = lines.get(lines.size() - 1);
                    if (prev.value().matches(".*kg[、,;]$")) {
                        lines.remove(lines.size() - 1);
                        value = prev.value() + value;
                        original = prev.original() + original;
                        if (value.length() > 4096) throw new IllegalArgumentException("级别列表过长，请核对分组");
                    }
                }
                lines.add(new Line(block.location(), original, value));
            }
        }
        return lines;
    }

    // Retain both lines when a PDF wraps inside the matching phrase.
    static void cite(BuilderDraft draft, List<Line> lines, Matcher match, String label) {
        int offset = 0;
        StringBuilder original = new StringBuilder();
        String location = null;
        for (Line line : lines) {
            offset += line.value().length();
            if (offset <= match.start()) continue;
            if (location == null) location = line.location();
            else if (!location.equals(line.location())) {
                draft.cite(label, location, original.toString());
                location = line.location();
                original.setLength(0);
            }
            original.append(line.original());
            if (offset >= match.end()) break;
        }
        if (location != null) draft.cite(label, location, original.toString());
    }
}
