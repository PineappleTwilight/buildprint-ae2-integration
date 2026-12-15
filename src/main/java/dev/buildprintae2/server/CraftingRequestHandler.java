package dev.buildprintae2.server;

import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import dev.buildprintae2.BuildPrintAe2Config;
import dev.buildprintae2.network.CraftQueueTarget;
import dev.buildprintae2.network.QueueCraftingRequestPayload;

/** Registers and handles the server-bound manual crafting queue channel on the server thread. */
public final class CraftingRequestHandler {
    private static final int MINIMUM_REQUEST_INTERVAL_TICKS = 5;

    static final RequestRateLimiter REQUEST_LIMITER =
            new RequestRateLimiter(MINIMUM_REQUEST_INTERVAL_TICKS);
    static BooleanSupplier autocraftEnabled = BuildPrintAe2Config::serverAutocraftMissingBlocks;

    private CraftingRequestHandler() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
                QueueCraftingRequestPayload.TYPE,
                QueueCraftingRequestPayload.STREAM_CODEC,
                CraftingRequestHandler::handle);
    }

    private static void handle(QueueCraftingRequestPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            handle(player, payload.targets());
        }
    }

    static void handle(ServerPlayer player, List<CraftQueueTarget> targets) {
        if (player.isSpectator()) {
            return;
        }

        long gameTime = player.level().getGameTime();
        if (!REQUEST_LIMITER.tryAccept(player.getUUID(), gameTime)) {
            return;
        }

        if (!autocraftEnabled.getAsBoolean()) {
            player.sendSystemMessage(Component.literal("Autocrafting is disabled by the server"));
            return;
        }
        CraftingSessionManager manager = CraftingSessions.manager();
        if (manager == null) {
            player.sendSystemMessage(Component.literal("Autocrafting is unavailable on this server"));
            return;
        }

        CraftingSessionManager.ManualQueueResult result = manager.requestManualCraft(player, targets);
        if (result.rejected() > 0) {
            player.sendSystemMessage(Component.literal(
                    "Queued " + result.queued() + " crafting request(s); "
                            + result.alreadyAvailable() + " already available, "
                            + result.unsupported() + " unsupported, "
                            + result.overflow() + " over the queue limit"));
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        REQUEST_LIMITER.remove(event.getEntity().getUUID());
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        REQUEST_LIMITER.clear();
    }
}
