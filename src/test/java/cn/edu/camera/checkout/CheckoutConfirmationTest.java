package cn.edu.camera.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class CheckoutConfirmationTest {
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 24, 14, 0);

    private static CheckoutReservation row(ReservationStatus status) {
        return new CheckoutReservation(391, 2, "张三", 3, "CAM-01", "Sony A7 IV", "ILCE-7M4",
                EquipmentStatus.AVAILABLE, START, START.plusHours(2), "校园宣传片拍摄", status,
                null, null, null, null, null, "student_zhang", false, false);
    }

    @Test
    void approveConfirmationShowsActionIdentityEquipmentTimeNoteAndIrreversibleWarning() {
        var message = CheckoutConfirmation.of(CheckoutAction.APPROVE,
                row(ReservationStatus.PENDING), "  同意借出  ");

        assertEquals("确认批准？预约 #391", message.title());
        assertEquals("确认批准", message.confirmButton());
        assertEquals("取消", message.cancelButton());
        assertTrue(message.body().contains("操作：批准"));
        assertTrue(message.body().contains("预约号：#391"));
        assertTrue(message.body().contains("学生：张三（账号：student_zhang）"));
        assertTrue(message.body().contains("器材：CAM-01 · Sony A7 IV（型号 ILCE-7M4）"));
        assertTrue(message.body().contains("时段：2026-12-24 14:00 至 2026-12-24 16:00"));
        assertTrue(message.body().contains("审批备注：同意借出"));
        assertTrue(message.body().contains("不可撤销"));
    }

    @Test
    void rejectAndCheckoutMessagesDescribeTheirOwnActions() {
        var reject = CheckoutConfirmation.of(CheckoutAction.REJECT,
                row(ReservationStatus.PENDING), "   ");
        var checkout = CheckoutConfirmation.of(CheckoutAction.CHECK_OUT,
                row(ReservationStatus.APPROVED), "");

        assertEquals("确认拒绝？预约 #391", reject.title());
        assertEquals("确认拒绝", reject.confirmButton());
        assertTrue(reject.body().contains("操作：拒绝"));
        assertTrue(reject.body().contains("审批备注：（未填写）"));
        assertEquals("确认领用？预约 #391", checkout.title());
        assertTrue(checkout.body().contains("操作：登记领用"));
        assertTrue(checkout.body().contains("预约号：#391"));
        assertFalse(checkout.body().contains("审批备注"));
        assertFalse(checkout.body().contains("验收摘要"));
        assertTrue(checkout.body().contains("不可撤销"));
    }

    @Test
    void returnConfirmationSummarizesLongAcceptanceTextWithoutLosingTheWarning() {
        String input = "  验收  " + "合格".repeat(100) + "  尾部  ";

        var message = CheckoutConfirmation.of(CheckoutAction.RETURN,
                row(ReservationStatus.CHECKED_OUT), input);

        assertEquals("确认归还？预约 #391", message.title());
        assertEquals("确认归还", message.confirmButton());
        assertTrue(message.body().contains("操作：登记归还"));
        assertTrue(message.body().contains("器材：CAM-01 · Sony A7 IV（型号 ILCE-7M4）"));
        assertTrue(message.body().contains("验收摘要：验收 "));
        assertTrue(message.body().contains("…"));
        assertFalse(message.body().contains("尾部"));
        assertTrue(message.body().contains("不可撤销"));
        assertEquals(121, CheckoutConfirmation.inputSummary(input).codePointCount(0,
                CheckoutConfirmation.inputSummary(input).length()));
    }

    @Test
    void acceptanceSummaryForShortInputKeepsContentAndTrimsEdges() {
        assertEquals("电池、存储卡齐全", CheckoutConfirmation.inputSummary("  电池、存储卡齐全  "));
        assertEquals("（未填写）", CheckoutConfirmation.inputSummary(null));
        assertEquals("（未填写）", CheckoutConfirmation.inputSummary("   "));
    }
}
