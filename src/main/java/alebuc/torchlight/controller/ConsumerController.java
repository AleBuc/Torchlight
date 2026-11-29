package alebuc.torchlight.controller;

import alebuc.torchlight.component.Dialogs;
import alebuc.torchlight.component.EventListCell;
import alebuc.torchlight.component.Icons;
import alebuc.torchlight.component.TimeSpinner;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.consumer.ReadBatch;
import alebuc.torchlight.consumer.TopicReading;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Event;
import alebuc.torchlight.model.EventFilter;
import alebuc.torchlight.model.consumer.EndChoice;
import alebuc.torchlight.model.consumer.StartChoice;
import alebuc.torchlight.utils.ErrorMessages;
import javafx.animation.Animation;
import javafx.application.Platform;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.NumberExpression;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.concurrent.Service;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.control.skin.ListViewSkin;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.text.TextAlignment;
import javafx.scene.layout.VBox;
import javafx.geometry.Pos;
import javafx.geometry.Insets;
import javafx.scene.shape.Circle;
import javafx.util.Duration;
import lombok.Setter;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Slf4j
public class ConsumerController {

    private final KafkaEventConsumer consumer;
    private static final List<Integer> LIST_SIZES = List.of(50, 100, 500, 1_000, 5_000);
    private static final int DEFAULT_LIST_SIZE = 100;

    @FXML
    private Label topicName;

    @FXML
    @Setter
    private ListView<Event> eventListView;

    /**
     * The last messages retained by the filters, up to the chosen list size.
     */
    private final ObservableList<Event> limitedList = FXCollections.observableArrayList();
    /**
     * The messages of {@link #limitedList} whose key or value contains the text of {@link #findField}: the rows
     * of the list.
     */
    private final FilteredList<Event> shownList = new FilteredList<>(limitedList);
    /**
     * Number of messages read from the topic by the current reading.
     */
    private final LongProperty totalEventsCountValue = new SimpleLongProperty(0);
    /**
     * Number of messages retained by the filters; only the last ones, up to the chosen list size, are displayed.
     */
    private final LongProperty retainedEventsCountValue = new SimpleLongProperty(0);

    @FXML
    private ChoiceBox<DataType> keyTypeChoice;
    @FXML
    private ChoiceBox<DataType> valueTypeChoice;

    @FXML
    private ChoiceBox<StartChoice> startChoice;

    @FXML
    private DatePicker startDateChoice;
    @FXML
    private TimeSpinner startTimeChoice;

    @FXML
    private ChoiceBox<EndChoice> endChoice;

    @FXML
    private DatePicker endDateChoice;
    @FXML
    private TimeSpinner endTimeChoice;

    /**
     * "100 shown · 300 matched · 300 read": the messages in the list, retained by the filters, and read.
     */
    @FXML
    private Label countersLabel;

    /**
     * Explains a pause whose filters were changed.
     */
    @FXML
    private Label readingHint;

    /**
     * Finds messages in the list, by a text of their key or value.
     */
    @FXML
    private TextField findField;

    @FXML
    private VBox startFilter;
    @FXML
    private VBox endFilter;
    /**
     * Tells how to unlock the time filters, on their wrappers: a disabled control gets no mouse event.
     */
    private final Tooltip lockedFiltersTooltip = new Tooltip("Pause the reading to change the time filters.");

    /**
     * Why the reading stopped, above the messages it had read.
     */
    @FXML
    private HBox failureBanner;
    @FXML
    private Label failureText;

    @FXML
    private Button consumeButton;

    @FXML
    private Label readingStatus;

    @FXML
    private SplitPane listSplitPane;

    private EventDetailController detailController;
    /**
     * The message shown in the detail, {@code null} until one is selected.
     */
    private final ObjectProperty<Event> shownEvent = new SimpleObjectProperty<>();

    @FXML
    private ChoiceBox<Integer> listSizeChoice;

    @FXML
    private CheckBox followCheckBox;

    private final Service<Void> consumerService = createConsumerService();
    private TopicReading reading;
    private final BooleanProperty paused = new SimpleBooleanProperty(false);
    /**
     * Why the last reading failed, {@code null} if it did not.
     */
    private Throwable readingFailure;
    /**
     * New messages added while a message is selected: following them is suspended until the user comes back.
     */
    private int newSinceSelection;
    private final Button newMessagesButton = new Button();
    private final Label placeholderText = new Label();
    private final Button placeholderAction = new Button();
    /**
     * Filters of the current reading, to know on resume whether the user changed them during the pause.
     */
    private List<Object> readingSettings;
    /**
     * Refreshes {@link #readingStatus}, with the reading rate.
     */
    private final Timeline statusTimeline = new Timeline(new KeyFrame(Duration.seconds(1), _ -> updateStatus()));
    private long lastStatusCount;

    /**
     * The content of the tab reading this topic.
     */
    @Getter
    private final Node content;

    /**
     * Builds the reading view of a topic, to show in a tab of the main window.
     *
     * @param topicName the name of the Kafka topic to be consumed
     * @param consumer  the KafkaEventConsumer responsible for managing the consumption of events
     * @throws IOException if the view cannot be loaded
     */
    public ConsumerController(String topicName, KafkaEventConsumer consumer) throws IOException {
        this.consumer = consumer;
        FXMLLoader loader = new FXMLLoader(getClass().getClassLoader().getResource("consumer.fxml"));
        loader.setController(this);
        content = loader.load();
        eventListView.setItems(shownList);
        eventListView.setCellFactory(_ -> new EventListCell());
        initDetail();
        init(topicName);
    }

    /**
     * Stops the reading for good and closes its consumer, when the tab or the main window is closed.
     */
    public void close() {
        statusTimeline.stop();
        if (reading != null) {
            reading.stop();
        }
        consumerService.cancel();
    }

    /**
     * Initializes the user interface elements and sets up the default values and behaviors for
     * start and end choices, including their converters, visibility toggles, and bindings.
     *
     * @param topicName The name of the topic to be displayed and used in the consumer interface.
     */
    private void init(String topicName) {
        this.topicName.setText(topicName);
        // A long name is shortened in the title: its tooltip gives it in full.
        this.topicName.setTooltip(new Tooltip(topicName));

        this.keyTypeChoice.getItems().addAll(DataType.values());
        this.keyTypeChoice.setConverter(DataType.getStringConverter());
        this.keyTypeChoice.setValue(DataType.DEFAULT);

        this.valueTypeChoice.getItems().addAll(DataType.values());
        this.valueTypeChoice.setConverter(DataType.getStringConverter());
        this.valueTypeChoice.setValue(DataType.DEFAULT);

        this.startChoice.getItems().addAll(StartChoice.values());
        this.startChoice.setConverter(StartChoice.getStringConverter());
        this.startChoice.setValue(StartChoice.DEFAULT);
        this.startChoice.valueProperty().addListener((_, _, choice) -> showDateTime(choice.isShowDatePicker(),
                startDateChoice, startTimeChoice));
        showDateTime(StartChoice.DEFAULT.isShowDatePicker(), startDateChoice, startTimeChoice);

        this.endChoice.getItems().addAll(EndChoice.values());
        this.endChoice.setConverter(EndChoice.getStringConverter());
        this.endChoice.setValue(EndChoice.DEFAULT);
        this.endChoice.valueProperty().addListener((_, _, choice) -> showDateTime(choice.isShowDatePicker(),
                endDateChoice, endTimeChoice));
        showDateTime(EndChoice.DEFAULT.isShowDatePicker(), endDateChoice, endTimeChoice);

        bindFilters();
        initFind();
        // The reading button says at once what it will do with the changed filters.
        for (javafx.beans.value.ObservableValue<?> setting : List.of(startChoice.valueProperty(),
                startDateChoice.valueProperty(), startTimeChoice.valueProperty(), endChoice.valueProperty(),
                endDateChoice.valueProperty(), endTimeChoice.valueProperty())) {
            setting.addListener((_, _, _) -> updateResumeAction());
        }
        keyTypeChoice.valueProperty().addListener((_, _, _) -> decodeAgain());
        valueTypeChoice.valueProperty().addListener((_, _, _) -> decodeAgain());
        prefillDateWhenSpecific(startChoice, startDateChoice);
        prefillDateWhenSpecific(endChoice, endDateChoice);
        initListOverlay();
        listSizeChoice.getItems().setAll(LIST_SIZES);
        listSizeChoice.setValue(DEFAULT_LIST_SIZE);
        listSizeChoice.valueProperty().addListener((_, _, size) -> applyListSize(size));
        followCheckBox.selectedProperty().addListener((_, _, follow) -> {
            if (follow) {
                scrollToNewest();
            }
        });
        statusTimeline.setCycleCount(Animation.INDEFINITE);
        statusTimeline.play();
        updateStatus();

        bindCounters();
        consumeButton.setGraphic(Icons.PLAY.create(12));
        Circle stateDot = new Circle(3.5);
        stateDot.getStyleClass().add("state-dot");
        readingStatus.setGraphic(stateDot);
        // Esc closes the detail, wherever the focus is in the tab.
        content.addEventHandler(KeyEvent.KEY_PRESSED, keyEvent -> {
            if (keyEvent.getCode() == KeyCode.ESCAPE && shownEvent.get() != null) {
                closeDetail();
                keyEvent.consume();
            }
        });
    }

    /**
     * Shows the counters on one line, with the thousands separator of the user's locale.
     */
    private void bindCounters() {
        NumberFormat format = NumberFormat.getIntegerInstance();
        NumberExpression shown = Bindings.size(shownList);
        countersLabel.textProperty().bind(Bindings.createStringBinding(
                () -> "%s shown · %s matched · %s read".formatted(format.format(shown.longValue()),
                        format.format(retainedEventsCountValue.get()), format.format(totalEventsCountValue.get())),
                shown, retainedEventsCountValue, totalEventsCountValue));
        countersLabel.setTooltip(new Tooltip("""
                Shown: messages in the list, the last matched ones up to the "Keep" size, containing the "Find" text.
                Matched: messages read that match the filters.
                Read: messages read from the topic since the reading started."""));
    }

    /**
     * Docks the detail of the selected message beside the list. A click or the arrow keys select a message,
     * Enter moves the focus to its value.
     */
    private void initDetail() throws IOException {
        FXMLLoader loader = new FXMLLoader(getClass().getClassLoader().getResource("eventDetail.fxml"));
        detailController = new EventDetailController();
        loader.setController(detailController);
        Node detail = loader.load();
        detailController.setOnClose(this::closeDetail);
        Label placeholder = new Label("Select a message to see its detail.");
        placeholder.getStyleClass().add("muted");
        StackPane detailPane = new StackPane(placeholder, detail);
        detailPane.getStyleClass().add("detail-pane");
        detail.visibleProperty().bind(Bindings.isNotNull(shownEvent));
        placeholder.visibleProperty().bind(Bindings.isNull(shownEvent));
        detailPane.setMinWidth(0.0);
        listSplitPane.getItems().add(detailPane);
        listSplitPane.setDividerPositions(0.55);

        // A message removed from the list stays shown until another one is selected.
        eventListView.getSelectionModel().selectedItemProperty().addListener((_, _, event) -> {
            if (event != null) {
                shownEvent.set(event);
                detailController.showEvent(event);
            }
        });
        eventListView.setOnKeyPressed(keyEvent -> {
            if (keyEvent.getCode() == KeyCode.ENTER && shownEvent.get() != null) {
                detailController.focusValue();
                keyEvent.consume();
            }
        });
    }

    /**
     * Shows only the messages of the list whose key or value contains the text typed in "Find", whatever its case.
     * Esc in the field clears it.
     */
    private void initFind() {
        findField.setAccessibleText("Find in the list, by key or value");
        findField.textProperty().addListener((_, _, text) -> {
            shownList.setPredicate(StringUtils.isEmpty(text) ? null
                    : event -> Strings.CI.contains(event.getKeyAsString(), text)
                    || Strings.CI.contains(event.getValueAsString(), text));
            updatePlaceholder();
            if (followCheckBox.isSelected() && shownEvent.get() == null) {
                scrollToNewest();
            }
        });
        findField.addEventHandler(KeyEvent.KEY_PRESSED, keyEvent -> {
            if (keyEvent.getCode() == KeyCode.ESCAPE && !findField.getText().isEmpty()) {
                findField.clear();
                keyEvent.consume();
            }
        });
    }

    /**
     * Moves the focus to the "Find" field, for the Ctrl+F shortcut of the main window.
     */
    public void focusFind() {
        findField.requestFocus();
        findField.selectAll();
    }

    /**
     * Today is filled in when "Specific Date" is chosen, so that the filter is never left without a date.
     */
    private static void prefillDateWhenSpecific(ChoiceBox<?> choice, DatePicker datePicker) {
        choice.valueProperty().addListener((_, _, value) -> {
            if ((value == StartChoice.SPECIFIC_DATE || value == EndChoice.SPECIFIC_DATE) && datePicker.getValue() == null) {
                datePicker.setValue(LocalDate.now());
            }
        });
        // A date erased by hand is put back to today.
        datePicker.valueProperty().addListener((_, _, date) -> {
            if (date == null && (choice.getValue() == StartChoice.SPECIFIC_DATE
                    || choice.getValue() == EndChoice.SPECIFIC_DATE)) {
                datePicker.setValue(LocalDate.now());
            }
        });
    }

    /**
     * Puts the "n new" button over the list, and the explanation shown while it is empty.
     */
    private void initListOverlay() {
        newMessagesButton.getStyleClass().add("new-messages");
        newMessagesButton.setGraphic(Icons.ARROW_DOWN.create(12));
        newMessagesButton.setTooltip(new Tooltip("Leave the selected message and follow the new ones"));
        newMessagesButton.setVisible(false);
        newMessagesButton.setAccessibleText("Show the new messages");
        newMessagesButton.setOnAction(_ -> jumpToNewest());
        StackPane.setAlignment(newMessagesButton, Pos.BOTTOM_CENTER);
        StackPane.setMargin(newMessagesButton, new Insets(0, 0, 14, 0));
        StackPane listPane = new StackPane(eventListView, newMessagesButton);
        listPane.setMinWidth(0.0);
        listSplitPane.getItems().set(0, listPane);

        placeholderText.getStyleClass().add("muted");
        placeholderText.setWrapText(true);
        placeholderText.setTextAlignment(TextAlignment.CENTER);
        placeholderText.setMaxWidth(380.0);
        VBox placeholder = new VBox(12.0, placeholderText, placeholderAction);
        placeholder.setAlignment(Pos.CENTER);
        eventListView.setPlaceholder(placeholder);
        updatePlaceholder();
    }

    /**
     * Closes the detail and clears the selection, giving the focus back to the list.
     */
    private void closeDetail() {
        eventListView.getSelectionModel().clearSelection();
        shownEvent.set(null);
        newSinceSelection = 0;
        newMessagesButton.setVisible(false);
        eventListView.requestFocus();
    }

    /**
     * Shows or hides date and time pickers. Hidden pickers are not managed, so they leave no gap.
     */
    private static void showDateTime(boolean visible, Node... pickers) {
        for (Node picker : pickers) {
            picker.setVisible(visible);
            picker.setManaged(visible);
        }
    }

    /**
     * Handles the action triggered by the consume button in the UI.
     * <p>
     * The first click starts reading the topic from its beginning, then continuously. The next clicks pause and
     * resume the reading: the consumer keeps its position, so nothing is read twice or missed. The filters can be
     * changed during a pause: the topic is then read again from its beginning with the new filters on resume.
     */
    @FXML
    public void consumeButtonAction() {
        if (reading == null) {
            startConsumption();
        } else if (paused.get()) {
            if (filtersChanged()) {
                // Restarting the service cancels the current task, which stops its reading.
                startConsumption();
            } else {
                reading.resume();
                paused.set(false);
                showConsumeAction("Pause", Icons.PAUSE);
            }
        } else {
            reading.pause();
            paused.set(true);
            showConsumeAction("Resume", Icons.PLAY);
        }
        updateStatus();
    }

    /**
     * During a pause, names what the reading button will do: "Resume" where the reading stopped, or "Read again"
     * from the beginning of the topic when the time filters were changed.
     */
    private void updateResumeAction() {
        boolean isPaused = reading != null && paused.get();
        boolean willReadAgain = isPaused && filtersChanged();
        if (isPaused) {
            showConsumeAction(willReadAgain ? "Read again" : "Resume", willReadAgain ? Icons.REFRESH : Icons.PLAY);
        }
        readingHint.setText(willReadAgain
                ? "Filters changed: \u201cRead again\u201d restarts from the beginning of the topic." : null);
    }

    /**
     * Starts reading the topic on {@link #consumerService}, controlled by a new {@link TopicReading}.
     * A failure is shown by {@link #onConsumptionFailed(Throwable)}.
     */
    private void startConsumption() {
        reading = new TopicReading();
        readingFailure = null;
        showFailureBanner(false);
        // The messages are read again: the one in the detail belongs to the previous reading.
        eventListView.getSelectionModel().clearSelection();
        shownEvent.set(null);
        newSinceSelection = 0;
        newMessagesButton.setVisible(false);
        readingSettings = currentSettings();
        paused.set(false);
        limitedList.clear();
        totalEventsCountValue.set(0L);
        retainedEventsCountValue.set(0L);
        lastStatusCount = 0L;
        consumerService.restart();
        showConsumeAction("Pause", Icons.PAUSE);
        updatePlaceholder();
    }

    private List<Object> currentSettings() {
        // The key and value types are not part of them: changing them decodes the messages again, without reading.
        return Arrays.asList(startChoice.getValue(), startDateChoice.getValue(), startTimeChoice.getValue(),
                endChoice.getValue(), endDateChoice.getValue(), endTimeChoice.getValue());
    }

    private boolean filtersChanged() {
        return readingSettings != null && !readingSettings.equals(currentSettings());
    }

    private void showConsumeAction(String text, Icons icon) {
        if (text.equals(consumeButton.getText())) {
            return;
        }
        consumeButton.setText(text);
        consumeButton.setGraphic(icon.create(12));
    }

    /**
     * Shows the state of the reading in its tag: not reading, reading with its rate, or paused.
     */
    private void updateStatus() {
        long count = totalEventsCountValue.get();
        String state;
        if (readingFailure != null) {
            readingStatus.setText("Failed");
            state = "state-failed";
        } else if (reading == null) {
            readingStatus.setText("Not started");
            state = "state-idle";
        } else if (paused.get()) {
            readingStatus.setText("Paused");
            state = "state-paused";
        } else {
            readingStatus.setText("Consuming · %d msg/s".formatted(Math.max(0L, count - lastStatusCount)));
            state = "state-reading";
        }
        readingStatus.getStyleClass().removeAll("state-idle", "state-paused", "state-reading", "state-failed");
        readingStatus.getStyleClass().add(state);
        // The state is told by its words, the dot only repeats it.
        readingStatus.setAccessibleText("Reading state: " + readingStatus.getText());
        updateResumeAction();
        lastStatusCount = count;
        updatePlaceholder();
    }

    /**
     * Says why the list is empty, and what to do about it.
     */
    private void updatePlaceholder() {
        NumberFormat format = NumberFormat.getIntegerInstance();
        String text;
        Runnable action = null;
        String actionText = null;
        if (readingFailure != null) {
            // The failure itself is explained above the list.
            text = "No message was read before the reading stopped.";
            action = this::consumeButtonAction;
            actionText = "Retry";
        } else if (reading == null) {
            text = "Press Consume (Ctrl+P) to read this topic from its beginning, then keep following new messages.";
        } else if (totalEventsCountValue.get() == 0) {
            text = paused.get() ? "Paused before the first message." : "Waiting for messages…";
        } else if (retainedEventsCountValue.get() == 0) {
            text = "%s messages read, none matches the filters.".formatted(format.format(totalEventsCountValue.get()));
            action = this::showWholeTopic;
            actionText = "Show the whole topic";
        } else if (shownList.isEmpty() && !limitedList.isEmpty()) {
            text = "None of the %s messages in the list contains \u201c%s\u201d.".formatted(
                    format.format(limitedList.size()), findField.getText());
            action = findField::clear;
            actionText = "Clear the search";
        } else {
            text = null;
        }
        placeholderText.setText(text);
        placeholderAction.setText(actionText);
        placeholderAction.setVisible(action != null);
        placeholderAction.setManaged(action != null);
        Runnable finalAction = action;
        placeholderAction.setOnAction(_ -> {
            if (finalAction != null) {
                finalAction.run();
            }
        });
    }

    /**
     * Removes the time filters and reads the topic again.
     */
    private void showWholeTopic() {
        startChoice.setValue(StartChoice.EARLIEST);
        endChoice.setValue(EndChoice.NO_LIMIT);
        startConsumption();
        updateStatus();
    }

    /**
     * Creates the service running the readings. Its task is created on the JavaFX thread when the service starts,
     * so it takes the filters chosen at that time.
     */
    private Service<Void> createConsumerService() {
        Service<Void> service = new Service<>() {
            @Override
            protected Task<Void> createTask() {
                TopicReading taskReading = reading;
                String topic = topicName.getText();
                EventFilter eventFilter = buildEventFilter();
                DataType keyType = keyTypeChoice.getValue();
                DataType valueType = valueTypeChoice.getValue();
                return new Task<>() {
                    @Override
                    protected Void call() {
                        consumer.processEvents(taskReading, topic, eventFilter, keyType, valueType,
                                batch -> Platform.runLater(() -> showBatch(taskReading, batch)));
                        return null;
                    }

                    /**
                     * Stops the reading instead of interrupting its thread, which would prevent the consumer
                     * from closing properly.
                     */
                    @Override
                    public boolean cancel(boolean mayInterruptIfRunning) {
                        taskReading.stop();
                        return super.cancel(false);
                    }
                };
            }
        };
        service.setOnFailed(_ -> onConsumptionFailed(service.getException()));
        return service;
    }

    /**
     * Adds a batch to the list and the counters, unless it comes from a reading that was replaced meanwhile.
     */
    private void showBatch(TopicReading batchReading, ReadBatch batch) {
        if (batchReading != reading) {
            return;
        }
        totalEventsCountValue.set(totalEventsCountValue.get() + batch.readCount());
        retainedEventsCountValue.set(retainedEventsCountValue.get() + batch.retained().size());
        // The types may have changed since the reading started.
        List<Event> events = batch.retained().stream()
                .map(event -> event.withTypes(keyTypeChoice.getValue(), valueTypeChoice.getValue()))
                .toList();
        addToLimitedList(events);
        updatePlaceholder();
    }

    /**
     * Decodes the messages in the list, and the one in the detail, with the chosen types.
     */
    private void decodeAgain() {
        DataType keyType = keyTypeChoice.getValue();
        DataType valueType = valueTypeChoice.getValue();
        int selected = eventListView.getSelectionModel().getSelectedIndex();
        limitedList.replaceAll(event -> event.withTypes(keyType, valueType));
        if (selected >= 0) {
            eventListView.getSelectionModel().select(selected);
        }
        if (shownEvent.get() != null) {
            Event redecoded = shownEvent.get().withTypes(keyType, valueType);
            shownEvent.set(redecoded);
            detailController.showEvent(redecoded);
        }
    }

    /**
     * Adds events to the list, keeping only the last ones up to the chosen list size. The list is trimmed before
     * adding, since it cannot be modified from one of its own listeners.
     * <p>
     * With "Follow new messages", the list scrolls to the newest message. Otherwise the rows on screen stay in
     * place, although the oldest messages are removed above them.
     */
    private void addToLimitedList(List<Event> events) {
        int maxItems = listSizeChoice.getValue();
        int firstVisible = firstVisibleIndex();
        int removed;
        if (events.size() >= maxItems) {
            removed = limitedList.size();
            limitedList.setAll(events.subList(events.size() - maxItems, events.size()));
        } else {
            removed = Math.max(0, limitedList.size() + events.size() - maxItems);
            if (removed > 0) {
                limitedList.remove(0, removed);
            }
            limitedList.addAll(events);
        }
        if (followCheckBox.isSelected() && shownEvent.get() == null) {
            scrollToNewest();
        } else {
            if (removed > 0 && firstVisible >= 0) {
                eventListView.scrollTo(Math.max(0, firstVisible - removed));
            }
            if (followCheckBox.isSelected() && !events.isEmpty()) {
                // Following waits while the user looks at a message.
                newSinceSelection += events.size();
                newMessagesButton.setText("%s new".formatted(NumberFormat.getIntegerInstance().format(newSinceSelection)));
                newMessagesButton.setVisible(true);
            }
        }
    }

    /**
     * Leaves the selected message and goes back to the newest ones, following them again.
     */
    private void jumpToNewest() {
        closeDetail();
        scrollToNewest();
    }

    /**
     * Shows the newest message at the bottom of the list. The list is laid out first, so that the height of the new
     * rows is known.
     */
    private void scrollToNewest() {
        if (!shownList.isEmpty()) {
            eventListView.layout();
            eventListView.scrollTo(shownList.size() - 1);
        }
    }

    /**
     * Applies a new list size, by dropping the oldest messages if the list is too long.
     */
    private void applyListSize(int maxItems) {
        if (limitedList.size() > maxItems) {
            limitedList.remove(0, limitedList.size() - maxItems);
        }
    }

    /**
     * @return the index of the first row on screen, {@code -1} if unknown
     */
    private int firstVisibleIndex() {
        if (eventListView.getSkin() instanceof ListViewSkin<?> skin) {
            for (Node child : skin.getChildren()) {
                if (child instanceof VirtualFlow<?> flow && flow.getFirstVisibleCell() != null) {
                    return flow.getFirstVisibleCell().getIndex();
                }
            }
        }
        return -1;
    }

    private EventFilter buildEventFilter() {
        EventFilter.EventFilterBuilder filterBuilder = EventFilter.builder();
        filterBuilder.startChoice(startChoice.getValue());
        filterBuilder.endChoice(endChoice.getValue());
        if (startDateChoice.getValue() != null) {
            LocalTime startTime = Optional.ofNullable(startTimeChoice.getValue()).orElse(LocalTime.MIDNIGHT);
            filterBuilder.startLocalDateTime(startDateChoice.getValue().atTime(startTime));
        }
        if (endDateChoice.getValue() != null) {
            LocalTime endTime = Optional.ofNullable(endTimeChoice.getValue()).orElse(LocalTime.MIDNIGHT);
            filterBuilder.endLocalDateTime(endDateChoice.getValue().atTime(endTime));
        }
        return filterBuilder.build();
    }

    /**
     * Shows why the reading failed, and puts the window back in its stopped state. The messages already read stay
     * in the list: they are what the user was looking at when the cluster failed.
     */
    private void onConsumptionFailed(Throwable failure) {
        log.warn("Reading of topic {} failed", topicName.getText(), failure);
        reading = null;
        readingFailure = failure;
        paused.set(false);
        failureText.setText(ErrorMessages.reading(failure).summary()
                + (limitedList.isEmpty() ? "" : " The messages already read stay in the list."));
        showFailureBanner(true);
        updateStatus();
        showConsumeAction("Retry", Icons.REFRESH);
    }

    private void showFailureBanner(boolean visible) {
        failureBanner.setVisible(visible);
        failureBanner.setManaged(visible);
    }

    @FXML
    void showFailureDetails() {
        if (readingFailure != null) {
            Dialogs.showTechnicalDetails(content.getScene() == null ? null : content.getScene().getWindow(),
                    ErrorMessages.reading(readingFailure).details());
        }
    }

    /**
     * Disables the filters while a reading runs and is not paused, according to the actual state of the reading:
     * they cannot get out of sync with it, whatever the clicks.
     */
    private void bindFilters() {
        for (Node filter : List.of(startChoice, startDateChoice, startTimeChoice,
                endChoice, endDateChoice, endTimeChoice)) {
            filter.disableProperty().bind(consumerService.runningProperty().and(paused.not()));
        }
        startChoice.disabledProperty().addListener((_, _, locked) -> {
            for (Node wrapper : List.of(startFilter, endFilter)) {
                if (locked) {
                    Tooltip.install(wrapper, lockedFiltersTooltip);
                } else {
                    Tooltip.uninstall(wrapper, lockedFiltersTooltip);
                }
            }
        });
    }

}
