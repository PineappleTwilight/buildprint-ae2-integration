package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

class RestockPlannerTest {
    private static final ToIntFunction<String> STACK_SIZES = itemId -> itemId.endsWith("bucket") ? 1 : 64;

    @Test
    void capsTargetAtStackSizeAndRemainingNeed() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:stone", 500),
                new MaterialNeed("minecraft:glass", 23),
                new MaterialNeed("minecraft:water_bucket", 3));

        List<RestockTarget> result = RestockPlanner.plan(
                needs, Set.of(), null, Map.of(), STACK_SIZES, 16);

        assertThat(result).containsExactly(
                new RestockTarget("minecraft:stone", 64),
                new RestockTarget("minecraft:glass", 23),
                new RestockTarget("minecraft:water_bucket", 1));
    }

    @Test
    void mergesDuplicateBuildRowsUsingLargestRequirement() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:stone", 20),
                new MaterialNeed("minecraft:stone", 80),
                new MaterialNeed("minecraft:stone", 64));

        List<RestockTarget> result = RestockPlanner.plan(
                needs, Set.of(), null, Map.of(), STACK_SIZES, 16);

        assertThat(result).containsExactly(new RestockTarget("minecraft:stone", 64));
    }

    @Test
    void excludesMaterialsAlreadyAtTargetAndCompletedRows() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:stone", 100),
                new MaterialNeed("minecraft:glass", 20),
                new MaterialNeed("minecraft:dirt", 0));

        Map<String, Integer> carried = Map.of("minecraft:stone", 64, "minecraft:glass", 19);

        List<RestockTarget> result = RestockPlanner.plan(
                needs, Set.of(), null, carried, STACK_SIZES, 16);

        assertThat(result).containsExactly(new RestockTarget("minecraft:glass", 20));
    }

    @Test
    void prioritizesNearbyThenHeldThenBuildOrderWithoutReorderingWithinGroups() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:stone", 100),
                new MaterialNeed("minecraft:oak_planks", 100),
                new MaterialNeed("minecraft:glass", 100),
                new MaterialNeed("minecraft:torch", 100),
                new MaterialNeed("minecraft:dirt", 100));

        List<RestockTarget> result = RestockPlanner.plan(
                needs,
                Set.of("minecraft:glass", "minecraft:torch"),
                "minecraft:oak_planks",
                Map.of(),
                STACK_SIZES,
                16);

        assertThat(result).extracting(RestockTarget::itemId).containsExactly(
                "minecraft:glass",
                "minecraft:torch",
                "minecraft:oak_planks",
                "minecraft:stone",
                "minecraft:dirt");
    }

    @Test
    void limitsRequestAfterPrioritization() {
        List<MaterialNeed> needs = List.of(
                new MaterialNeed("minecraft:stone", 100),
                new MaterialNeed("minecraft:oak_planks", 100),
                new MaterialNeed("minecraft:glass", 100));

        List<RestockTarget> result = RestockPlanner.plan(
                needs, Set.of("minecraft:glass"), null, Map.of(), STACK_SIZES, 2);

        assertThat(result).extracting(RestockTarget::itemId)
                .containsExactly("minecraft:glass", "minecraft:stone");
    }

    @Test
    void repeatedRequestBecomesEmptyAfterServerInventoryReachesTargets() {
        List<MaterialNeed> needs = List.of(new MaterialNeed("minecraft:stone", 100));

        List<RestockTarget> first = RestockPlanner.plan(
                needs, Set.of(), null, Map.of(), STACK_SIZES, 16);
        List<RestockTarget> retry = RestockPlanner.plan(
                needs, Set.of(), null, Map.of("minecraft:stone", 64), STACK_SIZES, 16);

        assertThat(first).containsExactly(new RestockTarget("minecraft:stone", 64));
        assertThat(retry).isEmpty();
    }
}
