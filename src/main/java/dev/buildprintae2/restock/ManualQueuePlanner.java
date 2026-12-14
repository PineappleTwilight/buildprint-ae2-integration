package dev.buildprintae2.restock;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import dev.buildprintae2.network.CraftQueueTarget;

/** Converts eligible schematic material rows into a bounded manual crafting request. */
public final class ManualQueuePlanner {
    private ManualQueuePlanner() {
    }

    public static ManualQueuePlan plan(
            List<MaterialNeed> needs,
            Map<String, MaterialRank> eligibleRanks,
            int maximumTypes,
            long maximumAmountPerType) {
        List<MaterialNeed> eligibleNeeds = needs.stream()
                .filter(need -> eligibleRanks.containsKey(need.itemId()))
                .sorted(Comparator.comparing(need -> eligibleRanks.get(need.itemId())))
                .toList();

        List<CraftQueueTarget> targets = new ArrayList<>();
        int amountCaps = 0;
        for (MaterialNeed need : eligibleNeeds) {
            if (targets.size() >= maximumTypes) {
                break;
            }
            if (need.stillNeeded() > maximumAmountPerType) {
                amountCaps++;
            }
            targets.add(new CraftQueueTarget(
                    need.itemId(), Math.min(need.stillNeeded(), maximumAmountPerType)));
        }

        int skipped = needs.size() - eligibleNeeds.size();
        int overflow = eligibleNeeds.size() - targets.size();
        return new ManualQueuePlan(targets, skipped, overflow, amountCaps);
    }
}
