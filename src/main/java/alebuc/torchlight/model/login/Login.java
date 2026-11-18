package alebuc.torchlight.model.login;

/**
 * A saved connection profile, as stored in {@code ~/.torchlight/login.json}.
 * <p>
 * The secret is deliberately not part of this model: it is never written to disk
 * and must be typed again on each connection.
 *
 * @param name           unique profile name, used as the profile key
 * @param host           Kafka broker host
 * @param port           Kafka broker port
 * @param type           authentication type
 * @param username       username for the SASL types, {@code null} otherwise
 * @param tls            {@code true} to reach a SASL cluster over TLS (always the case for {@link LoginType#SSL})
 * @param truststorePath truststore holding the certificates of the cluster (PEM, PKCS12 or JKS), {@code null} to
 *                       use the certificates trusted by the JVM
 */
public record Login(
        String name,
        String host,
        int port,
        LoginType type,
        String username,
        boolean tls,
        String truststorePath
) {

    /**
     * Creates a profile without TLS.
     */
    public Login(String name, String host, int port, LoginType type, String username) {
        this(name, host, port, type, username, false, null);
    }
}
