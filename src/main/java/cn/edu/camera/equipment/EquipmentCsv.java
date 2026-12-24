package cn.edu.camera.equipment;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 器材目录 CSV：表头为基础字段 + 007 参数列，导入导出共用同一份列顺序。
 * 文件使用 UTF-8 + BOM，Excel 直接打开中文不乱码。
 */
public final class EquipmentCsv {
    static final List<String> BASE_HEADER = List.of(
            "asset_code", "name", "brand", "category", "model_code", "status", "notes");
    private static final String BOM = "\uFEFF";

    private EquipmentCsv() {
    }

    /** 一行数据及其在文件中的行号，用来在跳过时指出具体位置。 */
    public record Row(int lineNumber, Map<String, String> values) {
        public String get(String key) {
            return values.getOrDefault(key, "");
        }
    }

    public record CsvFile(List<String> header, List<Row> rows) {
    }

    /** 基础列在前，参数列按类别定义首次出现的顺序追加。 */
    public static List<String> header(List<SpecDefinition> definitions) {
        List<String> header = new ArrayList<>(BASE_HEADER);
        for (SpecDefinition definition : definitions) {
            if (!header.contains(definition.key())) {
                header.add(definition.key());
            }
        }
        return List.copyOf(header);
    }

    public static String toCsv(List<Equipment> items,
                               Map<Long, Map<String, String>> specsByEquipment,
                               List<String> header) {
        StringBuilder out = new StringBuilder();
        appendRow(out, header);
        for (Equipment item : items) {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("asset_code", item.assetCode());
            values.put("name", item.name());
            values.put("brand", item.brand());
            values.put("category", item.category());
            values.put("model_code", item.modelCode());
            values.put("status", item.status().name());
            values.put("notes", item.notes());
            Map<String, String> specs = specsByEquipment.getOrDefault(item.id(), Map.of());
            List<String> row = new ArrayList<>(header.size());
            for (String key : header) {
                row.add(values.containsKey(key) ? values.get(key) : specs.getOrDefault(key, ""));
            }
            appendRow(out, row);
        }
        return out.toString();
    }

    /** 导出当前筛选结果；没有数据时也会写出表头，方便核对列名。 */
    public static void write(Path file, List<Equipment> items,
                             Map<Long, Map<String, String>> specsByEquipment,
                             List<String> header) throws IOException {
        Files.writeString(file, BOM + toCsv(items, specsByEquipment, header), StandardCharsets.UTF_8);
    }

    /** 模板只写表头，避免示例数据被误导入。 */
    public static void writeTemplate(Path file, List<String> header) throws IOException {
        StringBuilder out = new StringBuilder();
        appendRow(out, header);
        Files.writeString(file, BOM + out, StandardCharsets.UTF_8);
    }

    private static final Charset GB18030 = Charset.forName("GB18030");

    public static CsvFile read(Path file) throws IOException {
        String text = decode(Files.readAllBytes(file));
        List<List<String>> rows = parse(text);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("CSV 文件是空的，请先按模板填写表头和数据。");
        }
        List<String> header = rows.get(0).stream()
                .map(value -> value.strip().toLowerCase(Locale.ROOT))
                .toList();
        List<String> missing = BASE_HEADER.stream().filter(key -> !header.contains(key)).toList();
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("CSV 缺少必需列：" + String.join("、", missing)
                    + "。请使用“下载模板”得到的表头。");
        }

        List<Row> data = new ArrayList<>();
        for (int index = 1; index < rows.size(); index++) {
            List<String> cells = rows.get(index);
            if (cells.stream().allMatch(cell -> cell == null || cell.isBlank())) {
                continue;
            }
            Map<String, String> values = new LinkedHashMap<>();
            for (int column = 0; column < header.size(); column++) {
                values.put(header.get(column), column < cells.size() ? cells.get(column) : "");
            }
            data.add(new Row(index + 1, values));
        }
        return new CsvFile(header, data);
    }

    /**
     * 解码导入文件：带 BOM 的按 UTF-8 处理；无 BOM 时先严格尝试 UTF-8，失败后再按
     * GB18030（GBK 的超集，兼容常见中文 Windows Excel）严格解码。
     * 解码失败只给出可理解的中文说明，不把底层英文异常直接抛给用户。
     */
    static String decode(byte[] bytes) {
        if (bytes.length >= 2) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            if ((first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)) {
                throw new IllegalArgumentException("CSV 文件是 UTF-16 编码，暂不支持。请用 Excel 或记事本另存为“CSV UTF-8（逗号分隔）”后重试。");
            }
        }
        boolean hasUtf8Bom = bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF;
        if (hasUtf8Bom) {
            try {
                return decodeStrict(bytes, 3, StandardCharsets.UTF_8);
            } catch (CharacterCodingException e) {
                throw new IllegalArgumentException("CSV 文件带有 UTF-8 BOM，但内容不是有效的 UTF-8。请用 Excel 重新另存为“CSV UTF-8（逗号分隔）”后重试。");
            }
        }
        try {
            return decodeStrict(bytes, 0, StandardCharsets.UTF_8);
        } catch (CharacterCodingException utf8Failure) {
            try {
                return decodeStrict(bytes, 0, GB18030);
            } catch (CharacterCodingException gbFailure) {
                throw new IllegalArgumentException("CSV 文件编码无法识别：内容既不是有效的 UTF-8，也不是有效的 GBK/GB18030。"
                        + "请用 Excel 或记事本另存为“CSV UTF-8（逗号分隔）”后重试。");
            }
        }
    }

    private static String decodeStrict(byte[] bytes, int offset, Charset charset) throws CharacterCodingException {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                .toString();
    }

    /** RFC 4180 解析：支持引号、逗号、换行和双引号转义。 */
    static List<List<String>> parse(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);
            if (quoted) {
                if (current == '"') {
                    if (index + 1 < text.length() && text.charAt(index + 1) == '"') {
                        field.append('"');
                        index++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(current);
                }
                continue;
            }
            switch (current) {
                case '"' -> quoted = true;
                case ',' -> {
                    row.add(field.toString());
                    field.setLength(0);
                }
                case '\n' -> {
                    row.add(field.toString());
                    field.setLength(0);
                    if (!(row.size() == 1 && row.get(0).isBlank())) {
                        rows.add(row);
                    }
                    row = new ArrayList<>();
                }
                case '\r' -> {
                    // Windows 换行由后面的 \n 处理；单独的 \r 也当作换行。
                    if (index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                        continue;
                    }
                    row.add(field.toString());
                    field.setLength(0);
                    rows.add(row);
                    row = new ArrayList<>();
                }
                default -> field.append(current);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("CSV 中有未闭合的双引号，请检查文件内容。");
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            if (!(row.size() == 1 && row.get(0).isBlank())) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static void appendRow(StringBuilder out, List<String> values) {
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                out.append(',');
            }
            out.append(escape(values.get(index)));
        }
        out.append("\r\n");
    }

    static String escape(String value) {
        if (value == null) {
            return "";
        }
        boolean quote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        String text = value.replace("\"", "\"\"");
        return quote ? '"' + text + '"' : text;
    }
}
