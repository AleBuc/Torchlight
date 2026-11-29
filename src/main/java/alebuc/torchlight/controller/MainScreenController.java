package alebuc.torchlight.controller;

import alebuc.torchlight.component.Theme;
import java.text.NumberFormat;
import org.apache.commons.lang3.StringUtils;
import javafx.scene.Node;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.css.PseudoClass;
import alebuc.torchlight.component.Icons;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.model.Topic;
import alebuc.torchlight.utils.ErrorMessages;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.Strings;

import java.io.IOException;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

@Slf4j
@RequiredArgsConstructor
public class MainScreenController implements Initializable {
    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
    private final KafkaEventConsumer consumer;
    /**
     * All the topics of the cluster, as last loaded.
     */
    private final ObservableList<Topic> allTopics = FXCollections.observableArrayList();
    /**
     * The topics shown, according to the search text and to "Show hidden topics".
     */
    private final FilteredList<Topic> visibleTopics = new FilteredList<>(allTopics);

    /**
     * "6 topics · 18 partitions".
     */
    @FXML
    private Label summaryLabel;

    @FXML
    private Tab topicsTab;

    @FXML
    private Button topicsNavButton;

    @FXML
    private StackPane searchBox;

    @FXML
    private Label connectionName;

    @FXML
    private Label connectionAddress;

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

    @FXML
    private TabPane mainTabs;

    /**
     * The open reading tabs, by topic name: a topic is read in one tab at most.
     */
    private final Map<String, Tab> readingTabs = new HashMap<>();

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
        Alert alert = new Alert(Alert.AlertType.ERROR, ErrorMessages.topicList(failure).summary(), ButtonType.OK);
        alert.setTitle("Torchlight");
        alert.setHeaderText("The topic list could not be refreshed");
        Theme.apply(alert);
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
        int partitions = counted.stream().mapToInt(Topic::getPartitionsCount).sum();
        String summary = "%s · %s".formatted(plural(counted.size(), "topic"), plural(partitions, "partition"));
        if (StringUtils.isNotBlank(topicSearchField.getText())) {
            summary += " · %s shown".formatted(NumberFormat.getIntegerInstance().format(visibleTopics.size()));
        }
        summaryLabel.setText(summary);
    }

    /**
     * Says why the table is empty: no topic yet, or no topic matching the search, which can then be cleared.
     */
    private void initPlaceholder() {
        Label message = new Label();
        message.getStyleClass().add("muted");
        Button clearSearch = new Button("Clear the search");
        clearSearch.setOnAction(_ -> {
            topicSearchField.clear();
            topicSearchField.requestFocus();
        });
        clearSearch.visibleProperty().bind(topicSearchField.textProperty().isNotEmpty());
        clearSearch.managedProperty().bind(clearSearch.visibleProperty());
        message.textProperty().bind(Bindings.createStringBinding(() -> {
            String search = topicSearchField.getText();
            if (StringUtils.isNotEmpty(search)) {
                return "No topic matches \u201c%s\u201d.".formatted(search);
            }
            return allTopics.isEmpty() ? "This cluster has no topic yet." : "Only internal topics: turn on \u201cShow internal topics\u201d.";
        }, topicSearchField.textProperty(), allTopics));
        VBox placeholder = new VBox(12.0, message, clearSearch);
        placeholder.setAlignment(Pos.CENTER);
        topicsTable.setPlaceholder(placeholder);
    }

    private static String plural(long count, String noun) {
        return NumberFormat.getIntegerInstance().format(count) + " " + noun + (count == 1 ? "" : "s");
    }

    /**
     * Shows the cluster this window is connected to, at the bottom of the sidebar.
     *
     * @param profileName name of the profile used to connect, {@code null} for an unsaved connection
     * @param brokerUrl   address of the cluster
     */
    public void setConnection(String profileName, String brokerUrl) {
        connectionName.setText(StringUtils.isBlank(profileName) ? "Unsaved connection" : profileName);
        connectionAddress.setText(brokerUrl);
        Tooltip tooltip = new Tooltip("Connected to " + brokerUrl);
        connectionName.setTooltip(tooltip);
        connectionAddress.setTooltip(tooltip);
    }

    @FXML
    void showTopicsTab() {
        mainTabs.getSelectionModel().select(topicsTab);
        topicSearchField.requestFocus();
    }

    private boolean isShownTopic(Topic topic) {
        return showHiddenTopicsCheckbox.isSelected() || !topic.getName().startsWith("_");
    }

    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        initTable();
        refreshButton.setGraphic(Icons.REFRESH.create(18));
        refreshButton.setAccessibleText("Refresh the topic list");
        topicSearchField.setAccessibleText("Search topic");
        Node magnifier = Icons.SEARCH.create(16);
        magnifier.setMouseTransparent(true);
        StackPane.setMargin(magnifier, new Insets(0, 10, 0, 0));
        searchBox.getChildren().add(magnifier);
        topicsNavButton.setGraphic(Icons.TOPICS.create(16));
        // The navigation item is highlighted while the topic list is shown.
        topicsTab.selectedProperty().addListener((_, _, selected) ->
                topicsNavButton.pseudoClassStateChanged(ACTIVE, selected));
        topicsNavButton.pseudoClassStateChanged(ACTIVE, true);
        // The list is filtered in place: neither typing nor refreshing rebuilds the rows, and the search text is kept.
        visibleTopics.predicateProperty().bind(Bindings.createObjectBinding(
                () -> topic -> isShownTopic(topic) && Strings.CI.contains(topic.getName(), topicSearchField.getText()),
                topicSearchField.textProperty(), showHiddenTopicsCheckbox.selectedProperty()));
        showHiddenTopicsCheckbox.selectedProperty().addListener((_, _, _) -> updateCounts());
        visibleTopics.addListener((ListChangeListener<Topic>) _ -> updateCounts());
        mainTabs.sceneProperty().addListener((_, _, scene) -> {
            if (scene != null) {
                addShortcuts(scene);
            }
        });
        refreshTopicList(null);
    }

    /**
     * Keyboard shortcuts of the main window:
     * <ul>
     *     <li>Ctrl+F (⌘F on macOS): search a topic,</li>
     *     <li>F5 or Ctrl+R: refresh the topic list,</li>
     *     <li>Ctrl+P: start, pause or resume the reading of the current tab.</li>
     * </ul>
     */
    private void addShortcuts(Scene scene) {
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F, KeyCombination.SHORTCUT_DOWN), () -> {
            mainTabs.getSelectionModel().selectFirst();
            topicSearchField.requestFocus();
            topicSearchField.selectAll();
        });
        Runnable refresh = () -> {
            if (!refreshButton.isDisabled()) {
                refreshTopicList(null);
            }
        };
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F5), refresh);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.R, KeyCombination.SHORTCUT_DOWN), refresh);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.P, KeyCombination.SHORTCUT_DOWN), () -> {
            if (mainTabs.getSelectionModel().getSelectedItem().getUserData() instanceof ConsumerController reading) {
                reading.consumeButtonAction();
            }
        });
    }

    private void initTable() {
        nameColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().getName()));
        nameColumn.setCellFactory(_ -> {
            TableCell<Topic, String> cell = new TableCell<>() {
                @Override
                protected void updateItem(String name, boolean empty) {
                    super.updateItem(name, empty);
                    setText(empty ? null : name);
                }
            };
            cell.getStyleClass().add("topic-name");
            return cell;
        });
        eventsColumn.setCellFactory(_ -> new TableCell<>() {
            private final NumberFormat format = NumberFormat.getIntegerInstance();

            @Override
            protected void updateItem(Number count, boolean empty) {
                super.updateItem(count, empty);
                setText(empty || count == null ? null : format.format(count.longValue()));
            }
        });
        partitionsColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getPartitionsCount()));
        eventsColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getEventCount()));
        actionsColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        actionsColumn.setCellFactory(_ -> new ActionsCell());

        SortedList<Topic> sortedTopics = new SortedList<>(visibleTopics);
        sortedTopics.comparatorProperty().bind(topicsTable.comparatorProperty());
        topicsTable.setItems(sortedTopics);
        topicsTable.getSortOrder().add(nameColumn);
        initPlaceholder();
        topicsTable.setOnKeyPressed(keyEvent -> {
            Topic selected = topicsTable.getSelectionModel().getSelectedItem();
            if (keyEvent.getCode() == KeyCode.ENTER && selected != null) {
                consumeTopic(selected);
                keyEvent.consume();
            }
        });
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

    /**
     * Opens a tab reading the topic, or brings back the tab that already reads it.
     */
    private void consumeTopic(Topic topic) {
        Tab existing = readingTabs.get(topic.getName());
        if (existing != null) {
            mainTabs.getSelectionModel().select(existing);
            return;
        }
        ConsumerController controller;
        try {
            controller = new ConsumerController(topic.getName(), consumer);
        } catch (IOException e) {
            log.error("Could not open the reading of topic {}", topic.getName(), e);
            return;
        }
        Tab tab = new Tab(topic.getName(), controller.getContent());
        tab.setTooltip(new Tooltip(topic.getName()));
        tab.setOnClosed(_ -> {
            controller.close();
            readingTabs.remove(topic.getName());
        });
        tab.setUserData(controller);
        readingTabs.put(topic.getName(), tab);
        mainTabs.getTabs().add(tab);
        mainTabs.getSelectionModel().select(tab);
    }

    /**
     * Stops all the readings, when the main window is closed.
     */
    public void closeAllReadings() {
        for (Tab tab : List.copyOf(readingTabs.values())) {
            ((ConsumerController) tab.getUserData()).close();
        }
        readingTabs.clear();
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
        private final HBox buttons = new HBox(8.0, consumeButton, produceWrapper);

        ActionsCell() {
            buttons.setAlignment(Pos.CENTER_RIGHT);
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
