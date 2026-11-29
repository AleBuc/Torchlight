package alebuc.torchlight.controller;

import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.model.Topic;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.exception.ExceptionUtils;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;

@Slf4j
@RequiredArgsConstructor
public class MainScreenController implements Initializable {
    private final KafkaEventConsumer consumer;
    /**
     * All the topics of the cluster, as last loaded.
     */
    private final ObservableList<Topic> allTopics = FXCollections.observableArrayList();
    /**
     * The topics shown, according to the search text and to "Show hidden topics".
     */
    private final FilteredList<Topic> visibleTopics = new FilteredList<>(allTopics);

    @FXML
    private Label topicsCount;

    @FXML
    private Label partitionsCount;

    @FXML
    private Button refreshButton;

    @FXML
    private CheckBox showHiddenTopicsCheckbox;

    @FXML
    private TableView<Topic> topicsTable;

    @FXML
    private TableColumn<Topic, String> nameColumn;

    @FXML
    private TableColumn<Topic, Number> partitionsColumn;

    @FXML
    private TableColumn<Topic, Number> eventsColumn;

    @FXML
    private TableColumn<Topic, Topic> actionsColumn;

    @FXML
    private TextField topicSearchField;

    /**
     * Loads the topic list on a background thread, since it waits for the cluster: the window stays responsive
     * and "Refresh" is disabled meanwhile.
     */
    @FXML
    void refreshTopicList(ActionEvent event) {
        log.info("Refreshing the topic list.");
        Task<List<Topic>> loading = new Task<>() {
            @Override
            protected List<Topic> call() {
                return consumer.getTopics();
            }
        };
        loading.setOnSucceeded(_ -> showTopics(loading.getValue()));
        loading.setOnFailed(_ -> onLoadingFailed(loading.getException()));
        refreshButton.disableProperty().bind(loading.runningProperty());
        Thread.ofPlatform().name("torchlight-topics").daemon().start(loading);
    }

    private void onLoadingFailed(Throwable failure) {
        log.warn("Could not load the topic list", failure);
        Alert alert = new Alert(Alert.AlertType.ERROR, ExceptionUtils.getRootCauseMessage(failure), ButtonType.OK);
        alert.setTitle("Torchlight");
        alert.setHeaderText("Could not load the topic list");
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        if (refreshButton.getScene() != null && refreshButton.getScene().getWindow() != null) {
            alert.initOwner(refreshButton.getScene().getWindow());
        }
        alert.show();
    }

    private void showTopics(List<Topic> loadedTopics) {
        allTopics.setAll(loadedTopics);
        updateCounts();
    }

    /**
     * Counts the topics and partitions of the cluster, hidden topics included only if they are shown.
     */
    private void updateCounts() {
        List<Topic> counted = allTopics.stream().filter(this::isShownTopic).toList();
        topicsCount.setText(String.valueOf(counted.size()));
        partitionsCount.setText(String.valueOf(counted.stream().mapToInt(Topic::getPartitionsCount).sum()));
    }

    private boolean isShownTopic(Topic topic) {
        return showHiddenTopicsCheckbox.isSelected() || !topic.getName().startsWith("_");
    }

    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        initTable();
        // The list is filtered in place: neither typing nor refreshing rebuilds the rows, and the search text is kept.
        visibleTopics.predicateProperty().bind(Bindings.createObjectBinding(
                () -> topic -> isShownTopic(topic) && Strings.CI.contains(topic.getName(), topicSearchField.getText()),
                topicSearchField.textProperty(), showHiddenTopicsCheckbox.selectedProperty()));
        showHiddenTopicsCheckbox.selectedProperty().addListener((_, _, _) -> updateCounts());
        refreshTopicList(null);
    }

    private void initTable() {
        nameColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().getName()));
        partitionsColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getPartitionsCount()));
        eventsColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getEventCount()));
        actionsColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        actionsColumn.setCellFactory(_ -> new ActionsCell());

        SortedList<Topic> sortedTopics = new SortedList<>(visibleTopics);
        sortedTopics.comparatorProperty().bind(topicsTable.comparatorProperty());
        topicsTable.setItems(sortedTopics);
        topicsTable.getSortOrder().add(nameColumn);
        topicsTable.setPlaceholder(new Label("No topic"));
        topicsTable.setRowFactory(_ -> {
            TableRow<Topic> row = new TableRow<>();
            row.setOnMouseClicked(mouseEvent -> {
                if (mouseEvent.getClickCount() == 2 && !row.isEmpty()) {
                    consumeTopic(row.getItem());
                }
            });
            return row;
        });
    }

    private void consumeTopic(Topic topic) {
        new ConsumerController(topic.getName(), consumer);
    }

    /**
     * Buttons acting on the topic of the row.
     */
    private class ActionsCell extends TableCell<Topic, Topic> {
        private final Button consumeButton = new Button("Consume");
        private final Button produceButton = new Button("Produce");
        /**
         * A disabled button gets no mouse event, so its tooltip is installed on this wrapper instead.
         */
        private final StackPane produceWrapper = new StackPane(produceButton);
        private final HBox buttons = new HBox(6.0, consumeButton, produceWrapper);

        ActionsCell() {
            consumeButton.setMinWidth(Region.USE_PREF_SIZE);
            produceButton.setMinWidth(Region.USE_PREF_SIZE);
            produceButton.setDisable(true);
            Tooltip.install(produceWrapper, new Tooltip("Producing messages is not available yet."));
            consumeButton.setOnAction(_ -> consumeTopic(getItem()));
        }

        @Override
        protected void updateItem(Topic topic, boolean empty) {
            super.updateItem(topic, empty);
            // "Consume" stays enabled on an empty topic, to wait for its first messages.
            setGraphic(empty || topic == null ? null : buttons);
        }
    }

}
