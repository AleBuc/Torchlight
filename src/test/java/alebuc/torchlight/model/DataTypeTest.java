package alebuc.torchlight.model;

import org.apache.kafka.common.serialization.DoubleSerializer;
import org.apache.kafka.common.serialization.FloatSerializer;
import org.apache.kafka.common.serialization.IntegerSerializer;
import org.apache.kafka.common.serialization.LongSerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DataTypeTest {

    @Test
    void decode_string_isUtf8() {
        assertThat(DataType.STRING.decode(new StringSerializer().serialize("t", "héllo"))).isEqualTo("héllo");
    }

    @Test
    void decode_numbers_matchKafkaSerializers() {
        assertThat(DataType.INTEGER.decode(new IntegerSerializer().serialize("t", -42))).isEqualTo(-42);
        assertThat(DataType.LONG.decode(new LongSerializer().serialize("t", 1L << 40))).isEqualTo(1L << 40);
        assertThat(DataType.FLOAT.decode(new FloatSerializer().serialize("t", 1.5f))).isEqualTo(1.5f);
        assertThat(DataType.DOUBLE.decode(new DoubleSerializer().serialize("t", -0.25))).isEqualTo(-0.25);
    }

    @Test
    void decode_json_keepsTheText() {
        assertThat(DataType.JSON.decode("{\"a\":1}".getBytes())).isEqualTo("{\"a\":1}");
    }

    @Test
    void decode_invalidJson_fails() {
        assertThatIllegalArgumentException().isThrownBy(() -> DataType.JSON.decode("{a".getBytes()));
    }

    @Test
    void decode_wrongSize_fails() {
        assertThatIllegalArgumentException().isThrownBy(() -> DataType.INTEGER.decode(new byte[3]));
        assertThatIllegalArgumentException().isThrownBy(() -> DataType.LONG.decode(new byte[4]));
    }

    @ParameterizedTest
    @EnumSource(DataType.class)
    void decode_null_isNull(DataType type) {
        assertThat(type.decode(null)).isNull();
    }

    @Test
    void encode_numbers_areReadBackByDecode() {
        assertThat(DataType.INTEGER.decode(DataType.INTEGER.encode(" -42 "))).isEqualTo(-42);
        assertThat(DataType.LONG.decode(DataType.LONG.encode("1099511627776"))).isEqualTo(1L << 40);
        assertThat(DataType.FLOAT.decode(DataType.FLOAT.encode("1.5"))).isEqualTo(1.5f);
        assertThat(DataType.DOUBLE.decode(DataType.DOUBLE.encode("-0.25"))).isEqualTo(-0.25);
    }

    @Test
    void encode_numbers_matchKafkaSerializers() {
        assertThat(DataType.INTEGER.encode("7")).isEqualTo(new IntegerSerializer().serialize("t", 7));
        assertThat(DataType.LONG.encode("7")).isEqualTo(new LongSerializer().serialize("t", 7L));
    }

    @Test
    void encode_textAndJson_areUtf8() {
        assertThat(DataType.STRING.encode("héllo")).isEqualTo(new StringSerializer().serialize("t", "héllo"));
        assertThat(DataType.JSON.decode(DataType.JSON.encode("{\"a\":1}"))).isEqualTo("{\"a\":1}");
    }

    @Test
    void encode_notAValueOfTheType_saysWhatIsExpected() {
        assertThatIllegalArgumentException().isThrownBy(() -> DataType.INTEGER.encode("abc"))
                .withMessageContaining("abc").withMessageContaining("integer");
        assertThatIllegalArgumentException().isThrownBy(() -> DataType.INTEGER.encode("3000000000"));
        assertThatIllegalArgumentException().isThrownBy(() -> DataType.DOUBLE.encode(""));
        assertThatIllegalArgumentException().isThrownBy(() -> DataType.JSON.encode("{a"));
    }

    @ParameterizedTest
    @EnumSource(DataType.class)
    void encode_null_isNull(DataType type) {
        assertThat(type.encode(null)).isNull();
    }
}
