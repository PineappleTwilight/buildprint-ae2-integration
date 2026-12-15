package dev.buildprintae2.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.buildprint.api.BuildprintPlacements;
import com.buildprint.schematic.compare.CellItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.buildprintae2.restock.BuildArea;
import dev.buildprintae2.restock.ExpectedBlockState;
import dev.buildprintae2.restock.MaterialNeed;
import dev.buildprintae2.restock.SchematicPosition;

/** Thin BuildPrint API adapter that produces common restocking domain objects. */
final class BuildPrintPlacementReader {
    private static final Logger LOGGER = LoggerFactory.getLogger(BuildPrintPlacementReader.class);
    private static final int MAX_PARSE_WARNINGS = 3;
    private static final int MAX_MATERIAL_WARNINGS = 3;

    private static int parseWarningsLogged;
    private static int materialWarningsLogged;

    private BuildPrintPlacementReader() {
    }

    record Placement(int id, BuildArea area, List<MaterialNeed> needs, Map<String, Integer> materialOrders) {
    }

    /**
     * BuildPrint's material rows for one placement.
     *
     * Every material entry receives its order index, including rows that owe nothing, so a position
     * belonging to a fully handled material never inherits the default index 0 of another material.
     * Only rows that still owe blocks become needs, so scan and request volume is unchanged.
     */
    record MaterialTable(List<MaterialNeed> needs, Map<String, Integer> materialOrders) {
        static MaterialTable from(Map<String, int[]> materials) {
            List<MaterialNeed> needs = new ArrayList<>();
            Map<String, Integer> materialOrders = new LinkedHashMap<>();
            if (materials != null) {
                for (Map.Entry<String, int[]> material : materials.entrySet()) {
                    String itemId = material.getKey();
                    if (itemId == null || itemId.isBlank()) {
                        continue;
                    }
                    materialOrders.putIfAbsent(itemId, materialOrders.size());
                    int[] counts = material.getValue();
                    if (counts != null && counts.length >= 3 && counts[2] > 0) {
                        needs.add(new MaterialNeed(itemId, counts[2]));
                    }
                }
            }
            return new MaterialTable(List.copyOf(needs), Map.copyOf(materialOrders));
        }
    }

    static List<Placement> readInside(BlockPos playerPosition, String dimension) {
        if (!BuildprintPlacements.isAvailable()) {
            return List.of();
        }

        List<Placement> result = new ArrayList<>();
        for (int id : BuildprintPlacements.ids()) {
            if (!BuildprintPlacements.visible(id) || !sameDimension(BuildprintPlacements.dimension(id), dimension)) {
                continue;
            }
            readPlacement(id)
                    .filter(placement -> placement.area().contains(playerPosition))
                    .filter(placement -> !placement.needs().isEmpty())
                    .ifPresent(result::add);
        }
        return result;
    }

    static Optional<Placement> readPlacement(int id) {
        if (!BuildprintPlacements.isAvailable() || !BuildprintPlacements.exists(id)) {
            return Optional.empty();
        }

        Optional<BuildArea> area = BuildArea.from(BuildprintPlacements.bounds(id));
        if (area.isEmpty()) {
            return Optional.empty();
        }

        MaterialTable materials = MaterialTable.from(BuildprintPlacements.materials(id));
        return Optional.of(new Placement(
                id, area.get(), materials.needs(), materials.materialOrders()));
    }

    static List<SchematicPosition> nearbyPositions(
            List<Placement> placements, BlockPos center, int radius) {
        List<SchematicPosition> positions = new ArrayList<>();
        for (Placement placement : placements) {
            BuildArea area = placement.area();
            int minX = Math.max(center.getX() - radius, area.minX());
            int minY = Math.max(center.getY() - radius, area.minY());
            int minZ = Math.max(center.getZ() - radius, area.minZ());
            int maxX = Math.min(center.getX() + radius, area.maxX());
            int maxY = Math.min(center.getY() + radius, area.maxY());
            int maxZ = Math.min(center.getZ() + radius, area.maxZ());

            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int x = minX; x <= maxX; x++) {
                        positions.addAll(readPositions(placement, x, y, z));
                    }
                }
            }
        }
        return positions;
    }

    static List<AutoBreakTarget> nearbyAutoBreakTargets(
            List<Placement> placements, BlockPos center, int radius) {
        List<AutoBreakTarget> targets = new ArrayList<>();
        for (Placement placement : placements) {
            BuildArea area = placement.area();
            int minX = Math.max(center.getX() - radius, area.minX());
            int minY = Math.max(center.getY() - radius, area.minY());
            int minZ = Math.max(center.getZ() - radius, area.minZ());
            int maxX = Math.min(center.getX() + radius, area.maxX());
            int maxY = Math.min(center.getY() + radius, area.maxY());
            int maxZ = Math.min(center.getZ() + radius, area.maxZ());
            int version = BuildprintPlacements.version(placement.id());

            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int x = minX; x <= maxX; x++) {
                        readAutoBreakTarget(placement, version, x, y, z).ifPresent(targets::add);
                    }
                }
            }
        }
        targets.sort(AutoBreakTarget.priorityOrder(center));
        return targets;
    }

    private static Optional<AutoBreakTarget> readAutoBreakTarget(
            Placement placement, int version, int x, int y, int z) {
        if (!AutoBreakTargetSafety.isMismatchStatus(
                BuildprintPlacements.statusIn(placement.id(), x, y, z))) {
            return Optional.empty();
        }

        String expected = BuildprintPlacements.expectedIn(placement.id(), x, y, z);
        Optional<BlockState> parsed = ExpectedBlockState.parse(expected);
        if (parsed.isEmpty()) {
            warnUnsupportedState(expected);
            return Optional.empty();
        }

        int materialOrder = materialItemIds(parsed.get(), cellItems(expected)).stream()
                .mapToInt(itemId -> placement.materialOrders().getOrDefault(itemId, 0))
                .min()
                .orElse(0);
        return Optional.of(new AutoBreakTarget(
                placement.id(), version, new BlockPos(x, y, z), parsed.get(), materialOrder));
    }

    /**
     * Every remaining material at one schematic position.
     *
     * A cell BuildPrint decomposes yields one record per material so each aggregate need can find
     * this position; a cell it does not decompose keeps its own block item.
     */
    static List<SchematicPosition> readPositions(Placement placement, int x, int y, int z) {
        String status = BuildprintPlacements.statusIn(placement.id(), x, y, z);
        if (!needsBuilding(status)) {
            return List.of();
        }

        String expected = BuildprintPlacements.expectedIn(placement.id(), x, y, z);
        Optional<BlockState> parsed = ExpectedBlockState.parse(expected);
        if (parsed.isEmpty()) {
            warnUnsupportedState(expected);
            return List.of();
        }

        BlockPos position = new BlockPos(x, y, z);
        return materialPositions(
                parsed.get(), position, placement.materialOrders(), cellItems(expected));
    }

    /**
     * One record per material of an expected cell, all sharing the same expected state, world
     * position, and material order. A cell BuildPrint does not decompose yields exactly one record
     * for the block's own item; a cell with no placeable item identity yields none.
     */
    static List<SchematicPosition> materialPositions(
            BlockState expected, BlockPos position, Map<String, Integer> materialOrders,
            Map<String, Integer> decomposition) {
        List<String> itemIds = materialItemIds(expected, decomposition);
        if (itemIds.isEmpty()) {
            warnMissingMaterial(expected, decomposition);
            return List.of();
        }

        List<SchematicPosition> positions = new ArrayList<>(itemIds.size());
        for (String itemId : itemIds) {
            positions.add(new SchematicPosition(
                    expected,
                    position,
                    materialOrders == null ? 0 : materialOrders.getOrDefault(itemId, 0),
                    itemId));
        }
        return List.copyOf(positions);
    }

    /**
     * The canonical material item ids of one expected cell.
     *
     * A non-null decomposition lists every material the cell supplies, which is how BuildPrint
     * aggregates the placement's own material rows. A null decomposition means BuildPrint does not
     * take the cell apart, so the block's own placeable item is the material. The list is empty only
     * when the cell has no placeable item identity at all.
     */
    static List<String> materialItemIds(BlockState expected, Map<String, Integer> decomposition) {
        List<String> itemIds = new ArrayList<>(2);
        if (expected == null) {
            return List.of();
        }
        if (decomposition == null) {
            Item blockItem = expected.getBlock().asItem();
            if (blockItem != Items.AIR) {
                itemIds.add(BuiltInRegistries.ITEM.getKey(blockItem).toString());
            }
        } else {
            itemIds.addAll(decomposition.keySet());
        }
        itemIds.removeIf(itemId -> itemId == null || itemId.isBlank());
        return itemIds.isEmpty() ? List.of() : List.copyOf(itemIds);
    }

    /**
     * BuildPrint's material decomposition for one cell, reached through this single adapter.
     *
     * {@code CellItems} is public but lives outside BuildPrint's {@code com.buildprint.api}
     * package, and its table is keyed by the bare block id, so the serialized expected state is
     * reduced to that id here and the decomposition table is never replicated elsewhere.
     */
    static Map<String, Integer> cellItems(String expectedStateString) {
        if (expectedStateString == null) {
            return null;
        }
        int propertiesStart = expectedStateString.indexOf('[');
        String blockId = propertiesStart >= 0
                ? expectedStateString.substring(0, propertiesStart)
                : expectedStateString;
        return CellItems.of(blockId);
    }

    /** BuildPrint treats a null placement dimension as the viewer's current dimension. */
    static boolean sameDimension(String placementDimension, String currentDimension) {
        return placementDimension == null || placementDimension.equals(currentDimension);
    }

    private static boolean needsBuilding(String status) {
        return "MISSING".equals(status) || "WRONG_BLOCK".equals(status) || "WRONG_STATE".equals(status);
    }

    private static void warnUnsupportedState(String expected) {
        if (expected != null && parseWarningsLogged < MAX_PARSE_WARNINGS) {
            parseWarningsLogged++;
            LOGGER.warn("Skipping unsupported BuildPrint block state: {}", expected);
        }
    }

    private static void warnMissingMaterial(BlockState expected, Map<String, Integer> decomposition) {
        if (materialWarningsLogged >= MAX_MATERIAL_WARNINGS) {
            return;
        }
        materialWarningsLogged++;
        LOGGER.warn(
                "Skipping a BuildPrint cell with no placeable material: {} for {}",
                decomposition == null ? "no decomposition" : "an empty decomposition",
                BuiltInRegistries.BLOCK.getKey(expected.getBlock()));
    }
}