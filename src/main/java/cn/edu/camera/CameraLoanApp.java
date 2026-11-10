package cn.edu.camera;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class CameraLoanApp extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        Parent root = FXMLLoader.load(CameraLoanApp.class.getResource("/views/main.fxml"));
        stage.setTitle("学院摄影器材预约与借还系统");
        stage.setScene(new Scene(root, 1000, 700));
        stage.setMinWidth(850);
        stage.setMinHeight(600);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
