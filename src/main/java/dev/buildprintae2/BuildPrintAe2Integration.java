package dev.buildprintae2;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

import dev.buildprintae2.server.RestockRequestHandler;

@Mod(BuildPrintAe2Integration.MOD_ID)
public final class BuildPrintAe2Integration {
    public static final String MOD_ID = "buildprint_ae2";

    public BuildPrintAe2Integration(IEventBus modBus) {
        modBus.addListener(RestockRequestHandler::register);
        NeoForge.EVENT_BUS.addListener(RestockRequestHandler::onPlayerLoggedOut);
    }
}
