package dev.buildprintae2.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.buildprint.api.BuildprintActions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.buildprintae2.BuildPrintAe2Config;
import dev.buildprintae2.network.RestockRequestPayload;
import dev.buildprintae2.restock.EligibleMaterialScanner;
import dev.buildprintae2.restock.MaterialNeed;
import dev.buildprintae2.restock.MaterialRank;
import dev.buildprintae2.restock.RequestValidator;
import dev.buildprintae2.restock.RestockPlanner;
import dev.buildprintae2.restock.RestockTarget;
import dev.buildprintae2.restock.RestockTimer;
import dev.buildprintae2.restock.SchematicPosition;
import dev.buildprintae2.restock.TickFailureLog;

/** Keeps BuildPrint's active materials topped up without touching BuildPrint internals. */
final class BuildPrintRestockController {
    private static final Logger LOGGER = LoggerFactory.getLogger(BuildPrintRestockController.class);
    private static final int NEARBY_SCAN_RADIUS = 6;

    private static final RestockTimer RESTOCK_TIMER = new RestockTimer();
    private static final TickFailureLog ISOLATION_LOG = new TickFailureLog();

    private BuildPrintRestockController() {
    }

    /**
     * Player, level, game-mode, and BuildPrint gates for a restock pass.
     *
     * All of them are evaluated before a timer slot is consumed so a player who cannot build does not
     * slowly walk the timer through its next tick while doing nothing.
     */
    record RestockGate(
            boolean playerPresent, boolean levelPresent, boolean spectator, boolean creative, boolean building) {
        boolean allowsRestocking() {
            return playerPresent && levelPresent && !spectator && !creative && building;
        }

        static RestockGate of(
                boolean playerPresent, boolean levelPresent, boolean spectator, boolean creative, boolean building) {
            return new RestockGate(playerPresent, levelPresent, spectator, creative, building);
        }
    }

    static void onClientTick(ClientTickEvent.Post event) {
        SchematicCraftQueueController.onClientTick();

        Minecraft minecraft = Minecraft.getInstance();
        try {
            tickRestock(minecraft);
        } catch (RuntimeException exception) {
            // Gates and scans are both isolated so BuildPrint cannot terminate later client ticks.
            long gameTime = minecraft.level == null ? 0L : minecraft.level.getGameTime();
            if (ISOLATION_LOG.shouldLog(gameTime)) {
                LOGGER.warn("Aborted a restock scan after an unexpected failure", exception);
            }
        }
    }

    private static void tickRestock(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        boolean playerAndLevelPresent = player != null && minecraft.level != null;
        RestockGate gate = RestockGate.of(
                playerAndLevelPresent,
                minecraft.level != null,
                player != null && player.isSpectator(),
                player != null && player.isCreative(),
                playerAndLevelPresent && isBuilding());
        if (shouldRestockNow(RESTOCK_TIMER, BuildPrintAe2Config.clientRestockIntervalTicks(), gate)) {
            scanAndRequest(minecraft, player);
        }
    }

    /** Consumes a timer slot only when every restock gate has already passed. */
    static boolean shouldRestockNow(RestockTimer timer, int intervalTicks, RestockGate gate) {
        if (!gate.allowsRestocking()) {
            return false;
        }
        return timer.shouldRun(intervalTicks);
    }

    private static void scanAndRequest(Minecraft minecraft, LocalPlayer player) {
        BlockPos playerPosition = player.blockPosition();
        String dimension = minecraft.level.dimension().location().toString();
        List<BuildPrintPlacementReader.Placement> placements = BuildPrintPlacementReader.readInside(
                playerPosition, dimension);
        if (placements.isEmpty()) {
            return;
        }

        List<MaterialNeed> needs = placements.stream()
                .flatMap(placement -> placement.needs().stream())
                .toList();
        List<SchematicPosition> positions = BuildPrintPlacementReader.nearbyPositions(
                placements, playerPosition, NEARBY_SCAN_RADIUS);
        Map<String, MaterialRank> eligibleRanks = EligibleMaterialScanner.scan(
                minecraft.level, playerPosition, positions);

        Map<String, Integer> carriedCounts = countCarriedItems(player);
        String heldItemId = itemId(player.getMainHandItem());
        List<RestockTarget> targets = RestockPlanner.planRanked(
                needs,
                eligibleRanks,
                heldItemId,
                carriedCounts,
                BuildPrintRestockController::maxStackSize,
                RequestValidator.MAX_ENTRIES);
        if (targets.isEmpty() || !canSendPayload(minecraft)) {
            return;
        }
        PacketDistributor.sendToServer(new RestockRequestPayload(targets));
    }

    private static boolean isBuilding() {
        return BuildprintActions.isAvailable()
                && (Boolean.TRUE.equals(BuildprintActions.isOn("buildprint:assist"))
                        || Boolean.TRUE.equals(BuildprintActions.isOn("buildprint:printer")));
    }

    private static boolean canSendPayload(Minecraft minecraft) {
        return minecraft.getConnection() != null;
    }

    private static Map<String, Integer> countCarriedItems(LocalPlayer player) {
        Map<String, Integer> counts = new HashMap<>();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty()) {
                counts.merge(itemId(stack), stack.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    private static int maxStackSize(String itemId) {
        ResourceLocation location = ResourceLocation.tryParse(itemId);
        if (location == null) {
            return 0;
        }
        return BuiltInRegistries.ITEM.getOptional(location)
                .map(ItemStack::new)
                .map(ItemStack::getMaxStackSize)
                .orElse(0);
    }

    private static String itemId(ItemStack stack) {
        Item item = stack.getItem();
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }
}