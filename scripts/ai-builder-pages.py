"""Create only the reviewed synthetic three-page fixture. Requires reportlab 4.5.1."""
from hashlib import sha256
from pathlib import Path

from reportlab.lib.colors import HexColor
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.cidfonts import UnicodeCIDFont
from reportlab.pdfgen.canvas import Canvas

out = Path(__file__).resolve().parents[1] / "output/pdf/ai-builder-pages.pdf"
out.parent.mkdir(parents=True, exist_ok=True)
pdfmetrics.registerFont(UnicodeCIDFont("STSong-Light"))
pdf = Canvas(str(out), pagesize=(650, 410), invariant=1, pageCompression=1)
pdf.setTitle("2027年霁峰跆拳道分级邀请赛竞赛规程")
pdf.setAuthor("测试用虚构赛事")
ink, blue, gray = "#182f3b", "#075866", "#5c727e"


def line(text, y, x=40, size=13, color=ink):
    pdf.setFillColor(HexColor(color))
    pdf.setFont("STSong-Light", size)
    pdf.drawString(x, y, text)


def page(n):
    pdf.setStrokeColor(HexColor("#b6cdcd"))
    pdf.line(40, 362, 610, 362)
    line("霁峰市跆拳道运动协会", 375, size=11, color=blue)
    line("模拟材料", 375, x=566, size=11, color=gray)
    pdf.line(40, 43, 610, 43)
    line("仅供测试", 21, size=10, color=gray)
    line(f"第 {n} 页", 21, x=576, size=10, color=gray)


def row(y, values, header=False):
    pdf.setFillColor(HexColor(blue if header else "#eef6f6"))
    pdf.rect(40, y-10, 570, 34, stroke=0, fill=1)
    for x, value in zip((49, 112, 342, 479), values):
        line(value, y, x=x, size=12, color="#ffffff" if header else ink)


page(1)
line("2027年霁峰跆拳道分级邀请赛竞赛规程", 314, size=23, color=blue)
line("主办单位为霁峰市跆拳道运动协会。比赛在岚溪体育馆举行。", 274)
line("比赛期间为2027年7月24日至25日。", 246)
line("2027年6月8日开始接受报名，2027年7月2日17时30分截止。", 218)
line("一、个人竞技分组", 173, size=16, color=blue)
line("本次只设个人竞技，按实际出生日期分组，首尾两天均包含在内。", 143)
row(102, ["组别", "出生日期", "男子级别", "女子级别"], True)
row(66, ["松组", "2011年1月1日至2012年12月31日", "42kg、48kg、48kg+", "38kg、44kg、44kg+"])
pdf.showPage()

page(2)
line("个人竞技分组（续表）", 315, size=18, color=blue)
row(268, ["竹组", "2013年1月1日至2014年12月31日", "36kg、40kg、40kg+", "33kg、37kg、37kg+"])
row(231, ["梅组", "2015年1月1日至2016年12月31日", "28kg、32kg、32kg+", "26kg、30kg、30kg+"])
line("二、报名办法", 176, size=16, color=blue)
line("每人只选一个级别参赛。各单位在每个年龄组的每个性别、每个体重级别最多报两人。", 143)
line("赛前由裁判现场复核体重，参赛者须携带有效证件原件。", 114)
line("报名总人数按附件执行。", 85)
pdf.showPage()

page(3)
line("附件　代表单位报名补充规定", 309, size=21, color=blue)
line("各年龄组名单合并后，每家参赛单位在本次比赛中最多可选送四名运动员。", 250)
line("男女合并计数。每个级别原定的限额同时有效。", 219)
line("每单位可另派一名领队，报到时现场核验。", 188)
line("霁峰市跆拳道运动协会", 98, x=478, size=13, color=blue)
pdf.showPage()
pdf.save()
print(sha256(out.read_bytes()).hexdigest(), out)
