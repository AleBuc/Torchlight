package alebuc.torchlight.store;

import alebuc.torchlight.model.settings.Settings;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/**
 * Reads and writes the {@link Settings} as a JSON object in a single file.
 * <ul>
 *     <li>A missing, empty or unreadable file gives the default settings: the settings never prevent the
 *     application from starting. An unreadable file is replaced by the next save.</li>
 *     <li>Writes are atomic: a temporary file is written in the same directory, then moved over the target.</li>
 * </ul>
 * Methods are synchronized so a single instance can be shared.
 */
@Slf4j
public class SettingsStore {

    private final Path file;
    private final ObjectMapper objectMapper;

    /**
     * @param file path of the JSON file holding the settings; it does not need to exist yet
     */
    public SettingsStore(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath();
        this.objectMapper = JsonMapper.builder()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                // A setting with an unknown value is read with its default, instead of losing the other settings.
                .enable(EnumFeature.READ_UNKNOWN_ENUM_VALUES_USING_DEFAULT_VALUE)
                .enable(SerializationFeature.INDENT_OUTPUT)
                .build();
    }

    /**
     * @return a store backed by {@code ~/.torchlight/settings.json}
     */
    public static SettingsStore defaultStore() {
        return new SettingsStore(Path.of(System.getProperty("user.home"), ".torchlight", "settings.json"));
    }

    /**
     * @return the JSON file backing this store
     */
    public Path getFile() {
        return file;
    }

    /**
     * @return the saved settings, or the default ones if the file is missing, empty or unreadable
     */
    public synchronized Settings load() {
        if (Files.notExists(file)) {
            return Settings.DEFAULT;
        }
        try {
            byte[] content = Files.readAllBytes(file);
            if (new String(content, StandardCharsets.UTF_8).isBlank()) {
                return Settings.DEFAULT;
            }
            Settings settings = objectMapper.readValue(content, Settings.class);
            return settings == null ? Settings.DEFAULT : settings;
        } catch (IOException | JacksonException e) {
            log.warn("Unreadable settings file {}, using the default settings: {}", file, e.getMessage());
            return Settings.DEFAULT;
        }
    }

    /**
     * Writes the settings, replacing the saved ones.
     *
     * @throws IOException if the file could not be written
     */
    public synchronized void save(Settings settings) throws IOException {
        Objects.requireNonNull(settings, "settings");
        byte[] content;
        try {
            content = objectMapper.writeValueAsBytes(settings);
        } catch (JacksonException e) {
            // Jackson 3 exceptions are unchecked: keep reporting serialization failures as I/O errors.
            throw new IOException("Could not serialize the settings", e);
        }
        Path directory = file.getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, file.getFileName().toString(), ".tmp");
        try {
            Files.write(temporary, content);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                log.debug("Atomic move not supported in {}, falling back to a regular move", directory);
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
