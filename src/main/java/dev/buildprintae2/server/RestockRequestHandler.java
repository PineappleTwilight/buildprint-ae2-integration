package dev.buildprintae2.server;

import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.buildprintae2.BuildPrintAe2Config;
import dev.buildprintae2.network.RestockRequestPayload;
import dev.buildprintae2.restock.RestockTarget;

/** Registers and handles the server-bound restock channel on the server thread. */
public final class RestockRequestHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(RestockRequestHandler.class);
    private static final int ERROR_LOG_INTERVAL_TICKS = 200;

    private static final WirelessRestockService RESTOCK_SERVICE = new WirelessRestockService();
    static final RequestRateLimiter REQUEST_LIMITER = new RequestRateLimiter(
            BuildPrintAe2Config::serverMinimumRequestIntervalTicks);
    static final RequestRateLimiter ERROR_LOG_LIMITER = new RequestRateLimiter(ERROR_LOG_INTERVAL_TICKS);

    private RestockRequestHandler() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
                RestockRequestPayload.TYPE,
                RestockRequestPayload.STREAM_CODEC,
                RestockRequestHandler::handle);
    }

    private static void handle(RestockRequestPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        handle(player, payload.targets());
    }

    static void handle(ServerPlayer player, List<RestockTarget> targets) {
        if (player.isSpectator()) {
            return;
        }

        long gameTime = player.level().getGameTime();
        if (!REQUEST_LIMITER.tryAccept(player.getUUID(), gameTime)) {
            return;
        }

        try {
            RESTOCK_SERVICE.restock(player, targets);
        } catch (RuntimeException exception) {
            if (ERROR_LOG_LIMITER.tryAccept(player.getUUID(), gameTime)) {
                LOGGER.warn("Failed to restock {} from AE2", player.getGameProfile().getName(), exception);
            }
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        REQUEST_LIMITER.remove(event.getEntity().getUUID());
        ERROR_LOG_LIMITER.remove(event.getEntity().getUUID());
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        REQUEST_LIMITER.clear();
        ERROR_LOG_LIMITER.clear();
    }
}
