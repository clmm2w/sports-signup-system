package com.example.signupbackend.builder;

import java.util.*;

/** Check citations against this turn's public projection. History and the request are never fact sources. */
final class AnswerSources {
    static final String PAPER = "另收纸质报名表的项目";
    static final String UNSET_QUOTA = "本项目运动员名额";
    record Reference(String type, String quote, Object ref, Integer code, String group, List<QuotaCalculation> checks) {
        Reference {
            ref = RegulationContext.lineNumber(ref);
            checks = checks == null ? List.of() : List.copyOf(checks);
        }
    }
    record Verified(String citations, String comparison, boolean quota, boolean paper) {}
    static final class Missing extends IllegalArgumentException {
        Missing(String notice) {
            super("草稿未变，本轮未提交审核或创建赛事。" + notice + "未能核对答复依据，请补充原文或指定要核对的设置。");
        }
    }

    private final RegulationContext.Selection document;
    private final Map<String,Object> draft;
    private final Map<String,String> policies;
    private final Set<String> review;

    AnswerSources(RegulationContext.Selection document, Map<String,Object> draft,
                  Map<String,String> capabilities, Set<String> review) {
        this.document = document;
        this.draft = draft;
        this.policies = new HashMap<>(BuilderCapabilities.FIXED_POLICIES);
        this.policies.putAll(capabilities);
        this.review = review;
    }

    Missing missing() { return new Missing(document.notice()); }

    Verified verify(List<Reference> references, EventPlan plan, String question) {
        if (references == null || references.isEmpty() || references.size() > 12) throw missing();
        var citations = new LinkedHashSet<String>();
        var comparisons = new LinkedHashSet<String>();
        boolean quota = false, paper = false, incomplete = false;
        for (Reference r : references) {
            if (r == null || r.type == null || r.quote == null || r.quote.isBlank()) throw missing();
            if (r.ref != null && !"regulation".equals(r.type)
                    || (r.code != null || r.group != null) && !"draft".equals(r.type)) throw missing();
            String label = switch (r.type) {
                case "regulation" -> document.cite(r.quote, (Integer) r.ref);
                case "draft" -> draftField(r);
                case "policy" -> policies.containsKey(r.quote) ? "平台规则 · " + r.quote : null;
                case "review" -> review.contains(r.quote) ? "草稿核对 · " + r.quote : null;
                default -> null;
            };
            if (label == null) throw missing();
            citations.add(label);
            boolean projected = "draft".equals(r.type);
            paper |= projected && PAPER.equals(r.quote);
            String field = projected ? ModelEdits.quotaField(r.quote) : null;
            if (field == null && !(projected && UNSET_QUOTA.equals(r.quote))) {
                if (!r.checks.isEmpty()) throw missing();
                continue;
            }
            quota = true;
            if (r.checks.size() > 8) throw missing();
            if (r.checks.isEmpty()) incomplete = true;
            for (var check : r.checks) {
                try {
                    if (field == null && !"lookup".equals(check.basis())) throw missing();
                    String result = check.render(plan,question,field,r.code);
                    if (!result.isBlank()) comparisons.add(result);
                } catch (IllegalArgumentException invalid) {
                    incomplete = true;
                }
            }
        }
        String text = incomplete ? "仅列出核实过的设置。核算范围或数量依据不足，暂不判断是否超额。"
                : comparisons.isEmpty() ? "" : String.join("\n",comparisons) + "\n以上仅核算所列人数上限。";
        return new Verified("依据 · " + String.join("\n依据 · ",citations), text, quota, paper);
    }

    private String draftField(Reference source) {
        Object scope = draft;
        String label = "当前草稿";
        if (source.code != null) {
            var project = row(draft.get("项目"), "项目编号", source.code);
            if (project == null) return null;
            scope = project;
            label += " · " + project.get("常用名称");
            if (source.group != null) {
                scope = row(project.get("组别与级别"), "组别", source.group);
                if (scope == null) return null;
                label += " · " + source.group;
            }
        } else if (source.group != null) return null;
        else if (ModelEdits.quotaField(source.quote) != null || UNSET_QUOTA.equals(source.quote)) {
            // A missing code never selects a project. List published values with their owners instead.
            var matching = new ArrayList<String>();
            if (draft.get("项目") instanceof List<?> projects)
                for (var item : projects)
                    if (item instanceof Map<?,?> project && project.containsKey(source.quote))
                        matching.add(label + " · " + project.get("常用名称") + " · " + source.quote
                                + " " + project.get(source.quote));
            if (!matching.isEmpty()) return String.join("\n依据 · ",matching);
        }
        var matches = new ArrayList<Object>();
        collectFields(scope, source.quote, matches);
        if (matches.isEmpty()) return null;
        String field = label + " · " + source.quote;
        // Show scalar values from the draft itself. Do not present one project's value as a global limit.
        if (matches.size() != 1) return field;
        Object value = matches.get(0);
        if (value instanceof Boolean flag) return field + " " + (flag ? "是" : "否");
        if (value instanceof List<?> list && source.quote.equals(ModelEdits.display("delegations")))
            return field + " " + String.join("、",list.stream().map(Object::toString).toList()) + "（后队沿用最后一项）";
        if (value instanceof Number || value instanceof String s && !s.isBlank() && s.length() <= 100)
            return field + " " + value;
        return field;
    }

    private static Map<?,?> row(Object rows, String field, Object id) {
        if (rows instanceof List<?> list)
            for (var item : list) if (item instanceof Map<?,?> map && id.equals(map.get(field))) return map;
        return null;
    }

    private static void collectFields(Object value, String name, List<Object> matches) {
        if (value instanceof Map<?,?> map) {
            if (map.containsKey(name)) matches.add(map.get(name));
            else map.values().forEach(v -> collectFields(v,name,matches));
        }
        if (value instanceof List<?> rows) rows.forEach(v -> collectFields(v,name,matches));
    }
}
