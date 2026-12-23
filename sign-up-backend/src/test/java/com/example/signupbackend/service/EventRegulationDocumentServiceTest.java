package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.EventRegulationDocumentService.Status;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EventRegulationDocumentServiceTest {
    private static final String DOCX_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private final EventRegulationStorageService storage = mock(EventRegulationStorageService.class);
    private final EventRegulationDocumentService reader = new EventRegulationDocumentService(storage);

    @Test
    void extractsPdfTextWithoutMergingPages() throws IOException {
        byte[] pdf = pdf("Registration dates", "Age criteria for junior entrants");
        Event event = approvedVersion("first", "规程.pdf", pdf.length);
        when(storage.readForAssistant(eq(event.getRegulationObjectKey()), anyInt())).thenReturn(pdf);

        var regulation = reader.load(event);

        assertEquals(Status.AVAILABLE, regulation.status());
        assertEquals("规程.pdf", regulation.fileName());
        assertEquals(EventRegulationDocumentService.versionFor(event), regulation.version());
        assertEquals(List.of(
                new Block(1, "第 1 页", "Registration dates"),
                new Block(2, "第 2 页", "Age criteria for junior entrants")
        ), regulation.blocks());
    }

    @Test
    void keepsDocxParagraphAndTableRowLocationsAndTracksReplacements() throws IOException {
        String heading = "<w:p><w:r><w:t>参赛资格</w:t></w:r></w:p>";
        byte[] first = docx(heading + "<w:tbl><w:tr>"
                + "<w:tc><w:p><w:r><w:t>少年组</w:t></w:r></w:p></w:tc>"
                + "<w:tc><w:p><w:r><w:t>2012年9月1日后出生</w:t></w:r></w:p></w:tc>"
                + "</w:tr></w:tbl>");
        byte[] replacement = docx(heading + "<w:p><w:r><w:t>参赛年龄须核对最新版</w:t></w:r></w:p>");
        Event event = approvedVersion("first", "规程.docx", first.length);
        String firstKey = event.getRegulationObjectKey();
        when(storage.readForAssistant(eq(firstKey), anyInt())).thenReturn(first);

        var oldVersion = reader.load(event);
        assertEquals(Status.AVAILABLE, oldVersion.status());
        assertEquals(List.of(
                new Block(0, "第 1 段", "参赛资格"),
                new Block(0, "第 1 个表格第 1 行", "少年组\t2012年9月1日后出生")
        ), oldVersion.blocks());
        assertEquals(oldVersion, reader.load(event));
        verify(storage, times(1)).readForAssistant(eq(firstKey), anyInt());

        event.setRegulationObjectKey("event-regulations/22/replacement.docx");
        event.setRegulationUploadedAt(event.getRegulationUploadedAt().plusMinutes(1));
        event.setRegulationFileSize((long) replacement.length);
        when(storage.readForAssistant(eq(event.getRegulationObjectKey()), anyInt())).thenReturn(replacement);
        var currentVersion = reader.load(event);
        assertNotEquals(oldVersion.version(), currentVersion.version());
        assertEquals("参赛年龄须核对最新版", currentVersion.blocks().get(1).text());
        event.setRegulationObjectKey(null);
        assertEquals(Status.MISSING, reader.load(event).status());
    }

    @Test
    void doesNotReadUnpublishedAbsentForeignOrOversizedDocuments() {
        Event event = approvedVersion("draft", "规程.pdf", 13 * 1024 * 1024);
        event.setAuditStatus("pending");
        assertEquals(Status.MISSING, reader.load(event).status());
        event.setAuditStatus("approved");
        assertEquals(Status.TOO_LARGE, reader.load(event).status());
        event.setRegulationFileSize(23L);
        event.setRegulationObjectKey("event-regulations/23/unrelated.pdf");
        assertEquals(Status.UNREADABLE, reader.load(event).status());
        event.setRegulationObjectKey("event-regulations/22/old.doc");
        event.setRegulationFileName("规程.doc");
        assertEquals(Status.UNSUPPORTED, reader.load(event).status());
        assertEquals(Status.MISSING, reader.load(null).status());
        verifyNoInteractions(storage);
    }

    @Test
    void anUnreadablePdfPagePreventsPartialEvidenceAndTemporaryFailureCanRecover() throws IOException {
        byte[] complete = pdf("Junior eligibility rules");
        byte[] partial = pdf("Junior eligibility rules", "");
        assertTrue(assertThrows(IllegalArgumentException.class,() -> reader.extractDraft("image.pdf",partial))
                .getMessage().contains("第 2 页"));
        Event event = approvedVersion("partial", "image.pdf", partial.length);
        event.setRegulationFileSize(null);
        when(storage.readForAssistant(eq(event.getRegulationObjectKey()), anyInt()))
                .thenReturn(partial, complete);

        var result = reader.load(event);
        assertEquals(Status.UNREADABLE, result.status());
        assertTrue(result.blocks().isEmpty());
        assertEquals(Status.AVAILABLE, reader.load(event).status());
    }

    @Test
    void rejectsWordWithTooManyEntriesOrADoctype() throws IOException {
        byte[] expanded = zip("<w:document xmlns:w=\"" + DOCX_NS + "\"><w:body/></w:document>", 499);
        Event event = approvedVersion("oversized", "规程.docx", expanded.length);
        when(storage.readForAssistant(eq(event.getRegulationObjectKey()), anyInt())).thenReturn(expanded);
        assertEquals(Status.TOO_LARGE, reader.load(event).status());

        String document = "<!DOCTYPE w:document [ <!ENTITY words '少年组规则'> ]>"
                + "<w:document xmlns:w=\"" + DOCX_NS + "\">"
                + "<w:body><w:p><w:r><w:t>&words;</w:t></w:r></w:p></w:body></w:document>";
        byte[] withDoctype = zip(document, 0);
        Event forbiddenXml = approvedVersion("doctype", "规程.docx", withDoctype.length);
        when(storage.readForAssistant(eq(forbiddenXml.getRegulationObjectKey()), anyInt())).thenReturn(withDoctype);
        assertEquals(Status.UNREADABLE, reader.load(forbiddenXml).status());
    }

    @Test
    void doesNotTreatAWordRuleWithAnUnparsedFootnoteAsCompleteEvidence() throws IOException {
        byte[] regulation = docx("<w:p><w:r><w:t>少年组适用以下出生日期范围</w:t>"
                + "<w:footnoteReference w:id=\"1\"/></w:r></w:p>");
        Event event = approvedVersion("footnote", "规程.docx", regulation.length);
        when(storage.readForAssistant(eq(event.getRegulationObjectKey()), anyInt())).thenReturn(regulation);

        var result = reader.load(event);
        assertEquals(Status.UNSUPPORTED, result.status());
        assertTrue(result.blocks().isEmpty());
    }

    @Test
    void extractsEachTextBoxOnceAndDoesNotMixItsTextIntoTheAnchor() throws IOException {
        String box = "<w:drawing><w:txbxContent><w:p><w:r><w:t>报名提示</w:t></w:r></w:p></w:txbxContent></w:drawing>";
        String branches = "<w:p><w:r><w:t>报名时间</w:t><mc:AlternateContent "
                + "xmlns:mc=\"http://schemas.openxmlformats.org/markup-compatibility/2006\">"
                + "<mc:Choice>" + box + "</mc:Choice><mc:Fallback>%s</mc:Fallback>"
                + "</mc:AlternateContent>" + box + "</w:r></w:p>";
        var blocks = reader.extractDraft("test.docx", docx(branches.formatted(box)));
        assertEquals(List.of("报名时间", "报名提示", "报名提示"), blocks.stream().map(Block::text).toList());
        assertEquals("第 1 段文本框 1", blocks.get(1).location());
        assertEquals("第 1 段文本框 2", blocks.get(2).location());
        var conflict = docx(branches.formatted(box.replace("报名提示", "另一报名要求")));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.extractDraft("test.docx", conflict))
                .getMessage().contains("不一致"));
    }

    @Test
    void expandsOnlyMatchingGridSpansAndResetsAfterLastMergedRow() throws IOException {
        String first = "<w:tr><w:tc/><w:tc><w:tcPr><w:gridSpan w:val=\"2\"/><w:vMerge w:val=\"restart\"/>"
                + "</w:tcPr><w:p><w:r><w:t>A组</w:t></w:r></w:p></w:tc></w:tr>";
        String next = "<w:tr><w:trPr><w:gridBefore w:val=\"1\"/></w:trPr>"
                + "<w:tc><w:tcPr><w:gridSpan w:val=\"2\"/><w:vMerge/></w:tcPr><w:p/></w:tc>"
                + "<w:tc><w:p><w:r><w:t>指定品势</w:t></w:r></w:p></w:tc></w:tr>";
        String end = "<w:tr><w:tc/><w:tc/></w:tr>";
        var rows = reader.extractDraft("test.docx", docx("<w:tbl>" + first + next
                + next.replace("<w:vMerge/>", "<w:vMerge w:val=\"continue\"/>") + end + "</w:tbl>"));
        assertEquals(3, rows.size());
        assertEquals(new Block(0, "第 1 个表格第 3 行", "A组\t指定品势"), rows.get(2));
        for (String invalid : List.of(next, first + end + next, first + next.replace("gridSpan w:val=\"2\"", "gridSpan w:val=\"1\""),
                first + next.replace("<w:p/>", "<w:p><w:r><w:t>B组</w:t></w:r></w:p>"))) {
            var content = docx("<w:tbl>" + invalid + "</w:tbl>");
            assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.extractDraft("test.docx", content))
                    .getMessage().contains("合并"));
        }
    }

    @Test
    void expandedCellCopiesCountTowardTheDocumentLimit() throws IOException {
        var file = docx("<w:tbl><w:tr><w:tc><w:tcPr><w:vMerge w:val=\"restart\"/></w:tcPr>"
                + "<w:p><w:r><w:t>" + "A".repeat(2000) + "</w:t></w:r></w:p></w:tc></w:tr>"
                + "<w:tr><w:tc><w:tcPr><w:vMerge/></w:tcPr></w:tc></w:tr>".repeat(90) + "</w:tbl>");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> reader.extractDraft("test.docx", file))
                .getMessage().contains("过大"));
    }

    private static Event approvedVersion(String tag, String fileName, long fileSize) {
        Event event = new Event();
        event.setId(22L);
        event.setAuditStatus("approved");
        event.setRegulationFileName(fileName);
        event.setRegulationFileSize(fileSize);
        event.setRegulationObjectKey("event-regulations/22/" + tag + fileName.substring(fileName.lastIndexOf('.')));
        event.setRegulationUploadedAt(LocalDateTime.of(2026, 12, 7, 10, 0));
        return event;
    }

    private static byte[] pdf(String... pageTexts) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (String text : pageTexts) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (text.isEmpty()) continue;
                try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
                    contents.beginText();
                    contents.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    contents.newLineAtOffset(70, 720);
                    contents.showText(text);
                    contents.endText();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private static byte[] docx(String body) throws IOException {
        return zip("<w:document xmlns:w=\"" + DOCX_NS + "\"><w:body>" + body + "</w:body></w:document>", 0);
    }

    private static byte[] zip(String xml, int extraEntries) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream archive = new ZipOutputStream(output)) {
            entry(archive, "[Content_Types].xml", "<Types/>");
            for (int i = 0; i < extraEntries; i++) entry(archive, "word/media/" + i, "");
            entry(archive, "word/document.xml", xml);
        }
        return output.toByteArray();
    }

    private static void entry(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
