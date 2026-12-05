package pt.finances.management.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/**
 * Settings that must be the same in the local (default) profile and in production, so code that works locally
 * also works on the server. Reads the main property files directly, because the test classpath has its own
 * application.properties.
 */
class ApplicationProfilesTest {

    private static final Path DEFAULT_PROFILE = Path.of("src/main/resources/application.properties");

    @Test
    void defaultProfileTurnsOffOpenSessionInViewLikeProduction() throws IOException {
        assertThat(load(DEFAULT_PROFILE).getProperty("spring.jpa.open-in-view")).isEqualTo("false");
    }

    private static Properties load(Path file) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        }
        return properties;
    }
}
