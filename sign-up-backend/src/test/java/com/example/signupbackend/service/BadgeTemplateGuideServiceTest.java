package com.example.signupbackend.service;

import com.lowagie.text.pdf.PdfReader;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.Set;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadgeTemplateGuideServiceTest {
    @Test
    void kitContainsPdfOverlaysAndExamplesForAllBadgeTemplates() throws Exception {
        BadgeTemplateGuideService service = new BadgeTemplateGuideService();

        Map<String, byte[]> entries = unzip(service.createKit());

        assertEquals(11, entries.size());
        assertEquals(Set.of(
                "名牌模板设计指引.pdf",
                "定位叠层/运动员定位叠层.png",
                "定位叠层/教练员定位叠层.png",
                "定位叠层/领队定位叠层.png",
                "定位叠层/工作人员定位叠层.png",
                "定位叠层/主办方人员定位叠层.png",
                "效果示例/运动员效果示例.png",
                "效果示例/教练员效果示例.png",
                "效果示例/领队效果示例.png",
                "效果示例/工作人员效果示例.png",
                "效果示例/主办方人员效果示例.png"
        ), entries.keySet());

        byte[] pdf = entries.get("名牌模板设计指引.pdf");
        assertNotNull(pdf);
        PdfReader reader = new PdfReader(pdf);
        assertEquals(6, reader.getNumberOfPages());
        reader.close();

        byte[] athleteOverlay = entries.get("定位叠层/运动员定位叠层.png");
        BufferedImageDimensions dimensions = dimensions(athleteOverlay);
        assertEquals(1063, dimensions.width());
        assertEquals(1535, dimensions.height());
        assertTrue(entries.containsKey("效果示例/工作人员效果示例.png"));
    }

    private Map<String, byte[]> unzip(byte[] archive) throws Exception {
        Map<String, byte[]> result = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                result.put(entry.getName(), zip.readAllBytes());
            }
        }
        return result;
    }

    private BufferedImageDimensions dimensions(byte[] imageBytes) throws Exception {
        java.awt.image.BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageBytes));
        try {
            return new BufferedImageDimensions(image.getWidth(), image.getHeight());
        } finally {
            image.flush();
        }
    }

    private record BufferedImageDimensions(int width, int height) {
    }
}
