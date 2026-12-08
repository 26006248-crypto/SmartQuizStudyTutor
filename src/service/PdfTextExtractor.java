package service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import model.InvalidInputException;

/**
 * Reads the text of a PDF using only the JDK, with no external library.
 *
 * Supported: plain and FlateDecode (zip) streams, object streams (PDF 1.5+), page order from the
 * page tree, simple fonts (WinAnsi and /Differences glyph names) and Type0 fonts with a ToUnicode
 * map. This covers PDFs exported from Word, PowerPoint, Google Docs, LibreOffice and LaTeX.
 * Not supported: scanned PDFs (pages are only pictures, so there is no text) and encrypted PDFs.
 *
 * Like the rest of the project, records are kept in plain arrays with counters (no collections).
 */
public final class PdfTextExtractor {
    public static final int MAX_PDF_BYTES = 10 * 1024 * 1024;
    private static final int MAX_OBJECT_NUMBER = 1_000_000;
    private static final int MAX_PAGES = 2000;
    private static final int MAX_INFLATED_BYTES = 64 * 1024 * 1024;
    private static final Pattern OBJ = Pattern.compile("(\\d{1,7})\\s+(\\d{1,5})\\s+obj\\b");
    private static final Pattern REF = Pattern.compile("(\\d{1,7})\\s+\\d{1,5}\\s+R");

    /** Result of {@link #extract}. */
    public static final class Result {
        public final String text;
        public final int pages;
        public final boolean truncated;

        Result(String text, int pages, boolean truncated) {
            this.text = text;
            this.pages = pages;
            this.truncated = truncated;
        }
    }

    // ---- objects, indexed by object number
    private final String raw;                      // the file as ISO-8859-1, so one char is one byte
    private String[] objects = new String[256];    // object text (the dictionary for a stream object)
    private String[] rawStreams = new String[256]; // undecoded stream data
    private String[] decoded = new String[256];    // decoded stream data (cache)
    private boolean[] visited = new boolean[256];  // page-tree cycle guard
    private String trailer = "";

    // ---- fonts, cached by object number
    private int[] fontKeys = new int[16];
    private Font[] fontValues = new Font[16];
    private int fontCount;

    // ---- pages in reading order
    private int[] pageObjects = new int[64];
    private String[] pageResources = new String[64];
    private int pageCount;

    private PdfTextExtractor(byte[] pdf) {
        raw = new String(pdf, StandardCharsets.ISO_8859_1);
    }

    /**
     * Extracts the text of every page, in order.
     *
     * @param maxChars the text is cut at this length (at a line break where possible)
     * @throws InvalidInputException if the file is not a PDF, is encrypted, or has no readable text
     */
    public static Result extract(byte[] pdf, int maxChars) throws InvalidInputException {
        if (pdf == null || pdf.length == 0) throw new InvalidInputException("The PDF file is empty.");
        if (pdf.length > MAX_PDF_BYTES) throw new InvalidInputException("The PDF is larger than 10 MB.");
        PdfTextExtractor reader = new PdfTextExtractor(pdf);
        int header = reader.raw.indexOf("%PDF-");
        if (header < 0 || header > 1024) throw new InvalidInputException("This file is not a PDF.");
        String text;
        try {
            reader.readObjects();
            reader.readObjectStreams();
            reader.readTrailer();
            if (value(reader.trailer, "Encrypt") != null) {
                throw new InvalidInputException("This PDF is encrypted or password-protected, so its text cannot be read. "
                        + "Open it, copy the text and paste it into Lecture notes.");
            }
            reader.collectPages();
            text = reader.readAllPages();
        } catch (InvalidInputException known) {
            throw known;
        } catch (RuntimeException | StackOverflowError broken) {
            throw new InvalidInputException("This PDF could not be read. Open it, copy the text and paste it into Lecture notes.");
        }
        text = clean(text);
        if (countLettersAndDigits(text) < 20) {
            throw new InvalidInputException("No readable text was found in this PDF. It may be a scanned document "
                    + "(pages saved as pictures). Copy the text in by hand, or export the PDF again from Word or Google Docs.");
        }
        boolean truncated = false;
        if (text.length() > maxChars) {
            int cut = text.lastIndexOf('\n', maxChars);
            if (cut < maxChars / 2) cut = maxChars;
            text = text.substring(0, cut).trim();
            truncated = true;
        }
        return new Result(text, reader.pageCount, truncated);
    }

    // ================================================================== reading objects

    private void readObjects() {
        Matcher m = OBJ.matcher(raw);
        int pos = 0;
        int n = raw.length();
        while (pos < n && m.find(pos)) {
            int num = Integer.parseInt(m.group(1));
            int bodyStart = m.end();
            int endObj = raw.indexOf("endobj", bodyStart);
            if (endObj < 0) endObj = n;
            int streamWord = raw.indexOf("stream", bodyStart);
            if (streamWord >= 0 && streamWord < endObj && raw.substring(bodyStart, streamWord).trim().endsWith(">>")) {
                String dict = raw.substring(bodyStart, streamWord).trim();
                int dataStart = streamWord + 6;
                if (dataStart < n && raw.charAt(dataStart) == '\r') dataStart++;
                if (dataStart < n && raw.charAt(dataStart) == '\n') dataStart++;
                int dataEnd = -1;
                String length = value(dict, "Length");
                if (length != null && length.matches("\\d{1,9}")) {
                    long declared = Long.parseLong(length);
                    if (declared <= n - dataStart) {
                        int candidate = dataStart + (int) declared;
                        if (raw.startsWith("endstream", skipWhitespace(raw, candidate))) dataEnd = candidate;
                    }
                }
                if (dataEnd < 0) {
                    int end = raw.indexOf("endstream", dataStart);
                    dataEnd = end < 0 ? n : end;
                    if (dataEnd > dataStart && raw.charAt(dataEnd - 1) == '\n') dataEnd--;
                    if (dataEnd > dataStart && raw.charAt(dataEnd - 1) == '\r') dataEnd--;
                }
                store(num, dict, raw.substring(dataStart, dataEnd));
                int endStream = raw.indexOf("endstream", dataEnd);
                pos = endStream < 0 ? n : endStream + 9;
                if (value(dict, "Type") != null && value(dict, "Type").equals("/XRef")) trailer = dict;
            } else {
                store(num, raw.substring(bodyStart, endObj).trim(), null);
                pos = endObj + 6;
            }
        }
    }

    private void store(int num, String text, String stream) {
        if (num < 0 || num > MAX_OBJECT_NUMBER) return;
        if (num >= objects.length) {
            int size = Math.max(num + 1, objects.length * 2);
            objects = grow(objects, size);
            rawStreams = grow(rawStreams, size);
            decoded = grow(decoded, size);
            boolean[] v = new boolean[size];
            System.arraycopy(visited, 0, v, 0, visited.length);
            visited = v;
        }
        objects[num] = text;          // a later copy (incremental update) replaces an earlier one
        rawStreams[num] = stream;
        decoded[num] = null;
    }

    /** PDF 1.5+ files keep many small objects inside compressed "object streams". */
    private void readObjectStreams() {
        int total = objects.length;
        for (int num = 0; num < total; num++) {
            if (rawStreams[num] == null || !"/ObjStm".equals(value(objects[num], "Type"))) continue;
            String data = stream(num);
            int count = intValue(value(objects[num], "N"), 0);
            int first = intValue(value(objects[num], "First"), -1);
            if (data == null || first < 0 || first > data.length() || count <= 0) continue;
            String[] header = data.substring(0, first).trim().split("\\s+");
            for (int i = 0; i + 1 < header.length && i / 2 < count; i += 2) {
                int objNum = intValue(header[i], -1);
                int offset = intValue(header[i + 1], -1);
                int nextOffset = i + 3 < header.length ? intValue(header[i + 3], -1) : data.length() - first;
                if (objNum < 0 || offset < 0 || nextOffset < offset || first + nextOffset > data.length()) continue;
                if (objNum < objects.length && objects[objNum] != null) continue;
                store(objNum, data.substring(first + offset, first + nextOffset).trim(), null);
            }
        }
    }

    private void readTrailer() {
        int at = raw.lastIndexOf("trailer");
        while (at >= 0) {
            int dict = skipWhitespace(raw, at + 7);
            if (raw.startsWith("<<", dict)) {
                String classic = raw.substring(dict, skipValue(raw, dict));
                if (value(classic, "Root") != null || trailer.isEmpty()) trailer = classic;
                break;
            }
            at = raw.lastIndexOf("trailer", at - 1);
        }
    }

    // ================================================================== pages

    private void collectPages() {
        String root = resolve(value(trailer, "Root"));
        if (root == null) {
            for (int i = 0; i < objects.length && root == null; i++) {
                if ("/Catalog".equals(value(objects[i], "Type"))) root = objects[i];
            }
        }
        if (root != null) walkPageTree(value(root, "Pages"), null, 0);
        if (pageCount == 0) {      // damaged page tree: take every page object in file order
            for (int i = 0; i < objects.length && pageCount < MAX_PAGES; i++) {
                if ("/Page".equals(value(objects[i], "Type"))) addPage(i, value(objects[i], "Resources"));
            }
        }
    }

    private void walkPageTree(String ref, String inheritedResources, int depth) {
        if (ref == null || depth > 50 || pageCount >= MAX_PAGES) return;
        int num = refNumber(ref);
        if (num < 0 || num >= objects.length || objects[num] == null || visited[num]) return;
        visited[num] = true;
        String node = objects[num];
        String resources = value(node, "Resources");
        if (resources == null) resources = inheritedResources;
        String kids = value(node, "Kids");
        if (kids != null && !"/Page".equals(value(node, "Type"))) {
            String[] list = items(resolveText(kids));
            for (String kid : list) walkPageTree(kid, resources, depth + 1);
        } else {
            addPage(num, resources);
        }
    }

    private void addPage(int num, String resources) {
        if (pageCount == pageObjects.length) {
            int[] p = new int[pageCount * 2];
            System.arraycopy(pageObjects, 0, p, 0, pageCount);
            pageObjects = p;
            pageResources = grow(pageResources, pageCount * 2);
        }
        pageObjects[pageCount] = num;
        pageResources[pageCount] = resources;
        pageCount++;
    }

    private String readAllPages() {
        StringBuilder out = new StringBuilder();
        for (int p = 0; p < pageCount; p++) {
            String page = objects[pageObjects[p]];
            String contents = value(page, "Contents");
            if (contents == null) continue;
            StringBuilder content = new StringBuilder();
            int single = refNumber(contents);
            if (single >= 0 && single < rawStreams.length && rawStreams[single] != null) {
                content.append(stream(single));
            } else {
                for (String part : items(resolveText(contents))) {
                    String s = stream(refNumber(part));
                    if (s != null) content.append(s).append('\n');
                }
            }
            if (out.length() > 0) out.append("\n\n");
            new ContentReader(out, resolveText(pageResources[p])).run(content.toString(), 0);
        }
        return out.toString();
    }

    // ================================================================== content streams

    /** Walks a page's drawing instructions and writes the text it shows, with line and paragraph breaks. */
    private final class ContentReader {
        private final StringBuilder out;
        private String resources;
        private Font font;
        private double fontSize = 10;
        private double leading;
        private final double[] lineMatrix = { 1, 0, 0, 1, 0, 0 };
        private double lastY = Double.NaN;
        private double lastEndX = Double.NaN;  // where the previous piece of text ended on its line
        private double textX;                  // distance moved along the current line, in text units
        private boolean moved;
        private final Font[] savedFonts = new Font[32];
        private final double[] savedSizes = new double[32];
        private int saved;

        ContentReader(StringBuilder out, String resources) {
            this.out = out;
            this.resources = resources;
        }

        void run(String content, int depth) {
            Lexer lx = new Lexer(content);
            int[] types = new int[64];
            String[] texts = new String[64];
            int count = 0;
            String[] arrayTexts = new String[64];
            int[] arrayTypes = new int[64];
            int arrayCount = 0;
            while (lx.next()) {
                if (lx.type == Lexer.ARRAY_START) {         // only TJ uses arrays of strings and numbers
                    arrayCount = 0;
                    while (lx.next() && lx.type != Lexer.ARRAY_END) {
                        if (lx.type != Lexer.STRING && lx.type != Lexer.NUMBER) continue;
                        if (arrayCount == arrayTexts.length) {
                            arrayTexts = grow(arrayTexts, arrayCount * 2);
                            int[] t = new int[arrayCount * 2];
                            System.arraycopy(arrayTypes, 0, t, 0, arrayCount);
                            arrayTypes = t;
                        }
                        arrayTypes[arrayCount] = lx.type;
                        arrayTexts[arrayCount++] = lx.text;
                    }
                    if (count < types.length) { types[count] = Lexer.ARRAY_START; texts[count++] = ""; }
                    continue;
                }
                if (lx.type == Lexer.DICT_START) {           // marked-content properties: skip
                    int nesting = 1;
                    while (nesting > 0 && lx.next()) {
                        if (lx.type == Lexer.DICT_START) nesting++;
                        else if (lx.type == Lexer.DICT_END) nesting--;
                    }
                    if (count < types.length) { types[count] = Lexer.DICT_START; texts[count++] = ""; }
                    continue;
                }
                if (lx.type != Lexer.OPERATOR) {
                    if (count == types.length) count = 0;   // malformed stream: drop stale operands
                    types[count] = lx.type;
                    texts[count++] = lx.text;
                    continue;
                }
                operator(lx, lx.text, types, texts, count, arrayTypes, arrayTexts, arrayCount, depth);
                count = 0;
            }
        }

        private void operator(Lexer lx, String op, int[] types, String[] texts, int count,
                              int[] arrayTypes, String[] arrayTexts, int arrayCount, int depth) {
            switch (op) {
                case "BT":
                    setLine(1, 0, 0, 1, 0, 0);
                    break;
                case "Tf":
                    if (count >= 2) {
                        font = font(texts[count - 2]);
                        fontSize = Math.abs(number(texts[count - 1], fontSize));
                    }
                    break;
                case "TL":
                    if (count >= 1) leading = number(texts[count - 1], leading);
                    break;
                case "Tm":
                    if (count >= 6) {
                        setLine(number(texts[count - 6], 1), number(texts[count - 5], 0), number(texts[count - 4], 0),
                                number(texts[count - 3], 1), number(texts[count - 2], 0), number(texts[count - 1], 0));
                    }
                    break;
                case "Td":
                case "TD":
                    if (count >= 2) {
                        double ty = number(texts[count - 1], 0);
                        if (op.equals("TD")) leading = -ty;
                        translate(number(texts[count - 2], 0), ty);
                    }
                    break;
                case "T*":
                    translate(0, -leading);
                    break;
                case "Tj":
                    if (count >= 1 && types[count - 1] == Lexer.STRING) show(texts[count - 1]);
                    break;
                case "'":
                    translate(0, -leading);
                    if (count >= 1 && types[count - 1] == Lexer.STRING) show(texts[count - 1]);
                    break;
                case "\"":
                    translate(0, -leading);
                    if (count >= 1 && types[count - 1] == Lexer.STRING) show(texts[count - 1]);
                    break;
                case "TJ":
                    for (int i = 0; i < arrayCount; i++) {
                        if (arrayTypes[i] == Lexer.STRING) {
                            show(arrayTexts[i]);
                        } else {
                            double adjust = number(arrayTexts[i], 0);      // thousandths of the font size
                            textX -= adjust / 1000 * fontSize;
                            if (adjust != 0) moved = true;
                        }
                    }
                    break;
                case "q":
                    if (saved < savedFonts.length) {
                        savedFonts[saved] = font;
                        savedSizes[saved++] = fontSize;
                    }
                    break;
                case "Q":
                    if (saved > 0) {
                        font = savedFonts[--saved];
                        fontSize = savedSizes[saved];
                    }
                    break;
                case "Do":
                    if (count >= 1 && types[count - 1] == Lexer.NAME && depth < 4) drawForm(texts[count - 1], depth);
                    break;
                case "BI":
                    lx.skipInlineImage();
                    break;
                default:
                    break;
            }
        }

        private void setLine(double a, double b, double c, double d, double e, double f) {
            lineMatrix[0] = a; lineMatrix[1] = b; lineMatrix[2] = c;
            lineMatrix[3] = d; lineMatrix[4] = e; lineMatrix[5] = f;
            textX = 0;
            moved = true;
        }

        private void translate(double tx, double ty) {
            lineMatrix[4] += tx * lineMatrix[0] + ty * lineMatrix[2];
            lineMatrix[5] += tx * lineMatrix[1] + ty * lineMatrix[3];
            textX = 0;
            moved = true;
        }

        private void show(String bytes) {
            String text = decode(bytes, font);
            double xScale = Math.abs(lineMatrix[0]) > 0 ? Math.abs(lineMatrix[0]) : 1;
            double startX = lineMatrix[4] + textX * xScale;
            textX += advance(bytes, font) * fontSize;
            if (text.isEmpty()) return;
            double y = lineMatrix[5];
            double scale = Math.max(Math.abs(lineMatrix[3]), Math.abs(lineMatrix[1]));
            double height = fontSize * (scale > 0 ? scale : 1);
            if (height <= 0) height = 10;
            if (!Double.isNaN(lastY) && out.length() > 0) {
                double dy = Math.abs(y - lastY);
                if (dy > height * 0.6) {
                    if (dy > height * 1.8) endWith("\n\n");
                    else endWith("\n");
                } else if (moved && !Character.isWhitespace(out.charAt(out.length() - 1))
                        && !Character.isWhitespace(text.charAt(0))) {
                    // Programs often split a word into pieces (for kerning or a font change). Add a space
                    // only when there is a visible gap after the previous piece, or the text jumped back.
                    double em = fontSize * xScale;
                    double gap = Double.isNaN(lastEndX) ? em : startX - lastEndX;
                    if (gap > em * 0.2 || gap < -em * 0.5) out.append(' ');
                }
            }
            out.append(text);
            lastY = y;
            lastEndX = lineMatrix[4] + textX * xScale;
            moved = false;
        }

        private void endWith(String breaks) {
            int length = out.length();
            while (length > 0 && out.charAt(length - 1) == ' ') length--;
            out.setLength(length);
            if (breaks.length() == 2 && !endsWith(out, "\n\n")) out.append(endsWith(out, "\n") ? "\n" : "\n\n");
            else if (!endsWith(out, "\n")) out.append('\n');
        }

        private void drawForm(String name, int depth) {
            String xobjects = resolveText(value(resources, "XObject"));
            String ref = value(xobjects, name);
            int num = refNumber(ref);
            if (num < 0 || num >= objects.length || !"/Form".equals(value(objects[num], "Subtype"))) return;
            String content = stream(num);
            if (content == null) return;
            String outer = resources;
            String own = value(objects[num], "Resources");
            if (own != null) resources = resolveText(own);
            double[] keep = lineMatrix.clone();
            run(content, depth + 1);
            System.arraycopy(keep, 0, lineMatrix, 0, 6);
            resources = outer;
        }

        private Font font(String name) {
            String fonts = resolveText(value(resources, "Font"));
            String ref = value(fonts, name);
            if (ref == null) return null;
            int num = refNumber(ref);
            if (num < 0) return loadFont(ref);                     // font dictionary written in place
            for (int i = 0; i < fontCount; i++) if (fontKeys[i] == num) return fontValues[i];
            Font loaded = num < objects.length ? loadFont(objects[num]) : null;
            if (fontCount == fontKeys.length) {
                int[] k = new int[fontCount * 2];
                System.arraycopy(fontKeys, 0, k, 0, fontCount);
                fontKeys = k;
                Font[] v = new Font[fontCount * 2];
                System.arraycopy(fontValues, 0, v, 0, fontCount);
                fontValues = v;
            }
            fontKeys[fontCount] = num;
            fontValues[fontCount++] = loaded;
            return loaded;
        }
    }

    // ================================================================== fonts

    private static final class Font {
        boolean twoByte;
        String[] unicode;      // from the ToUnicode map, indexed by character code
        String[] differences;  // from /Encoding /Differences, indexed by character code
        double[] widths;       // glyph widths in thousandths of the font size, indexed by character code
        double defaultWidth = 500;
    }

    /** Width of the shown bytes in units of the font size (used to find gaps between words). */
    private static double advance(String bytes, Font f) {
        double total = 0;
        int step = f != null && f.twoByte ? 2 : 1;
        for (int i = 0; i + step <= bytes.length(); i += step) {
            int code = step == 2 ? ((bytes.charAt(i) & 0xFF) << 8) | (bytes.charAt(i + 1) & 0xFF) : bytes.charAt(i) & 0xFF;
            double w = f != null && f.widths != null && code < f.widths.length ? f.widths[code] : 0;
            total += (w > 0 ? w : (f != null ? f.defaultWidth : 500)) / 1000;
        }
        return total;
    }

    private Font loadFont(String dict) {
        if (dict == null) return null;
        Font f = new Font();
        f.twoByte = "/Type0".equals(value(dict, "Subtype"));
        String widths = value(dict, "Widths");
        if (widths != null) {
            String[] list = items(resolveText(widths));
            int first = intValue(resolveText(value(dict, "FirstChar")), 0);
            f.widths = new double[256];
            for (int i = 0; i < list.length && first + i < 256; i++) {
                if (first + i >= 0) f.widths[first + i] = number(resolveText(list[i]), 0);
            }
        }
        if (f.twoByte) {
            f.defaultWidth = 1000;
            String[] descendants = items(resolveText(value(dict, "DescendantFonts")));
            if (descendants.length > 0) {
                String cid = resolveText(descendants[0]);
                f.defaultWidth = number(resolveText(value(cid, "DW")), 1000);
                String w = value(cid, "W");
                if (w != null) f.widths = cidWidths(items(resolveText(w)));
            }
        }
        String toUnicode = value(dict, "ToUnicode");
        int cmap = refNumber(toUnicode);
        if (cmap >= 0) {
            String data = stream(cmap);
            if (data != null) f.unicode = parseCMap(data);
        }
        String encoding = resolveText(value(dict, "Encoding"));
        String differences = value(encoding, "Differences");
        if (differences != null) f.differences = parseDifferences(resolveText(differences));
        return f;
    }

    /** CID font widths: "first [w1 w2 ...]" or "first last w". */
    private static double[] cidWidths(String[] list) {
        double[] widths = new double[65536];
        int i = 0;
        while (i + 1 < list.length) {
            int first = intValue(list[i], -1);
            if (first < 0) { i++; continue; }
            if (list[i + 1].startsWith("[")) {
                String[] values = items(list[i + 1]);
                for (int k = 0; k < values.length && first + k < widths.length; k++) widths[first + k] = number(values[k], 0);
                i += 2;
            } else if (i + 2 < list.length) {
                int last = Math.min(intValue(list[i + 1], -1), widths.length - 1);
                double w = number(list[i + 2], 0);
                for (int c = first; c <= last; c++) widths[c] = w;
                i += 3;
            } else {
                break;
            }
        }
        return widths;
    }

    private static String[] parseCMap(String data) {
        String[] map = new String[65536];
        Lexer lx = new Lexer(data);
        int mode = 0;   // 1 = inside bfchar, 2 = inside bfrange
        while (lx.next()) {
            if (lx.type == Lexer.OPERATOR) {
                if (lx.text.equals("beginbfchar")) mode = 1;
                else if (lx.text.equals("beginbfrange")) mode = 2;
                else if (lx.text.startsWith("end")) mode = 0;
                continue;
            }
            if (mode == 1 && lx.type == Lexer.STRING) {
                int code = code(lx.text);
                if (!lx.next() || lx.type != Lexer.STRING) continue;
                if (code >= 0 && code < map.length) map[code] = utf16(lx.text);
            } else if (mode == 2 && lx.type == Lexer.STRING) {
                int low = code(lx.text);
                if (!lx.next() || lx.type != Lexer.STRING) continue;
                int high = Math.min(code(lx.text), map.length - 1);
                if (!lx.next()) break;
                if (lx.type == Lexer.STRING) {
                    String base = lx.text;
                    for (int c = low; c >= 0 && c <= high; c++) map[c] = utf16(offsetLastByte(base, c - low));
                } else if (lx.type == Lexer.ARRAY_START) {
                    int c = low;
                    while (lx.next() && lx.type != Lexer.ARRAY_END) {
                        if (lx.type == Lexer.STRING && c >= 0 && c <= high) map[c] = utf16(lx.text);
                        c++;
                    }
                }
            }
        }
        return map;
    }

    private static String offsetLastByte(String bytes, int offset) {
        if (bytes.isEmpty() || offset == 0) return bytes;
        int last = bytes.length() - 1;
        int value = (last > 0 ? (bytes.charAt(last - 1) << 8) : 0) + bytes.charAt(last) + offset;
        if (last > 0) {
            return bytes.substring(0, last - 1) + (char) ((value >> 8) & 0xFF) + (char) (value & 0xFF);
        }
        return String.valueOf((char) (value & 0xFF));
    }

    private static int code(String bytes) {
        if (bytes.isEmpty() || bytes.length() > 2) return -1;
        int code = 0;
        for (int i = 0; i < bytes.length(); i++) code = (code << 8) | (bytes.charAt(i) & 0xFF);
        return code;
    }

    private static String utf16(String bytes) {
        if (bytes.length() == 1) return String.valueOf(bytes.charAt(0));
        return new String(bytes.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_16BE);
    }

    private static String[] parseDifferences(String array) {
        String[] map = new String[256];
        Lexer lx = new Lexer(array);
        int code = 0;
        while (lx.next()) {
            if (lx.type == Lexer.NUMBER) code = (int) number(lx.text, 0);
            else if (lx.type == Lexer.NAME) {
                if (code >= 0 && code < 256) map[code] = glyph(lx.text);
                code++;
            }
        }
        return map;
    }

    private static final String[] GLYPH_NAMES = {
        "space", "exclam", "quotedbl", "numbersign", "dollar", "percent", "ampersand", "quotesingle", "quoteright",
        "parenleft", "parenright", "asterisk", "plus", "comma", "hyphen", "period", "slash", "zero", "one", "two",
        "three", "four", "five", "six", "seven", "eight", "nine", "colon", "semicolon", "less", "equal", "greater",
        "question", "at", "bracketleft", "backslash", "bracketright", "asciicircum", "underscore", "grave",
        "quoteleft", "braceleft", "bar", "braceright", "asciitilde", "bullet", "endash", "emdash", "quotedblleft",
        "quotedblright", "quotesinglbase", "quotedblbase", "ellipsis", "fi", "fl", "ff", "ffi", "ffl", "minus",
        "multiply", "divide", "degree", "copyright", "registered", "trademark", "section", "paragraph", "dagger",
        "periodcentered", "nbspace", "arrowright", "arrowleft", "lessequal", "greaterequal", "notequal",
        "plusminus", "dotlessi", "Euro",
    };
    private static final String[] GLYPH_TEXT = {
        " ", "!", "\"", "#", "$", "%", "&", "'", "’",
        "(", ")", "*", "+", ",", "-", ".", "/", "0", "1", "2",
        "3", "4", "5", "6", "7", "8", "9", ":", ";", "<", "=", ">",
        "?", "@", "[", "\\", "]", "^", "_", "`",
        "‘", "{", "|", "}", "~", "•", "–", "—", "“",
        "”", "‚", "„", "…", "fi", "fl", "ff", "ffi", "ffl", "−",
        "×", "÷", "°", "©", "®", "™", "§", "¶", "†",
        "·", " ", "→", "←", "≤", "≥", "≠",
        "±", "i", "€",
    };

    private static String glyph(String name) {
        if (name.length() == 1) return name;
        for (int i = 0; i < GLYPH_NAMES.length; i++) if (GLYPH_NAMES[i].equals(name)) return GLYPH_TEXT[i];
        if (name.matches("uni[0-9A-Fa-f]{4}")) return String.valueOf((char) Integer.parseInt(name.substring(3), 16));
        if (name.matches("u[0-9A-Fa-f]{4,6}")) {
            int cp = Integer.parseInt(name.substring(1), 16);
            if (Character.isValidCodePoint(cp)) return new String(Character.toChars(cp));
        }
        return null;
    }

    /** Windows-1252 characters for codes 0x80-0x9F (0 = unused). Other single-byte codes are Latin-1. */
    private static final int[] WIN_ANSI = {
        0x20AC, 0, 0x201A, 0x0192, 0x201E, 0x2026, 0x2020, 0x2021, 0x02C6, 0x2030, 0x0160, 0x2039, 0x0152, 0, 0x017D, 0,
        0, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2013, 0x2014, 0x02DC, 0x2122, 0x0161, 0x203A, 0x0153, 0, 0x017E, 0x0178,
    };

    private static String decode(String bytes, Font f) {
        StringBuilder sb = new StringBuilder(bytes.length());
        if (f != null && f.twoByte) {
            if (f.unicode == null) return "";        // glyph numbers without a map cannot be turned into text
            for (int i = 0; i + 1 < bytes.length(); i += 2) {
                String u = f.unicode[((bytes.charAt(i) & 0xFF) << 8) | (bytes.charAt(i + 1) & 0xFF)];
                if (u != null) sb.append(u);
            }
            return sb.toString();
        }
        for (int i = 0; i < bytes.length(); i++) {
            int code = bytes.charAt(i) & 0xFF;
            String u = f != null && f.unicode != null ? f.unicode[code] : null;
            if (u == null && f != null && f.differences != null) u = f.differences[code];
            if (u != null) sb.append(u);
            else if (code >= 0x80 && code <= 0x9F) { if (WIN_ANSI[code - 0x80] != 0) sb.append((char) WIN_ANSI[code - 0x80]); }
            else if (code >= 32 || code == 9) sb.append((char) code);
        }
        return sb.toString();
    }

    // ================================================================== streams

    private String stream(int num) {
        if (num < 0 || num >= rawStreams.length || rawStreams[num] == null) return null;
        if (decoded[num] != null) return decoded[num];
        String data = rawStreams[num];
        String filter = value(objects[num], "Filter");
        if (filter != null) {
            String[] names = filter.replaceAll("[\\[\\]\\s]", "").split("/");
            for (String name : names) {
                if (name.isEmpty() || data == null) continue;
                switch (name) {
                    case "FlateDecode": case "Fl": data = inflate(data); break;
                    case "ASCIIHexDecode": case "AHx": data = hexBytes(data); break;
                    case "ASCII85Decode": case "A85": data = ascii85(data); break;
                    default: data = null;            // images and other filters hold no text
                }
            }
        }
        decoded[num] = data == null ? "" : data;
        return decoded[num];
    }

    private static String inflate(String data) {
        byte[] input = data.getBytes(StandardCharsets.ISO_8859_1);
        String result = inflate(input, false);
        return result != null ? result : inflate(input, true);
    }

    private static String inflate(byte[] input, boolean raw) {
        Inflater inflater = new Inflater(raw);
        try {
            inflater.setInput(input);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, input.length * 3));
            byte[] buffer = new byte[16384];
            int idle = 0;
            while (!inflater.finished() && out.size() < MAX_INFLATED_BYTES) {
                int k;
                try {
                    k = inflater.inflate(buffer);
                } catch (DataFormatException bad) {
                    break;                            // keep what was decoded before the damage
                }
                if (k == 0 && (inflater.needsInput() || inflater.needsDictionary() || ++idle > 3)) break;
                out.write(buffer, 0, k);
            }
            if (out.size() == 0) return null;
            return out.toString(StandardCharsets.ISO_8859_1);
        } finally {
            inflater.end();
        }
    }

    private static String hexBytes(String hex) {
        StringBuilder out = new StringBuilder(hex.length() / 2 + 1);
        int high = -1;
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            if (c == '>') break;
            int d = Character.digit(c, 16);
            if (d < 0) continue;
            if (high < 0) high = d;
            else { out.append((char) (high * 16 + d)); high = -1; }
        }
        if (high >= 0) out.append((char) (high * 16));
        return out.toString();
    }

    private static String ascii85(String data) {
        StringBuilder out = new StringBuilder();
        long group = 0;
        int count = 0;
        int start = data.startsWith("<~") ? 2 : 0;
        for (int i = start; i < data.length(); i++) {
            char c = data.charAt(i);
            if (c == '~') break;
            if (c == 'z' && count == 0) { out.append("\0\0\0\0"); continue; }
            if (c < '!' || c > 'u') continue;
            group = group * 85 + (c - '!');
            if (++count == 5) {
                for (int s = 24; s >= 0; s -= 8) out.append((char) ((group >> s) & 0xFF));
                group = 0;
                count = 0;
            }
        }
        if (count > 1) {
            for (int k = count; k < 5; k++) group = group * 85 + 84;
            for (int s = 24, k = 0; k < count - 1; s -= 8, k++) out.append((char) ((group >> s) & 0xFF));
        }
        return out.toString();
    }

    // ================================================================== small PDF syntax helpers

    /** The raw text of /key's value in a dictionary "<< ... >>" (top level only), or null. */
    static String value(String dict, String key) {
        if (dict == null) return null;
        int i = dict.indexOf("<<");
        if (i < 0) return null;
        i += 2;
        int n = dict.length();
        while (i < n) {
            i = skipWhitespace(dict, i);
            if (i >= n || dict.startsWith(">>", i)) return null;
            if (dict.charAt(i) != '/') {
                i = Math.max(i + 1, skipValue(dict, i));
                continue;
            }
            int nameEnd = nameEnd(dict, i + 1);
            String name = dict.substring(i + 1, nameEnd);
            int valueStart = skipWhitespace(dict, nameEnd);
            if (valueStart < n && dict.startsWith(">>", valueStart)) return null;
            int valueEnd = Math.max(valueStart + 1, skipValue(dict, valueStart));
            if (name.equals(key)) return dict.substring(valueStart, Math.min(valueEnd, n)).trim();
            i = valueEnd;
        }
        return null;
    }

    /** The object a reference "12 0 R" points to, or the text itself when it is not a reference. */
    private String resolve(String valueText) {
        if (valueText == null) return null;
        int num = refNumber(valueText);
        if (num < 0) return valueText;
        return num < objects.length ? objects[num] : null;
    }

    private String resolveText(String valueText) {
        String r = resolve(valueText);
        return r == null ? "" : r;
    }

    private static int refNumber(String valueText) {
        if (valueText == null) return -1;
        Matcher m = REF.matcher(valueText.trim());
        return m.matches() ? Integer.parseInt(m.group(1)) : -1;
    }

    /** The values of an array "[ ... ]" (or the single value when it is not an array). */
    private static String[] items(String array) {
        String s = array.trim();
        if (s.isEmpty()) return new String[0];
        if (!s.startsWith("[")) return new String[] { s };
        String[] found = new String[8];
        int count = 0;
        int i = 1;
        while (true) {
            i = skipWhitespace(s, i);
            if (i >= s.length() || s.charAt(i) == ']') break;
            int end = Math.max(i + 1, skipValue(s, i));
            if (count == found.length) found = grow(found, count * 2);
            found[count++] = s.substring(i, Math.min(end, s.length())).trim();
            i = end;
        }
        String[] result = new String[count];
        System.arraycopy(found, 0, result, 0, count);
        return result;
    }

    /** Index just after the value that starts at i (dictionary, array, string, name, number or reference). */
    private static int skipValue(String s, int i) {
        int n = s.length();
        if (i >= n) return n;
        char c = s.charAt(i);
        if (s.startsWith("<<", i) || c == '[') {
            int depth = 0;
            int j = i;
            while (j < n) {
                char d = s.charAt(j);
                if (d == '(') { j = skipString(s, j); continue; }
                if (s.startsWith("<<", j)) { depth++; j += 2; continue; }
                if (s.startsWith(">>", j)) { depth--; j += 2; if (depth == 0) return j; continue; }
                if (d == '<') { int e = s.indexOf('>', j); j = e < 0 ? n : e + 1; continue; }
                if (d == '[') depth++;
                else if (d == ']') { depth--; if (depth == 0) return j + 1; }
                j++;
            }
            return n;
        }
        if (c == '(') return skipString(s, i);
        if (c == '<') { int e = s.indexOf('>', i); return e < 0 ? n : e + 1; }
        if (c == '/') return nameEnd(s, i + 1);
        int end = tokenEnd(s, i);
        if (end == i) return i + 1;
        // "12 0 R" is a single value
        int j = skipWhitespace(s, end);
        int generationEnd = tokenEnd(s, j);
        if (generationEnd > j && s.substring(j, generationEnd).matches("\\d+") && s.substring(i, end).matches("\\d+")) {
            int k = skipWhitespace(s, generationEnd);
            if (k < n && s.charAt(k) == 'R' && (k + 1 >= n || isWhitespace(s.charAt(k + 1)) || isDelimiter(s.charAt(k + 1)))) {
                return k + 1;
            }
        }
        return end;
    }

    private static int skipString(String s, int i) {
        int depth = 0;
        for (int j = i; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '\\') j++;
            else if (c == '(') depth++;
            else if (c == ')' && --depth == 0) return j + 1;
        }
        return s.length();
    }

    private static int tokenEnd(String s, int i) {
        while (i < s.length() && !isWhitespace(s.charAt(i)) && !isDelimiter(s.charAt(i))) i++;
        return i;
    }

    private static int nameEnd(String s, int i) {
        return tokenEnd(s, i);
    }

    private static int skipWhitespace(String s, int i) {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (isWhitespace(c)) i++;
            else if (c == '%') { while (i < s.length() && s.charAt(i) != '\n' && s.charAt(i) != '\r') i++; }
            else break;
        }
        return i;
    }

    private static boolean isWhitespace(char c) {
        return c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\f' || c == 0;
    }

    private static boolean isDelimiter(char c) {
        return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}'
                || c == '/' || c == '%';
    }

    private static int intValue(String text, int fallback) {
        if (text == null || !text.trim().matches("-?\\d{1,9}")) return fallback;
        return Integer.parseInt(text.trim());
    }

    private static double number(String text, double fallback) {
        try {
            return Double.parseDouble(text);
        } catch (RuntimeException notNumber) {
            return fallback;
        }
    }

    private static String[] grow(String[] array, int size) {
        String[] bigger = new String[size];
        System.arraycopy(array, 0, bigger, 0, Math.min(array.length, size));
        return bigger;
    }

    private static boolean endsWith(StringBuilder sb, String suffix) {
        int start = sb.length() - suffix.length();
        return start >= 0 && sb.indexOf(suffix, start) == start;
    }

    // ================================================================== tidy the text

    private static String clean(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case 'ﬀ': sb.append("ff"); continue;
                case 'ﬁ': sb.append("fi"); continue;
                case 'ﬂ': sb.append("fl"); continue;
                case 'ﬃ': sb.append("ffi"); continue;
                case 'ﬄ': sb.append("ffl"); continue;
                case '­': case '​': case '﻿': continue;
                case '\r': sb.append('\n'); continue;
                default: break;
            }
            if (c == '\t' || c == ' ' || (c >= ' ' && c <= ' ')) sb.append(' ');
            else if (c >= '' && c <= '') sb.append('•');   // symbol-font bullets
            else if (c == '\n' || !Character.isISOControl(c)) sb.append(c);
        }
        String[] lines = sb.toString().split("\n", -1);
        StringBuilder out = new StringBuilder(sb.length());
        int blank = 0;
        for (String line : lines) {
            String tidy = line.replaceAll(" {2,}", " ").trim();
            if (tidy.isEmpty()) {
                blank++;
                continue;
            }
            if (out.length() > 0) out.append(blank > 0 ? "\n\n" : "\n");
            out.append(tidy);
            blank = 0;
        }
        return out.toString();
    }

    private static int countLettersAndDigits(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) if (Character.isLetterOrDigit(text.charAt(i))) count++;
        return count;
    }

    // ================================================================== tokenizer

    /** Splits PDF content (or a CMap) into numbers, names, strings, brackets and operators. */
    private static final class Lexer {
        static final int NUMBER = 1, NAME = 2, STRING = 3, ARRAY_START = 4, ARRAY_END = 5,
                DICT_START = 6, DICT_END = 7, OPERATOR = 8;
        private final String s;
        private int i;
        int type;
        String text;

        Lexer(String s) { this.s = s; }

        boolean next() {
            int n = s.length();
            i = skipWhitespace(s, i);
            if (i >= n) return false;
            char c = s.charAt(i);
            text = "";
            if (c == '(') { type = STRING; text = literal(); return true; }
            if (c == '<') {
                if (i + 1 < n && s.charAt(i + 1) == '<') { i += 2; type = DICT_START; return true; }
                int e = s.indexOf('>', i);
                if (e < 0) e = n;
                text = hexBytes(s.substring(i + 1, e));
                i = e + 1;
                type = STRING;
                return true;
            }
            if (c == '>') {
                if (i + 1 < n && s.charAt(i + 1) == '>') { i += 2; type = DICT_END; return true; }
                i++; type = OPERATOR; text = ">"; return true;
            }
            if (c == '[') { i++; type = ARRAY_START; return true; }
            if (c == ']') { i++; type = ARRAY_END; return true; }
            if (c == '{' || c == '}' || c == ')') { i++; type = OPERATOR; text = String.valueOf(c); return true; }
            if (c == '/') {
                int e = nameEnd(s, i + 1);
                text = decodeName(s.substring(i + 1, e));
                i = e;
                type = NAME;
                return true;
            }
            int e = tokenEnd(s, i);
            if (e == i) e = i + 1;
            text = s.substring(i, e);
            i = e;
            type = text.matches("[+-]?(\\d+\\.?\\d*|\\.\\d+)") ? NUMBER : OPERATOR;
            return true;
        }

        /** Inline images (BI ... ID data EI) hold binary data that must not be read as text. */
        void skipInlineImage() {
            while (next()) {
                if (type == OPERATOR && text.equals("ID")) break;
            }
            int n = s.length();
            int j = i + 1;
            while (j < n) {
                int e = s.indexOf("EI", j);
                if (e < 0) { i = n; return; }
                boolean before = e > 0 && isWhitespace(s.charAt(e - 1));
                boolean after = e + 2 >= n || isWhitespace(s.charAt(e + 2));
                if (before && after) { i = e + 2; return; }
                j = e + 2;
            }
            i = n;
        }

        private String literal() {
            StringBuilder out = new StringBuilder();
            int depth = 0;
            int n = s.length();
            while (i < n) {
                char c = s.charAt(i++);
                if (c == '(') { if (depth++ > 0) out.append(c); continue; }
                if (c == ')') { if (--depth == 0) break; out.append(c); continue; }
                if (c != '\\') { out.append(c); continue; }
                if (i >= n) break;
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case '\r': if (i < n && s.charAt(i) == '\n') i++; break;   // line continuation
                    case '\n': break;
                    default:
                        if (e >= '0' && e <= '7') {
                            int value = e - '0';
                            for (int k = 0; k < 2 && i < n && s.charAt(i) >= '0' && s.charAt(i) <= '7'; k++) {
                                value = value * 8 + (s.charAt(i++) - '0');
                            }
                            out.append((char) (value & 0xFF));
                        } else {
                            out.append(e);
                        }
                }
            }
            return out.toString();
        }

        private static String decodeName(String name) {
            if (name.indexOf('#') < 0) return name;
            StringBuilder out = new StringBuilder();
            for (int k = 0; k < name.length(); k++) {
                char c = name.charAt(k);
                if (c == '#' && k + 2 < name.length()) {
                    int hi = Character.digit(name.charAt(k + 1), 16);
                    int lo = Character.digit(name.charAt(k + 2), 16);
                    if (hi >= 0 && lo >= 0) { out.append((char) (hi * 16 + lo)); k += 2; continue; }
                }
                out.append(c);
            }
            return out.toString();
        }
    }
}
