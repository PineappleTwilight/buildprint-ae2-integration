package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.buildprintae2.BuildPrintAe2Config;
import dev.buildprintae2.network.CraftQueueTarget;

class CraftingRequestHandlerTest {
    @AfterEach
    void restoreDefault() {
        CraftingRequestHandler.autocraftEnabled = BuildPrintAe2Config::serverAutocraftMissingBlocks;
        CraftingRequestHandler.onServerStopping(null);
    }

    @Test
    void disabledSettingNotifiesThePlayer() {
        CraftingRequestHandler.autocraftEnabled = () -> false;
        ServerPlayer player = mock(ServerPlayer.class);
        ServerLevel level = mock(ServerLevel.class);
        when(player.level()).thenReturn(level);
        when(level.getGameTime()).thenReturn(0L);

        CraftingRequestHandler.handle(player, List.of(new CraftQueueTarget("minecraft:stone", 1)));

        verify(player).sendSystemMessage(argThat(
                component -> component.getString().toLowerCase().contains("disabled")));
    }

    @Test
    void spectatorRequestDoesNotReadTheLevelOrConsumeTheRequestWindow() {
        CraftingRequestHandler.autocraftEnabled = () -> false;
        UUID playerId = UUID.randomUUID();
        ServerPlayer player = mock(ServerPlayer.class);
        ServerLevel level = mock(ServerLevel.class);
        when(player.getUUID()).thenReturn(playerId);
        when(player.level()).thenReturn(level);
        when(level.getGameTime()).thenReturn(0L);
        when(player.isSpectator()).thenReturn(true);

        CraftingRequestHandler.handle(player, List.of(new CraftQueueTarget("minecraft:stone", 1)));

        verify(player, never()).level();
        verify(player, never()).sendSystemMessage(any());

        when(player.isSpectator()).thenReturn(false);
        CraftingRequestHandler.handle(player, List.of(new CraftQueueTarget("minecraft:stone", 1)));

        verify(player).sendSystemMessage(argThat(
                component -> component.getString().toLowerCase().contains("disabled")));
    }

    @Test
    void serverStopClearsTheManualRequestLimiter() {
        UUID playerId = UUID.randomUUID();
        assertThat(CraftingRequestHandler.REQUEST_LIMITER.tryAccept(playerId, 100)).isTrue();

        CraftingRequestHandler.onServerStopping(null);

        assertThat(CraftingRequestHandler.REQUEST_LIMITER.tryAccept(playerId, 100)).isTrue();
    }
}
