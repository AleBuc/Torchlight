package alebuc.torchlight.producer;

import alebuc.torchlight.configuration.KafkaProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaException;

import java.time.Instant;
import java.util.concurrent.ExecutionException;

/**
 * Sends messages to the topics of the cluster, as raw bytes. The Kafka producer is only opened by the first
 * send: a window that only reads never opens one.
 */
@Slf4j
public class KafkaEventProducer implements AutoCloseable {

    private final KafkaProperties kafkaProperties;
    private KafkaProducer<byte[], byte[]> producer;

    public KafkaEventProducer(KafkaProperties kafkaProperties) {
        this.kafkaProperties = kafkaProperties;
    }

    /**
     * Sends one message and waits until the cluster has written it. Blocks for 30 seconds at most, so it must
     * not be called on the JavaFX application thread.
     *
     * @param topicName name of the topic
     * @param partition the partition to write to, {@code null} to let Kafka choose it from the key
     * @param key       the raw key, {@code null} for a message without key
     * @param value     the raw value, {@code null} for a tombstone
     * @return where the message was written
     * @throws KafkaException if the message could not be written
     */
    public SentMessage send(String topicName, Integer partition, byte[] key, byte[] value) {
        try {
            RecordMetadata metadata = producer().send(new ProducerRecord<>(topicName, partition, key, value)).get();
            log.info("Message sent to {}-{} at offset {}.", topicName, metadata.partition(), metadata.offset());
            return new SentMessage(metadata.partition(), metadata.offset(), Instant.ofEpochMilli(metadata.timestamp()));
        } catch (ExecutionException e) {
            log.warn("Could not send a message to topic {}", topicName, e.getCause());
            throw e.getCause() instanceof KafkaException kafkaException ? kafkaException : new KafkaException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KafkaException("Interrupted while sending a message to " + topicName, e);
        }
    }

    private synchronized KafkaProducer<byte[], byte[]> producer() {
        if (producer == null) {
            log.info("Starting producer.");
            producer = new KafkaProducer<>(kafkaProperties.getProducerProperties());
        }
        return producer;
    }

    /**
     * Closes the Kafka producer, if one was opened. Called by Spring when the application context is closed.
     */
    @Override
    public synchronized void close() {
        if (producer != null) {
            producer.close();
            producer = null;
        }
    }
}
