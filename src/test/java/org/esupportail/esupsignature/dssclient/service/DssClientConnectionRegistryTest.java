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
}
