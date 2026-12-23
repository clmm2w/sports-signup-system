package com.example.signupbackend.service;

import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.regex.Pattern;

@Service
public class AiSensitiveDataService {
    private static final Pattern API_KEY = Pattern.compile("(?i)\\bsk-[a-z0-9_-]{12,}\\b");
    private static final Pattern CHINESE_ID_CARD = Pattern.compile("(?<!\\d)\\d{17}[\\dXx](?!\\d)");
    private static final Pattern MOBILE_PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)\\b[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}\\b"
    );
    private static final Pattern PASSWORD = Pattern.compile(
            "(?i)(密码|password|passwd|pwd)(\\s*[:：=]\\s*)([^\\s,，;；]{4,})"
    );
    private static final Pattern MINIAPP_PERSONAL_FIELD = Pattern.compile(
            "(?i)(姓名|学号|证件号码|证件号|短信验证码|验证码|密码|password|口令|令牌|token)"
                    + "(\\s*[:：=]\\s*)([^\\s,，;；。!?！？]+)"
    );
    private static final Pattern MINIAPP_PERSONAL_NUMBER = Pattern.compile(
            "(学号|证件号码|证件号|验证码)\\s*(?:是|为)\\s*[a-zA-Z0-9_-]*\\d[a-zA-Z0-9_-]*"
    );
    private static final Pattern BEARER = Pattern.compile("(?i)\\bBearer\\s+[a-z0-9._+/-]+={0,2}");
    private static final Pattern MINIAPP_ROUTING_PRIVATE = Pattern.compile(
            "(?i)\\[.{0,8}已隐藏]|身份证|证件|身份证明|姓名|我叫|我的名字|学号|验证码|口令|密码|令牌|手机号|电话号|账号|出生|生日"
                    + "|本单位|本校|本队|我单位|我们(?:的)?(?:单位|学校|队)|本人|报名记录|报名名单|参赛名单|报名状态|报名进度|审核|驳回|退回"
                    + "|(?:选手|运动员|学生|队员).{0,8}(?:叫|报了|报上)|(?:\\d[ -]?){10,}");

    public RedactionResult redact(String input) {
        String value = input == null ? "" : input;
        String redacted = API_KEY.matcher(value).replaceAll("[API密钥已隐藏]");
        redacted = CHINESE_ID_CARD.matcher(redacted).replaceAll("[证件号码已隐藏]");
        redacted = MOBILE_PHONE.matcher(redacted).replaceAll("[手机号已隐藏]");
        redacted = EMAIL.matcher(redacted).replaceAll("[邮箱已隐藏]");
        redacted = PASSWORD.matcher(redacted).replaceAll("$1$2[密码已隐藏]");
        return new RedactionResult(redacted, !redacted.equals(value));
    }

    public String redactMiniapp(String input) {
        String redacted = redact(input).text();
        redacted = MINIAPP_PERSONAL_FIELD.matcher(redacted).replaceAll("$1$2[敏感信息已隐藏]");
        redacted = MINIAPP_PERSONAL_NUMBER.matcher(redacted).replaceAll("$1[敏感信息已隐藏]");
        return BEARER.matcher(redacted).replaceAll("[令牌已隐藏]");
    }

    boolean permitsMiniappModelRouting(String original, String redacted) {
        if (!original.equals(redacted)) return false;
        String normalized = Normalizer.normalize(original, Normalizer.Form.NFKC);
        if (!normalized.equals(redactMiniapp(normalized)) || MINIAPP_ROUTING_PRIVATE.matcher(normalized).find()) return false;
        return !MiniappAiPublicEventService.classifyAll(normalized).contains(MiniappAiPublicEventService.Query.RESULTS)
                || MiniappAiTrackResultQuery.parse(normalized).person().isBlank();
    }

    public record RedactionResult(String text, boolean changed) {
    }
}
