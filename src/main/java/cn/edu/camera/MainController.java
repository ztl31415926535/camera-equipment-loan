package cn.edu.camera;

import java.io.IOException;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.layout.StackPane;

public class MainController {
    @FXML private StackPane content;

    @FXML
    private void initialize() {
        showPage("/views/booking.fxml");
    }

    @FXML private void showEquipment() { showPage("/views/equipment.fxml"); }
    @FXML private void showBooking() { showPage("/views/booking.fxml"); }
    @FXML private void showCheckout() { showPage("/views/checkout.fxml"); }
    @FXML private void showReplacement() { showPage("/views/replacement.fxml"); }

    private void showPage(String resource) {
        try {
            Parent page = FXMLLoader.load(getClass().getResource(resource));
            content.getChildren().setAll(page);
        } catch (IOException ex) {
            new Alert(Alert.AlertType.ERROR, "页面加载失败：" + resource + "\n" + ex.getMessage()).showAndWait();
        }
    }
}
