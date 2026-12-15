package dev.buildprintae2.server;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;

/** Per-player game-tick rate limiting for untrusted restock packets. */
final class RequestRateLimiter {
    private final IntSupplier minimumIntervalTicks;
    private final Map<UUID, Long> lastAcceptedTicks = new HashMap<>();

    RequestRateLimiter(int minimumIntervalTicks) {
        if (minimumIntervalTicks < 0) {
            throw new IllegalArgumentException("Minimum interval must not be negative");
        }
        this.minimumIntervalTicks = () -> minimumIntervalTicks;
    }

    RequestRateLimiter(IntSupplier minimumIntervalTicks) {
        this.minimumIntervalTicks = Objects.requireNonNull(minimumIntervalTicks);
    }

    boolean tryAccept(UUID playerId, long gameTime) {
        Long previous = lastAcceptedTicks.get(playerId);
        if (previous != null) {
            if (gameTime < previous) {
                // Reject the rewound request, but use its timestamp as the next interval's baseline.
                lastAcceptedTicks.put(playerId, gameTime);
                return false;
            }
            if (gameTime - previous < minimumIntervalTicks.getAsInt()) {
                return false;
            }
        }
        lastAcceptedTicks.put(playerId, gameTime);
        return true;
    }

    void remove(UUID playerId) {
        lastAcceptedTicks.remove(playerId);
    }

    void clear() {
        lastAcceptedTicks.clear();
    }
}
