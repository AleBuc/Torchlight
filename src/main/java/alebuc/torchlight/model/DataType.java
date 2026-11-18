package alebuc.torchlight.model;

import alebuc.torchlight.utils.ValueUtils;
import javafx.util.StringConverter;
import lombok.Getter;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

/**
 * Type of a record key or value, which tells how to decode its raw bytes.
 * <p>
 * Numbers are decoded as written by the Kafka serializers ({@code IntegerSerializer}, {@code LongSerializer},
 * {@code FloatSerializer} and {@code DoubleSerializer}): big-endian, on 4 or 8 bytes. Texts are decoded as UTF-8.
 */
@Getter
public enum DataType {
    STRING("String", bytes -> new String(bytes, StandardCharsets.UTF_8)),
    INTEGER("Integer", bytes -> buffer(bytes, Integer.BYTES).getInt()),
    LONG("Long", bytes -> buffer(bytes, Long.BYTES).getLong()),
    FLOAT("Float", bytes -> buffer(bytes, Float.BYTES).getFloat()),
    DOUBLE("Double", bytes -> buffer(bytes, Double.BYTES).getDouble()),
    JSON("JSON", DataType::decodeJson);
    public static final DataType DEFAULT = STRING;
    private final String name;
    private final Function<byte[], Object> decoder;

    DataType(String name, Function<byte[], Object> decoder) {
        this.name = name;
        this.decoder = decoder;
    }

    /**
     * Decodes raw bytes into a value of this type.
     *
     * @param bytes raw bytes, possibly {@code null} (for instance the value of a tombstone)
     * @return the decoded value, or {@code null} if {@code bytes} is {@code null}
     * @throws IllegalArgumentException if the bytes do not hold a value of this type
     */
    public Object decode(byte[] bytes) {
        return bytes == null ? null : decoder.apply(bytes);
    }

    private static ByteBuffer buffer(byte[] bytes, int expectedSize) {
        if (bytes.length != expectedSize) {
            throw new IllegalArgumentException(
                    "Expected %d bytes, got %d".formatted(expectedSize, bytes.length));
        }
        return ByteBuffer.wrap(bytes);
    }

    private static String decodeJson(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!ValueUtils.isValidJson(text)) {
            throw new IllegalArgumentException("Not a valid JSON document");
        }
        return text;
    }

    public static StringConverter<DataType> getStringConverter() {
        return new StringConverter<>() {
            @Override
            public String toString(DataType type) {
                return type == null ? "" : type.getName();
            }

            @Override
            public DataType fromString(String string) {
                if (string == null) {
                    return null;
                }
                for (DataType t : DataType.values()) {
                    if (t.getName().equals(string)) {
                        return t;
                    }
                }
                return null;
            }
        };
    }

}
