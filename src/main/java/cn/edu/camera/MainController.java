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
    @FXML private Button equipmentButton,bookingButton,myBookingsButton,checkoutNavButton,replacementNavButton,statisticsButton;
    private AutoCloseable currentPage;
    @FXML private void initialize() {
        var user=UserSession.current();
        identity.setText(user.displayName()+" · "+(user.isAdmin()?"管理员":"学生"));
        for(Button b:new Button[]{equipmentButton,checkoutNavButton,replacementNavButton,statisticsButton}) {
            b.setVisible(user.isAdmin()); b.setManaged(user.isAdmin());
        }
        bookingButton.setVisible(!user.isAdmin()); bookingButton.setManaged(!user.isAdmin());
        myBookingsButton.setVisible(!user.isAdmin()); myBookingsButton.setManaged(!user.isAdmin());
        showPage(user.isAdmin()?"equipment":"booking");
    }
    @FXML private void showStatistics(){showPage("statistics");}
    @FXML private void showEquipment(){showPage("equipment");}
    @FXML private void showBooking(){showPage("booking");}
    @FXML private void showMyBookings(){showPage("my-bookings");}
    @FXML private void showCheckout(){showPage("checkout");}
    @FXML private void showReplacement(){showPage("replacement");}
    @FXML private void logout() throws Exception {
        closeCurrentPage();
        UserSession.signOut(); CameraLoanApp.show((Stage)content.getScene().getWindow(),"login");
    }
    private void showPage(String page) {
        boolean admin=UserSession.current().isAdmin();
        boolean studentPage = page.equals("booking") || page.equals("my-bookings");
        if ((studentPage && admin) || (!studentPage && !admin)) return;
        try {
            var loader = new FXMLLoader(getClass().getResource("/views/"+page+".fxml"));
            Parent view=loader.load();
            closeCurrentPage();
            currentPage = loader.getController() instanceof AutoCloseable lifecycle ? lifecycle : null;
            cn.edu.camera.ui.UiMotion.installButtonFeedback(view);
            content.getChildren().setAll(view);
            if (currentPage instanceof cn.edu.camera.booking.BookingController booking)
                booking.watchMaintenance(this::showAffectedBookings);
            for(Button b:new Button[]{equipmentButton,bookingButton,myBookingsButton,checkoutNavButton,replacementNavButton,statisticsButton})
                b.getStyleClass().remove("active-nav");
            switch(page) {
                case "statistics" -> statisticsButton.getStyleClass().add("active-nav");
                case "equipment" -> equipmentButton.getStyleClass().add("active-nav");
                case "booking" -> bookingButton.getStyleClass().add("active-nav");
                case "my-bookings" -> myBookingsButton.getStyleClass().add("active-nav");
                case "checkout" -> checkoutNavButton.getStyleClass().add("active-nav");
                case "replacement" -> replacementNavButton.getStyleClass().add("active-nav");
            }
        } catch(Exception ex) { new Alert(Alert.AlertType.ERROR,"页面加载失败："+ex.getMessage()).showAndWait(); }
    }
    private void showAffectedBookings() {
        showMyBookings();
        if (currentPage instanceof cn.edu.camera.booking.MyBookingsController bookings) {
            bookings.showAffectedBookings();
        }
    }

    private void closeCurrentPage() {
        if (currentPage != null) try { currentPage.close(); } catch (Exception ex) { ex.printStackTrace(); }
        currentPage = null;
    }
}
