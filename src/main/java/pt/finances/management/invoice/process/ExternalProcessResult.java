package pt.finances.management.invoice.process;

import java.util.List;

public record ExternalProcessResult(
        List<String> command,
        Integer exitCode,
        boolean timedOut,
        String stdout,
        String stderr,
        long durationMillis,
        String startFailure
) {
    public boolean succeeded() {
        return !timedOut && startFailure == null && exitCode != null && exitCode == 0;
    }

    public String combinedOutput() {
        StringBuilder output = new StringBuilder();
        if (stdout != null && !stdout.isBlank()) {
            output.append(stdout.strip());
        }
        if (stderr != null && !stderr.isBlank()) {
            if (!output.isEmpty()) {
                output.append(System.lineSeparator());
            }
            output.append(stderr.strip());
        }
        if (startFailure != null && !startFailure.isBlank()) {
            if (!output.isEmpty()) {
                output.append(System.lineSeparator());
            }
            output.append(startFailure);
        }
        return output.toString();
    }
}
