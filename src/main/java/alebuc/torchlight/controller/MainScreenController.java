package alebuc.torchlight.controller;

import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.model.Topic;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Accordion;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.exception.ExceptionUtils;

import java.io.IOException;
import java.net.URL;
import java.util.Comparator;
import java.util.List;
import java.util.ResourceBundle;

@Slf4j
@RequiredArgsConstructor
public class MainScreenController implements Initializable {
    private final KafkaEventConsumer consumer;
    private List<Topic> topics = List.of();

    @FXML
    private Label topicsCount;

    @FXML
    private Label partitionsCount;

    @FXML
    private Button refreshButton;

    @FXML
    private CheckBox showHiddenTopicsCheckbox;

    @FXML
    private Accordion topicsAccordion;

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
        topics = loadedTopics.stream()
                .filter(topic -> showHiddenTopicsCheckbox.isSelected() || topic.getName().charAt(0) != '_')
                .sorted(Comparator.comparing(Topic::getName, Comparator.naturalOrder()))
                .toList();
        int tCount = topics.size();
        int pCount = topics.stream().mapToInt(topic -> topic.getPartitions().size()).sum();
        topicsCount.setText(String.valueOf(tCount));
        partitionsCount.setText(String.valueOf(pCount));
        setTopicList(topics);
    }

    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        refreshTopicList(null);
        topicSearchField.textProperty().addListener((_, _, _) -> setTopicList(filterTopicsByName()));

    }

    private void setTopicList(List<Topic> topicList) {
        topicsAccordion.getPanes().removeAll(topicsAccordion.getPanes());
        for (Topic topic : topicList) {
            TitledPane titledPane = new TitledPane();
            titledPane.setAnimated(true);
            titledPane.setCollapsible(true);
            titledPane.setTooltip(new Tooltip(topic.getName()));
            titledPane.setText(topic.getName());
            titledPane.setContent(createTopicPaneContent(topic));
            topicsAccordion.getPanes().add(titledPane);
        }

    }

    private Node createTopicPaneContent(Topic topic) {
        URL resource = getClass().getClassLoader().getResource("topicPaneContent.fxml");
        TopicPaneContentController topicPaneContentController = new TopicPaneContentController(consumer);
        FXMLLoader paneContent = new FXMLLoader(resource);
        paneContent.setController(topicPaneContentController);
        Node node = null;
        try {
            node = paneContent.load();
            topicPaneContentController.setTopicName(topic.getName());
            topicPaneContentController.setEventsCount(topic.getEventCount());
            topicPaneContentController.setPartitionsCount(topic.getPartitionsCount());
        } catch (IOException e) {
            log.error("Error during pane creation.", e);
        }
        return node;
    }

    private List<Topic> filterTopicsByName() {
        List<Topic> filteredTopics;
        if (showHiddenTopicsCheckbox.isSelected()) {
            filteredTopics = topics.stream().filter(topic -> Strings.CI.contains(topic.getName(), topicSearchField.getText())).toList();
        } else {
            filteredTopics = topics.stream().filter(topic -> topic.getName().charAt(0) != '_' && Strings.CI.contains(topic.getName(), topicSearchField.getText())).toList();
        }
        return filteredTopics;
    }

}
