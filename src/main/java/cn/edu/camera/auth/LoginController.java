package cn.edu.camera.auth;

import cn.edu.camera.CameraLoanApp;
import cn.edu.camera.ui.UiMotion;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class LoginController {
    @FXML private VBox loginCard;
    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private Button loginButton;
    @FXML private Label message;
    @FXML private void initialize() { UiMotion.playLoginIntro(loginCard); }
    @FXML private void login() {
        String name=username.getText(); char[] secret=password.getText().toCharArray();
        loginButton.setDisable(true); username.setDisable(true); password.setDisable(true);
        message.setText("正在登录…");
        Task<UserSession> task=new Task<>() {
            @Override protected UserSession call() throws Exception { return new AuthService().login(name,secret); }
        };
        task.setOnSucceeded(e -> {
            UserSession.signIn(task.getValue()); password.clear();
            try { CameraLoanApp.show((Stage)loginButton.getScene().getWindow(),"main"); }
            catch(Exception ex) { UserSession.signOut(); failed("主页面加载失败："+ex.getMessage()); }
        });
        task.setOnFailed(e -> failed(task.getException().getMessage()));
        Thread thread=new Thread(task,"login-database"); thread.setDaemon(true); thread.start();
    }
    private void failed(String text) {
        loginButton.setDisable(false); username.setDisable(false); password.setDisable(false);
        message.setText(text); password.clear();
    }
}
