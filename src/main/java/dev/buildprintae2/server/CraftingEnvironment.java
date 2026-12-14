package dev.buildprintae2.server;

import java.util.concurrent.Future;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSubmitResult;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/**
 * The AE2 and player-inventory operations the crafting session manager needs.
 *
 * <p>The production implementation talks to the live grid; tests substitute a fake so planning, submission,
 * supply counting and connection loss can be driven deterministically.
 */
interface CraftingEnvironment {
    /** True while the wireless terminal still has a usable grid node and storage. */
    boolean isConnected(WirelessConnection connection);

    /** True when the grid currently knows a pattern for {@code item}. */
    boolean isCraftable(WirelessConnection connection, Item item);

    /** Starts an asynchronous crafting calculation; never blocks the server thread. */
    Future<ICraftingPlan> begin(ServerPlayer player, WirelessConnection connection,
            PlayerCraftingRequester requester, Item item, long amount);

    /** Submits a completed plan to an AE2 crafting CPU. */
    ICraftingSubmitResult submit(WirelessConnection connection, ICraftingPlan plan,
            PlayerCraftingRequester requester);

    /** How many matching items the player currently carries. */
    long carried(ServerPlayer player, Item item);

    /** How many matching items are currently available in ME storage. */
    long stock(WirelessConnection connection, Item item);
}
