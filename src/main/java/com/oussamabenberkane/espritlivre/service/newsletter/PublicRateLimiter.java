package com.oussamabenberkane.espritlivre.service.newsletter;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Small in-memory fixed-window limiter for the public newsletter routes, so nobody can probe
 * order numbers or flood mailboxes. One instance of the API runs, so memory is enough.
 */
@Component
public class PublicRateLimiter {

    private static final int MAX_KEYS = 20_000;

    private record Window(long startMs, int count) {}

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public PublicRateLimiter() {
        this(Clock.systemUTC());
    }

    PublicRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** True when the call identified by {@code key} may proceed. */
    public boolean tryAcquire(String key, int max, Duration window) {
        long now = clock.millis();
        if (windows.size() > MAX_KEYS) {
            windows.entrySet().removeIf(e -> now - e.getValue().startMs() > window.toMillis());
        }
        Window w = windows.compute(key, (k, old) ->
            old == null || now - old.startMs() > window.toMillis() ? new Window(now, 1) : new Window(old.startMs(), old.count() + 1)
        );
        return w.count() <= max;
    }
}
