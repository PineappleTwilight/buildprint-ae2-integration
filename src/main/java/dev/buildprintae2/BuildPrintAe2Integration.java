package dev.buildprintae2;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;

import dev.buildprintae2.server.CraftingRequestHandler;
import dev.buildprintae2.server.CraftingSessions;
import dev.buildprintae2.server.RestockRequestHandler;

@Mod(BuildPrintAe2Integration.MOD_ID)
public final class BuildPrintAe2Integration {
    public static final String MOD_ID = "buildprint_ae2";

    public BuildPrintAe2Integration(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, BuildPrintAe2Config.CLIENT_SPEC);
        container.registerConfig(ModConfig.Type.SERVER, BuildPrintAe2Config.SERVER_SPEC);
        CraftingSessions.install();
        modBus.addListener(RestockRequestHandler::register);
        modBus.addListener(CraftingRequestHandler::register);
        NeoForge.EVENT_BUS.addListener(RestockRequestHandler::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(CraftingRequestHandler::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(RestockRequestHandler::onServerStopping);
        NeoForge.EVENT_BUS.addListener(CraftingRequestHandler::onServerStopping);
        NeoForge.EVENT_BUS.addListener(CraftingSessions::onServerTick);
        NeoForge.EVENT_BUS.addListener(CraftingSessions::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(CraftingSessions::onServerStopping);
    }
}
