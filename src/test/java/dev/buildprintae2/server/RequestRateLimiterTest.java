package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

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
    void logoutRemovalClearsRateLimitState() {
        RequestRateLimiter limiter = new RequestRateLimiter(5);
        UUID player = UUID.randomUUID();

        assertThat(limiter.tryAccept(player, 100)).isTrue();
        limiter.remove(player);

        assertThat(limiter.tryAccept(player, 101)).isTrue();
    }

    @Test
    void clockMovingBackwardsResetsTheWindow() {
        RequestRateLimiter limiter = new RequestRateLimiter(5);
        UUID player = UUID.randomUUID();

        assertThat(limiter.tryAccept(player, 100)).isTrue();
        assertThat(limiter.tryAccept(player, 1)).isTrue();
    }
}
