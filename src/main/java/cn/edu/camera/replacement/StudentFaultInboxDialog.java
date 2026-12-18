package cn.edu.camera.replacement;

import cn.edu.camera.model.EquipmentStatus;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TableCell;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

final class StudentFaultInboxDialog {
    record Choice(StudentFaultReport report, boolean archive) {}

    private StudentFaultInboxDialog() {}

    static Optional<Choice> pick(Window owner, List<StudentFaultReport> reports) {
        return build(owner, reports).showAndWait();
    }

    static Dialog<Choice> build(Window owner, List<StudentFaultReport> reports) {
        var date = DateTimeFormatter.ofPattern("MM-dd HH:mm");
        var table = new TableView<StudentFaultReport>();
        table.setId("studentFaultInboxTable");
        table.getItems().setAll(reports);
        table.setPrefHeight(240);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        var assetColumn = column("资产编号", 92, row -> row.equipment().assetCode());
        table.getColumns().setAll(List.of(
                assetColumn,
                column("器材", 204, row -> row.equipment().name()),
                column("预约", 90, row -> "#" + row.reservationId()),
                column("学生", 100, StudentFaultReport::studentName),
                column("报障时间", 112, row -> row.createdAt().format(date))));
        table.setPlaceholder(new Label("暂无待确认报障。"));
        var reason = new TextArea();
        reason.setEditable(false);
        reason.setWrapText(true);
        reason.setPrefRowCount(3);
        reason.setPromptText("选择一条报障，查看学生填写的故障说明。");
        reason.setAccessibleText("学生报障说明");
        var dialog = new Dialog<Choice>();
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("学生报障");
        dialog.setHeaderText("待确认的学生报障");
        dialog.setResizable(true);
        var use = new ButtonType("带入登记", ButtonBar.ButtonData.OK_DONE);
        var archive = new ButtonType("归档已退役报障", ButtonBar.ButtonData.OTHER);
        var pane = dialog.getDialogPane();
        pane.setPrefWidth(owner == null ? 760 : Math.min(820, Math.max(610, owner.getWidth() - 48)));
        pane.getButtonTypes().addAll(use, archive, ButtonType.CLOSE);
        pane.getStylesheets().add(StudentFaultInboxDialog.class.getResource("/styles/app.css").toExternalForm());
        var load = (Button)pane.lookupButton(use);
        load.setId("studentFaultInboxPick");
        load.getStyleClass().add("primary");
        load.setDisable(true);
        assetColumn.setCellFactory(column -> new TableCell<>() {
            private final Hyperlink asset = new Hyperlink();
            {
                asset.setOnAction(event -> {
                    table.getSelectionModel().select(getIndex());
                    load.fire();
                });
            }

            @Override protected void updateItem(String code, boolean empty) {
                super.updateItem(code, empty);
                var row = empty ? null : getTableRow().getItem();
                boolean link = row != null && row.equipment().status() != EquipmentStatus.RETIRED;
                asset.setText(code);
                asset.setAccessibleText("带入器材 " + code);
                setText(row != null && !link ? code : null);
                setGraphic(link ? asset : null);
            }
        });
        var archiveButton = (Button)pane.lookupButton(archive);
        archiveButton.setVisible(false);
        archiveButton.setManaged(false);
        archiveButton.setDisable(true);
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, current) -> {
            boolean retired = current != null && current.equipment().status() == EquipmentStatus.RETIRED;
            reason.setText(current == null ? "" : current.reason());
            load.setDisable(current == null || retired);
            load.setVisible(!retired);
            load.setManaged(!retired);
            archiveButton.setDisable(!retired);
            archiveButton.setVisible(retired);
            archiveButton.setManaged(retired);
        });
        dialog.setResultConverter(type -> type == use || type == archive
                ? new Choice(table.getSelectionModel().getSelectedItem(), type == archive) : null);
        VBox.setVgrow(table, Priority.ALWAYS);
        pane.setContent(new VBox(10, table, new Label("学生报障说明"), reason));
        return dialog;
    }

    private static TableColumn<StudentFaultReport, String> column(String title, double width,
                                                                  Function<StudentFaultReport, String> value) {
        var column = new TableColumn<StudentFaultReport, String>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
