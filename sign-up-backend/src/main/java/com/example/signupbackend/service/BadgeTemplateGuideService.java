package com.example.signupbackend.service;

import com.example.signupbackend.utils.BadgeLayoutSpec;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class BadgeTemplateGuideService {
    private static final String FONT_RESOURCE = "/fonts/NotoSansSC-Regular.otf";
    private volatile byte[] cachedKit;
    private volatile Font awtFont;

    public byte[] createKit() {
        byte[] cached = cachedKit;
        if (cached != null) {
            return cached.clone();
        }
        synchronized (this) {
            if (cachedKit == null) {
                cachedKit = buildKit();
            }
            return cachedKit.clone();
        }
    }

    private byte[] buildKit() {
        try {
            Map<String, byte[]> overlays = new LinkedHashMap<>();
            Map<String, byte[]> examples = new LinkedHashMap<>();
            for (String role : BadgeLayoutSpec.ROLE_ORDER) {
                overlays.put(role, renderOverlay(role));
                examples.put(role, renderExample(role));
            }
            byte[] pdf = renderPdf(overlays);

            ByteArrayOutputStream output = new ByteArrayOutputStream(4 * 1024 * 1024);
            try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                zip.setLevel(Deflater.BEST_COMPRESSION);
                writeEntry(zip, "名牌模板设计指引.pdf", pdf);
                for (String role : BadgeLayoutSpec.ROLE_ORDER) {
                    String roleLabel = BadgeLayoutSpec.roleLabel(role);
                    writeEntry(zip, "定位叠层/" + roleLabel + "定位叠层.png", overlays.get(role));
                    writeEntry(zip, "效果示例/" + roleLabel + "效果示例.png", examples.get(role));
                }
            }
            return output.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("生成名牌设计指引失败：" + e.getMessage(), e);
        }
    }

    private byte[] renderOverlay(String role) throws Exception {
        BufferedImage image = new BufferedImage(
                BadgeLayoutSpec.WIDTH,
                BadgeLayoutSpec.HEIGHT,
                BufferedImage.TYPE_INT_ARGB
        );
        Graphics2D g = image.createGraphics();
        try {
            configure(g);
            g.setStroke(new BasicStroke(4));
            g.setColor(new Color(34, 197, 94, 230));
            g.drawRect(
                    BadgeLayoutSpec.SAFE_MARGIN,
                    BadgeLayoutSpec.SAFE_MARGIN,
                    BadgeLayoutSpec.WIDTH - BadgeLayoutSpec.SAFE_MARGIN * 2,
                    BadgeLayoutSpec.HEIGHT - BadgeLayoutSpec.SAFE_MARGIN * 2
            );
            g.setFont(font(27, Font.BOLD));
            g.drawString("绿色线内为3mm印刷安全区", 54, 78);

            fillReserved(g,
                    BadgeLayoutSpec.INFO_X,
                    BadgeLayoutSpec.INFO_Y,
                    BadgeLayoutSpec.INFO_WIDTH,
                    BadgeLayoutSpec.INFO_HEIGHT,
                    "系统信息叠加区（背景需简洁，确保文字清晰）");
            fillReserved(g,
                    BadgeLayoutSpec.QR_PANEL_X,
                    BadgeLayoutSpec.QR_PANEL_Y,
                    BadgeLayoutSpec.QR_PANEL_SIZE,
                    BadgeLayoutSpec.QR_PANEL_SIZE,
                    "二维码");

            g.setColor(new Color(37, 99, 235, 220));
            g.setFont(font(30, Font.BOLD));
            g.drawString("赛事名称 / Logo 可设计区", 62, 180);
            g.drawString("主办、时间、场地可设计区", 62, 1180);

            g.setColor(new Color(15, 23, 42, 225));
            g.setFont(font(36, Font.BOLD));
            g.drawString(BadgeLayoutSpec.roleLabel(role) + "模板定位叠层", 62, 445);
            g.setFont(font(23, Font.PLAIN));
            g.drawString("设计完成后必须隐藏或删除本叠层，再导出背景图片", 62, 1480);
        } finally {
            g.dispose();
        }
        return writePng(image);
    }

    private byte[] renderExample(String role) throws Exception {
        BufferedImage image = new BufferedImage(
                BadgeLayoutSpec.WIDTH,
                BadgeLayoutSpec.HEIGHT,
                BufferedImage.TYPE_INT_RGB
        );
        Graphics2D g = image.createGraphics();
        try {
            configure(g);
            Color base = switch (role) {
                case "coach" -> new Color(68, 64, 161);
                case "leader" -> new Color(17, 124, 97);
                case "staff" -> new Color(190, 98, 28);
                case BadgeLayoutSpec.EVENT_STAFF -> new Color(102, 54, 122);
                default -> new Color(34, 100, 190);
            };
            g.setColor(base);
            g.fillRect(0, 0, BadgeLayoutSpec.WIDTH, BadgeLayoutSpec.HEIGHT);
            g.setColor(new Color(255, 255, 255, 32));
            g.fillOval(620, -180, 650, 650);
            g.fillOval(-260, 1120, 680, 680);

            g.setColor(Color.WHITE);
            g.setFont(font(33, Font.BOLD));
            g.drawString("赛事主办方 LOGO", 62, 115);
            g.setFont(font(50, Font.BOLD));
            g.drawString("2026 示例跆拳道公开赛", 62, 260);
            g.setFont(font(27, Font.PLAIN));
            g.drawString("这里由赛事方设计赛事名称、Logo与装饰", 62, 320);

            g.setColor(new Color(255, 255, 255, 42));
            g.fillRoundRect(
                    BadgeLayoutSpec.PHOTO_X,
                    BadgeLayoutSpec.PHOTO_Y,
                    BadgeLayoutSpec.PHOTO_WIDTH,
                    BadgeLayoutSpec.PHOTO_HEIGHT,
                    10,
                    10
            );
            g.setColor(Color.WHITE);
            g.setFont(font(34, Font.BOLD));
            g.drawString("人员照片", 170, 800);
            g.setColor(Color.WHITE);
            g.setFont(font(34, Font.BOLD));
            g.drawString("姓名：欧阳示例选手", 440, 620);
            boolean eventStaff = BadgeLayoutSpec.EVENT_STAFF.equals(role);
            g.drawString(eventStaff ? "主办单位：赛事主办单位" : "单位：浙江省示范代表队", 440, 760);
            if ("athlete".equals(role)) {
                g.drawString("队伍：浙江省示范一队", 440, 865);
                g.drawString("组别：男子甲组 78KG", 440, 970);
            }
            String roleLabel = eventStaff ? "裁判长" : BadgeLayoutSpec.roleLabel(role);
            g.setFont(font("staff".equals(role) ? 54 : 68, Font.BOLD));
            int roleWidth = g.getFontMetrics().stringWidth(roleLabel);
            g.drawString(
                    roleLabel,
                    BadgeLayoutSpec.ROLE_X + Math.max(0, (BadgeLayoutSpec.ROLE_WIDTH - roleWidth) / 2),
                    BadgeLayoutSpec.ROLE_BASELINE_Y
            );

            g.setColor(new Color(245, 248, 252));
            g.fillRoundRect(
                    BadgeLayoutSpec.QR_PANEL_X,
                    BadgeLayoutSpec.QR_PANEL_Y,
                    BadgeLayoutSpec.QR_PANEL_SIZE,
                    BadgeLayoutSpec.QR_PANEL_SIZE,
                    18,
                    18
            );
            g.setColor(Color.WHITE);
            g.fillRect(
                    BadgeLayoutSpec.QR_X,
                    BadgeLayoutSpec.QR_Y,
                    BadgeLayoutSpec.QR_SIZE,
                    BadgeLayoutSpec.QR_SIZE
            );
            g.setColor(new Color(15, 23, 42));
            int cell = BadgeLayoutSpec.QR_SIZE / 9;
            for (int row = 0; row < 9; row++) {
                for (int col = 0; col < 9; col++) {
                    if ((row * 3 + col * 5 + row * col) % 4 < 2) {
                        g.fillRect(
                                BadgeLayoutSpec.QR_X + col * cell,
                                BadgeLayoutSpec.QR_Y + row * cell,
                                cell,
                                cell
                        );
                    }
                }
            }

            g.setColor(Color.WHITE);
            g.setFont(font(28, Font.PLAIN));
            g.drawString("主办单位 / 比赛时间 / 比赛场地由赛事方放在此区域", 62, 1225);
        } finally {
            g.dispose();
        }
        return writePng(image);
    }

    private byte[] renderPdf(Map<String, byte[]> overlays) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        BaseFont baseFont = loadPdfFont();
        com.lowagie.text.Font title = new com.lowagie.text.Font(baseFont, 22, com.lowagie.text.Font.BOLD);
        com.lowagie.text.Font heading = new com.lowagie.text.Font(baseFont, 14, com.lowagie.text.Font.BOLD);
        com.lowagie.text.Font body = new com.lowagie.text.Font(baseFont, 10.5f, com.lowagie.text.Font.NORMAL);

        Document document = new Document(PageSize.A4, 42, 42, 42, 42);
        PdfWriter.getInstance(document, output);
        document.open();
        Paragraph cover = new Paragraph("赛事名牌背景设计指引", title);
        cover.setAlignment(Element.ALIGN_CENTER);
        cover.setSpacingAfter(24);
        document.add(cover);
        addParagraph(document, "成品规格", heading);
        addParagraph(document,
                "90×130 mm，300 DPI，系统最终输出1063×1535 px。上传可使用更高分辨率PNG/JPG，"
                        + "但宽高比误差不得超过1%，且宽高不能低于1063×1535 px。",
                body);
        addParagraph(document, "设计分工", heading);
        addParagraph(document,
                "赛事方背景负责赛事名称、Logo、主办/承办、比赛时间、比赛场地、品牌色和装饰。"
                        + "系统负责人员照片、姓名、单位、队伍、组别、角色文字和核验二维码。",
                body);
        addParagraph(document, "必须留白", heading);
        addParagraph(document,
                "红色系统信息叠加区（包含照片、资料、角色文字和右下角核验二维码）不得放置Logo、赛事文字或关键图形。"
                        + "系统不会绘制整块信息卡底色，背景应自然延续到该区域，并尽量保持简洁、避免复杂纹理；"
                        + "系统会根据局部背景明暗自动选择深色或浅色文字。二维码保留必要的白色静区。"
                        + "绿色边线以内为3 mm印刷安全区。"
                        + "设计完成后隐藏定位叠层，再导出完整背景图片。",
                body);
        addParagraph(document, "上传检查", heading);
        addParagraph(document,
                "每个赛事分别上传运动员、教练员、领队、工作人员和主办方人员模板。"
                        + "主办方岗位共用一张背景图片，岗位名称由系统按人员叠加。系统会校验真实图片格式、文件大小、"
                        + "像素数量、最低清晰度和宽高比；不符合时不会自动拉伸。",
                body);

        for (String role : BadgeLayoutSpec.ROLE_ORDER) {
            document.newPage();
            Paragraph roleTitle = new Paragraph(BadgeLayoutSpec.roleLabel(role) + "定位示意", title);
            roleTitle.setAlignment(Element.ALIGN_CENTER);
            roleTitle.setSpacingAfter(12);
            document.add(roleTitle);
            Image image = Image.getInstance(overlays.get(role));
            image.scaleToFit(335, 484);
            image.setAlignment(Element.ALIGN_CENTER);
            document.add(image);
            Paragraph note = new Paragraph(
                    "定位PNG为1063×1535 px，可直接导入设计软件并置于最顶层。最终上传前请隐藏该层。",
                    body
            );
            note.setAlignment(Element.ALIGN_CENTER);
            note.setSpacingBefore(10);
            document.add(note);
        }
        document.close();
        return output.toByteArray();
    }

    private void addParagraph(Document document, String text, com.lowagie.text.Font font) throws Exception {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setLeading(font.getSize() * 1.65f);
        paragraph.setSpacingAfter(10);
        document.add(paragraph);
    }

    private void fillReserved(Graphics2D g, int x, int y, int width, int height, String label) {
        g.setColor(new Color(239, 68, 68, 62));
        g.fillRoundRect(x, y, width, height, 28, 28);
        g.setStroke(new BasicStroke(4));
        g.setColor(new Color(220, 38, 38, 230));
        g.drawRoundRect(x, y, width, height, 28, 28);
        g.setFont(font(Math.min(28, Math.max(18, width / 18)), Font.BOLD));
        g.drawString(label, x + 18, y + Math.min(48, height / 2));
    }

    private void configure(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    private Font font(float size, int style) {
        Font base = awtFont;
        if (base == null) {
            synchronized (this) {
                base = awtFont;
                if (base == null) {
                    try (InputStream input = BadgeTemplateGuideService.class.getResourceAsStream(FONT_RESOURCE)) {
                        if (input == null) {
                            throw new IllegalStateException("名牌中文字体资源缺失");
                        }
                        base = Font.createFont(Font.TRUETYPE_FONT, input);
                        awtFont = base;
                    } catch (Exception e) {
                        throw new IllegalStateException("加载名牌中文字体失败", e);
                    }
                }
            }
        }
        return base.deriveFont(style, size);
    }

    private BaseFont loadPdfFont() throws Exception {
        return BaseFont.createFont("STSong-Light", "UniGB-UCS2-H", BaseFont.NOT_EMBEDDED);
    }

    private byte[] writePng(BufferedImage image) throws Exception {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream(512 * 1024);
            if (!ImageIO.write(image, "png", output)) {
                throw new IllegalStateException("当前环境不支持PNG编码");
            }
            return output.toByteArray();
        } finally {
            image.flush();
        }
    }

    private void writeEntry(ZipOutputStream zip, String name, byte[] content) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }
}
