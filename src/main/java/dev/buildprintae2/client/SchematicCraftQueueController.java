package dev.buildprintae2.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
import dev.buildprintae2.restock.BuildAreaPositionCursor;
import dev.buildprintae2.restock.EligibleMaterialScanner;
import dev.buildprintae2.restock.ManualQueuePlan;
import dev.buildprintae2.restock.ManualQueuePlanner;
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

        activeTask = new ScanTask(target.get());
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
                || task.version != BuildprintPlacements.version(task.placement.id())) {
            activeTask = null;
            notifyPlayer(minecraft, "The schematic changed or its dimension changed; craft scan cancelled");
            return;
        }

        try {
            List<SchematicPosition> batch = new ArrayList<>(POSITIONS_PER_TICK);
            for (BlockPos position : task.cursor.next(POSITIONS_PER_TICK)) {
                if (minecraft.level.hasChunkAt(position)) {
                    BuildPrintPlacementReader.readPosition(
                            task.placement, position.getX(), position.getY(), position.getZ())
                            .ifPresent(batch::add);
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
        ManualQueuePlan plan = ManualQueuePlanner.plan(
                task.placement.needs(), task.eligibleRanks, MAX_ITEM_TYPES, MAX_AMOUNT_PER_TYPE);
        List<CraftQueueTarget> targets = plan.targets();
        int skipped = plan.skipped();
        int overflow = plan.overflow();
        int amountCaps = plan.amountCaps();
        if (targets.isEmpty()) {
            notifyPlayer(minecraft, "No support-ready missing block items are eligible for autocrafting");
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

    private static java.util.Optional<BuildPrintPlacementReader.Placement> readTarget(int id) {
        if (id < 0 || !BuildprintPlacements.visible(id)) {
            return java.util.Optional.empty();
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return java.util.Optional.empty();
        }
        String dimension = minecraft.level.dimension().location().toString();
        return BuildPrintPlacementReader.readPlacement(id)
                .filter(placement -> dimension.equals(BuildprintPlacements.dimension(id)))
                .filter(placement -> !placement.needs().isEmpty());
    }

    private static void notifyPlayer(Minecraft minecraft, String message) {
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal(message), false);
        }
    }

    private static final class ScanTask {
        private final BuildPrintPlacementReader.Placement placement;
        private final BuildAreaPositionCursor cursor;
        private final BlockPos playerPosition;
        private final String dimension;
        private final int version;
        private final Map<String, MaterialRank> eligibleRanks = new LinkedHashMap<>();

        private ScanTask(BuildPrintPlacementReader.Placement placement) {
            this.placement = placement;
            this.cursor = new BuildAreaPositionCursor(placement.area());
            Minecraft minecraft = Minecraft.getInstance();
            this.playerPosition = minecraft.player.blockPosition();
            this.dimension = minecraft.level.dimension().location().toString();
            this.version = BuildprintPlacements.version(placement.id());
        }
    }
}
