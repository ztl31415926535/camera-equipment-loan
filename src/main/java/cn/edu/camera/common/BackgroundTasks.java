package cn.edu.camera.common;

import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.concurrent.Task;

/** Runs blocking database work on a daemon thread and reports the result on the FX thread. */
public final class BackgroundTasks {
    private BackgroundTasks() {}

    public static <T> void run(String threadName, Callable<T> operation,
                               Consumer<T> onSuccess, Consumer<Throwable> onFailure) {
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception { return operation.call(); }
        };
        task.setOnSucceeded(event -> onSuccess.accept(task.getValue()));
        task.setOnFailed(event -> onFailure.accept(task.getException()));
        Thread worker = new Thread(task, threadName);
        worker.setDaemon(true);
        worker.start();
    }

    /** Short, human readable form of an exception for status labels. */
    public static String message(Throwable error) {
        if (error == null) return "未知错误。";
        String text = error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }
}
