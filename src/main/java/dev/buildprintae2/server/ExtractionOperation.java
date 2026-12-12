package dev.buildprintae2.server;

import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;

@FunctionalInterface
interface ExtractionOperation {
    long extract(IEnergySource energy, MEStorage storage, AEKey key, long amount, IActionSource source);
}
