package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ManualQueuePlannerTest {
    @Test
    void sortsEligibleMaterialsAndCountsSkippedTypes() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:dirt", 10),
                new MaterialNeed("minecraft:glass", 20),
                new MaterialNeed("minecraft:stone", 30));
        Map<String, MaterialRank> ranks = Map.of(
                "minecraft:glass", new MaterialRank(2, 0.0, 0),
                "minecraft:stone", new MaterialRank(1, 0.0, 1));

        ManualQueuePlan result = ManualQueuePlanner.plan(needs, ranks, 64, 1_000_000);

        assertThat(result.targets()).extracting(target -> target.itemId())
                .containsExactly("minecraft:stone", "minecraft:glass");
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.overflow()).isZero();
        assertThat(result.amountCaps()).isZero();
    }

    @Test
    void enforcesTypeAndAmountLimitsWithExplicitCounts() {
        List<MaterialNeed> needs = new ArrayList<>();
        Map<String, MaterialRank> ranks = new LinkedHashMap<>();
        for (int i = 0; i < 65; i++) {
            String itemId = "test:block_" + i;
            needs.add(new MaterialNeed(itemId, i == 0 ? 2_000_000 : 10));
            ranks.put(itemId, new MaterialRank(i, 0.0, i));
        }

        ManualQueuePlan result = ManualQueuePlanner.plan(needs, ranks, 64, 1_000_000);

        assertThat(result.targets()).hasSize(64);
        assertThat(result.targets().getFirst().amount()).isEqualTo(1_000_000);
        assertThat(result.overflow()).isEqualTo(1);
        assertThat(result.amountCaps()).isEqualTo(1);
        assertThat(result.skipped()).isZero();
    }

    @Test
    void returnsAnExplicitEmptyResultWhenNothingIsEligible() {
        ManualQueuePlan result = ManualQueuePlanner.plan(
                List.of(new MaterialNeed("minecraft:stone", 10)), Map.of(), 64, 1_000_000);

        assertThat(result.targets()).isEmpty();
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.overflow()).isZero();
    }
}
