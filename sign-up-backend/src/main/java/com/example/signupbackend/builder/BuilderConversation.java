package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.service.KimiAiClient.AiProviderException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;


@Service
@RequiredArgsConstructor
final class BuilderConversation {
    private final BuilderModel model;
    private final PlanEditor editor;
    private final PlanValidator validator;

    record Result(String text, List<String> changes, Map<String,String> proposedChoices, Origin origin, boolean grounded) {
        Result(String text, List<String> changes, Map<String,String> proposedChoices, Origin origin) {
            this(text, changes, proposedChoices, origin, false);
        }
        Result(String text, List<String> changes) { this(text,changes,Map.of(),Origin.LOCAL); }
    }

    Result respond(long owner, BuilderDraft d, Request r, BuilderCapabilities.Available caps, BuilderProgress step) {
        Check check = validator.check(d, caps);
        String message = Objects.toString(r.message(), "").strip();
        boolean explicit = r.edits() != null && !r.edits().isEmpty();
        if (r.readOnly() && (r.undo() || explicit))
            throw new IllegalArgumentException("仅提问模式不能修改草稿");
        if (r.undo()) {
            if (explicit) throw new IllegalArgumentException("请单独撤销最近一次修改");
            var changes = editor.undo(d);
            String notice = d.pendingChange == null ? "" : "旧的修改建议已失效。";
            d.pendingChange = null;
            return new Result("已撤销最近一次修改。" + notice, changes);
        }
        if (explicit) {
            if (r.edits().stream().anyMatch(e -> e != null && "proposal".equals(e.field())))
                return decide(d, r.edits(), caps, check, step);
            return apply(d, r.edits(), check, step);
        }
        if (message.isBlank()) throw new IllegalArgumentException("请输入问题或修改要求");
        if (model.available()) return interact(owner, d, message, r.readOnly(), caps, check, step);
        if (model.enabled()) {
            step.accept("Kimi 配置缺失，保留原草稿");
            return new Result("Kimi 暂不可用，草稿未变。请在预览中核对配置或联系管理员。",List.of(),Map.of(),Origin.UNAVAILABLE);
        }
        return new Result(OfflineBuilderConversation.answer(d, check, model.localExcerpts(d, message)), List.of());
    }

    private Result interact(long owner, BuilderDraft d, String message, boolean readOnly,
                            BuilderCapabilities.Available caps, Check check, BuilderProgress step) {
        step.accept("结合规程、草稿和系统能力分析");
        BuilderModel.Reply reply;
        try {
            reply = model.chat(owner, message, d, check, caps, !readOnly, step);
        } catch (RuntimeException unavailable) {
            if (Thread.currentThread().isInterrupted() || unavailable instanceof java.util.concurrent.CancellationException)
                throw new java.util.concurrent.CancellationException();
            if (unavailable instanceof AnswerSources.Missing missing) {
                step.accept("未能核对答复依据，保留原草稿");
                return new Result(missing.getMessage(), List.of(),Map.of(),Origin.BLOCKED);
            }
            if (unavailable instanceof IllegalArgumentException) {
                step.accept("未通过答复校验，保留原草稿");
                return new Result("这次答复未通过核对，草稿未变。请查看预览中的设置和原文依据。", List.of(),Map.of(),Origin.BLOCKED);
            }
            String reason = unavailable instanceof AiProviderException provider
                    ? BuilderModel.providerFailure(provider) : "模型暂不可用";
            step.accept(reason + "，保留原草稿");
            return new Result(reason + "，草稿未变。以下为本地核对结果。\n" + summary(d,check),
                    List.of(), Map.of(), Origin.UNAVAILABLE);
        }
        var proposed = reply.proposedChoices();
        String suggestion = proposed.isEmpty() ? "" : "已标出建议选项，请核对并点选确认。";
        // On an edit or suggestion this contains only separately sourced answers to independent questions.
        String extra = reply.reply().isBlank() ? "" : "\n" + reply.reply();
        if (reply.edits().isEmpty()) {
            return new Result(suggestion.isEmpty() ? reply.reply() : suggestion + extra, List.of(), proposed,
                    Origin.KIMI, "answer".equals(reply.intent()));
        }
        if (readOnly) throw new IllegalArgumentException("仅提问模式不能修改草稿");
        step.accept("核对每项修改的对象、数值与依据");
        try {
            if (!proposed.isEmpty() && reply.edits().stream().allMatch(ModelEdits.Operation::plainSet)
                    && editor.repeatsChoices(d, check.pending(), proposed,
                    reply.edits().stream().map(ModelEdits.Operation::assignment).toList()))
                return new Result(suggestion + extra, List.of(), proposed, Origin.KIMI);

            var batch = ModelEdits.prepare(d.plan, message, reply.evidence(), reply.edits());
            var diff = preview(d, batch.edits(), caps);
            String uncovered = batch.uncovered(message);
            if (diff.isEmpty())
                return new Result("与当前草稿一致，未作修改。" + uncovered + suggestion + extra, List.of(), proposed, Origin.KIMI);
            boolean replacing = d.pendingChange != null;
            d.pendingChange = new PendingChange(UUID.randomUUID().toString(), batch.edits(), diff,
                    batch.evidence(), proposed, message);
            String note = replacing ? "本次建议已替换上次待采纳的修改。" : "";
            String followUp = proposed.isEmpty() ? "" : "另有建议选项，采纳后仍需逐项确认。";
            return new Result(note + "草稿未变。请对照本轮原话核对差异，采纳只会应用列出的修改。" + followUp + uncovered + extra,
                    List.of(), proposed, Origin.KIMI);
        } catch (IllegalArgumentException invalid) {
            return new Result("草稿未变。" + invalid.getMessage(), List.of(), Map.of(), Origin.BLOCKED);
        }
    }

    /** Check assignments before adding new requirements, which may intentionally block creation. */
    List<String> preview(BuilderDraft current, List<Edit> edits, BuilderCapabilities.Available caps) {
        var trial = editor.copyForPreview(current);
        trial.pendingChange = null;
        var prior = validator.check(trial, caps);
        var changes = new ArrayList<String>();
        var settings = edits.stream().filter(ModelEdits::isSetting).toList();
        var requirements = edits.stream().filter(e -> Set.of("require", "automation").contains(e.field())).toList();
        if (settings.size() + requirements.size() != edits.size())
            throw new IllegalArgumentException("建议含不可直接修改的设置。");
        if (!settings.isEmpty()) {
            // Incomplete documents can hide pending questions in the validator's normal result.
            var unanswered = trial.questions.stream().map(Question::id)
                    .filter(id -> !trial.plan.answers.containsKey(id)).toList();
            changes.addAll(editor.apply(trial, settings, prior.pending()));
            if (unanswered.stream().anyMatch(trial.plan.answers::containsKey))
                throw new IllegalArgumentException("涉及待确认项，请在下方核对后点选。");
            for (String error : validator.check(trial, caps).errors())
                if (!prior.errors().contains(error)) throw new IllegalArgumentException(error);
        }
        if (!requirements.isEmpty()) changes.addAll(editor.apply(trial, requirements, prior.pending()));
        return List.copyOf(changes);
    }

    private Result decide(BuilderDraft d, List<Edit> edits, BuilderCapabilities.Available caps, Check check,
                          BuilderProgress step) {
        var change = d.pendingChange;
        if (edits.size() != 1 || edits.get(0).code() != null || change == null
                || !change.id().equals(edits.get(0).group()))
            throw new IllegalArgumentException("建议已变化，请刷新草稿后核对。");
        String decision = edits.get(0).value();
        if ("dismiss".equals(decision)) {
            d.pendingChange = null;
            return new Result("已放弃这次建议，草稿未变。", List.of());
        }
        if (!"accept".equals(decision) || !change.changes().equals(preview(d, change.edits(), caps)))
            throw new IllegalArgumentException("修改依据或配置已变化，请重新核对。");
        var result = apply(d, change.edits(), check, step);
        String text = d.plan.unmetAutomation().isEmpty() ? result.text() : "已记录修改。自动校验要求尚未满足，创建已暂停。";
        var choices = new LinkedHashMap<String,String>();
        if (!change.proposedChoices().isEmpty()) {
            for (var question : validator.check(d, caps).pending()) {
                String choice = change.proposedChoices().get(question.id());
                if (choice != null && question.choices().stream().anyMatch(c -> choice.equals(c.key())))
                    choices.put(question.id(), choice);
            }
            if (!choices.isEmpty()) text += "已标出仍待确认的建议选项，请核对后点选。";
        }
        return new Result(text, result.changes(), Map.copyOf(choices), Origin.LOCAL);
    }

    private Result apply(BuilderDraft d, List<Edit> edits, Check check, BuilderProgress step) {
        step.accept("核对修改范围");
        List<String> changes = editor.apply(d, edits, check.pending());
        if (changes.isEmpty()) return new Result("与当前草稿一致，未作修改。", changes);
        String notice = d.pendingChange != null && !d.pendingChange.edits().equals(edits) ? "旧的修改建议已失效。" : "";
        d.pendingChange = null;
        return new Result("已更新草稿，其余配置保持不变。" + notice, changes);
    }

    static String summary(BuilderDraft d, Check check) {
        StringBuilder answer = new StringBuilder(check.result()).append("。");
        if (!d.unsupported.isEmpty()) return answer.append(d.unsupported.get(0)).toString();
        if (d.plan.projects.isEmpty()) return answer.append("请检查是否上传了完整的竞赛规程，或在预览中补充竞赛项目。").toString();
        answer.append("已识别 ").append(d.plan.projects.size()).append(" 个项目，共 ").append(d.plan.count()).append(" 个级别或小项。");
        if (check.result().startsWith("可建，需补充基本信息")) {
            answer.append(String.join("", check.errors())).append("可在预览中编辑基本信息。");
            if (!check.pending().isEmpty()) answer.append("另有 ").append(check.pending().size()).append(" 条规则待确认。");
            return answer.toString();
        }
        if (check.ready()) answer.append("核对配置预览后即可提交审核。");
        else if (!check.errors().isEmpty()) {
            String main = check.errors().stream().filter(error -> !error.startsWith("请补充") && !error.startsWith("请补齐"))
                    .findFirst().orElse(check.errors().get(0));
            answer.append("请先处理配置中标出的 ").append(check.errors().size()).append(" 处问题。").append(main);
            check.pending().stream().filter(q -> q.id().startsWith("count:")).findFirst()
                    .ifPresent(q -> answer.append(q.title()));
        }
        else answer.append("请先确认下面 ").append(check.pending().size()).append(" 条规则。");
        return answer.toString();
    }
}
