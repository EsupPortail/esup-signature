package org.esupportail.esupsignature.dssclient.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.*;

@Service
public class DssClientConnectionRegistry {

    private final ObjectMapper objectMapper;
    private final Map<String, Map<String, WebSocketSession>> sessionsByUser = new ConcurrentHashMap<>();
    private final Map<String, DeviceSession> sessionsByDevice = new ConcurrentHashMap<>();
    private final Map<String, PendingResponse> pendingResponses = new ConcurrentHashMap<>();
    private final Map<String, SignatureProgress> signatureProgressByDevice = new ConcurrentHashMap<>();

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
        signatureProgressByDevice.remove(deviceId);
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
                .filter(entry -> entry.getValue().isOpen())
                .map(Map.Entry::getKey)
                .toList();
    }

    public boolean isConnected(String deviceId) {
        DeviceSession deviceSession = sessionsByDevice.get(deviceId);
        return deviceSession != null && deviceSession.session().isOpen();
    }

    public void send(String deviceId, Object message) {
        DeviceSession deviceSession = sessionsByDevice.get(deviceId);
        if (deviceSession == null || !deviceSession.session().isOpen()) {
            throw new EsupSignatureRuntimeException("Client Esup-DSS-Client non connecté");
        }
        try {
            deviceSession.session().sendMessage(new TextMessage(objectMapper.writeValueAsString(message)));
        } catch (IOException e) {
            throw new EsupSignatureRuntimeException("Impossible d'envoyer un message au client Esup-DSS-Client", e);
        }
    }

    public JsonNode sendAndAwait(String deviceId, String sessionId, String correlationId, Object message, Duration timeout) {
        CompletableFuture<JsonNode> future = new CompletableFuture<>();
		PendingResponse pending = new PendingResponse(deviceId, sessionId, future);
		if (pendingResponses.putIfAbsent(correlationId, pending) != null) {
			throw new EsupSignatureRuntimeException("Identifiant de corrélation Esup-DSS-Client déjà utilisé");
		}
        try {
			send(deviceId, message);
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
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

    public void completeResponse(String deviceId, JsonNode message) {
        JsonNode correlationId = message.get("correlationId");
        if (correlationId == null || correlationId.isNull()) {
            return;
        }
        PendingResponse pendingResponse = pendingResponses.get(correlationId.asText());
		String sessionId = message.path("sessionId").asText(null);
        if (pendingResponse != null && pendingResponse.deviceId().equals(deviceId)
				&& Objects.equals(pendingResponse.sessionId(), sessionId)) {
            pendingResponse.future().complete(message);
        }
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
        signatureProgressByDevice.computeIfPresent(deviceId, (ignored, current) ->
                current.correlationId().equals(correlationId)
                        ? new SignatureProgress(correlationId, completed, total)
                        : current);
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
        signatureProgressByDevice.computeIfPresent(deviceId, (ignored, current) ->
                current.correlationId().equals(correlationId) ? null : current);
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            if (session.isOpen()) {
                session.close(CloseStatus.NORMAL);
            }
        } catch (IOException ignored) {
        }
    }

    private record DeviceSession(String userEppn, String deviceId, WebSocketSession session) {}
    private record PendingResponse(String deviceId, String sessionId, CompletableFuture<JsonNode> future) {}
    private record SignatureProgress(String correlationId, int completed, int total) {}
}
