package alebuc.torchlight.configuration;

import alebuc.torchlight.model.login.LoginType;
import lombok.Builder;
import org.apache.commons.lang3.StringUtils;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.security.auth.SecurityProtocol;
import org.apache.kafka.common.security.plain.PlainLoginModule;
import org.apache.kafka.common.security.scram.ScramLoginModule;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;

import java.util.Locale;
import java.util.Optional;
import java.util.Properties;

/**
 * Connection settings of the cluster. The secret is only kept in memory.
 *
 * @param brokerUrl      bootstrap servers, {@code host:port}
 * @param loginType      authentication type, {@link LoginType#NONE} if {@code null}
 * @param username       username of the SASL types
 * @param secret         password of the SASL types
 * @param tls            {@code true} to reach a SASL cluster over TLS; ignored for {@link LoginType#SSL}, always over TLS
 * @param truststorePath truststore holding the certificates of the cluster, {@code null} to use the JVM ones
 */
@Builder
public record KafkaProperties(
        String brokerUrl,
        LoginType loginType,
        String username,
        String secret,
        boolean tls,
        String truststorePath
) {

    /**
     * Gets Kafka cluster properties
     *
     * @return retrieved properties
     */
    public Properties getProperties() {
        Properties properties = getClientProperties();
        properties.setProperty(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        properties.setProperty(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        properties.setProperty(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, String.valueOf(false));
        properties.setProperty(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        // Reading a topic that no longer exists must fail, not create it.
        properties.setProperty(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, String.valueOf(false));
        return properties;
    }

    /**
     * Gets the properties shared by every Kafka client: the address of the cluster and how to log in.
     * They are enough for an admin client.
     */
    public Properties getClientProperties() {
        Properties properties = new Properties();
        properties.setProperty(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, brokerUrl);
        addSecurity(properties);
        return properties;
    }

    /**
     * Gets the properties of a producer sending raw bytes. A send fails after 30 seconds at most, rather than
     * the two minutes of the Kafka defaults, so that an unreachable cluster is reported while the user waits.
     */
    public Properties getProducerProperties() {
        Properties properties = getClientProperties();
        properties.setProperty(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class.getName());
        properties.setProperty(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class.getName());
        properties.setProperty(ProducerConfig.ACKS_CONFIG, "all");
        properties.setProperty(ProducerConfig.MAX_BLOCK_MS_CONFIG, "15000");
        properties.setProperty(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, "15000");
        properties.setProperty(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, "30000");
        // Sent one by one, by hand: nothing to wait for.
        properties.setProperty(ProducerConfig.LINGER_MS_CONFIG, "0");
        return properties;
    }

    private void addSecurity(Properties properties) {
        LoginType type = Optional.ofNullable(loginType).orElse(LoginType.DEFAULT);
        properties.setProperty(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, securityProtocol(type).name);
        if (type.isSasl()) {
            properties.setProperty(SaslConfigs.SASL_MECHANISM, type.getSaslMechanism());
            properties.setProperty(SaslConfigs.SASL_JAAS_CONFIG, jaasConfig(type));
        }
        if (usesTls(type) && StringUtils.isNotBlank(truststorePath)) {
            properties.setProperty(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, truststorePath.trim());
            properties.setProperty(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, truststoreType(truststorePath.trim()));
        }
    }

    private SecurityProtocol securityProtocol(LoginType type) {
        if (type.isSasl()) {
            return tls ? SecurityProtocol.SASL_SSL : SecurityProtocol.SASL_PLAINTEXT;
        }
        return type == LoginType.SSL ? SecurityProtocol.SSL : SecurityProtocol.PLAINTEXT;
    }

    private boolean usesTls(LoginType type) {
        return type == LoginType.SSL || (type.isSasl() && tls);
    }

    private String jaasConfig(LoginType type) {
        String loginModule = type == LoginType.SASL_PLAIN
                ? PlainLoginModule.class.getName()
                : ScramLoginModule.class.getName();
        return "%s required username=\"%s\" password=\"%s\";"
                .formatted(loginModule, escape(username), escape(secret));
    }

    /**
     * Never shows the secret, for instance in a log.
     */
    @Override
    public String toString() {
        return "KafkaProperties[brokerUrl=%s, loginType=%s, username=%s, tls=%s, truststorePath=%s]"
                .formatted(brokerUrl, loginType, username, tls, truststorePath);
    }

    /**
     * Escapes a value for a quoted JAAS option.
     */
    private static String escape(String value) {
        return StringUtils.defaultString(value).replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * @return {@code PEM} for a certificate file, {@code PKCS12} for a {@code .p12} or {@code .pfx} file,
     * {@code JKS} otherwise
     */
    private static String truststoreType(String path) {
        String lowerCase = path.toLowerCase(Locale.ROOT);
        if (StringUtils.endsWithAny(lowerCase, ".pem", ".crt", ".cer")) {
            return "PEM";
        }
        if (StringUtils.endsWithAny(lowerCase, ".p12", ".pfx")) {
            return "PKCS12";
        }
        return "JKS";
    }
}
