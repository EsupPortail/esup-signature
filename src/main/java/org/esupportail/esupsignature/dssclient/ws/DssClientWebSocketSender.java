package org.esupportail.esupsignature.dssclient.ws;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;

/** Bounds caller waiting, including queueing and serialization of transport writes. */
public class DssClientWebSocketSender {
    private final Map<WebSocketSession, State> states = new WeakHashMap<>();
    private final ThreadPoolExecutor writes = executor(8, "dss-client-ws-send");
    private final ThreadPoolExecutor closes = executor(2, "dss-client-ws-close");

    private static ThreadPoolExecutor executor(int threads, String name) {
        return new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(64), runnable -> {
                    Thread thread = new Thread(runnable, name);
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    public void send(WebSocketSession session, TextMessage message, Duration timeout) throws IOException {
        long deadline = System.nanoTime() + timeout.toNanos();
        State state;
        synchronized (states) {
            state = states.computeIfAbsent(session, ignored -> new State());
        }
        if (state.lock.isHeldByCurrentThread() && !state.failed) {
            session.sendMessage(message);
            return;
        }
        Future<?> write = null;
        try {
            if (state.failed || timeout.isNegative() || timeout.isZero()) {
                throw new TimeoutException("WebSocket send unavailable or expired");
            }
            write = writes.submit(() -> {
                boolean locked = false;
                try {
                    locked = state.lock.tryLock(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                    if (!locked || state.failed || System.nanoTime() >= deadline || Thread.currentThread().isInterrupted()) {
                        throw new IOException("WebSocket send expired");
                    }
                    session.sendMessage(message);
                    return null;
                } finally {
                    if (locked) {
                        state.lock.unlock();
                    }
                }
            });
            write.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            state.failed = true;
            throw new IOException("WebSocket send interrupted", exception);
        } catch (ExecutionException | TimeoutException | RejectedExecutionException exception) {
            state.failed = true;
            throw new IOException("WebSocket send failed or timed out", exception);
        } finally {
            if (state.failed) {
                if (write != null) {
                    write.cancel(true);
                    writes.remove((Runnable) write);
                }
                close(session);
            }
        }
    }

    public void close(WebSocketSession session) {
        close(session, CloseStatus.SESSION_NOT_RELIABLE);
    }

    public void close(WebSocketSession session, CloseStatus status) {
        synchronized (states) {
            states.computeIfAbsent(session, ignored -> new State()).failed = true;
        }
        try {
            closes.execute(() -> {
                try {
                    session.close(status);
                } catch (IOException ignored) {
                }
            });
        } catch (RejectedExecutionException ignored) {
            // A blocked transport must never block the caller or create unbounded threads.
        }
    }

    public boolean isUsable(WebSocketSession session) {
        synchronized (states) {
            State state = states.get(session);
            return (state == null || !state.failed) && session.isOpen();
        }
    }

    public void destroy() {
        writes.shutdownNow();
        closes.shutdownNow();
    }

    private static class State {
        private final ReentrantLock lock = new ReentrantLock(true);
        private volatile boolean failed;
    }
}
