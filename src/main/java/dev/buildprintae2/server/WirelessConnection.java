package dev.buildprintae2.server;

import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.MEStorage;

/** The AE2 services needed to perform one player-authorized wireless withdrawal. */
interface WirelessConnection {
    IEnergySource energy();

    MEStorage inventory();

    IActionSource actionSource();
}
