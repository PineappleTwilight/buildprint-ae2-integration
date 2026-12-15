package dev.buildprintae2.restock;

/**
 * Rate-limited logging for an unexpected {@link RuntimeException} thrown by a controller tick.
 *
 * A contained failure must not flood the log, so the first failure after a quiet interval is
 * reported and the rest are suppressed until the interval has passed. Each controller owns its own
 * instance, which keeps one controller's failures from silencing another's.
 */
public final class TickFailureLog {
    /** The audit-fix interval: at most one logged failure per 200 ticks per controller. */
    public static final long DEFAULT_INTERVAL_TICKS = 200L;

    private final long intervalTicks;
    private long nextAllowedTick;

    public TickFailureLog(long intervalTicks) {
        if (intervalTicks < 1L) {
            throw new IllegalArgumentException("Tick failure log interval must be at least 1 tick");
        }
        this.intervalTicks = intervalTicks;
    }

    public TickFailureLog() {
        this(DEFAULT_INTERVAL_TICKS);
    }

    /**
     * Whether this failure should be logged now, recording the next quiet interval when it is.
     *
     * @param gameTime the current level game time in ticks
     * @return true for the first reported failure in each interval
     */
    public boolean shouldLog(long gameTime) {
        if (gameTime < nextAllowedTick) {
            return false;
        }
        nextAllowedTick = gameTime + intervalTicks;
        return true;
    }

    /** Forgets the quiet interval so the next failure is reported immediately. */
    public void reset() {
        nextAllowedTick = 0;
    }
}