package alebuc.torchlight.controller;

import alebuc.torchlight.component.Icons;
import alebuc.torchlight.component.PromptMarquee;
import alebuc.torchlight.component.SettingsWindow;
import alebuc.torchlight.component.Theme;
import alebuc.torchlight.configuration.AppConfiguration;
import alebuc.torchlight.configuration.KafkaProperties;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.model.login.Login;
import alebuc.torchlight.model.login.LoginType;
import alebuc.torchlight.store.CorruptedProfileFileException;
import alebuc.torchlight.store.LoginProfileStore;
import alebuc.torchlight.utils.ErrorMessages;
import javafx.application.Platform;
import javafx.scene.control.TextArea;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.ButtonBar;
import javafx.css.PseudoClass;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.prefs.Preferences;

/**
 * Controller of the login screen: lets the user connect to a Kafka cluster, and manage saved
 * connection profiles stored by {@link LoginProfileStore}.
 */
@Slf4j
public class LoginController {

    private static final PseudoClass INVALID = PseudoClass.getPseudoClass("invalid");

    private static final int MIN_PORT = 1;
    private static final int MAX_PORT = 65535;
    private static final String DEFAULT_HOST = "localhost";
    private static final String DEFAULT_PORT = "9092";
    private static final String LAST_PROFILE_KEY = "lastProfile";

    /**
     * Remembers the last profile used to connect, to preselect it on the next start.
     */
    private final Preferences preferences = Preferences.userNodeForPackage(LoginController.class);

    private final LoginProfileStore profileStore = LoginProfileStore.defaultStore();
    /**
     * {@code true} while a connection attempt runs in the background: the form is disabled
     * and a progress indicator is shown meanwhile.
     */
    private final BooleanProperty connecting = new SimpleBooleanProperty(false);
    /**
     * Set while the profile list is reloaded, so that restoring the selection does not overwrite
     * the form, and the secret typed by the user.
     */
    private boolean reloadingProfiles;

    @FXML
    private ListView<Login> profileListView;
    @FXML
    private VBox formPane;
    @FXML
    private TextField profileName;
    @FXML
    private TextField hostname;
    @FXML
    private TextField port;
    @FXML
    private ChoiceBox<LoginType> loginType;
    @FXML
    private HBox credentialsRow;
    @FXML
    private TextField username;
    @FXML
    private PasswordField secret;
    @FXML
    private CheckBox tls;
    @FXML
    private VBox truststoreField;
    @FXML
    private TextField truststorePath;
    @FXML
    private ProgressIndicator connectionProgress;
    @FXML
    private Label connectionStatus;
    @FXML
    private Button newProfileButton;
    @FXML
    private Button settingsButton;
    @FXML
    private Button deleteProfileButton;
    @FXML
    private Button saveAndConnectButton;
    @FXML
    private Button connectButton;
    @FXML
    private Button cancelConnectionButton;
    @FXML
    private Label profileNameError;
    @FXML
    private Label addressError;
    @FXML
    private Label credentialsError;
    @FXML
    private Label tlsError;
    @FXML
    private HBox otherErrorBox;
    @FXML
    private Label otherError;
    @FXML
    private Hyperlink errorDetailsLink;

    /**
     * Technical details of the last connection failure, shown on demand.
     */
    private String errorDetails;

    /**
     * The connection attempt in progress, {@code null} if none.
     */
    private Task<AnnotationConfigApplicationContext> connection;

    @FXML
    public void initialize() {
        loginType.getItems().addAll(LoginType.values());
        loginType.setConverter(new StringConverter<>() {
            @Override
            public String toString(LoginType loginType) {
                return loginType == null ? "" : loginType.getName();
            }

            @Override
            public LoginType fromString(String string) {
                return LoginType.valueOf(string);
            }
        });
        loginType.valueProperty().addListener((observable, oldValue, newValue) -> updateCredentialsFields(newValue));
        tls.selectedProperty().addListener((observable, oldValue, newValue) -> updateCredentialsFields(loginType.getValue()));
        loginType.setValue(LoginType.DEFAULT);
        updateCredentialsFields(loginType.getValue());

        Label noProfile = new Label("No saved profile yet.\nFill the form, then \"Save & connect\".");
        noProfile.getStyleClass().add("muted");
        noProfile.setWrapText(true);
        profileListView.setPlaceholder(noProfile);
        profileListView.setCellFactory(listView -> new ProfileCell());
        newProfileButton.setGraphic(Icons.ADD.create(16));
        settingsButton.setGraphic(Icons.SETTINGS.create(16));
        // The prompt of the password is longer than its field.
        PromptMarquee.install(secret);
        newProfileButton.disableProperty().bind(connecting);
        profileListView.getSelectionModel().selectedItemProperty().addListener(
                (observable, oldValue, newValue) -> {
                    if (newValue != null && !reloadingProfiles) {
                        fillForm(newValue);
                    }
                });
        deleteProfileButton.disableProperty().bind(
                profileListView.getSelectionModel().selectedItemProperty().isNull().or(connecting));
        profileListView.disableProperty().bind(connecting);
        formPane.disableProperty().bind(connecting);
        // While connecting, Connect and Save & connect give way to Cancel.
        for (Node node : List.of(saveAndConnectButton, connectButton)) {
            node.visibleProperty().bind(connecting.not());
            node.managedProperty().bind(connecting.not());
        }
        connectButton.disableProperty().bind(connecting);
        cancelConnectionButton.visibleProperty().bind(connecting);
        cancelConnectionButton.managedProperty().bind(connecting);
        for (Node node : List.of(connectionProgress, connectionStatus)) {
            node.visibleProperty().bind(connecting);
            node.managedProperty().bind(connecting);
        }

        // An error is about what was typed: it disappears as soon as the form changes.
        for (TextField field : List.of(profileName, hostname, port, username, secret, truststorePath)) {
            field.textProperty().addListener((_, _, _) -> clearErrors());
        }
        loginType.valueProperty().addListener((_, _, _) -> clearErrors());
        tls.selectedProperty().addListener((_, _, _) -> clearErrors());

        loadProfiles();
        selectLastProfile();
    }

    /**
     * Shows an error under the fields it is about, and marks these fields.
     */
    private void showError(Label errorLabel, String message, Node... fields) {
        errorLabel.setText(message);
        Node shown = errorLabel == otherError ? otherErrorBox : errorLabel;
        shown.setVisible(true);
        shown.setManaged(true);
        for (Node field : fields) {
            field.pseudoClassStateChanged(INVALID, true);
        }
    }

    private void clearErrors() {
        for (Node error : List.of(profileNameError, addressError, credentialsError, tlsError, otherErrorBox,
                errorDetailsLink)) {
            error.setVisible(false);
            error.setManaged(false);
        }
        for (Node field : List.of(profileName, hostname, port, username, secret, truststorePath)) {
            field.pseudoClassStateChanged(INVALID, false);
        }
    }

    @FXML
    void onErrorDetailsAction(ActionEvent event) {
        Alert alert = createAlert(Alert.AlertType.INFORMATION, "Technical details", null, ButtonType.CLOSE);
        TextArea text = new TextArea(errorDetails);
        text.setEditable(false);
        text.setWrapText(true);
        text.setPrefRowCount(8);
        alert.getDialogPane().setContent(text);
        alert.showAndWait();
    }

    /**
     * Preselects the last profile used to connect, or fills the form with a local cluster if there is none.
     */
    private void selectLastProfile() {
        String lastProfile = preferences.get(LAST_PROFILE_KEY, null);
        profileListView.getItems().stream()
                .filter(profile -> profile.name().equals(lastProfile))
                .findFirst()
                .ifPresentOrElse(profile -> {
                    profileListView.getSelectionModel().select(profile);
                    profileListView.scrollTo(profile);
                }, this::fillDefaults);
    }

    private void fillDefaults() {
        hostname.setText(DEFAULT_HOST);
        port.setText(DEFAULT_PORT);
    }

    /**
     * Stops the connection attempt in progress and gives the form back.
     */
    @FXML
    void onCancelConnectionAction(ActionEvent event) {
        if (connection != null) {
            connection.cancel(true);
        }
    }

    /**
     * Starts a new profile: clears the form, fills it with a local cluster and moves to the profile name.
     */
    @FXML
    void showSettings() {
        SettingsWindow.show(settingsButton.getScene().getWindow());
    }

    @FXML
    void onNewProfileButtonAction(ActionEvent event) {
        clearForm();
        fillDefaults();
        profileName.requestFocus();
    }

    @FXML
    void onConnectButtonAction(ActionEvent event) {
        connect();
    }

    @FXML
    void onSaveAndConnectButtonAction(ActionEvent event) {
        Optional<Login> login = validateForm();
        if (login.isEmpty()) {
            return;
        }
        try {
            profileStore.save(login.get());
        } catch (CorruptedProfileFileException e) {
            showCorruptedFileAlert(e);
            loadProfiles();
            return;
        } catch (IOException e) {
            log.error("Could not save profile '{}'", login.get().name(), e);
            showAlert(Alert.AlertType.ERROR, "Could not save the profile",
                    "The profile could not be written to " + profileStore.getFile() + ":\n" + e.getMessage());
            return;
        }
        // Keeps the list up to date if the connection fails and the login window stays open.
        loadProfiles(login.get().name());
        connect();
    }

    @FXML
    void onDeleteProfileButtonAction(ActionEvent event) {
        Login selected = profileListView.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        ButtonType delete = new ButtonType("Delete profile", ButtonBar.ButtonData.OK_DONE);
        ButtonType keep = new ButtonType("Keep it", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert confirmation = createAlert(Alert.AlertType.CONFIRMATION, "Delete the profile \u201c%s\u201d?"
                .formatted(selected.name()), "Its host, port, authentication type and username are forgotten. "
                + "The cluster itself is not affected.", delete, keep);
        confirmation.setTitle("Delete profile");
        if (confirmation.showAndWait().filter(delete::equals).isEmpty()) {
            return;
        }
        try {
            profileStore.delete(selected.name());
        } catch (CorruptedProfileFileException e) {
            showCorruptedFileAlert(e);
        } catch (IOException e) {
            log.error("Could not delete profile '{}'", selected.name(), e);
            showAlert(Alert.AlertType.ERROR, "Could not delete the profile",
                    "The profile file " + profileStore.getFile() + " could not be updated:\n" + e.getMessage());
            return;
        }
        loadProfiles();
        clearForm();
        fillDefaults();
    }

    @FXML
    void onBrowseTruststoreAction(ActionEvent event) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select the truststore");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Truststores", "*.pem", "*.crt", "*.cer", "*.p12", "*.pfx", "*.jks"),
                new FileChooser.ExtensionFilter("All files", "*"));
        File file = chooser.showOpenDialog(getWindow());
        if (file != null) {
            truststorePath.setText(file.getAbsolutePath());
        }
    }

    /**
     * Connects to the cluster described by the form, then replaces the login window by the main window.
     * Shared by "Connect" and "Save &amp; connect". The secret is only kept in memory.
     * <p>
     * The cluster is reached on a background thread, so the window stays responsive: the form is disabled
     * and a progress indicator is shown until the attempt succeeds or fails.
     */
    private void connect() {
        String brokerUrl = getBrokerUrl();
        LoginType type = Optional.ofNullable(loginType.getValue()).orElse(LoginType.DEFAULT);
        KafkaProperties kafkaProperties = KafkaProperties.builder()
                .brokerUrl(brokerUrl)
                .loginType(type)
                .username(type.isCredentials() ? username.getText() : null)
                .secret(type.isCredentials() ? secret.getText() : null)
                .tls(tls.isSelected())
                .truststorePath(usesTls(type) ? StringUtils.trimToNull(truststorePath.getText()) : null)
                .build();
        connection = new Task<>() {
            @Override
            protected AnnotationConfigApplicationContext call() {
                AnnotationConfigApplicationContext context = startContext(kafkaProperties);
                if (isCancelled()) {
                    // Cancelled while the cluster was answering: nobody will use this context.
                    context.close();
                    return null;
                }
                return context;
            }
        };
        Task<AnnotationConfigApplicationContext> attempt = connection;
        String profile = StringUtils.trimToNull(profileName.getText());
        attempt.setOnSucceeded(event -> {
            connection = null;
            rememberProfile(profile);
            openMainWindow(attempt.getValue(), brokerUrl);
        });
        attempt.setOnFailed(event -> {
            connection = null;
            onConnectionFailed(brokerUrl, attempt.getException());
        });
        attempt.setOnCancelled(event -> {
            connection = null;
            connecting.set(false);
            log.info("Connection to '{}' cancelled", brokerUrl);
        });
        connectionStatus.setText("Connecting" + describeTarget(brokerUrl) + "…");
        connecting.set(true);
        Thread.ofPlatform().name("torchlight-connection").daemon().start(attempt);
    }

    /**
     * Creates the Spring context and checks that the cluster answers. Runs on a background thread, since
     * an unreachable cluster blocks until the Kafka client times out.
     *
     * @return the started context
     * @throws RuntimeException if the context cannot be started or the cluster does not answer;
     *                          the context is closed in that case
     */
    private static AnnotationConfigApplicationContext startContext(KafkaProperties kafkaProperties) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        try {
            context.getBeanFactory().registerSingleton("kafkaProperties", kafkaProperties);
            context.register(AppConfiguration.class);
            context.refresh();
            context.getBean(KafkaEventConsumer.class).checkConnection();
            return context;
        } catch (RuntimeException e) {
            context.close();
            throw e;
        }
    }

    /**
     * Opens the main window with the started context and closes the login window.
     * The context is closed if the main window cannot be opened.
     */
    private void openMainWindow(AnnotationConfigApplicationContext context, String brokerUrl) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getClassLoader().getResource("ui.fxml"));
            loader.setControllerFactory(context::getBean);
            Parent root = loader.load();
            context.getBean(MainScreenController.class).setConnection(profileName.getText(), brokerUrl);
            Stage stage = new Stage();
            // Reminds which cluster the window is connected to.
            stage.setTitle("Torchlight — " + brokerUrl);
            // Closing the main window stops every reading, and disconnects from the cluster.
            stage.setOnHidden(_ -> {
                context.getBean(MainScreenController.class).closeAllReadings();
                context.close();
            });
            stage.setScene(new Scene(root));
            // Below this size, the filters of a reading and the detail of a message no longer fit.
            stage.setMinWidth(960.0);
            stage.setMinHeight(640.0);
            Theme.apply(stage);
            Stage loginStage = (Stage) connectButton.getScene().getWindow();
            loginStage.close();
            stage.show();
        } catch (IOException | RuntimeException e) {
            context.close();
            onConnectionFailed(brokerUrl, e);
        }
    }

    /**
     * Remembers the profile used to connect, if it is a saved one.
     */
    private void rememberProfile(String name) {
        boolean saved = name != null && profileListView.getItems().stream().anyMatch(p -> p.name().equals(name));
        if (saved) {
            preferences.put(LAST_PROFILE_KEY, name);
        }
    }

    /**
     * Shows why the connection failed, beside the fields to check.
     */
    private void onConnectionFailed(String brokerUrl, Throwable failure) {
        log.warn("Connection to '{}' failed", brokerUrl, failure);
        connecting.set(false);
        ErrorMessages.Message message = ErrorMessages.connection(failure, brokerUrl);
        clearErrors();
        switch (message.cause()) {
            case ADDRESS -> showError(addressError, message.summary(), hostname, port);
            case CREDENTIALS -> showError(credentialsError, message.summary(), username, secret);
            case TLS -> showError(tlsError, message.summary(), truststorePath);
            case OTHER -> showError(otherError, message.summary());
        }
        errorDetails = message.details();
        errorDetailsLink.setVisible(true);
        errorDetailsLink.setManaged(true);
    }

    private static String describeTarget(String brokerUrl) {
        return brokerUrl.isBlank() ? "" : " to " + brokerUrl;
    }

    private String getBrokerUrl() {
        String brokerUrl = hostname.getText().trim();
        if (StringUtils.isNotBlank(port.getText())) {
            brokerUrl += ":" + port.getText().trim();
        }
        return brokerUrl;
    }

    /**
     * Checks the fields required to save a profile.
     *
     * @return the profile to save, or empty if the form is invalid (the user has then been warned)
     */
    private Optional<Login> validateForm() {
        clearErrors();
        String name = StringUtils.trimToEmpty(profileName.getText());
        String host = StringUtils.trimToEmpty(hostname.getText());
        String portText = StringUtils.trimToEmpty(port.getText());
        boolean valid = true;
        if (name.isEmpty()) {
            showError(profileNameError, "Give the profile a name to save it, such as \u201cstaging\u201d.",
                    profileName);
            valid = false;
        }
        int portNumber = parsePort(portText);
        List<String> addressProblems = new ArrayList<>();
        if (host.isEmpty()) {
            addressProblems.add("Enter the host of a broker.");
        }
        if (portNumber < 0) {
            addressProblems.add("The port is a number between %d and %d.".formatted(MIN_PORT, MAX_PORT));
        }
        if (!addressProblems.isEmpty()) {
            showError(addressError, String.join(" ", addressProblems), hostname, port);
            valid = false;
        }
        if (!valid) {
            return Optional.empty();
        }
        LoginType type = Optional.ofNullable(loginType.getValue()).orElse(LoginType.DEFAULT);
        String user = type.isCredentials() ? StringUtils.trimToNull(username.getText()) : null;
        boolean overTls = type.isSasl() && tls.isSelected();
        String truststore = usesTls(type) ? StringUtils.trimToNull(truststorePath.getText()) : null;
        return Optional.of(new Login(name, host, portNumber, type, user, overTls, truststore));
    }

    /**
     * @return the port, or {@code -1} if the text is not an integer between {@value MIN_PORT} and {@value MAX_PORT}
     */
    private static int parsePort(String text) {
        try {
            int value = Integer.parseInt(text);
            return value >= MIN_PORT && value <= MAX_PORT ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void loadProfiles() {
        loadProfiles(null);
    }

    /**
     * Reloads the profile list from the store.
     *
     * @param nameToSelect name of the profile to select after reloading, without filling the form,
     *                     or {@code null} to leave the list unselected
     */
    private void loadProfiles(String nameToSelect) {
        List<Login> profiles;
        try {
            profiles = profileStore.findAll();
        } catch (CorruptedProfileFileException e) {
            profiles = List.of();
            // Deferred so the alert shows up once the login window is displayed.
            Platform.runLater(() -> showCorruptedFileAlert(e));
        } catch (IOException e) {
            log.error("Could not read profiles from {}", profileStore.getFile(), e);
            profiles = List.of();
            String message = "Saved profiles could not be read from " + profileStore.getFile() + ":\n" + e.getMessage();
            Platform.runLater(() -> showAlert(Alert.AlertType.ERROR, "Could not read saved profiles", message));
        }
        reloadingProfiles = true;
        try {
            profileListView.getItems().setAll(profiles);
            profiles.stream()
                    .filter(profile -> profile.name().equals(nameToSelect))
                    .findFirst()
                    .ifPresentOrElse(profileListView.getSelectionModel()::select,
                            profileListView.getSelectionModel()::clearSelection);
        } finally {
            reloadingProfiles = false;
        }
    }

    private void fillForm(Login login) {
        profileName.setText(StringUtils.defaultString(login.name()));
        hostname.setText(StringUtils.defaultString(login.host()));
        port.setText(login.port() > 0 ? String.valueOf(login.port()) : "");
        loginType.setValue(Optional.ofNullable(login.type()).orElse(LoginType.DEFAULT));
        username.setText(StringUtils.defaultString(login.username()));
        tls.setSelected(login.tls());
        truststorePath.setText(StringUtils.defaultString(login.truststorePath()));
        secret.clear();
    }

    private void clearForm() {
        profileListView.getSelectionModel().clearSelection();
        profileName.clear();
        hostname.clear();
        port.clear();
        loginType.setValue(LoginType.DEFAULT);
        username.clear();
        tls.setSelected(false);
        truststorePath.clear();
        secret.clear();
    }

    private void updateCredentialsFields(LoginType type) {
        LoginType effectiveType = Optional.ofNullable(type).orElse(LoginType.DEFAULT);
        boolean credentials = effectiveType.isCredentials();
        show(credentials, credentialsRow);
        username.setDisable(!credentials);
        secret.setDisable(!credentials);
        show(effectiveType.isSasl(), tls);
        show(usesTls(effectiveType), truststoreField);
    }

    private boolean usesTls(LoginType type) {
        return type == LoginType.SSL || (type.isSasl() && tls.isSelected());
    }

    private static void show(boolean visible, Node... nodes) {
        for (Node node : nodes) {
            node.setVisible(visible);
            node.setManaged(visible);
        }
    }

    private void showCorruptedFileAlert(CorruptedProfileFileException e) {
        showAlert(Alert.AlertType.WARNING, "Saved profiles could not be read",
                "The profile file was unreadable. It has been moved to:\n" + e.getBackupFile()
                        + "\n\nStarting with an empty profile list.");
    }

    private void showAlert(Alert.AlertType type, String header, String content) {
        createAlert(type, header, content, ButtonType.OK).showAndWait();
    }

    /**
     * Creates an alert owned by the login window, whose height fits its wrapped text. Without the minimum
     * height, the dialog does not grow with the text, which is then truncated with an ellipsis.
     */
    private Alert createAlert(Alert.AlertType type, String header, String content, ButtonType... buttons) {
        Alert alert = new Alert(type, content, buttons);
        alert.setTitle("Torchlight");
        alert.setHeaderText(header);
        Theme.apply(alert);
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        Window owner = getWindow();
        if (owner != null) {
            alert.initOwner(owner);
        }
        return alert;
    }

    private Window getWindow() {
        return connectButton.getScene() == null ? null : connectButton.getScene().getWindow();
    }

    /**
     * A saved profile: its name, then the address of its cluster.
     */
    private static class ProfileCell extends ListCell<Login> {
        private final Label name = new Label();
        private final Label address = new Label();
        private final VBox text = new VBox(2.0, name, address);
        private final HBox content = new HBox(10.0, Icons.SERVER.create(18), text);

        ProfileCell() {
            getStyleClass().add("profile-cell");
            // The cell takes the width of the list: a long address is shortened instead of scrolling.
            setPrefWidth(0.0);
            text.setMinWidth(0.0);
            content.setMinWidth(0.0);
            name.setMinWidth(0.0);
            address.setMinWidth(0.0);
            name.setTextOverrun(OverrunStyle.ELLIPSIS);
            address.setTextOverrun(OverrunStyle.ELLIPSIS);
            name.getStyleClass().add("section-title");
            address.getStyleClass().add("muted");
            content.setAlignment(Pos.CENTER_LEFT);
        }

        @Override
        protected void updateItem(Login login, boolean empty) {
            super.updateItem(login, empty);
            setText(null);
            if (empty || login == null) {
                setGraphic(null);
                return;
            }
            name.setText(login.name());
            address.setText(login.port() > 0 ? login.host() + ":" + login.port() : login.host());
            address.setTooltip(new Tooltip(address.getText()));
            setGraphic(content);
        }
    }
}
