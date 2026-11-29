package alebuc.torchlight.utils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.core.util.Separators;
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
    /** Two spaces per level, one property or element per line, and no space before a colon. */
    private static final DefaultPrettyPrinter PRETTY_PRINTER = new DefaultPrettyPrinter(
            Separators.createDefaultInstance()
                    .withObjectNameValueSpacing(Separators.Spacing.AFTER)
                    .withObjectEmptySeparator("")
                    .withArrayEmptySeparator(""))
            .withObjectIndenter(new DefaultIndenter("  ", "\n"))
            .withArrayIndenter(new DefaultIndenter("  ", "\n"));
    /** Reads numbers without rounding them, so that a document written back holds the same values. */
    private static final ObjectMapper exactMapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS)
            .build();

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

    /**
     * What makes a text an invalid JSON document, and where.
     *
     * @param line    line of the problem, starting at 1
     * @param column  column of the problem in this line, starting at 1
     * @param message what is wrong, as said by the parser
     */
    public record JsonProblem(int line, int column, String message) {

        /**
         * @return the problem with its position, such as "Line 3, column 5: Unexpected character…"
         */
        public String describe() {
            return "Line %d, column %d: %s".formatted(line, column, message);
        }
    }

    /**
     * Checks a JSON document.
     *
     * @param text the document
     * @return the first problem found, or {@code null} if the document is valid. A blank text is a problem.
     */
    public static JsonProblem jsonProblem(String text) {
        if (StringUtils.isBlank(text)) {
            return new JsonProblem(1, 1, "The document is empty.");
        }
        try {
            exactMapper.readTree(text);
            return null;
        } catch (JacksonException e) {
            TokenStreamLocation location = e.getLocation();
            int lineCount = (int) text.lines().count() + (text.endsWith("\n") ? 1 : 0);
            int line = location == null || location.getLineNr() < 1 ? 1 : Math.min(location.getLineNr(), Math.max(lineCount, 1));
            int column = location == null || location.getColumnNr() < 1 ? 1 : location.getColumnNr();
            // The parser repeats the source and position in its messages: the position is already given.
            String message = StringUtils.defaultIfBlank(e.getOriginalMessage(), "Invalid JSON")
                    .replaceAll("\\[Source: [^;\\]]*; ", "[")
                    .replaceAll("\\s*\\n\\s*", " ")
                    .trim();
            return new JsonProblem(line, column, message);
        }
    }

    /**
     * Indents a JSON document, keeping the order of its properties and its numbers as written.
     *
     * @param text a valid JSON document
     * @return the document, one property or element per line
     * @throws IllegalArgumentException if the text is not a valid JSON document
     */
    public static String prettyJson(String text) {
        try {
            return exactMapper.writer().with(PRETTY_PRINTER).writeValueAsString(exactMapper.readTree(text));
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Not a valid JSON document", e);
        }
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
