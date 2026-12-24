package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EquipmentCsvTest {
    private static final List<SpecDefinition> DEFINITIONS = List.of(
            new SpecDefinition("CAMERA", "mount", "卡口", "", 1),
            new SpecDefinition("CAMERA", "weight_g", "机身重量", "g", 2),
            new SpecDefinition("LENS", "mount", "卡口", "", 1));

    @TempDir
    Path temp;

    @Test
    void headerAddsSpecColumnsOnce() {
        assertEquals(List.of("asset_code", "name", "brand", "category", "model_code",
                        "status", "notes", "mount", "weight_g"),
                EquipmentCsv.header(DEFINITIONS));
    }

    @Test
    void writesAndReadsQuotedValues() throws Exception {
        Path file = temp.resolve("equipment.csv");
        Equipment camera = new Equipment(1, "CAM-101", "相机, 含 \"手柄\"", "CAMERA", "A7M4",
                EquipmentStatus.AVAILABLE, "第一行\n第二行", null, "Sony");
        EquipmentCsv.write(file, List.of(camera),
                Map.of(1L, Map.of("mount", "E", "weight_g", "658")),
                EquipmentCsv.header(DEFINITIONS));

        EquipmentCsv.CsvFile csv = EquipmentCsv.read(file);
        assertEquals(1, csv.rows().size());
        EquipmentCsv.Row row = csv.rows().get(0);
        assertEquals("相机, 含 \"手柄\"", row.get("name"));
        assertEquals("第一行\n第二行", row.get("notes"));
        assertEquals("E", row.get("mount"));
        assertEquals(2, row.lineNumber());
    }

    @Test
    void templateWritesOnlyHeader() throws Exception {
        Path file = temp.resolve("template.csv");
        EquipmentCsv.writeTemplate(file, EquipmentCsv.header(DEFINITIONS));

        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("\uFEFFasset_code,name,brand,category,model_code,status,notes,mount,weight_g"));
        assertEquals(0, EquipmentCsv.read(file).rows().size());
    }

    @Test
    void rejectsMissingRequiredColumn() throws Exception {
        Path file = temp.resolve("broken.csv");
        Files.writeString(file, "asset_code,name,brand,category,model_code,notes\nX,Y,Z,CAMERA,M,\n");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> EquipmentCsv.read(file));
        assertTrue(error.getMessage().contains("status"));
    }

    @Test
    void readsGbkEncodedCsvFile() throws Exception {
        Path file = temp.resolve("gbk.csv");
        String csv = "asset_code,name,brand,category,model_code,status,notes\r\n"
                + "GBK-1,佳能相机,佳能,CAMERA,EOS,正常,中文备注\r\n";
        Files.write(file, csv.getBytes(Charset.forName("GB18030")));

        EquipmentCsv.CsvFile parsed = EquipmentCsv.read(file);
        assertEquals(1, parsed.rows().size());
        assertEquals("佳能相机", parsed.rows().get(0).get("name"));
        assertEquals("中文备注", parsed.rows().get(0).get("notes"));
    }

    @Test
    void decodeAcceptsUtf8BomAndGb18030() {
        String text = "asset_code,name\r\nCAM-1,相机\r\n";
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[utf8.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(utf8, 0, withBom, 3, utf8.length);

        assertEquals(text, EquipmentCsv.decode(utf8));
        assertEquals(text, EquipmentCsv.decode(withBom));
        assertEquals(text, EquipmentCsv.decode(text.getBytes(Charset.forName("GB18030"))));
    }

    @Test
    void decodeRejectsUnsupportedOrBrokenEncodingInChinese() {
        IllegalArgumentException utf16 = assertThrows(IllegalArgumentException.class,
                () -> EquipmentCsv.decode(new byte[]{(byte) 0xFF, (byte) 0xFE, 0x61, 0x00}));
        assertTrue(utf16.getMessage().contains("UTF-16"));
        assertTrue(utf16.getMessage().contains("CSV UTF-8"));

        IllegalArgumentException badBom = assertThrows(IllegalArgumentException.class,
                () -> EquipmentCsv.decode(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, (byte) 0xC3, 0x28}));
        assertTrue(badBom.getMessage().contains("BOM"));
        assertTrue(badBom.getMessage().contains("不是有效的 UTF-8"));

        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class,
                () -> EquipmentCsv.decode(new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF}));
        assertTrue(unknown.getMessage().contains("编码无法识别"));
        assertTrue(unknown.getMessage().contains("GBK/GB18030"));
        assertFalse(unknown.getMessage().contains("Input length"));
    }
}
