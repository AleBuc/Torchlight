package alebuc.torchlight.utils;

import alebuc.torchlight.utils.ErrorMessages.Cause;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.common.errors.SaslAuthenticationException;
import org.apache.kafka.common.errors.SslAuthenticationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorMessagesTest {

    @Test
    void connection_timeout_pointsToTheAddress() {
        ErrorMessages.Message message = ErrorMessages.connection(
                new TimeoutException("Timeout expired while fetching topic metadata"), "kafka:9092");

        assertThat(message.cause()).isEqualTo(Cause.ADDRESS);
        assertThat(message.summary()).contains("kafka:9092").doesNotContain("TimeoutException");
        assertThat(message.details()).contains("TimeoutException", "Timeout expired");
    }

    @Test
    void connection_badPassword_pointsToTheCredentials() {
        ErrorMessages.Message message = ErrorMessages.connection(
                new KafkaException(new SaslAuthenticationException("Authentication failed")), "kafka:9092");

        assertThat(message.cause()).isEqualTo(Cause.CREDENTIALS);
        assertThat(message.summary()).isEqualTo("The cluster rejected the username or password.");
    }

    @Test
    void connection_tlsFailure_pointsToTls() {
        ErrorMessages.Message message = ErrorMessages.connection(
                new SslAuthenticationException("SSL handshake failed"), "kafka:9093");

        assertThat(message.cause()).isEqualTo(Cause.TLS);
    }

    @Test
    void connection_unknownHost_pointsToTheAddress() {
        ErrorMessages.Message message = ErrorMessages.connection(
                new KafkaException(new ConfigException("No resolvable bootstrap urls given in bootstrap.servers")),
                "nowhere:9092");

        assertThat(message.cause()).isEqualTo(Cause.ADDRESS);
        assertThat(message.summary()).isEqualTo("The host nowhere could not be found. Check its spelling.");
    }

    @Test
    void reading_missingTopic_suggestsRefreshing() {
        ErrorMessages.Message message = ErrorMessages.reading(new IllegalStateException("Topic doomed does not exist."));

        assertThat(message.summary()).contains("no longer exists").contains("Refresh");
    }

    @Test
    void reading_notAuthorized_saysSo() {
        ErrorMessages.Message message = ErrorMessages.reading(new TopicAuthorizationException(Set.of("secret")));

        assertThat(message.cause()).isEqualTo(Cause.CREDENTIALS);
        assertThat(message.summary()).contains("not allowed");
    }

    @Test
    void unknownFailure_keepsItsMessage() {
        ErrorMessages.Message message = ErrorMessages.reading(new RuntimeException("disk full"));

        assertThat(message.summary()).contains("disk full");
    }

    @Test
    void topicCreation_existingTopic_namesIt() {
        ErrorMessages.Message message = ErrorMessages.topicCreation(
                new org.apache.kafka.common.errors.TopicExistsException("Topic 'orders' already exists."), "orders");

        assertThat(message.summary()).contains("orders", "already exists").doesNotContain("Exception");
        assertThat(message.details()).contains("TopicExistsException");
    }

    @Test
    void topicCreation_tooManyCopies_saysToLowerThem() {
        ErrorMessages.Message message = ErrorMessages.topicCreation(
                new org.apache.kafka.common.errors.InvalidReplicationFactorException("Unable to replicate"), "orders");

        assertThat(message.summary()).contains("fewer brokers");
    }

    @Test
    void producing_timeout_warnsThatTheMessageMayNotBeWritten() {
        ErrorMessages.Message message = ErrorMessages.producing(new TimeoutException("Expiring 1 record(s)"));

        assertThat(message.cause()).isEqualTo(Cause.ADDRESS);
        assertThat(message.summary()).contains("may not have been written");
    }

    @Test
    void producing_tooLarge_saysSo() {
        ErrorMessages.Message message = ErrorMessages.producing(
                new org.apache.kafka.common.errors.RecordTooLargeException("too large"));

        assertThat(message.summary()).contains("larger than the cluster accepts");
    }
}
