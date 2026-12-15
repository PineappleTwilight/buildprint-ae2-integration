package dev.buildprintae2.restock;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One remaining schematic position and its complete expected state.
 *
 * @param itemId the canonical BuildPrint material item id for this cell. Decomposed cells map to
 *               the material the player supplies (redstone wire to redstone, crops to seeds,
 *               potted plants to a flower pot plus the plant), which can differ from the expected
 *               block's own item and can yield several positions for one cell.
 */
public record SchematicPosition(BlockState expectedState, BlockPos position, int materialOrder, String itemId) {
}