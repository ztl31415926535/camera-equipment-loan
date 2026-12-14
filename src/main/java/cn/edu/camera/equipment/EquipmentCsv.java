package cn.edu.camera.equipment;

import java.io.IOException;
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

    public static CsvFile read(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        if (text.startsWith(BOM)) {
            text = text.substring(1);
        }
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
