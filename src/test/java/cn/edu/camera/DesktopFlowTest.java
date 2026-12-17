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
    private Stage bookingPopup() {
        return javafx.stage.Window.getWindows().stream()
                .filter(w -> w instanceof Stage s && s.getOwner() == stage && "bookingForm".equals(s.getScene().getRoot().getId()))
                .map(Stage.class::cast).findFirst().orElse(null);
    }
    private DialogPane faultPicker() {
        return dialogWith("faultPickerTable");
    }

    private DialogPane dialogWith(String nodeId) {
        return javafx.stage.Window.getWindows().stream()
                .filter(w -> w.isShowing() && w.getScene() != null)
                .map(w -> w.getScene().getRoot())
                .filter(root -> root instanceof DialogPane && root.lookup("#" + nodeId) != null)
                .map(DialogPane.class::cast)
                .findFirst().orElse(null);
    }

    private <T extends javafx.scene.Node> T node(String id) {
        var dialog = bookingPopup();
        var scene = (dialog == null ? stage : dialog).getScene();
        scene.getRoot().applyCss();
        return (T)scene.lookup("#"+id);
    }
    private void openEquipment(boolean last) throws Exception {
        openRow("#equipmentTable",last);
    }
    private void openRow(String selector, boolean last) throws Exception {
        fx(() -> {
            stage.getScene().getRoot().layout();
            TableView<?> table = (TableView<?>) stage.getScene().lookup(selector);
            table.layout();
            int index = last ? table.getItems().size()-1 : 0;
            var row = table.lookupAll(".table-row-cell").stream().map(n -> (TableRow<?>) n)
                    .filter(r -> !r.isEmpty() && r.getIndex() == index).findFirst().orElseThrow();
            row.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_CLICKED, row.localToScene(8,8)));
            return null;
        });
        waitFor(() -> bookingPopup()!=null && node("reservationCalendar")!=null);
        assertTrue(fx(() -> ((TextArea)node("purpose")).getText().isEmpty() && node("submitButton").isDisabled()));
    }
    private void click(String id) throws Exception {fx(()->{((Button)node(id)).fire();return null;});}
    private void snapshot(String name) throws Exception {
        fx(()->{
            var root=(bookingPopup()==null?stage:bookingPopup()).getScene().getRoot();root.applyCss();root.layout();var image=root.snapshot(null,null);
            int w=(int)image.getWidth(),h=(int)image.getHeight();var out=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));
            Path file=Path.of("target","previews",name+".png");Files.createDirectories(file.getParent());
            javax.imageio.ImageIO.write(out,"png",file.toFile());return null;
        });
    }
    private void verifyCalendarGestures() {
        var calendar=new cn.edu.camera.calendar.ReservationCalendar();
        var day=java.time.LocalDate.now().plusDays(2);
        calendar.setStartDate(day);
        stage.setScene(new javafx.scene.Scene(calendar,1000,600));stage.show();
        calendar.applyCss();calendar.layout();
        java.util.function.BiConsumer<String,String> drag=(firstId,lastId)->{
            calendar.applyCss();calendar.layout();
            var a=calendar.lookup("#"+firstId);var b=calendar.lookup("#"+lastId);
            var grid=(javafx.scene.layout.GridPane)a.getParent();
            var start=a.localToScene(10,10);var end=b.localToScene(10,10);
            grid.getOnMousePressed().handle(mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED,start));
            grid.getOnMouseDragged().handle(mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED,end));
            grid.getOnMouseReleased().handle(mouse(javafx.scene.input.MouseEvent.MOUSE_RELEASED,end));
        };
        drag.accept("slot-"+day+"-12","slot-"+day.plusDays(1)+"-3");
        assertEquals(day.atTime(14,0),calendar.selectedWindow().start());
        assertEquals(day.plusDays(1).atTime(10,0),calendar.selectedWindow().end());
        drag.accept("slot-"+day.plusDays(1)+"-3","slot-"+day+"-12");
        assertEquals(day.atTime(14,0),calendar.selectedWindow().start());
        calendar.setBusySlots(java.util.List.of(new cn.edu.camera.calendar.BusySlot(day.atTime(16,0),day.atTime(17,0),cn.edu.camera.model.ReservationStatus.APPROVED)));
        drag.accept("slot-"+day+"-12","slot-"+day.plusDays(1)+"-3");
        assertNull(calendar.selectedWindow());
        calendar.clearSelection();assertNull(calendar.selectedWindow());
    }
    private void choosePeriod() throws Exception {
        var day=java.time.LocalDate.now().plusDays(1);
        String start="slot-"+day+"-12", end="slot-"+day+"-15";
        waitFor(()->node(start)!=null && !node(start).getStyleClass().contains("disabled"));
        fx(()->{
            bookingPopup().getScene().getRoot().layout();
            var first=node(start);var last=node(end);
            var grid=(javafx.scene.layout.GridPane)first.getParent();
            var a=first.localToScene(first.getBoundsInLocal().getWidth()/2,first.getBoundsInLocal().getHeight()/2);
            var b=last.localToScene(last.getBoundsInLocal().getWidth()/2,last.getBoundsInLocal().getHeight()/2);
            grid.getOnMousePressed().handle(mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED,a));
            grid.getOnMouseDragged().handle(mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED,b));
            grid.getOnMouseReleased().handle(mouse(javafx.scene.input.MouseEvent.MOUSE_RELEASED,b));
            assertFalse(node("submitButton").isDisabled());
            return null;
        });
    }
    private javafx.scene.input.MouseEvent mouse(javafx.event.EventType<javafx.scene.input.MouseEvent> type,javafx.geometry.Point2D point) {
        return new javafx.scene.input.MouseEvent(type,point.getX(),point.getY(),point.getX(),point.getY(),javafx.scene.input.MouseButton.PRIMARY,1,false,false,false,false,true,false,false,false,false,false,null);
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
                fx(()->{stage=new Stage();verifyCalendarGestures();new CameraLoanApp().start(stage);return null;});snapshot("01-login");
                login("student_demo","Student@123");
                waitFor(()->!((TableView<?>)node("equipmentTable")).getItems().isEmpty());
                assertFalse(fx(()->node("equipmentButton").isVisible()));
                assertTrue(fx(()->node("rankingSlot").isManaged()));
                fx(()->{((ComboBox<String>)node("category")).setValue("TRIPOD");return null;});
                assertEquals(1,fx(()->((TableView<?>)node("equipmentTable")).getItems().size()));
                fx(()->{((ComboBox<String>)node("category")).setValue("CAMERA");((ComboBox<String>)node("model")).setValue("CAMERA");return null;});
                assertEquals(2,fx(()->((TableView<?>)node("equipmentTable")).getItems().size()));
                fx(()->{((TextField)node("keyword")).setText("不存在的器材");return null;});
                assertNull(fx(()->node("submitButton")));
                assertTrue(fx(()->node("equipmentTable").getBoundsInLocal().getHeight() >= 340));
                assertFalse(fx(()->node("equipmentTable").lookupAll(".scroll-bar").stream()
                        .anyMatch(n -> n.isVisible() && ((ScrollBar)n).getOrientation()==javafx.geometry.Orientation.HORIZONTAL)));
                fx(()->{((TextField)node("keyword")).clear();return null;});
                openEquipment(false);
                choosePeriod();
                click("checkButton");
                waitFor(()->((Label)node("formResult")).getText().contains("可申请"));
                fx(()->{((TextArea)node("purpose")).setText("放弃的申请");return null;});
                snapshot("02-calendar");
                click("cancelBooking");
                waitFor(()->bookingPopup()==null);
                assertEquals(2,fx(()->((TableView<?>)node("equipmentTable")).getItems().size()));
                openEquipment(false);
                fx(()->{((TextArea)node("purpose")).setText("界面测试 · 学院活动拍摄");
                    return null;}); choosePeriod();click("submitButton");
                waitFor(()->bookingPopup()==null && ((Label)node("result")).getText().contains("已提交"));assertNull(fx(()->node("purpose")));assertNull(fx(()->((TableView<?>)node("equipmentTable")).getSelectionModel().getSelectedItem()));snapshot("02-booking"); click("myBookingsButton"); waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1);
                logout();login("admin_demo","Admin@123");
                waitFor(()->((TableView<?>)node("equipmentTable")).getItems().size()==3);snapshot("03-equipment"); click("statisticsButton");waitFor(()->!node("refreshButton").isDisabled());assertEquals("3",fx(()->((Label)node("metricEquipment")).getText()),fx(()->((Label)node("feedback")).getText()));snapshot("07-statistics");
                click("checkoutNavButton");waitFor(()->((TableView<?>)node("reservations")).getItems().size()==1);
                fx(()->{((TableView<?>)node("reservations")).getSelectionModel().selectFirst();return null;});click("approveButton");
                waitFor(()->!node("checkoutButton").isDisabled());click("checkoutButton");
                waitFor(()->!node("returnButton").isDisabled());
                fx(()->{((TextArea)node("note")).setText("电池、存储卡、充电器齐全");return null;});click("returnButton");
                waitFor(()->((TableView<CheckoutReservation>)node("reservations")).getItems().getFirst().status().name().equals("RETURNED"));snapshot("04-checkout");
                click("replacementNavButton");
                waitFor(()->node("pickEquipmentButton") != null);
                snapshot("05-replacement");
                logout();login("student_demo","Student@123");click("myBookingsButton"); waitFor(()->!node("refreshButton").isDisabled()); fx(()->{((ComboBox<cn.edu.camera.booking.StudentFilters.Scope>)node("scope")).setValue(cn.edu.camera.booking.StudentFilters.Scope.ALL);return null;}); waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1);
                assertEquals("RETURNED",fx(()->((TableView<BookingRecord>)node("bookings")).getItems().getFirst().status().name()));
                click("bookingButton"); waitFor(()->!((TableView<?>)node("equipmentTable")).getItems().isEmpty());
                waitFor(()->!((TableView<?>)node("rankingSlot").lookup(".table-view")).getItems().isEmpty());
                openRow("#rankingSlot .table-view", false);
                click("cancelBooking");
                waitFor(()->bookingPopup()==null);
                openRow("#rankingSlot .table-view", false);
                fx(()->{((TextArea)node("purpose")).setText("界面测试 · 故障换机");
                    return null;}); choosePeriod();click("submitButton");
                waitFor(()->bookingPopup()==null && ((Label)node("result")).getText().contains("已提交"));
                logout();login("admin_demo","Admin@123");
                waitFor(()->((TableView<?>)node("equipmentTable")).getItems().size()==3);
                click("checkoutNavButton");waitFor(()->((TableView<?>)node("reservations")).getItems().size()==2);
                fx(()->{((TableView<?>)node("reservations")).getSelectionModel().selectFirst();return null;});click("approveButton");
                waitFor(()->!node("checkoutButton").isDisabled());click("replacementNavButton");
                click("pickEquipmentButton");
                waitFor(()->faultPicker() != null);
                fx(()->{
                    var picker = faultPicker();
                    ((TextField)picker.lookup("#faultPickerKeyword")).setText("CAM-01");
                    var table = (TableView<?>)picker.lookup("#faultPickerTable");
                    assertEquals(1, table.getItems().size());
                    table.getSelectionModel().selectFirst();
                    ((Button)picker.lookup("#faultPickerConfirm")).fire();
                    return null;
                });
                waitFor(()->!node("reportFaultButton").isDisabled());
                assertEquals(1, fx(()->((TableView<?>)node("affectedReservations")).getItems().size()));
                fx(()->{((TextArea)node("reason")).setText("镜头无法对焦");return null;});Platform.runLater(()->((Button)node("reportFaultButton")).fire());
                waitFor(()->javafx.stage.Window.getWindows().stream().anyMatch(w->w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane));
                fx(()->{var pane=(DialogPane)javafx.stage.Window.getWindows().stream().filter(w->w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane).findFirst().orElseThrow().getScene().getRoot();((Button)pane.lookupButton(pane.getButtonTypes().stream().filter(t->t.getButtonData()==ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow())).fire();return null;});
                waitFor(()->((TableView<?>)node("affectedReservations")).getItems().size()==1 && !node("affectedReservations").isDisabled());
                waitFor(()->node("workflowStepOne").getStyleClass().contains("workflow-step-active"));
                assertTrue(fx(()->((Label)node("result")).getText().contains("本次新增待换机 1 条")));
                assertTrue(fx(()->node("reportFaultButton").isDisabled()));
                assertEquals(1, fx(()->((TableView<?>)node("affectedReservations")).getItems().size()));
                assertNull(fx(()->node("candidates")));
                snapshot("05-replacement");
                logout();login("student_demo","Student@123");
                waitFor(()->node("maintenanceBanner").isVisible());
                assertTrue(fx(()->((Label)node("maintenanceBreakdown")).getText().contains("待换机 1 条")));
                fx(()->{((Hyperlink)node("maintenanceLink")).fire();return null;});
                waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1);
                assertEquals("全部状态", fx(()->((ComboBox<?>)node("status")).getValue().toString()));
                assertEquals(0, fx(()->((TableView<?>)node("bookings")).getSelectionModel().getSelectedIndex()));
                click("replacementButton");
                waitFor(()->{
                    var pane = dialogWith("replacementPickerTable");
                    return pane != null && ((TableView<?>)pane.lookup("#replacementPickerTable")).getItems().size()==1;
                });
                fx(()->{
                    var pane = dialogWith("replacementPickerTable");
                    var confirm = (Button)pane.lookup("#replacementPickerConfirm");
                    assertTrue(confirm.isDisabled());
                    ((TableView<?>)pane.lookup("#replacementPickerTable")).getSelectionModel().selectFirst();
                    confirm.fire();
                    return null;
                });
                waitFor(()->!node("refreshButton").isDisabled() && ((Label)node("result")).getText().contains("换机成功"));
                waitFor(()->!node("refreshButton").isDisabled() && ((TableView<BookingRecord>)node("bookings")).getItems().getFirst().status().name().equals("APPROVED"));
                assertEquals("CAM-02",fx(()->((TableView<BookingRecord>)node("bookings")).getItems().getFirst().assetCode()));snapshot("06-replaced-booking");
                click("bookingButton");waitFor(()->!node("refreshButton").isDisabled());
                openEquipment(true); fx(()->{((TextArea)node("purpose")).setText("取消流程核查");return null;});
                choosePeriod();click("submitButton");waitFor(()->bookingPopup()==null && ((Label)node("result")).getText().contains("已提交"));
                click("myBookingsButton");waitFor(()->((TableView<?>)node("bookings")).getItems().size()==2);
                fx(()->{((TableView<?>)node("bookings")).getSelectionModel().selectFirst();return null;});
                Platform.runLater(()->((Button)node("cancelButton")).fire());
                waitFor(()->javafx.stage.Window.getWindows().stream().anyMatch(w->w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane));
                fx(()->{var pane=(DialogPane)javafx.stage.Window.getWindows().stream().filter(w->w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane).findFirst().orElseThrow().getScene().getRoot();((Button)pane.lookupButton(pane.getButtonTypes().stream().filter(t->t.getButtonData()==ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow())).fire();return null;});
                waitFor(()->((Label)node("result")).getText().contains("已取消"));
                assertEquals("CANCELLED",fx(()->((TableView<BookingRecord>)node("bookings")).getSelectionModel().getSelectedItem().status().name()));
                db.execute("UPDATE reservation SET status='PENDING' WHERE status='CANCELLED'");
                db.execute("UPDATE equipment SET status='MAINTENANCE' WHERE asset_code='TRI-01'");
                click("bookingButton");
                waitFor(() -> node("maintenanceBanner").isVisible());
                assertTrue(fx(() -> ((Label)node("maintenanceBreakdown")).getText().contains("待审批 1 条")));
                fx(()->{((Hyperlink)node("maintenanceLink")).fire();return null;});
                waitFor(()->((TableView<?>)node("bookings")).getItems().size()==2);
                assertEquals("全部状态", fx(()->((ComboBox<?>)node("status")).getValue().toString()));
                assertEquals("TRI-01", fx(()->((TableView<BookingRecord>)node("bookings")).getSelectionModel().getSelectedItem().assetCode()));
                fx(()->{
                    var filters = (ComboBox<?>)node("status");
                    int affected = filters.getItems().stream().map(Object::toString).toList().indexOf("受故障影响");
                    assertTrue(affected >= 0);
                    filters.getSelectionModel().select(affected);
                    assertEquals(1, ((TableView<?>)node("bookings")).getItems().size());
                    return null;
                });
            } finally {
                fx(()->{if(stage!=null)stage.close();UserSession.signOut();return null;});
                Platform.exit();System.clearProperty("camera.db.config");if(config!=null)Files.deleteIfExists(config);
            }
        }
    }
}
