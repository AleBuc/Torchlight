package alebuc.torchlight.utils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

@Slf4j
@RequiredArgsConstructor
public class ValueUtils {
    private static final ObjectMapper objectMapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private static final ObjectWriter writer = objectMapper.writerWithDefaultPrettyPrinter();

    public static String stringOf(Object object) {
        if (object instanceof String string){
            if (isValidJson(string)) {
                try {
                    JsonNode json = objectMapper.readTree(string);
                    return writer.writeValueAsString(json);
                } catch (JacksonException e) {
                    log.error("Error during JSON value deserialization.",e);
                    return string;
                }
            }
            return string;
        }
        return String.valueOf(object);
    }

    /**
     * Decodes raw bytes, such as a header value, for display.
     *
     * @param bytes raw value, possibly {@code null}
     * @param hex   {@code true} to always show the bytes in hexadecimal
     * @return {@code "null"} for a {@code null} value, the UTF-8 text if the bytes are valid UTF-8 and
     * {@code hex} is {@code false}, the hexadecimal dump otherwise
     */
    public static String bytesToDisplay(byte[] bytes, boolean hex) {
        if (bytes == null) {
            return "null";
        }
        if (!hex) {
            try {
                return StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes))
                        .toString();
            } catch (CharacterCodingException _) {
                // Not text: fall back to hexadecimal.
            }
        }
        return HexFormat.ofDelimiter(" ").formatHex(bytes);
    }

    public static boolean isValidJson(String string) {
        if (StringUtils.isBlank(string)) {
            return false;
        }
        try {
            objectMapper.readTree(string);
        } catch (JacksonException e) {
            return false;
        }
        return true;
    }
}
