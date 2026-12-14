package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;

import org.junit.jupiter.api.Test;

class ExpectedBlockStateTest {
    @Test
    void mapsBlockStateWithPropertiesToItsItemId() {
        assertThat(ExpectedBlockState.itemIdFromBlockState(
                "minecraft:oak_stairs[facing=east,half=bottom,waterlogged=false]"))
                .contains("minecraft:oak_stairs");
    }

    @Test
    void mapsPlainModdedBlockState() {
        assertThat(ExpectedBlockState.itemIdFromBlockState("ae2:quartz_glass"))
                .contains("ae2:quartz_glass");
    }

    @Test
    void parsesPropertiesNeededForSupportChecks() {
        assertThat(ExpectedBlockState.parse("minecraft:lantern[hanging=true]"))
                .hasValueSatisfying(state -> assertThat(state.getBlock()).isEqualTo(Blocks.LANTERN));
        assertThat(ExpectedBlockState.parse("minecraft:lantern[hanging=true]"))
                .hasValueSatisfying(state -> assertThat(state.getValue(LanternBlock.HANGING)).isTrue());
    }

    @Test
    void rejectsMalformedOrUnknownStatesDuringFullParsing() {
        assertThat(ExpectedBlockState.parse("minecraft:lantern[hanging=maybe]")).isEmpty();
        assertThat(ExpectedBlockState.parse("test:not_registered")).isEmpty();
    }

    @Test
    void ignoresMissingUnknownAndAirBlocks() {
        assertThat(ExpectedBlockState.itemIdFromBlockState(null)).isEmpty();
        assertThat(ExpectedBlockState.itemIdFromBlockState("not valid")).isEmpty();
        assertThat(ExpectedBlockState.itemIdFromBlockState("test:not_registered")).isEmpty();
        assertThat(ExpectedBlockState.itemIdFromBlockState("minecraft:air")).isEmpty();
    }
}
