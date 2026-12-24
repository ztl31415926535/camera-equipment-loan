package cn.edu.camera.replacement;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Resizable confirmation used before writing a fault report. The content lives in a
 * wrapping, scrollable pane so a long reason is shown in full and never abbreviated
 * the way a JavaFX Alert's fixed-width content is.
 */
final class FaultConfirmDialog {
    static final String TITLE = "确认登记故障";
    static final String CONFIRM_LABEL = "确认登记故障";
    static final String CANCEL_LABEL = "取消";

    /** Plain text copy of everything the dialog explains; also directly unit-testable. */
    record Texts(String equipment, String reason, List<String> consequences, String warning) {}

    private FaultConfirmDialog() {}

    static Texts texts(EquipmentItem equipment, String reason, ReplacementImpact impact) {
        Objects.requireNonNull(equipment, "equipment");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(impact, "impact");
        String equipmentText = equipment.assetCode() + " · " + equipment.name()
                + "\n" + equipment.modelCode() + " · 当前 " + equipment.statusText();
        List<String> consequences = new ArrayList<>();
        if (impact.approved() > 0) {
            consequences.add("已批准且时段未结束 " + impact.approved() + " 条 → 确认后转为「待换机」");
        }
        if (impact.waiting() > 0) {
            consequences.add("待换机 " + impact.waiting() + " 条 → 保持「待换机」");
        }
        if (impact.pending() > 0) {
            consequences.add("待审批 " + impact.pending() + " 条 → 保持「待审批」");
        }
        if (impact.checkedOut() > 0) {
            consequences.add(impact.checkedOutLine() + " → 原预约保持「已领用」，不会自动换机");
        }
        if (consequences.isEmpty()) {
            consequences.add("当前没有未结束的受影响预约。");
        }
        String warning = impact.hasCheckedOut()
                ? impact.checkedOutLine() + "。\n原预约保持「已领用」，不会自动换机。请先办理归还并完成归还验收，再进行后续处理。"
                : "";
        return new Texts(equipmentText, reason, List.copyOf(consequences), warning);
    }

    static boolean confirm(Window owner, EquipmentItem equipment, String faultReason,
                           List<AffectedReservation> affected, java.time.LocalDateTime now) {
        ReplacementImpact impact = ReplacementImpact.of(affected, now);
        return build(owner, equipment, faultReason, impact).showAndWait().orElse(false);
    }

    static Dialog<Boolean> build(Window owner, EquipmentItem equipment, String faultReason,
                                 ReplacementImpact impact) {
        Texts copy = texts(equipment, faultReason, impact);
        var dialog = new Dialog<Boolean>();
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle(TITLE);
        dialog.setHeaderText(null);
        dialog.setResizable(true);

        var confirmType = new ButtonType(CONFIRM_LABEL, ButtonBar.ButtonData.OK_DONE);
        var cancelType = new ButtonType(CANCEL_LABEL, ButtonBar.ButtonData.CANCEL_CLOSE);
        var pane = dialog.getDialogPane();
        pane.setId("faultConfirmDialog");
        pane.getStyleClass().add("fault-confirm-pane");
        pane.setPrefWidth(640);
        pane.setPrefHeight(560);
        pane.setMinHeight(360);
        pane.getButtonTypes().addAll(confirmType, cancelType);
        pane.getStylesheets().add(FaultConfirmDialog.class.getResource("/styles/app.css").toExternalForm());
        pane.getStylesheets().add(FaultConfirmDialog.class.getResource("/styles/replacement.css").toExternalForm());

        var body = new VBox(12);
        body.setId("faultConfirmBody");
        body.getStyleClass().add("fault-confirm-body");
        body.setPadding(new Insets(18));
        body.setFillWidth(true);

        var heading = wrapped("确认登记故障", null, "fault-confirm-title");
        var introduction = wrapped("请核对器材、故障原因和受影响预约。确认后将写入正式故障记录。",
                null, "fault-confirm-subtitle");

        var equipmentCard = new VBox(5);
        equipmentCard.getStyleClass().add("fault-confirm-card");
        equipmentCard.getChildren().add(wrapped("器材", null, "fault-confirm-kicker"));
        equipmentCard.getChildren().add(wrapped(copy.equipment(), "faultConfirmEquipment",
                "fault-confirm-equipment"));

        var reasonCard = new VBox(5);
        reasonCard.getStyleClass().add("fault-confirm-card");
        reasonCard.getChildren().add(wrapped("故障原因", null, "fault-confirm-kicker"));
        reasonCard.getChildren().add(wrapped(copy.reason(), "faultConfirmReason", "fault-confirm-reason"));

        var impactCard = new VBox(5);
        impactCard.getStyleClass().add("fault-confirm-card");
        impactCard.getChildren().add(wrapped("确认后的影响（按当前列表预计）", null,
                "fault-confirm-kicker"));
        var consequences = new VBox(4);
        consequences.setId("faultConfirmConsequences");
        for (String line : copy.consequences()) {
            consequences.getChildren().add(wrapped("• " + line, null, "fault-confirm-impact-line"));
        }
        impactCard.getChildren().add(consequences);
        impactCard.getChildren().add(wrapped("最终状态以提交时的事务结果为准。", null,
                "fault-confirm-hint"));

        var warningBox = new VBox(4);
        warningBox.getStyleClass().add("fault-confirm-warning");
        warningBox.setVisible(impact.hasCheckedOut());
        warningBox.setManaged(impact.hasCheckedOut());
        warningBox.getChildren().add(wrapped("先归还，不会自动换机", null,
                "fault-confirm-warning-title"));
        warningBox.getChildren().add(wrapped(copy.warning(), "faultConfirmReturnWarning",
                "fault-confirm-warning-text"));

        body.getChildren().addAll(heading, introduction, equipmentCard, reasonCard, impactCard, warningBox);

        var scroll = new ScrollPane(body);
        scroll.setId("faultConfirmScroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().add("fault-confirm-scroll");
        scroll.setPrefViewportWidth(600);
        scroll.setPrefViewportHeight(360);
        scroll.setPannable(true);
        pane.setContent(scroll);

        var confirmButton = (Button) pane.lookupButton(confirmType);
        confirmButton.setId("faultConfirmButton");
        confirmButton.setDefaultButton(false);
        confirmButton.getStyleClass().add("fault-confirm-primary");
        var cancelButton = (Button) pane.lookupButton(cancelType);
        cancelButton.setId("faultConfirmCancel");
        cancelButton.setDefaultButton(true);
        dialog.setOnShown(event -> cancelButton.requestFocus());
        dialog.setResultConverter(button -> button == confirmType ? Boolean.TRUE : null);
        return dialog;
    }

    private static Label wrapped(String text, String id, String styleClass) {
        var label = new Label(text);
        if (id != null) label.setId(id);
        label.getStyleClass().add(styleClass);
        label.setWrapText(true);
        label.setMinWidth(0);
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }
}