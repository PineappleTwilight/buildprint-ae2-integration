package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

class RestockPlannerRankedTest {
    private static final ToIntFunction<String> STACK_SIZES = itemId -> 64;

    @Test
    void lowerLayersWinBeforeDistance() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:glass", 100),
                new MaterialNeed("minecraft:stone", 100),
                new MaterialNeed("minecraft:oak_planks", 100));
        Map<String, MaterialRank> eligible = Map.of(
                "minecraft:glass", new MaterialRank(2, 0.0, 0),
                "minecraft:stone", new MaterialRank(1, 100.0, 1),
                "minecraft:oak_planks", new MaterialRank(1, 4.0, 2));

        List<RestockTarget> result = RestockPlanner.planRanked(
                needs, eligible, null, Map.of(), STACK_SIZES, 16);

        assertThat(result).extracting(RestockTarget::itemId).containsExactly(
                "minecraft:oak_planks", "minecraft:stone", "minecraft:glass");
    }

    @Test
    void nearestWinsWithinLayerAndHeldItemBreaksDistanceTies() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:stone", 100),
                new MaterialNeed("minecraft:glass", 100),
                new MaterialNeed("minecraft:oak_planks", 100));
        Map<String, MaterialRank> eligible = Map.of(
                "minecraft:stone", new MaterialRank(1, 25.0, 0),
                "minecraft:glass", new MaterialRank(1, 4.0, 1),
                "minecraft:oak_planks", new MaterialRank(1, 4.0, 2));

        List<RestockTarget> result = RestockPlanner.planRanked(
                needs, eligible, "minecraft:oak_planks", Map.of(), STACK_SIZES, 16);

        assertThat(result).extracting(RestockTarget::itemId).containsExactly(
                "minecraft:oak_planks", "minecraft:glass", "minecraft:stone");
    }

    @Test
    void excludesUnsupportedMaterialsBeforeApplyingTheLimit() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:dirt", 100),
                new MaterialNeed("minecraft:glass", 100),
                new MaterialNeed("minecraft:stone", 100));
        Map<String, MaterialRank> eligible = Map.of(
                "minecraft:glass", new MaterialRank(2, 0.0, 0),
                "minecraft:stone", new MaterialRank(1, 0.0, 1));

        List<RestockTarget> result = RestockPlanner.planRanked(
                needs, eligible, null, Map.of(), STACK_SIZES, 1);

        assertThat(result).containsExactly(new RestockTarget("minecraft:stone", 64));
    }
}
