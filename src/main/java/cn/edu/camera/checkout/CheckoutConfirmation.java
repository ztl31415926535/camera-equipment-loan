package cn.edu.camera.checkout;

import java.time.format.DateTimeFormatter;

/** Pure confirmation text so the four irreversible writes can be tested without a dialog. */
final class CheckoutConfirmation {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int SUMMARY_CODE_POINTS = 120;

    record Message(String title, String header, String body, String confirmButton, String cancelButton) {}

    private CheckoutConfirmation() {}

    static Message of(CheckoutAction action, CheckoutReservation row, String input) {
        var body = new StringBuilder();
        body.append("操作：").append(action.label()).append('\n');
        body.append("预约号：#").append(row.id()).append('\n');
        body.append("学生：").append(row.studentDetail()).append('\n');
        body.append("器材：").append(row.equipmentDetail()).append('\n');
        body.append("时段：").append(row.start().format(TIME))
                .append(" 至 ").append(row.end().format(TIME)).append('\n');
        if (action == CheckoutAction.APPROVE || action == CheckoutAction.REJECT) {
            body.append("审批备注：").append(inputSummary(input, "（未填写）")).append('\n');
        } else if (action == CheckoutAction.RETURN) {
            body.append("验收摘要：").append(inputSummary(input, "（未填写）")).append('\n');
        }
        body.append('\n').append(action.reminder());
        String title = action.confirmLabel() + "？预约 #" + row.id();
        String header = "请核对本次" + action.label() + "操作";
        return new Message(title, header, body.toString(), action.confirmLabel(), "取消");
    }

    static String inputSummary(String input) {
        return inputSummary(input, "（未填写）");
    }

    private static String inputSummary(String input, String empty) {
        if (input == null || input.isBlank()) return empty;
        String compact = input.strip().replaceAll("\\s+", " ");
        if (compact.codePointCount(0, compact.length()) <= SUMMARY_CODE_POINTS) return compact;
        int end = compact.offsetByCodePoints(0, SUMMARY_CODE_POINTS);
        return compact.substring(0, end) + "…";
    }
}
