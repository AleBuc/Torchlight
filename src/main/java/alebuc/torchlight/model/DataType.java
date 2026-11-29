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
    STRING("String", bytes -> new String(bytes, StandardCharsets.UTF_8),
            text -> text.getBytes(StandardCharsets.UTF_8)),
    INTEGER("Integer", bytes -> buffer(bytes, Integer.BYTES).getInt(),
            text -> ByteBuffer.allocate(Integer.BYTES).putInt(number(text, "an integer", Integer::parseInt)).array()),
    LONG("Long", bytes -> buffer(bytes, Long.BYTES).getLong(),
            text -> ByteBuffer.allocate(Long.BYTES).putLong(number(text, "a long integer", Long::parseLong)).array()),
    FLOAT("Float", bytes -> buffer(bytes, Float.BYTES).getFloat(),
            text -> ByteBuffer.allocate(Float.BYTES).putFloat(number(text, "a number", Float::parseFloat)).array()),
    DOUBLE("Double", bytes -> buffer(bytes, Double.BYTES).getDouble(),
            text -> ByteBuffer.allocate(Double.BYTES).putDouble(number(text, "a number", Double::parseDouble)).array()),
    JSON("JSON", DataType::decodeJson, DataType::encodeJson);
    public static final DataType DEFAULT = STRING;
    private final String name;
    private final Function<byte[], Object> decoder;
    private final Function<String, byte[]> encoder;

    DataType(String name, Function<byte[], Object> decoder, Function<String, byte[]> encoder) {
        this.name = name;
        this.decoder = decoder;
        this.encoder = encoder;
    }

    /**
     * Encodes a typed text into the bytes the matching Kafka serializer would write, so that {@link #decode}
     * gives the value back.
     *
     * @param text the value as typed, possibly {@code null} (no key, or the value of a tombstone)
     * @return the raw bytes, or {@code null} if {@code text} is {@code null}
     * @throws IllegalArgumentException if the text is not a value of this type; its message says what is expected
     */
    public byte[] encode(String text) {
        return text == null ? null : encoder.apply(text);
    }

    private static <T> T number(String text, String expected, Function<String, T> parser) {
        try {
            return parser.apply(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\u201c%s\u201d is not %s.".formatted(text.trim(), expected), e);
        }
    }

    private static byte[] encodeJson(String text) {
        if (!ValueUtils.isValidJson(text)) {
            throw new IllegalArgumentException("This is not a valid JSON document.");
        }
        return text.getBytes(StandardCharsets.UTF_8);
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
