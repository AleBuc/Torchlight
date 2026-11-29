package alebuc.torchlight.configuration;

import alebuc.torchlight.model.login.LoginType;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaPropertiesTest {

    private static KafkaProperties.KafkaPropertiesBuilder builder(LoginType type) {
        return KafkaProperties.builder().brokerUrl("host:9092").loginType(type);
    }

    @Test
    void none_isPlaintextWithoutSasl() {
        Properties properties = builder(LoginType.NONE).build().getProperties();

        assertThat(properties.getProperty("security.protocol")).isEqualTo("PLAINTEXT");
        assertThat(properties).doesNotContainKeys("sasl.mechanism", "sasl.jaas.config", "ssl.truststore.location");
    }

    @Test
    void saslPlain_setsMechanismAndJaasConfig() {
        Properties properties = builder(LoginType.SASL_PLAIN).username("alice").secret("pa\"ss\\word").build()
                .getProperties();

        assertThat(properties.getProperty("security.protocol")).isEqualTo("SASL_PLAINTEXT");
        assertThat(properties.getProperty("sasl.mechanism")).isEqualTo("PLAIN");
        assertThat(properties.getProperty("sasl.jaas.config")).isEqualTo(
                "org.apache.kafka.common.security.plain.PlainLoginModule required "
                        + "username=\"alice\" password=\"pa\\\"ss\\\\word\";");
    }

    @Test
    void saslScramOverTls_usesSaslSslAndTheTruststore() {
        Properties properties = builder(LoginType.SASL_SCRAM_SHA_256).username("bob").secret("s").tls(true)
                .truststorePath("/certs/ca.pem").build().getProperties();

        assertThat(properties.getProperty("security.protocol")).isEqualTo("SASL_SSL");
        assertThat(properties.getProperty("sasl.mechanism")).isEqualTo("SCRAM-SHA-256");
        assertThat(properties.getProperty("sasl.jaas.config"))
                .startsWith("org.apache.kafka.common.security.scram.ScramLoginModule required");
        assertThat(properties.getProperty("ssl.truststore.location")).isEqualTo("/certs/ca.pem");
        assertThat(properties.getProperty("ssl.truststore.type")).isEqualTo("PEM");
    }

    @Test
    void ssl_usesSslWithoutSasl() {
        Properties properties = builder(LoginType.SSL).truststorePath("/certs/truststore.p12").build().getProperties();

        assertThat(properties.getProperty("security.protocol")).isEqualTo("SSL");
        assertThat(properties).doesNotContainKeys("sasl.mechanism", "sasl.jaas.config");
        assertThat(properties.getProperty("ssl.truststore.type")).isEqualTo("PKCS12");
    }

    @Test
    void truststoreWithoutTls_isIgnored() {
        Properties properties = builder(LoginType.SASL_SCRAM_SHA_512).username("u").secret("s")
                .truststorePath("/certs/ca.pem").build().getProperties();

        assertThat(properties.getProperty("security.protocol")).isEqualTo("SASL_PLAINTEXT");
        assertThat(properties).doesNotContainKey("ssl.truststore.location");
    }

    @Test
    void toString_hidesTheSecret() {
        assertThat(builder(LoginType.SASL_PLAIN).username("u").secret("hunter2").build().toString())
                .doesNotContain("hunter2");
    }
}
