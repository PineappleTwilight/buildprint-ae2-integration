package dev.buildprintae2.restock;

/** Tracks client ticks between restock attempts using the current configured interval. */
public final class RestockTimer {
    private int elapsedTicks;

    public boolean shouldRun(int intervalTicks) {
        if (intervalTicks < 1) {
            throw new IllegalArgumentException("Restock interval must be at least 1 tick");
        }
        elapsedTicks++;
        if (elapsedTicks < intervalTicks) {
            return false;
        }
        elapsedTicks = 0;
        return true;
    }
}
