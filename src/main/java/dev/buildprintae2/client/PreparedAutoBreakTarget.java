package dev.buildprintae2.client;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** A freshly validated target, visible attack face, original state, and selected hotbar tool. */
record PreparedAutoBreakTarget(AutoBreakTarget target, BlockState actualState,
        Direction face, int toolSlot) {
}
