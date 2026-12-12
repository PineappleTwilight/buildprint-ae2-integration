package dev.buildprintae2.gametest;

import java.util.List;

import appeng.api.config.Actionable;
import appeng.api.features.GridLinkables;
import appeng.api.stacks.AEItemKey;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.me.helpers.BaseActionSource;
import appeng.server.testplots.TestPlot;
import appeng.server.testplots.TestPlotClass;
import appeng.server.testworld.PlotBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import dev.buildprintae2.restock.RestockTarget;
import dev.buildprintae2.server.WirelessRestockService;

/** Runtime coverage for the real AE2 wireless-terminal and powered-extraction path. */
@TestPlotClass
public final class WirelessRestockPlots {
    private static final BlockPos CABLE = BlockPos.ZERO;
    private static final BlockPos WIRELESS_ACCESS_POINT = CABLE.above();

    private WirelessRestockPlots() {
    }

    @TestPlot("buildprint_ae2_wireless_restock")
    public static void wirelessRestock(PlotBuilder plot) {
        plot.creativeEnergyCell(CABLE.below());
        plot.cable(CABLE);
        plot.block(CABLE.east(), AEBlocks.CONTROLLER);
        plot.storageDrive(CABLE.west());
        plot.blockState(WIRELESS_ACCESS_POINT, AEBlocks.WIRELESS_ACCESS_POINT.block()
                .defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        plot.afterGridInitAt(CABLE, (grid, gridNode) -> grid.getStorageService().getInventory().insert(
                AEItemKey.of(Items.STONE), 128, Actionable.MODULATE, new BaseActionSource()));

        plot.test(helper -> helper.succeedWhen(() -> {
            helper.assertGridOnline(CABLE);

            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.moveTo(Vec3.atCenterOf(helper.absolutePos(CABLE)), 0.0F, 0.0F);

            ItemStack terminal = AEItems.WIRELESS_TERMINAL.stack();
            AEItems.WIRELESS_TERMINAL.get().injectAEPower(terminal, Double.MAX_VALUE, Actionable.MODULATE);
            GridLinkables.get(AEItems.WIRELESS_TERMINAL).link(
                    terminal,
                    GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(WIRELESS_ACCESS_POINT)));
            player.getInventory().setItem(0, terminal);

            double powerBefore = AEItems.WIRELESS_TERMINAL.get().getAECurrentPower(terminal);
            WirelessRestockService service = new WirelessRestockService();
            List<RestockTarget> request = List.of(new RestockTarget("minecraft:stone", 64));
            int extracted = service.restock(player, request);

            assertEquals(64, extracted, "items moved to the player");
            assertEquals(64, player.getInventory().countItem(Items.STONE), "player inventory count");
            assertEquals(64L, networkCount(helper), "ME stock after extraction");
            double powerAfter = AEItems.WIRELESS_TERMINAL.get().getAECurrentPower(terminal);
            if (powerAfter >= powerBefore) {
                throw new GameTestAssertException("Wireless extraction did not consume terminal power");
            }

            int duplicateExtraction = service.restock(player, request);
            assertEquals(0, duplicateExtraction, "duplicate request extraction count");
            assertEquals(64, player.getInventory().countItem(Items.STONE), "player count after duplicate request");
            assertEquals(64L, networkCount(helper), "ME stock after duplicate request");
        }));
    }

    private static long networkCount(appeng.server.testworld.PlotTestHelper helper) {
        return helper.getGrid(CABLE).getStorageService().getInventory()
                .getAvailableStacks().get(AEItemKey.of(Items.STONE));
    }

    private static void assertEquals(long expected, long actual, String description) {
        if (expected != actual) {
            throw new GameTestAssertException(
                    "Expected " + description + " to be " + expected + ", but was " + actual);
        }
    }
}
