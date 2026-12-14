package dev.buildprintae2.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.buildprint.api.BuildprintPlacements;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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

    private static int parseWarningsLogged;

    private BuildPrintPlacementReader() {
    }

    record Placement(int id, BuildArea area, List<MaterialNeed> needs, Map<String, Integer> materialOrders) {
    }

    static List<Placement> readInside(BlockPos playerPosition, String dimension) {
        if (!BuildprintPlacements.isAvailable()) {
            return List.of();
        }

        List<Placement> result = new ArrayList<>();
        for (int id : BuildprintPlacements.ids()) {
            if (!BuildprintPlacements.visible(id) || !dimension.equals(BuildprintPlacements.dimension(id))) {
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

        List<MaterialNeed> needs = new ArrayList<>();
        Map<String, Integer> materialOrders = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> material : BuildprintPlacements.materials(id).entrySet()) {
            int[] counts = material.getValue();
            if (counts != null && counts.length >= 3 && counts[2] > 0) {
                materialOrders.putIfAbsent(material.getKey(), materialOrders.size());
                needs.add(new MaterialNeed(material.getKey(), counts[2]));
            }
        }
        return Optional.of(new Placement(id, area.get(), List.copyOf(needs), Map.copyOf(materialOrders)));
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
                        readPosition(placement, x, y, z).ifPresent(positions::add);
                    }
                }
            }
        }
        return positions;
    }

    static Optional<SchematicPosition> readPosition(Placement placement, int x, int y, int z) {
        String status = BuildprintPlacements.statusIn(placement.id(), x, y, z);
        if (!needsBuilding(status)) {
            return Optional.empty();
        }

        String expected = BuildprintPlacements.expectedIn(placement.id(), x, y, z);
        Optional<BlockState> parsed = ExpectedBlockState.parse(expected);
        if (parsed.isEmpty()) {
            if (expected != null && parseWarningsLogged < MAX_PARSE_WARNINGS) {
                parseWarningsLogged++;
                LOGGER.warn("Skipping unsupported BuildPrint block state: {}", expected);
            }
            return Optional.empty();
        }

        BlockPos position = new BlockPos(x, y, z);
        String itemId = BuiltInRegistries.ITEM.getKey(parsed.get().getBlock().asItem()).toString();
        int materialOrder = placement.materialOrders().getOrDefault(itemId, 0);
        return Optional.of(new SchematicPosition(parsed.get(), position, materialOrder));
    }

    private static boolean needsBuilding(String status) {
        return "MISSING".equals(status) || "WRONG_BLOCK".equals(status) || "WRONG_STATE".equals(status);
    }
}
