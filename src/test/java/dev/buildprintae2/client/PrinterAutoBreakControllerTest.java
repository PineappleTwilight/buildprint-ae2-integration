package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.Test;

import dev.buildprintae2.client.AutoBreakInteraction.MineResult;

class PrinterAutoBreakControllerTest {
    private static final BlockState ACTUAL = Blocks.STONE.defaultBlockState();
    private static final BlockState EXPECTED = Blocks.DIRT.defaultBlockState();
    private static final AutoBreakTarget TARGET = new AutoBreakTarget(
            7, 3, new BlockPos(1, 2, 3), EXPECTED, 0);

    @Test
    void minesOneTargetAndRestoresThePreviousSlotOnShutdown() {
        PrinterAutoBreakController controller = new PrinterAutoBreakController();
        FakeInteraction interaction = new FakeInteraction();

        controller.tick(0, interaction);
        controller.tick(1, interaction);
        interaction.canRun = false;
        controller.tick(2, interaction);

        assertThat(interaction.mineCalls).isEqualTo(2);
        assertThat(interaction.stopCalls).isEqualTo(1);
        assertThat(interaction.candidateCalls).isEqualTo(1);
        assertThat(interaction.selectedSlot).isZero();
        assertThat(interaction.selectionHistory).containsExactly(2, 0);
    }

    @Test
    void immediateRejectionBacksOffTheSameTarget() {
        PrinterAutoBreakController controller = new PrinterAutoBreakController();
        FakeInteraction interaction = new FakeInteraction();
        interaction.mineResult = MineResult.REJECTED;

        controller.tick(0, interaction);
        for (long tick = 1; tick < 20; tick++) {
            controller.tick(tick, interaction);
        }

        assertThat(interaction.mineCalls).isEqualTo(1);
        assertThat(interaction.selectionHistory).containsExactly(2, 0);

        controller.tick(20, interaction);
        assertThat(interaction.mineCalls).isEqualTo(2);
    }

    @Test
    void aRestoredBlockAfterPredictedBreakIsARollback() {
        PrinterAutoBreakController controller = new PrinterAutoBreakController();
        FakeInteraction interaction = new FakeInteraction();
        interaction.mineResult = MineResult.BROKEN;

        controller.tick(0, interaction);
        assertThat(interaction.selectionHistory).containsExactly(2);

        interaction.currentState = ACTUAL;
        controller.tick(1, interaction);
        for (long tick = 2; tick <= 20; tick++) {
            controller.tick(tick, interaction);
        }

        assertThat(interaction.mineCalls).isEqualTo(1);
        assertThat(interaction.selectionHistory).containsExactly(2, 0);

        controller.tick(25, interaction);
        assertThat(interaction.mineCalls).isEqualTo(2);
    }

    @Test
    void successfulBreakRestoresTheSlotOnlyAfterConfirmation() {
        PrinterAutoBreakController controller = new PrinterAutoBreakController();
        FakeInteraction interaction = new FakeInteraction();
        interaction.mineResult = MineResult.BROKEN;

        controller.tick(0, interaction);
        for (long tick = 1; tick < 20; tick++) {
            controller.tick(tick, interaction);
        }
        assertThat(interaction.mineCalls).isEqualTo(1);
        assertThat(interaction.prepareCalls).isEqualTo(1);
        assertThat(interaction.selectedSlot).isEqualTo(2);

        controller.tick(20, interaction);
        assertThat(interaction.prepareCalls).isEqualTo(2);
        assertThat(interaction.selectedSlot).isZero();
        assertThat(interaction.selectionHistory).containsExactly(2, 0);

        interaction.currentState = ACTUAL;
        controller.tick(25, interaction);
        assertThat(interaction.mineCalls).isEqualTo(2);
    }

    @Test
    void doesNotOverrideAnExternalSlotChangeDuringShutdown() {
        PrinterAutoBreakController controller = new PrinterAutoBreakController();
        FakeInteraction interaction = new FakeInteraction();
        controller.tick(0, interaction);

        interaction.selectedSlot = 5;
        interaction.canRun = false;
        controller.tick(1, interaction);

        assertThat(interaction.stopCalls).isEqualTo(1);
        assertThat(interaction.selectedSlot).isEqualTo(5);
        assertThat(interaction.selectionHistory).containsExactly(2);
    }

    private static final class FakeInteraction implements AutoBreakInteraction {
        private boolean canRun = true;
        private int selectedSlot;
        private int mineCalls;
        private int stopCalls;
        private int candidateCalls;
        private int prepareCalls;
        private MineResult mineResult = MineResult.IN_PROGRESS;
        private BlockState currentState = ACTUAL;
        private final List<Integer> selectionHistory = new ArrayList<>();

        @Override
        public boolean canRun() {
            return canRun;
        }

        @Override
        public List<AutoBreakTarget> candidates() {
            candidateCalls++;
            return List.of(TARGET);
        }

        @Override
        public Optional<PreparedAutoBreakTarget> prepare(AutoBreakTarget target, int preferredToolSlot) {
            prepareCalls++;
            if (!currentState.equals(ACTUAL)) {
                return Optional.empty();
            }
            return Optional.of(new PreparedAutoBreakTarget(target, ACTUAL, Direction.NORTH, 2));
        }

        @Override
        public BlockState currentState(BlockPos position) {
            return currentState;
        }

        @Override
        public int selectedSlot() {
            return selectedSlot;
        }

        @Override
        public void selectSlot(int slot) {
            selectedSlot = slot;
            selectionHistory.add(slot);
        }

        @Override
        public MineResult mine(PreparedAutoBreakTarget target) {
            mineCalls++;
            if (mineResult == MineResult.BROKEN) {
                currentState = Blocks.AIR.defaultBlockState();
            }
            return mineResult;
        }

        @Override
        public void stopMining() {
            stopCalls++;
        }
    }
}
