package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Source;
import com.example.signupbackend.builder.RegulationLines.Line;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;

import java.util.*;

/** Lexical retrieval only. Labels can locate evidence, never provide or replace the quoted text. */
final class RegulationSearch {
    private RegulationSearch() {}
    record Hit(int index, double score) {}

    static List<Source> find(List<Block> masked, String message) {
        var rows = RegulationLines.forModel(masked);
        var hits = rank(rows, message, List.of(), List.of());
        if (hits.isEmpty()) return List.of();
        return hits.stream().filter(h -> h.score() >= hits.get(0).score() * 0.6)
                .map(h -> rows.get(h.index()))
                .filter(row -> row.original().length() <= 360)
                .map(row -> new Source("规程原文", row.location(), row.original())).distinct().limit(3).toList();
    }

    static List<Hit> rank(List<Line> rows, String message, List<Source> sources, List<String> recent) {
        var query = new HashMap<String, Double>();
        terms(message).forEach(term -> query.put(term, 1.0));
        for (int i = 1; i <= Math.min(2, recent.size()); i++) {
            double weight = 0.4 / i;
            terms(recent.get(recent.size() - i)).forEach(term -> query.putIfAbsent(term, weight));
        }
        record Anchor(String quote, Set<String> terms) {}
        var anchors = new HashMap<String, List<Anchor>>();
        for (var source : sources) {
            var labels = terms(source.label());
            labels.retainAll(query.keySet());
            if (labels.isEmpty()) continue;
            String quote = RegulationEvidence.fold(source.quote());
            if (!quote.isBlank()) anchors.computeIfAbsent(source.location(), ignored -> new ArrayList<>())
                    .add(new Anchor(quote, labels));
        }
        var counts = new HashMap<String, Integer>();
        var matches = new ArrayList<Set<String>>();
        for (var row : rows) {
            String text = RegulationEvidence.fold(row.original());
            var tokens = tokens(text);
            for (var anchor : anchors.getOrDefault(row.location(), List.of())) {
                if (text.contains(anchor.quote()) || anchor.quote().contains(text)) tokens.addAll(anchor.terms());
            }
            tokens.retainAll(query.keySet());
            tokens.forEach(t -> counts.merge(t, 1, Integer::sum));
            matches.add(tokens);
        }
        var hits = new ArrayList<Hit>();
        for (int i = 0; i < rows.size(); i++) {
            double score = 0;
            for (var token : matches.get(i)) {
                double rarity = Math.log1p((double) rows.size() / counts.get(token));
                score += query.get(token) * rarity * (token.length() == 1 ? 0.35 : 1);
            }
            if (score > 0) hits.add(new Hit(i, score));
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed());
        return hits;
    }

    private static Set<String> terms(String input) {
        return tokens(RegulationEvidence.fold(input));
    }

    private static Set<String> tokens(String text) {
        var tokens = new HashSet<String>();
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isLetterOrDigit(text.charAt(i))) continue;
            tokens.add(text.substring(i, i + 1));
            if (i > 0 && Character.isLetterOrDigit(text.charAt(i - 1)))
                tokens.add(text.substring(i - 1, i + 1));
        }
        return tokens;
    }
}
