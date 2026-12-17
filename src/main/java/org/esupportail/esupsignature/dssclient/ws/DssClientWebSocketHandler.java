package org.esupportail.esupsignature.dssclient.ws;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.JsonFactory;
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
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.*;

@Component
public class DssClientWebSocketHandler extends TextWebSocketHandler {

    private static final Logger logger = LoggerFactory.getLogger(DssClientWebSocketHandler.class);
    private static final int MAX_TEXT_MESSAGE_SIZE = 2 * 1024 * 1024;
    private static final Duration HELLO_TIMEOUT = Duration.ofSeconds(15);
    private Duration authenticationTimeout = Duration.ofSeconds(10);
    private Duration helloResponseTimeout = HELLO_TIMEOUT;
    private final DssClientWebSocketSender sender = new DssClientWebSocketSender();
    private final ThreadPoolExecutor authenticationExecutor = new ThreadPoolExecutor(4, 4, 0,
            TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(32), runnable -> {
                Thread thread = new Thread(runnable, "dss-client-ws-authentication");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());
    private static final int MAX_HELLO_MESSAGE_SIZE = 4096;

    private final ObjectMapper objectMapper;
    private final ObjectMapper protocolObjectMapper = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());
    private final DssClientDeviceService deviceService;
    private final DssClientConnectionRegistry connectionRegistry;
    private final ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1, runnable -> {
        Thread thread = new Thread(runnable, "dss-client-ws-timeout");
        thread.setDaemon(true);
        return thread;
    });

    public DssClientWebSocketHandler(ObjectMapper objectMapper, DssClientDeviceService deviceService, DssClientConnectionRegistry connectionRegistry) {
        scheduler.setRemoveOnCancelPolicy(true);
        this.objectMapper = objectMapper;
        this.deviceService = deviceService;
        this.connectionRegistry = connectionRegistry;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
		session.setTextMessageSizeLimit(MAX_HELLO_MESSAGE_SIZE);
        ScheduledFuture<?> timeout = scheduler.schedule(() -> {
            if (session.isOpen() && session.getAttributes().get("deviceId") == null
                    && !Boolean.TRUE.equals(session.getAttributes().get("helloAttempted"))) {
                sender.close(session);
            }
        }, HELLO_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        session.getAttributes().put("helloTimeout", timeout);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        boolean unauthenticated = session.getAttributes().get("deviceId") == null;
        int payloadBytes = message.getPayload().getBytes(StandardCharsets.UTF_8).length;
        if (payloadBytes > MAX_TEXT_MESSAGE_SIZE
                || (unauthenticated && payloadBytes > MAX_HELLO_MESSAGE_SIZE)) {
            sender.close(session, CloseStatus.TOO_BIG_TO_PROCESS);
            return;
        }
        JsonNode json;
        try {
            json = protocolObjectMapper.readTree(message.getPayload());
        } catch (JsonProcessingException e) {
            sender.close(session, CloseStatus.BAD_DATA);
            return;
        }
        if (json == null || !json.isObject() || !json.path("type").isTextual()
                || (json.has("correlationId") && !json.path("correlationId").isTextual())
                || (json.has("sessionId") && !json.path("sessionId").isTextual())) {
            sender.close(session, CloseStatus.BAD_DATA);
            return;
        }
        String type = json.path("type").asText();
        if (session.getAttributes().get("deviceId") == null) {
            if (!"hello".equals(type)) {
                sender.close(session, CloseStatus.POLICY_VIOLATION);
                return;
            }
            handleHello(session, message.getPayload());
            return;
        }
        String deviceId = (String) session.getAttributes().get("deviceId");
        if ("protocol_capabilities_response".equals(type)) {
            connectionRegistry.acceptCapabilities(deviceId, json);
            return;
        }
        if ("session_result_ack".equals(type)) {
            connectionRegistry.acknowledgeResult(deviceId, json);
            return;
        }
        if ("heartbeat".equals(type)) {
            deviceService.touchDevice(deviceId);
            return;
        }
        if ("workflow_progress".equals(type)) {
            connectionRegistry.updateWorkflowPhase(deviceId, json);
            return;
        }
        if ("sign_progress".equals(type)) {
            connectionRegistry.updateSignatureProgress(deviceId, json);
            return;
        }
		if ("session_expired".equals(type)) {
			connectionRegistry.expireSession(deviceId, json);
			connectionRegistry.finishSignatureProgress(deviceId, json.path("correlationId").asText(null));
			return;
		}
        if ("error".equals(type) && "command.replay_conflict".equals(json.path("errorCode").asText())) {
            return;
        }
        if ("local_keystores_manage_response".equals(type) || "local_modes_response".equals(type) || "local_pkcs12_add_response".equals(type)
                || "local_pkcs12_add_cancel_ack".equals(type) || "certificate_response".equals(type) || "sign_response".equals(type) || "user_cancel".equals(type) || "error".equals(type)) {
            connectionRegistry.completeResponse(deviceId, json);
            if ("sign_response".equals(type) || "user_cancel".equals(type) || "error".equals(type)) {
                connectionRegistry.finishSignatureProgress(deviceId, json.path("correlationId").asText(null));
            }
        }
    }

    private void handleHello(WebSocketSession session, String payload) throws IOException {
        if (session.getAttributes().putIfAbsent("helloAttempted", Boolean.TRUE) != null) {
            sender.close(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        long deadline = System.nanoTime() + helloResponseTimeout.toNanos();
        cancelHelloTimeout(session);
        DssClientHelloMessage hello = objectMapper.readValue(payload, DssClientHelloMessage.class);
        Future<HelloAuthentication> authentication = null;
        HelloAuthentication result;
        try {
            authentication = authenticationExecutor.submit(() -> authenticateHello(hello));
            result = authentication.get(Math.min(authenticationTimeout.toNanos(),
                    Math.max(0, deadline - System.nanoTime())), TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            sender.close(session);
            return;
        } catch (TimeoutException | ExecutionException | RejectedExecutionException exception) {
            sendHelloResponse(session, "authentication_failed", deadline);
            sender.close(session, CloseStatus.POLICY_VIOLATION);
            return;
        } finally {
            if (authentication != null) {
                authentication.cancel(true);
                authenticationExecutor.remove((Runnable) authentication);
            }
        }
        if (result.device == null) {
            sendHelloResponse(session, result.type, deadline);
            sender.close(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        DssClientDeviceService.AuthenticatedDevice device = result.device;
        sendHelloResponse(session, "authenticated", deadline);
        session.setTextMessageSizeLimit(MAX_TEXT_MESSAGE_SIZE);
        String userEppn = device.userEppn();
        session.getAttributes().put("deviceId", device.deviceId());
        session.getAttributes().put("userEppn", userEppn);
        connectionRegistry.register(userEppn, device.deviceId(), session);
        connectionRegistry.negotiate(device.deviceId());
        deviceService.touchDevice(device.deviceId());
        logger.debug("DSS client connected for user {} device {}", userEppn, device.deviceId());
    }

    private HelloAuthentication authenticateHello(DssClientHelloMessage hello) {
        DssClientDeviceService.AuthenticatedDevice device = deviceService.authenticateHello(hello).orElse(null);
        if (device != null) {
            return new HelloAuthentication(device, "authenticated");
        }
        if (deviceService.authenticateRevokedHello(hello)) {
            return new HelloAuthentication(null, "device_revoked");
        }
        if (deviceService.authenticatePendingHello(hello)) {
            return new HelloAuthentication(null, "association_pending");
        }
        return new HelloAuthentication(null, "authentication_failed");
    }

    private void sendHelloResponse(WebSocketSession session, String type, long deadline) throws IOException {
        sender.send(session, new TextMessage(objectMapper.writeValueAsString(Map.of("type", type))),
                Duration.ofNanos(Math.max(0, deadline - System.nanoTime())));
    }

    private static class HelloAuthentication {
        private final DssClientDeviceService.AuthenticatedDevice device;
        private final String type;

        private HelloAuthentication(DssClientDeviceService.AuthenticatedDevice device, String type) {
            this.device = device;
            this.type = type;
        }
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
        authenticationExecutor.shutdownNow();
        sender.destroy();
    }

    private void cancelHelloTimeout(WebSocketSession session) {
        Object timeout = session.getAttributes().remove("helloTimeout");
        if (timeout instanceof ScheduledFuture<?> scheduledFuture) {
            scheduledFuture.cancel(false);
        }
    }

}
