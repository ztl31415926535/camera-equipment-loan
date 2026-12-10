package cn.edu.camera;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.ui.UiMotion;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;

public class MainController {
    @FXML private StackPane content;
    @FXML private Pane navShell;
    @FXML private Rectangle navIndicator;
    @FXML private Label identity;
    @FXML private Button equipmentButton,checkoutNavButton,replacementNavButton;
    private String currentPage;
    private boolean transitioning;
    @FXML private void initialize() {
        var user=UserSession.current();
        identity.setText(user.displayName()+" · "+(user.isAdmin()?"管理员":"学生"));
        navShell.setVisible(user.isAdmin());
        navShell.setManaged(user.isAdmin());
        showPage(user.isAdmin()?"equipment":"booking");
    }
    @FXML private void showEquipment(){showPage("equipment");}
    @FXML private void showCheckout(){showPage("checkout");}
    @FXML private void showReplacement(){showPage("replacement");}
    @FXML private void logout() throws Exception {
        UserSession.signOut(); CameraLoanApp.show((Stage)content.getScene().getWindow(),"login");
    }
    private void showPage(String page) {
        boolean admin=UserSession.current().isAdmin();
        if ((page.equals("booking") && admin) || (!page.equals("booking") && !admin)) return;
        if (transitioning) return;
        try {
            Parent view=FXMLLoader.load(getClass().getResource("/views/"+page+".fxml"));
            int direction = currentPage == null
                    ? 0
                    : Integer.compare(pageOrder(page), pageOrder(currentPage));
            for(Button b:new Button[]{equipmentButton,checkoutNavButton,replacementNavButton})
                b.getStyleClass().remove("active-nav");
            Button activeButton = switch(page) {
                case "equipment" -> equipmentButton;
                case "checkout" -> checkoutNavButton;
                case "replacement" -> replacementNavButton;
                default -> null;
            };
            if (activeButton != null) {
                activeButton.getStyleClass().add("active-nav");
                UiMotion.moveNavIndicator(navShell, navIndicator, activeButton, currentPage != null);
            }

            currentPage = page;
            transitioning = true;
            UiMotion.switchContent(content, view, direction, () -> {
                transitioning = false;
            });
        } catch(Exception ex) {
            transitioning = false;
            new Alert(Alert.AlertType.ERROR,"页面加载失败："+ex.getMessage()).showAndWait();
        }
    }

    private static int pageOrder(String page) {
        return switch (page) {
            case "equipment", "booking" -> 0;
            case "checkout" -> 1;
            case "replacement" -> 2;
            default -> 0;
        };
    }
}
