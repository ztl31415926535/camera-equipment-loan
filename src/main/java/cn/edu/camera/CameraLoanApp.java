package cn.edu.camera;

import cn.edu.camera.ui.UiMotion;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class CameraLoanApp extends Application {
    public static void show(Stage stage, String page) throws Exception {
        Parent root=FXMLLoader.load(CameraLoanApp.class.getResource("/views/"+page+".fxml"));
        UiMotion.installButtonFeedback(root);
        Scene scene=new Scene(root,1180,800);
        scene.getStylesheets().add(CameraLoanApp.class.getResource("/styles/app.css").toExternalForm());
        stage.setTitle("学院摄影器材预约与借还系统");
        stage.setScene(scene); stage.setMinWidth(1080); stage.setMinHeight(740); stage.show();
    }
    @Override public void start(Stage stage) throws Exception { show(stage,"login"); }
    public static void main(String[] args) { launch(args); }
}
