package dev.buildprintae2.restock;

import java.util.List;

import dev.buildprintae2.network.CraftQueueTarget;

/** Bounded manual queue output plus explicit skipped, overflow, and amount-cap counts. */
public record ManualQueuePlan(List<CraftQueueTarget> targets, int skipped, int overflow, int amountCaps) {
    public ManualQueuePlan {
        targets = List.copyOf(targets);
    }
}
