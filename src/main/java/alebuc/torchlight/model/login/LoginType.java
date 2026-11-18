package alebuc.torchlight.model.login;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * How Torchlight authenticates to the cluster, named after the Kafka mechanism.
 */
@AllArgsConstructor
@Getter
public enum LoginType {
    /**
     * No authentication. Also used for unknown types read from a profile file.
     */
    @JsonEnumDefaultValue
    NONE("None", null, false),
    /**
     * SASL/PLAIN. Profiles saved with the former "Client Credentials" type are read as this one, the closest match.
     */
    @JsonAlias("CLIENT_CREDENTIALS")
    SASL_PLAIN("SASL/PLAIN", "PLAIN", true),
    SASL_SCRAM_SHA_256("SASL/SCRAM-SHA-256", "SCRAM-SHA-256", true),
    SASL_SCRAM_SHA_512("SASL/SCRAM-SHA-512", "SCRAM-SHA-512", true),
    /**
     * TLS without SASL: the cluster is reached over TLS and the client is not authenticated by a password.
     */
    SSL("SSL", null, false);
    public static final LoginType DEFAULT = NONE;

    private final String name;
    /**
     * Value of {@code sasl.mechanism}, {@code null} if this type does not use SASL.
     */
    private final String saslMechanism;
    /**
     * {@code true} if this type needs a username and a secret.
     */
    private final boolean credentials;

    public boolean isSasl() {
        return saslMechanism != null;
    }
}
