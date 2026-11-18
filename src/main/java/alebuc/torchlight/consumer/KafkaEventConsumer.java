package alebuc.torchlight.consumer;


import alebuc.torchlight.configuration.KafkaProperties;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Event;
import alebuc.torchlight.model.EventFilter;
import alebuc.torchlight.model.Partition;
import alebuc.torchlight.model.Topic;
import javafx.application.Platform;
import javafx.beans.property.LongProperty;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
public class KafkaEventConsumer implements AutoCloseable {


    private final KafkaConsumer<byte[], byte[]> menuConsumer;
    private final KafkaProperties kafkaProperties;
    private volatile Map<String, Topic> topicByName = Map.of();
    private static final Duration POLL_TIMEOUT = Duration.of(500, ChronoUnit.MILLIS);

    /**
     * Initializes the consumer and assign topic and partitions.
     */
    public KafkaEventConsumer(KafkaProperties kafkaProperties) {
        log.info("Starting consumer.");
        this.kafkaProperties = kafkaProperties;
        this.menuConsumer = new KafkaConsumer<>(kafkaProperties.getProperties());
    }

    /**
     * Reads a topic from its beginning, then continuously until the reading is stopped, filtering the events
     * with the provided event filter and adding them to the provided event list. Additionally, it keeps track of
     * the total number of events read.
     * <p>
     * While the reading is paused, the consumer stays open and keeps its position: the reading resumes from there.
     * Blocks until the reading is stopped, so it must run on its own thread.
     *
     * @param reading          controls the reading: pause, resume and stop.
     * @param topicName        name of the Kafka topic from which events will be consumed.
     * @param eventList        list in which the filtered events will be added after processing.
     * @param eventFilter      filter criteria to include or exclude events based on their timestamp.
     * @param totalEventsCount a mutable counter to track the total number of processed events.
     * @param keyType          data type of the event key for deserialization.
     * @param valueType        data type of the event value for deserialization.
     * @throws IllegalStateException if the topic does not exist
     * @throws org.apache.kafka.common.KafkaException if the reading fails, for instance if the cluster cannot be reached
     */
    public void processEvents(TopicReading reading,
                              String topicName,
                              List<Event> eventList,
                              EventFilter eventFilter,
                              LongProperty totalEventsCount,
                              DataType keyType,
                              DataType valueType) {
        try (KafkaConsumer<byte[], byte[]> consumer = new KafkaConsumer<>(kafkaProperties.getProperties())) {
            reading.attach(consumer);
            // Asked to the cluster rather than taken from the topic list, which may be outdated.
            List<TopicPartition> partitions = CollectionUtils.emptyIfNull(consumer.partitionsFor(topicName)).stream()
                    .map(partitionInfo -> new TopicPartition(topicName, partitionInfo.partition()))
                    .toList();
            if (partitions.isEmpty()) {
                throw new IllegalStateException("Topic " + topicName + " does not exist.");
            }
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            log.info("Start consumption of topic {}.", topicName);
            boolean consumerPaused = false;
            while (!reading.isStopped()) {
                if (reading.isPaused() != consumerPaused) {
                    consumerPaused = reading.isPaused();
                    if (consumerPaused) {
                        consumer.pause(partitions);
                        log.info("Consumption of topic {} paused.", topicName);
                    } else {
                        consumer.resume(partitions);
                        log.info("Consumption of topic {} resumed.", topicName);
                    }
                }
                ConsumerRecords<byte[], byte[]> records = poll(consumer);
                if (records.isEmpty()) {
                    continue;
                }
                if (reading.isPaused()) {
                    // Paused during the poll: these records are read again on resume.
                    rewind(consumer, records);
                    continue;
                }
                List<Event> batch = new ArrayList<>(records.count());
                for (ConsumerRecord<byte[], byte[]> consumerRecord : records) {
                    Event event = new Event(consumerRecord, keyType, valueType);
                    if (matches(event, eventFilter)) {
                        batch.add(event);
                        log.debug("{}", event);
                    }
                }
                int polledCount = records.count();
                Platform.runLater(() -> {
                    totalEventsCount.set(totalEventsCount.get() + polledCount);
                    eventList.addAll(batch);
                });
            }
            log.info("Consumption of topic {} stopped.", topicName);
        } catch (RuntimeException e) {
            if (reading.isStopped()) {
                log.info("Consumption of topic {} stopped.", topicName);
                return;
            }
            log.error("Consumption of topic {} failed.", topicName, e);
            throw e;
        }
    }

    /**
     * Polls the consumer. A {@link WakeupException} only means that the reading was paused, resumed or stopped
     * meanwhile: no record is returned then.
     */
    private static ConsumerRecords<byte[], byte[]> poll(KafkaConsumer<byte[], byte[]> consumer) {
        try {
            return consumer.poll(POLL_TIMEOUT);
        } catch (WakeupException e) {
            return ConsumerRecords.empty();
        }
    }

    /**
     * Moves each partition back to the first of the given records, so that they are read again.
     */
    private static void rewind(KafkaConsumer<byte[], byte[]> consumer, ConsumerRecords<byte[], byte[]> records) {
        for (TopicPartition partition : records.partitions()) {
            consumer.seek(partition, records.records(partition).getFirst().offset());
        }
    }

    private static boolean matches(Event event, EventFilter eventFilter) {
        boolean afterStart = (eventFilter.startInstant() == null) || !event.getTimestamp().isBefore(eventFilter.startInstant());
        boolean beforeEnd = (eventFilter.endInstant() == null) || !event.getTimestamp().isAfter(eventFilter.endInstant());
        return afterStart && beforeEnd;
    }

    /**
     * Checks that the cluster answers, by fetching its topic metadata. Blocks until the cluster answers
     * or {@code default.api.timeout.ms} expires (60 seconds by default), so it should not be called
     * on the JavaFX application thread.
     *
     * @throws org.apache.kafka.common.errors.TimeoutException if the cluster does not answer in time
     */
    public synchronized void checkConnection() {
        menuConsumer.listTopics();
    }

    /**
     * Retrieves broker topic list, with the offsets of each partition. Blocks while the cluster answers,
     * so it should not be called on the JavaFX application thread.
     * <p>
     * Synchronized since {@link KafkaConsumer} is not thread-safe.
     *
     * @return a list of {@link Topic}
     */
    public synchronized List<Topic> getTopics() {
        Map<String, List<PartitionInfo>> topicMap = menuConsumer.listTopics();
        List<TopicPartition> allPartitions = topicMap.values().stream()
                .flatMap(List::stream)
                .map(partitionInfo -> new TopicPartition(partitionInfo.topic(), partitionInfo.partition()))
                .toList();
        // One request for all the partitions of all the topics, for each bound.
        Map<TopicPartition, Long> minOffsetByPartition = menuConsumer.beginningOffsets(allPartitions);
        Map<TopicPartition, Long> maxOffsetByPartition = menuConsumer.endOffsets(allPartitions);
        List<Topic> topics = new ArrayList<>();
        for (Map.Entry<String, List<PartitionInfo>> entry : topicMap.entrySet()) {
            Topic.TopicBuilder topicBuilder = Topic.builder();
            topicBuilder.name(entry.getKey());
            for (PartitionInfo partitionInfo : entry.getValue()) {
                TopicPartition topicPartition = new TopicPartition(partitionInfo.topic(), partitionInfo.partition());
                topicBuilder.partition(new Partition(topicPartition.partition(),
                        minOffsetByPartition.getOrDefault(topicPartition, 0L),
                        maxOffsetByPartition.getOrDefault(topicPartition, 0L)));
            }
            topics.add(topicBuilder.build());
        }
        this.topicByName = topics.stream().collect(Collectors.toMap(Topic::getName, Function.identity()));
        return topics;
    }

    /**
     * Closes the underlying Kafka consumer. Called by Spring when the application context is closed.
     */
    @Override
    public synchronized void close() {
        menuConsumer.close();
    }

}
