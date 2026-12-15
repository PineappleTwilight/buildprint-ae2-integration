package dev.buildprintae2.client;

import net.minecraft.world.level.block.state.BlockState;

/** Prevents contradictory visible placements from fighting over one world cell. */
final class AutoBreakOverlap {
    private AutoBreakOverlap() {
    }

    static boolean allowsReplacement(Iterable<BlockState> coveringExpectations,
            BlockState current, BlockState selectedExpected) {
        if (coveringExpectations == null || current == null || selectedExpected == null
                || selectedExpected.isAir()) {
            return false;
        }

        boolean found = false;
        for (BlockState expected : coveringExpectations) {
            if (expected == null || expected.isAir() || expected.equals(current)
                    || !expected.equals(selectedExpected)) {
                return false;
            }
            found = true;
        }
        return found;
    }
}
