package alebuc.torchlight.consumer;

import alebuc.torchlight.model.Event;

import java.util.List;

/**
 * What one {@code poll()} of a reading brought.
 *
 * @param readCount number of messages read
 * @param retained  the events retained by the filters, in reading order
 */
public record ReadBatch(int readCount, List<Event> retained) {
}
