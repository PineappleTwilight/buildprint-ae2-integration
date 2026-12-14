package dev.buildprintae2.server;

import com.google.common.collect.ImmutableSet;

import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.config.Actionable;

import net.minecraft.server.level.ServerPlayer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AE2 crafting requester backed by a player's current wireless terminal connection.
 *
 * <p>Crafted output is inserted into the ME grid storage with a normal player action source,
 * never into the player's inventory. The session owns this requester and cancels its jobs when
 * the player logs out, the server stops, the config is disabled, or the terminal disconnects.
 */
final class PlayerCraftingRequester implements ICraftingRequester, ICraftingSimulationRequester {
    private static final Logger LOGGER = LoggerFactory.getLogger(PlayerCraftingRequester.class);

    private final PlayerCraftingSession session;

    PlayerCraftingRequester(PlayerCraftingSession session) {
        this.session = session;
    }

    @Override
    public IGridNode getActionableNode() {
        WirelessConnection connection = session.connection();
        return connection == null ? null : connection.actionableNode();
    }

    @Override
    public IGridNode getGridNode() {
        return getActionableNode();
    }

    @Override
    public IActionSource getActionSource() {
        ServerPlayer player = session.player();
        return player != null
                ? IActionSource.ofPlayer(player, this)
                : IActionSource.ofMachine(this);
    }

    @Override
    public ImmutableSet<ICraftingLink> getRequestedJobs() {
        ImmutableSet.Builder<ICraftingLink> links = ImmutableSet.builder();
        for (PlayerCraftingSession.ActiveCraft job : session.activeJobs()) {
            if (job.link != null) {
                links.add(job.link);
            }
        }
        return links.build();
    }

    @Override
    public long insertCraftedItems(ICraftingLink link, AEKey key, long amount, Actionable mode) {
        WirelessConnection connection = session.connection();
        if (connection == null) {
            return 0;
        }
        try {
            long inserted = connection.inventory().insert(key, amount, mode, connection.actionSource());
            if (mode == Actionable.MODULATE && inserted > 0 && key instanceof AEItemKey itemKey) {
                session.manager().onCraftedItemsInserted(session, link, itemKey, inserted);
            }
            return inserted;
        } catch (RuntimeException exception) {
            LOGGER.warn("Failed to insert crafted items into ME storage for {}", session.playerId(), exception);
            return 0;
        }
    }

    @Override
    public void jobStateChange(ICraftingLink link) {
        session.manager().onJobStateChange(session, link);
    }
}
