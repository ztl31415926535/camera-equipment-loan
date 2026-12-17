package cn.edu.camera;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.replacement.ReplacementController;
import cn.edu.camera.replacement.ReplacementService;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.util.Duration;

public class MainController {
    @FXML private StackPane content;
    @FXML private Label identity;
    @FXML private Button adminFaultBanner;
    @FXML private Button equipmentButton,bookingButton,myBookingsButton,checkoutNavButton,replacementNavButton,statisticsButton;
    private AutoCloseable currentPage;
    private final Timeline faultInboxTimer = new Timeline();
    private ReplacementService faultInboxService;
    private long pendingFaultEquipment;
    private boolean readingFaultInbox;
    private boolean refreshFaultInboxAgain;
    private boolean signedOut;
    @FXML private void initialize() {
        var user=UserSession.current();
        identity.setText(user.displayName()+" · "+(user.isAdmin()?"管理员":"学生"));
        for(Button b:new Button[]{equipmentButton,checkoutNavButton,replacementNavButton,statisticsButton}) {
            b.setVisible(user.isAdmin()); b.setManaged(user.isAdmin());
        }
        bookingButton.setVisible(!user.isAdmin()); bookingButton.setManaged(!user.isAdmin());
        myBookingsButton.setVisible(!user.isAdmin()); myBookingsButton.setManaged(!user.isAdmin());
        showPage(user.isAdmin()?"equipment":"booking");
        if (user.isAdmin()) {
            faultInboxService = new ReplacementService(user.username());
            faultInboxTimer.getKeyFrames().setAll(new KeyFrame(Duration.seconds(15), event -> {
                if (!readingFaultInbox) refreshFaultInbox();
            }));
            faultInboxTimer.setCycleCount(Timeline.INDEFINITE);
            faultInboxTimer.play();
            refreshFaultInbox();
        }
    }
    @FXML private void showStatistics(){showPage("statistics");}
    @FXML private void showEquipment(){showPage("equipment");}
    @FXML private void showBooking(){showPage("booking");}
    @FXML private void showMyBookings(){showPage("my-bookings");}
    @FXML private void showCheckout(){showPage("checkout");}
    @FXML private void showReplacement(){showPage("replacement");}
    @FXML private void logout() throws Exception {
        signedOut = true;
        faultInboxTimer.stop();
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
            if (currentPage instanceof ReplacementController replacement) {
                replacement.connectStudentFaultInbox(pendingFaultEquipment, this::refreshFaultInbox);
            }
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

    @FXML private void openFaultBanner(MouseEvent event) {
        if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) showFaultInboxPage();
    }

    @FXML private void openFaultBannerFromKeyboard(KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER || event.getCode() == KeyCode.SPACE) {
            event.consume();
            showFaultInboxPage();
        }
    }

    private void showFaultInboxPage() {
        if (signedOut || faultInboxService == null || pendingFaultEquipment == 0) return;
        if (!(currentPage instanceof ReplacementController)) showReplacement();
        if (currentPage instanceof ReplacementController replacement) replacement.revealStudentFaultInbox();
    }

    private void refreshFaultInbox() {
        if (signedOut || faultInboxService == null) return;
        if (readingFaultInbox) {
            refreshFaultInboxAgain = true;
            return;
        }
        readingFaultInbox = true;
        BackgroundTasks.run("student-fault-inbox-count", faultInboxService::pendingFaultEquipmentCount, count -> {
            if (!signedOut) showFaultInboxCount(count);
            finishFaultInboxRead();
        }, error -> finishFaultInboxRead());
    }

    private void finishFaultInboxRead() {
        readingFaultInbox = false;
        if (refreshFaultInboxAgain) {
            refreshFaultInboxAgain = false;
            refreshFaultInbox();
        }
    }

    private void showFaultInboxCount(long count) {
        pendingFaultEquipment = count;
        adminFaultBanner.setText("有 " + count + " 件器材报障待确认 · 双击查看");
        adminFaultBanner.setVisible(count > 0);
        adminFaultBanner.setManaged(count > 0);
        if (currentPage instanceof ReplacementController replacement) replacement.showStudentFaultCount(count);
    }

    private void closeCurrentPage() {
        if (currentPage != null) try { currentPage.close(); } catch (Exception ex) { ex.printStackTrace(); }
        currentPage = null;
    }
}
