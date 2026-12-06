package pt.finances.management.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.finances.management.exception.TooManyRequestsException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Throttles sign-in and sign-up (#13). Remembers, in memory, when recent failed logins happened per account and
 * per client address, and when recent registrations happened per client address. A request over a limit is refused
 * with {@link TooManyRequestsException} until enough of those events are older than the window (a sliding window).
 *
 * <p>In memory is enough for the single app instance this runs as; a restart clears the counts. Each map key keeps
 * at most as many timestamps as its limit, and keys with nothing left in the window are dropped.</p>
 */
@Component
public class AuthenticationRateLimiter {

    /** Above this many keys in one map, every key is pruned so old ones are dropped. */
    private static final int PRUNE_ALL_ABOVE_KEYS = 10_000;

    private final boolean enabled;
    private final int loginFailuresPerAccount;
    private final int loginFailuresPerAddress;
    private final Duration loginWindow;
    private final int registrationsPerAddress;
    private final Duration registrationWindow;
    private final Clock clock;

    private final Map<String, List<Instant>> loginFailuresByAccount = new ConcurrentHashMap<>();
    private final Map<String, List<Instant>> loginFailuresByAddress = new ConcurrentHashMap<>();
    private final Map<String, List<Instant>> registrationsByAddress = new ConcurrentHashMap<>();

    @Autowired
    public AuthenticationRateLimiter(
            @Value("${security.rate-limit.enabled:true}") boolean enabled,
            @Value("${security.rate-limit.login-failures-per-account:5}") int loginFailuresPerAccount,
            @Value("${security.rate-limit.login-failures-per-address:20}") int loginFailuresPerAddress,
            @Value("${security.rate-limit.login-window-minutes:15}") long loginWindowMinutes,
            @Value("${security.rate-limit.registrations-per-address:5}") int registrationsPerAddress,
            @Value("${security.rate-limit.registration-window-minutes:60}") long registrationWindowMinutes) {
        this(enabled, loginFailuresPerAccount, loginFailuresPerAddress, Duration.ofMinutes(loginWindowMinutes),
                registrationsPerAddress, Duration.ofMinutes(registrationWindowMinutes), Clock.systemUTC());
    }

    AuthenticationRateLimiter(boolean enabled,
                              int loginFailuresPerAccount,
                              int loginFailuresPerAddress,
                              Duration loginWindow,
                              int registrationsPerAddress,
                              Duration registrationWindow,
                              Clock clock) {
        this.enabled = enabled;
        this.loginFailuresPerAccount = loginFailuresPerAccount;
        this.loginFailuresPerAddress = loginFailuresPerAddress;
        this.loginWindow = loginWindow;
        this.registrationsPerAddress = registrationsPerAddress;
        this.registrationWindow = registrationWindow;
        this.clock = clock;
    }

    /** Refuses a login attempt while its account or its client address has too many recent failures. */
    public void checkLogin(String address, String email) {
        if (!enabled) {
            return;
        }
        Instant now = clock.instant();
        Duration accountWait = waitFor(loginFailuresByAccount, accountKey(email), loginFailuresPerAccount,
                loginWindow, now);
        Duration addressWait = waitFor(loginFailuresByAddress, addressKey(address), loginFailuresPerAddress,
                loginWindow, now);
        refuseIfWaiting(accountWait.compareTo(addressWait) >= 0 ? accountWait : addressWait);
    }

    public void recordLoginFailure(String address, String email) {
        if (!enabled) {
            return;
        }
        Instant now = clock.instant();
        record(loginFailuresByAccount, accountKey(email), loginFailuresPerAccount, loginWindow, now);
        record(loginFailuresByAddress, addressKey(address), loginFailuresPerAddress, loginWindow, now);
    }

    /** A successful login clears its account's failures; its address keeps its count. */
    public void recordLoginSuccess(String email) {
        loginFailuresByAccount.remove(accountKey(email));
    }

    /** Counts a registration attempt from this client address, refusing it when there have been too many. */
    public void acquireRegistration(String address) {
        if (!enabled) {
            return;
        }
        Instant now = clock.instant();
        String key = addressKey(address);
        refuseIfWaiting(waitFor(registrationsByAddress, key, registrationsPerAddress, registrationWindow, now));
        record(registrationsByAddress, key, registrationsPerAddress, registrationWindow, now);
    }

    /** How long until fewer than {@code limit} events for {@code key} are in the window; zero if that's now. */
    private static Duration waitFor(Map<String, List<Instant>> events, String key, int limit, Duration window,
                                    Instant now) {
        Duration[] wait = {Duration.ZERO};
        events.computeIfPresent(key, (ignored, times) -> {
            dropExpired(times, window, now);
            if (times.size() >= limit) {
                Instant freesUp = times.get(times.size() - limit).plus(window);
                wait[0] = Duration.between(now, freesUp);
            }
            return times.isEmpty() ? null : times;
        });
        return wait[0];
    }

    private static void record(Map<String, List<Instant>> events, String key, int limit, Duration window,
                               Instant now) {
        events.compute(key, (ignored, times) -> {
            List<Instant> kept = times == null ? new ArrayList<>() : times;
            dropExpired(kept, window, now);
            kept.add(now);
            while (kept.size() > limit) {
                kept.removeFirst();
            }
            return kept;
        });
        if (events.size() > PRUNE_ALL_ABOVE_KEYS) {
            for (String other : events.keySet()) {
                events.computeIfPresent(other, (ignored, times) -> {
                    dropExpired(times, window, now);
                    return times.isEmpty() ? null : times;
                });
            }
        }
    }

    private static void dropExpired(List<Instant> times, Duration window, Instant now) {
        Instant oldestKept = now.minus(window);
        times.removeIf(time -> !time.isAfter(oldestKept));
    }

    private static void refuseIfWaiting(Duration wait) {
        if (wait.isZero() || wait.isNegative()) {
            return;
        }
        long seconds = wait.getSeconds() + (wait.getNano() > 0 ? 1 : 0);
        throw new TooManyRequestsException(Math.max(1, seconds));
    }

    private static String accountKey(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String addressKey(String address) {
        return address == null ? "unknown" : address;
    }
}
