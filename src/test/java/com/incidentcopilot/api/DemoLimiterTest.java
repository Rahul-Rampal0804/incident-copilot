package com.incidentcopilot.api;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DemoLimiterTest {

    @Test
    void blocksAfterTheHourlyCapAndRecoversWhenTheWindowSlides() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-13T10:00:00Z"));
        DemoLimiter limiter = new DemoLimiter(2, clock);
        limiter.acquire();
        clock.advance(Duration.ofMinutes(10));
        limiter.acquire();
        assertThatThrownBy(limiter::acquire).isInstanceOf(DemoLimiter.LimitReachedException.class)
                .hasMessageContaining("at most 2");
        clock.advance(Duration.ofMinutes(51)); // the first start is now older than one hour
        assertThatCode(limiter::acquire).doesNotThrowAnyException();
    }

    @Test
    void zeroMeansUnlimited() {
        DemoLimiter limiter = new DemoLimiter(0, Clock.systemUTC());
        for (int i = 0; i < 100; i++) limiter.acquire();
    }

    private static final class MutableClock extends Clock {
        private Instant now;
        MutableClock(Instant now) { this.now = now; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
