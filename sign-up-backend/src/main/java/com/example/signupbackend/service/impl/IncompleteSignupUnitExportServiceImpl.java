package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.service.IncompleteSignupUnitExportService;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.TableRowAlign;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTLanguage;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblBorders;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblCellMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblGrid;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblLayoutType;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblWidth;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STHint;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblWidth;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblLayoutType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class IncompleteSignupUnitExportServiceImpl implements IncompleteSignupUnitExportService {
    private static final String DOCX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final int PAGE_WIDTH_DXA = 12240;
    private static final int PAGE_HEIGHT_DXA = 15840;
    private static final int PAGE_MARGIN_DXA = 1440;
    private static final int TABLE_WIDTH_DXA = 9360;
    private static final int TABLE_INDENT_DXA = 120;
    private static final int[] COLUMN_WIDTHS_DXA = {4680, 2160, 2520};
    private static final Set<String> INCOMPLETE_STATUSES = Set.of("draft", "withdrawn", "rejected");

    @Autowired
    private EventMapper eventMapper;

    @Autowired
    private EventUnitParticipationMapper participationMapper;

    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private UnitMapper unitMapper;

    @Override
    public ExportFile generate(Long eventId, User currentUser) {
        Event event = requireExportableEvent(eventId, currentUser);
        List<Unit> units = findIncompleteSignupUnits(eventId);
        if (units.isEmpty()) {
            throw new IllegalArgumentException("该赛事暂无未完成报名单位");
        }

        try (XWPFDocument document = buildDocument(event, units);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.write(output);
            return new ExportFile(
                    output.toByteArray(),
                    safeFileName(event.getName()) + "_未完成报名单位名单.docx",
                    DOCX_CONTENT_TYPE
            );
        } catch (Exception e) {
            throw new IllegalStateException("生成未完成报名单位名单失败", e);
        }
    }

    private Event requireExportableEvent(Long eventId, User currentUser) {
        if (eventId == null) {
            throw new IllegalArgumentException("请选择赛事");
        }
        if (currentUser == null || currentUser.getId() == null
                || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new IllegalArgumentException("请先登录");
        }

        Event event = eventMapper.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        if ("admin".equals(currentUser.getRole())) {
            return event;
        }
        if ("organizer".equals(currentUser.getRole())
                && (Objects.equals(event.getOrganizerId(), currentUser.getId())
                || Objects.equals(event.getCreatorId(), currentUser.getId()))) {
            return event;
        }
        throw new SecurityException("无权导出该赛事的未完成报名单位名单");
    }

    private List<Unit> findIncompleteSignupUnits(Long eventId) {
        Map<Long, Signup> latestSignupByUnit = safeList(signupMapper.findByEventId(eventId)).stream()
                .filter(signup -> signup.getUnitId() != null)
                .collect(Collectors.toMap(
                        Signup::getUnitId,
                        Function.identity(),
                        (left, right) -> compareSignupId(left, right) >= 0 ? left : right
                ));

        LinkedHashSet<Long> unitIds = safeList(participationMapper.findByEventId(eventId)).stream()
                .filter(participation -> "confirmed".equals(participation.getStatus()))
                .map(EventUnitParticipation::getUnitId)
                .filter(Objects::nonNull)
                .filter(unitId -> isIncomplete(latestSignupByUnit.get(unitId)))
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (unitIds.isEmpty()) {
            return List.of();
        }

        List<Unit> units = new ArrayList<>(safeList(unitMapper.findByIds(new ArrayList<>(unitIds))));
        units.sort(Comparator.comparing(
                Unit::getName,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)
        ));
        return units;
    }

    private int compareSignupId(Signup left, Signup right) {
        long leftId = left.getId() == null ? Long.MIN_VALUE : left.getId();
        long rightId = right.getId() == null ? Long.MIN_VALUE : right.getId();
        return Long.compare(leftId, rightId);
    }

    private boolean isIncomplete(Signup signup) {
        return signup == null || INCOMPLETE_STATUSES.contains(signup.getStatus());
    }

    private XWPFDocument buildDocument(Event event, List<Unit> units) {
        XWPFDocument document = new XWPFDocument();
        configurePage(document);

        XWPFParagraph eventName = document.createParagraph();
        eventName.setSpacingAfter(80);
        addRun(eventName, valueOrDash(event.getName()), 11, false, "64748B");

        XWPFParagraph title = document.createParagraph();
        title.setSpacingAfter(240);
        title.setKeepNext(true);
        addRun(title, "未完成报名单位名单", 18, true, "0F172A");

        XWPFTable table = document.createTable(units.size() + 1, 3);
        configureTable(table);
        setHeaderRow(table.getRow(0));

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            XWPFTableRow row = table.getRow(index + 1);
            setCell(row.getCell(0), valueOrDash(unit.getName()), COLUMN_WIDTHS_DXA[0], ParagraphAlignment.LEFT, false);
            setCell(row.getCell(1), valueOrDash(unit.getContactPerson()), COLUMN_WIDTHS_DXA[1], ParagraphAlignment.CENTER, false);
            setCell(row.getCell(2), valueOrDash(unit.getContactPhone()), COLUMN_WIDTHS_DXA[2], ParagraphAlignment.CENTER, false);
        }

        return document;
    }

    private void configurePage(XWPFDocument document) {
        CTSectPr section = document.getDocument().getBody().isSetSectPr()
                ? document.getDocument().getBody().getSectPr()
                : document.getDocument().getBody().addNewSectPr();
        CTPageSz pageSize = section.isSetPgSz() ? section.getPgSz() : section.addNewPgSz();
        pageSize.setW(BigInteger.valueOf(PAGE_WIDTH_DXA));
        pageSize.setH(BigInteger.valueOf(PAGE_HEIGHT_DXA));

        CTPageMar margins = section.isSetPgMar() ? section.getPgMar() : section.addNewPgMar();
        margins.setTop(BigInteger.valueOf(PAGE_MARGIN_DXA));
        margins.setRight(BigInteger.valueOf(PAGE_MARGIN_DXA));
        margins.setBottom(BigInteger.valueOf(PAGE_MARGIN_DXA));
        margins.setLeft(BigInteger.valueOf(PAGE_MARGIN_DXA));
        margins.setHeader(BigInteger.valueOf(708));
        margins.setFooter(BigInteger.valueOf(708));
    }

    private void configureTable(XWPFTable table) {
        table.setTableAlignment(TableRowAlign.LEFT);
        table.setWidth(TABLE_WIDTH_DXA);

        CTTblPr properties = table.getCTTbl().getTblPr();
        CTTblWidth tableWidth = properties.isSetTblW() ? properties.getTblW() : properties.addNewTblW();
        tableWidth.setType(STTblWidth.DXA);
        tableWidth.setW(BigInteger.valueOf(TABLE_WIDTH_DXA));
        CTTblWidth indent = properties.isSetTblInd() ? properties.getTblInd() : properties.addNewTblInd();
        indent.setType(STTblWidth.DXA);
        indent.setW(BigInteger.valueOf(TABLE_INDENT_DXA));
        CTTblLayoutType layout = properties.isSetTblLayout()
                ? properties.getTblLayout()
                : properties.addNewTblLayout();
        layout.setType(STTblLayoutType.FIXED);

        CTTblGrid grid = table.getCTTbl().getTblGrid();
        if (grid == null) {
            grid = table.getCTTbl().addNewTblGrid();
        }
        while (grid.sizeOfGridColArray() > 0) {
            grid.removeGridCol(0);
        }
        for (int width : COLUMN_WIDTHS_DXA) {
            grid.addNewGridCol().setW(BigInteger.valueOf(width));
        }

        CTTblCellMar cellMargins = properties.isSetTblCellMar()
                ? properties.getTblCellMar()
                : properties.addNewTblCellMar();
        setMargin(cellMargins.isSetTop() ? cellMargins.getTop() : cellMargins.addNewTop(), 80);
        setMargin(cellMargins.isSetBottom() ? cellMargins.getBottom() : cellMargins.addNewBottom(), 80);
        setMargin(cellMargins.isSetStart() ? cellMargins.getStart() : cellMargins.addNewStart(), 120);
        setMargin(cellMargins.isSetEnd() ? cellMargins.getEnd() : cellMargins.addNewEnd(), 120);
        setBorders(properties);
    }

    private void setHeaderRow(XWPFTableRow row) {
        row.setRepeatHeader(true);
        String[] headers = {"单位名称", "负责人", "联系方式"};
        for (int index = 0; index < headers.length; index++) {
            XWPFTableCell cell = row.getCell(index);
            cell.setColor("E8EEF5");
            setCell(cell, headers[index], COLUMN_WIDTHS_DXA[index], ParagraphAlignment.CENTER, true);
        }
    }

    private void setCell(XWPFTableCell cell, String text, int width,
                         ParagraphAlignment alignment, boolean bold) {
        cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        CTTcPr properties = cell.getCTTc().isSetTcPr() ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr();
        CTTblWidth cellWidth = properties.isSetTcW() ? properties.getTcW() : properties.addNewTcW();
        cellWidth.setType(STTblWidth.DXA);
        cellWidth.setW(BigInteger.valueOf(width));

        XWPFParagraph paragraph = cell.getParagraphs().get(0);
        paragraph.setAlignment(alignment);
        paragraph.setSpacingBefore(0);
        paragraph.setSpacingAfter(0);
        paragraph.setSpacingBetween(1.25);
        while (!paragraph.getRuns().isEmpty()) {
            paragraph.removeRun(0);
        }
        addRun(paragraph, text, 11, bold, "1F2937");
    }

    private void addRun(XWPFParagraph paragraph, String text, int fontSize, boolean bold, String color) {
        XWPFRun run = paragraph.createRun();
        run.setText(text);
        run.setFontFamily("Noto Sans CJK SC");
        var runProperties = run.getCTR().getRPr();
        var fonts = runProperties.sizeOfRFontsArray() > 0
                ? runProperties.getRFontsArray(0)
                : runProperties.addNewRFonts();
        fonts.setAscii("Noto Sans CJK SC");
        fonts.setHAnsi("Noto Sans CJK SC");
        fonts.setEastAsia("Noto Sans CJK SC");
        fonts.setHint(STHint.EAST_ASIA);
        CTLanguage language = runProperties.sizeOfLangArray() > 0
                ? runProperties.getLangArray(0)
                : runProperties.addNewLang();
        language.setVal("zh-CN");
        language.setEastAsia("zh-CN");
        run.setFontSize(fontSize);
        run.setBold(bold);
        run.setColor(color);
    }

    private void setMargin(CTTblWidth margin, int width) {
        margin.setType(STTblWidth.DXA);
        margin.setW(BigInteger.valueOf(width));
    }

    private void setBorders(CTTblPr properties) {
        CTTblBorders borders = properties.isSetTblBorders()
                ? properties.getTblBorders()
                : properties.addNewTblBorders();
        configureBorder(borders.isSetTop() ? borders.getTop() : borders.addNewTop());
        configureBorder(borders.isSetLeft() ? borders.getLeft() : borders.addNewLeft());
        configureBorder(borders.isSetBottom() ? borders.getBottom() : borders.addNewBottom());
        configureBorder(borders.isSetRight() ? borders.getRight() : borders.addNewRight());
        configureBorder(borders.isSetInsideH() ? borders.getInsideH() : borders.addNewInsideH());
        configureBorder(borders.isSetInsideV() ? borders.getInsideV() : borders.addNewInsideV());
    }

    private void configureBorder(CTBorder border) {
        border.setVal(STBorder.SINGLE);
        border.setSz(BigInteger.valueOf(4));
        border.setColor("D9E1E8");
    }

    private String valueOrDash(String value) {
        return value == null || value.isBlank() ? "-" : value.trim();
    }

    private String safeFileName(String value) {
        String safe = valueOrDash(value).replaceAll("[\\\\/:*?\"<>|\\r\\n]+", "_");
        return safe.length() > 80 ? safe.substring(0, 80) : safe;
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }
}
