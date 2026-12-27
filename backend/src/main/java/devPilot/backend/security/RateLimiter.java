package devPilot.backend.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import devPilot.backend.exceptions.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Slows down password guessing and mass sign-ups. Kept in memory, which is enough for one server. */
@Component
public class RateLimiter {
    private static final int CLEAN_UP_AT = 10_000;

    private record Window(Instant ends, int used) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    /** Counts one attempt, and refuses it when there were already too many. */
    public void use(String key, int max, Duration length) {
        Instant now = Instant.now();
        if (windows.size() > CLEAN_UP_AT) {
            windows.values().removeIf(window -> window.ends().isBefore(now));
        }
        Window window = windows.compute(key, (k, old) -> old == null || old.ends().isBefore(now)
                ? new Window(now.plus(length), 1)
                : new Window(old.ends(), Math.min(old.used() + 1, max + 1)));
        if (window.used() > max) {
            long minutes = Math.max(1, Duration.between(now, window.ends()).toMinutes() + 1);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Please try again in %d minute%s."
                    .formatted(minutes, minutes == 1 ? "" : "s"));
        }
    }

    public void forget(String key) {
        windows.remove(key);
    }

    public void reset() {
        windows.clear();
    }
}
