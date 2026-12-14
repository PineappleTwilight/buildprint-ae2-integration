package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.Test;

class EligibleMaterialScannerTest {
    @Test
    void standingLanternRequiresSupportBelow() {
        BlockPos lantern = new BlockPos(0, 1, 0);
        BlockState state = Blocks.LANTERN.defaultBlockState();

        assertThat(scanWithSupport(lantern, state, lantern.below(), Blocks.STONE.defaultBlockState()))
                .containsKey("minecraft:lantern");
        assertThat(scanWithSupport(lantern, state, lantern.above(), Blocks.STONE.defaultBlockState()))
                .doesNotContainKey("minecraft:lantern");
    }

    @Test
    void hangingLanternRequiresSupportAbove() {
        BlockPos lantern = new BlockPos(0, 1, 0);
        BlockState state = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);

        assertThat(scanWithSupport(lantern, state, lantern.above(), Blocks.STONE.defaultBlockState()))
                .containsKey("minecraft:lantern");
        assertThat(scanWithSupport(lantern, state, lantern.below(), Blocks.STONE.defaultBlockState()))
                .doesNotContainKey("minecraft:lantern");
    }

    @Test
    void wallTorchUsesItsActualSideSupport() {
        BlockPos torch = new BlockPos(0, 1, 0);
        BlockState state = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.NORTH);

        assertThat(scanWithSupport(torch, state, torch.south(), Blocks.STONE.defaultBlockState()))
                .containsKey("minecraft:torch");
        assertThat(scanWithSupport(torch, state, torch.below(), Blocks.STONE.defaultBlockState()))
                .doesNotContainKey("minecraft:wall_torch");
    }

    @Test
    void netherWartUsesSoilRules() {
        BlockPos plant = new BlockPos(0, 1, 0);
        BlockState state = Blocks.NETHER_WART.defaultBlockState();

        assertThat(scanWithSupport(plant, state, plant.below(), Blocks.SOUL_SAND.defaultBlockState()))
                .containsKey("minecraft:nether_wart");
        assertThat(scanWithSupport(plant, state, plant.below(), Blocks.STONE.defaultBlockState()))
                .doesNotContainKey("minecraft:nether_wart");
    }

    @Test
    void choosesLowestThenNearestPositionForEachMaterial() {
        List<SchematicPosition> positions = List.of(
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(5, 3, 0), 0),
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(4, 1, 0), 0),
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(1, 1, 0), 0),
                new SchematicPosition(Blocks.DIRT.defaultBlockState(), new BlockPos(0, 2, 0), 1));

        Map<String, MaterialRank> result = EligibleMaterialScanner.scan(
                mock(LevelReader.class), BlockPos.ZERO, positions);

        assertThat(result.get("minecraft:stone")).isEqualTo(new MaterialRank(1, 2.0, 0));
        assertThat(result.get("minecraft:dirt")).isEqualTo(new MaterialRank(2, 4.0, 1));
    }

    private static Map<String, MaterialRank> scanWithSupport(
            BlockPos position, BlockState expected, BlockPos supportPosition, BlockState support) {
        LevelReader level = mock(LevelReader.class);
        when(level.getBlockState(any())).thenAnswer(invocation -> {
            BlockPos queried = invocation.getArgument(0);
            return queried.equals(supportPosition) ? support : Blocks.AIR.defaultBlockState();
        });
        return EligibleMaterialScanner.scan(
                level,
                BlockPos.ZERO,
                List.of(new SchematicPosition(expected, position, 0)));
    }
}
