package dev.buildprintae2.restock;

/** A material row reported by BuildPrint. */
public record MaterialNeed(String itemId, int stillNeeded) {
}
