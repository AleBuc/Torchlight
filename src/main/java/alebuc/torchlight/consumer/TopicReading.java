package alebuc.torchlight.consumer;

import org.apache.kafka.clients.consumer.KafkaConsumer;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Controls one reading of a topic, from the JavaFX thread, while {@link KafkaEventConsumer#processEvents} runs on
 * its own thread.
 * <p>
 * {@link KafkaConsumer} is not thread-safe: this class only sets flags, which the reading thread reads before each
 * {@code poll()} to call {@code pause()} or {@code resume()} itself. The only consumer method called from another
 * thread is {@link KafkaConsumer#wakeup()}, which is meant for it.
 */
public class TopicReading {

    private final AtomicBoolean paused = new AtomicBoolean();
    private final AtomicBoolean stopped = new AtomicBoolean();
    private volatile KafkaConsumer<?, ?> consumer;

    /**
     * Pauses the reading: the position is kept, and no new message is published until {@link #resume()}.
     */
    public void pause() {
        paused.set(true);
        wakeup();
    }

    /**
     * Resumes the reading from where it was paused.
     */
    public void resume() {
        paused.set(false);
        wakeup();
    }

    /**
     * Stops the reading for good, for instance when its window is closed. The consumer is then closed.
     */
    public void stop() {
        stopped.set(true);
        wakeup();
    }

    public boolean isPaused() {
        return paused.get();
    }

    public boolean isStopped() {
        return stopped.get();
    }

    /**
     * Called by the reading thread, so that a pending {@code poll()} can be interrupted.
     */
    void attach(KafkaConsumer<?, ?> consumer) {
        this.consumer = consumer;
        if (isStopped()) {
            // Stopped before the consumer was attached.
            consumer.wakeup();
        }
    }

    private void wakeup() {
        KafkaConsumer<?, ?> current = consumer;
        if (current != null) {
            current.wakeup();
        }
    }
}
