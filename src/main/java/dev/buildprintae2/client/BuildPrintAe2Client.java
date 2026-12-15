package dev.buildprintae2.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

import dev.buildprintae2.BuildPrintAe2Integration;

@Mod(value = BuildPrintAe2Integration.MOD_ID, dist = Dist.CLIENT)
public final class BuildPrintAe2Client {
    public BuildPrintAe2Client() {
        if (ModList.get().isLoaded("buildprint")) {
            NeoForge.EVENT_BUS.addListener(BuildPrintRestockController::onClientTick);
            NeoForge.EVENT_BUS.addListener(PrinterAutoBreakController::onClientTick);
        }
    }
}
