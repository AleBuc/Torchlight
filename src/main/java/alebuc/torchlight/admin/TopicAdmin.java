package alebuc.torchlight.admin;

import alebuc.torchlight.configuration.KafkaProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.KafkaException;

import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.regex.Pattern;

/**
 * Changes the topics of the cluster. For now: creates one.
 */
@Slf4j
public class TopicAdmin {

    /** The longest name Kafka accepts. */
    public static final int MAX_NAME_LENGTH = 249;
    private static final Pattern LEGAL_NAME = Pattern.compile("[a-zA-Z0-9._-]+");

    private final KafkaProperties kafkaProperties;

    public TopicAdmin(KafkaProperties kafkaProperties) {
        this.kafkaProperties = kafkaProperties;
    }

    /**
     * Checks a topic name against the rules of Kafka, before asking the cluster.
     *
     * @return what is wrong with the name, or {@code null} if it is valid
     */
    public static String nameProblem(String name) {
        if (StringUtils.isBlank(name)) {
            return "Give the topic a name.";
        }
        if (name.equals(".") || name.equals("..")) {
            return "A topic cannot be named “.” or “..”.";
        }
        if (name.length() > MAX_NAME_LENGTH) {
            return "A topic name holds %d characters at most.".formatted(MAX_NAME_LENGTH);
        }
        if (!LEGAL_NAME.matcher(name).matches()) {
            return "Use only letters, digits, dots, hyphens and underscores.";
        }
        return null;
    }

    /**
     * Creates a topic. Blocks until the cluster answers or 30 seconds have passed, so it must not be called on
     * the JavaFX application thread.
     *
     * @param name              name of the topic
     * @param partitions        number of partitions, at least 1
     * @param replicationFactor number of copies of each partition, at least 1 and at most the number of brokers
     * @throws KafkaException if the cluster refuses, for instance because the topic already exists
     */
    public void createTopic(String name, int partitions, short replicationFactor) {
        Properties properties = kafkaProperties.getClientProperties();
        properties.setProperty(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, "15000");
        properties.setProperty(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, "30000");
        try (Admin admin = Admin.create(properties)) {
            admin.createTopics(List.of(new NewTopic(name, partitions, replicationFactor))).all().get();
            log.info("Topic {} created with {} partition(s) and {} copy(ies).", name, partitions, replicationFactor);
        } catch (ExecutionException e) {
            log.warn("Could not create topic {}", name, e.getCause());
            throw e.getCause() instanceof KafkaException kafkaException ? kafkaException : new KafkaException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KafkaException("Interrupted while creating topic " + name, e);
        }
    }
}
