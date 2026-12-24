package cn.edu.camera.replacement;

import cn.edu.camera.model.EquipmentStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FaultConfirmDialogTest {
    private static final EquipmentItem EQUIPMENT =
            new EquipmentItem(1, "CAM-07", "教学相机", "MODEL-X", EquipmentStatus.AVAILABLE);

    @Test
    void copiesTheWholeLongReasonAndExplainsEveryAffectedStatusInText() {
        String reason = "开头" + "镜".repeat(496) + "尾部";
        assertEquals(500, reason.codePointCount(0, reason.length()));

        FaultConfirmDialog.Texts texts = FaultConfirmDialog.texts(EQUIPMENT, reason,
                new ReplacementImpact(1, 1, 1, 2, 1));

        assertEquals(reason, texts.reason());
        assertTrue(texts.reason().startsWith("开头"));
        assertTrue(texts.reason().endsWith("尾部"));
        assertEquals("CAM-07 · 教学相机\nMODEL-X · 当前 正常", texts.equipment());
        assertTrue(texts.consequences().contains(
                "已批准且时段未结束 1 条 → 确认后转为「待换机」"));
        assertTrue(texts.consequences().contains("待换机 1 条 → 保持「待换机」"));
        assertTrue(texts.consequences().contains("待审批 1 条 → 保持「待审批」"));
        assertTrue(texts.consequences().contains(
                "已领用需先归还 2 条（其中逾期 1 条） → 原预约保持「已领用」，不会自动换机"));
        assertTrue(texts.warning().contains("已领用需先归还 2 条（其中逾期 1 条）"));
        assertTrue(texts.warning().contains("不会自动换机"));
        assertTrue(texts.warning().contains("请先办理归还并完成归还验收"));
    }

    @Test
    void hidesTheReturnWarningWhenNothingIsCheckedOut() {
        FaultConfirmDialog.Texts texts = FaultConfirmDialog.texts(EQUIPMENT, "镜头故障",
                new ReplacementImpact(0, 1, 1, 0, 0));
        assertTrue(texts.warning().isEmpty());
        assertTrue(texts.consequences().stream().noneMatch(line -> line.contains("已领用")));
    }

    @Test
    void saysClearlyWhenNothingIsAffectedAndNamesTheCommitButton() {
        FaultConfirmDialog.Texts texts = FaultConfirmDialog.texts(EQUIPMENT, "镜头故障",
                new ReplacementImpact(0, 0, 0, 0, 0));
        assertEquals(List.of("当前没有未结束的受影响预约。"), texts.consequences());
        assertTrue(texts.warning().isEmpty());
        assertEquals("确认登记故障", FaultConfirmDialog.CONFIRM_LABEL);
        assertEquals("取消", FaultConfirmDialog.CANCEL_LABEL);
        assertEquals("确认登记故障", FaultConfirmDialog.TITLE);
    }
}
