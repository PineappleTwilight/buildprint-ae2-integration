package dev.buildprintae2.server;

import java.util.List;
import java.util.Optional;

import appeng.api.stacks.AEItemKey;
import appeng.api.storage.StorageHelper;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import dev.buildprintae2.restock.RequestValidator;
import dev.buildprintae2.restock.RestockTarget;

/** Validates and performs bounded top-ups from a connected AE2 wireless terminal. */
public final class WirelessRestockService {
    private final TerminalFinder terminalFinder;
    private final ExtractionOperation extraction;
    private final CraftingHook craftingHook;

    public WirelessRestockService() {
        this(new Ae2TerminalFinder(), StorageHelper::poweredExtraction, CraftingSessions.hook());
    }

    WirelessRestockService(TerminalFinder terminalFinder, ExtractionOperation extraction) {
        this(terminalFinder, extraction, CraftingHook.NONE);
    }

    WirelessRestockService(TerminalFinder terminalFinder, ExtractionOperation extraction, CraftingHook craftingHook) {
        this.terminalFinder = terminalFinder;
        this.extraction = extraction;
        this.craftingHook = craftingHook;
    }

    public int restock(Player player, List<RestockTarget> request) {
        if (player == null || player.isCreative()
                || !RequestValidator.isValid(request, WirelessRestockService::maxStackSize)) {
            return 0;
        }

        Optional<WirelessConnection> found = terminalFinder.find(player);
        if (found.isEmpty()) {
            return 0;
        }

        WirelessConnection connection = found.get();
        int total = 0;
        for (RestockTarget target : request) {
            Optional<Item> item = itemForId(target.itemId());
            if (item.isEmpty()) {
                continue;
            }

            ItemStack requestedStack = new ItemStack(item.get());
            Inventory inventory = player.getInventory();
            InventoryTopUpPlan plan = InventoryTopUpPlan.create(
                    inventory, requestedStack, target.targetCount());
            int amount = plan.extractLimit();
            if (amount == 0) {
                continue;
            }

            AEItemKey key = AEItemKey.of(requestedStack);
            if (key == null) {
                continue;
            }

            long extracted = extraction.extract(
                    connection.energy(), connection.inventory(), key, amount, connection.actionSource());
            if (extracted < 0 || extracted > amount) {
                throw new IllegalStateException("AE2 returned an extraction count outside the request");
            }

            if (extracted > 0) {
                int count = (int) extracted;
                plan.apply(inventory, key.toStack(count), count);
                total += count;
            }

            long remaining = plan.deficit() - extracted;
            if (remaining > 0) {
                craftingHook.requestAutomaticCraft(
                        player, connection, item.get(), target.itemId(), remaining);
            }
        }
        return total;
    }

    private static int maxStackSize(String itemId) {
        return itemForId(itemId)
                .map(item -> new ItemStack(item).getMaxStackSize())
                .orElse(0);
    }

    private static Optional<Item> itemForId(String itemId) {
        if (itemId == null) {
            return Optional.empty();
        }
        ResourceLocation location = ResourceLocation.tryParse(itemId);
        if (location == null) {
            return Optional.empty();
        }
        return BuiltInRegistries.ITEM.getOptional(location)
                .filter(item -> item != Items.AIR);
    }
}
