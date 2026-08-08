package pt.finances.management.invoice.process;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class ExternalProcessRunner {

    public ExternalProcessResult run(List<String> command, Duration timeout, Path workDirectory) {
        Instant started = Instant.now();
        Path stdoutFile = null;
        Path stderrFile = null;
        try {
            Path directory = workDirectory == null ? Files.createTempDirectory("invoice-process-") : workDirectory;
            stdoutFile = Files.createTempFile(directory, "stdout-", ".txt");
            stderrFile = Files.createTempFile(directory, "stderr-", ".txt");

            Process process = new ProcessBuilder(command)
                    .redirectOutput(stdoutFile.toFile())
                    .redirectError(stderrFile.toFile())
                    .start();

            boolean finished = process.waitFor(Math.max(1, timeout.toSeconds()), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
            }

            String stdout = readOutput(stdoutFile);
            String stderr = readOutput(stderrFile);
            long elapsed = Duration.between(started, Instant.now()).toMillis();
            return new ExternalProcessResult(
                    List.copyOf(command),
                    finished ? process.exitValue() : null,
                    !finished,
                    stdout,
                    stderr,
                    elapsed,
                    null
            );
        } catch (IOException ex) {
            long elapsed = Duration.between(started, Instant.now()).toMillis();
            return new ExternalProcessResult(
                    List.copyOf(command),
                    null,
                    false,
                    "",
                    "",
                    elapsed,
                    ex.getMessage()
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            long elapsed = Duration.between(started, Instant.now()).toMillis();
            return new ExternalProcessResult(
                    List.copyOf(command),
                    null,
                    true,
                    safeRead(stdoutFile),
                    safeRead(stderrFile),
                    elapsed,
                    "Interrupted while waiting for process"
            );
        }
    }

    private String readOutput(Path file) throws IOException {
        if (file == null || !Files.exists(file)) {
            return "";
        }
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private String safeRead(Path file) {
        try {
            return readOutput(file);
        } catch (IOException ex) {
            return "";
        }
    }
}
