package org.esupportail.esupsignature.dssclient.ws;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.esupportail.esupsignature.dssclient.dto.DssClientHelloMessage;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class DssClientWebSocketHandler extends TextWebSocketHandler {

    private static final Logger logger = LoggerFactory.getLogger(DssClientWebSocketHandler.class);
    private static final int MAX_TEXT_MESSAGE_SIZE = 2 * 1024 * 1024;
    private static final Duration HELLO_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration FAILED_HELLO_WINDOW = Duration.ofMinutes(5);
    private static final int MAX_FAILED_HELLOS_PER_WINDOW = 20;

    private final ObjectMapper objectMapper;
    private final DssClientDeviceService deviceService;
    private final DssClientConnectionRegistry connectionRegistry;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "dss-client-ws-timeout");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, FailedHelloCounter> failedHelloCounters = new ConcurrentHashMap<>();

    public DssClientWebSocketHandler(ObjectMapper objectMapper, DssClientDeviceService deviceService, DssClientConnectionRegistry connectionRegistry) {
        this.objectMapper = objectMapper;
        this.deviceService = deviceService;
        this.connectionRegistry = connectionRegistry;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
		session.setTextMessageSizeLimit(MAX_TEXT_MESSAGE_SIZE);
        ScheduledFuture<?> timeout = scheduler.schedule(() -> {
            if (session.isOpen() && session.getAttributes().get("deviceId") == null) {
                try {
                    session.close(CloseStatus.POLICY_VIOLATION);
                } catch (IOException ignored) {
                }
            }
        }, HELLO_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        session.getAttributes().put("helloTimeout", timeout);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        if (message.getPayloadLength() > MAX_TEXT_MESSAGE_SIZE) {
            session.close(CloseStatus.TOO_BIG_TO_PROCESS);
            return;
        }
        JsonNode json;
        try {
            json = objectMapper.readTree(message.getPayload());
        } catch (JsonProcessingException e) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        String type = json.path("type").asText();
        if (session.getAttributes().get("deviceId") == null) {
            if (!"hello".equals(type)) {
                session.close(CloseStatus.POLICY_VIOLATION);
                return;
            }
            handleHello(session, message.getPayload());
            return;
        }
        String deviceId = (String) session.getAttributes().get("deviceId");
        if ("heartbeat".equals(type)) {
            deviceService.touchDevice(deviceId);
            return;
        }
        if ("sign_progress".equals(type)) {
            connectionRegistry.updateSignatureProgress(deviceId, json);
            return;
        }
		if ("session_expired".equals(type)) {
			connectionRegistry.completeResponse(deviceId, json);
			connectionRegistry.finishSignatureProgress(deviceId, json.path("correlationId").asText(null));
			return;
		}
        if ("certificate_response".equals(type) || "sign_response".equals(type) || "user_cancel".equals(type) || "error".equals(type)) {
            connectionRegistry.completeResponse(deviceId, json);
            if ("sign_response".equals(type) || "user_cancel".equals(type) || "error".equals(type)) {
                connectionRegistry.finishSignatureProgress(deviceId, json.path("correlationId").asText(null));
            }
        }
    }

    private void handleHello(WebSocketSession session, String payload) throws IOException {
        if (isRateLimited(session)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        DssClientHelloMessage hello = objectMapper.readValue(payload, DssClientHelloMessage.class);
        DssClientDeviceService.AuthenticatedDevice device = deviceService.authenticateHello(hello).orElse(null);
        if (device == null) {
            if (deviceService.authenticateRevokedHello(hello)) {
                logger.debug("DSS client association already revoked for device {}", abbreviate(hello.getDeviceId()));
                sendAndClose(session, "device_revoked");
                return;
            }
            if (deviceService.authenticatePendingHello(hello)) {
                logger.debug("DSS client association pending approval for device {}", abbreviate(hello.getDeviceId()));
                sendAndClose(session, "association_pending");
                return;
            }
            recordFailedHello(session);
            logger.debug("DSS client hello rejected for device {}", abbreviate(hello.getDeviceId()));
            sendAndClose(session, "authentication_failed");
            return;
        }
        resetFailedHello(session);
        cancelHelloTimeout(session);
        String userEppn = device.userEppn();
        session.getAttributes().put("deviceId", device.deviceId());
        session.getAttributes().put("userEppn", userEppn);
        connectionRegistry.register(userEppn, device.deviceId(), session);
        deviceService.touchDevice(device.deviceId());
        session.sendMessage(new TextMessage(objectMapper.writeValueAsString(Map.of("type", "authenticated"))));
        logger.debug("DSS client connected for user {} device {}", userEppn, device.deviceId());
    }

    private String abbreviate(String deviceId) {
        if (deviceId == null || deviceId.length() <= 8) {
            return deviceId;
        }
        return deviceId.substring(0, 8) + "...";
    }

    private void sendAndClose(WebSocketSession session, String type) throws IOException {
        // An invalid hello can be caused by a pending association, clock drift or a
        // forged request. It must never make the local client erase its credential.
        session.sendMessage(new TextMessage(objectMapper.writeValueAsString(Map.of("type", type))));
        session.close(CloseStatus.POLICY_VIOLATION);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cancelHelloTimeout(session);
        connectionRegistry.unregister(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        logger.debug("DSS client WebSocket transport error: {}", exception.getMessage());
        cancelHelloTimeout(session);
        connectionRegistry.unregister(session);
    }

    @PreDestroy
    public void destroy() {
        scheduler.shutdownNow();
    }

    private void cancelHelloTimeout(WebSocketSession session) {
        Object timeout = session.getAttributes().remove("helloTimeout");
        if (timeout instanceof ScheduledFuture<?> scheduledFuture) {
            scheduledFuture.cancel(false);
        }
    }

    private boolean isRateLimited(WebSocketSession session) {
        FailedHelloCounter counter = failedHelloCounters.get(remoteKey(session));
        if (counter == null || counter.isExpired()) {
            return false;
        }
        return counter.count().get() >= MAX_FAILED_HELLOS_PER_WINDOW;
    }

    private void recordFailedHello(WebSocketSession session) {
        String key = remoteKey(session);
        failedHelloCounters.compute(key, (ignored, counter) -> {
            if (counter == null || counter.isExpired()) {
                counter = new FailedHelloCounter(Instant.now().plus(FAILED_HELLO_WINDOW));
            }
            counter.count().incrementAndGet();
            return counter;
        });
    }

    private void resetFailedHello(WebSocketSession session) {
        failedHelloCounters.remove(remoteKey(session));
    }

    private String remoteKey(WebSocketSession session) {
        InetSocketAddress remoteAddress = session.getRemoteAddress();
        if (remoteAddress == null || remoteAddress.getAddress() == null) {
            return "unknown";
        }
        return remoteAddress.getAddress().getHostAddress();
    }

    private record FailedHelloCounter(Instant expiresAt, AtomicInteger count) {
        private FailedHelloCounter(Instant expiresAt) {
            this(expiresAt, new AtomicInteger());
        }

        private boolean isExpired() {
            return expiresAt.isBefore(Instant.now());
        }
    }
}
