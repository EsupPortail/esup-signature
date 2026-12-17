package org.esupportail.esupsignature.dssclient.service;

import jakarta.annotation.PreDestroy;
import org.esupportail.esupsignature.dssclient.ws.DssClientWebSocketSender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import org.springframework.scheduling.annotation.Scheduled;
import java.util.concurrent.*;

@Service
public class DssClientConnectionRegistry {

    private final ObjectMapper objectMapper;
    private final DssClientWebSocketSender sender = new DssClientWebSocketSender();
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(30);
    private final Map<String, Map<String, WebSocketSession>> sessionsByUser = new ConcurrentHashMap<>();
    private final Map<String, DeviceSession> sessionsByDevice = new ConcurrentHashMap<>();
    private final Map<String, PendingResponse> pendingResponses = new ConcurrentHashMap<>();
    private final Map<String, SignatureProgress> signatureProgressByDevice = new ConcurrentHashMap<>();

    private final Map<String, Map<String, Object>> workflowByDevice = new ConcurrentHashMap<>();

    private final Set<String> cancelledSessions = ConcurrentHashMap.newKeySet();

    private final Map<String, Negotiation> negotiations = new ConcurrentHashMap<>();
    private final Map<String, RetainedResult> retainedResults = new ConcurrentHashMap<>();

    public void negotiate(String deviceId) {
        Negotiation negotiation = new Negotiation();
        negotiations.put(deviceId, negotiation);
        send(deviceId, Map.of("type", "protocol_capabilities_request", "correlationId", negotiation.correlationId,
                "supportedExtensions", List.of("local-signing-v1")));
    }

    public String getProtocolState(String deviceId) {
        Negotiation negotiation = negotiations.get(deviceId);
        if (negotiation == null) {
            return "INCOMPATIBLE";
        }
        if (negotiation.compatible) {
            return "COMPATIBLE";
        }
        if (!negotiation.responded && negotiation.expiresAt.isAfter(Instant.now())) {
            return "NEGOTIATING";
        }
        return "INCOMPATIBLE";
    }

    public void acceptCapabilities(String deviceId, JsonNode message) {
        Negotiation negotiation = negotiations.get(deviceId);
        if (negotiation == null || negotiation.responded || !negotiation.expiresAt.isAfter(Instant.now())
                || !negotiation.correlationId.equals(message.path("correlationId").asText())) {
            return;
        }
        negotiation.responded = true;
        JsonNode extensions = message.path("extensions");
        if (extensions.isArray()) {
            for (JsonNode extension : extensions) {
                if ("local-signing-v1".equals(extension.asText())) {
                    negotiation.compatible = true;
                }
            }
        }
        if (negotiation.compatible) {
            retainedResults.values().stream().filter(result -> result.deviceId.equals(deviceId)
                    && result.expiresAt.isAfter(Instant.now())).forEach(result -> send(deviceId, result.message));
        }
    }

    public void retainResult(String deviceId, String sessionId, String status, List<Integer> finalizedIndexes) {
        Map<String, Object> message = Map.of("type", "session_result", "sessionId", sessionId,
                "correlationId", UUID.randomUUID().toString(), "status", status,
                "finalizedIndexes", List.copyOf(finalizedIndexes));
        RetainedResult result = new RetainedResult(deviceId, message);
        retainedResults.put(sessionId, result);
        if (isConnected(deviceId) && "COMPATIBLE".equals(getProtocolState(deviceId))) {
            try {
                send(deviceId, message);
            } catch (RuntimeException ignored) {
                // The result remains available after reconnecting; transport failure is not a signing failure.
            }
        }
    }

    public void acknowledgeResult(String deviceId, JsonNode message) {
        String sessionId = message.path("sessionId").asText();
        retainedResults.computeIfPresent(sessionId, (ignored, result) -> {
            if (result.deviceId.equals(deviceId)
                    && result.message.get("correlationId").equals(message.path("correlationId").asText())) {
                return null;
            }
            return result;
        });
    }

    @Scheduled(fixedDelay = 60000)
    public void cleanupResults() {
        retainedResults.entrySet().removeIf(entry -> !entry.getValue().expiresAt.isAfter(Instant.now()));
    }

    private static class Negotiation {
        private final String correlationId = UUID.randomUUID().toString();
        private final Instant expiresAt = Instant.now().plusSeconds(5);
        private volatile boolean responded;
        private volatile boolean compatible;
    }

    private static class RetainedResult {
        private final String deviceId;
        private final Map<String, Object> message;
        private final Instant expiresAt = Instant.now().plusSeconds(900);

        private RetainedResult(String deviceId, Map<String, Object> message) {
            this.deviceId = deviceId;
            this.message = message;
        }
    }

    public DssClientConnectionRegistry(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void register(String userEppn, String deviceId, WebSocketSession session) {
        unregisterDevice(deviceId);
        sessionsByUser.computeIfAbsent(userEppn, ignored -> new ConcurrentHashMap<>()).put(deviceId, session);
        sessionsByDevice.put(deviceId, new DeviceSession(userEppn, deviceId, session));
    }

    public void unregister(WebSocketSession session) {
        sessionsByDevice.values().stream()
                .filter(deviceSession -> deviceSession.session().getId().equals(session.getId()))
                .findFirst()
                .ifPresent(deviceSession -> unregisterDevice(deviceSession.deviceId()));
    }

    public void unregisterDevice(String deviceId) {
        DeviceSession deviceSession = sessionsByDevice.remove(deviceId);
        negotiations.remove(deviceId);
        signatureProgressByDevice.remove(deviceId);
        // The signing service owns workflow cleanup: finalization can continue without WSS,
        // including when the connection closes just after sign_response is received.
		pendingResponses.forEach((correlationId, pending) -> {
			if (pending.deviceId().equals(deviceId) && pendingResponses.remove(correlationId, pending)) {
				pending.future().completeExceptionally(new IOException("Client Esup-DSS-Client déconnecté"));
			}
		});
        if (deviceSession == null) {
            return;
        }
        Map<String, WebSocketSession> userSessions = sessionsByUser.get(deviceSession.userEppn());
        if (userSessions != null) {
            userSessions.remove(deviceId);
            if (userSessions.isEmpty()) {
                sessionsByUser.remove(deviceSession.userEppn());
            }
        }
        closeQuietly(deviceSession.session());
    }

    public List<String> findConnectedDevices(String userEppn) {
        Map<String, WebSocketSession> sessions = sessionsByUser.getOrDefault(userEppn, Map.of());
        return sessions.entrySet().stream()
                .filter(entry -> sender.isUsable(entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();
    }

    public boolean isConnected(String deviceId) {
        DeviceSession deviceSession = sessionsByDevice.get(deviceId);
        return deviceSession != null && sender.isUsable(deviceSession.session());
    }

    @PreDestroy
    public void destroy() {
        sender.destroy();
    }

    public void send(String deviceId, Object message) {
        send(deviceId, message, SEND_TIMEOUT);
    }

    private void send(String deviceId, Object message, Duration timeout) {
        DeviceSession deviceSession = sessionsByDevice.get(deviceId);
        if (deviceSession == null || !sender.isUsable(deviceSession.session())) {
            throw new EsupSignatureRuntimeException("Client Esup-DSS-Client non connecté");
        }
        try {
            String payload = objectMapper.writeValueAsString(message);
            if (payload.getBytes(StandardCharsets.UTF_8).length > 2 * 1024 * 1024) {
                throw new EsupSignatureRuntimeException("protocol.invalid");
            }
            sender.send(deviceSession.session(), new TextMessage(payload), timeout);
        } catch (IOException e) {
            throw new EsupSignatureRuntimeException("Impossible d'envoyer un message au client Esup-DSS-Client", e);
        }
    }

    public JsonNode sendAndAwait(String deviceId, String sessionId, String correlationId, Map<String, Object> message, Duration timeout) {
        CompletableFuture<JsonNode> future = new CompletableFuture<>();
		PendingResponse pending = new PendingResponse(deviceId, sessionId, future, String.valueOf(message.get("type")));
		if (pendingResponses.putIfAbsent(correlationId, pending) != null) {
			throw new EsupSignatureRuntimeException("Identifiant de corrélation Esup-DSS-Client déjà utilisé");
		}
        try {
            long monotonicDeadline = System.nanoTime() + timeout.toNanos();
            long serverTime = Instant.now().toEpochMilli();
            long deadline = serverTime + timeout.toMillis();
            String phase = "documents_review";
            if ("sign_request".equals(message.get("type"))) {
                phase = "signing";
            }
            Map<String, Object> timedMessage = new LinkedHashMap<>(message);
            if (!"local_keystores_manage_request".equals(message.get("type"))) {
                timedMessage.put("serverTimeEpochMs", serverTime);
                timedMessage.put("deadlineEpochMs", deadline);
            }
            if (sessionId != null) {
                workflowByDevice.put(deviceId, Map.of("sessionId", sessionId, "correlationId", correlationId,
                        "phase", phase, "deadlineEpochMs", deadline));
            }
            if (sessionId != null && cancelledSessions.contains(sessionId)) {
                return cancelledResponse(sessionId, correlationId);
            }
            send(deviceId, timedMessage, Duration.ofNanos(Math.max(0,
                    Math.min(SEND_TIMEOUT.toNanos(), monotonicDeadline - System.nanoTime()))));
            long remaining = Math.max(0, monotonicDeadline - System.nanoTime());
            return future.get(remaining, TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EsupSignatureRuntimeException("Attente interrompue du client Esup-DSS-Client", e);
        } catch (ExecutionException e) {
            throw new EsupSignatureRuntimeException("Erreur de réponse Esup-DSS-Client", e);
        } catch (TimeoutException e) {
            throw new EsupSignatureRuntimeException("Délai dépassé en attente du client Esup-DSS-Client", e);
        } finally {
            pendingResponses.remove(correlationId);
        }
    }

    public void cancelSession(String deviceId, String sessionId) {
        synchronized (cancelledSessions) {
            cancelledSessions.add(sessionId);
            pendingResponses.forEach((correlationId, pendingResponse) -> {
                if (pendingResponse.deviceId().equals(deviceId) && Objects.equals(pendingResponse.sessionId(), sessionId)) {
                    pendingResponse.future().complete(cancelledResponse(sessionId, correlationId));
                }
            });
        }
        send(deviceId, Map.of("type", "cancel_session", "sessionId", sessionId));
    }

    private JsonNode cancelledResponse(String sessionId, String correlationId) {
        return objectMapper.valueToTree(Map.of("type", "user_cancel", "sessionId", sessionId, "correlationId", correlationId));
    }

    public void completeResponse(String deviceId, JsonNode message) {
        if ("command.replay_conflict".equals(message.path("errorCode").asText())) {
            return;
        }
        JsonNode correlationId = message.get("correlationId");
        if (correlationId == null || !correlationId.isTextual()) {
            return;
        }
        PendingResponse pendingResponse = pendingResponses.get(correlationId.asText());
		String sessionId = message.path("sessionId").asText(null);
        if (pendingResponse != null && pendingResponse.deviceId().equals(deviceId)
				&& Objects.equals(pendingResponse.sessionId(), sessionId)
                && pendingResponse.accepts(message.path("type").asText())) {
            pendingResponse.future().complete(message);
        }
    }

    public void expireSession(String deviceId, JsonNode message) {
        Map<String, Object> workflow = workflowByDevice.get(deviceId);
        String sessionId = message.path("sessionId").asText(null);
        if (workflow != null && sessionId != null && sessionId.equals(workflow.get("sessionId"))
                && "preparing".equals(workflow.get("phase"))) {
            cancelledSessions.add(sessionId);
        }
        completeResponse(deviceId, message);
    }

    public boolean isSessionCancelled(String sessionId) {
        return cancelledSessions.contains(sessionId);
    }

    public void startSignatureProgress(String deviceId, String correlationId, int total) {
        signatureProgressByDevice.put(deviceId, new SignatureProgress(correlationId, 0, Math.max(total, 1)));
    }

    public void updateSignatureProgress(String deviceId, JsonNode message) {
        String correlationId = message.path("correlationId").asText(null);
        int completed = message.path("completed").asInt(-1);
        int total = message.path("total").asInt(-1);
        if (correlationId == null || completed < 0 || total < 1 || completed > total) {
            return;
        }
        signatureProgressByDevice.computeIfPresent(deviceId, (ignored, current) -> {
            if (current.correlationId().equals(correlationId)) {
                return new SignatureProgress(correlationId, completed, total);
            }
            return current;
        });
    }

    public Map<String, Object> getSignatureProgress(String deviceId) {
        SignatureProgress progress = signatureProgressByDevice.get(deviceId);
        if (progress == null) {
            return Map.of("active", false, "completed", 0, "total", 0);
        }
        return Map.of(
                "active", true,
                "completed", progress.completed(),
                "total", progress.total());
    }

    public void finishSignatureProgress(String deviceId, String correlationId) {
        if (correlationId == null) {
            return;
        }
        signatureProgressByDevice.computeIfPresent(deviceId, (ignored, current) -> {
            if (current.correlationId().equals(correlationId)) {
                return null;
            }
            return current;
        });
    }

    public void beginWorkflow(String deviceId, String sessionId) {
        workflowByDevice.put(deviceId, Map.of("sessionId", sessionId, "phase", "preparing", "deadlineEpochMs", 0L));
    }

    public void updateWorkflowPhase(String deviceId, JsonNode message) {
        String correlationId = message.path("correlationId").asText("");
        String phase = message.path("phase").asText("");
        synchronized (cancelledSessions) {
            PendingResponse pendingResponse = pendingResponses.get(correlationId);
            if (pendingResponse != null && pendingResponse.sessionId() != null && pendingResponse.deviceId().equals(deviceId)
                    && Objects.equals(pendingResponse.sessionId(), message.path("sessionId").asText(null))
                    && !cancelledSessions.contains(pendingResponse.sessionId())
                    && Set.of("documents_review", "certificate_selection", "unlocking", "ready_to_sign", "signing").contains(phase)) {
                workflowByDevice.computeIfPresent(deviceId, (ignored, current) -> {
                    if (!pendingResponse.future().isDone()
                            && Objects.equals(pendingResponse.sessionId(), current.get("sessionId"))
                            && correlationId.equals(current.get("correlationId"))
                            && (long) current.get("deadlineEpochMs") > Instant.now().toEpochMilli()) {
                        Map<String, Object> updated = new LinkedHashMap<>(current);
                        updated.put("phase", phase);
                        return Map.copyOf(updated);
                    }
                    return current;
                });
            }
        }
    }

    public void setWorkflowPhase(String deviceId, String phase) {
        workflowByDevice.computeIfPresent(deviceId, (ignored, current) -> {
            Map<String, Object> updated = new LinkedHashMap<>();
            updated.put("sessionId", current.get("sessionId"));
            updated.put("phase", phase);
            updated.put("deadlineEpochMs", 0L);
            return Map.copyOf(updated);
        });
    }

    public void startFinalization(String deviceId, int totalDocuments) {
        workflowByDevice.computeIfPresent(deviceId, (ignored, current) -> Map.of(
                "sessionId", current.get("sessionId"), "phase", "finalizing", "deadlineEpochMs", 0L,
                "finalizedDocuments", 0, "totalDocuments", totalDocuments));
    }

    public void advanceFinalization(String deviceId, int documentCount) {
        if (documentCount <= 0) {
            return;
        }
        workflowByDevice.computeIfPresent(deviceId, (ignored, current) -> {
            if (!"finalizing".equals(current.get("phase"))) {
                return current;
            }
            int completed = ((Number) current.get("finalizedDocuments")).intValue();
            int total = ((Number) current.get("totalDocuments")).intValue();
            Map<String, Object> updated = new LinkedHashMap<>(current);
            updated.put("finalizedDocuments", Math.min(total, completed + documentCount));
            return Map.copyOf(updated);
        });
    }

    public Map<String, Object> getWorkflow(String deviceId) {
        Map<String, Object> current = workflowByDevice.get(deviceId);
        if (current == null) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>(current);
        long remaining = Math.max(0, (long) current.get("deadlineEpochMs") - Instant.now().toEpochMilli());
        result.put("remainingSeconds", (remaining + 999) / 1000);
        return result;
    }

    public void clearWorkflow(String deviceId, String sessionId) {
        cancelledSessions.remove(sessionId);
        clearWorkflow(deviceId);
    }

    public void clearWorkflow(String deviceId) {
        Map<String, Object> workflow = workflowByDevice.remove(deviceId);
        if (workflow != null) {
            cancelledSessions.remove(workflow.get("sessionId"));
        }
        signatureProgressByDevice.remove(deviceId);
    }

    private void closeQuietly(WebSocketSession session) {
        if (session.isOpen()) {
            sender.close(session);
        }
    }

    private static class DeviceSession {
        private final String userEppn;
        private final String deviceId;
        private final WebSocketSession session;

        private DeviceSession(String userEppn, String deviceId, WebSocketSession session) {
            this.userEppn = userEppn;
            this.deviceId = deviceId;
            this.session = session;
        }

        private String userEppn() { return userEppn; }
        private String deviceId() { return deviceId; }
        private WebSocketSession session() { return session; }
    }

    private static class PendingResponse {
        private final String deviceId;
        private final String sessionId;
        private final CompletableFuture<JsonNode> future;
        private final String requestType;

        private PendingResponse(String deviceId, String sessionId, CompletableFuture<JsonNode> future, String requestType) {
            this.deviceId = deviceId;
            this.sessionId = sessionId;
            this.future = future;
            this.requestType = requestType;
        }

        private String deviceId() { return deviceId; }
        private String sessionId() { return sessionId; }
        private CompletableFuture<JsonNode> future() { return future; }

        private boolean accepts(String type) {
            return Set.of("error", "user_cancel", "session_expired").contains(type)
                    || type.equals(requestType.replace("_request", "_response"));
        }
    }

    private static class SignatureProgress {
        private final String correlationId;
        private final int completed;
        private final int total;

        private SignatureProgress(String correlationId, int completed, int total) {
            this.correlationId = correlationId;
            this.completed = completed;
            this.total = total;
        }

        private String correlationId() { return correlationId; }
        private int completed() { return completed; }
        private int total() { return total; }
    }
}
