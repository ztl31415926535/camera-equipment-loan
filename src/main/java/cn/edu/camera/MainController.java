package cn.edu.camera;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.ui.PageTabs;
import cn.edu.camera.ui.UiMotion;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

public class MainController {
    @FXML private StackPane content;
    @FXML private PageTabs tabs;
    @FXML private Label identity;
    @FXML private Button equipmentButton,bookingButton,myBookingsButton,checkoutNavButton,replacementNavButton,statisticsButton;
    private AutoCloseable currentPage;
    private final java.util.Set<Long> notifiedBookings = new java.util.HashSet<>();
    @FXML private void initialize() {
        var user=UserSession.current();
        identity.setText(user.displayName()+" · "+(user.isAdmin()?"管理员":"学生"));
        for(Button b:new Button[]{equipmentButton,checkoutNavButton,replacementNavButton,statisticsButton}) {
            b.setVisible(user.isAdmin()); b.setManaged(user.isAdmin());
        }
        bookingButton.setVisible(!user.isAdmin()); bookingButton.setManaged(!user.isAdmin());
        myBookingsButton.setVisible(!user.isAdmin()); myBookingsButton.setManaged(!user.isAdmin());
        if (user.isStudent()) {
            tabs.getStyleClass().add("student-tabs");
            content.getStyleClass().add("student-content-host");
        }
        if (user.isAdmin()) showEquipment(); else showBooking();
    }
    @FXML private void showStatistics(){showPage("statistics", statisticsButton);}
    @FXML private void showEquipment(){showPage("equipment", equipmentButton);}
    @FXML private void showBooking(){showPage("booking", bookingButton);}
    @FXML private void showMyBookings(){showPage("my-bookings", myBookingsButton);}
    @FXML private void showCheckout(){showPage("checkout", checkoutNavButton);}
    @FXML private void showReplacement(){showPage("replacement", replacementNavButton);}
    @FXML private void logout() throws Exception {
        closeCurrentPage();
        UserSession.signOut(); CameraLoanApp.show((Stage)content.getScene().getWindow(),"login");
    }
    private void showPage(String page, Button target) {
        boolean admin=UserSession.current().isAdmin();
        boolean studentPage = page.equals("booking") || page.equals("my-bookings");
        if ((studentPage && admin) || (!studentPage && !admin) || tabs.isActive(target)) return;
        try {
            var loader = new FXMLLoader(getClass().getResource("/views/"+page+".fxml"));
            Parent view=loader.load();
            closeCurrentPage();
            currentPage = loader.getController() instanceof AutoCloseable lifecycle ? lifecycle : null;
            UiMotion.switchContent(content, view, tabs.select(target));
            if (currentPage instanceof cn.edu.camera.booking.BookingController booking)
                booking.watchMaintenance(notifiedBookings);
        } catch(Exception ex) { new Alert(Alert.AlertType.ERROR,"页面加载失败："+ex.getMessage()).showAndWait(); }
    }
    private void closeCurrentPage() {
        if (currentPage != null) try { currentPage.close(); } catch (Exception ex) { ex.printStackTrace(); }
        currentPage = null;
    }
}
