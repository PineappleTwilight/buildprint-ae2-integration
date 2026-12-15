package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.buildprint.api.BuildprintPlacements;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class BuildPrintAutoBreakInteractionTest {
    private static final String DIMENSION = "minecraft:overworld";
    private static final BlockPos POSITION = new BlockPos(2, 3, 4);
    private static final BlockState CURRENT = Blocks.STONE.defaultBlockState();
    private static final BlockState EXPECTED = Blocks.DIRT.defaultBlockState();
    private static final AutoBreakTarget TARGET = new AutoBreakTarget(1, 1, POSITION, EXPECTED, 0);

    @Test
    void consensusUsesVisibleCoveringPlacementsAndIgnoresInvisibleOnes() {
        assertThat(consensus(Map.of(
                1, "minecraft:dirt",
                2, "minecraft:air",
                3, "minecraft:dirt"), Set.of(2))).isTrue();
    }

    @Test
    void consensusRejectsVisibleCurrentDifferentAndUnknownExpectations() {
        assertThat(consensus(Map.of(1, "minecraft:stone"), Set.of())).isFalse();
        assertThat(consensus(Map.of(1, "minecraft:glass"), Set.of())).isFalse();

        Map<Integer, String> unknown = new HashMap<>();
        unknown.put(1, null);
        assertThat(consensus(unknown, Set.of())).isFalse();
    }

    private static boolean consensus(Map<Integer, String> expectations, Set<Integer> invisible) {
        try (MockedStatic<BuildprintPlacements> placements = mockStatic(BuildprintPlacements.class)) {
            int[] ids = expectations.keySet().stream().mapToInt(Integer::intValue).toArray();
            placements.when(() -> BuildprintPlacements.placementsAt(
                    DIMENSION, POSITION.getX(), POSITION.getY(), POSITION.getZ())).thenReturn(ids);
            for (int id : ids) {
                int placementId = id;
                placements.when(() -> BuildprintPlacements.visible(placementId))
                        .thenReturn(!invisible.contains(placementId));
                placements.when(() -> BuildprintPlacements.expectedIn(
                        placementId, POSITION.getX(), POSITION.getY(), POSITION.getZ()))
                        .thenReturn(expectations.get(placementId));
            }
            return BuildPrintAutoBreakInteraction.hasConsensus(TARGET, CURRENT, DIMENSION);
        }
    }
}
