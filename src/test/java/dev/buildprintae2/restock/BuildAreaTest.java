package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;

import net.minecraft.core.BlockPos;

import org.junit.jupiter.api.Test;

class BuildAreaTest {
    @Test
    void containsEveryPositionInsideInclusiveBounds() {
        BuildArea area = BuildArea.from(new int[] { 10, 20, 30, 12, 22, 34 }).orElseThrow();

        assertThat(area.contains(new BlockPos(10, 20, 30))).isTrue();
        assertThat(area.contains(new BlockPos(12, 22, 34))).isTrue();
        assertThat(area.contains(new BlockPos(11, 21, 32))).isTrue();
        assertThat(area.contains(new BlockPos(9, 21, 32))).isFalse();
        assertThat(area.contains(new BlockPos(11, 19, 32))).isFalse();
        assertThat(area.contains(new BlockPos(11, 21, 35))).isFalse();
    }

    @Test
    void rejectsMalformedBounds() {
        assertThat(BuildArea.from(null)).isEmpty();
        assertThat(BuildArea.from(new int[] { 1, 2, 3 })).isEmpty();
        assertThat(BuildArea.from(new int[] { 2, 0, 0, 1, 0, 0 })).isEmpty();
        assertThat(BuildArea.from(new int[] { 0, 0, 0, 0, 0, 0 })).isNotEmpty();
    }
}
