package pt.finances.management.security;

import org.junit.jupiter.api.Test;
import pt.finances.management.exception.TooManyRequestsException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * #13: failed logins are limited per account and per client address, registrations per client address, in a
 * sliding window. Limits here: 3 failures per account, 4 per address, 15 minutes; 2 registrations an hour.
 */
class AuthenticationRateLimiterTest {

    private static final Instant START = Instant.parse("2026-12-06T16:00:00Z");
    private static final String ADDRESS = "100.64.0.10";
    private static final String OTHER_ADDRESS = "100.64.0.11";
    private static final String EMAIL = "jose@example.com";

    private final MutableClock clock = new MutableClock(START);
    private final AuthenticationRateLimiter limiter = limiter(true);

    @Test
    void allowsALoginWhileTheAccountIsBelowItsLimit() {
        failLogins(ADDRESS, EMAIL, 2);

        assertThatCode(() -> limiter.checkLogin(ADDRESS, EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void refusesALoginOnceTheAccountReachesItsLimit() {
        failLogins(ADDRESS, EMAIL, 3);

        assertThatThrownBy(() -> limiter.checkLogin(OTHER_ADDRESS, EMAIL)).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void countsTheAccountRegardlessOfCaseAndSurroundingSpaces() {
        failLogins(ADDRESS, "Jose@Example.com", 3);

        assertThatThrownBy(() -> limiter.checkLogin(ADDRESS, " jose@example.com "))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void refusesALoginFromAnAddressWithTooManyFailuresAcrossAccounts() {
        for (int i = 0; i < 4; i++) {
            limiter.recordLoginFailure(ADDRESS, "user" + i + "@example.com");
        }

        assertThatThrownBy(() -> limiter.checkLogin(ADDRESS, EMAIL)).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void allowsALoginAgainOnceTheOldestFailureIsOutsideTheWindow() {
        failLogins(ADDRESS, EMAIL, 3);
        clock.advance(Duration.ofMinutes(15));

        assertThatCode(() -> limiter.checkLogin(ADDRESS, EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void retryAfterIsTheTimeUntilTheOldestCountedFailureLeavesTheWindow() {
        limiter.recordLoginFailure(ADDRESS, EMAIL);
        clock.advance(Duration.ofMinutes(5));
        limiter.recordLoginFailure(ADDRESS, EMAIL);
        clock.advance(Duration.ofMinutes(1));
        limiter.recordLoginFailure(ADDRESS, EMAIL);

        assertThatThrownBy(() -> limiter.checkLogin(ADDRESS, EMAIL))
                .extracting("retryAfterSeconds")
                .isEqualTo(9L * 60);
    }

    @Test
    void theRefusalSaysWhenToTryAgainInMinutes() {
        failLogins(ADDRESS, EMAIL, 3);

        assertThatThrownBy(() -> limiter.checkLogin(ADDRESS, EMAIL))
                .hasMessage("Too many attempts. Try again in 15 minutes.");
    }

    @Test
    void aSuccessfulLoginClearsTheAccountFailures() {
        failLogins(ADDRESS, EMAIL, 2);
        limiter.recordLoginSuccess(EMAIL);
        failLogins(OTHER_ADDRESS, EMAIL, 2);

        assertThatCode(() -> limiter.checkLogin(OTHER_ADDRESS, EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void refusesARegistrationOverTheAddressLimit() {
        limiter.acquireRegistration(ADDRESS);
        limiter.acquireRegistration(ADDRESS);

        assertThatThrownBy(() -> limiter.acquireRegistration(ADDRESS)).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void registrationsFromAnotherAddressAreCountedSeparately() {
        limiter.acquireRegistration(ADDRESS);
        limiter.acquireRegistration(ADDRESS);

        assertThatCode(() -> limiter.acquireRegistration(OTHER_ADDRESS)).doesNotThrowAnyException();
    }

    @Test
    void aDisabledLimiterNeverRefuses() {
        AuthenticationRateLimiter disabled = limiter(false);
        for (int i = 0; i < 10; i++) {
            disabled.recordLoginFailure(ADDRESS, EMAIL);
        }

        assertThatCode(() -> disabled.checkLogin(ADDRESS, EMAIL)).doesNotThrowAnyException();
    }

    private AuthenticationRateLimiter limiter(boolean enabled) {
        return new AuthenticationRateLimiter(enabled, 3, 4, Duration.ofMinutes(15), 2, Duration.ofHours(1), clock);
    }

    private void failLogins(String address, String email, int times) {
        for (int i = 0; i < times; i++) {
            limiter.recordLoginFailure(address, email);
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
