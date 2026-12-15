package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.buildprintae2.restock.BuildArea;
import dev.buildprintae2.restock.MaterialNeed;

/** Stale manual craft scans must be cancelled instead of sending a request against a new schematic. */
class SchematicCraftQueueControllerTest {
    private static final BuildArea AREA = new BuildArea(0, 0, 0, 8, 4, 8);
    private static final List<MaterialNeed> NEEDS = List.of(
            new MaterialNeed("minecraft:stone", 12),
            new MaterialNeed("minecraft:glass", 3));
    private static final Map<String, Object> SNAPSHOT = Map.of("minecraft:stone", 12, "minecraft:glass", 3);

    private static SchematicCraftQueueController.ScanState state(
            int version, BuildArea bounds, List<MaterialNeed> needs, Map<String, Object> snapshot) {
        return new SchematicCraftQueueController.ScanState(version, bounds, needs, snapshot);
    }

    @Test
    void anUnchangedScanIsNotStale() {
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, SNAPSHOT), state(7, AREA, NEEDS, SNAPSHOT))).isEmpty();
    }

    @Test
    void aBumpedVersionMakesTheScanStale() {
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, SNAPSHOT), state(8, AREA, NEEDS, SNAPSHOT)))
                .contains("its version changed");
    }

    @Test
    void changedBoundsMakeTheScanStale() {
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, SNAPSHOT),
                state(7, new BuildArea(0, 0, 0, 9, 4, 8), NEEDS, SNAPSHOT)))
                .contains("its bounds changed");
    }

    @Test
    void changedMaterialNeedsMakeTheScanStale() {
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, SNAPSHOT),
                state(7, AREA, List.of(new MaterialNeed("minecraft:stone", 11)), SNAPSHOT)))
                .contains("its material needs changed");
    }

    @Test
    void aChangedSerializedSnapshotMakesTheScanStale() {
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, SNAPSHOT),
                state(7, AREA, NEEDS, Map.of("minecraft:stone", 11, "minecraft:glass", 3))))
                .contains("its block state changed");
    }

    @Test
    void aMissingSnapshotOnEitherSideMakesTheScanStale() {
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, null), state(7, AREA, NEEDS, SNAPSHOT)))
                .contains("its block state changed");
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, SNAPSHOT), state(7, AREA, NEEDS, null)))
                .contains("its block state changed");
    }

    @Test
    void aVanishedPlacementMakesTheScanStale() {
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                state(7, AREA, NEEDS, SNAPSHOT), null)).contains("the schematic is gone");
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(
                null, state(7, AREA, NEEDS, SNAPSHOT))).contains("the schematic is gone");
    }

    @Test
    void aRetainedScanSurvivesANullNeedList() {
        SchematicCraftQueueController.ScanState state = state(7, AREA, null, SNAPSHOT);

        assertThat(state.needs()).isEmpty();
        assertThat(SchematicCraftQueueController.ScanState.stalenessReason(state, state)).isEmpty();
    }
}