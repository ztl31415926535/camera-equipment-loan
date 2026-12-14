package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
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
}
