package cn.edu.camera.booking;

import cn.edu.camera.auth.UserSession;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;

/** Shared lifecycle for member 2's pages. SQL always runs outside the FX thread. */
public abstract class StudentPageController implements AutoCloseable {
    @FXML protected Pane controls;
    @FXML protected Label result;
    protected final UserSession user = UserSession.current();
    protected final BookingService service = new BookingService(user.username());
    protected boolean busy;
    protected boolean disposed;

    protected StudentPageController() {
        if (!"STUDENT".equals(user.role())) throw new IllegalArgumentException("请使用学生账号打开预约页面。");
    }

    protected <T> void execute(Callable<T> operation, Consumer<T> success, String failure) {
        if (busy || disposed) return;
        setBusy(true);
        message("正在处理，请稍候…", false);
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception { return operation.call(); }
        };
        task.setOnSucceeded(e -> {
            if (disposed) return;
            setBusy(false);
            success.accept(task.getValue());
        });
        task.setOnFailed(e -> {
            if (disposed) return;
            setBusy(false);
            Throwable error = task.getException();
            message(failure + (error instanceof IllegalArgumentException ? " " + error.getMessage()
                    : " 请确认数据库连接正常，刷新后重试。"), true);
            // Keep technical diagnostics out of the student-facing page.
            if (!(error instanceof IllegalArgumentException)) error.printStackTrace();
        });
        Thread thread = new Thread(task, "student-page-database");
        thread.setDaemon(true);
        thread.start();
    }

    protected void setBusy(boolean value) {
        busy = value;
        controls.setDisable(value);
    }

    protected void message(String text, boolean error) {
        showNotice(result, text, error);
    }

    protected static void showNotice(Label result, String text, boolean error) {
        result.setText(text);
        result.setVisible(text != null && !text.isBlank()); result.setManaged(result.isVisible());
        result.getStyleClass().remove("student-error");
        if (error) result.getStyleClass().add("student-error");
    }

    @Override public void close() { disposed = true; }
}
