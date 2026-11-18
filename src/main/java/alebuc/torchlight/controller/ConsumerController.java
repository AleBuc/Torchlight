package alebuc.torchlight.controller;

import alebuc.torchlight.component.TimeSpinner;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.consumer.TopicReading;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Event;
import alebuc.torchlight.model.EventFilter;
import alebuc.torchlight.model.consumer.EndChoice;
import alebuc.torchlight.model.consumer.StartChoice;
import alebuc.torchlight.utils.ConsumerUtils;
import javafx.beans.binding.Bindings;
import javafx.beans.property.LongProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.concurrent.Service;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.exception.ExceptionUtils;

import java.io.IOException;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static alebuc.torchlight.utils.ConsumerUtils.createEventDetailController;

@Slf4j
public class ConsumerController {

    private final KafkaEventConsumer consumer;
    private static final int MAX_ITEMS = 50;

    @FXML
    private Label topicName;

    @FXML
    @Setter
    private ListView<Event> eventListView;

    private final ObservableList<Event> limitedList = FXCollections.observableArrayList();
    private final LongProperty totalEventsCountValue = new SimpleLongProperty(0);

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

    @FXML
    private Label filteredEventsCount;

    @FXML
    private Label totalEventsCount;

    @FXML
    private Button consumeButton;

    private Service<Void> consumerService;
    private TopicReading reading;

    /**
     * Constructor for the ConsumerController class, responsible for initializing a consumer
     * interface for a specified Kafka topic. This method sets up the necessary UI components
     * and behavior for consuming and displaying Kafka events in a JavaFX application.
     *
     * @param topicName the name of the Kafka topic to be consumed
     * @param consumer  the KafkaEventConsumer responsible for managing the consumption of events
     */
    public ConsumerController(String topicName, KafkaEventConsumer consumer) {
        this.consumer = consumer;

        limitedList.addListener((ListChangeListener<Event>) change -> {
            if (limitedList.size() > MAX_ITEMS) {
                limitedList.remove(0, limitedList.size() - MAX_ITEMS);
            }
        });

        URL resource = ConsumerUtils.class.getClassLoader().getResource("consumer.fxml");
        FXMLLoader consumerW = new FXMLLoader(resource);
        consumerW.setController(this);
        Stage stage = new Stage();
        try {
            Scene scene = new Scene(consumerW.load());
            eventListView.setItems(limitedList);
            eventListView.setOnMouseClicked(mouseEvent -> {
                if (mouseEvent.getClickCount() == 2) {
                    Event event = eventListView.getSelectionModel().getSelectedItem();
                    createEventDetailController(event);
                }
            });

            stage.setScene(scene);
            stage.setTitle("Consume " + topicName);
            this.init(topicName);

        } catch (IOException e) {
            log.error("Error during event detail creation.", e);
        }

        // The consumer stays open, paused or not, until the window is closed.
        stage.setOnHiding(_ -> {
            if (reading != null) {
                reading.stop();
            }
        });
        stage.show();
    }

    /**
     * Initializes the user interface elements and sets up the default values and behaviors for
     * start and end choices, including their converters, visibility toggles, and bindings.
     *
     * @param topicName The name of the topic to be displayed and used in the consumer interface.
     */
    private void init(String topicName) {
        this.topicName.setText(topicName);

        this.keyTypeChoice.getItems().addAll(DataType.values());
        this.keyTypeChoice.setConverter(DataType.getStringConverter());
        this.keyTypeChoice.setValue(DataType.DEFAULT);

        this.valueTypeChoice.getItems().addAll(DataType.values());
        this.valueTypeChoice.setConverter(DataType.getStringConverter());
        this.valueTypeChoice.setValue(DataType.DEFAULT);

        this.startChoice.getItems().addAll(StartChoice.values());
        this.startChoice.setConverter(StartChoice.getStringConverter());
        this.startChoice.setValue(StartChoice.DEFAULT);
        this.startDateChoice.setVisible(StartChoice.DEFAULT.isShowDatePicker());
        this.startChoice.setOnAction(_ -> {
            this.startDateChoice.setVisible(startChoice.getValue().isShowDatePicker());
            this.startTimeChoice.setVisible(startChoice.getValue().isShowDatePicker());
        });
        this.startTimeChoice.setVisible(StartChoice.DEFAULT.isShowDatePicker());

        this.endChoice.getItems().addAll(EndChoice.values());
        this.endChoice.setConverter(EndChoice.getStringConverter());
        this.endChoice.setValue(EndChoice.DEFAULT);
        this.endDateChoice.setVisible(StartChoice.DEFAULT.isShowDatePicker());
        this.endChoice.setOnAction(_ -> {
            this.endDateChoice.setVisible(endChoice.getValue().isShowDatePicker());
            this.endTimeChoice.setVisible(endChoice.getValue().isShowDatePicker());
        });
        this.endTimeChoice.setVisible(StartChoice.DEFAULT.isShowDatePicker());

        filteredEventsCount.textProperty().bind(Bindings.size(limitedList).asString("%d filtered events"));
        totalEventsCount.textProperty().bind(totalEventsCountValue.asString("%d events in topic"));
    }

    /**
     * Handles the action triggered by the consume button in the UI.
     * <p>
     * The first click starts reading the topic from its beginning, then continuously. The next clicks pause and
     * resume the reading: the consumer keeps its position, so nothing is read twice or missed.
     */
    @FXML
    void consumeButtonAction() {
        if (reading == null) {
            eventListView.getItems().clear();
            startConsumption();
            toggleFilters();
        } else if (reading.isPaused()) {
            reading.resume();
            consumeButton.setText("Pause");
        } else {
            reading.pause();
            consumeButton.setText("Resume");
        }
    }

    /**
     * Starts reading the topic: builds the event filter from the user's choices, then runs the reading on a
     * background service, controlled by a new {@link TopicReading}. A failure is shown by
     * {@link #onConsumptionFailed(Throwable)}.
     */
    private void startConsumption() {
        TopicReading newReading = new TopicReading();
        reading = newReading;
        filteredEventsCount.setVisible(true);
        totalEventsCount.setVisible(true);
        EventFilter.EventFilterBuilder filterBuilder = EventFilter.builder();
        filterBuilder.startChoice(startChoice.getValue());
        filterBuilder.endChoice(endChoice.getValue());
        if (startDateChoice != null && startDateChoice.getValue() != null) {
            LocalDateTime startLocalDateTime = startDateChoice.getValue()
                    .atTime(startTimeChoice != null ? startTimeChoice.getValue() : LocalTime.MIDNIGHT);
            filterBuilder.startLocalDateTime(startLocalDateTime);
        }
        if (endDateChoice != null && endDateChoice.getValue() != null) {
            LocalDateTime endLocalDateTime = endDateChoice.getValue()
                    .atTime(endTimeChoice != null ? endTimeChoice.getValue() : LocalTime.MIDNIGHT);
            filterBuilder.endLocalDateTime(endLocalDateTime);
        }
        totalEventsCountValue.set(0L);
        consumerService = new Service<>() {
            @Override
            protected Task<Void> createTask() {
                return new Task<>() {
                    @Override
                    protected Void call() {
                        consumer.processEvents(
                                newReading,
                                topicName.getText(),
                                limitedList,
                                filterBuilder.build(),
                                totalEventsCountValue,
                                keyTypeChoice.getValue(),
                                valueTypeChoice.getValue()
                        );
                        return null;
                    }
                };
            }
        };
        consumerService.setOnFailed(_ -> onConsumptionFailed(consumerService.getException()));
        consumerService.start();
        consumeButton.setText("Pause");
    }

    /**
     * Shows why the reading failed, and puts the window back in its stopped state.
     */
    private void onConsumptionFailed(Throwable failure) {
        reading = null;
        consumeButton.setText("Consume");
        toggleFilters();
        Alert alert = new Alert(Alert.AlertType.ERROR, ExceptionUtils.getRootCauseMessage(failure), ButtonType.OK);
        alert.setTitle("Torchlight");
        alert.setHeaderText("Could not read the topic " + topicName.getText());
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        alert.initOwner(consumeButton.getScene().getWindow());
        alert.show();
    }

    /**
     * Toggles the enabled/disabled state of start and end filter UI components.
     * <p>
     * This method checks the current state of the `startChoice` component
     * (enabled or disabled). It then switches its state and also updates the
     * state of related components (`keyTypeChoice`, `valueTypeChoice`, `startDateChoice`,
     * `startTimeChoice`, `endChoice`, `endDateChoice`, `endTimeChoice`) to match the new state.
     */
    private void toggleFilters() {
        boolean currentlyDisabled = startChoice.isDisabled();
        keyTypeChoice.setDisable(!currentlyDisabled);
        valueTypeChoice.setDisable(!currentlyDisabled);
        startChoice.setDisable(!currentlyDisabled);
        startDateChoice.setDisable(!currentlyDisabled);
        startTimeChoice.setDisable(!currentlyDisabled);

        endChoice.setDisable(!currentlyDisabled);
        endDateChoice.setDisable(!currentlyDisabled);
        endTimeChoice.setDisable(!currentlyDisabled);
    }

}

