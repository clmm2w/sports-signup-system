package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Check;
import com.example.signupbackend.builder.BuilderDraft.Source;
import java.util.List;

/** Without Kimi, show only application state and verbatim evidence. Only explicit UI actions may edit. */
final class OfflineBuilderConversation {
    private OfflineBuilderConversation() {}

    static String answer(BuilderDraft draft, Check check, List<Source> excerpts) {
        var result = new StringBuilder("Kimi 未启用，草稿未变。请在预览中编辑、点选规则或撤销修改。")
                .append("\n").append(BuilderConversation.summary(draft, check));
        if (!excerpts.isEmpty()) {
            result.append("\n以下是本地匹配的原文摘录，请结合上下文核对。");
            for (var source : excerpts) result.append("\n").append(source.location()).append("  ").append(source.quote());
        }
        return result.toString();
    }
}
