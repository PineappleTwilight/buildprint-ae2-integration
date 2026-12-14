package dev.buildprintae2.restock;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/** Builds bounded, deterministic top-up targets from BuildPrint material rows. */
public final class RestockPlanner {
    private RestockPlanner() {
    }

    public static List<RestockTarget> plan(
            List<MaterialNeed> needs,
            Set<String> nearbyItems,
            String heldItemId,
            Map<String, Integer> carriedCounts,
            ToIntFunction<String> maxStackSizes,
            int limit) {
        if (limit <= 0) {
            return List.of();
        }

        Map<String, Integer> largestNeeds = new LinkedHashMap<>();
        for (MaterialNeed need : needs) {
            if (need == null || need.itemId() == null || need.itemId().isBlank()
                    || need.stillNeeded() <= 0) {
                continue;
            }
            largestNeeds.merge(need.itemId(), need.stillNeeded(), Math::max);
        }

        List<Candidate> candidates = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : largestNeeds.entrySet()) {
            String itemId = entry.getKey();
            int maxStackSize = maxStackSizes.applyAsInt(itemId);
            if (maxStackSize <= 0) {
                continue;
            }

            int target = Math.min(maxStackSize, entry.getValue());
            if (carriedCounts.getOrDefault(itemId, 0) >= target) {
                continue;
            }

            int priority = nearbyItems.contains(itemId) ? 0
                    : itemId.equals(heldItemId) ? 1 : 2;
            candidates.add(new Candidate(itemId, target, priority));
        }

        candidates.sort(Comparator.comparingInt(Candidate::priority));
        return candidates.stream()
                .limit(limit)
                .map(candidate -> new RestockTarget(candidate.itemId(), candidate.targetCount()))
                .toList();
    }

    public static List<RestockTarget> planRanked(
            List<MaterialNeed> needs,
            Map<String, MaterialRank> eligibleRanks,
            String heldItemId,
            Map<String, Integer> carriedCounts,
            ToIntFunction<String> maxStackSizes,
            int limit) {
        if (limit <= 0) {
            return List.of();
        }

        Map<String, Integer> largestNeeds = new LinkedHashMap<>();
        for (MaterialNeed need : needs) {
            if (need == null || need.itemId() == null || need.itemId().isBlank()
                    || need.stillNeeded() <= 0 || !eligibleRanks.containsKey(need.itemId())) {
                continue;
            }
            largestNeeds.merge(need.itemId(), need.stillNeeded(), Math::max);
        }

        List<RankedCandidate> candidates = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : largestNeeds.entrySet()) {
            String itemId = entry.getKey();
            int maxStackSize = maxStackSizes.applyAsInt(itemId);
            if (maxStackSize <= 0) {
                continue;
            }

            int target = Math.min(maxStackSize, entry.getValue());
            if (carriedCounts.getOrDefault(itemId, 0) < target) {
                candidates.add(new RankedCandidate(itemId, target, eligibleRanks.get(itemId)));
            }
        }

        candidates.sort(Comparator
                .comparingInt((RankedCandidate candidate) -> candidate.rank().y())
                .thenComparingDouble(candidate -> candidate.rank().distanceSquared())
                .thenComparing(candidate -> !candidate.itemId().equals(heldItemId))
                .thenComparingInt(candidate -> candidate.rank().materialOrder()));
        return candidates.stream()
                .limit(limit)
                .map(candidate -> new RestockTarget(candidate.itemId(), candidate.targetCount()))
                .toList();
    }

    private record Candidate(String itemId, int targetCount, int priority) {
    }

    private record RankedCandidate(String itemId, int targetCount, MaterialRank rank) {
    }
}
