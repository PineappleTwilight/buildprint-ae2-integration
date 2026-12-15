package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.Test;

class AutoBreakTargetOrderingTest {
    private static final BlockState EXPECTED = Blocks.DIRT.defaultBlockState();

    @Test
    void ordersByLayerDistanceMaterialAndPosition() {
        AutoBreakTarget higher = target(new BlockPos(0, 2, 0), 0);
        AutoBreakTarget farther = target(new BlockPos(2, 1, 0), 0);
        AutoBreakTarget laterMaterial = target(new BlockPos(1, 1, 0), 1);
        AutoBreakTarget first = target(new BlockPos(0, 1, 0), 0);
        AutoBreakTarget coordinateTieBreak = target(new BlockPos(0, 1, 1), 0);
        List<AutoBreakTarget> targets = new ArrayList<>(List.of(
                higher, coordinateTieBreak, laterMaterial, farther, first));

        targets.sort(AutoBreakTarget.priorityOrder(BlockPos.ZERO));

        assertThat(targets).containsExactly(first, coordinateTieBreak, laterMaterial, farther, higher);
    }

    @Test
    void materialOrderBreaksEqualDistanceTies() {
        AutoBreakTarget later = target(new BlockPos(1, 1, 0), 1);
        AutoBreakTarget earlier = target(new BlockPos(0, 1, 1), 0);
        List<AutoBreakTarget> targets = new ArrayList<>(List.of(later, earlier));

        targets.sort(AutoBreakTarget.priorityOrder(BlockPos.ZERO));

        assertThat(targets).containsExactly(earlier, later);
    }

    @Test
    void coordinatesBreakEqualDistanceAndMaterialTies() {
        AutoBreakTarget positiveX = target(new BlockPos(1, 1, 0), 0);
        AutoBreakTarget positiveZ = target(new BlockPos(0, 1, 1), 0);
        List<AutoBreakTarget> targets = new ArrayList<>(List.of(positiveX, positiveZ));

        targets.sort(AutoBreakTarget.priorityOrder(BlockPos.ZERO));

        assertThat(targets).containsExactly(positiveZ, positiveX);
    }

    private static AutoBreakTarget target(BlockPos position, int materialOrder) {
        return new AutoBreakTarget(1, 1, position, EXPECTED, materialOrder);
    }
}
