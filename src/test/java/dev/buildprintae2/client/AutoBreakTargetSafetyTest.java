package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.Test;

class AutoBreakTargetSafetyTest {
    private static final BlockPos POSITION = BlockPos.ZERO;
    private static final BlockGetter LEVEL = mock(BlockGetter.class);
    private static final BlockState EXPECTED = Blocks.DIRT.defaultBlockState();

    @Test
    void acceptsOnlyWrongBlockAndWrongStateStatuses() {
        assertThat(AutoBreakTargetSafety.isMismatchStatus("WRONG_BLOCK")).isTrue();
        assertThat(AutoBreakTargetSafety.isMismatchStatus("WRONG_STATE")).isTrue();
        assertThat(AutoBreakTargetSafety.isMismatchStatus("MISSING")).isFalse();
        assertThat(AutoBreakTargetSafety.isMismatchStatus("EXTRA")).isFalse();
        assertThat(AutoBreakTargetSafety.isMismatchStatus("CORRECT")).isFalse();
        assertThat(AutoBreakTargetSafety.isMismatchStatus("UNKNOWN")).isFalse();
        assertThat(AutoBreakTargetSafety.isMismatchStatus(null)).isFalse();
    }

    @Test
    void acceptsAnOrdinaryMismatch() {
        assertThat(isSafe(Blocks.STONE.defaultBlockState(), false)).isTrue();
    }

    @Test
    void rejectsAirAndAlreadyCorrectStates() {
        assertThat(isSafe(Blocks.AIR.defaultBlockState(), false)).isFalse();
        assertThat(isSafe(EXPECTED, false)).isFalse();
    }

    @Test
    void rejectsBlockEntitiesTntAndFluids() {
        assertThat(isSafe(Blocks.CHEST.defaultBlockState(), true)).isFalse();
        assertThat(isSafe(Blocks.TNT.defaultBlockState(), false)).isFalse();
        assertThat(isSafe(Blocks.WATER.defaultBlockState(), false)).isFalse();
        assertThat(isSafe(Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(StairBlock.WATERLOGGED, true), false)).isFalse();
    }

    @Test
    void rejectsUnbreakableBlocks() {
        assertThat(isSafe(Blocks.BEDROCK.defaultBlockState(), false)).isFalse();
    }

    private static boolean isSafe(BlockState current, boolean blockEntityPresent) {
        return AutoBreakTargetSafety.isSafeBlock(current, EXPECTED, LEVEL, POSITION, blockEntityPresent);
    }
}
