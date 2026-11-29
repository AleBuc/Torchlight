package alebuc.torchlight.producer;

import alebuc.torchlight.admin.TopicAdmin;
import alebuc.torchlight.configuration.KafkaProperties;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.consumer.ReadBatch;
import alebuc.torchlight.consumer.TopicReading;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Event;
import alebuc.torchlight.model.EventFilter;
import alebuc.torchlight.model.Topic;
import alebuc.torchlight.model.consumer.EndChoice;
import alebuc.torchlight.model.consumer.StartChoice;
import alebuc.torchlight.model.login.LoginType;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.kafka.ConfluentKafkaContainer;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Creates topics and writes to a real broker, started by Testcontainers. Skipped when Docker is not available.
 */
@Timeout(120)
class KafkaEventProducerTest {

    private static ConfluentKafkaContainer kafka;

    private String topic;
    private KafkaProperties properties;
    private TopicAdmin topicAdmin;
    private KafkaEventProducer producer;
    private KafkaEventConsumer consumer;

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
    void openClients() {
        topic = "topic-" + UUID.randomUUID();
        properties = KafkaProperties.builder().brokerUrl(kafka.getBootstrapServers()).loginType(LoginType.NONE).build();
        topicAdmin = new TopicAdmin(properties);
        producer = new KafkaEventProducer(properties);
        consumer = new KafkaEventConsumer(properties);
    }

    @AfterEach
    void closeClients() {
        producer.close();
        consumer.close();
    }

    @Test
    void createTopic_createsItWithItsPartitions() {
        topicAdmin.createTopic(topic, 3, (short) 1);

        Topic created = consumer.getTopics().stream().filter(t -> t.getName().equals(topic)).findFirst().orElseThrow();
        assertThat(created.getPartitionsCount()).isEqualTo(3);
        assertThat(created.getEventCount()).isZero();
    }

    @Test
    void createTopic_existingName_fails() {
        topicAdmin.createTopic(topic, 1, (short) 1);

        assertThatThrownBy(() -> topicAdmin.createTopic(topic, 1, (short) 1)).isInstanceOf(TopicExistsException.class);
    }

    @Test
    void createTopic_moreCopiesThanBrokers_fails() {
        assertThatThrownBy(() -> topicAdmin.createTopic(topic, 1, (short) 3))
                .isInstanceOf(InvalidReplicationFactorException.class);
    }

    @Test
    void send_writesToTheChosenPartitionAndGivesItsOffsets() {
        topicAdmin.createTopic(topic, 2, (short) 1);

        SentMessage first = producer.send(topic, 1, DataType.STRING.encode("k"), DataType.JSON.encode("{\"a\":1}"));
        SentMessage second = producer.send(topic, 1, DataType.STRING.encode("k"), DataType.JSON.encode("{\"a\":2}"));

        assertThat(first.partition()).isEqualTo(1);
        assertThat(first.offset()).isZero();
        assertThat(second.offset()).isEqualTo(1);
        assertThat(first.timestamp()).isNotNull();
    }

    @Test
    void send_isReadBackWithItsTypes_keylessAndTombstoneIncluded() throws Exception {
        topicAdmin.createTopic(topic, 1, (short) 1);

        producer.send(topic, null, DataType.INTEGER.encode("7"), DataType.LONG.encode("7000"));
        producer.send(topic, null, null, DataType.LONG.encode("1"));
        producer.send(topic, null, DataType.INTEGER.encode("7"), null);

        List<ReadBatch> batches = new CopyOnWriteArrayList<>();
        TopicReading reading = new TopicReading();
        EventFilter everything = EventFilter.builder().startChoice(StartChoice.EARLIEST).endChoice(EndChoice.NO_LIMIT).build();
        CompletableFuture<Void> running = CompletableFuture.runAsync(() ->
                consumer.processEvents(reading, topic, everything, DataType.INTEGER, DataType.LONG, batches::add));
        long deadline = System.currentTimeMillis() + 30_000;
        while (batches.stream().mapToInt(ReadBatch::readCount).sum() < 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        reading.stop();
        running.get();

        List<Event> events = batches.stream().flatMap(batch -> batch.retained().stream()).toList();
        assertThat(events).hasSize(3);
        assertThat(events.get(0).getKey()).isEqualTo(7);
        assertThat(events.get(0).getValue()).isEqualTo(7000L);
        assertThat(events.get(1).getKey()).isNull();
        assertThat(events.get(2).getValue()).isNull();
    }
}
