package com.example.signupbackend.builder;

import com.example.signupbackend.service.EventRegulationDocumentService.Block;

import java.util.*;

/** Only the server builds and updates this object. Clients submit scoped operations with a revision. */
public final class BuilderDraft {
    public EventPlan plan = new EventPlan();
    public PendingChange pendingChange;
    public Map<String, Edit> proposedEdits = new LinkedHashMap<>();
    public Map<String, String> comparisonBases = new LinkedHashMap<>();
    public Set<Integer> observedMultiple = new LinkedHashSet<>();
    public boolean suggestedSignupStart;
    public String incomplete;
    public boolean awaitingFirstReading;
    public List<Coverage> coverage = new ArrayList<>();
    public Map<Integer, Integer> expected = new LinkedHashMap<>();
    public Map<Integer, Integer> expectedGroups = new LinkedHashMap<>();
    public List<Source> sources = new ArrayList<>();
    public List<Block> passages = new ArrayList<>();
    public List<String> paperOnly = new ArrayList<>();
    public Map<String, Integer> paperProjectCodes = new LinkedHashMap<>();
    public List<String> mandatoryAutomation = new ArrayList<>();
    public List<AdmissionRequirement> mandatorySettings = new ArrayList<>();
    public Map<String, List<QuotaReview>> quotaReviews = new LinkedHashMap<>();
    public List<String> manual = new ArrayList<>();
    public List<String> suggestions = new ArrayList<>();
    public List<String> unsupported = new ArrayList<>();
    public List<Question> questions = new ArrayList<>();
    public List<Turn> history = new ArrayList<>();
    public List<EventPlan> undo = new ArrayList<>();
    public String fileDigest;
    public String originalSignupEnd;
    public String analysisMode = "本地规则";
    public long fileSize;

    public record Source(String label, String location, String quote) {}
    public record Coverage(String range, boolean projects, boolean rules) {}
    public record Choice(String key, String label) {}
    public record ProjectOption(String title, String type, boolean available, boolean teamQuota,
                                boolean separate, String sharedLabel, boolean confirmMultiple) {}
    public record PendingChange(String id, List<Edit> edits, List<String> changes, List<String> evidence,
                                Map<String, String> proposedChoices, String requestText) {
        public PendingChange {
            proposedChoices = proposedChoices == null ? Map.of() : Map.copyOf(proposedChoices);
        }
        public PendingChange(String id, List<Edit> edits, List<String> changes, List<String> evidence) {
            this(id, edits, changes, evidence, Map.of(), null);
        }
        public PendingChange(String id, List<Edit> edits, List<String> changes, List<String> evidence,
                             Map<String, String> proposedChoices) {
            this(id, edits, changes, evidence, proposedChoices, null);
        }
    }
    public record Question(String id, String title, List<Choice> choices) {}
    public enum Origin { KIMI, LOCAL, BLOCKED, UNAVAILABLE, RECHECK }
    public record Turn(String user, String assistant, List<String> changes, List<String> steps,
                       Map<String,String> proposedChoices, Origin origin, boolean grounded) {
        public Turn(String user, String assistant, List<String> changes, List<String> steps,
                    Map<String, String> proposedChoices, Origin origin) {
            this(user, assistant, changes, steps, proposedChoices, origin, false);
        }
        public Turn(String user, String assistant, List<String> changes, List<String> steps) {
            this(user, assistant, changes, steps, Map.of(), Origin.LOCAL);
        }
    }
    public record Edit(String field, Integer code, String group, String value) {
        static Edit set(String field, String value) { return new Edit(field, null, null, value); }
        static Edit answer(String id, String value) { return new Edit("answer", null, id, value); }
    }
    public record Request(int revision, String message, List<Edit> edits, boolean undo, Boolean readOnly) {
        public Request {
            // Draft clients predating the read-only switch send no such property.
            readOnly = Boolean.TRUE.equals(readOnly);
        }
        public Request(int revision, String message, List<Edit> edits, boolean undo) {
            this(revision, message, edits, undo, false);
        }
    }
    public record Check(String result, List<String> errors, List<Question> pending, List<String> warnings, List<String> unmetAutomation) {
        public boolean ready() { return errors.isEmpty() && pending.isEmpty(); }
    }
    public record View(String id, int revision, String fileName, Long eventId, EventPlan plan,
                       List<Source> sources, List<String> manual, List<String> suggestions,
                       List<Question> questions, List<Turn> history, boolean canUndo, Check check, String analysisMode,
                       List<Coverage> coverage, String incomplete, PendingChange pendingChange,
                       Map<Integer, ProjectOption> projectOptions) {}
    public record Summary(String id, String title, Long eventId, String updatedAt) {}

    // Private organizer notes stay separate from the provider's evidence and the public event.
    List<String> reviewItems() {
        if (plan.reviewNote == null || plan.reviewNote.isBlank()) return manual;
        var items = new ArrayList<String>();
        items.add("编排员补充 · " + plan.reviewNote);
        items.addAll(manual);
        return items;
    }

    public void ask(String id, String title, Choice... choices) {
        if (questions.stream().noneMatch(q -> q.id().equals(id)))
            questions.add(new Question(id, title, List.of(choices)));
    }

    public List<Question> activeQuestions() {
        return questions.stream().filter(q -> {
            if (q.id().startsWith("member:")) return plan.projects.stream().anyMatch(p -> q.id().equals("member:" + p.code));
            if (q.id().startsWith("promotionReview:"))
                return plan.projects.stream().anyMatch(p -> q.id().startsWith("promotionReview:" + p.code + ":"));
            if (q.id().startsWith("younger:")) return plan.projects.stream().anyMatch(p -> q.id().equals("younger:" + p.code)
                    && questions.stream().noneMatch(issue -> issue.id().startsWith("promotionReview:" + p.code + ":")));
            if (q.id().equals("teamFormGender")) return plan.projects.stream().anyMatch(p -> p.code == TaekwondoProjects.TEAM_FORM);
            if (q.id().equals("formLevels")) return plan.projects.stream().anyMatch(p -> p.code == TaekwondoProjects.FORM);
            if (q.id().equals("formAges")) return plan.projects.stream().anyMatch(p -> p.code == TaekwondoProjects.FORM
                    || p.code == TaekwondoProjects.PAIR || p.code == TaekwondoProjects.TEAM_FORM);
            if (q.id().equals("delegationMode")) return plan.projects.stream().anyMatch(p -> p.perDelegation != null);
            if (q.id().startsWith("quota:")) return plan.projects.stream().anyMatch(p -> q.id().startsWith("quota:" + p.code + ":"));
            if (q.id().startsWith("speed:") || q.id().equals("multiple"))
                return plan.projects.stream().anyMatch(p -> p.code == TaekwondoProjects.SPEED);
            if (q.id().startsWith("supplement:"))
                return plan.projects.stream().anyMatch(p -> p.groups.stream()
                        .anyMatch(g -> q.id().equals("supplement:" + p.code + g.name)));
            return true;
        }).toList();
    }

    List<String> paperProjects() {
        return activeQuestions().stream().map(Question::id).filter(id -> id.startsWith("outside:"))
                .map(id -> id.substring(8)).filter(this::paperRegistration).toList();
    }

    boolean paperRegistration(String name) {
        return paperOnly.contains(name);
    }

    public void cite(String label, String location, String quote) {
        String excerpt = quote.strip();
        if (excerpt.length() > 240) excerpt = excerpt.substring(0, 240) + "…";
        Source source = new Source(label, location, excerpt);
        if (sources.size() < 360 && !sources.contains(source)) sources.add(source);
    }
}
