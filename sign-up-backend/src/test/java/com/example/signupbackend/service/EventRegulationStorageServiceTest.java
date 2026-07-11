package com.example.signupbackend.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EventRegulationStorageServiceTest {
    private final EventRegulationStorageService service = new EventRegulationStorageService();

    @Test
    void acceptsValidPdf() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "regulation.pdf", "application/pdf", "%PDF-1.7 test".getBytes());

        assertDoesNotThrow(() -> service.validateFile(file));
    }

    @Test
    void acceptsLegacyAndModernWordDocuments() throws IOException {
        byte[] docBytes = new byte[]{
                (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1, 0x00
        };
        MockMultipartFile doc = new MockMultipartFile(
                "file", "regulation.doc", "application/msword", docBytes);
        MockMultipartFile docx = new MockMultipartFile(
                "file", "regulation.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                createDocxBytes());

        assertDoesNotThrow(() -> service.validateFile(doc));
        assertDoesNotThrow(() -> service.validateFile(docx));
    }

    @Test
    void rejectsWrongExtensionContentTypeAndSignature() {
        IllegalArgumentException extensionError = assertThrows(IllegalArgumentException.class,
                () -> service.validateFile(new MockMultipartFile(
                        "file", "regulation.txt", "application/pdf", "%PDF-test".getBytes())));
        assertEquals("赛事规程只支持PDF、DOC、DOCX文件", extensionError.getMessage());

        IllegalArgumentException typeError = assertThrows(IllegalArgumentException.class,
                () -> service.validateFile(new MockMultipartFile(
                        "file", "regulation.pdf", "text/plain", "%PDF-test".getBytes())));
        assertEquals("赛事规程文件类型与扩展名不一致", typeError.getMessage());

        IllegalArgumentException signatureError = assertThrows(IllegalArgumentException.class,
                () -> service.validateFile(new MockMultipartFile(
                        "file", "regulation.pdf", "application/pdf", "not-pdf".getBytes())));
        assertEquals("赛事规程不是有效的PDF文件", signatureError.getMessage());

        IllegalArgumentException docxError = assertThrows(IllegalArgumentException.class,
                () -> service.validateFile(new MockMultipartFile(
                        "file", "regulation.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "PK-not-a-word-document".getBytes())));
        assertEquals("赛事规程不是有效的Word文件", docxError.getMessage());
    }

    @Test
    void rejectsFilesLargerThanFiftyMegabytes() {
        MockMultipartFile file = org.mockito.Mockito.mock(MockMultipartFile.class);
        org.mockito.Mockito.when(file.isEmpty()).thenReturn(false);
        org.mockito.Mockito.when(file.getSize()).thenReturn(50L * 1024 * 1024 + 1);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.validateFile(file));
        assertEquals("赛事规程不能超过50MB", error.getMessage());
    }

    private byte[] createDocxBytes() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zip.write("<Types/>".getBytes());
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write("<document/>".getBytes());
            zip.closeEntry();
        }
        return output.toByteArray();
    }
}
