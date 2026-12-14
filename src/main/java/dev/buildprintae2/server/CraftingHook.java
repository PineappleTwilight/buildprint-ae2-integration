package dev.buildprintae2.server;

import java.util.UUID;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/** Callbacks the restock path uses to consult and enqueue crafting work. */
interface CraftingHook {
    /** How many of {@code itemId} are currently queued or in-flight for the player (0 when disabled). */
    long pendingAmount(UUID playerId, String itemId);

    /**
     * Asks the crafting system to craft {@code amount} of {@code item} for the player.
     * The implementation decides whether the request is honored (config, block items, patterns, limits).
     */
    void requestAutomaticCraft(Player player, WirelessConnection connection, Item item, String itemId,
            long amount);

    /** No-op hook used when crafting is not wired up (unit tests and config-disabled paths). */
    CraftingHook NONE = new CraftingHook() {
        @Override
        public long pendingAmount(UUID playerId, String itemId) {
            return 0;
        }

        @Override
        public void requestAutomaticCraft(Player player, WirelessConnection connection, Item item,
                String itemId, long amount) {
        }
    };
}
