package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.service.EventRegulationStorageService.RegulationFileType;
import com.example.signupbackend.service.EventRegulationStorageService.RegulationReadLimitException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Semaphore;

import static com.example.signupbackend.service.EventRegulationDocumentService.Status.AVAILABLE;
import static com.example.signupbackend.service.EventRegulationDocumentService.Status.MISSING;
import static com.example.signupbackend.service.EventRegulationDocumentService.Status.TOO_LARGE;
import static com.example.signupbackend.service.EventRegulationDocumentService.Status.UNREADABLE;
import static com.example.signupbackend.service.EventRegulationDocumentService.Status.UNSUPPORTED;

@Service
public class EventRegulationDocumentService {
    private static final int MAX_FILE_BYTES = 12 * 1024 * 1024;
    private static final int CACHE_SIZE = 12;

    private final EventRegulationStorageService storage;
    private final Semaphore extractionSlots = new Semaphore(2);
    private final Map<String, Document> cache = new LinkedHashMap<>(CACHE_SIZE, 0.75f, true);

    public EventRegulationDocumentService(EventRegulationStorageService storage) {
        this.storage = storage;
    }

    /** Private drafts are not published events and must not populate the public Q&A cache. */
    public List<Block> extractDraft(String fileName, byte[] contents) {
        if (contents.length == 0 || contents.length > MAX_FILE_BYTES)
            throw new IllegalArgumentException("请选择不超过 12 MB 的规程");
        RegulationFileType type = RegulationFileType.fromFilename(fileName);
        EventRegulationStorageService.validateDraftSignature(type, contents);
        if (!extractionSlots.tryAcquire()) throw new IllegalArgumentException("规程读取任务较多，请稍后重试");
        List<Block> blocks;
        try {
            blocks = EventRegulationTextReader.extract(contents, type);
        } catch (EventRegulationTextReader.ExtractionLimit tooLarge) {
            throw new IllegalArgumentException("文档过大，请上传 60 页以内的规程正文");
        } catch (EventRegulationTextReader.UnsupportedStructure | EventRegulationTextReader.MissingPage unsupported) {
            throw new IllegalArgumentException(unsupported.getMessage());
        } catch (IOException | RuntimeException unreadable) {
            throw new IllegalArgumentException("无法读取规程，请检查文件格式、密码或复杂表格，或另存为文字版 PDF");
        } finally {
            extractionSlots.release();
        }
        if (blocks.isEmpty()) throw new IllegalArgumentException("没有可提取的正文，请先将扫描件转为文字版 PDF 或 Word");
        return blocks;
    }

    public Document load(Event event) {
        if (event == null || event.getId() == null || !"approved".equals(event.getAuditStatus()) || !event.hasRegulation()) {
            return new Document(event == null ? null : event.getId(), "", "", null, MISSING, List.of());
        }
        String key = event.getRegulationObjectKey();
        String version = versionFor(event);
        String fileName = Objects.toString(event.getRegulationFileName(), "");
        if (!key.startsWith("event-regulations/" + event.getId() + "/")) {
            return result(event, version, fileName, UNREADABLE, List.of());
        }
        RegulationFileType type;
        try {
            type = RegulationFileType.fromFilename(fileName.isBlank() ? key : fileName);
        } catch (IllegalArgumentException unsupported) {
            return result(event, version, fileName, UNSUPPORTED, List.of());
        }
        if (fileName.isBlank()) fileName = "赛事规程" + type.extension();
        if (type == RegulationFileType.DOC) return result(event, version, fileName, UNSUPPORTED, List.of());

        Long expectedSize = event.getRegulationFileSize();
        if (expectedSize != null && expectedSize > MAX_FILE_BYTES) {
            return result(event, version, fileName, TOO_LARGE, List.of());
        }
        Document saved;
        synchronized (cache) {
            saved = cache.get(version);
        }
        if (saved != null) return saved;
        if (!extractionSlots.tryAcquire()) return result(event, version, fileName, UNREADABLE, List.of());
        try {
            byte[] contents = storage.readForAssistant(key, MAX_FILE_BYTES);
            if (expectedSize != null && expectedSize != contents.length) {
                return result(event, version, fileName, UNREADABLE, List.of());
            }
            List<Block> blocks = EventRegulationTextReader.extract(contents, type);
            if (blocks.isEmpty()) return result(event, version, fileName, UNREADABLE, List.of());
            Document document = result(event, version, fileName, AVAILABLE, blocks);
            synchronized (cache) {
                cache.put(version, document);
                if (cache.size() > CACHE_SIZE) cache.remove(cache.keySet().iterator().next());
            }
            return document;
        } catch (RegulationReadLimitException | EventRegulationTextReader.ExtractionLimit tooLarge) {
            return result(event, version, fileName, TOO_LARGE, List.of());
        } catch (EventRegulationTextReader.UnsupportedStructure unsupported) {
            return result(event, version, fileName, UNSUPPORTED, List.of());
        } catch (IOException | RuntimeException unavailable) {
            return result(event, version, fileName, UNREADABLE, List.of());
        } finally {
            extractionSlots.release();
        }
    }

    public static String versionFor(Event event) {
        if (event == null || event.getId() == null || !event.hasRegulation()) return "";
        String identity = event.getId() + "\n" + event.getRegulationObjectKey() + "\n"
                + Objects.toString(event.getRegulationFileName(), "") + "\n"
                + Objects.toString(event.getRegulationFileSize(), "") + "\n"
                + Objects.toString(event.getRegulationUploadedAt(), "");
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static Document result(Event event, String version, String fileName, Status status, List<Block> blocks) {
        return new Document(event.getId(), version, fileName, event.getRegulationUploadedAt(), status, blocks);
    }

    public enum Status { AVAILABLE, MISSING, UNREADABLE, UNSUPPORTED, TOO_LARGE }

    public record Document(Long eventId, String version, String fileName, LocalDateTime uploadedAt,
                           Status status, List<Block> blocks) {
        public Document {
            blocks = List.copyOf(blocks);
        }
    }

    public record Block(int page, String location, String text) {
    }
}
