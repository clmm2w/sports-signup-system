package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.DraftStore.Draft;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventRegulationDocumentService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.KimiAiClient;
import java.util.concurrent.CancellationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
class EventBuilderService implements BuilderWorkflow {
    private static final String OFFLINE_NOTICE =
            "未启用 Kimi。仅按文档格式预填，名额、分队、兼项、越组、积分和特殊条款需按原文手动配置。";
    private final DraftStore drafts;
    private final EventRegulationDocumentService documents;
    private final TaekwondoReader parser;
    private final BuilderCapabilities capabilities;
    private final PlanValidator validator;
    private final BuilderConversation conversation;
    private final BuilderModel model;
    private final EventPlanWriter writer;

    record Upload(String name, byte[] contents, List<Block> blocks) {}

    Upload upload(MultipartFile file, BuilderProgress step) {
        String name = Objects.toString(file.getOriginalFilename(), "").replaceFirst("^.*[/\\\\]", "").strip();
        if (!name.matches("(?i)[^\\p{Cc}]{1,245}\\.(docx?|pdf)") || file.isEmpty() || file.getSize() > 12 * 1024 * 1024)
            throw new IllegalArgumentException("请选择不超过 12 MB 的 PDF、DOC 或 DOCX 文件");
        if (name.contains("秩序册") && !name.contains("规程"))
            throw new IllegalArgumentException("文件名显示为秩序册，请上传竞赛规程正文，避免上传运动员名单。");
        byte[] contents;
        try { contents = file.getBytes(); }
        catch (IOException error) { throw new IllegalArgumentException("文件读取失败，请重新上传"); }
        step.accept("正在读取 " + name);
        var blocks = documents.extractDraft(name, contents);
        step.accept("已提取 " + blocks.size() + (name.toLowerCase(Locale.ROOT).endsWith(".pdf") ? " 页正文" : " 段正文及表格内容"));
        return new Upload(name, contents, blocks);
    }

    public View analyze(long owner, MultipartFile file, String message, BuilderProgress progress) {
        String prompt = prompt(message);
        var steps = new ArrayList<String>();
        var step = progress.andThen(steps::add);
        var upload = upload(file, step);
        var blocks = upload.blocks();
        var caps = capabilities.current();
        var d = propose(owner, blocks, LocalDate.now(ZoneId.of("Asia/Shanghai")), caps, step);
        step.accept("正在对照项目库核对年龄、性别和报名限制");
        List<String> changes = List.of();
        Map<String,String> proposedChoices = Map.of();
        String extra = "";
        Origin origin = d.incomplete != null ? Origin.UNAVAILABLE : model.available() ? Origin.KIMI : Origin.LOCAL;
        if (!prompt.isBlank() && d.incomplete == null) {
            var result = conversation.respond(owner, d, new Request(1, prompt, List.of(), false), caps, step);
            changes = result.changes();
            origin = result.origin();
            proposedChoices = result.proposedChoices();
            if (!result.text().startsWith(BuilderConversation.summary(d, validator.check(d,caps)))) extra = "\n" + result.text();
        }
        Check check = validator.check(d, caps);
        if (d.incomplete == null) step.accept("已核对 " + d.plan.projects.size() + " 个项目、" + d.plan.count() + " 个级别与小项");
        d.history.add(new Turn(prompt.isBlank() ? "这场比赛能建吗？请帮我核对规程。" : prompt,
                BuilderConversation.summary(d, check) + extra, changes, steps, proposedChoices,origin));
        return view(drafts.insert(owner, upload.name(), upload.contents(), d), check, caps);
    }

    BuilderDraft propose(long owner, List<Block> blocks, LocalDate today,
                         BuilderCapabilities.Available caps, BuilderProgress step) {
        if (!model.available()) {
            if (model.enabled()) {
                var empty = unread(blocks,"Kimi 配置缺失，请联系管理员恢复服务后重新核对规程。");
                step.accept(empty.incomplete);
                return empty;
            }
            // Compatibility mode only. A failed Kimi request must never invoke this parser.
            var local = parser.parse(blocks, today);
            local.analysisMode = "本地预填 · 报名规则需手动配置";
            local.manual.add(0, OFFLINE_NOTICE);
            local.ask("offlineRules", OFFLINE_NOTICE, new Choice("manual", "已逐项手动配置，剩余事项由主办方核验"),
                    new Choice("required", "需要 Kimi 完整分析，暂停创建"));
            step.accept(OFFLINE_NOTICE);
            return local;
        }
        step.accept("Kimi 正在根据规程生成赛事、项目和各组级别");
        var source = model.document(blocks);
        BuilderModel.Generation generation;
        BuilderDraft draft;
        try {
            generation = model.generate(owner, source, caps, step);
            draft = new ProposalCompiler(generation.evidence(), caps).projects(generation.proposal(), blocks, today);
        } catch (RuntimeException failure) {
            String reason = generationFailure(failure);
            step.accept(reason + "，已保留原件，暂停生成草稿");
            var fallback = unread(blocks,reason + "。" + source.gap() + "请重新核对或上传规程，完成前不能提交。");
            fallback.coverage = source.coverage();
            return fallback;
        }
        draft.coverage = source.coverage();
        if (!draft.unsupported.isEmpty() || draft.plan.projects.isEmpty()) return draft;
        step.accept("Kimi 正在核对原文并生成报名限制、计分和现场事项");
        try {
            var conditions = model.conditions(owner, generation, step);
            new ProposalRules(draft, new RegulationEvidence(generation.evidence())).apply(conditions,generation.proposal());
        } catch (RuntimeException failure) {
            String reason = generationFailure(failure);
            // Never keep a half-applied set of admission rules.
            draft = new ProposalCompiler(generation.evidence(), caps).projects(generation.proposal(), blocks, today);
            draft.analysisMode = "Kimi 已生成项目 · 报名规则未完成";
            draft.suggestions.add(0, reason + "。已保留项目表，未自动配置报名限制和积分。");
            draft.incomplete = source.gap() + "请重新核对或上传规程，完成前不能提交。";
            step.accept(reason + "，已保留项目表");
        }
        draft.coverage = source.coverage();
        for (int i = 0; i < source.conflicts().size(); i++) {
            String conflict = source.conflicts().get(i);
            draft.manual.add(conflict);
            draft.ask("section:" + i, conflict,
                    new Choice("manual", "按当前预览创建，差异由主办方处理"),
                    new Choice("required", "必须由系统完整执行，暂停创建"));
        }
        return draft;
    }

    private BuilderDraft unread(List<Block> blocks, String reason) {
        var draft = new BuilderDraft();
        draft.passages = blocks;
        draft.incomplete = reason;
        draft.awaitingFirstReading = true;
        draft.analysisMode = "Kimi 生成未完成";
        return draft;
    }

    private String generationFailure(RuntimeException failure) {
        if (failure instanceof CancellationException || Thread.currentThread().isInterrupted())
            throw new CancellationException();
        if (failure instanceof KimiAiClient.AiProviderException provider)
            return BuilderModel.providerFailure(provider);
        return "模型配置未通过校验";
    }

    public View turn(long owner, String id, Request r, BuilderProgress progress) {
        var draft = drafts.get(owner, id, false);
        draft.requireEditable(r.revision());
        var d = draft.state();
        String message = prompt(r.message());
        var steps = new ArrayList<String>();
        var step = progress.andThen(steps::add);
        var caps = capabilities.current();
        var answer = conversation.respond(owner, d, r, caps, step);
        return saveTurn(owner, draft, message, steps, step, caps, answer);
    }

    View saveTurn(long owner, Draft draft, String message, List<String> steps, BuilderProgress step,
                  BuilderCapabilities.Available caps, BuilderConversation.Result answer) {
        var d = draft.state();
        Check check = validator.check(d, caps);
        step.accept("已重新检查草稿和报名规则");
        if (d.history.size() >= 80) d.history.remove(1);
        d.history.add(new Turn(message.isBlank() ? "更新赛事配置" : message, answer.text(), answer.changes(),
                steps, answer.proposedChoices(), answer.origin(), answer.grounded()));
        return view(drafts.save(owner, draft), check, caps);
    }

    public View recheck(long owner, String id, int revision, BuilderProgress progress) {
        var saved = drafts.get(owner, id, false);
        saved.requireEditable(revision);
        var current = saved.state();
        if (!model.available()) throw new IllegalArgumentException("当前未开启 Kimi 复核，已保留草稿。");
        if (current.passages.isEmpty()) throw new IllegalArgumentException("此草稿缺少规程正文，请重新上传原件。");
        var steps = new ArrayList<String>();
        var step = progress.andThen(steps::add);
        var caps = capabilities.current();
        // Compare with an independent reading, never send the existing draft to prime the new interpretation.
        var fresh = propose(owner,current.passages,LocalDate.now(ZoneId.of("Asia/Shanghai")),caps,step);
        return compare(owner, saved, fresh, steps, step, caps);
    }

    View compare(long owner, Draft saved, BuilderDraft fresh, List<String> steps, BuilderProgress step,
                 BuilderCapabilities.Available caps) {
        var current = saved.state();
        int revision = saved.revision();
        if (fresh.incomplete != null || !fresh.unsupported.isEmpty() || fresh.plan.projects.isEmpty()
                || fresh.questions.stream().anyMatch(q -> q.id().equals("generationFallback") || q.id().equals("ruleFallback")))
            throw new IllegalArgumentException("Kimi 未能完整复核规程，已保留原草稿。请稍后再试。");
        if (current.awaitingFirstReading && current.undo.isEmpty() && current.pendingChange == null) {
            fresh.fileDigest = current.fileDigest;
            fresh.fileSize = current.fileSize;
            fresh.history = current.history;
            if (fresh.history.size() >= 80) fresh.history.remove(1);
            fresh.history.add(new Turn("重新核对原规程","已根据原件生成首份草稿，请核对预览和待办。",
                    List.of(),steps,Map.of(),Origin.RECHECK));
            var first = new DraftStore.Draft(saved.id(),saved.revision(),saved.fileName(),saved.eventId(),fresh);
            return view(drafts.save(owner,first),validator.check(fresh,caps),caps);
        }
        int count = new ProposalComparison(current,fresh,revision).collect();
        current.awaitingFirstReading = false;
        current.pendingChange = null;
        current.questions.removeIf(q -> q.id().equals("generationFallback") || q.id().equals("ruleFallback"));
        current.questions.removeIf(q -> q.id().equals("offlineRules"));
        current.manual.remove(OFFLINE_NOTICE);
        current.plan.answers.remove("offlineRules");
        current.incomplete = null;
        current.coverage = fresh.coverage;
        current.unsupported.clear();
        current.analysisMode = fresh.analysisMode.startsWith("V2") ? "V2 · Kimi 已重新核对" : "Kimi 已重新核对";
        var check = validator.check(current,caps);
        step.accept("已对照原草稿核实项目和报名规则");
        String answer = count == 0 ? "本次复核没有发现可直接比较的配置差异。请检查下方待办和人工事项。"
                : "复核发现 " + count + " 处差异。当前设置均已保留，请对照原文逐项选择。";
        if (current.history.size() >= 80) current.history.remove(1);
        current.history.add(new Turn("重新核对原规程",answer,List.of(),steps,Map.of(),Origin.RECHECK));
        return view(drafts.save(owner,saved), check, caps);
    }

    View load(long owner, String id) {
        var draft = drafts.get(owner, id, false);
        var caps = capabilities.current();
        return view(draft, validator.check(draft.state(), caps), caps);
    }

    View commit(User user, String id, EventPlanWriter.Confirmation confirmation, BuilderProgress progress) {
        var saved = writer.commit(user, id, confirmation, progress);
        var caps = capabilities.current();
        return view(saved, validator.check(saved.state(), caps), caps);
    }

    static String prompt(String input) {
        String message = Objects.toString(input, "").strip();
        if (message.length() > 2000) throw new IllegalArgumentException("请将每条消息控制在 2000 字内");
        return message;
    }

    static View view(Draft draft, Check check, BuilderCapabilities.Available caps) {
        var d = draft.state();
        return new View(draft.id(), draft.revision(), draft.fileName(), draft.eventId(), d.plan,
                d.sources, d.reviewItems(), d.suggestions, d.activeQuestions(), d.history, !d.undo.isEmpty(), check,
                d.analysisMode, d.coverage, d.incomplete, d.pendingChange, caps.options());
    }
}
