package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class EquipmentFxmlContractTest {
    @Test
    void equipmentPageExposesStatusFilterAndSkippedDetailsButton() throws Exception {
        String fxml = resource("/views/equipment.fxml");
        assertTrue(fxml.contains("<ComboBox fx:id=\"statusFilter\""));
        assertTrue(fxml.contains("fx:id=\"importSkippedButton\""));
        assertTrue(fxml.contains("onAction=\"#showImportSkipped\""));
        assertNotNull(getClass().getResource("/styles/equipment-ux.css"));
    }

    private String resource(String path) throws Exception {
        try (InputStream stream = getClass().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
