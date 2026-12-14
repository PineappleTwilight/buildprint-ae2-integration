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

/** Keeps BuildPrint's active materials topped up without touching BuildPrint internals. */
final class BuildPrintRestockController {
    private static final int NEARBY_SCAN_RADIUS = 6;

    private static final RestockTimer RESTOCK_TIMER = new RestockTimer();

    private BuildPrintRestockController() {
    }

    static void onClientTick(ClientTickEvent.Post event) {
        SchematicCraftQueueController.onClientTick();
        if (!RESTOCK_TIMER.shouldRun(BuildPrintAe2Config.clientRestockIntervalTicks())) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || player.isCreative() || !isBuilding()) {
            return;
        }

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
        if (!targets.isEmpty()) {
            PacketDistributor.sendToServer(new RestockRequestPayload(targets));
        }
    }

    private static boolean isBuilding() {
        return BuildprintActions.isAvailable()
                && (Boolean.TRUE.equals(BuildprintActions.isOn("buildprint:assist"))
                        || Boolean.TRUE.equals(BuildprintActions.isOn("buildprint:printer")));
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
