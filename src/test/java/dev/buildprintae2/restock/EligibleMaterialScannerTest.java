package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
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
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(5, 3, 0), 0, "minecraft:stone"),
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(4, 1, 0), 0, "minecraft:stone"),
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(1, 1, 0), 0, "minecraft:stone"),
                new SchematicPosition(Blocks.DIRT.defaultBlockState(), new BlockPos(0, 2, 0), 1, "minecraft:dirt"));

        Map<String, MaterialRank> result = EligibleMaterialScanner.scan(
                solidLevel(), BlockPos.ZERO, positions);

        assertThat(result.get("minecraft:stone")).isEqualTo(new MaterialRank(1, 2.0, 0));
        assertThat(result.get("minecraft:dirt")).isEqualTo(new MaterialRank(2, 4.0, 1));
    }

    @Test
    void usesTheCanonicalMaterialIdRatherThanTheExpectedBlockItem() {
        // Redstone wire has no placeable item of its own; BuildPrint decomposes it into redstone,
        // and tripwire into string, so neither key matches the expected block's item id.
        List<SchematicPosition> positions = List.of(
                new SchematicPosition(
                        Blocks.REDSTONE_WIRE.defaultBlockState(), new BlockPos(0, 1, 0), 0, "minecraft:redstone"),
                new SchematicPosition(
                        Blocks.TRIPWIRE.defaultBlockState(), new BlockPos(1, 1, 0), 1, "minecraft:string"));

        Map<String, MaterialRank> result = EligibleMaterialScanner.scan(
                solidLevel(), BlockPos.ZERO, positions);

        assertThat(result).containsOnlyKeys("minecraft:redstone", "minecraft:string");
        assertThat(result.get("minecraft:redstone")).isEqualTo(new MaterialRank(1, 1.0, 0));
        assertThat(result.get("minecraft:string")).isEqualTo(new MaterialRank(1, 2.0, 1));
    }

    @Test
    void survivalEligibilityStillComesFromTheCompleteExpectedState() {
        BlockPos torch = new BlockPos(0, 1, 0);
        BlockState state = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.NORTH);

        // Nothing supports the wall side, so the position is not support-ready for any material.
        Map<String, MaterialRank> result = EligibleMaterialScanner.scan(
                emptyLevel(), BlockPos.ZERO, List.of(
                new SchematicPosition(state, torch, 0, "minecraft:torch")));

        assertThat(result).doesNotContainKey("minecraft:torch");
    }

    @Test
    void oneCellSuppliesSeveralMaterialsSharingTheSamePosition() {
        BlockPos cell = new BlockPos(3, 2, 0);
        BlockState state = Blocks.POTTED_AZALEA.defaultBlockState();

        Map<String, MaterialRank> result = EligibleMaterialScanner.scan(
                solidLevel(), BlockPos.ZERO, List.of(
                new SchematicPosition(state, cell, 0, "minecraft:flower_pot"),
                new SchematicPosition(state, cell, 1, "minecraft:azalea")));

        assertThat(result).containsOnlyKeys("minecraft:flower_pot", "minecraft:azalea");
        assertThat(result.get("minecraft:flower_pot")).isEqualTo(new MaterialRank(2, 13.0, 0));
        assertThat(result.get("minecraft:azalea")).isEqualTo(new MaterialRank(2, 13.0, 1));
    }

    @Test
    void skipsPositionsWithoutACanonicalMaterialId() {
        Map<String, MaterialRank> result = EligibleMaterialScanner.scan(
                solidLevel(), BlockPos.ZERO, java.util.Arrays.asList(
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(1, 1, 0), 0, null),
                new SchematicPosition(Blocks.STONE.defaultBlockState(), new BlockPos(2, 1, 0), 0, " "),
                (SchematicPosition) null));

        assertThat(result).isEmpty();
    }

    /** Redstone wire needs a sturdy block below, so this level answers every query with stone. */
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
                List.of(new SchematicPosition(expected, position, 0, blockItemId(expected))));
    }

    /** A level that answers every block-state query with stone. */
    private static LevelReader solidLevel() {
        LevelReader level = mock(LevelReader.class);
        when(level.getBlockState(any())).thenReturn(Blocks.STONE.defaultBlockState());
        return level;
    }

    /** A level that answers every block-state query with air. */
    private static LevelReader emptyLevel() {
        LevelReader level = mock(LevelReader.class);
        when(level.getBlockState(any())).thenReturn(Blocks.AIR.defaultBlockState());
        return level;
    }

    /** BuildPrint's material id for a cell it does not decompose: the block's own placeable item. */
    private static String blockItemId(BlockState expected) {
        return BuiltInRegistries.ITEM.getKey(expected.getBlock().asItem()).toString();
    }
}