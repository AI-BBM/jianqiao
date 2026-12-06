package cn.aibbm.jianqiao;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class DocxParser {
    private static final int MAX_XML_BYTES = 12 * 1024 * 1024;
    private static final int MAX_MEDIA_TOTAL_BYTES = 20 * 1024 * 1024;
    private static final int MAX_SINGLE_IMAGE_BYTES = 8 * 1024 * 1024;

    public interface ParserFactory {
        XmlPullParser newParser() throws Exception;
    }

    public static final int TYPE_HEADING = 1;
    public static final int TYPE_PARAGRAPH = 2;
    public static final int TYPE_LIST_ITEM = 3;
    public static final int TYPE_TABLE = 4;
    public static final int TYPE_IMAGE = 5;

    public static final class Block {
        public final int type;
        public String text = "";
        public int headingLevel = 0;
        public int listLevel = 0;
        public boolean bold = false;
        public final List<List<String>> tableRows = new ArrayList<>();
        public String mediaPath = "";
        public byte[] imageBytes;

        public Block(int type) {
            this.type = type;
        }
    }

    public static final class DocxDocument {
        public final List<Block> blocks = new ArrayList<>();
    }

    private DocxParser() {}

    public static DocxDocument parse(File docxFile) throws Exception {
        try (FileInputStream fis = new FileInputStream(docxFile)) {
            return parse(fis, Xml::newPullParser);
        }
    }

    public static DocxDocument parse(InputStream zipInput, ParserFactory parserFactory) throws Exception {
        byte[] docXmlBytes = null;
        byte[] relsXmlBytes = null;
        Map<String, byte[]> mediaMap = new HashMap<>();
        int mediaTotal = 0;

        try (ZipInputStream zis = new ZipInputStream(zipInput)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                String name = normalizeZipPath(entry.getName());
                if ("word/document.xml".equalsIgnoreCase(name)) {
                    docXmlBytes = readEntryLimited(zis, MAX_XML_BYTES);
                } else if ("word/_rels/document.xml.rels".equalsIgnoreCase(name)) {
                    relsXmlBytes = readEntryLimited(zis, MAX_XML_BYTES);
                } else if (name.toLowerCase(Locale.ROOT).startsWith("word/media/")) {
                    if (mediaTotal < MAX_MEDIA_TOTAL_BYTES) {
                        int remaining = Math.min(MAX_SINGLE_IMAGE_BYTES, MAX_MEDIA_TOTAL_BYTES - mediaTotal);
                        byte[] img = readEntryLimited(zis, remaining);
                        if (img != null && img.length > 0) {
                            mediaMap.put(name.toLowerCase(Locale.ROOT), img);
                            mediaTotal += img.length;
                        }
                    }
                }
                zis.closeEntry();
            }
        }

        if (docXmlBytes == null || docXmlBytes.length == 0) {
            throw new IOException("word/document.xml not found in DOCX archive");
        }

        Map<String, String> relTargets = new HashMap<>();
        if (relsXmlBytes != null && relsXmlBytes.length > 0) {
            parseRelationships(relsXmlBytes, parserFactory, relTargets);
        }

        DocxDocument doc = new DocxDocument();
        parseDocumentXml(docXmlBytes, parserFactory, relTargets, mediaMap, doc);
        return doc;
    }

    private static void parseRelationships(byte[] relsBytes, ParserFactory factory, Map<String, String> out) throws Exception {
        XmlPullParser p = factory.newParser();
        p.setInput(new ByteArrayInputStream(relsBytes), "UTF-8");
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && "Relationship".equals(localName(p.getName()))) {
                String id = attrByLocalName(p, "Id");
                String target = attrByLocalName(p, "Target");
                if (!id.isEmpty() && !target.isEmpty()) {
                    String resolved = resolveWordTarget(target);
                    out.put(id, resolved);
                }
            }
            ev = p.next();
        }
    }

    private static void parseDocumentXml(
            byte[] docBytes,
            ParserFactory factory,
            Map<String, String> relTargets,
            Map<String, byte[]> mediaMap,
            DocxDocument out
    ) throws Exception {
        XmlPullParser p = factory.newParser();
        p.setInput(new ByteArrayInputStream(docBytes), "UTF-8");

        boolean inParagraph = false;
        boolean inText = false;
        boolean inParagraphProps = false;
        boolean inRunProps = false;
        boolean inNumPr = false;
        int headingLevel = 0;
        boolean isListItem = false;
        int listLevel = 0;
        boolean hasAnyBold = false;
        boolean hasNonBoldText = false;
        boolean currentRunBold = false;
        StringBuilder paraBuf = new StringBuilder();
        List<String> paraImageRids = new ArrayList<>();

        int tableDepth = 0;
        Block currentTable = null;
        List<String> currentRow = null;
        StringBuilder currentCellBuf = null;

        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String tag = localName(p.getName());
                if ("tbl".equals(tag)) {
                    tableDepth++;
                    if (tableDepth == 1) {
                        currentTable = new Block(TYPE_TABLE);
                    }
                } else if ("tr".equals(tag) && tableDepth == 1 && currentTable != null) {
                    currentRow = new ArrayList<>();
                } else if ("tc".equals(tag) && tableDepth == 1 && currentRow != null) {
                    currentCellBuf = new StringBuilder();
                } else if ("p".equals(tag)) {
                    if (tableDepth == 0) {
                        inParagraph = true;
                        inText = false;
                        inParagraphProps = false;
                        inRunProps = false;
                        inNumPr = false;
                        headingLevel = 0;
                        isListItem = false;
                        listLevel = 0;
                        hasAnyBold = false;
                        hasNonBoldText = false;
                        currentRunBold = false;
                        paraBuf.setLength(0);
                        paraImageRids.clear();
                    } else if (currentCellBuf != null && currentCellBuf.length() > 0) {
                        currentCellBuf.append('\n');
                    }
                } else if ("pPr".equals(tag) && inParagraph) {
                    inParagraphProps = true;
                } else if ("pStyle".equals(tag) && inParagraphProps) {
                    String val = attrByLocalName(p, "val");
                    headingLevel = detectHeadingLevel(val);
                } else if ("numPr".equals(tag) && inParagraphProps) {
                    inNumPr = true;
                    isListItem = true;
                } else if ("ilvl".equals(tag) && inNumPr) {
                    String val = attrByLocalName(p, "val");
                    try {
                        listLevel = Math.max(0, Integer.parseInt(val));
                    } catch (Exception ignored) {}
                } else if ("r".equals(tag) && inParagraph) {
                    currentRunBold = false;
                } else if ("rPr".equals(tag) && inParagraph) {
                    inRunProps = true;
                } else if ("b".equals(tag) && inRunProps) {
                    String val = attrByLocalName(p, "val");
                    if (!"0".equals(val) && !"false".equalsIgnoreCase(val)) {
                        currentRunBold = true;
                    }
                } else if ("t".equals(tag)) {
                    inText = true;
                } else if ("br".equals(tag) || "cr".equals(tag)) {
                    if (tableDepth > 0 && currentCellBuf != null) {
                        currentCellBuf.append('\n');
                    } else if (inParagraph) {
                        paraBuf.append('\n');
                    }
                } else if ("tab".equals(tag)) {
                    if (tableDepth > 0 && currentCellBuf != null) {
                        currentCellBuf.append("  ");
                    } else if (inParagraph) {
                        paraBuf.append("    ");
                    }
                } else if ("blip".equals(tag)) {
                    String rId = attrByLocalName(p, "embed");
                    if (rId.isEmpty()) rId = attrByLocalName(p, "link");
                    if (!rId.isEmpty() && tableDepth == 0) {
                        paraImageRids.add(rId);
                    }
                } else if ("imagedata".equals(tag)) {
                    String rId = attrByLocalName(p, "id");
                    if (!rId.isEmpty() && tableDepth == 0) {
                        paraImageRids.add(rId);
                    }
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (inText) {
                    String txt = p.getText();
                    if (txt != null) {
                        if (tableDepth > 0 && currentCellBuf != null) {
                            currentCellBuf.append(txt);
                        } else if (inParagraph) {
                            paraBuf.append(txt);
                            if (!txt.trim().isEmpty()) {
                                if (currentRunBold) hasAnyBold = true;
                                else hasNonBoldText = true;
                            }
                        }
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String tag = localName(p.getName());
                if ("t".equals(tag)) {
                    inText = false;
                } else if ("rPr".equals(tag)) {
                    inRunProps = false;
                } else if ("numPr".equals(tag)) {
                    inNumPr = false;
                } else if ("pPr".equals(tag)) {
                    inParagraphProps = false;
                } else if ("p".equals(tag) && tableDepth == 0 && inParagraph) {
                    inParagraph = false;
                    String content = paraBuf.toString().trim();
                    if (!content.isEmpty()) {
                        Block b;
                        if (headingLevel > 0) {
                            b = new Block(TYPE_HEADING);
                            b.headingLevel = headingLevel;
                            b.bold = true;
                        } else if (isListItem) {
                            b = new Block(TYPE_LIST_ITEM);
                            b.listLevel = listLevel;
                            b.bold = hasAnyBold && !hasNonBoldText;
                        } else {
                            b = new Block(TYPE_PARAGRAPH);
                            b.bold = hasAnyBold && !hasNonBoldText;
                        }
                        b.text = content;
                        out.blocks.add(b);
                    }
                    for (String rId : paraImageRids) {
                        String path = relTargets.get(rId);
                        if (path != null) {
                            byte[] img = mediaMap.get(path.toLowerCase(Locale.ROOT));
                            if (img != null && img.length > 0) {
                                Block imgBlock = new Block(TYPE_IMAGE);
                                imgBlock.mediaPath = path;
                                imgBlock.imageBytes = img;
                                out.blocks.add(imgBlock);
                            }
                        }
                    }
                    paraImageRids.clear();
                } else if ("tc".equals(tag) && tableDepth == 1 && currentRow != null && currentCellBuf != null) {
                    currentRow.add(currentCellBuf.toString().trim());
                    currentCellBuf = null;
                } else if ("tr".equals(tag) && tableDepth == 1 && currentTable != null && currentRow != null) {
                    if (!currentRow.isEmpty()) {
                        currentTable.tableRows.add(currentRow);
                    }
                    currentRow = null;
                } else if ("tbl".equals(tag)) {
                    if (tableDepth == 1 && currentTable != null && !currentTable.tableRows.isEmpty()) {
                        out.blocks.add(currentTable);
                    }
                    if (tableDepth > 0) tableDepth--;
                    if (tableDepth == 0) {
                        currentTable = null;
                        currentRow = null;
                        currentCellBuf = null;
                    }
                }
            }
            ev = p.next();
        }
    }

    private static int detectHeadingLevel(String styleVal) {
        if (styleVal == null) return 0;
        String s = styleVal.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return 0;
        if ("title".equals(s)) return 1;
        if ("subtitle".equals(s)) return 2;
        if (s.startsWith("heading")) {
            String rest = s.substring(7).trim();
            return parseLevelNumber(rest, 1);
        }
        if (s.startsWith("标题")) {
            String rest = s.substring(2).trim();
            return parseLevelNumber(rest, 1);
        }
        if (s.length() == 1 && s.charAt(0) >= '1' && s.charAt(0) <= '6') {
            return s.charAt(0) - '0';
        }
        return 0;
    }

    private static int parseLevelNumber(String numStr, int fallback) {
        try {
            int n = Integer.parseInt(numStr);
            if (n >= 1 && n <= 6) return n;
        } catch (Exception ignored) {}
        return fallback;
    }

    private static String localName(String raw) {
        if (raw == null) return "";
        int idx = raw.indexOf(':');
        return idx >= 0 ? raw.substring(idx + 1) : raw;
    }

    private static String attrByLocalName(XmlPullParser p, String wantedLocal) {
        int count = p.getAttributeCount();
        for (int i = 0; i < count; i++) {
            String name = localName(p.getAttributeName(i));
            if (wantedLocal.equals(name)) {
                String v = p.getAttributeValue(i);
                return v != null ? v.trim() : "";
            }
        }
        return "";
    }

    private static String normalizeZipPath(String raw) {
        if (raw == null) return "";
        String s = raw.replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        return s;
    }

    private static String resolveWordTarget(String target) {
        String s = normalizeZipPath(target);
        if (s.startsWith("../")) {
            return normalizeZipPath(s.substring(3));
        }
        if (s.startsWith("word/")) {
            return s;
        }
        return "word/" + s;
    }

    private static byte[] readEntryLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            if (total + n > maxBytes) {
                bos.write(buf, 0, Math.max(0, maxBytes - total));
                break;
            }
            bos.write(buf, 0, n);
            total += n;
        }
        return bos.toByteArray();
    }
}
