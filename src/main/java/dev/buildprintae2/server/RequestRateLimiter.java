package dev.buildprintae2.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per-player game-tick rate limiting for untrusted restock packets. */
final class RequestRateLimiter {
    private final long minimumIntervalTicks;
    private final Map<UUID, Long> lastAcceptedTicks = new HashMap<>();

    RequestRateLimiter(long minimumIntervalTicks) {
        if (minimumIntervalTicks < 0) {
            throw new IllegalArgumentException("Minimum interval must not be negative");
        }
        this.minimumIntervalTicks = minimumIntervalTicks;
    }

    boolean tryAccept(UUID playerId, long gameTime) {
        Long previous = lastAcceptedTicks.get(playerId);
        if (previous != null && gameTime >= previous && gameTime - previous < minimumIntervalTicks) {
            return false;
        }
        lastAcceptedTicks.put(playerId, gameTime);
        return true;
    }

    void remove(UUID playerId) {
        lastAcceptedTicks.remove(playerId);
    }
}
