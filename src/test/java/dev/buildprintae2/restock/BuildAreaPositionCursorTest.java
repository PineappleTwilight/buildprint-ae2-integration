package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import net.minecraft.core.BlockPos;

import org.junit.jupiter.api.Test;

class BuildAreaPositionCursorTest {
    @Test
    void scansInclusiveBoundsIncrementallyInLayerOrder() {
        BuildArea area = BuildArea.from(new int[] { 4, 10, 20, 5, 11, 21 }).orElseThrow();
        BuildAreaPositionCursor cursor = new BuildAreaPositionCursor(area);

        List<BlockPos> first = cursor.next(3);
        List<BlockPos> second = cursor.next(3);
        List<BlockPos> third = cursor.next(3);

        assertThat(first).containsExactly(
                new BlockPos(4, 10, 20),
                new BlockPos(5, 10, 20),
                new BlockPos(4, 10, 21));
        assertThat(second).containsExactly(
                new BlockPos(5, 10, 21),
                new BlockPos(4, 11, 20),
                new BlockPos(5, 11, 20));
        assertThat(third).containsExactly(
                new BlockPos(4, 11, 21),
                new BlockPos(5, 11, 21));
        assertThat(cursor.next(3)).isEmpty();
        assertThat(cursor.isFinished()).isTrue();
    }

    @Test
    void nonPositiveBatchSizeDoesNotAdvanceTheCursor() {
        BuildAreaPositionCursor cursor = new BuildAreaPositionCursor(
                BuildArea.from(new int[] { 0, 0, 0, 0, 0, 0 }).orElseThrow());

        assertThat(cursor.next(0)).isEmpty();
        assertThat(cursor.isFinished()).isFalse();
        assertThat(cursor.next(1)).containsExactly(BlockPos.ZERO);
        assertThat(cursor.isFinished()).isTrue();
    }
}
