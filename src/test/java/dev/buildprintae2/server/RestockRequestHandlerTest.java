package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RestockRequestHandlerTest {
    @AfterEach
    void clearRateLimitState() {
        RestockRequestHandler.onServerStopping(null);
    }

    @Test
    void spectatorRequestDoesNotReadTheLevelOrConsumeTheRequestWindow() {
        UUID playerId = UUID.randomUUID();
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(playerId);
        when(player.isSpectator()).thenReturn(true);

        RestockRequestHandler.handle(player, List.of());

        verify(player, never()).level();
        assertThat(RestockRequestHandler.REQUEST_LIMITER.tryAccept(playerId, 0)).isTrue();
    }

    @Test
    void serverStopClearsRequestAndErrorLogLimiters() {
        UUID playerId = UUID.randomUUID();
        assertThat(RestockRequestHandler.REQUEST_LIMITER.tryAccept(playerId, 100)).isTrue();
        assertThat(RestockRequestHandler.ERROR_LOG_LIMITER.tryAccept(playerId, 100)).isTrue();

        RestockRequestHandler.onServerStopping(null);

        assertThat(RestockRequestHandler.REQUEST_LIMITER.tryAccept(playerId, 100)).isTrue();
        assertThat(RestockRequestHandler.ERROR_LOG_LIMITER.tryAccept(playerId, 100)).isTrue();
    }
}
