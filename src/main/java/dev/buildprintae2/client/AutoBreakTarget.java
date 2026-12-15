package dev.buildprintae2.client;

import java.util.Comparator;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** One BuildPrint mismatch selected for ordinary survival mining. */
record AutoBreakTarget(int placementId, int placementVersion, BlockPos position,
        BlockState expectedState, int materialOrder) {
    static Comparator<AutoBreakTarget> priorityOrder(BlockPos playerPosition) {
        return Comparator.comparingInt((AutoBreakTarget target) -> target.position().getY())
                .thenComparingDouble(target -> target.position().distSqr(playerPosition))
                .thenComparingInt(AutoBreakTarget::materialOrder)
                .thenComparingInt(target -> target.position().getX())
                .thenComparingInt(target -> target.position().getZ());
    }
}
