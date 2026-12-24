package cn.edu.camera.auth;

import cn.edu.camera.CameraLoanApp;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.ui.UiMotion;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/** 身份入口：学生登录/注册，管理员固定账号仅密码登录。 */
public class LoginController {
    @FXML private VBox loginCard;
    @FXML private Label formTitle;
    @FXML private Label formSubtitle;
    @FXML private VBox roleSection;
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
    @FXML private Label usernameError;
    @FXML private Label passwordError;
    @FXML private Label adminPasswordError;
    @FXML private Label confirmError;
    @FXML private Label displayNameError;
    @FXML private Button loginButton;
    @FXML private Button registerButton;
    @FXML private Button registerToggle;
    @FXML private Label message;

    private final AuthService auth = new AuthService();
    private final ToggleGroup roles = new ToggleGroup();
    private final AuthUiState state = new AuthUiState();

    @FXML private void initialize() {
        loginCard.getStylesheets().add(
                Objects.requireNonNull(getClass().getResource("/styles/login.css")).toExternalForm());
        UiMotion.playLoginIntro(loginCard);
        roleStudent.setToggleGroup(roles);
        roleAdmin.setToggleGroup(roles);
        roles.selectedToggleProperty().addListener((observer, previous, current) -> roleChanged(previous, current));
        watchInput(username);
        watchInput(password);
        watchInput(adminPassword);
        watchInput(displayName);
        watchInput(confirm);
        roles.selectToggle(roleStudent);
        syncView();
    }

    private void watchInput(TextInputControl input) {
        input.textProperty().addListener((observer, previous, current) -> {
            if (state.inputChanged()) syncView();
        });
    }

    private void roleChanged(Toggle previous, Toggle current) {
        if (current == null) {
            roles.selectToggle(previous == null ? roleStudent : previous);
            return;
        }
        AuthUiState.Role next = current == roleAdmin ? AuthUiState.Role.ADMIN : AuthUiState.Role.STUDENT;
        if (!state.chooseRole(next) && state.role() != next) {
            roles.selectToggle(state.role() == AuthUiState.Role.ADMIN ? roleAdmin : roleStudent);
            return;
        }
        syncView();
    }

    @FXML private void toggleRegister() {
        if (!state.toggleMode()) return;
        syncView();
        if (state.isAdminLogin()) adminPassword.requestFocus(); else username.requestFocus();
    }

    /** Enter in any input follows the active view, never the hidden button. */
    @FXML private void submit() {
        if (state.isRegister()) register(); else login();
    }

    @FXML private void login() {
        if (state.isBusy() || state.isRegister()) return;
        boolean admin = state.isAdminLogin();
        String name = admin ? AuthService.ADMIN_USERNAME : username.getText();
        String secretText = admin ? adminPassword.getText() : password.getText();
        if (admin && secretText.isEmpty()) {
            showFailure(AuthUiState.Field.ADMIN_PASSWORD, "请输入管理员密码。");
            return;
        }
        char[] secret = secretText.toCharArray();
        run("正在登录…", () -> admin ? auth.loginAdmin(secret) : auth.loginStudent(name, secret),
                this::enter, "登录失败：");
    }

    @FXML private void register() {
        if (state.isBusy() || !state.isRegister()) return;
        String account = username.getText();
        String display = displayName.getText();
        char[] secret = password.getText().toCharArray();
        char[] again = confirm.getText().toCharArray();
        run("正在注册…", () -> auth.register(account, display, secret, again),
                this::enter, "注册失败：");
    }

    private void enter(UserSession user) {
        UserSession.signIn(user);
        try {
            CameraLoanApp.show((Stage) loginButton.getScene().getWindow(), "main");
            clearSecrets();
        } catch (Exception ex) {
            UserSession.signOut();
            showFailure(AuthUiState.Field.FORM, "主页面加载失败：" + BackgroundTasks.message(ex));
        }
    }

    private <T> void run(String status, Callable<T> operation, Consumer<T> onSuccess,
                         String failurePrefix) {
        if (!state.start(status)) return;
        syncView();
        BackgroundTasks.run("login-database", operation, value -> {
            state.succeed();
            syncView();
            onSuccess.accept(value);
        }, error -> {
            state.fail(BackgroundTasks.message(error), failurePrefix);
            syncView();
            focusErrorField();
        });
    }

    private void showFailure(AuthUiState.Field field, String text) {
        state.fail(field, text);
        syncView();
        focusErrorField();
    }

    private void focusErrorField() {
        if (!state.hasError()) return;
        switch (state.errorField()) {
            case USERNAME -> username.requestFocus();
            case PASSWORD -> password.requestFocus();
            case ADMIN_PASSWORD -> adminPassword.requestFocus();
            case CONFIRM -> confirm.requestFocus();
            case DISPLAY_NAME -> displayName.requestFocus();
            case FORM -> { }
        }
    }

    /** Binds all visibility, copy, default-button and feedback state from one source. */
    private void syncView() {
        formTitle.setText(state.title());
        formSubtitle.setText(state.subtitle());
        show(roleSection, state.showsRoleChoice());
        show(studentFields, state.showsStudentFields());
        show(adminFields, state.showsAdminFields());
        show(registerFields, state.showsRegisterFields());
        show(loginButton, state.showsLoginButton());
        show(registerButton, state.showsRegisterButton());
        show(registerToggle, state.showsModeSwitch());
        registerToggle.setText(state.switchLinkText());
        loginButton.setDefaultButton(state.loginIsDefault());
        registerButton.setDefaultButton(state.registerIsDefault());

        boolean disabled = state.isBusy();
        loginButton.setDisable(disabled);
        registerButton.setDisable(disabled);
        registerToggle.setDisable(disabled);
        roleStudent.setDisable(disabled);
        roleAdmin.setDisable(disabled);
        username.setDisable(disabled);
        password.setDisable(disabled);
        adminPassword.setDisable(disabled);
        displayName.setDisable(disabled);
        confirm.setDisable(disabled);

        renderFieldError(AuthUiState.Field.USERNAME, usernameError, username);
        renderFieldError(AuthUiState.Field.PASSWORD, passwordError, password);
        renderFieldError(AuthUiState.Field.ADMIN_PASSWORD, adminPasswordError, adminPassword);
        renderFieldError(AuthUiState.Field.CONFIRM, confirmError, confirm);
        renderFieldError(AuthUiState.Field.DISPLAY_NAME, displayNameError, displayName);
        renderFormMessage();
    }

    private void renderFieldError(AuthUiState.Field field, Label label, TextInputControl input) {
        boolean failed = state.hasError() && state.errorField() == field;
        label.setText(failed ? state.errorDisplayText() : "");
        show(label, failed);
        if (failed) {
            if (!input.getStyleClass().contains("field-invalid")) input.getStyleClass().add("field-invalid");
        } else {
            input.getStyleClass().remove("field-invalid");
        }
    }

    private void renderFormMessage() {
        String text = "";
        String style = null;
        if (state.hasError() && state.errorField() == AuthUiState.Field.FORM) {
            text = state.errorDisplayText();
            style = "form-error";
        } else if (!state.statusText().isBlank()) {
            text = state.statusText();
            style = "form-hint";
        }
        message.setText(text);
        show(message, !text.isEmpty());
        message.getStyleClass().removeAll("form-error", "form-hint", "form-ok");
        if (style != null) message.getStyleClass().add(style);
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void clearSecrets() {
        password.clear();
        adminPassword.clear();
        confirm.clear();
    }
}
