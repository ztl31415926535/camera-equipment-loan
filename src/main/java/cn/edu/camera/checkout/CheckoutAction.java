package cn.edu.camera.checkout;

/** The four single-record writes that need an explicit confirmation. */
enum CheckoutAction {
    APPROVE("批准", "确认批准", "批准后该预约将占用借用时段，此操作不可撤销。"),
    REJECT("拒绝", "确认拒绝", "拒绝后该申请将结束，此操作不可撤销。"),
    CHECK_OUT("登记领用", "确认领用", "领用后器材进入借出状态，归还前不能再次借出，此操作不可撤销。"),
    RETURN("登记归还", "确认归还", "归还后该预约将结束并保存验收结果，此操作不可撤销。");

    private final String label;
    private final String confirmLabel;
    private final String reminder;

    CheckoutAction(String label, String confirmLabel, String reminder) {
        this.label = label;
        this.confirmLabel = confirmLabel;
        this.reminder = reminder;
    }

    String label() {
        return label;
    }

    String confirmLabel() {
        return confirmLabel;
    }

    String reminder() {
        return reminder;
    }
}
