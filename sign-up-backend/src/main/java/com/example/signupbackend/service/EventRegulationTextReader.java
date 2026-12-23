package com.example.signupbackend.service;

import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.EventRegulationStorageService.RegulationFileType;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.ScratchFile;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.Range;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class EventRegulationTextReader {
    private static final int MAX_PAGES = 60;
    private static final int MAX_ZIP_ENTRIES = 500;
    private static final int MAX_INFLATED_BYTES = 24 * 1024 * 1024;
    private static final int MAX_XML_BYTES = 2 * 1024 * 1024;
    private static final int MAX_TEXT_LENGTH = 160_000;
    private static final int MAX_BLOCKS = 1_200;
    private static final long PDF_CACHE_MEMORY = 4L * 1024 * 1024;
    private static final long PDF_CACHE_TOTAL = 32L * 1024 * 1024;
    private static final String MAIN_XML = "word/document.xml";
    private static final Set<String> WORD_NAMESPACES = Set.of(
            "http://schemas.openxmlformats.org/wordprocessingml/2006/main",
            "http://purl.oclc.org/ooxml/wordprocessingml/main"
    );

    private EventRegulationTextReader() {}

    static List<Block> extract(byte[] contents, RegulationFileType type) throws IOException {
        return switch (type) {
            case PDF -> readPdf(contents);
            case DOCX -> readDocx(contents);
            case DOC -> readDoc(contents);
        };
    }

    // Read the main story only. Never invoke Office, macros or linked resources.
    private static List<Block> readDoc(byte[] contents) throws IOException {
        try (HWPFDocument doc = new HWPFDocument(new ByteArrayInputStream(contents))) {
            Range body = doc.getRange();
            if (body.getEndOffset() - body.getStartOffset() > MAX_TEXT_LENGTH
                    || body.numParagraphs() > MAX_BLOCKS) throw new ExtractionLimit();
            List<Block> blocks = new ArrayList<>();
            for (int i = 0; i < body.numParagraphs(); i++) {
                String text = Range.stripFields(body.getParagraph(i).text())
                        .replace('\u0007', ' ').replaceAll("[\\p{Cc}&&[^\\n\\t]]", " ");
                addBlock(blocks, "第 " + (i + 1) + " 段", text);
            }
            return blocks;
        }
    }

    private static List<Block> readPdf(byte[] contents) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(contents, "", null, null,
                () -> new ScratchFile(MemoryUsageSetting.setupMixed(PDF_CACHE_MEMORY, PDF_CACHE_TOTAL)))) {
            if (pdf.isEncrypted() && !pdf.getCurrentAccessPermission().canExtractContent()) {
                throw new UnsupportedStructure();
            }
            int pages = pdf.getNumberOfPages();
            if (pages > MAX_PAGES) throw new ExtractionLimit();
            List<Block> blocks = new ArrayList<>();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setLineSeparator("\n");
            int remainingText = MAX_TEXT_LENGTH;
            for (int page = 1; page <= pages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                BoundedTextWriter writer = new BoundedTextWriter(remainingText);
                stripper.writeText(pdf, writer);
                String text = writer.text.toString().strip();
                if (text.isEmpty() || text.matches("(?s)[\\s\\p{Punct}\\d第页共]+")) throw new MissingPage(page);
                remainingText -= writer.text.length();
                blocks.add(new Block(page, "第 " + page + " 页", text));
            }
            return blocks;
        }
    }

    private static List<Block> readDocx(byte[] contents) throws IOException {
        Element root = wordDocument(contents);
        String namespace = root.getNamespaceURI();
        if (namespace == null || !WORD_NAMESPACES.contains(namespace) || !"document".equals(root.getLocalName())) {
            throw new IOException("Invalid Word document");
        }
        for (String unresolved : List.of("altChunk", "subDoc", "footnoteReference", "endnoteReference",
                "ins", "del", "moveFrom", "moveTo")) {
            if (root.getElementsByTagNameNS(namespace, unresolved).getLength() > 0) throw new UnsupportedStructure();
        }
        Element body = children(root, namespace, "body").stream().findFirst()
                .orElseThrow(() -> new IOException("Missing Word document body"));
        List<Block> blocks = new ArrayList<>();
        var boxes = textBoxes(root, body, namespace);
        int paragraphs = 0;
        int tables = 0;
        for (Element element : children(body, namespace, null)) {
            switch (element.getLocalName()) {
                case "p" -> {
                    String location = "第 " + ++paragraphs + " 段";
                    addBlock(blocks, location, paragraphText(element, namespace));
                    int index = 0;
                    for (String text : boxes.getOrDefault(element, List.of()))
                        addBlock(blocks, location + "文本框 " + ++index, text);
                }
                case "tbl" -> appendTable(blocks, element, namespace, ++tables);
                case "sdt", "customXml" -> throw new UnsupportedStructure();
                default -> { }
            }
        }
        if (blocks.stream().mapToInt(block -> block.text().length()).sum() > MAX_TEXT_LENGTH) {
            throw new ExtractionLimit();
        }
        return blocks;
    }

    private record BoxGroup(Element anchor, Element container) {}

    // DrawingML and VML may represent the same box in Choice and Fallback.
    // Compare the complete branches so repeated boxes within one branch are preserved.
    private static Map<Element, List<String>> textBoxes(Element root, Element body, String ns) throws IOException {
        var result = new HashMap<Element, List<String>>();
        var alternatives = new LinkedHashMap<BoxGroup, Map<Element, List<String>>>();
        var nodes = root.getElementsByTagNameNS(ns, "txbxContent");
        if (nodes.getLength() > MAX_BLOCKS) throw new ExtractionLimit();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element box = (Element) nodes.item(i);
            var paragraphs = children(box, ns, null);
            if (paragraphs.stream().anyMatch(e -> !"p".equals(e.getLocalName())))
                throw new UnsupportedStructure("文本框内含复杂结构，请将表格移至正文。");
            String text = String.join("\n", paragraphs.stream().map(p -> paragraphText(p, ns)).toList()).strip();
            Element branch = box, group = box, anchor = box;
            while (anchor.getParentNode() instanceof Element parent && parent != body) {
                if ("http://schemas.openxmlformats.org/markup-compatibility/2006".equals(parent.getNamespaceURI())
                        && "AlternateContent".equals(parent.getLocalName())) {
                    branch = anchor;
                    group = parent;
                }
                anchor = parent;
            }
            if (anchor.getParentNode() != body || !ns.equals(anchor.getNamespaceURI()) || !"p".equals(anchor.getLocalName()))
                throw new UnsupportedStructure("请将文本框移至正文段落，或另存为文字版 PDF。");
            alternatives.computeIfAbsent(new BoxGroup(anchor, group), ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(branch, ignored -> new ArrayList<>()).add(text);
        }
        for (var entry : alternatives.entrySet()) {
            var variants = entry.getValue().values();
            var content = variants.iterator().next();
            if (!variants.stream().allMatch(content::equals))
                throw new UnsupportedStructure("文本框的兼容版本内容不一致，请核对后另存为文字版 PDF。");
            result.computeIfAbsent(entry.getKey().anchor(), ignored -> new ArrayList<>()).addAll(content);
        }
        return result;
    }

    private record Column(int start, int width) {}

    private static Element property(Element parent, String ns, String container, String name) {
        return children(parent, ns, container).stream().flatMap(p -> children(p, ns, name).stream())
                .findFirst().orElse(null);
    }

    private static int gridValue(Element element, String ns, int fallback) throws IOException {
        if (element == null) return fallback;
        String value = element.getAttributeNS(ns, "val");
        if (!value.matches("[0-9]{1,4}") || Integer.parseInt(value) < fallback) throw new UnsupportedStructure();
        return Integer.parseInt(value);
    }

    private static void appendTable(List<Block> blocks, Element table, String ns, int tableNumber) throws IOException {
        if (table.getElementsByTagNameNS(ns, "tbl").getLength() > 0
                || table.getElementsByTagNameNS(ns, "sdt").getLength() > 0
                || table.getElementsByTagNameNS(ns, "hMerge").getLength() > 0) throw new UnsupportedStructure();
        int rowNumber = 0;
        int remaining = MAX_TEXT_LENGTH;
        Map<Column, String> previous = Map.of();
        for (Element row : children(table, ns, "tr")) {
            var continued = new HashMap<Column, String>();
            int column = gridValue(property(row, ns, "trPr", "gridBefore"), ns, 0);
            List<String> cells = new ArrayList<>();
            for (Element cell : children(row, ns, "tc")) {
                int width = gridValue(property(cell, ns, "tcPr", "gridSpan"), ns, 1);
                var key = new Column(column, width);
                column += width;
                String text = String.join("\n", children(cell, ns, "p").stream()
                        .map(p -> paragraphText(p, ns)).toList()).strip();
                Element merge = property(cell, ns, "tcPr", "vMerge");
                if (merge != null) {
                    String mode = merge.getAttributeNS(ns, "val");
                    if (mode.isEmpty() || mode.equals("continue")) {
                        String origin = previous.get(key);
                        if (origin == null || (!text.isEmpty() && !origin.equals(text)))
                            throw new UnsupportedStructure("纵向合并单元格缺少对应首行或内容冲突，请拆分后核对。");
                        text = origin;
                    } else if (!mode.equals("restart")) throw new UnsupportedStructure();
                    continued.put(key, text);
                }
                // Charge expanded copies before joining. A small XML file can repeat a large cell many times.
                remaining -= text.length() + 1;
                if (remaining < 0) throw new ExtractionLimit();
                cells.add(text);
            }
            previous = continued;
            addBlock(blocks, "第 " + tableNumber + " 个表格第 " + ++rowNumber + " 行", String.join("\t", cells));
        }
    }

    private static void addBlock(List<Block> blocks, String location, String text) throws ExtractionLimit {
        if (text.isBlank()) return;
        if (blocks.size() >= MAX_BLOCKS) throw new ExtractionLimit();
        blocks.add(new Block(0, location, text.strip()));
    }

    private static String paragraphText(Element paragraph, String namespace) {
        StringBuilder text = new StringBuilder();
        appendText(text, paragraph, namespace);
        return text.toString();
    }

    private static void appendText(StringBuilder text, Element parent, String namespace) {
        for (Element element : children(parent, namespace, null)) {
            switch (element.getLocalName()) {
                case "t" -> text.append(element.getTextContent());
                case "tab" -> text.append('\t');
                case "br", "cr" -> text.append('\n');
                case "r", "hyperlink", "smartTag", "fldSimple", "sdt", "sdtContent", "customXml" ->
                        appendText(text, element, namespace);
                default -> { }
            }
        }
    }

    private static List<Element> children(Element parent, String namespace, String name) {
        List<Element> children = new ArrayList<>();
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && namespace.equals(element.getNamespaceURI())
                    && (name == null || name.equals(element.getLocalName()))) {
                children.add(element);
            }
        }
        return children;
    }

    private static Element wordDocument(byte[] contents) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxElementDepth", 64);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            return builder.parse(new ByteArrayInputStream(readWordXml(contents))).getDocumentElement();
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Invalid Word document XML", e);
        }
    }

    private static byte[] readWordXml(byte[] contents) throws IOException {
        byte[] mainXml = null;
        boolean hasContentTypes = false;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(contents))) {
            byte[] buffer = new byte[8192];
            int count = 0;
            int remaining = MAX_INFLATED_BYTES;
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (++count > MAX_ZIP_ENTRIES) throw new ExtractionLimit();
                if (MAIN_XML.equals(entry.getName())) {
                    if (mainXml != null) throw new IOException("Duplicate Word document XML");
                    mainXml = zip.readNBytes(MAX_XML_BYTES + 1);
                    if (mainXml.length > MAX_XML_BYTES) throw new ExtractionLimit();
                    remaining -= mainXml.length;
                } else {
                    hasContentTypes |= "[Content_Types].xml".equals(entry.getName());
                    int read;
                    while ((read = zip.read(buffer)) != -1) {
                        remaining -= read;
                        if (remaining < 0) throw new ExtractionLimit();
                    }
                }
                if (remaining < 0) throw new ExtractionLimit();
            }
        }
        if (mainXml == null || !hasContentTypes) throw new IOException("Missing required Word document XML");
        return mainXml;
    }

    static final class ExtractionLimit extends IOException {}
    static final class MissingPage extends IOException {
        MissingPage(int page) {
            super("第 " + page + " 页没有可读取的正文。请检查扫描件或空白页，转成文字版再上传。");
        }
    }
    static final class UnsupportedStructure extends IOException {
        UnsupportedStructure() { super("文档含无法可靠读取的结构，请另存为文字版 PDF 或简化表格。"); }
        UnsupportedStructure(String message) { super(message); }
    }

    private static final class BoundedTextWriter extends Writer {
        private final int maximumLength;
        private final StringBuilder text = new StringBuilder();

        private BoundedTextWriter(int maximumLength) {
            this.maximumLength = maximumLength;
        }

        @Override
        public void write(char[] buffer, int offset, int length) throws IOException {
            if (length > maximumLength - text.length()) throw new ExtractionLimit();
            text.append(buffer, offset, length);
        }

        @Override public void flush() {}
        @Override public void close() {}
    }
}
