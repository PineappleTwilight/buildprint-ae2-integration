package dev.buildprintae2.restock;

/** The desired total count of an item in the player's inventory. */
public record RestockTarget(String itemId, int targetCount) {
}
