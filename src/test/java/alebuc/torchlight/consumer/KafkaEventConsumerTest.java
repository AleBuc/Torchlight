package alebuc.torchlight.consumer;

import alebuc.torchlight.configuration.KafkaProperties;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Event;
import alebuc.torchlight.model.EventFilter;
import alebuc.torchlight.model.Topic;
import alebuc.torchlight.model.consumer.EndChoice;
import alebuc.torchlight.model.consumer.StartChoice;
import alebuc.torchlight.model.login.LoginType;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.IntegerSerializer;
import org.apache.kafka.common.serialization.LongSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.kafka.ConfluentKafkaContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Reads a real broker, started by Testcontainers. Skipped when Docker is not available.
 */
@Timeout(120)
class KafkaEventConsumerTest {

    private static ConfluentKafkaContainer kafka;

    private String topic;
    private KafkaEventConsumer consumer;
    private final List<ReadBatch> batches = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void startBroker() {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");
        kafka = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.4.1");
        kafka.start();
    }

    @AfterAll
    static void stopBroker() {
        if (kafka != null) {
            kafka.stop();
        }
    }

    @BeforeEach
    void createTopic() throws Exception {
        topic = "topic-" + UUID.randomUUID();
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(topic, 2, (short) 1))).all().get();
        }
        consumer = new KafkaEventConsumer(KafkaProperties.builder()
                .brokerUrl(kafka.getBootstrapServers())
                .loginType(LoginType.NONE)
                .build());
    }

    @AfterEach
    void closeConsumer() {
        consumer.close();
    }

    @Test
    void getTopics_listsPartitionsAndMessageCounts() throws Exception {
        produce(5, 0);

        Topic found = consumer.getTopics().stream().filter(t -> t.getName().equals(topic)).findFirst().orElseThrow();

        assertThat(found.getPartitionsCount()).isEqualTo(2);
        assertThat(found.getEventCount()).isEqualTo(5);
    }

    @Test
    void processEvents_readsFromTheBeginningAndDecodesTheTypes() throws Exception {
        produce(10, 0);
        TopicReading reading = new TopicReading();

        CompletableFuture<Void> running = read(reading, everything());
        await(() -> readCount() == 10);
        reading.stop();
        running.get();

        List<Event> events = retained();
        assertThat(events).hasSize(10);
        assertThat(events).extracting(Event::getKey).containsExactlyInAnyOrder(0, 1, 2, 3, 4, 5, 6, 7, 8, 9);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.getKeyError()).isNull();
            assertThat(event.getValue()).isEqualTo(((Integer) event.getKey()) * 1000L);
        });
    }

    @Test
    void processEvents_appliesTheTimeFilter() throws Exception {
        produce(3, 0);
        Instant afterFirstMessages = Instant.now();
        Thread.sleep(50);
        produce(2, 3);
        TopicReading reading = new TopicReading();
        EventFilter fromNow = EventFilter.builder().startInstant(afterFirstMessages).endChoice(EndChoice.NO_LIMIT).build();

        CompletableFuture<Void> running = read(reading, fromNow);
        await(() -> readCount() == 5);
        reading.stop();
        running.get();

        assertThat(retained()).extracting(Event::getKey).containsExactlyInAnyOrder(3, 4);
    }

    @Test
    void pause_keepsThePosition() throws Exception {
        produce(4, 0);
        TopicReading reading = new TopicReading();
        CompletableFuture<Void> running = read(reading, everything());
        await(() -> readCount() == 4);

        reading.pause();
        Thread.sleep(1_000);
        produce(3, 4);
        Thread.sleep(1_500);
        assertThat(readCount()).as("nothing is published while paused").isEqualTo(4);

        reading.resume();
        await(() -> readCount() == 7);
        reading.stop();
        running.get();
        assertThat(retained()).extracting(Event::getKey).containsExactlyInAnyOrder(0, 1, 2, 3, 4, 5, 6);
    }

    @Test
    void processEvents_missingTopic_fails() {
        TopicReading reading = new TopicReading();

        assertThatThrownBy(() -> consumer.processEvents(reading, "missing-" + UUID.randomUUID(), everything(),
                DataType.STRING, DataType.STRING, batches::add))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("does not exist");
    }

    private static EventFilter everything() {
        return EventFilter.builder().startChoice(StartChoice.EARLIEST).endChoice(EndChoice.NO_LIMIT).build();
    }

    private CompletableFuture<Void> read(TopicReading reading, EventFilter filter) {
        return CompletableFuture.runAsync(() ->
                consumer.processEvents(reading, topic, filter, DataType.INTEGER, DataType.LONG, batches::add));
    }

    private void produce(int count, int firstKey) throws Exception {
        try (KafkaProducer<Integer, Long> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, IntegerSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, LongSerializer.class))) {
            for (int key = firstKey; key < firstKey + count; key++) {
                producer.send(new ProducerRecord<>(topic, key, key * 1000L)).get();
            }
        }
    }

    private int readCount() {
        return batches.stream().mapToInt(ReadBatch::readCount).sum();
    }

    private List<Event> retained() {
        return batches.stream().flatMap(batch -> batch.retained().stream()).toList();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met within 30 seconds");
            }
            Thread.sleep(100);
        }
    }
}
