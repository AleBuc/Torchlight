package alebuc.torchlight.utils;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.common.errors.AuthorizationException;
import org.apache.kafka.common.errors.InvalidPartitionsException;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.apache.kafka.common.errors.InvalidTopicException;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.SaslAuthenticationException;
import org.apache.kafka.common.errors.SslAuthenticationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;

import javax.net.ssl.SSLException;
import java.net.UnknownHostException;
import java.util.List;

/**
 * Turns the failures of the Kafka client into messages a user can act on: what failed, and what to check.
 * The technical message stays available as details.
 */
public final class ErrorMessages {

    private ErrorMessages() {
    }

    /**
     * Which part of the connection form a failure is about, so that it is shown beside the right fields.
     */
    public enum Cause {
        /**
         * The address: host, port, or a cluster that does not answer.
         */
        ADDRESS,
        /**
         * The username and password.
         */
        CREDENTIALS,
        /**
         * TLS: the truststore, or TLS used against a plaintext cluster or the other way round.
         */
        TLS,
        /**
         * Anything else.
         */
        OTHER
    }

    /**
     * @param summary what failed and what to check, in one or two sentences
     * @param cause   the part of the connection the failure is about
     * @param details the technical message, for a "details" disclosure
     */
    public record Message(String summary, Cause cause, String details) {
    }

    /**
     * Describes a failure to connect to a cluster.
     *
     * @param failure   the failure
     * @param brokerUrl the address used, {@code host:port}
     */
    public static Message connection(Throwable failure, String brokerUrl) {
        String details = details(failure);
        String target = StringUtils.defaultIfBlank(brokerUrl, "this address");
        if (has(failure, SaslAuthenticationException.class)) {
            return new Message("The cluster rejected the username or password.", Cause.CREDENTIALS, details);
        }
        if (has(failure, SslAuthenticationException.class) || has(failure, SSLException.class)) {
            return new Message("The secure connection (TLS) failed. Check the truststore, and that the cluster "
                    + "expects TLS on this port.", Cause.TLS, details);
        }
        if (has(failure, UnknownHostException.class) || isUnresolvableAddress(failure)) {
            String host = StringUtils.defaultIfBlank(StringUtils.substringBeforeLast(brokerUrl, ":"), target);
            return new Message("The host %s could not be found. Check its spelling.".formatted(host),
                    Cause.ADDRESS, details);
        }
        if (has(failure, TimeoutException.class) || has(failure, java.util.concurrent.TimeoutException.class)) {
            return new Message(("No broker answered at %s. Check the host and port, and whether the cluster "
                    + "needs TLS or a login.").formatted(target), Cause.ADDRESS, details);
        }
        if (has(failure, ConfigException.class)) {
            return new Message("The connection settings are not valid: " + rootMessage(failure), Cause.OTHER,
                    details);
        }
        return new Message("Could not connect to %s: %s".formatted(target, rootMessage(failure)), Cause.OTHER,
                details);
    }

    /**
     * Describes a failure while reading a topic.
     *
     * @param failure the failure
     */
    public static Message reading(Throwable failure) {
        String details = details(failure);
        Throwable root = ExceptionUtils.getRootCause(failure);
        if (root instanceof IllegalStateException && StringUtils.contains(root.getMessage(), "does not exist")) {
            return new Message("This topic no longer exists on the cluster. Refresh the topic list.", Cause.OTHER,
                    details);
        }
        if (has(failure, AuthorizationException.class)) {
            return new Message("This user is not allowed to read this topic.", Cause.CREDENTIALS, details);
        }
        if (has(failure, TimeoutException.class)) {
            return new Message("The cluster stopped answering. Check that it is still reachable, then retry.",
                    Cause.ADDRESS, details);
        }
        return new Message("The reading stopped: " + rootMessage(failure), Cause.OTHER, details);
    }

    /**
     * Describes a failure while loading the topic list.
     *
     * @param failure the failure
     */
    public static Message topicList(Throwable failure) {
        String details = details(failure);
        if (has(failure, TimeoutException.class)) {
            return new Message("The cluster did not answer in time. Check that it is still reachable, then refresh.",
                    Cause.ADDRESS, details);
        }
        if (has(failure, AuthorizationException.class)) {
            return new Message("This user is not allowed to list the topics.", Cause.CREDENTIALS, details);
        }
        return new Message("The topic list could not be loaded: " + rootMessage(failure), Cause.OTHER, details);
    }

    /**
     * Describes a failure to create a topic.
     *
     * @param failure   the failure
     * @param topicName the name asked for
     */
    public static Message topicCreation(Throwable failure, String topicName) {
        String details = details(failure);
        if (has(failure, TopicExistsException.class)) {
            return new Message("A topic named \u201c%s\u201d already exists.".formatted(topicName), Cause.OTHER,
                    details);
        }
        if (has(failure, InvalidTopicException.class)) {
            return new Message("The cluster refused this name: " + rootMessage(failure), Cause.OTHER, details);
        }
        if (has(failure, InvalidReplicationFactorException.class)) {
            return new Message("The cluster has fewer brokers than this number of copies. Lower it.", Cause.OTHER,
                    details);
        }
        if (has(failure, InvalidPartitionsException.class)) {
            return new Message("The cluster refused this number of partitions: " + rootMessage(failure),
                    Cause.OTHER, details);
        }
        if (has(failure, AuthorizationException.class)) {
            return new Message("This user is not allowed to create topics.", Cause.CREDENTIALS, details);
        }
        if (has(failure, TimeoutException.class) || has(failure, java.util.concurrent.TimeoutException.class)) {
            return new Message("The cluster did not answer in time. The topic may still have been created: "
                    + "refresh the topic list before retrying.", Cause.ADDRESS, details);
        }
        return new Message("The topic could not be created: " + rootMessage(failure), Cause.OTHER, details);
    }

    /**
     * Describes a failure to send a message to a topic.
     *
     * @param failure the failure
     */
    public static Message producing(Throwable failure) {
        String details = details(failure);
        if (has(failure, RecordTooLargeException.class)) {
            return new Message("This message is larger than the cluster accepts.", Cause.OTHER, details);
        }
        if (has(failure, AuthorizationException.class)) {
            return new Message("This user is not allowed to write to this topic.", Cause.CREDENTIALS, details);
        }
        if (has(failure, UnknownTopicOrPartitionException.class)) {
            return new Message("This topic or partition no longer exists on the cluster. Refresh the topic list.",
                    Cause.OTHER, details);
        }
        if (has(failure, TimeoutException.class) || has(failure, java.util.concurrent.TimeoutException.class)) {
            return new Message("The cluster did not confirm the message in time. It may not have been written: "
                    + "check the topic before sending it again.", Cause.ADDRESS, details);
        }
        return new Message("The message was not sent: " + rootMessage(failure), Cause.OTHER, details);
    }

    private static boolean has(Throwable failure, Class<? extends Throwable> type) {
        return ExceptionUtils.indexOfType(failure, type) >= 0;
    }

    private static boolean isUnresolvableAddress(Throwable failure) {
        List<Throwable> chain = ExceptionUtils.getThrowableList(failure);
        return chain.stream().anyMatch(t -> StringUtils.containsIgnoreCase(t.getMessage(), "No resolvable bootstrap"));
    }

    private static String rootMessage(Throwable failure) {
        Throwable root = ExceptionUtils.getRootCause(failure);
        String message = root == null ? null : root.getMessage();
        return StringUtils.defaultIfBlank(message, root == null ? "unknown error" : root.getClass().getSimpleName());
    }

    private static String details(Throwable failure) {
        return ExceptionUtils.getThrowableList(failure).stream()
                .map(t -> t.getClass().getName() + ": " + StringUtils.defaultString(t.getMessage()))
                .reduce((first, second) -> first + "\nCaused by " + second)
                .orElse("");
    }
}
