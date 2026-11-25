package cn.edu.camera;

import cn.edu.camera.auth.UserSession;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

public class MainController {
    @FXML private StackPane content;
    @FXML private Label identity;
    @FXML private Button equipmentButton,bookingButton,checkoutNavButton,replacementNavButton;
    @FXML private void initialize() {
        var user=UserSession.current();
        identity.setText(user.displayName()+" · "+(user.isAdmin()?"管理员":"学生"));
        for(Button b:new Button[]{equipmentButton,checkoutNavButton,replacementNavButton}) {
            b.setVisible(user.isAdmin()); b.setManaged(user.isAdmin());
        }
        bookingButton.setVisible(!user.isAdmin()); bookingButton.setManaged(!user.isAdmin());
        showPage(user.isAdmin()?"equipment":"booking");
    }
    @FXML private void showEquipment(){showPage("equipment");}
    @FXML private void showBooking(){showPage("booking");}
    @FXML private void showCheckout(){showPage("checkout");}
    @FXML private void showReplacement(){showPage("replacement");}
    @FXML private void logout() throws Exception {
        UserSession.signOut(); CameraLoanApp.show((Stage)content.getScene().getWindow(),"login");
    }
    private void showPage(String page) {
        boolean admin=UserSession.current().isAdmin();
        if ((page.equals("booking") && admin) || (!page.equals("booking") && !admin)) return;
        try {
            Parent view=FXMLLoader.load(getClass().getResource("/views/"+page+".fxml"));
            content.getChildren().setAll(view);
            for(Button b:new Button[]{equipmentButton,bookingButton,checkoutNavButton,replacementNavButton})
                b.getStyleClass().remove("active-nav");
            switch(page) {
                case "equipment" -> equipmentButton.getStyleClass().add("active-nav");
                case "booking" -> bookingButton.getStyleClass().add("active-nav");
                case "checkout" -> checkoutNavButton.getStyleClass().add("active-nav");
                case "replacement" -> replacementNavButton.getStyleClass().add("active-nav");
            }
        } catch(Exception ex) { new Alert(Alert.AlertType.ERROR,"页面加载失败："+ex.getMessage()).showAndWait(); }
    }
}
