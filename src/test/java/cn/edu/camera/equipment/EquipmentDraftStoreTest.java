package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class EquipmentDraftStoreTest {
    @AfterEach
    void clearStore() {
        EquipmentDraftStore.clear();
    }

    @Test
    void keepsDraftsSeparatedByEntityIdAndNewKey() {
        EquipmentDraftStore.Draft newDraft = draft("NEW-1");
        EquipmentDraftStore.Draft editDraft = draft("EDIT-1");
        EquipmentDraftStore.put(EquipmentDraftStore.NEW_KEY, newDraft);
        EquipmentDraftStore.put(7L, editDraft);

        assertEquals(newDraft, EquipmentDraftStore.get(EquipmentDraftStore.NEW_KEY).orElseThrow());
        assertEquals(editDraft, EquipmentDraftStore.get(7L).orElseThrow());
        assertTrue(EquipmentDraftStore.get(8L).isEmpty());
        assertEquals(2, EquipmentDraftStore.size());
    }

    @Test
    void replacingRemovingAndClearingDraftsWorks() {
        EquipmentDraftStore.put(7L, draft("OLD"));
        EquipmentDraftStore.put(7L, draft("NEW"));
        assertEquals("NEW", EquipmentDraftStore.get(7L).orElseThrow().data().assetCode());

        EquipmentDraftStore.remove(7L);
        assertTrue(EquipmentDraftStore.get(7L).isEmpty());
        EquipmentDraftStore.put(7L, draft("A"));
        EquipmentDraftStore.put(8L, draft("B"));
        EquipmentDraftStore.clear();
        assertEquals(0, EquipmentDraftStore.size());
    }

    @Test
    void draftCopiesSpecMapsDefensively() {
        Map<String, String> camera = new LinkedHashMap<>();
        camera.put("mount", "E");
        Map<String, Map<String, String>> source = new LinkedHashMap<>();
        source.put("CAMERA", camera);
        EquipmentDraftStore.Draft draft = new EquipmentDraftStore.Draft(data("CAM-01"), source);

        camera.put("mount", "RF");
        source.clear();

        assertEquals("E", draft.specsByCategory().get("CAMERA").get("mount"));
        assertEquals(1, draft.specsByCategory().size());
        assertThrows(UnsupportedOperationException.class,
                () -> draft.specsByCategory().put("LENS", Map.of()));
        assertThrows(UnsupportedOperationException.class,
                () -> draft.specsByCategory().get("CAMERA").put("mount", "X"));
    }

    @Test
    void draftRejectsMissingFormData() {
        assertThrows(IllegalArgumentException.class,
                () -> new EquipmentDraftStore.Draft(null, Map.of()));
    }

    private static EquipmentDraftStore.Draft draft(String assetCode) {
        return new EquipmentDraftStore.Draft(data(assetCode), Map.of("CAMERA", Map.of("mount", "E")));
    }

    private static EquipmentEditorDialog.EquipmentFormData data(String assetCode) {
        return new EquipmentEditorDialog.EquipmentFormData(assetCode, "测试相机", "CAMERA", "MODEL-X",
                EquipmentStatus.AVAILABLE, "", "测试品牌", Map.of("mount", "E"), "");
    }
}
