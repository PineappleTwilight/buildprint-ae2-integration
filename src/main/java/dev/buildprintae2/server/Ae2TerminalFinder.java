package dev.buildprintae2.server;

import java.util.Optional;

import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.IGridNode;
import appeng.api.storage.MEStorage;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.me.helpers.PlayerSource;
import appeng.menu.locator.MenuLocators;
import appeng.util.SearchInventoryEvent;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Locates a functioning AE2 wireless terminal using AE2's own inventory and menu-host rules. */
final class Ae2TerminalFinder implements TerminalFinder {
    @Override
    public Optional<WirelessConnection> find(Player player) {
        for (ItemStack stack : SearchInventoryEvent.getItems(player)) {
            if (stack.isEmpty() || !(stack.getItem() instanceof WirelessTerminalItem terminal)) {
                continue;
            }

            WirelessTerminalMenuHost<?> host = new WirelessTerminalMenuHost<>(
                    terminal,
                    player,
                    MenuLocators.forStack(stack),
                    (ignoredPlayer, ignoredSubMenu) -> {
                    });
            if (host.getLinkStatus().connected()) {
                return Optional.of(new Ae2WirelessConnection(host));
            }
        }
        return Optional.empty();
    }

    private static final class Ae2WirelessConnection implements WirelessConnection {
        private final WirelessTerminalMenuHost<?> host;
        private final IActionSource actionSource;

        private Ae2WirelessConnection(WirelessTerminalMenuHost<?> host) {
            this.host = host;
            this.actionSource = new PlayerSource(host.getPlayer(), host);
        }

        @Override
        public IEnergySource energy() {
            return host;
        }

        @Override
        public MEStorage inventory() {
            return host.getInventory();
        }

        @Override
        public IActionSource actionSource() {
            return actionSource;
        }

        @Override
        public IGridNode actionableNode() {
            return host.getActionableNode();
        }
    }
}
