package com.incidentcopilot.api;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Caps how many agent investigations a public demo starts per hour, so visitors cannot use up the
 * model API key's quota. Sliding one-hour window, shared by all visitors. 0 (the default) means no limit.
 */
@Component
public class DemoLimiter {

    static final Duration WINDOW = Duration.ofHours(1);

    private final int maxPerHour;
    private final Clock clock;
    private final Deque<Instant> starts = new ArrayDeque<>();

    @Autowired
    public DemoLimiter(@Value("${copilot.demo.max-investigations-per-hour:0}") int maxPerHour) {
        this(maxPerHour, Clock.systemUTC());
    }

    DemoLimiter(int maxPerHour, Clock clock) {
        this.maxPerHour = maxPerHour;
        this.clock = clock;
    }

    /** Records one investigation, or throws {@link LimitReachedException} if the hourly cap is used up. */
    public synchronized void acquire() {
        if (maxPerHour <= 0) {
            return;
        }
        Instant now = clock.instant();
        while (!starts.isEmpty() && starts.peekFirst().isBefore(now.minus(WINDOW))) {
            starts.pollFirst();
        }
        if (starts.size() >= maxPerHour) {
            long minutes = Math.max(1, Duration.between(now, starts.peekFirst().plus(WINDOW)).toMinutes() + 1);
            throw new LimitReachedException("This public demo runs at most " + maxPerHour
                    + " investigations per hour to stay on a free API tier. Try again in about " + minutes + " min.");
        }
        starts.addLast(now);
    }

    public static class LimitReachedException extends RuntimeException {
        public LimitReachedException(String message) {
            super(message);
        }
    }
}
