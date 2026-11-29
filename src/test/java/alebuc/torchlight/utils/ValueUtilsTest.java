package alebuc.torchlight.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ValueUtilsTest {

    @Test
    void stringOf_jsonString_isPrettyPrinted() {
        assertThat(ValueUtils.stringOf("{\"id\":1,\"tags\":[\"a\",\"b\"],\"nested\":{\"ok\":true,\"none\":null}}"))
                .isEqualToNormalizingNewlines("""
                        {
                          "id" : 1,
                          "tags" : [ "a", "b" ],
                          "nested" : {
                            "ok" : true,
                            "none" : null
                          }
                        }""");
    }

    @Test
    void stringOf_nonJsonString_isReturnedUnchanged() {
        assertThat(ValueUtils.stringOf("plain text")).isEqualTo("plain text");
        assertThat(ValueUtils.stringOf("{\"unterminated\": ")).isEqualTo("{\"unterminated\": ");
    }

    @Test
    void stringOf_otherValues_useStringValueOf() {
        assertThat(ValueUtils.stringOf(42L)).isEqualTo("42");
        assertThat(ValueUtils.stringOf(null)).isEqualTo("null");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[1, 2]", "{\"key\": \"value\"}", "\"text\"", "42", "true"})
    void isValidJson_validJson(String value) {
        assertThat(ValueUtils.isValidJson(value)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "plain text", "{", "{\"key\": }", "{} trailing", "[1] [2]"})
    void isValidJson_invalidJson(String value) {
        assertThat(ValueUtils.isValidJson(value)).isFalse();
    }

    @Test
    void bytesToDisplay_null_isShownAsNull() {
        assertThat(ValueUtils.bytesToDisplay(null, false)).isEqualTo("null");
        assertThat(ValueUtils.bytesToDisplay(null, true)).isEqualTo("null");
    }

    @Test
    void bytesToDisplay_utf8_isDecodedAsUtf8() {
        assertThat(ValueUtils.bytesToDisplay("é€".getBytes(java.nio.charset.StandardCharsets.UTF_8), false))
                .isEqualTo("é€");
    }

    @Test
    void bytesToDisplay_invalidUtf8_fallsBackToHex() {
        assertThat(ValueUtils.bytesToDisplay(new byte[]{(byte) 0xff, 0x00, 0x1a}, false)).isEqualTo("ff 00 1a");
    }

    @Test
    void bytesToDisplay_hexRequested_isHex() {
        assertThat(ValueUtils.bytesToDisplay("AB".getBytes(java.nio.charset.StandardCharsets.UTF_8), true))
                .isEqualTo("41 42");
    }

    @Test
    void jsonProblem_validDocument_isNull() {
        assertThat(ValueUtils.jsonProblem("{\"a\": [1, 2.50, null]}")).isNull();
    }

    @Test
    void jsonProblem_givesTheLineAndColumnOfTheProblem() {
        ValueUtils.JsonProblem problem = ValueUtils.jsonProblem("{\n  \"id\": 313,\n  \"amount\": \n}");

        assertThat(problem.line()).isEqualTo(4);
        assertThat(problem.column()).isEqualTo(1);
        assertThat(problem.message()).isNotBlank().doesNotContain("Source");
        assertThat(problem.describe()).startsWith("Line 4, column 1: ");
    }

    @Test
    void jsonProblem_unclosedDocument_staysWithinTheText() {
        ValueUtils.JsonProblem problem = ValueUtils.jsonProblem("{\n  \"a\": 1");

        assertThat(problem.line()).isBetween(1, 2);
        assertThat(problem.message()).doesNotContain("REDACTED");
    }

    @Test
    void jsonProblem_trailingTextOrBlank_isAProblem() {
        assertThat(ValueUtils.jsonProblem("{} x")).isNotNull();
        assertThat(ValueUtils.jsonProblem("  ")).isNotNull();
    }

    @Test
    void prettyJson_indentsAndKeepsOrderAndNumbers() {
        String pretty = ValueUtils.prettyJson("{\"b\":1.50,\"a\":[12345678901234567890,true]}");

        assertThat(pretty.lines().count()).isGreaterThan(3);
        assertThat(pretty.indexOf("\"b\"")).isLessThan(pretty.indexOf("\"a\""));
        assertThat(pretty).contains("1.50", "12345678901234567890");
        assertThat(ValueUtils.jsonProblem(pretty)).isNull();
    }

    @Test
    void prettyJson_putsOneElementPerLineWithoutSpaceBeforeColons() {
        assertThat(ValueUtils.prettyJson("{\"a\":[1,{\"b\":{}}],\"c\":[]}"))
                .isEqualTo("{\n  \"a\": [\n    1,\n    {\n      \"b\": {}\n    }\n  ],\n  \"c\": []\n}");
    }

    @Test
    void prettyJson_invalidDocument_fails() {
        org.assertj.core.api.Assertions.assertThatIllegalArgumentException().isThrownBy(() -> ValueUtils.prettyJson("{a"));
    }
}
