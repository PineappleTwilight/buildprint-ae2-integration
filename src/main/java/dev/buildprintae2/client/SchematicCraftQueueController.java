package dev.buildprintae2.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.buildprint.api.BuildprintPlacements;
import com.buildprint.api.editor.EditorState;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.buildprintae2.network.CraftQueueTarget;
import dev.buildprintae2.network.QueueCraftingRequestPayload;
import dev.buildprintae2.restock.BuildArea;
import dev.buildprintae2.restock.BuildAreaPositionCursor;
import dev.buildprintae2.restock.EligibleMaterialScanner;
import dev.buildprintae2.restock.ManualQueuePlan;
import dev.buildprintae2.restock.ManualQueuePlanner;
import dev.buildprintae2.restock.MaterialNeed;
import dev.buildprintae2.restock.MaterialRank;
import dev.buildprintae2.restock.SchematicPosition;

/** Incrementally scans a selected schematic and requests eligible AE2 crafting work. */
final class SchematicCraftQueueController {
    private static final Logger LOGGER = LoggerFactory.getLogger(SchematicCraftQueueController.class);
    private static final int POSITIONS_PER_TICK = 4096;
    private static final int MAX_ITEM_TYPES = 64;
    private static final long MAX_AMOUNT_PER_TYPE = 1_000_000;

    private static ScanTask activeTask;

    private SchematicCraftQueueController() {
    }

    /**
     * Everything about a placement that a manual scan must find unchanged when it finishes.
     *
     * The serialized snapshot is captured at scan start and re-read only at completion, never on the
     * per-tick path, so however long the scan takes it costs two snapshot reads per scan.
     */
    record ScanState(int version, BuildArea bounds, List<MaterialNeed> needs, Map<String, Object> snapshot) {
        ScanState {
            needs = needs == null ? List.of() : List.copyOf(needs);
        }

        /** The field that makes a retained scan stale, or empty when everything still agrees. */
        static Optional<String> stalenessReason(ScanState retained, ScanState current) {
            if (retained == null || current == null) {
                return Optional.of("the schematic is gone");
            }
            if (retained.version != current.version) {
                return Optional.of("its version changed");
            }
            if (!Objects.equals(retained.bounds, current.bounds)) {
                return Optional.of("its bounds changed");
            }
            if (!Objects.equals(retained.needs, current.needs)) {
                return Optional.of("its material needs changed");
            }
            if (retained.snapshot == null || current.snapshot == null
                    || !retained.snapshot.equals(current.snapshot)) {
                return Optional.of("its block state changed");
            }
            return Optional.empty();
        }
    }

    static boolean canQueue(EditorState state) {
        if (activeTask != null || state == null) {
            return false;
        }
        return readTarget(state.targetBlueprint()).isPresent();
    }

    static void queue(EditorState state) {
        Minecraft minecraft = Minecraft.getInstance();
        if (activeTask != null) {
            notifyPlayer(minecraft, "A schematic craft scan is already running");
            return;
        }
        if (state == null) {
            return;
        }

        var target = readTarget(state.targetBlueprint());
        if (target.isEmpty()) {
            notifyPlayer(minecraft, "Select a visible schematic with missing materials first");
            return;
        }
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(minecraft, "Enter a world before queuing a craft scan");
            return;
        }

        activeTask = startScan(target.get());
        notifyPlayer(minecraft, "Scanning the schematic for support-ready missing blocks");
    }

    static void onClientTick() {
        if (activeTask == null) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            activeTask = null;
            return;
        }

        ScanTask task = activeTask;
        if (!task.dimension.equals(minecraft.level.dimension().location().toString())
                || task.state.version() != BuildprintPlacements.version(task.placement.id())) {
            activeTask = null;
            notifyPlayer(minecraft, "The schematic changed or its dimension changed; craft scan cancelled");
            return;
        }

        try {
            List<SchematicPosition> batch = new ArrayList<>(POSITIONS_PER_TICK);
            for (BlockPos position : task.cursor.next(POSITIONS_PER_TICK)) {
                if (minecraft.level.hasChunkAt(position)) {
                    batch.addAll(BuildPrintPlacementReader.readPositions(
                            task.placement, position.getX(), position.getY(), position.getZ()));
                }
            }

            Map<String, MaterialRank> scanned = EligibleMaterialScanner.scan(
                    minecraft.level, task.playerPosition, batch);
            scanned.forEach((itemId, rank) -> task.eligibleRanks.merge(
                    itemId, rank, (current, proposed) -> proposed.compareTo(current) < 0 ? proposed : current));

            if (task.cursor.isFinished()) {
                activeTask = null;
                finish(minecraft, task);
            }
        } catch (RuntimeException exception) {
            activeTask = null;
            LOGGER.warn("Failed to scan a schematic for AE2 crafting", exception);
            notifyPlayer(minecraft, "Craft scan failed; no request was sent");
        }
    }

    private static void finish(Minecraft minecraft, ScanTask task) {
        Optional<String> staleness = currentStaleness(task);
        if (staleness.isPresent()) {
            LOGGER.debug("Cancelling a stale schematic craft scan: {}", staleness.get());
            notifyPlayer(minecraft, "The schematic changed (" + staleness.get() + "); craft scan cancelled");
            return;
        }

        ManualQueuePlan plan = ManualQueuePlanner.plan(
                task.state.needs(), task.eligibleRanks, MAX_ITEM_TYPES, MAX_AMOUNT_PER_TYPE);
        List<CraftQueueTarget> targets = plan.targets();
        int skipped = plan.skipped();
        int overflow = plan.overflow();
        int amountCaps = plan.amountCaps();
        if (targets.isEmpty()) {
            notifyPlayer(minecraft, "No support-ready missing block items are eligible for autocrafting");
            return;
        }

        if (!canSendPayload(minecraft)) {
            notifyPlayer(minecraft, "Not connected to a server; no request was sent");
            return;
        }

        PacketDistributor.sendToServer(new QueueCraftingRequestPayload(targets));
        StringBuilder message = new StringBuilder("Requested autocrafting for ")
                .append(targets.size())
                .append(" block item type(s)");
        if (skipped > 0) {
            message.append("; skipped ").append(skipped).append(" unsupported or unloaded type(s)");
        }
        if (overflow > 0) {
            message.append("; left out ").append(overflow).append(" type(s) over the 64-type limit");
        }
        if (amountCaps > 0) {
            message.append("; capped ").append(amountCaps).append(" amount(s) at 1,000,000");
        }
        notifyPlayer(minecraft, message.toString());
    }

    /**
     * Re-reads every field retained at scan start and reports the first that changed.
     *
     * Only the original verified needs and the accumulated eligibility are ever sent, so a scan that
     * finishes against a changed schematic reports the cancellation and sends nothing.
     */
    static Optional<String> currentStaleness(ScanTask task) {
        if (task == null) {
            return Optional.of("the schematic is gone");
        }
        int id = task.placement.id();
        if (id < 0 || !BuildprintPlacements.exists(id)) {
            return Optional.of("the schematic is gone");
        }
        Optional<ScanState> current = readScanState(id);
        if (current.isEmpty()) {
            return Optional.of("the schematic is gone");
        }
        return ScanState.stalenessReason(task.state, current.get());
    }

    /** Reads one retained scan state, or empty when the placement can no longer be read. */
    static Optional<ScanState> readScanState(int id) {
        if (id < 0 || !BuildprintPlacements.exists(id)) {
            return Optional.empty();
        }
        Optional<BuildPrintPlacementReader.Placement> placement = BuildPrintPlacementReader.readPlacement(id);
        if (placement.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ScanState(
                BuildprintPlacements.version(id),
                placement.get().area(),
                placement.get().needs(),
                BuildprintPlacements.snapshot(id)));
    }

    private static boolean canSendPayload(Minecraft minecraft) {
        return minecraft.getConnection() != null;
    }

    private static Optional<BuildPrintPlacementReader.Placement> readTarget(int id) {
        if (id < 0 || !BuildprintPlacements.visible(id)) {
            return Optional.empty();
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return Optional.empty();
        }
        String dimension = minecraft.level.dimension().location().toString();
        return BuildPrintPlacementReader.readPlacement(id)
                .filter(placement -> BuildPrintPlacementReader.sameDimension(
                        BuildprintPlacements.dimension(id), dimension))
                .filter(placement -> !placement.needs().isEmpty());
    }

    /** Retains the scan's own placement state so a stale scan can be cancelled before sending. */
    private static ScanTask startScan(BuildPrintPlacementReader.Placement placement) {
        Minecraft minecraft = Minecraft.getInstance();
        ScanState state = new ScanState(
                BuildprintPlacements.version(placement.id()),
                placement.area(),
                placement.needs(),
                BuildprintPlacements.snapshot(placement.id()));
        return new ScanTask(
                placement,
                new BuildAreaPositionCursor(placement.area()),
                minecraft.player.blockPosition(),
                minecraft.level.dimension().location().toString(),
                state);
    }

    private static void notifyPlayer(Minecraft minecraft, String message) {
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal(message), false);
        }
    }

    static final class ScanTask {
        private final BuildPrintPlacementReader.Placement placement;
        private final BuildAreaPositionCursor cursor;
        private final BlockPos playerPosition;
        private final String dimension;
        private final ScanState state;
        private final Map<String, MaterialRank> eligibleRanks = new LinkedHashMap<>();

        ScanTask(
                BuildPrintPlacementReader.Placement placement,
                BuildAreaPositionCursor cursor,
                BlockPos playerPosition,
                String dimension,
                ScanState state) {
            this.placement = placement;
            this.cursor = cursor;
            this.playerPosition = playerPosition;
            this.dimension = dimension;
            this.state = state;
        }
    }
}