package com.example.signupbackend.service;

import com.example.signupbackend.entity.MiniappAiChatRequest;

import java.util.regex.Pattern;

enum MiniappAiQuestionTopic {
    ACCOUNT("账号和单位", "登录|密码|验证码|注册|切换账号|创建单位"),
    REGULATION("赛事规程", "规程|简章|赛事规则|竞赛规则"),
    WINDOW("报名开放和截止", "报名时间|报名开始|开始报名时间|开放|截止|几号结束"),
    CONFLICT("草稿冲突", "冲突|加载最新|名单有更新|名单已有更新|多端"),
    SUBMISSION_RESULT("提交结果核对", "提交结果|提交没反应|提交超时|提交时断网|提交了吗|提交成功|报上"),
    WITHDRAWAL("撤回报名", "撤回|取消报名"),
    PARTICIPATION("确认参赛", "确认参赛|确认参加|取消参赛"),
    STATUS("审核和报名记录", "报名记录|报名状态|报名进度|审核|驳回|报名了吗"),
    AMENDMENT("修改报名和草稿", "修改|能改|草稿"),
    IMPORT("微信表格导入", "导入|表格|模板|excel"),
    TEAM_STAFF("随队人员", "随队|领队|教练|工作人员"),
    PROJECT("项目和资格", "项目|组别|级别|混双|团体|限报|资格"),
    ROSTER("运动员名册", "选运动员|运动员名册|添加运动员|名单为空|完善资料"),
    REVIEW("核对和提交步骤", "核对|校验|提交|去修改"),
    START("如何开始报名", "报名|参赛");

    private final String label;
    private final Pattern cues;

    MiniappAiQuestionTopic(String label, String cues) {
        this.label = label;
        this.cues = Pattern.compile(cues, Pattern.CASE_INSENSITIVE);
    }

    static String label(MiniappAiChatRequest request) {
        String question = request.getMessage();
        for (MiniappAiQuestionTopic topic : values()) {
            if (topic.cues.matcher(question).find()) return topic.label;
        }
        return switch (request.getScene()) {
            case "EVENT" -> "赛事详情其他问题";
            case "RECORD" -> "报名记录其他问题";
            case "EDITOR" -> editorLabel(request.getStep());
            default -> "其他问题";
        };
    }

    private static String editorLabel(Integer step) {
        if (step == null) return "报名表其他问题";
        return switch (step) {
            case 2 -> TEAM_STAFF.label;
            case 3 -> ROSTER.label;
            case 4 -> PROJECT.label;
            case 5 -> REVIEW.label;
            default -> "报名表其他问题";
        };
    }
}
