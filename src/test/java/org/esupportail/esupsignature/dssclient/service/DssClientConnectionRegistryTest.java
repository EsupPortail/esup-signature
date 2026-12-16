package org.esupportail.esupsignature.dssclient.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DssClientConnectionRegistryTest {

	private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void finalizationCountsCompletedFilesAndClearsWithWorkflow() {
        DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
        registry.beginWorkflow("device", "session");
        registry.startFinalization("device", 3);
        assertThat(registry.getWorkflow("device")).containsEntry("finalizedDocuments", 0).containsEntry("totalDocuments", 3);
        registry.advanceFinalization("device", 2);
        assertThat(registry.getWorkflow("device")).containsEntry("finalizedDocuments", 2);
        registry.advanceFinalization("device", 1);
        assertThat(registry.getWorkflow("device")).containsEntry("finalizedDocuments", 3);
        registry.clearWorkflow("device");
        registry.advanceFinalization("device", 1);
        assertThat(registry.getWorkflow("device")).isEmpty();
        registry.beginWorkflow("device", "next-session");
        registry.startFinalization("device", 1);
        assertThat(registry.getWorkflow("device")).containsEntry("finalizedDocuments", 0);
    }

	@Test
	void responseCanArriveWhileRequestIsBeingSent() throws Exception {
		DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
		WebSocketSession socket = mock(WebSocketSession.class);
		when(socket.isOpen()).thenReturn(true);
		registry.register("user", "device", socket);
		doAnswer(invocation -> {
			TextMessage request = invocation.getArgument(0);
			JsonNode sent = objectMapper.readTree(request.getPayload());
			registry.completeResponse("device", objectMapper.valueToTree(Map.of(
					"type", "certificate_response",
					"sessionId", sent.path("sessionId").asText(),
					"correlationId", sent.path("correlationId").asText())));
			return null;
		}).when(socket).sendMessage(any(TextMessage.class));

		JsonNode response = registry.sendAndAwait("device", "session", "request", Map.of(
				"type", "certificate_request",
				"sessionId", "session",
				"correlationId", "request"), Duration.ofSeconds(1));

		assertThat(response.path("sessionId").asText()).isEqualTo("session");
	}

	@Test
	void responseFromAnotherSessionIsIgnored() throws Exception {
		DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
		WebSocketSession socket = mock(WebSocketSession.class);
		when(socket.isOpen()).thenReturn(true);
		registry.register("user", "device", socket);
		doAnswer(invocation -> {
			registry.completeResponse("device", objectMapper.valueToTree(Map.of(
					"type", "sign_response", "sessionId", "other", "correlationId", "request")));
			registry.completeResponse("device", objectMapper.valueToTree(Map.of(
					"type", "sign_response", "sessionId", "session", "correlationId", "request")));
			return null;
		}).when(socket).sendMessage(any(TextMessage.class));

		JsonNode response = registry.sendAndAwait("device", "session", "request", Map.of(
				"type", "sign_request", "sessionId", "session", "correlationId", "request"),
				Duration.ofSeconds(1));

		assertThat(response.path("sessionId").asText()).isEqualTo("session");
	}

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false,false", "true,false", "true,true"})
    void certificateAndSignatureProtocolPreservesVisibleProgress(boolean secretRequested, boolean certificateSelected) throws Exception {
        DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        registry.register("user", "device", socket);
        doAnswer(invocation -> {
            JsonNode sent = objectMapper.readTree(((TextMessage) invocation.getArgument(0)).getPayload());
            String correlationId = sent.path("correlationId").asText();
            if ("certificate_request".equals(sent.path("type").asText())) {
                long deadline = sent.path("deadlineEpochMs").asLong();
                if (certificateSelected) {
                    registry.updateWorkflowPhase("device", progress("session", correlationId, "certificate_selection"));
                }
                if (secretRequested) {
                    registry.updateWorkflowPhase("device", progress("session", correlationId, "secret_requested"));
                    assertThat(registry.getWorkflow("device")).containsEntry("phase", "signing")
                            .containsEntry("deadlineEpochMs", deadline);
                    registry.updateWorkflowPhase("device", progress("session", correlationId, "secret_requested"));
                    registry.updateWorkflowPhase("device", progress("session", correlationId, "certificate_selection"));
                    assertThat(registry.getWorkflow("device")).containsEntry("phase", "signing")
                            .containsEntry("deadlineEpochMs", deadline);
                } else {
                    assertThat(registry.getWorkflow("device")).containsEntry("phase", "documents_review");
                }
                registry.completeResponse("device", objectMapper.valueToTree(Map.of(
                        "sessionId", "session", "correlationId", correlationId, "type", "certificate_response")));
            } else {
                assertThat(sent.path("type").asText()).isEqualTo("sign_request");
                assertThat(registry.getWorkflow("device")).containsEntry("phase", "signing");
                registry.updateWorkflowPhase("device", progress("session", "certificate", "certificate_selection"));
                registry.updateWorkflowPhase("device", progress("session", correlationId, "secret_requested"));
                assertThat(registry.getWorkflow("device")).containsEntry("phase", "signing");
                registry.completeResponse("device", objectMapper.valueToTree(Map.of(
                        "sessionId", "session", "correlationId", correlationId, "type", "sign_response")));
            }
            return null;
        }).when(socket).sendMessage(any(TextMessage.class));
        JsonNode certificate = registry.sendAndAwait("device", "session", "certificate",
                Map.of("type", "certificate_request", "sessionId", "session", "correlationId", "certificate"), Duration.ofSeconds(10));
        assertThat(certificate.path("type").asText()).isEqualTo("certificate_response");
        registry.setWorkflowPhase("device", "preparing");
        if (secretRequested) {
            assertThat(registry.getWorkflow("device")).containsEntry("phase", "signing");
        } else {
            assertThat(registry.getWorkflow("device")).containsEntry("phase", "preparing");
        }
        assertThat(registry.getWorkflow("device")).containsEntry("deadlineEpochMs", 0L);
        JsonNode signature = registry.sendAndAwait("device", "session", "signature",
                Map.of("type", "sign_request", "sessionId", "session", "correlationId", "signature"), Duration.ofSeconds(10));
        assertThat(signature.path("type").asText()).isEqualTo("sign_response");
        registry.startFinalization("device", 1);
        registry.updateWorkflowPhase("device", progress("session", "certificate", "secret_requested"));
        assertThat(registry.getWorkflow("device")).containsEntry("phase", "finalizing");
        registry.clearWorkflow("device", "session");
        registry.updateWorkflowPhase("device", progress("session", "certificate", "secret_requested"));
        assertThat(registry.getWorkflow("device")).isEmpty();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "foreign-device", "foreign-session", "foreign-correlation", "expired", "cancelled", "answered",
            "cleared", "replaced", "unknown-phase", "missing-identifiers"
    })
    void secretNotificationsRequireAnActiveMatchingCertificateRequest(String scenario) throws Exception {
        DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        registry.register("user", "device", socket);
        doAnswer(invocation -> {
            JsonNode sent = objectMapper.readTree(((TextMessage) invocation.getArgument(0)).getPayload());
            if (!"certificate_request".equals(sent.path("type").asText())) {
                return null;
            }
            String deviceId = "device";
            JsonNode notification = progress("session", "certificate", "secret_requested");
            switch (scenario) {
                case "foreign-device" -> deviceId = "other";
                case "foreign-session" -> notification = progress("other", "certificate", "secret_requested");
                case "foreign-correlation" -> notification = progress("session", "other", "secret_requested");
                case "cancelled" -> registry.cancelSession("device", "session");
                case "answered" -> registry.completeResponse("device", objectMapper.valueToTree(Map.of(
                        "sessionId", "session", "correlationId", "certificate", "type", "certificate_response")));
                case "cleared" -> registry.clearWorkflow("device", "session");
                case "replaced" -> registry.beginWorkflow("device", "next-session");
                case "unknown-phase" -> notification = progress("session", "certificate", "unknown");
                case "missing-identifiers" -> notification = objectMapper.createObjectNode().put("phase", "secret_requested");
                default -> { }
            }
            Map<String, Object> before = new java.util.LinkedHashMap<>(registry.getWorkflow("device"));
            before.remove("remainingSeconds");
            registry.updateWorkflowPhase(deviceId, notification);
            Map<String, Object> after = new java.util.LinkedHashMap<>(registry.getWorkflow("device"));
            after.remove("remainingSeconds");
            assertThat(after).isEqualTo(before);
            registry.completeResponse("device", objectMapper.valueToTree(Map.of(
                    "sessionId", "session", "correlationId", "certificate", "type", "certificate_response")));
            return null;
        }).when(socket).sendMessage(any(TextMessage.class));
        Duration timeout = Duration.ofSeconds(10);
        if ("expired".equals(scenario)) {
            timeout = Duration.ZERO;
        }
        registry.sendAndAwait("device", "session", "certificate", Map.of("type", "certificate_request"), timeout);
    }

    private JsonNode progress(String sessionId, String correlationId, String phase) {
        return objectMapper.valueToTree(Map.of("type", "workflow_progress", "sessionId", sessionId,
                "correlationId", correlationId, "phase", phase));
    }

    @Test
    void workflowSharesDeadlineAndOnlyAcceptsMatchingForwardTransition() throws Exception {
        DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        registry.register("user", "device", socket);
        doAnswer(invocation -> {
            JsonNode sent = objectMapper.readTree(((TextMessage) invocation.getArgument(0)).getPayload());
            long deadline = sent.path("deadlineEpochMs").asLong();
            assertThat(deadline - sent.path("serverTimeEpochMs").asLong()).isEqualTo(10000);
            assertThat(registry.getWorkflow("device")).containsEntry("phase", "documents_review")
                    .containsEntry("deadlineEpochMs", deadline);
            registry.updateWorkflowPhase("device", objectMapper.valueToTree(Map.of(
                    "sessionId", "wrong", "correlationId", "request", "phase", "certificate_selection")));
            assertThat(registry.getWorkflow("device")).containsEntry("phase", "documents_review");
            registry.updateWorkflowPhase("device", objectMapper.valueToTree(Map.of(
                    "sessionId", "session", "correlationId", "request", "phase", "certificate_selection")));
            assertThat(registry.getWorkflow("device")).containsEntry("phase", "certificate_selection")
                    .containsEntry("deadlineEpochMs", deadline);
            registry.updateWorkflowPhase("device", objectMapper.valueToTree(Map.of(
                    "sessionId", "session", "correlationId", "request", "phase", "documents_review")));
            assertThat(registry.getWorkflow("device")).containsEntry("phase", "certificate_selection");
            registry.completeResponse("device", objectMapper.valueToTree(Map.of(
                    "sessionId", "session", "correlationId", "request", "type", "certificate_response")));
            return null;
        }).when(socket).sendMessage(any(TextMessage.class));
        registry.sendAndAwait("device", "session", "request", Map.of("type", "certificate_request"), Duration.ofSeconds(10));
        registry.setWorkflowPhase("device", "preparing");
        assertThat(registry.getWorkflow("device")).containsEntry("deadlineEpochMs", 0L);
        registry.clearWorkflow("device");
        assertThat(registry.getWorkflow("device")).isEmpty();
    }

    @Test
    void serverCancellationSignalsClientAndUnblocksWaitWithoutClientAcknowledgement() throws Exception {
        DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        registry.register("owner", "device", socket);
        java.util.List<String> sentTypes = new java.util.ArrayList<>();
        doAnswer(invocation -> {
            JsonNode sent = objectMapper.readTree(((TextMessage) invocation.getArgument(0)).getPayload());
            sentTypes.add(sent.path("type").asText());
            if ("certificate_request".equals(sent.path("type").asText())) {
                registry.cancelSession("device", "session");
            }
            return null;
        }).when(socket).sendMessage(any(TextMessage.class));
        JsonNode response = registry.sendAndAwait("device", "session", "certificate", Map.of("type", "certificate_request"), Duration.ofSeconds(1));
        assertThat(response.path("type").asText()).isEqualTo("user_cancel");
        assertThat(sentTypes).containsExactly("certificate_request", "cancel_session");
        JsonNode lateRequest = registry.sendAndAwait("device", "session", "signature", Map.of("type", "sign_request"), Duration.ofSeconds(1));
        assertThat(lateRequest.path("type").asText()).isEqualTo("user_cancel");
        assertThat(sentTypes).hasSize(2);
        registry.clearWorkflow("device");
    }

    @Test
    void cancellationBeforeWorkflowInitializationIsFullyCleaned() throws Exception {
        DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        registry.register("owner", "device", socket);
        registry.cancelSession("device", "session");
        registry.clearWorkflow("device", "session");
        doAnswer(invocation -> {
            registry.completeResponse("device", objectMapper.valueToTree(Map.of(
                    "type", "certificate_response", "sessionId", "session", "correlationId", "request")));
            return null;
        }).when(socket).sendMessage(any(TextMessage.class));
        JsonNode response = registry.sendAndAwait("device", "session", "request", Map.of("type", "certificate_request"), Duration.ofSeconds(1));
        assertThat(response.path("type").asText()).isEqualTo("certificate_response");
    }
}
