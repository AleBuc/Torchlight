package alebuc.torchlight.producer;

import java.time.Instant;

/**
 * Where the cluster wrote a message.
 *
 * @param partition the partition it was written to
 * @param offset    its offset in this partition
 * @param timestamp its timestamp
 */
public record SentMessage(int partition, long offset, Instant timestamp) {
}
