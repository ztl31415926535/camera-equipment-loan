package cn.edu.camera;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.booking.BookingRecord;
import cn.edu.camera.checkout.CheckoutReservation;
import java.nio.file.*;
import java.util.List;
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
    private DialogPane openDialog() {
        return javafx.stage.Window.getWindows().stream()
                .filter(w -> w.isShowing() && w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane)
                .map(w -> (DialogPane) w.getScene().getRoot()).findFirst().orElse(null);
    }
    private void fireDialogButton(ButtonBar.ButtonData data) throws Exception {
        fx(() -> {
            var pane = openDialog();
            assertNotNull(pane, "确认对话框未显示");
            var type = pane.getButtonTypes().stream().filter(t -> t.getButtonData()==data).findFirst().orElseThrow();
            ((Button) pane.lookupButton(type)).fire();
            return null;
        });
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
    private void awaitMetrics(boolean recent) throws Exception {
        var data = new cn.edu.camera.stats.StatisticsService().load(recent);
        waitFor(() -> Long.toString(data.equipmentTotal()).equals(((Label)node("metricEquipment")).getText())
                && Long.toString(data.maintenanceTotal()).equals(((Label)node("metricMaintenance")).getText())
                && Long.toString(data.borrowTotal()).equals(((Label)node("metricBorrows")).getText())
                && Long.toString(data.faultTotal()).equals(((Label)node("metricFaults")).getText()));
    }
    private void openRanking() throws Exception {
        fx(() -> { ((TitledPane) node("rankingPane")).setExpanded(true); return null; });
        waitFor(() -> node("rankingSlot").lookup(".rank-interactive") != null);
        fx(() -> {
            var row = node("rankingSlot").lookup(".rank-interactive");
            row.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_CLICKED, row.localToScene(8,8)));
            return null;
        });
        waitFor(() -> bookingPopup()!=null && node("reservationCalendar")!=null);
    }
    private void openRow(String selector, boolean last) throws Exception {
        fx(() -> {
            stage.getScene().getRoot().layout();
            TableView<?> table = (TableView<?>) stage.getScene().lookup(selector);
            table.layout();
            int index = last ? table.getItems().size()-1 : 0;
            var row = table.lookupAll(".table-row-cell").stream().map(n -> (TableRow<?>) n)
                    .filter(r -> !r.isEmpty() && r.getIndex() == index).findFirst().orElseThrow();
            row.applyCss(); row.layout();
            var book = row.lookupAll(".button").stream().map(n -> (Button) n)
                    .filter(b -> "预约".equals(b.getText())).findFirst().orElseThrow();
            assertTrue(book.isVisible() && !book.isDisabled(), "行内预约按钮应可见且可用");
            book.fire();
            return null;
        });
        waitFor(() -> bookingPopup()!=null && node("reservationCalendar")!=null);
        assertTrue(fx(() -> ((TextArea)node("purpose")).getText().isEmpty() && node("submitButton").isDisabled()));
    }
    private void click(String id) throws Exception {fx(()->{((Button)node(id)).fire();return null;});}
    /** 会打开 showAndWait 确认框的操作必须异步触发，再由测试点击确认，避免阻塞 FX 线程。 */
    private void clickAndConfirm(String id) throws Exception {
        Platform.runLater(() -> ((Button) node(id)).fire());
        waitFor(() -> openDialog() != null);
        fx(() -> {
            var pane = openDialog();
            assertNotNull(pane, "确认对话框未显示");
            var type = pane.getButtonTypes().stream()
                    .filter(t -> t.getButtonData() == ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow();
            ((Button) pane.lookupButton(type)).fire();
            return null;
        });
    }
    private void assertCheckoutActions(String... buttons) throws Exception {
        var expected = java.util.Set.of(buttons);
        fx(() -> {
            for (String id : java.util.List.of("approveButton", "rejectButton", "checkoutButton", "returnButton")) {
                var button = node(id);
                assertEquals(expected.contains(id), !button.isDisabled(), id);
                assertEquals(expected.contains(id), button.isVisible(), id);
                assertEquals(expected.contains(id), button.isManaged(), id);
            }
            return null;
        });
    }
    private void snapshot(String name) throws Exception {
        fx(()->{
            var root=(bookingPopup()==null?stage:bookingPopup()).getScene().getRoot();root.applyCss();root.layout();var image=root.snapshot(null,null);
            int w=(int)image.getWidth(),h=(int)image.getHeight();var out=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));
            Path file=Path.of("target","previews",name+".png");Files.createDirectories(file.getParent());
            javax.imageio.ImageIO.write(out,"png",file.toFile());return null;
        });
    }
    private void assertCheckoutLayout(String label, String... visibleButtons) throws Exception {
        assertCheckoutActions(visibleButtons);
        fx(()->{
            var scene=stage.getScene();var root=scene.getRoot();root.applyCss();root.layout();
            var boxes=new java.util.LinkedHashMap<String,javafx.geometry.Bounds>();
            for(String id:visibleButtons){
                Button button=node(id);var box=button.localToScene(button.getBoundsInLocal());boxes.put(id,box);
                assertTrue(button.isVisible() && button.getWidth()>=button.prefWidth(-1) && button.getHeight()>=32,
                        label+" "+id+"不完整: "+box);
                assertTrue(box.getMinX()>=0 && box.getMinY()>=0 && box.getMaxX()<=scene.getWidth() && box.getMaxY()<=scene.getHeight(),
                        label+" "+id+"超出窗口: "+box+" / "+scene.getWidth()+"x"+scene.getHeight());
            }
            var approve=boxes.get("approveButton");var reject=boxes.get("rejectButton");
            if (approve != null && reject != null) {
                assertEquals(approve.getMinY(),reject.getMinY(),0.5,label+"批准拒绝同一行");
                assertTrue(reject.getMinX()>=approve.getMaxX(),label+"按钮列不重叠");
            }
            assertFalse(node("detailHint").isVisible(),label+"选中记录后仍有空选择提示");
            var scroll=(ScrollPane)node("detailScroll");var scrollBox=scroll.localToScene(scroll.getBoundsInLocal());
            assertTrue(scrollBox.getHeight()>=36,label+"详情区域高度不足");
            var actions = node("actionArea");
            if (actions.isVisible()) {
                var actionBox=actions.localToScene(actions.getBoundsInLocal());
                assertTrue(scrollBox.getMaxY()<=actionBox.getMinY(),label+"详情区域与操作区重叠");
            }
            return null;
        });
    }
    /** 默认窗口刚打开列表时就要完整显示“预约/详情”，不能等用户手动拉伸后才正常。 */
    private void assertEquipmentActionButtons(String label) throws Exception {
        fx(() -> {
            var root = stage.getScene().getRoot(); root.applyCss(); root.layout();
            var table = (TableView<?>) node("equipmentTable"); table.applyCss(); table.layout();
            int checked = 0;
            for (javafx.scene.Node n : table.lookupAll(".table-row-cell")) {
                if (!(n instanceof TableRow<?> row) || row.isEmpty()) continue;
                row.applyCss(); row.layout();
                for (javafx.scene.Node bn : row.lookupAll(".button")) {
                    if (bn instanceof Button b && ("预约".equals(b.getText()) || "详情".equals(b.getText()))) {
                        assertTrue(b.isVisible(), label + " 行内按钮不可见：" + b.getText());
                        assertTrue(b.getWidth() + 0.5 >= b.prefWidth(-1), label + " 行内按钮文字被压缩：" + b.getText()
                                + " 实际宽度=" + b.getWidth() + "，所需宽度=" + b.prefWidth(-1));
                        checked++;
                    }
                }
            }
            assertTrue(checked >= 4, label + " 未检查到可见的预约/详情按钮");
            return null;
        });
    }

    private void assertDetailDialogFits(String label) throws Exception {
        fx(() -> {
            var pane = openDialog();
            assertNotNull(pane, label + "详情弹窗未显示");
            pane.applyCss(); pane.layout();
            var window = pane.getScene().getWindow();
            assertTrue(pane.getWidth() >= 560, label + "详情弹窗被压窄：" + pane.getWidth());
            assertTrue(window.getHeight() + 1 >= pane.getHeight(), label + "详情弹窗高度小于正文所需高度："
                    + window.getHeight() + " / " + pane.getHeight());
            int checked = 0;
            for (javafx.scene.Node n : pane.lookupAll(".label")) {
                if (n instanceof Label l && l.isVisible() && l.getText() != null && !l.getText().isBlank()) {
                    if (l.isWrapText()) {
                        // 换行说明（例如参数读取失败提示）的剩余宽度应容纳全部多行高度，不能按单行 preferredWidth 判断。
                        assertTrue(l.getHeight() + 1 >= l.prefHeight(l.getWidth()), label + "详情换行说明高度不足：" + l.getText());
                    } else {
                        assertTrue(l.getWidth() + 0.5 >= l.prefWidth(-1), label + "详情标签被截断：" + l.getText()
                                + " 实际宽度=" + l.getWidth() + "，所需宽度=" + l.prefWidth(-1));
                    }
                    checked++;
                }
            }
            assertTrue(checked >= 8, label + "详情加载后的字段不足");
            return null;
        });
    }

    private void awaitDetailLoaded() throws Exception {
        waitFor(() -> {
            var pane = openDialog();
            if (pane == null) return false;
            boolean hasBasicField = false, loading = false;
            for (javafx.scene.Node n : pane.lookupAll(".label")) {
                if (n instanceof Label l && l.isVisible() && l.getText() != null) {
                    if ("资产编号".equals(l.getText())) hasBasicField = true;
                    if (l.getText().startsWith("正在读取")) loading = true;
                }
            }
            return hasBasicField && !loading;
        });
    }

    private void closeDetailDialog() throws Exception {
        fx(() -> {
            var pane = openDialog();
            assertNotNull(pane, "详情弹窗已提前关闭");
            var close = pane.getButtonTypes().stream()
                    .filter(t -> t.getButtonData() == ButtonBar.ButtonData.CANCEL_CLOSE).findFirst().orElseThrow();
            ((Button) pane.lookupButton(close)).fire();
            return null;
        });
        waitFor(() -> openDialog() == null);
    }

    private void verifyStudentDetails() throws Exception {
        Button details = fx(() -> {
            var root = stage.getScene().getRoot(); root.applyCss(); root.layout();
            var table = (TableView<?>) node("equipmentTable"); table.applyCss(); table.layout();
            for (javafx.scene.Node n : table.lookupAll(".table-row-cell")) {
                if (!(n instanceof TableRow<?> row) || row.isEmpty()) continue;
                row.applyCss(); row.layout();
                var button = row.lookupAll(".button").stream().filter(b -> b instanceof Button btn && "详情".equals(btn.getText()))
                        .map(Button.class::cast).findFirst().orElse(null);
                if (button != null) return button;
            }
            throw new AssertionError("没有找到学生端行内详情按钮");
        });
        Platform.runLater(details::fire);
        awaitDetailLoaded();
        assertDetailDialogFits("学生端");
        closeDetailDialog();
    }

    private void verifyAdminDetails() throws Exception {
        var row = fx(() -> {
            var root = stage.getScene().getRoot(); root.applyCss(); root.layout();
            var table = (TableView<?>) node("equipmentTable"); table.applyCss(); table.layout();
            for (javafx.scene.Node n : table.lookupAll(".table-row-cell")) {
                if (n instanceof TableRow<?> r && !r.isEmpty()) {
                    r.applyCss(); r.layout();
                    table.getSelectionModel().select(r.getIndex());
                    return r;
                }
            }
            throw new AssertionError("没有找到管理员端器材行");
        });
        Platform.runLater(() -> row.getOnMouseClicked().handle(new javafx.scene.input.MouseEvent(
                javafx.scene.input.MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5,
                javafx.scene.input.MouseButton.PRIMARY, 2, false, false, false, false, true,
                false, false, true, false, false, null)));
        awaitDetailLoaded();
        assertDetailDialogFits("管理员端");
        closeDetailDialog();
    }
    private void verifyControllerExportsMatchFilter() throws Exception {
        Object[] loaded=new Object[2];
        fx(()->{
            var loader=new javafx.fxml.FXMLLoader(getClass().getResource("/views/checkout.fxml"));
            loaded[0]=loader.load();loaded[1]=loader.getController();return null;
        });
        var root=(javafx.scene.Parent)loaded[0];
        @SuppressWarnings("unchecked") var table=(TableView<CheckoutReservation>)root.lookup("#reservations");
        waitFor(()->table.getItems().size()>=3);
        var all=fx(()->List.copyOf(table.getItems()));
        for(String id:new String[]{"filterAll","filterPending","filterFinished","filterApproved"}){
            fx(()->{((ToggleButton)root.lookup("#"+id)).fire();return null;});
            var visible=fx(()->List.copyOf(table.getItems()));
            var expected=all.stream().filter(row->switch(id){
                case "filterPending" -> row.status().name().equals("PENDING");
                case "filterFinished" -> row.expired() || java.util.Set.of("RETURNED","REJECTED","CANCELLED").contains(row.status().name());
                case "filterApproved" -> row.awaitingPickup();
                default -> true;
            }).toList();
            assertEquals(expected,visible,id+" 表格显示与筛选条件不一致");
            assertFalse(visible.isEmpty(),id+" 应有可导出记录");
            assertEquals("显示 "+visible.size()+" / "+all.size()+" 条",fx(()->((Label)root.lookup("#countHint")).getText()),id+" 条数提示不一致");
            Path file=Files.createTempFile(Path.of("target"),"checkout-export-",".csv");
            try{
                var write=loaded[1].getClass().getDeclaredMethod("writeCurrentCsv",Path.class);write.setAccessible(true);
                fx(()->{write.invoke(loaded[1],file);return null;});
                assertEquals("\uFEFF"+cn.edu.camera.checkout.ReservationCsv.toCsv(visible),
                        Files.readString(file,java.nio.charset.StandardCharsets.UTF_8),id+" 导出内容与当前可见行不一致");
            } finally { Files.deleteIfExists(file); }
        }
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
            boolean hasPurpose = !((TextArea) node("purpose")).getText().isBlank();
            assertEquals(!hasPurpose, node("submitButton").isDisabled(), "提交按钮应仅在用途有效且时段已选择时启用");
            return null;
        });
    }
    private javafx.scene.input.MouseEvent mouse(javafx.event.EventType<javafx.scene.input.MouseEvent> type,javafx.geometry.Point2D point) {
        return new javafx.scene.input.MouseEvent(type,point.getX(),point.getY(),point.getX(),point.getY(),javafx.scene.input.MouseButton.PRIMARY,1,false,false,false,false,true,false,false,false,false,false,null);
    }
    private void login(String name,String password) throws Exception {
        boolean admin="admin_demo".equals(name);
        fx(()->{
            ((ToggleButton)node(admin?"roleAdmin":"roleStudent")).setSelected(true);
            if(admin) {((PasswordField)node("adminPassword")).setText(password);}
            else {((TextField)node("username")).setText(name);((PasswordField)node("password")).setText(password);}
            return null;
        });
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
                assertEquipmentActionButtons("默认窗口刚打开列表");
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
                verifyStudentDetails();
                openEquipment(false);
                choosePeriod();
                click("checkButton");
                waitFor(()->((Label)node("formResult")).getText().contains("可申请"));
                fx(()->{((TextArea)node("purpose")).setText("放弃的申请");return null;});
                snapshot("02-calendar");
                Platform.runLater(()->((Button)node("cancelBooking")).fire());
                waitFor(()->openDialog()!=null);
                assertTrue(fx(()->openDialog().getHeaderText().contains("确认放弃")));
                fireDialogButton(ButtonBar.ButtonData.CANCEL_CLOSE);
                waitFor(()->openDialog()==null);
                assertTrue(fx(()->bookingPopup()!=null && "放弃的申请".equals(((TextArea)node("purpose")).getText())));
                Platform.runLater(()->((Button)node("cancelBooking")).fire());
                waitFor(()->openDialog()!=null);
                fireDialogButton(ButtonBar.ButtonData.OK_DONE);
                waitFor(()->bookingPopup()==null && openDialog()==null);
                assertEquals(2,fx(()->((TableView<?>)node("equipmentTable")).getItems().size()));
                openEquipment(false);
                fx(()->{((TextArea)node("purpose")).setText("界面测试 · 学院活动拍摄");
                    return null;}); choosePeriod();click("submitButton");
                waitFor(()->bookingPopup()==null && ((Label)node("result")).getText().contains("已提交"));assertNull(fx(()->node("purpose")));assertNull(fx(()->((TableView<?>)node("equipmentTable")).getSelectionModel().getSelectedItem()));snapshot("02-booking"); click("myBookingsButton"); waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1);
                logout();login("admin_demo","Admin@123");
                waitFor(()->((TableView<?>)node("equipmentTable")).getItems().size()==3);
                verifyAdminDetails();
                snapshot("03-equipment");
                click("statisticsButton");
                waitFor(()->!node("refreshButton").isDisabled()
                        && "3".equals(((Label)node("metricEquipment")).getText()));
                snapshot("07-statistics");
                click("checkoutNavButton");waitFor(()->((TableView<?>)node("reservations")).getItems().size()==1);
                assertTrue(fx(()->node("detailHint").isVisible()));
                assertCheckoutActions();
                fx(()->{((TableView<?>)node("reservations")).getSelectionModel().selectFirst();return null;});
                assertCheckoutLayout("默认窗口", "approveButton", "rejectButton");
                clickAndConfirm("approveButton");
                waitFor(()->!node("checkoutButton").isDisabled());
                assertCheckoutActions("checkoutButton");
                clickAndConfirm("checkoutButton");
                waitFor(()->!node("returnButton").isDisabled());
                double oldW=stage.getWidth(), oldH=stage.getHeight();
                fx(()->{stage.setWidth(1080);stage.setHeight(740);return null;});
                waitFor(()->stage.getScene().getWidth()<1100);
                assertCheckoutLayout("最小窗口", "returnButton");
                fx(()->{stage.setWidth(oldW);stage.setHeight(oldH);return null;});
                waitFor(()->stage.getScene().getWidth()>1170);
                fx(()->{((TextArea)node("note")).setText("电池、存储卡、充电器齐全");return null;});clickAndConfirm("returnButton");
                waitFor(()->((TableView<CheckoutReservation>)node("reservations")).getItems().getFirst().status().name().equals("RETURNED"));
                assertCheckoutLayout("已归还");
                snapshot("04-checkout");
                click("replacementNavButton");
                waitFor(()->node("pickEquipmentButton") != null);
                snapshot("05-replacement");
                logout();login("student_demo","Student@123");click("myBookingsButton"); waitFor(()->!node("refreshButton").isDisabled()); fx(()->{((ComboBox<cn.edu.camera.booking.StudentFilters.Scope>)node("scope")).setValue(cn.edu.camera.booking.StudentFilters.Scope.ALL);return null;}); waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1);
                assertEquals("RETURNED",fx(()->((TableView<BookingRecord>)node("bookings")).getItems().getFirst().status().name()));
                click("bookingButton"); waitFor(()->!((TableView<?>)node("equipmentTable")).getItems().isEmpty());
                openRanking();
                click("cancelBooking");
                waitFor(()->bookingPopup()==null);
                openRanking();
                fx(()->{((TextArea)node("purpose")).setText("界面测试 · 故障换机");
                    return null;}); choosePeriod();click("submitButton");
                waitFor(()->bookingPopup()==null && ((Label)node("result")).getText().contains("已提交"));
                logout();login("admin_demo","Admin@123");
                waitFor(()->((TableView<?>)node("equipmentTable")).getItems().size()==3);
                click("checkoutNavButton");waitFor(()->((TableView<?>)node("reservations")).getItems().size()==2);
                fx(()->{((TableView<?>)node("reservations")).getSelectionModel().selectFirst();return null;});clickAndConfirm("approveButton");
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
                waitFor(()->((TableView<?>)node("bookings")).getItems().size()==1);
                assertEquals("CANCELLED",db.value("SELECT status FROM reservation WHERE status='CANCELLED'"));
                assertNull(fx(()->((TableView<BookingRecord>)node("bookings")).getSelectionModel().getSelectedItem()));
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
                waitFor(()->javafx.stage.Window.getWindows().stream().noneMatch(w->w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane));
                logout(); login("admin_demo","Admin@123");
                waitFor(()->!node("refreshButton").isDisabled());
                verifyControllerExportsMatchFilter();
                click("statisticsButton");
                waitFor(()->!node("refreshButton").isDisabled() && ((Label)node("feedback")).getText().isEmpty() && ((ToggleButton)node("rangeAll")).isSelected());
                awaitMetrics(false);
                snapshot("08-statistics-all");
                String equipmentAll=((Label)node("metricEquipment")).getText();
                String maintenanceAll=((Label)node("metricMaintenance")).getText();
                long borrowsAll=Long.parseLong(((Label)node("metricBorrows")).getText());
                long faultsAll=Long.parseLong(((Label)node("metricFaults")).getText());
                assertTrue(borrowsAll>0 && faultsAll>0);
                fx(()->{((ToggleButton)node("range30")).fire();return null;});
                waitFor(()->!node("refreshButton").isDisabled() && ((Label)node("feedback")).getText().isEmpty() && ((ToggleButton)node("range30")).isSelected());
                awaitMetrics(true);
                snapshot("09-statistics-30");
                assertEquals(equipmentAll,((Label)node("metricEquipment")).getText());
                assertEquals(maintenanceAll,((Label)node("metricMaintenance")).getText());
                assertTrue(Long.parseLong(((Label)node("metricBorrows")).getText())<=borrowsAll);
                assertTrue(Long.parseLong(((Label)node("metricFaults")).getText())<=faultsAll);
            } finally {
                fx(()->{if(stage!=null)stage.close();UserSession.signOut();return null;});
                Platform.exit();System.clearProperty("camera.db.config");if(config!=null)Files.deleteIfExists(config);
            }
        }
    }
}
