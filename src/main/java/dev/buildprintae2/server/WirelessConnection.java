package dev.buildprintae2.server;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.MEStorage;

/** The AE2 services needed to perform player-authorized withdrawals and craft through the grid. */
interface WirelessConnection {
    IEnergySource energy();

    MEStorage inventory();

    IActionSource actionSource();

    /** The grid node representing the wireless terminal link, or {@code null} while disconnected. */
    IGridNode actionableNode();

    default IGrid grid() {
        IGridNode node = actionableNode();
        return node != null ? node.getGrid() : null;
    }
}
