package org.esupportail.esupsignature.dssclient.ws;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DssClientWebSocketSenderTest {
    private final DssClientWebSocketSender sender = new DssClientWebSocketSender();

    @AfterEach
    void cleanup() {
        sender.destroy();
    }

    @Test
    void executorQueueWaitingCountsAgainstSendDeadline() throws Exception {
        CountDownLatch entered = new CountDownLatch(8);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService callers = Executors.newFixedThreadPool(8);
        java.util.List<Future<?>> running = new java.util.ArrayList<>();
        WebSocketSession queued = mock(WebSocketSession.class);
        try {
            for (int index = 0; index < 8; index++) {
                WebSocketSession socket = mock(WebSocketSession.class);
                doAnswer(invocation -> { entered.countDown(); release.await(); return null; })
                        .when(socket).sendMessage(any());
                running.add(callers.submit(() -> {
                    sender.send(socket, new TextMessage("running"), Duration.ofSeconds(5));
                    return null;
                }));
            }
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> sender.send(queued, new TextMessage("queued"), Duration.ofMillis(30)))
                    .isInstanceOf(IOException.class);
            release.countDown();
            for (Future<?> runningSend : running) {
                runningSend.get(2, TimeUnit.SECONDS);
            }
            sender.send(mock(WebSocketSession.class), new TextMessage("barrier"), Duration.ofSeconds(1));
            verify(queued, never()).sendMessage(any());
        } finally {
            release.countDown();
            callers.shutdownNow();
        }
    }

    @Test
    void blockedWriteAndSerializationWaitExpireWithoutSendingQueuedCommand() throws Exception {
        WebSocketSession socket = mock(WebSocketSession.class);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService caller = Executors.newSingleThreadExecutor();
        doAnswer(invocation -> {
            entered.countDown();
            // Model a native transport which ignores interruption until it is released.
            boolean released = false;
            while (!released) {
                try {
                    released = release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
            return null;
        }).when(socket).sendMessage(any());
        try {
            Future<?> first = caller.submit(() -> assertThatThrownBy(() -> sender.send(socket,
                    new TextMessage("first"), Duration.ofMillis(500))).isInstanceOf(IOException.class));
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> sender.send(socket, new TextMessage("queued"), Duration.ofMillis(30)))
                    .isInstanceOf(IOException.class);
            first.get(2, TimeUnit.SECONDS);
            assertThatThrownBy(() -> sender.send(socket, new TextMessage("late"), Duration.ofSeconds(1)))
                    .isInstanceOf(IOException.class);
            release.countDown();
            verify(socket, times(1)).sendMessage(any());
            verify(socket, timeout(1000).atLeastOnce()).close(any());
        } finally {
            release.countDown();
            caller.shutdownNow();
        }
    }

    @Test
    void blockedCloseDoesNotBlockSendTimeout() throws Exception {
        WebSocketSession socket = mock(WebSocketSession.class);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> { release.await(); return null; }).when(socket).sendMessage(any());
        doAnswer(invocation -> {
            try {
                release.await();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            return null;
        }).when(socket).close(any());
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(2), () ->
                    assertThatThrownBy(() -> sender.send(socket, new TextMessage("blocked"), Duration.ofMillis(30)))
                            .isInstanceOf(IOException.class));
        } finally {
            release.countDown();
        }
    }

}
