package cn.edu.camera;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

class DesktopSmokeTest {
    @Test
    @EnabledIfSystemProperty(named = "desktopSmoke", matches = "true")
    void loadsAllScreens() throws Exception {
        var completed = new CompletableFuture<Void>();
        Platform.startup(() -> {
            try {
                for (String name : new String[]{"main", "equipment", "booking", "checkout", "replacement"}) {
                    var stage = new Stage();
                    if (name.equals("main")) {
                        new CameraLoanApp().start(stage);
                    } else {
                        Parent page = FXMLLoader.load(getClass().getResource("/views/" + name + ".fxml"));
                        stage.setScene(new Scene(page, 1000, 700));
                    }
                    stage.show();
                    Parent root = stage.getScene().getRoot();
                    root.applyCss();
                    root.layout();
                    stage.close();
                }
                completed.complete(null);
            } catch (Throwable ex) {
                completed.completeExceptionally(ex);
            }
        });
        try {
            completed.get(30, TimeUnit.SECONDS);
        } finally {
            Platform.exit();
        }
    }
}
