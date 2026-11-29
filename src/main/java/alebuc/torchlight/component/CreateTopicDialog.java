package alebuc.torchlight.component;

import alebuc.torchlight.admin.TopicAdmin;
import alebuc.torchlight.utils.ErrorMessages;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Collection;
import java.util.function.Consumer;

/**
 * The window creating a topic: its name, its number of partitions and the number of copies of each partition.
 * It stays open until the cluster has created the topic, and says beside the form why it could not.
 */
public final class CreateTopicDialog {

    private final TopicAdmin topicAdmin;
    private final Collection<String> existingNames;
    private final Consumer<String> onCreated;
    private final Stage stage = new Stage();

    private final TextField name = new TextField();
    private final Spinner<Integer> partitions = new Spinner<>(1, 10_000, 1);
    private final Spinner<Integer> copies = new Spinner<>(1, Short.MAX_VALUE, 1);
    private final Label error = new Label();
    private final Hyperlink errorDetails = new Hyperlink("Technical details");
    private final Button create = new Button("Create");
    private final Button cancel = new Button("Cancel");
    private ErrorMessages.Message failure;

    private CreateTopicDialog(TopicAdmin topicAdmin, Collection<String> existingNames, Consumer<String> onCreated) {
        this.topicAdmin = topicAdmin;
        this.existingNames = existingNames;
        this.onCreated = onCreated;
    }

    /**
     * Shows the window over its owner.
     *
     * @param owner         the main window
     * @param topicAdmin    creates the topic
     * @param existingNames the names of the topics of the cluster, to refuse a duplicate before asking it
     * @param onCreated     receives the name of the topic once it is created
     */
    public static void show(Window owner, TopicAdmin topicAdmin, Collection<String> existingNames,
                            Consumer<String> onCreated) {
        CreateTopicDialog dialog = new CreateTopicDialog(topicAdmin, existingNames, onCreated);
        dialog.stage.setTitle("New topic");
        dialog.stage.setScene(new Scene(dialog.content()));
        dialog.stage.setResizable(false);
        dialog.stage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) {
            dialog.stage.initOwner(owner);
        }
        Theme.apply(dialog.stage);
        dialog.stage.show();
        dialog.name.requestFocus();
    }

    VBox content() {
        Label title = new Label("New topic");
        title.getStyleClass().add("form-title");

        name.setPromptText("e.g. orders.v1");
        name.setId("topicNameField");
        partitions.setId("partitionsSpinner");
        copies.setId("copiesSpinner");
        error.setId("createTopicError");
        create.setId("createTopicButton");
        cancel.setId("cancelTopicButton");
        partitions.setEditable(true);
        partitions.setPrefWidth(130.0);
        copies.setEditable(true);
        copies.setPrefWidth(130.0);
        Label copiesHint = new Label("Replication factor: at most the number of brokers of the cluster. "
                + "Neither number can be lowered once the topic exists.");
        copiesHint.getStyleClass().add("muted");
        copiesHint.setWrapText(true);
        copiesHint.setMinHeight(Region.USE_PREF_SIZE);

        error.getStyleClass().add("field-error");
        error.setWrapText(true);
        error.setMinHeight(Region.USE_PREF_SIZE);
        error.setMinWidth(0.0);
        errorDetails.setMinWidth(Region.USE_PREF_SIZE);
        errorDetails.setOnAction(_ -> Dialogs.showTechnicalDetails(stage, failure.details()));
        HBox errorBox = new HBox(10.0, error, errorDetails);
        errorBox.setAlignment(Pos.CENTER_LEFT);
        errorBox.visibleProperty().bind(error.textProperty().isNotEmpty());
        errorBox.managedProperty().bind(errorBox.visibleProperty());
        // A name being corrected is no longer the one the error is about.
        name.textProperty().addListener(_ -> showError(null, null));

        create.setDefaultButton(true);
        create.setOnAction(_ -> create());
        cancel.setCancelButton(true);
        cancel.setOnAction(_ -> stage.close());
        HBox actions = new HBox(10.0, cancel, create);
        actions.setAlignment(Pos.CENTER_RIGHT);

        HBox numbers = new HBox(16.0, field("Partitions", partitions), field("Copies of each partition", copies));
        VBox root = new VBox(18.0, title, field("Name", name), new VBox(8.0, numbers, copiesHint), errorBox, actions);
        root.setPadding(new Insets(24.0, 28.0, 20.0, 28.0));
        root.setPrefWidth(460.0);
        return root;
    }

    private static VBox field(String label, javafx.scene.control.Control control) {
        Label fieldLabel = new Label(label);
        fieldLabel.getStyleClass().add("field-label");
        fieldLabel.setLabelFor(control);
        VBox field = new VBox(8.0, fieldLabel, control);
        HBox.setHgrow(field, control instanceof TextField ? Priority.ALWAYS : Priority.NEVER);
        return field;
    }

    /**
     * Checks the form, then asks the cluster on a background thread: the form is locked meanwhile.
     */
    private void create() {
        String topicName = name.getText() == null ? "" : name.getText().trim();
        String problem = TopicAdmin.nameProblem(topicName);
        if (problem == null && existingNames.contains(topicName)) {
            problem = "A topic named “%s” already exists.".formatted(topicName);
        }
        if (problem != null) {
            showError(problem, null);
            name.requestFocus();
            return;
        }
        Integer partitionCount = typedNumber(partitions, "Partitions");
        Integer copyCount = partitionCount == null ? null : typedNumber(copies, "Copies of each partition");
        if (copyCount == null) {
            return;
        }
        Task<Void> creation = new Task<>() {
            @Override
            protected Void call() {
                topicAdmin.createTopic(topicName, partitionCount, copyCount.shortValue());
                return null;
            }
        };
        creation.setOnSucceeded(_ -> {
            stage.close();
            onCreated.accept(topicName);
        });
        creation.setOnFailed(_ -> {
            setCreating(false);
            ErrorMessages.Message message = ErrorMessages.topicCreation(creation.getException(), topicName);
            showError(message.summary(), message);
        });
        showError(null, null);
        setCreating(true);
        Thread.ofPlatform().name("torchlight-admin").daemon().start(creation);
    }

    /**
     * Reads the number typed in a spinner, which only commits it on Enter or when it loses the focus.
     *
     * @return the number, or {@code null} after showing what is wrong with it
     */
    private Integer typedNumber(Spinner<Integer> spinner, String label) {
        try {
            int number = Integer.parseInt(spinner.getEditor().getText().trim());
            if (number < 1) {
                throw new NumberFormatException();
            }
            spinner.getValueFactory().setValue(number);
            return number;
        } catch (NumberFormatException e) {
            showError("%s: type a whole number, 1 or more.".formatted(label), null);
            spinner.requestFocus();
            return null;
        }
    }

    private void setCreating(boolean creating) {
        name.setDisable(creating);
        partitions.setDisable(creating);
        copies.setDisable(creating);
        create.setDisable(creating);
        create.setText(creating ? "Creating…" : "Create");
    }

    private void showError(String text, ErrorMessages.Message failure) {
        this.failure = failure;
        error.setText(text == null ? "" : text);
        errorDetails.setVisible(failure != null);
        errorDetails.setManaged(failure != null);
        if (stage.getScene() != null && stage.isShowing()) {
            stage.sizeToScene();
        }
    }
}
