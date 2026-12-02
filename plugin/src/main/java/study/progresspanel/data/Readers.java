package study.progresspanel.data;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** One reader per format. Mirrors prototype/progress_data/loaders.py. */
public final class Readers {
    private Readers() {}

    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern PREFIX = Pattern.compile("^([^:`]{2,30}):\\s");
    private static final Pattern SEPARATOR_CELL = Pattern.compile(":?-{2,}:?");
    private static final Pattern PIPE = Pattern.compile("(?<!\\\\)\\|");
    private static final String SPOT = "\u00b7";

    // ---------- shared helpers ----------

    static Map<String, Integer> fieldMap(List<String> headers) {
        Map<String, Integer> mapping = new LinkedHashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            String name = headers.get(index).strip().toLowerCase(Locale.ROOT);
            for (Contract.Field field : Contract.FIELDS.values()) {
                if (field.aliases().contains(name) && !mapping.containsKey(field.name())) {
                    mapping.put(field.name(), index);
                }
            }
        }
        return mapping;
    }

    static boolean hasRequired(Map<String, Integer> fields) {
        for (Contract.Field field : Contract.FIELDS.values()) {
            if (field.required() && !fields.containsKey(field.name())) {
                return false;
            }
        }
        return true;
    }

    static String clean(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Double number) {
            if (number == Math.rint(number) && Math.abs(number) < 1e15) {
                return Long.toString(number.longValue());
            }
            return number.toString();
        }
        return value.toString().strip();
    }

    static ProgressRecord makeRecord(Map<String, Object> values, String section, String source, String defaultSubject) {
        String resultRaw = clean(values.get("result"));
        if (resultRaw.isEmpty()) {
            return null;
        }
        String date = clean(values.get("date"));
        if (!DATE.matcher(date).matches()) {
            date = "";
        }
        String question = clean(values.get("question"));
        String subject = clean(values.get("subject"));
        if (subject.isEmpty()) {
            subject = defaultSubject == null ? "" : defaultSubject;
            if (subject.isEmpty() && !question.isEmpty()) {
                Matcher match = PREFIX.matcher(question);
                if (match.find()) {
                    subject = match.group(1).strip();
                }
            }
        }
        return new ProgressRecord(subject.isEmpty() ? "(no subject)" : subject, section, clean(values.get("id")), date,
                question, resultRaw, Contract.normalizeResult(resultRaw), clean(values.get("answer")),
                clean(values.get("missing")), source, Contract.normalizeLevel(clean(values.get("level"))));
    }

    private static Map<String, Object> pick(Map<String, Integer> fields, List<?> cells) {
        Map<String, Object> values = new HashMap<>();
        for (Map.Entry<String, Integer> entry : fields.entrySet()) {
            if (entry.getValue() < cells.size()) {
                values.put(entry.getKey(), cells.get(entry.getValue()));
            }
        }
        return values;
    }

    private static String stem(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String readUtf8(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    // ---------- Markdown ----------

    static List<String> splitRow(String line) {
        String text = line.strip();
        if (text.startsWith("|")) {
            text = text.substring(1);
        }
        if (text.endsWith("|")) {
            text = text.substring(0, text.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        for (String cell : PIPE.split(text, -1)) {
            cells.add(cell.replace("\\|", "|").strip());
        }
        return cells;
    }

    private static boolean isSeparator(List<String> cells) {
        boolean any = false;
        for (String cell : cells) {
            if (!cell.isEmpty()) {
                any = true;
                if (!SEPARATOR_CELL.matcher(cell.replace(" ", "")).matches()) {
                    return false;
                }
            }
        }
        return any;
    }

    /** One markdown table: the heading above it, its header cells and its body rows. */
    record Table(String section, List<String> headers, List<List<String>> rows) {}

    static List<Table> markdownTables(List<String> lines) {
        List<Table> tables = new ArrayList<>();
        String section = "";
        int i = 0;
        while (i < lines.size()) {
            String line = lines.get(i);
            if (line.startsWith("#")) {
                section = line.replaceFirst("^#+", "").strip();
            } else if (line.stripLeading().startsWith("|") && i + 1 < lines.size()
                    && lines.get(i + 1).stripLeading().startsWith("|")) {
                List<String> headers = splitRow(line);
                if (isSeparator(splitRow(lines.get(i + 1)))) {
                    i += 2;
                    List<List<String>> rows = new ArrayList<>();
                    while (i < lines.size() && lines.get(i).stripLeading().startsWith("|")) {
                        rows.add(splitRow(lines.get(i)));
                        i++;
                    }
                    tables.add(new Table(section, headers, rows));
                    continue;
                }
            }
            i++;
        }
        return tables;
    }

    public static List<ProgressRecord> markdown(Path path) throws IOException {
        List<ProgressRecord> records = new ArrayList<>();
        for (Table table : markdownTables(readUtf8(path).lines().toList())) {
            Map<String, Integer> fields = fieldMap(table.headers());
            if (!hasRequired(fields)) {
                continue;
            }
            String section = table.section();
            String subject = section.contains(SPOT) ? section.substring(section.indexOf(SPOT) + 1).strip() : "";
            for (List<String> cells : table.rows()) {
                ProgressRecord record = makeRecord(pick(fields, cells), section, path.toString(), subject);
                if (record != null) {
                    records.add(record);
                }
            }
        }
        return records;
    }

    // ---------- level files ----------

    /**
     * A level file maps a question ID to its difficulty, so answers that carry no level of their own can be placed
     * without rewriting the file that holds them. It is a table with an id column and a level column and NO result
     * column (a table with a result column is a list of answers, never a level file). Unknown level words are
     * ignored, not guessed.
     */
    private static void collectLevels(Map<String, Integer> fields, List<List<String>> rows, Map<String, String> into) {
        if (hasRequired(fields) || !fields.containsKey("id") || !fields.containsKey("level")) {
            return;
        }
        for (List<String> cells : rows) {
            Map<String, Object> values = pick(fields, cells);
            String id = clean(values.get("id"));
            String level = Contract.normalizeLevel(clean(values.get("level")));
            if (!id.isEmpty() && !level.isEmpty()) {
                into.put(id, level);
            }
        }
    }

    public static Map<String, String> markdownLevels(Path path) throws IOException {
        Map<String, String> levels = new LinkedHashMap<>();
        for (Table table : markdownTables(readUtf8(path).lines().toList())) {
            collectLevels(fieldMap(table.headers()), table.rows(), levels);
        }
        return levels;
    }

    private static Map<String, String> delimitedLevels(Path path, char delimiter) throws IOException {
        Map<String, String> levels = new LinkedHashMap<>();
        List<List<String>> rows = parseDelimited(readUtf8(path), delimiter);
        if (!rows.isEmpty()) {
            collectLevels(fieldMap(rows.get(0)), rows.subList(1, rows.size()), levels);
        }
        return levels;
    }

    public static Map<String, String> csvLevels(Path path) throws IOException {
        return delimitedLevels(path, ',');
    }

    public static Map<String, String> tsvLevels(Path path) throws IOException {
        return delimitedLevels(path, '\t');
    }

    // ---------- CSV and TSV ----------

    static List<List<String>> parseDelimited(String text, char delimiter) {
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        boolean started = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"' && cell.length() == 0) {
                quoted = true;
                started = true;
            } else if (c == delimiter) {
                row.add(cell.toString());
                cell.setLength(0);
                started = true;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                if (started || cell.length() > 0 || !row.isEmpty()) {
                    row.add(cell.toString());
                }
                rows.add(row);
                row = new ArrayList<>();
                cell.setLength(0);
                started = false;
            } else {
                cell.append(c);
                started = true;
            }
        }
        if (started || cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    private static List<ProgressRecord> delimited(Path path, char delimiter) throws IOException {
        List<ProgressRecord> records = new ArrayList<>();
        List<List<String>> rows = parseDelimited(readUtf8(path), delimiter);
        if (rows.isEmpty()) {
            return records;
        }
        Map<String, Integer> fields = fieldMap(rows.get(0));
        if (!hasRequired(fields)) {
            return records;
        }
        for (List<String> cells : rows.subList(1, rows.size())) {
            ProgressRecord record = makeRecord(pick(fields, cells), stem(path), path.toString(), "");
            if (record != null) {
                records.add(record);
            }
        }
        return records;
    }

    public static List<ProgressRecord> csv(Path path) throws IOException {
        return delimited(path, ',');
    }

    public static List<ProgressRecord> tsv(Path path) throws IOException {
        return delimited(path, '\t');
    }

    // ---------- JSON and JSON Lines ----------

    @SuppressWarnings("unchecked")
    private static List<ProgressRecord> fromJsonItems(List<?> items, String source, String section, String defaultSubject) {
        List<ProgressRecord> records = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> lowered = new HashMap<>();
            for (Map.Entry<String, Object> entry : ((Map<String, Object>) raw).entrySet()) {
                lowered.put(entry.getKey().strip().toLowerCase(Locale.ROOT), entry.getValue());
            }
            Map<String, Object> values = new HashMap<>();
            for (Contract.Field field : Contract.FIELDS.values()) {
                for (String name : field.aliases()) {
                    if (lowered.containsKey(name)) {
                        values.put(field.name(), lowered.get(name));
                        break;
                    }
                }
            }
            ProgressRecord record = makeRecord(values, section, source, defaultSubject);
            if (record != null) {
                records.add(record);
            }
        }
        return records;
    }

    public static List<ProgressRecord> json(Path path) throws IOException {
        Object data = MiniJson.parse(readUtf8(path));
        String source = path.toString();
        String section = stem(path);
        if (data instanceof List<?> list) {
            return fromJsonItems(list, source, section, "");
        }
        if (data instanceof Map<?, ?> map) {
            for (String key : new String[]{"records", "items", "data"}) {
                if (map.get(key) instanceof List<?> list) {
                    return fromJsonItems(list, source, section, "");
                }
            }
            List<ProgressRecord> records = new ArrayList<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getValue() instanceof List<?> list) {
                    records.addAll(fromJsonItems(list, source, section, entry.getKey().toString()));
                }
            }
            return records;
        }
        return List.of();
    }

    public static List<ProgressRecord> jsonLines(Path path) throws IOException {
        List<Object> items = new ArrayList<>();
        for (String line : readUtf8(path).lines().toList()) {
            if (!line.isBlank()) {
                items.add(MiniJson.parse(line));
            }
        }
        return fromJsonItems(items, path.toString(), stem(path), "");
    }

    // ---------- Excel (.xlsx), JDK classes only ----------

    private static final String NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String NS_PKG = "http://schemas.openxmlformats.org/package/2006/relationships";

    private static Document xml(ZipFile zip, String name) throws Exception {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            throw new IOException("missing " + name);
        }
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        try (InputStream in = zip.getInputStream(entry)) {
            return factory.newDocumentBuilder().parse(in);
        }
    }

    private static String allText(Element element) {
        StringBuilder out = new StringBuilder();
        NodeList texts = element.getElementsByTagNameNS(NS_MAIN, "t");
        for (int i = 0; i < texts.getLength(); i++) {
            out.append(texts.item(i).getTextContent());
        }
        return out.toString();
    }

    private static int columnIndex(String ref) {
        int number = 0;
        for (char ch : ref.toCharArray()) {
            if (ch < 'A' || ch > 'Z') {
                break;
            }
            number = number * 26 + (ch - 'A' + 1);
        }
        return number - 1;
    }

    private static boolean isExcelSerial(Object value) {
        return value instanceof Double d && d >= 30000 && d <= 80000;
    }

    public static List<ProgressRecord> xlsx(Path path) throws Exception {
        List<ProgressRecord> records = new ArrayList<>();
        try (ZipFile zip = new ZipFile(path.toFile())) {
            List<String> shared = new ArrayList<>();
            if (zip.getEntry("xl/sharedStrings.xml") != null) {
                NodeList items = xml(zip, "xl/sharedStrings.xml").getDocumentElement().getElementsByTagNameNS(NS_MAIN, "si");
                for (int i = 0; i < items.getLength(); i++) {
                    shared.add(allText((Element) items.item(i)));
                }
            }
            Document workbook = xml(zip, "xl/workbook.xml");
            Map<String, String> targets = new HashMap<>();
            NodeList rels = xml(zip, "xl/_rels/workbook.xml.rels").getElementsByTagNameNS(NS_PKG, "Relationship");
            for (int i = 0; i < rels.getLength(); i++) {
                Element rel = (Element) rels.item(i);
                targets.put(rel.getAttribute("Id"), rel.getAttribute("Target"));
            }
            NodeList sheets = workbook.getElementsByTagNameNS(NS_MAIN, "sheet");
            for (int s = 0; s < sheets.getLength(); s++) {
                Element sheet = (Element) sheets.item(s);
                String target = targets.get(sheet.getAttributeNS(NS_REL, "id"));
                if (target == null) {
                    continue;
                }
                target = target.replaceFirst("^/", "");
                String name = target.startsWith("xl/") ? target : "xl/" + target;
                List<Map<Integer, Object>> rows = new ArrayList<>();
                NodeList rowNodes = xml(zip, name).getElementsByTagNameNS(NS_MAIN, "row");
                for (int r = 0; r < rowNodes.getLength(); r++) {
                    Map<Integer, Object> cells = new HashMap<>();
                    for (Node node = rowNodes.item(r).getFirstChild(); node != null; node = node.getNextSibling()) {
                        if (!(node instanceof Element c) || !"c".equals(c.getLocalName())) {
                            continue;
                        }
                        String kind = c.getAttribute("t");
                        NodeList vs = c.getElementsByTagNameNS(NS_MAIN, "v");
                        Object value;
                        if ("inlineStr".equals(kind)) {
                            value = allText(c);
                        } else if (vs.getLength() == 0) {
                            continue;
                        } else if ("s".equals(kind)) {
                            value = shared.get(Integer.parseInt(vs.item(0).getTextContent().strip()));
                        } else if ("str".equals(kind) || "e".equals(kind) || "b".equals(kind)) {
                            value = vs.item(0).getTextContent();
                        } else {
                            value = Double.parseDouble(vs.item(0).getTextContent());
                        }
                        cells.put(columnIndex(c.getAttribute("r")), value);
                    }
                    rows.add(cells);
                }
                int width = 0;
                for (Map<Integer, Object> cells : rows) {
                    for (int key : cells.keySet()) {
                        width = Math.max(width, key + 1);
                    }
                }
                if (rows.isEmpty() || width == 0) {
                    continue;
                }
                List<List<Object>> table = new ArrayList<>();
                for (Map<Integer, Object> cells : rows) {
                    List<Object> line = new ArrayList<>();
                    for (int k = 0; k < width; k++) {
                        line.add(cells.getOrDefault(k, ""));
                    }
                    table.add(line);
                }
                List<String> headers = new ArrayList<>();
                for (Object h : table.get(0)) {
                    headers.add(h.toString());
                }
                Map<String, Integer> fields = fieldMap(headers);
                if (!hasRequired(fields)) {
                    continue;
                }
                for (List<Object> cells : table.subList(1, table.size())) {
                    Map<String, Object> values = pick(fields, cells);
                    if (isExcelSerial(values.get("date"))) {
                        values.put("date", LocalDate.of(1899, 12, 30).plusDays(((Double) values.get("date")).longValue()));
                    }
                    ProgressRecord record = makeRecord(values, sheet.getAttribute("name"), path.toString(), "");
                    if (record != null) {
                        records.add(record);
                    }
                }
            }
        }
        return records;
    }

    // ---------- Unknown files: try each reader in turn ----------

    public static final long SNIFF_MAX_BYTES = 5_000_000;

    private interface Reader {
        List<ProgressRecord> read(Path path) throws Exception;
    }

    public static List<ProgressRecord> sniff(Path path) throws IOException {
        if (Files.size(path) > SNIFF_MAX_BYTES) {
            return List.of();
        }
        try {
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Files.readAllBytes(path)));
        } catch (CharacterCodingException e) {
            return List.of(); // binary file: not ours
        }
        Reader[] readers = {Readers::json, Readers::jsonLines, Readers::markdown, Readers::tsv, Readers::csv};
        for (Reader reader : readers) {
            try {
                List<ProgressRecord> found = reader.read(path);
                if (!found.isEmpty()) {
                    return found;
                }
            } catch (Exception ignored) {
                // try the next reader
            }
        }
        return List.of();
    }
}
