package dev.buildprintae2.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Conservative block-level exclusions for destructive printer automation. */
final class AutoBreakTargetSafety {
    private AutoBreakTargetSafety() {
    }

    static boolean isMismatchStatus(String status) {
        return "WRONG_BLOCK".equals(status) || "WRONG_STATE".equals(status);
    }

    static boolean isSafeBlock(BlockState current, BlockState expected, BlockGetter level,
            BlockPos position, boolean blockEntityPresent) {
        if (current == null || expected == null || current.isAir() || expected.isAir()
                || current.equals(expected) || blockEntityPresent
                || current.getBlock() instanceof TntBlock
                || !current.getFluidState().isEmpty()) {
            return false;
        }
        float destroySpeed = current.getDestroySpeed(level, position);
        return Float.isFinite(destroySpeed) && destroySpeed >= 0.0F;
    }
}
