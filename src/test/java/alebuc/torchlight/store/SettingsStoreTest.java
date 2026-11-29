package alebuc.torchlight.store;

import alebuc.torchlight.model.settings.Appearance;
import alebuc.torchlight.model.settings.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsStoreTest {

    @TempDir
    Path tempDir;

    private Path file() {
        return tempDir.resolve(".torchlight").resolve("settings.json");
    }

    private SettingsStore store() {
        return new SettingsStore(file());
    }

    @Test
    void load_missingDirectoryAndFile_returnsDefaultsWithoutCreatingAnything() {
        assertThat(store().load()).isEqualTo(Settings.DEFAULT);
        assertThat(file().getParent()).doesNotExist();
    }

    @Test
    void load_emptyFile_returnsDefaults() throws IOException {
        Files.createDirectories(file().getParent());
        Files.createFile(file());

        assertThat(store().load()).isEqualTo(Settings.DEFAULT);
    }

    @Test
    void save_thenLoad_returnsTheSavedAppearance() throws IOException {
        store().save(new Settings(Appearance.DARK));

        assertThat(store().load().appearance()).isEqualTo(Appearance.DARK);
        assertThat(Files.readString(file())).contains("\"appearance\" : \"DARK\"");
    }

    @Test
    void save_replacesTheSavedSettingsAndLeavesNoTemporaryFile() throws IOException {
        store().save(new Settings(Appearance.DARK));
        store().save(new Settings(Appearance.LIGHT));

        assertThat(store().load().appearance()).isEqualTo(Appearance.LIGHT);
        try (var files = Files.list(file().getParent())) {
            assertThat(files).containsExactly(file());
        }
    }

    @Test
    void load_unreadableFile_returnsDefaults() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{ not json");

        assertThat(store().load()).isEqualTo(Settings.DEFAULT);
    }

    @Test
    void load_unknownAppearanceOrMissingField_followsTheSystem() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{\"appearance\":\"SEPIA\",\"other\":1}");
        assertThat(store().load().appearance()).isEqualTo(Appearance.SYSTEM);

        Files.writeString(file(), "{}");
        assertThat(store().load().appearance()).isEqualTo(Appearance.SYSTEM);
    }
}
