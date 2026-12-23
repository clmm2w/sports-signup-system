package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.RegulationLines.Line;

import java.util.List;
import java.util.regex.*;

import static com.example.signupbackend.builder.TaekwondoProjects.*;

/** Keep admission constraints separate from things a referee or the organizer must check. */
final class TaekwondoRules {
    void collect(BuilderDraft d, List<Line> lines) {
        String text = String.join("", lines.stream().map(Line::value).toList());
        new RegistrationLimits(d, lines, text).collect();
        review(d, lines, text, "团体总分成绩只取一队|团体成绩只取一队", "团体计分", "团体总分只取一队成绩，请在编排计分时核对。");
        review(d, lines, text, "报名请扫二维码", "报名二维码", "规程中的二维码仅作文字提示，请核对原件中的报名入口。");
        if (Pattern.compile("报到日.{0,40}比赛日").matcher(text).find()) {
            citeFirst(d, lines, "报到日", "报到日");
            d.ask("arrival", "竞赛时间包含报到日，请核对草稿中的比赛开始日期是否需要调整。",
                    new Choice("reviewed", "已核对比赛日期"));
        }
        review(d, lines, text, "小学社团组", "小学社团组", "小学社团仅限学校，年龄与普通组重叠。请与主办方确定分开报名方案，在预览中移出另行安排的组别。");
        review(d, lines, text, "不得参加竞技比赛", "竞技资格", "请核验竞技运动员的注册及过往参赛资格。");
        review(d, lines, text, "每组每队限报2组", "组队限额", "每组每队限报两组，请按原文人工核对相应项目的队数。");
        review(d, lines, text, "竞技比赛第1、2、3、5名次", "竞技积分", "竞技按第 1、2、3、5 名计分，请核对并列名次的积分，未自动展开为前八名。");
        review(d, lines, text, "竞技比赛第1、2、3名次", "竞技积分", "竞技仅列前三名积分，请核对并列名次和其他名次的计分方式。");
        review(d, lines, text, "体重相加|体重总和|总重", "团体总重", "团体竞技按人数和性别组队，各组总重上限由称重人员核验。");
        if (d.plan.projects.stream().anyMatch(p -> p.code == TEAM))
            review(d, lines, text, "(?:超重|超出体重).{0,40}?(?:减员|减少[一二两\\d]+名)", "超重减员",
                    "团体报名仍按规定人数组队。请向主办方核实超重后取消资格或减员参赛的现场处理方式。");
        Matcher tolerance = Pattern.compile("(?:体重上浮|称重允许上浮|体重幅度不得超过)(\\d+(?:\\.\\d+)?)kg").matcher(text);
        String weigh = tolerance.find() ? "现场核对体重浮动 " + tolerance.group(1) + " kg 及最轻、最重级别的边界。"
                : "现场称重并核对级别、体重浮动和最轻最重级别的边界。";
        if (d.plan.projects.stream().anyMatch(p -> p.code == FIGHT))
            review(d, lines, text, "称重", "称重", weigh);
        else if (d.plan.projects.stream().noneMatch(p -> p.code == TEAM) || !text.contains("总重") && !text.contains("体重总和"))
            review(d, lines, text, "称重", "称重", "请按规程现场称重并核验相应级别。");
        review(d, lines, text, "总重[^。]{0,20}取消[^。]{0,8}资格[^。]{0,10}不得临时替换", "团体超重处理",
                "按规程核验团体总重。超限取消该组资格，不得临时替换队员。");
        review(d, lines, text, "列明出场顺序|提交出场单", "出场顺序", "请向领队收取出场顺序，检录时核对名单和替补规定。");
        review(d, lines, text, "音乐文件|音乐由领队自备", "比赛音乐", "请各队按规程准备音乐文件，报到时核对。");
        review(d, lines, text, "分馆统一纳入总馆|分馆并入总馆", "分馆归属", "请核对分馆已归入总馆。系统按报名单位统计，不能自动合并不同单位的名额。");
        review(d, lines, text, "同分时比较第一名数量", "同分排名", "团体积分相同时，按规程另行比较第一名数量。");
        citeFirst(d, lines, "称重标准", "上浮|体重幅度");
        Matcher staff = Pattern.compile("领队\\d+人(?:、|,)?(?:教练员?\\d+人)?(?:、|,)?(?:队医\\d+人)?").matcher(text);
        if (staff.find()) review(d, lines, text, "领队\\d+人", "工作人员", "每队" + staff.group() + "，由主办方核对人数。");
        review(d, lines, text, "体检|健康证明|责任书", "报到材料", "按原文核验报到材料和参赛证件。");
        review(d, lines, text, "邮箱|盖章", "报名材料", "按原文核对纸质材料、盖章或邮件提交要求。");
        review(d, lines, text, "服务费|保证金|参赛费|报名费", "缴费", "报名系统不代收费用，服务费、保险及其他费用由主办方核对。");
        citeFirst(d, lines, "保险", "保险(?:标准|费).*元");
        citeFirst(d, lines, "保证金", "保证金.*元");
        review(d, lines, text, "只有1人时|(?:不足|少于)\\d+(?:人|队).{0,20}取消", "并级", "报名结束后按各级别实报人数核对取消、合并或升级安排。");
        review(d, lines, text, "法人资格|在校在籍|学籍(?:表|证明|所在学校)|在本校就读", "资格审核", "核验参赛单位资质和学籍等参赛资格。");
        review(d, lines, text, "团体总分以个人竞技", "总分合并", "可保存各项前八名积分，编排时另核竞技总分合并和代表队分别排名。");

        if (text.contains("各报1项")) citeFirst(d, lines, "兼报", "各报1项");
        Matcher forms = Pattern.compile("初级(太极.章)[,、]中级(太极.章)[,、]高级(太极.章)").matcher(text);
        if (forms.find()) {
            d.suggestions.add("个人品势按初、中、高级报名，指定品势依次为" + forms.group(1) + "、" + forms.group(2) + "、" + forms.group(3) + "。");
            citeFirst(d, lines, "指定品势", "初级太极");
        }
        boolean offered = false;
        for (int code : List.of(TEAM_FORM, PAIR)) {
            if (d.plan.projects.stream().noneMatch(p -> p.code == code)) continue;
            String label = code == PAIR ? "混双品势" : "团体品势";
            String memberLimit = "每名运动员限报一套" + label;
            if (text.contains(memberLimit)) {
                citeFirst(d, lines, label + "个人限项", memberLimit);
                d.ask("member:" + code, label + "每名运动员限报一套。更换搭档或队友后，是否仍按运动员限制重复报名？",
                        new Choice("athlete", "按运动员限报"), new Choice("roster", "只限制相同组合"));
            }
            String pattern = "允许低龄成员跨组别参加高年龄组" + label
                    + "比赛.{0,12}(?:至少须一人|另一成员必须)符合年龄要求";
            if (!Pattern.compile(pattern).matcher(text).find()) continue;
            offered = true;
            citeFirst(d, lines, label + "越组", pattern);
            d.ask("younger:" + code, label + "是否按规程允许低龄上调？至少一人须符合本组年龄，超龄不能下调。",
                    new Choice("anchor", "按规程允许低龄上调"), new Choice("strict", "改为全员符合年龄"));
        }
        if (offered) d.manual.add("低龄越组的报名备注仍需主办方核对。");
        else if (text.contains("低龄") || text.contains("跨年龄")) {
            d.manual.add("发现跨年龄条款，草稿采用严格出生日期，请核实是否需要另外配置越组。");
        }
    }

    private void review(BuilderDraft d, List<Line> lines, String text, String pattern, String label, String note) {
        Matcher match = Pattern.compile(pattern).matcher(text);
        if (match.find()) {
            d.manual.add(note);
            RegulationLines.cite(d, lines, match, label);
        }
    }

    private void citeFirst(BuilderDraft d, List<Line> lines, String label, String regex) {
        Pattern pattern = Pattern.compile(regex);
        lines.stream().filter(l -> pattern.matcher(l.value()).find()).findFirst().ifPresent(l -> l.cite(d, label));
    }
}
