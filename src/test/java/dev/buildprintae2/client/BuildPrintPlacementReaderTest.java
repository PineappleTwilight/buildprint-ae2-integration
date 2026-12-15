package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import dev.buildprintae2.restock.SchematicPosition;

import org.junit.jupiter.api.Test;

/**
 * Covers the placement reader's material identity and material-order seams without the BuildPrint
 * runtime, so the adapter's decomposition table is exercised against real Minecraft blocks while
 * the pinned BuildPrint artifact is reached through the single production adapter only.
 */
class BuildPrintPlacementReaderTest {
    @Test
    void anOrdinaryCellKeepsItsOwnBlockItem() {
        assertThat(BuildPrintPlacementReader.materialItemIds(
                Blocks.STONE.defaultBlockState(), null))
                .containsExactly("minecraft:stone");
    }

    @Test
    void aDecomposedCellSuppliesEveryMaterialItNeeds() {
        Map<String, Integer> waterBucket = Map.of("minecraft:water_bucket", 1);
        assertThat(BuildPrintPlacementReader.materialItemIds(
                Blocks.WATER.defaultBlockState(), waterBucket))
                .containsExactly("minecraft:water_bucket");

        Map<String, Integer> candleCake = new java.util.LinkedHashMap<>();
        candleCake.put("minecraft:cake", 1);
        candleCake.put("minecraft:candle", 1);
        assertThat(BuildPrintPlacementReader.materialItemIds(
                Blocks.CANDLE_CAKE.defaultBlockState(), candleCake))
                .containsExactly("minecraft:cake", "minecraft:candle");
    }

    @Test
    void aCellWithNoPlaceableItemIdentityHasNoMaterial() {
        assertThat(BuildPrintPlacementReader.materialItemIds(Blocks.STONE.defaultBlockState(), Map.of()))
                .isEmpty();
        assertThat(BuildPrintPlacementReader.materialItemIds(
                Blocks.STONE.defaultBlockState(), Map.of(" ", 1)))
                .isEmpty();
        assertThat(BuildPrintPlacementReader.materialItemIds(null, Map.of("minecraft:cake", 1)))
                .isEmpty();
    }

    @Test
    void aCellWithANonBlockItemUsesThatItem() {
        assertThat(BuildPrintPlacementReader.materialItemIds(
                Blocks.REDSTONE_WIRE.defaultBlockState(), null))
                .containsExactly("minecraft:redstone");
    }

    @Test
    void oneCellBecomesOnePositionPerMaterial() {
        BlockState cell = Blocks.CANDLE_CAKE.defaultBlockState();
        BlockPos position = new BlockPos(4, 3, -2);
        Map<String, Integer> materialOrders = Map.of(
                "minecraft:stone", 0,
                "minecraft:cake", 1,
                "minecraft:candle", 2);
        Map<String, Integer> decomposition = new java.util.LinkedHashMap<>();
        decomposition.put("minecraft:cake", 1);
        decomposition.put("minecraft:candle", 1);

        List<SchematicPosition> positions = BuildPrintPlacementReader.materialPositions(
                cell, position, materialOrders, decomposition);

        assertThat(positions).hasSize(2);
        assertThat(positions.get(0).expectedState()).isSameAs(cell);
        assertThat(positions.get(0).position()).isEqualTo(position);
        assertThat(positions.get(0).itemId()).isEqualTo("minecraft:cake");
        assertThat(positions.get(0).materialOrder()).isEqualTo(1);
        assertThat(positions.get(1).itemId()).isEqualTo("minecraft:candle");
        assertThat(positions.get(1).materialOrder()).isEqualTo(2);
    }

    @Test
    void anOrdinaryCellKeepsOnePositionWithItsMaterialOrder() {
        BlockState cell = Blocks.STONE.defaultBlockState();

        List<SchematicPosition> positions = BuildPrintPlacementReader.materialPositions(
                cell, new BlockPos(1, 1, 1), Map.of("minecraft:stone", 3), null);

        assertThat(positions).hasSize(1);
        assertThat(positions.get(0).itemId()).isEqualTo("minecraft:stone");
        assertThat(positions.get(0).materialOrder()).isEqualTo(3);
    }

    @Test
    void aCellWithNoMaterialProducesNoPosition() {
        assertThat(BuildPrintPlacementReader.materialPositions(
                Blocks.REDSTONE_WIRE.defaultBlockState(),
                BlockPos.ZERO,
                Map.of("minecraft:redstone", 0),
                Map.of())).isEmpty();
    }

    @Test
    void decompositionMatchesThePinnedBuildPrintMappings() {
        assertThat(BuildPrintPlacementReader.cellItems("minecraft:redstone_wire"))
                .containsEntry("minecraft:redstone", 1);
        assertThat(BuildPrintPlacementReader.cellItems("minecraft:water"))
                .containsEntry("minecraft:water_bucket", 1);
        assertThat(BuildPrintPlacementReader.cellItems("minecraft:wall_torch"))
                .containsEntry("minecraft:torch", 1);
        assertThat(BuildPrintPlacementReader.cellItems("minecraft:wheat"))
                .containsEntry("minecraft:wheat_seeds", 1);
        assertThat(BuildPrintPlacementReader.cellItems("minecraft:potted_oak_sapling"))
                .containsEntry("minecraft:flower_pot", 1)
                .containsEntry("minecraft:oak_sapling", 1);
        // Ordinary blocks use BuildPrint's runtime BlockFacts and have a direct-item fallback.
    }

    @Test
    void everyMaterialEntryReceivesItsOrderBeforeOwedRowsAreFiltered() {
        // Stone owes nothing here, so it is not a need, but it still owns order index 1 instead of
        // collapsing its positions onto the default index 0 of redstone.
        Map<String, int[]> materials = new java.util.LinkedHashMap<>();
        materials.put("minecraft:redstone", new int[] {5, 3, 2});
        materials.put("minecraft:stone", new int[] {20, 20, 0});

        BuildPrintPlacementReader.MaterialTable table = BuildPrintPlacementReader.MaterialTable.from(materials);

        assertThat(table.needs()).containsExactly(new dev.buildprintae2.restock.MaterialNeed("minecraft:redstone", 2));
        assertThat(table.materialOrders())
                .containsEntry("minecraft:redstone", 0)
                .containsEntry("minecraft:stone", 1);
    }

    @Test
    void aMissingMaterialRowSetLeavesNothingBehind() {
        BuildPrintPlacementReader.MaterialTable table = BuildPrintPlacementReader.MaterialTable.from(null);

        assertThat(table.needs()).isEmpty();
        assertThat(table.materialOrders()).isEmpty();
    }

    @Test
    void aMalformedMaterialRowIsSkippedWithoutDroppingItsOrder() {
        Map<String, int[]> materials = new java.util.LinkedHashMap<>();
        materials.put("minecraft:dirt", new int[] {10, 0, 10});
        materials.put("minecraft:gravel", new int[] {0, 1});
        materials.put("minecraft:glass", null);

        BuildPrintPlacementReader.MaterialTable table = BuildPrintPlacementReader.MaterialTable.from(materials);

        assertThat(table.needs()).containsExactly(new dev.buildprintae2.restock.MaterialNeed("minecraft:dirt", 10));
        assertThat(table.materialOrders()).containsEntry("minecraft:gravel", 1).containsEntry("minecraft:glass", 2);
    }

    @Test
    void aNullPlacementDimensionMatchesTheCurrentDimension() {
        assertThat(BuildPrintPlacementReader.sameDimension(null, "minecraft:overworld")).isTrue();
        assertThat(BuildPrintPlacementReader.sameDimension("minecraft:overworld", "minecraft:overworld")).isTrue();
        assertThat(BuildPrintPlacementReader.sameDimension("minecraft:the_nether", "minecraft:overworld")).isFalse();
    }

    @Test
    void theCanonicalIdOfADecomposedCellDiffersFromTheBlockItem() {
        assertThat(blockItemId(Blocks.REDSTONE_WIRE.defaultBlockState())).doesNotContain("redstone_wire");
    }

    private static String blockItemId(BlockState expected) {
        return BuiltInRegistries.ITEM.getKey(expected.getBlock().asItem()).toString();
    }
}