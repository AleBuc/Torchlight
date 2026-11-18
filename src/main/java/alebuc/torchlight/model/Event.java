package alebuc.torchlight.model;

import alebuc.torchlight.utils.ValueUtils;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NonNull;
import lombok.Value;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Headers;

import java.time.Instant;

/**
 * A record read from a topic, with its key and value decoded according to the chosen {@link DataType}s.
 */
@Value
public class Event {

    static final String DESERIALIZATION_ERROR = "Deserialization error";
    /**
     * Shown instead of a {@code null} key.
     */
    public static final String NO_KEY = "no key";
    /**
     * Longest preview, enough to fill a wide list: the rest is cut by the list itself.
     */
    private static final int PREVIEW_LENGTH = 500;

    String topic;
    int partition;
    long offset;
    Instant timestamp;
    DataType keyType;
    DataType valueType;
    /**
     * Decoded key, {@code null} if the key is {@code null} or could not be decoded.
     */
    Object key;
    /**
     * Decoded value, {@code null} if the value is {@code null} or could not be decoded.
     */
    Object value;
    /**
     * Why the key could not be decoded, {@code null} if it was.
     */
    String keyError;
    /**
     * Why the value could not be decoded, {@code null} if it was.
     */
    String valueError;
    Headers headers;
    /**
     * The record as read, kept to decode it again with other types.
     */
    @Getter(AccessLevel.NONE)
    ConsumerRecord<byte[], byte[]> consumerRecord;

    public Event(@NonNull ConsumerRecord<byte[], byte[]> consumerRecord, @NonNull DataType keyType, @NonNull DataType valueType) {
        this.topic = consumerRecord.topic();
        this.partition = consumerRecord.partition();
        this.offset = consumerRecord.offset();
        this.timestamp = Instant.ofEpochMilli(consumerRecord.timestamp());
        this.keyType = keyType;
        this.valueType = valueType;
        Decoded decodedKey = decode(keyType, consumerRecord.key());
        Decoded decodedValue = decode(valueType, consumerRecord.value());
        this.key = decodedKey.value();
        this.keyError = decodedKey.error();
        this.value = decodedValue.value();
        this.valueError = decodedValue.error();
        this.headers = consumerRecord.headers();
        this.consumerRecord = consumerRecord;
    }

    /**
     * Decodes this message again with other types, for instance when the user switches the value type to JSON.
     *
     * @return this event if the types are unchanged, a new event decoded with the given types otherwise
     */
    public Event withTypes(@NonNull DataType newKeyType, @NonNull DataType newValueType) {
        if (newKeyType == keyType && newValueType == valueType) {
            return this;
        }
        return new Event(consumerRecord, newKeyType, newValueType);
    }

    /**
     * @return the key as displayed, or a deserialization error message
     */
    public String getKeyAsString() {
        return keyError == null ? ValueUtils.stringOf(key) : DESERIALIZATION_ERROR + ": " + keyError;
    }

    /**
     * @return the value as displayed, or a deserialization error message
     */
    public String getValueAsString() {
        return valueError == null ? ValueUtils.stringOf(value) : DESERIALIZATION_ERROR + ": " + valueError;
    }

    /**
     * @return the key on one line, shortened, for a list
     */
    public String getKeyPreview() {
        return keyError == null && key == null ? NO_KEY : preview(key, keyError);
    }

    /**
     * @return the value on one line, shortened, for a list
     */
    public String getValuePreview() {
        return preview(value, valueError);
    }

    private static String preview(Object decoded, String error) {
        if (error != null) {
            return DESERIALIZATION_ERROR;
        }
        String oneLine = String.valueOf(decoded).replaceAll("\\s+", " ").strip();
        return oneLine.length() > PREVIEW_LENGTH ? oneLine.substring(0, PREVIEW_LENGTH) + "…" : oneLine;
    }

    private static Decoded decode(DataType type, byte[] bytes) {
        try {
            return new Decoded(type.decode(bytes), null);
        } catch (RuntimeException e) {
            return new Decoded(null, e.getMessage());
        }
    }

    private record Decoded(Object value, String error) {
    }

    @Override
    public String toString() {
        return String.format(
                "Partition: %d, Offset: %d, Key: %s, Value: %s",
                this.getPartition(),
                this.getOffset(),
                keyError == null ? String.valueOf(key) : DESERIALIZATION_ERROR,
                valueError == null ? String.valueOf(value) : DESERIALIZATION_ERROR
        );
    }
}
