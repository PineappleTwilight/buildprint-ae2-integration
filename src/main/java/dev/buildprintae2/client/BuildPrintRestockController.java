package dev.buildprintae2.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.buildprint.api.BuildprintActions;
import com.buildprint.api.BuildprintPlacements;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import dev.buildprintae2.network.RestockRequestPayload;
import dev.buildprintae2.restock.ExpectedBlockState;
import dev.buildprintae2.restock.MaterialNeed;
import dev.buildprintae2.restock.RequestValidator;
import dev.buildprintae2.restock.RestockPlanner;
import dev.buildprintae2.restock.RestockTarget;

/** Keeps BuildPrint's active materials topped up without touching BuildPrint internals. */
final class BuildPrintRestockController {
    private static final int RESTOCK_INTERVAL_TICKS = 10;
    private static final int NEARBY_SCAN_RADIUS = 6;

    private static int ticksUntilRestock;

    private BuildPrintRestockController() {
    }

    static void onClientTick(ClientTickEvent.Post event) {
        if (++ticksUntilRestock < RESTOCK_INTERVAL_TICKS) {
            return;
        }
        ticksUntilRestock = 0;

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || player.isCreative() || !isBuilding()) {
            return;
        }

        String dimension = minecraft.level.dimension().location().toString();
        List<MaterialNeed> needs = collectNeeds(dimension);
        if (needs.isEmpty()) {
            return;
        }

        Set<String> nearbyItems = collectNearbyItems(player.blockPosition(), dimension);
        Map<String, Integer> carriedCounts = countCarriedItems(player);
        String heldItemId = itemId(player.getMainHandItem());
        List<RestockTarget> targets = RestockPlanner.plan(
                needs,
                nearbyItems,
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

    private static List<MaterialNeed> collectNeeds(String dimension) {
        List<MaterialNeed> needs = new ArrayList<>();
        if (!BuildprintPlacements.isAvailable()) {
            return needs;
        }

        for (int placement : BuildprintPlacements.ids()) {
            if (!BuildprintPlacements.visible(placement)
                    || !dimension.equals(BuildprintPlacements.dimension(placement))) {
                continue;
            }

            for (Map.Entry<String, int[]> material : BuildprintPlacements.materials(placement).entrySet()) {
                int[] counts = material.getValue();
                if (counts != null && counts.length >= 3 && counts[2] > 0) {
                    needs.add(new MaterialNeed(material.getKey(), counts[2]));
                }
            }
        }
        return needs;
    }

    private static Set<String> collectNearbyItems(BlockPos center, String dimension) {
        Set<String> nearbyItems = new HashSet<>();
        for (int y = -NEARBY_SCAN_RADIUS; y <= NEARBY_SCAN_RADIUS; y++) {
            for (int z = -NEARBY_SCAN_RADIUS; z <= NEARBY_SCAN_RADIUS; z++) {
                for (int x = -NEARBY_SCAN_RADIUS; x <= NEARBY_SCAN_RADIUS; x++) {
                    int worldX = center.getX() + x;
                    int worldY = center.getY() + y;
                    int worldZ = center.getZ() + z;
                    String expected = BuildprintPlacements.expectedAt(dimension, worldX, worldY, worldZ);
                    if (expected == null || !needsBuilding(dimension, worldX, worldY, worldZ)) {
                        continue;
                    }
                    ExpectedBlockState.itemIdFromBlockState(expected).ifPresent(nearbyItems::add);
                }
            }
        }
        return nearbyItems;
    }

    private static boolean needsBuilding(String dimension, int x, int y, int z) {
        String status = BuildprintPlacements.statusAt(dimension, x, y, z);
        return "MISSING".equals(status) || "WRONG_BLOCK".equals(status) || "WRONG_STATE".equals(status);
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
