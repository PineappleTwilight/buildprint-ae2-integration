package dev.buildprintae2.network;

/** A manually queued crafting request: craft {@code amount} of {@code itemId}. */
public record CraftQueueTarget(String itemId, long amount) {
}
