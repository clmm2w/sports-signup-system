package com.example.signupbackend.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadgeTemplateStorageServiceTest {
    private final BadgeTemplateStorageService service = new BadgeTemplateStorageService();

    @Test
    void normalizesHigherResolutionPngToCanonicalCanvas() throws Exception {
        MockMultipartFile file = image("template.png", "png", 1800, 2600);

        BadgeTemplateStorageService.NormalizedTemplate normalized = service.normalize(file);

        assertEquals(1800, normalized.sourceWidth());
        assertEquals(2600, normalized.sourceHeight());
        BufferedImage output = ImageIO.read(new java.io.ByteArrayInputStream(normalized.png()));
        assertEquals(1063, output.getWidth());
        assertEquals(1535, output.getHeight());
        assertEquals(64, normalized.sha256().length());
        output.flush();
    }

    @Test
    void acceptsJpegWhenExtensionAndContentMatch() throws Exception {
        MockMultipartFile file = image("template.jpg", "jpg", 1063, 1535);

        BadgeTemplateStorageService.NormalizedTemplate normalized = service.normalize(file);

        assertTrue(normalized.png().length > 1000);
    }

    @Test
    void rejectsProvidedSampleRatioInsteadOfStretchingIt() throws Exception {
        MockMultipartFile file = image("证件1.jpg", "jpg", 2000, 2736);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.normalize(file)
        );

        assertTrue(error.getMessage().contains("2000×2736"));
        assertTrue(error.getMessage().contains("误差不能超过1%"));
    }

    @Test
    void rejectsImagesBelowPrintResolution() throws Exception {
        MockMultipartFile file = image("small.png", "png", 900, 1300);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.normalize(file)
        );

        assertTrue(error.getMessage().contains("最低需要1063×1535"));
    }

    @Test
    void rejectsMismatchedExtensionAndSignature() throws Exception {
        MockMultipartFile file = image("template.png", "jpg", 1063, 1535);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.normalize(file)
        );

        assertTrue(error.getMessage().contains("扩展名与实际图片格式不一致"));
    }

    private MockMultipartFile image(String fileName, String format, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(35, 86, 158));
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, format, output);
        image.flush();
        String contentType = "png".equals(format) ? "image/png" : "image/jpeg";
        return new MockMultipartFile("file", fileName, contentType, output.toByteArray());
    }
}
