package dev.buildprintae2.client;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Client and BuildPrint adapter used by the auto-break state machine. */
interface AutoBreakInteraction {
    enum MineResult {
        IN_PROGRESS,
        BROKEN,
        REJECTED
    }

    boolean canRun();

    List<AutoBreakTarget> candidates();

    Optional<PreparedAutoBreakTarget> prepare(AutoBreakTarget target, int preferredToolSlot);

    BlockState currentState(BlockPos position);

    int selectedSlot();

    void selectSlot(int slot);

    MineResult mine(PreparedAutoBreakTarget target);

    void stopMining();
}
