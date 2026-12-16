package cn.edu.camera.auth;

import cn.edu.camera.CameraLoanApp;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.ui.UiMotion;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/** 身份入口：学生登录/注册，管理员固定账号仅密码登录。 */
public class LoginController {
    @FXML private VBox loginCard;
    @FXML private ToggleButton roleStudent;
    @FXML private ToggleButton roleAdmin;
    @FXML private VBox studentFields;
    @FXML private VBox adminFields;
    @FXML private VBox registerFields;
    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private PasswordField adminPassword;
    @FXML private TextField displayName;
    @FXML private PasswordField confirm;
    @FXML private Button loginButton;
    @FXML private Button registerButton;
    @FXML private Button registerToggle;
    @FXML private Label message;

    private final AuthService auth = new AuthService();
    private final ToggleGroup roles = new ToggleGroup();
    private boolean busy;

    @FXML private void initialize() {
        UiMotion.playLoginIntro(loginCard);
        roleStudent.setToggleGroup(roles);
        roleAdmin.setToggleGroup(roles);
        roles.selectedToggleProperty().addListener((observer, previous, current) -> {
            if (current == null) {
                roles.selectToggle(previous == null ? roleStudent : previous);
                return;
            }
            boolean admin = current == roleAdmin;
            studentFields.setVisible(!admin);
            studentFields.setManaged(!admin);
            adminFields.setVisible(admin);
            adminFields.setManaged(admin);
            if (admin) {
                registerFields.setVisible(false);
                registerFields.setManaged(false);
                registerToggle.setVisible(false);
                registerToggle.setManaged(false);
            } else {
                registerToggle.setVisible(true);
                registerToggle.setManaged(true);
                message.setText("");
            }
            clearSecrets();
        });
    }

    @FXML private void toggleRegister() {
        boolean open = !registerFields.isVisible();
        registerFields.setVisible(open);
        registerFields.setManaged(open);
        registerToggle.setText(open ? "已有账号？返回登录" : "没有账号？立即注册");
        if (!open) { displayName.clear(); confirm.clear(); }
        message.setText("");
    }

    @FXML private void login() {
        if (busy) return;
        boolean admin = roleAdmin.isSelected();
        String name = admin ? AuthService.ADMIN_USERNAME : username.getText();
        char[] secret = (admin ? adminPassword.getText() : password.getText()).toCharArray();
        if (admin && secret.length == 0) { message.setText("请输入管理员密码。"); return; }
        run("正在登录…", () -> admin ? auth.loginAdmin(secret) : auth.loginStudent(name, secret),
                this::enter, "登录失败：");
    }

    @FXML private void register() {
        if (busy) return;
        String account = username.getText(), display = displayName.getText();
        char[] secret = password.getText().toCharArray();
        char[] again = confirm.getText().toCharArray();
        run("正在注册…", () -> auth.register(account, display, secret, again),
                user -> {
                    message.setText("注册成功。");
                    enter(user);
                }, "注册失败：");
    }

    private void enter(UserSession user) {
        UserSession.signIn(user);
        clearSecrets();
        try {
            CameraLoanApp.show((Stage) loginButton.getScene().getWindow(), "main");
        } catch (Exception ex) {
            UserSession.signOut();
            message.setText("主页面加载失败：" + BackgroundTasks.message(ex));
            setBusy(false);
        }
    }

    private <T> void run(String status, Callable<T> operation, Consumer<T> onSuccess,
                         String failurePrefix) {
        setBusy(true);
        message.setText(status);
        BackgroundTasks.run("login-database", operation, value -> {
            setBusy(false);
            onSuccess.accept(value);
        }, error -> {
            setBusy(false);
            message.setText(failurePrefix + BackgroundTasks.message(error));
            clearSecrets();
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        loginButton.setDisable(value);
        registerButton.setDisable(value);
        roleStudent.setDisable(value);
        roleAdmin.setDisable(value);
        username.setDisable(value);
        password.setDisable(value);
        adminPassword.setDisable(value);
        displayName.setDisable(value);
        confirm.setDisable(value);
    }

    private void clearSecrets() {
        password.clear();
        adminPassword.clear();
        confirm.clear();
    }
}
