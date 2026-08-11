package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiAction;
import com.example.signupbackend.entity.AiKnowledge;
import com.example.signupbackend.mapper.AiKnowledgeMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class AiKnowledgeService {
    private static final Logger log = LoggerFactory.getLogger(AiKnowledgeService.class);
    private static final int MAX_KNOWLEDGE_CONTENT_LENGTH = 4000;
    private static final AtomicBoolean DATABASE_WARNING_LOGGED = new AtomicBoolean(false);

    private final AiKnowledgeMapper knowledgeMapper;
    private final ObjectMapper objectMapper;
    private final List<AiKnowledge> fallbackKnowledge;

    public AiKnowledgeService(AiKnowledgeMapper knowledgeMapper) {
        this.knowledgeMapper = knowledgeMapper;
        this.objectMapper = new ObjectMapper();
        this.fallbackKnowledge = buildFallbackKnowledge();
    }

    public List<KnowledgeMatch> findRelevant(String question, String role, int limit) {
        String normalizedQuestion = normalize(question);
        if (normalizedQuestion.isBlank()) {
            return List.of();
        }

        return loadEnabledKnowledge().stream()
                .filter(item -> isVisibleToRole(item, role))
                .map(item -> new KnowledgeMatch(item, score(item, normalizedQuestion)))
                .filter(match -> match.score() > 0)
                .sorted(Comparator.comparingInt(KnowledgeMatch::score).reversed()
                        .thenComparing(match -> match.knowledge().getId(), Comparator.nullsLast(Long::compareTo)))
                .limit(Math.max(1, Math.min(limit, 6)))
                .toList();
    }

    public List<AiKnowledge> findAllForAdmin() {
        try {
            return knowledgeMapper.findAll();
        } catch (DataAccessException exception) {
            throw new IllegalStateException("AI知识库数据表不可用，请检查数据库迁移状态", exception);
        }
    }

    public AiKnowledge create(AiKnowledge knowledge) {
        validateAndNormalize(knowledge);
        knowledge.setId(null);
        knowledge.setSourceKey("custom-" + UUID.randomUUID());
        knowledgeMapper.insert(knowledge);
        return knowledgeMapper.findById(knowledge.getId());
    }

    public AiKnowledge update(Long id, AiKnowledge knowledge) {
        AiKnowledge existing = knowledgeMapper.findById(id);
        if (existing == null) {
            throw new IllegalArgumentException("知识条目不存在");
        }
        validateAndNormalize(knowledge);
        knowledge.setId(id);
        knowledge.setSourceKey(existing.getSourceKey());
        knowledgeMapper.update(knowledge);
        return knowledgeMapper.findById(id);
    }

    public void delete(Long id) {
        if (knowledgeMapper.findById(id) == null) {
            throw new IllegalArgumentException("知识条目不存在");
        }
        knowledgeMapper.delete(id);
    }

    public AiAction toAction(AiKnowledge knowledge, Long eventId) {
        if (knowledge == null || isBlank(knowledge.getActionLabel()) || isBlank(knowledge.getActionRoute())) {
            return null;
        }
        String route = knowledge.getActionRoute();
        if (route.contains("{eventId}")) {
            if (eventId == null) {
                return null;
            }
            route = route.replace("{eventId}", String.valueOf(eventId));
        }

        Map<String, String> query = new LinkedHashMap<>();
        if (!isBlank(knowledge.getActionQueryJson())) {
            try {
                query.putAll(objectMapper.readValue(
                        knowledge.getActionQueryJson(),
                        new TypeReference<Map<String, String>>() { }
                ));
            } catch (Exception exception) {
                log.warn("Ignoring invalid AI knowledge action query for {}", knowledge.getSourceKey());
            }
        }
        return new AiAction(knowledge.getActionLabel(), route, query);
    }

    private List<AiKnowledge> loadEnabledKnowledge() {
        try {
            List<AiKnowledge> databaseKnowledge = knowledgeMapper.findEnabled();
            if (databaseKnowledge != null && !databaseKnowledge.isEmpty()) {
                return databaseKnowledge;
            }
        } catch (DataAccessException exception) {
            if (DATABASE_WARNING_LOGGED.compareAndSet(false, true)) {
                log.warn("AI knowledge tables are unavailable; using the built-in read-only knowledge set");
            }
        }
        return fallbackKnowledge;
    }

    private int score(AiKnowledge knowledge, String question) {
        int score = 0;
        String title = normalize(knowledge.getTitle());
        if (!title.isBlank() && (question.contains(title) || title.contains(question))) {
            score += 18;
        }
        for (String rawKeyword : nullToEmpty(knowledge.getKeywords()).split("[,，;；\\n]")) {
            String keyword = normalize(rawKeyword);
            if (keyword.isBlank()) {
                continue;
            }
            if (question.contains(keyword)) {
                score += Math.max(6, Math.min(14, keyword.length() * 2));
            }
        }
        return score;
    }

    private boolean isVisibleToRole(AiKnowledge knowledge, String role) {
        String roles = normalize(knowledge.getRoles());
        if (roles.isBlank() || roles.contains("all")) {
            return true;
        }
        return roles.contains(normalize(role));
    }

    private void validateAndNormalize(AiKnowledge knowledge) {
        if (knowledge == null) {
            throw new IllegalArgumentException("知识条目不能为空");
        }
        knowledge.setCategory(trimOrDefault(knowledge.getCategory(), "通用"));
        knowledge.setTitle(trimRequired(knowledge.getTitle(), "标题"));
        knowledge.setKeywords(trimRequired(knowledge.getKeywords(), "关键词"));
        knowledge.setContent(trimRequired(knowledge.getContent(), "回答内容"));
        if (knowledge.getContent().length() > MAX_KNOWLEDGE_CONTENT_LENGTH) {
            throw new IllegalArgumentException("回答内容不能超过4000个字符");
        }
        knowledge.setRoles(trimOrDefault(knowledge.getRoles(), "all"));
        knowledge.setActionLabel(trimToNull(knowledge.getActionLabel()));
        knowledge.setActionRoute(trimToNull(knowledge.getActionRoute()));
        knowledge.setActionQueryJson(trimToNull(knowledge.getActionQueryJson()));
        knowledge.setEnabled(knowledge.getEnabled() == null || knowledge.getEnabled());
        if (knowledge.getActionQueryJson() != null) {
            try {
                objectMapper.readValue(knowledge.getActionQueryJson(), new TypeReference<Map<String, String>>() { });
            } catch (Exception exception) {
                throw new IllegalArgumentException("跳转参数必须是字符串键值组成的JSON对象");
            }
        }
    }

    private String trimRequired(String value, String label) {
        String result = trimToNull(value);
        if (result == null) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        return result;
    }

    private String trimOrDefault(String value, String fallback) {
        String result = trimToNull(value);
        return result == null ? fallback : result;
    }

    private String trimToNull(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }

    private String normalize(String value) {
        return nullToEmpty(value)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", "")
                .replace("？", "")
                .replace("?", "");
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private List<AiKnowledge> buildFallbackKnowledge() {
        List<AiKnowledge> items = new ArrayList<>();
        items.add(fallback("athlete-manage", "人员管理", "在哪里添加运动员",
                "添加运动员,运动员管理,录入运动员,新增运动员,哪里加运动员",
                "请使用单位管理员账号进入“我的单位”，选择“运动员管理”，点击“添加运动员”。人数较多时，也可以下载模板后批量导入。",
                "user", "前往运动员管理", "/unit-detail", "{\"tab\":\"athlete\"}"));
        items.add(fallback("signup-process", "报名流程", "如何参加赛事报名",
                "怎么报名,如何报名,参加比赛,赛事报名,点击报名,报名流程",
                "报名流程是：绑定或创建单位 → 单位审核通过 → 添加运动员 → 在赛事详情确认参加 → 报名开放后点击报名 → 选择人员和项目 → 提交审核。",
                "user", "查看赛事", "/", null));
        items.add(fallback("signup-unavailable", "报名流程", "为什么不能报名",
                "不能报名,无法报名,看不到报名按钮,报名按钮,不能点击,暂不可报名",
                "常见原因包括：账号不是单位管理员、尚未绑定单位、单位仍在审核、赛事未审核通过、报名未开始或已截止、尚未确认参加赛事。提供当前赛事后，助手会结合真实状态判断。",
                "user", null, null, null));
        items.add(fallback("signup-edit", "报名流程", "报名后能否修改",
                "修改报名,报名填错,报名后修改,重新编辑,提交后能改,能不能修改,还能修改,能否修改,能修改吗",
                "草稿、待审核、被驳回、已撤回和审核通过的报名都可以进入修改；已通过报名重新提交后会回到待审核状态。是否还能提交以赛事报名时间为准。",
                "user", "查看报名信息", "/unit-detail", "{\"tab\":\"signup\"}"));
        items.add(fallback("signup-status", "报名流程", "在哪里查看报名审核状态",
                "审核状态,报名状态,审核到哪,查看审核,是否通过,驳回原因",
                "进入“我的单位”并选择“报名信息”，可以查看草稿、待审核、已通过、已驳回或已撤回等状态。被驳回后可修改并重新提交。",
                "user", "查看报名状态", "/unit-detail", "{\"tab\":\"signup\"}"));
        items.add(fallback("unit-bind", "单位账号", "如何创建或绑定单位",
                "绑定单位,创建单位,申请单位,没有单位,单位审核,加入单位",
                "报名方账号需要先创建单位或申请加入已有单位。创建/加入申请审核通过后，单位管理员才能维护运动员并报名。",
                "user", "查看个人资料", "/profile", null));
        items.add(fallback("athlete-import", "人员管理", "如何批量导入运动员",
                "批量导入,导入运动员,运动员模板,excel导入,上传运动员",
                "进入“我的单位”→“运动员管理”，下载批量导入模板，按模板填写后上传。请不要修改表头，并检查证件号码、性别和出生日期。",
                "user", "前往运动员管理", "/unit-detail", "{\"tab\":\"athlete\"}"));
        items.add(fallback("signup-draft", "报名流程", "如何保存和继续报名草稿",
                "报名草稿,暂存报名,继续报名,保存草稿,下次继续",
                "报名过程中可以暂存草稿。之后回到同一赛事详情页，点击“继续报名”即可恢复；正式提交后状态会变为待审核。",
                "user", "查看报名信息", "/unit-detail", "{\"tab\":\"signup\"}"));
        items.add(fallback("signup-withdraw", "报名流程", "如何撤回报名",
                "撤回报名,取消报名,报名撤回,重新提交",
                "进入“我的单位”→“报名信息”找到对应记录并点击“撤回”。撤回后信息会保留，可以修改后重新提交；已通过报名也可直接修改，重新提交后会回到待审核状态。",
                "user", "查看报名信息", "/unit-detail", "{\"tab\":\"signup\"}"));
        items.add(fallback("admin-audit", "后台管理", "在哪里审核报名",
                "审核报名,待审核报名,报名审核,批量审核",
                "系统管理员可在“报名审核”处理报名；赛事主办方可在主办方工作台的“报名审核”处理自己赛事的报名。",
                "admin,organizer", "前往报名审核", "/admin/signup-audit", null));
        return List.copyOf(items);
    }

    private AiKnowledge fallback(
            String sourceKey,
            String category,
            String title,
            String keywords,
            String content,
            String roles,
            String actionLabel,
            String actionRoute,
            String actionQueryJson
    ) {
        AiKnowledge item = new AiKnowledge();
        item.setSourceKey(sourceKey);
        item.setCategory(category);
        item.setTitle(title);
        item.setKeywords(keywords);
        item.setContent(content);
        item.setRoles(roles);
        item.setActionLabel(actionLabel);
        item.setActionRoute(actionRoute);
        item.setActionQueryJson(actionQueryJson);
        item.setEnabled(true);
        return item;
    }

    public record KnowledgeMatch(AiKnowledge knowledge, int score) {
    }
}
