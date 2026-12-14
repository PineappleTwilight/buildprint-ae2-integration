package dev.buildprintae2.server;

import java.util.UUID;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import dev.buildprintae2.BuildPrintAe2Config;

/**
 * Holds the process-wide {@link CraftingSessionManager} and wires it to NeoForge lifecycle events.
 *
 * <p>The manager revalidates crafting work every five server ticks, cancels everything on logout, server stop and
 * when the server administrator disables {@code autocraftMissingBlocks}.
 */
public final class CraftingSessions {
    private static final int TICK_INTERVAL = 5;

    private static volatile CraftingSessionManager manager;

    private static final CraftingHook HOOK = new CraftingHook() {
        @Override
        public long pendingAmount(UUID playerId, String itemId) {
            return CraftingSessions.pendingAmount(playerId, itemId);
        }

        @Override
        public void requestAutomaticCraft(Player player, WirelessConnection connection, Item item, String itemId,
                long amount) {
            CraftingSessions.requestAutomaticCraft(player, connection, item, itemId, amount);
        }
    };

    private CraftingSessions() {
    }

    /** Creates the production manager and exposes it to the rest of the mod. Called once from the mod constructor. */
    public static synchronized CraftingSessionManager install() {
        if (manager == null) {
            manager = new CraftingSessionManager(new Ae2TerminalFinder(), BuildPrintAe2Config::serverAutocraftMissingBlocks);
        }
        return manager;
    }

    /** The installed manager, or {@code null} before {@link #install()} runs. */
    public static CraftingSessionManager manager() {
        return manager;
    }

    /** The production hook the restock path uses to consult and enqueue crafting work. */
    static CraftingHook hook() {
        return HOOK;
    }

    static long pendingAmount(UUID playerId, String itemId) {
        CraftingSessionManager current = manager;
        return current == null ? 0 : current.pendingAmount(playerId, itemId);
    }

    static void requestAutomaticCraft(Player player, WirelessConnection connection, Item item, String itemId,
            long amount) {
        CraftingSessionManager current = manager;
        if (current != null) {
            current.requestAutomaticCraft(player, connection, item, itemId, amount);
        }
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        CraftingSessionManager current = manager;
        if (current == null) {
            return;
        }
        long gameTime = event.getServer().overworld().getGameTime();
        if (gameTime % TICK_INTERVAL != 0) {
            return;
        }
        current.tick(gameTime, event.getServer().getPlayerList()::getPlayer);
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CraftingSessionManager current = manager;
        if (current != null) {
            current.onPlayerLoggedOut(event.getEntity().getUUID());
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        CraftingSessionManager current = manager;
        if (current != null) {
            current.onServerStopping();
        }
    }
}
