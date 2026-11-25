package cn.edu.camera;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.booking.BookingRecord;
import cn.edu.camera.checkout.CheckoutReservation;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="mysqlIntegration",matches="true")
class DesktopFlowTest {
    private Stage stage;
    private <T> T fx(Callable<T> action) throws Exception {
        var future=new CompletableFuture<T>();
        Platform.runLater(()->{try{future.complete(action.call());}catch(Throwable t){future.completeExceptionally(t);}});
        return future.get(20,TimeUnit.SECONDS);
    }
    private void waitFor(BooleanSupplier condition) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        while(System.nanoTime()<deadline){if(fx(condition::getAsBoolean))return;Thread.sleep(100);}
        fail("UI operation did not finish in time");
    }
    private <T extends javafx.scene.Node> T node(String id) {return (T)stage.getScene().lookup("#"+id);}
    private void click(String id) throws Exception {fx(()->{((Button)node(id)).fire();return null;});}
    private void snapshot(String name) throws Exception {
        fx(()->{
            var root=stage.getScene().getRoot();root.applyCss();root.layout();var image=root.snapshot(null,null);
            int w=(int)image.getWidth(),h=(int)image.getHeight();var out=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));
            Path file=Path.of("target","previews",name+".png");Files.createDirectories(file.getParent());
            javax.imageio.ImageIO.write(out,"png",file.toFile());return null;
        });
    }
    private void login(String name,String password) throws Exception {
        fx(()->{((TextField)node("username")).setText(name);((PasswordField)node("password")).setText(password);return null;});
        click("loginButton");waitFor(()->node("identity")!=null);
    }
    private void logout() throws Exception {
        fx(()->{stage.getScene().getRoot().lookupAll(".button").stream().map(n->(Button)n)
            .filter(b->b.getText().equals("退出登录")).findFirst().orElseThrow().fire();return null;});
    }
    @Test @EnabledIfSystemProperty(named="desktopSmoke",matches="true")
    void exercisesRealUiAndLoadsAllScreens() throws Exception {
        Platform.startup(()->Platform.setImplicitExit(false));
        Path config=null;
        try(var db=new TestDatabase()) {
            try {
                config=Files.createTempFile(Path.of("target"),"ui-db-",".properties");
                db.writeConfiguration(config);System.setProperty("camera.db.config",config.toAbsolutePath().toString());
                fx(()->{stage=new Stage();new CameraLoanApp().start(stage);return null;});snapshot("01-login");
                login("student_demo","Student@123");
                waitFor(()->!((ComboBox<?>)node("equipment")).getItems().isEmpty());
                assertFalse(fx(()->node("equipmentButton").isVisible()));
                fx(()->{((ComboBox<?>)node("equipment")).getSelectionModel().selectFirst();((TextArea)node("purpose")).setText("界面测试 · 学院活动拍摄");
                    stage.getScene().getRoot().lookupAll(".button").stream().map(n->(Button)n).filter(b->b.getText().equals("提交申请")).findFirst().orElseThrow().fire();return null;});
                waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1 && !node("refreshButton").isDisabled());snapshot("02-booking");
                logout();login("admin_demo","Admin@123");
                waitFor(()->((TableView<?>)node("equipmentTable")).getItems().size()==3);snapshot("03-equipment");
                click("checkoutNavButton");waitFor(()->((TableView<?>)node("reservations")).getItems().size()==1);
                fx(()->{((TableView<?>)node("reservations")).getSelectionModel().selectFirst();return null;});click("approveButton");
                waitFor(()->!node("checkoutButton").isDisabled());click("checkoutButton");
                waitFor(()->!node("returnButton").isDisabled());
                fx(()->{((TextArea)node("note")).setText("电池、存储卡、充电器齐全");return null;});click("returnButton");
                waitFor(()->((TableView<CheckoutReservation>)node("reservations")).getItems().getFirst().status().name().equals("RETURNED"));snapshot("04-checkout");
                click("replacementNavButton");waitFor(()->((ComboBox<?>)node("faultyEquipment")).getItems().size()==3);snapshot("05-replacement");
                logout();login("student_demo","Student@123");waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1);
                assertEquals("RETURNED",fx(()->((TableView<BookingRecord>)node("bookings")).getItems().getFirst().status().name()));
                fx(()->{((ComboBox<?>)node("equipment")).getSelectionModel().selectFirst();((TextArea)node("purpose")).setText("界面测试 · 故障换机");
                    stage.getScene().getRoot().lookupAll(".button").stream().map(n->(Button)n).filter(b->b.getText().equals("提交申请")).findFirst().orElseThrow().fire();return null;});
                waitFor(()->((TableView<?>)node("bookings")).getItems().size()==2 && !node("refreshButton").isDisabled());
                logout();login("admin_demo","Admin@123");
                waitFor(()->((TableView<?>)node("equipmentTable")).getItems().size()==3);
                click("checkoutNavButton");waitFor(()->((TableView<?>)node("reservations")).getItems().size()==2);
                fx(()->{((TableView<?>)node("reservations")).getSelectionModel().selectFirst();return null;});click("approveButton");
                waitFor(()->!node("checkoutButton").isDisabled());click("replacementNavButton");
                waitFor(()->((ComboBox<?>)node("faultyEquipment")).getItems().size()==3);
                fx(()->{((ComboBox<?>)node("faultyEquipment")).getSelectionModel().selectFirst();return null;});
                waitFor(()->!node("reportFaultButton").isDisabled());
                fx(()->{((TextArea)node("reason")).setText("镜头无法对焦");return null;});click("reportFaultButton");
                waitFor(()->((TableView<?>)node("affectedReservations")).getItems().size()==1 && !node("affectedReservations").isDisabled());
                fx(()->{((TableView<?>)node("affectedReservations")).getSelectionModel().selectFirst();return null;});
                waitFor(()->((TableView<?>)node("candidates")).getItems().size()==1);snapshot("05-replacement");
                logout();login("student_demo","Student@123");
                waitFor(()->((TableView<?>)node("bookings")).getItems().size()==2);
                fx(()->{((TableView<?>)node("bookings")).getSelectionModel().selectFirst();return null;});click("replacementButton");
                waitFor(()->javafx.stage.Window.getWindows().stream().anyMatch(w->w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane));
                fx(()->{var pane=(DialogPane)javafx.stage.Window.getWindows().stream()
                    .filter(w->w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane).findFirst().orElseThrow().getScene().getRoot();
                    ((Button)pane.lookupButton(ButtonType.OK)).fire();return null;});
                waitFor(()->!node("refreshButton").isDisabled() && ((TableView<BookingRecord>)node("bookings")).getItems().getFirst().status().name().equals("APPROVED"));
                assertEquals("CAM-02",fx(()->((TableView<BookingRecord>)node("bookings")).getItems().getFirst().assetCode()));snapshot("06-replaced-booking");
            } finally {
                fx(()->{if(stage!=null)stage.close();UserSession.signOut();return null;});
                Platform.exit();System.clearProperty("camera.db.config");if(config!=null)Files.deleteIfExists(config);
            }
        }
    }
}
