package dev.buildprintae2.restock;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** One remaining schematic position and its complete expected state. */
public record SchematicPosition(BlockState expectedState, BlockPos position, int materialOrder) {
}
