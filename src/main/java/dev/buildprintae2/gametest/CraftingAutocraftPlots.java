package dev.buildprintae2.gametest;

import com.mojang.authlib.GameProfile;

import java.util.List;
import java.util.UUID;

import appeng.api.config.Actionable;
import appeng.api.features.GridLinkables;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.me.helpers.BaseActionSource;
import appeng.server.testplots.CraftingPatternHelper;
import appeng.server.testplots.TestPlotCollection;
import appeng.server.testplots.TestPlotClass;
import appeng.server.testplots.TestPlotGenerator;
import appeng.server.testworld.PlotBuilder;
import appeng.server.testworld.PlotTestHelper;
import appeng.server.testworld.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

import dev.buildprintae2.BuildPrintAe2Config;
import dev.buildprintae2.restock.RestockTarget;
import dev.buildprintae2.server.CraftingSessionManager;
import dev.buildprintae2.server.CraftingSessions;
import dev.buildprintae2.server.WirelessRestockService;

/**
 * Runtime coverage for AE2 planning, CPU submission, crafted-output delivery, disabled mode and failed
 * planning through the real grid and a real wireless terminal.
 */
@TestPlotClass
public final class CraftingAutocraftPlots {
    private static final BlockPos CABLE = BlockPos.ZERO;
    private static final BlockPos ACCESS_POINT = CABLE.above();
    private static final BlockPos DRIVE = CABLE.east();
    private static final BlockPos CPU = CABLE.west();
    private static final BlockPos PATTERN_PROVIDER = CABLE.north();
    private static final BlockPos ASSEMBLER = PATTERN_PROVIDER.north();
    private static final BlockPos ENERGY = CABLE.below();
    private static final BlockPos CONTROLLER = CABLE.south();
    private static final String PLANKS = "minecraft:oak_planks";

    private CraftingAutocraftPlots() {
    }

    @TestPlotGenerator
    public static void plots(TestPlotCollection collection) {
        collection.add(id("autocraft_missing_block"), CraftingAutocraftPlots::autocraftLifecycle);
    }

    private static void autocraftLifecycle(PlotBuilder plot) {
        baseGrid(plot);
        plot.afterGridInitAt(CABLE, (grid, node) -> installPlankPattern(grid, node.getLevel()));

        Test test = plot.test(helper -> {
            ServerPlayer player = player(helper);
            CraftingSessionManager manager = manager(helper);
            long[] time = { helper.getLevel().getGameTime() };

            helper.startSequence()
                    // Disabled: nothing is queued, even though a pattern exists.
                    .thenExecute(() -> {
                        BuildPrintAe2Config.setServerAutocraftMissingBlocks(false);
                        restock(player, Items.OAK_PLANKS, 4);
                        helper.check(manager.pendingAmount(player.getUUID(), PLANKS) == 0,
                                "disabled autocrafting queued work");
                    })
                    .thenExecuteFor(20, () -> manager.tick(time[0] += 1, id -> player))
                    .thenExecute(() -> helper.assertNetworkContainsNot(CABLE, Items.OAK_PLANKS))
                    // Enabled but ingredients are missing: planning fails and cools down.
                    .thenExecute(() -> {
                        BuildPrintAe2Config.setServerAutocraftMissingBlocks(true);
                        restock(player, Items.OAK_PLANKS, 4);
                        helper.check(manager.pendingAmount(player.getUUID(), PLANKS) > 0,
                                "restock did not queue crafting work");
                    })
                    .thenWaitUntil(() -> {
                        manager.tick(time[0] += 5, id -> player);
                        helper.check(manager.pendingAmount(player.getUUID(), PLANKS) == 0,
                                "failed planning stayed pending");
                    })
                    .thenExecute(() -> helper.assertNetworkContainsNot(CABLE, Items.OAK_PLANKS))
                    // Supply the ingredient while the cooldown runs, then request again.
                    .thenExecute(() -> helper.getGrid(CABLE).getStorageService().getInventory().insert(
                            AEItemKey.of(Items.OAK_LOG), 64, Actionable.MODULATE, new BaseActionSource()))
                    .thenExecuteFor(210, () -> manager.tick(time[0] += 1, id -> player))
                    .thenExecute(() -> restock(player, Items.OAK_PLANKS, 4))
                    .thenWaitUntil(() -> {
                        manager.tick(time[0] += 5, id -> player);
                        helper.check(networkCount(helper, Items.OAK_PLANKS) >= 4,
                                "crafted output did not reach ME storage");
                    })
                    // The ordinary wireless extraction path delivers the crafted output.
                    .thenExecute(() -> {
                        restock(player, Items.OAK_PLANKS, 4);
                        helper.check(player.getInventory().countItem(Items.OAK_PLANKS) == 4,
                                "crafted output did not reach the player");
                    })
                    // A repeated request must not start another job.
                    .thenExecute(() -> {
                        restock(player, Items.OAK_PLANKS, 4);
                        helper.check(player.getInventory().countItem(Items.OAK_PLANKS) == 4,
                                "a duplicate request changed the player count");
                        helper.check(networkCount(helper, Items.OAK_PLANKS) == 0,
                                "a duplicate request left extra stock in ME storage");
                    })
                    .thenExecute(() -> BuildPrintAe2Config.setServerAutocraftMissingBlocks(false))
                    .thenSucceed();
        });
        test.maxTicks(2000);
    }

    private static void baseGrid(PlotBuilder plot) {
        plot.creativeEnergyCell(ENERGY);
        plot.cable(CABLE);
        plot.block(CONTROLLER, AEBlocks.CONTROLLER);
        plot.drive(DRIVE).addItemCell64k();
        plot.block(CPU, AEBlocks.CRAFTING_STORAGE_1K);
        plot.blockState(ACCESS_POINT, AEBlocks.WIRELESS_ACCESS_POINT.block()
                .defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        plot.block(PATTERN_PROVIDER, AEBlocks.PATTERN_PROVIDER);
        plot.block(ASSEMBLER, AEBlocks.MOLECULAR_ASSEMBLER);
    }

    private static void installPlankPattern(IGrid grid, ServerLevel level) {
        ItemStack pattern = CraftingPatternHelper.encodeShapelessCraftingRecipe(
                level, new ItemStack(Items.OAK_LOG));
        for (PatternProviderBlockEntity provider : grid.getMachines(PatternProviderBlockEntity.class)) {
            provider.getLogic().getPatternInv().addItems(pattern);
        }
    }

    private static ServerPlayer player(PlotTestHelper helper) {
        ServerPlayer player = new FakePlayer(
                helper.getLevel(), new GameProfile(UUID.randomUUID(), "buildprint-autocraft"));
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(Vec3.atCenterOf(helper.absolutePos(CABLE)), 0.0F, 0.0F);

        ItemStack terminal = AEItems.WIRELESS_TERMINAL.stack();
        AEItems.WIRELESS_TERMINAL.get().injectAEPower(terminal, Double.MAX_VALUE, Actionable.MODULATE);
        GridLinkables.get(AEItems.WIRELESS_TERMINAL).link(
                terminal,
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(ACCESS_POINT)));
        player.getInventory().setItem(0, terminal);
        return player;
    }

    private static CraftingSessionManager manager(PlotTestHelper helper) {
        CraftingSessionManager manager = CraftingSessions.manager();
        if (manager == null) {
            throw new GameTestAssertException("Crafting session manager is not installed");
        }
        return manager;
    }

    private static void restock(ServerPlayer player, Item item, int amount) {
        String itemId = BuiltInRegistries.ITEM.getKey(item).toString();
        new WirelessRestockService().restock(player, List.of(new RestockTarget(itemId, amount)));
    }

    private static long networkCount(PlotTestHelper helper, Item item) {
        return helper.getGrid(CABLE).getStorageService().getInventory()
                .getAvailableStacks().get(AEItemKey.of(item));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("buildprint_ae2", path);
    }
}
