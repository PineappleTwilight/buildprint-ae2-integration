package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class RequestRateLimiterTest {
    @Test
    void limitsRequestsIndependentlyPerPlayer() {
        RequestRateLimiter limiter = new RequestRateLimiter(5);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        assertThat(limiter.tryAccept(first, 100)).isTrue();
        assertThat(limiter.tryAccept(first, 104)).isFalse();
        assertThat(limiter.tryAccept(second, 104)).isTrue();
        assertThat(limiter.tryAccept(first, 105)).isTrue();
    }

    @Test
    void usesTheLatestConfiguredIntervalForEachRequest() {
        AtomicInteger interval = new AtomicInteger(5);
        RequestRateLimiter limiter = new RequestRateLimiter(interval::get);
        UUID player = UUID.randomUUID();

        assertThat(limiter.tryAccept(player, 100)).isTrue();
        interval.set(2);
        assertThat(limiter.tryAccept(player, 102)).isTrue();
        interval.set(10);
        assertThat(limiter.tryAccept(player, 111)).isFalse();
        assertThat(limiter.tryAccept(player, 112)).isTrue();
        interval.set(1);
        assertThat(limiter.tryAccept(player, 113)).isTrue();
    }

    @Test
    void logoutRemovalClearsRateLimitState() {
        RequestRateLimiter limiter = new RequestRateLimiter(5);
        UUID player = UUID.randomUUID();

        assertThat(limiter.tryAccept(player, 100)).isTrue();
        limiter.remove(player);

        assertThat(limiter.tryAccept(player, 101)).isTrue();
    }

    @Test
    void clockMovingBackwardsRejectsAndRebaselinesTheWindow() {
        RequestRateLimiter limiter = new RequestRateLimiter(5);
        UUID player = UUID.randomUUID();

        assertThat(limiter.tryAccept(player, 100)).isTrue();
        assertThat(limiter.tryAccept(player, 1)).isFalse();
        assertThat(limiter.tryAccept(player, 2)).isFalse();
        assertThat(limiter.tryAccept(player, 6)).isTrue();
    }

    @Test
    void clearRemovesEveryPlayersRateLimitState() {
        RequestRateLimiter limiter = new RequestRateLimiter(5);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        assertThat(limiter.tryAccept(first, 100)).isTrue();
        assertThat(limiter.tryAccept(second, 100)).isTrue();
        limiter.clear();

        assertThat(limiter.tryAccept(first, 100)).isTrue();
        assertThat(limiter.tryAccept(second, 100)).isTrue();
    }
}
