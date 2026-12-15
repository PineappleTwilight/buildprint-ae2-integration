package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.Test;

class AutoBreakOverlapTest {
    private static final BlockState CURRENT = Blocks.STONE.defaultBlockState();
    private static final BlockState EXPECTED = Blocks.DIRT.defaultBlockState();

    @Test
    void allowsOneOrManyPlacementsWithTheSameReplacement() {
        assertThat(allows(List.of(EXPECTED))).isTrue();
        assertThat(allows(List.of(EXPECTED, EXPECTED))).isTrue();
    }

    @Test
    void rejectsAPlacementThatRequiresTheCurrentBlock() {
        assertThat(allows(List.of(EXPECTED, CURRENT))).isFalse();
    }

    @Test
    void rejectsAirDifferentAndUnknownExpectations() {
        assertThat(allows(List.of(Blocks.AIR.defaultBlockState()))).isFalse();
        assertThat(allows(List.of(Blocks.GLASS.defaultBlockState()))).isFalse();
        assertThat(allows(Arrays.asList(EXPECTED, null))).isFalse();
        assertThat(allows(List.of())).isFalse();
    }

    private static boolean allows(List<BlockState> expectations) {
        return AutoBreakOverlap.allowsReplacement(expectations, CURRENT, EXPECTED);
    }
}
