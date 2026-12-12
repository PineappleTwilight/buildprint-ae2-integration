package dev.buildprintae2.server;

import java.util.Optional;

import net.minecraft.world.entity.player.Player;

@FunctionalInterface
interface TerminalFinder {
    Optional<WirelessConnection> find(Player player);
}
