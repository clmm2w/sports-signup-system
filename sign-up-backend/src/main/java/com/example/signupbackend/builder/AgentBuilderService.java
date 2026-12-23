package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.service.KimiAiClient.AiProviderException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

import static com.example.signupbackend.builder.EventBuilderService.*;

@Service
@RequiredArgsConstructor
class AgentBuilderService implements BuilderWorkflow {
    private final BuilderAgent agent;
    private final EventBuilderService shared;
    private final DraftStore drafts;
    private final PlanValidator validator;
    private final BuilderCapabilities capabilities;

    boolean available() { return agent.available(); }

    public View analyze(long owner, MultipartFile file, String message, BuilderProgress progress) {
        if (!available()) throw new IllegalArgumentException("Kimi 尚未配置，未发送文件。");
        String request = prompt(message);
        if (request.isBlank()) request = "这场比赛能建吗？请按规程拟好方案并说明需要我决定的事。";
        var steps = new ArrayList<String>();
        var step = progress.andThen(steps::add);
        var upload = shared.upload(file, step);
        var caps = capabilities.current();
        BuilderDraft state;
        String answer;
        try {
            var result = agent.run(owner, upload.blocks(), null, request, false, caps, step);
            state = result.state();
            answer = result.reply();
        } catch (AiProviderException | IllegalArgumentException failure) {
            state = new BuilderDraft();
            state.passages = upload.blocks();
            state.awaitingFirstReading = true;
            state.analysisMode = "V2 · 未完成";
            state.incomplete = reason(failure) + " 已保留原件，请重新核对或上传完整规程。";
            answer = state.incomplete;
        }
        var check = validator.check(state, caps);
        step.accept(check.result());
        String status = check.result() + "。";
        if (!check.errors().isEmpty() && state.incomplete == null) status += check.errors().get(0);
        state.history.add(new Turn(request, status + "\n" + answer, List.of(), steps, Map.of(),
                state.incomplete == null ? Origin.KIMI : Origin.UNAVAILABLE));
        return view(drafts.insert(owner, upload.name(), upload.contents(), state, 2), check, caps);
    }

    public View turn(long owner, String id, Request request, BuilderProgress progress) {
        if (request.undo() || request.edits() != null && !request.edits().isEmpty())
            return shared.turn(owner, id, request, progress);
        var saved = drafts.get(owner, id, false);
        saved.requireEditable(request.revision());
        if (saved.state().incomplete != null) throw new IllegalArgumentException("请先重新核对原件。");
        String message = prompt(request.message());
        if (message.isBlank()) throw new IllegalArgumentException("请输入问题或修改要求");
        var steps = new ArrayList<String>();
        var step = progress.andThen(steps::add);
        var caps = capabilities.current();
        try {
            var result = agent.run(owner, saved.state().passages, saved.state(), message, request.readOnly(), caps, step);
            var draft = new DraftStore.Draft(id, saved.revision(), saved.fileName(), null, result.state());
            var answer = new BuilderConversation.Result(result.reply(), List.of(), Map.of(), Origin.KIMI);
            return shared.saveTurn(owner, draft, message, steps, step, caps, answer);
        } catch (AiProviderException failure) {
            throw new IllegalArgumentException(reason(failure) + "，原草稿未变。");
        }
    }

    public View recheck(long owner, String id, int revision, BuilderProgress progress) {
        var saved = drafts.get(owner, id, false);
        saved.requireEditable(revision);
        var steps = new ArrayList<String>();
        var step = progress.andThen(steps::add);
        var caps = capabilities.current();
        try {
            var fresh = agent.run(owner, saved.state().passages, null, "请独立重读原文，按规程给出完整方案。", true, caps, step);
            return shared.compare(owner, saved, fresh.state(), steps, step, caps);
        } catch (AiProviderException failure) {
            throw new IllegalArgumentException(reason(failure) + "，原草稿未变。");
        }
    }

    private String reason(RuntimeException failure) {
        return failure instanceof AiProviderException provider ? BuilderModel.providerFailure(provider) : failure.getMessage();
    }
}
