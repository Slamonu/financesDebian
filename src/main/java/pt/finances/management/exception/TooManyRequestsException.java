package pt.finances.management.exception;

/**
 * Too many sign-in or sign-up attempts (#13). Answered with HTTP 429 and a {@code Retry-After} header.
 */
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(long retryAfterSeconds) {
        super("Too many attempts. Try again in " + minutesText(retryAfterSeconds) + ".");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** Seconds until a new attempt can succeed, as sent in {@code Retry-After}. */
    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    private static String minutesText(long seconds) {
        long minutes = Math.max(1, (seconds + 59) / 60);
        return minutes == 1 ? "1 minute" : minutes + " minutes";
    }
}
