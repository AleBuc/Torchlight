package alebuc.torchlight.model;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.LongSerializer;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class EventTest {

    private static final ConsumerRecord<byte[], byte[]> RECORD = new ConsumerRecord<>("t", 0, 7L,
            "{\"a\":1}".getBytes(StandardCharsets.UTF_8), new LongSerializer().serialize("t", 42L));

    @Test
    void withTypes_decodesTheRecordAgain() {
        Event asStrings = new Event(RECORD, DataType.STRING, DataType.STRING);

        Event decoded = asStrings.withTypes(DataType.JSON, DataType.LONG);

        assertThat(decoded.getKey()).isEqualTo("{\"a\":1}");
        assertThat(decoded.getKeyType()).isEqualTo(DataType.JSON);
        assertThat(decoded.getValue()).isEqualTo(42L);
        assertThat(decoded.getValueError()).isNull();
        assertThat(decoded.getOffset()).isEqualTo(7L);
    }

    @Test
    void withTypes_sameTypes_returnsTheSameEvent() {
        Event event = new Event(RECORD, DataType.STRING, DataType.LONG);

        assertThat(event.withTypes(DataType.STRING, DataType.LONG)).isSameAs(event);
    }

    @Test
    void wrongType_keepsTheErrorInsteadOfFailing() {
        Event event = new Event(RECORD, DataType.LONG, DataType.STRING);

        assertThat(event.getKey()).isNull();
        assertThat(event.getKeyError()).isNotBlank();
        assertThat(event.getKeyPreview()).isEqualTo("Deserialization error");
    }

    @Test
    void nullKey_isShownAsNoKey() {
        Event event = new Event(new ConsumerRecord<>("t", 0, 1L, null, "v".getBytes(StandardCharsets.UTF_8)),
                DataType.STRING, DataType.STRING);

        assertThat(event.getKeyPreview()).isEqualTo(Event.NO_KEY);
    }
}
