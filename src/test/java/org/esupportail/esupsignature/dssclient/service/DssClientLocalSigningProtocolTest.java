package org.esupportail.esupsignature.dssclient.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DssClientLocalSigningProtocolTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final DssClientConnectionRegistry registry = new DssClientConnectionRegistry(objectMapper);

    @Test
    void negotiationIsMandatoryAndLateOrForeignRepliesAreIgnored() throws Exception {
        List<JsonNode> sent = new ArrayList<>();
        connect(sent);
        assertThat(registry.getProtocolState("device")).isEqualTo("INCOMPATIBLE");
        registry.negotiate("device");
        assertThat(registry.getProtocolState("device")).isEqualTo("NEGOTIATING");
        registry.acceptCapabilities("other-device", capabilities(sent.getFirst()));
        assertThat(registry.getProtocolState("device")).isEqualTo("NEGOTIATING");
        Map<?, ?> negotiations = (Map<?, ?>) ReflectionTestUtils.getField(registry, "negotiations");
        ReflectionTestUtils.setField(negotiations.get("device"), "expiresAt", Instant.now().minusSeconds(1));
        registry.acceptCapabilities("device", capabilities(sent.getFirst()));
        assertThat(registry.getProtocolState("device")).isEqualTo("INCOMPATIBLE");
    }

    @Test
    void resultsSurviveDisconnectAndOnlyMatchingAcknowledgementsRemoveThem() throws Exception {
        List<JsonNode> first = new ArrayList<>();
        WebSocketSession firstSocket = connect(first);
        negotiate(first);
        registry.unregister(firstSocket);
        registry.retainResult("device", "session", "PARTIALLY_SUCCEEDED", List.of(0));
        List<JsonNode> second = new ArrayList<>();
        connect(second);
        assertThat(second).isEmpty();
        negotiate(second);
        assertThat(second).hasSize(2);
        JsonNode result = second.get(1);
        assertThat(result.path("status").asText()).isEqualTo("PARTIALLY_SUCCEEDED");
        assertThat(result.path("finalizedIndexes").get(0).asInt()).isZero();
        registry.acknowledgeResult("foreign", result);
        registry.acknowledgeResult("device", result.deepCopy().withObject("").put("correlationId", "wrong"));
        List<JsonNode> third = new ArrayList<>();
        connect(third);
        negotiate(third);
        assertThat(third.get(1)).isEqualTo(result);
        registry.acknowledgeResult("device", result);
        List<JsonNode> fourth = new ArrayList<>();
        connect(fourth);
        negotiate(fourth);
        assertThat(fourth).hasSize(1);
    }

    @Test
    void failedResultDeliveryDoesNotTurnFinalizationIntoFailure() throws Exception {
        List<JsonNode> sent = new ArrayList<>();
        WebSocketSession socket = connect(sent);
        negotiate(sent);
        doThrow(new IOException("disconnected")).when(socket).sendMessage(any());
        assertThatCode(() -> registry.retainResult("device", "session", "SUCCEEDED", List.of(0))).doesNotThrowAnyException();
        List<JsonNode> reconnected = new ArrayList<>();
        connect(reconnected);
        negotiate(reconnected);
        assertThat(reconnected.get(1).path("status").asText()).isEqualTo("SUCCEEDED");
    }

    @Test
    void expiredResultsAreNotReplayed() throws Exception {
        registry.retainResult("device", "session", "SUCCEEDED", List.of(0));
        Map<?, ?> results = (Map<?, ?>) ReflectionTestUtils.getField(registry, "retainedResults");
        ReflectionTestUtils.setField(results.get("session"), "expiresAt", Instant.now().minusSeconds(1));
        registry.cleanupResults();
        List<JsonNode> sent = new ArrayList<>();
        connect(sent);
        negotiate(sent);
        assertThat(sent).hasSize(1);
    }

    @Test
    void controlResponseNeedsNoSessionAndReplayConflictDoesNotCompleteItsWait() throws Exception {
        WebSocketSession socket = connect(new ArrayList<>());
        doAnswer(invocation -> {
            registry.completeResponse("device", objectMapper.valueToTree(Map.of("type", "error",
                    "correlationId", "discovery", "errorCode", "command.replay_conflict")));
            registry.completeResponse("device", objectMapper.valueToTree(Map.of("type", "local_pkcs12_add_response",
                    "correlationId", "discovery", "modeId", "wrong-command")));
            registry.completeResponse("device", objectMapper.valueToTree(Map.of("type", "local_modes_response",
                    "correlationId", "discovery", "inventoryId", "inventory")));
            return null;
        }).when(socket).sendMessage(any());
        JsonNode response = registry.sendAndAwait("device", null, "discovery", Map.of("type", "local_modes_request"), Duration.ofSeconds(1));
        assertThat(response.path("inventoryId").asText()).isEqualTo("inventory");
        assertThat(registry.getWorkflow("device")).isEmpty();
    }

    @Test
    void clientExpirationBetweenCertificateAndSigningStopsPreparationOnlyForItsSession() {
        registry.beginWorkflow("device", "session");
        registry.expireSession("foreign-device", objectMapper.createObjectNode().put("sessionId", "session"));
        registry.expireSession("device", objectMapper.createObjectNode().put("sessionId", "other-session"));
        assertThat(registry.isSessionCancelled("session")).isFalse();
        registry.expireSession("device", objectMapper.createObjectNode().put("sessionId", "session"));
        assertThat(registry.isSessionCancelled("session")).isTrue();
        registry.clearWorkflow("device", "session");
        assertThat(registry.isSessionCancelled("session")).isFalse();
        registry.beginWorkflow("device", "finalizing-session");
        registry.startFinalization("device", 1);
        registry.expireSession("device", objectMapper.createObjectNode().put("sessionId", "finalizing-session"));
        assertThat(registry.isSessionCancelled("finalizing-session")).isFalse();
    }

    @Test
    void outgoingLimitCountsUtf8Bytes() throws Exception {
        connect(new ArrayList<>());
        assertThatThrownBy(() -> registry.send("device", Map.of("data", "é".repeat(1024 * 1024))))
                .hasMessage("protocol.invalid");
    }

    private WebSocketSession connect(List<JsonNode> sent) throws Exception {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        when(socket.getId()).thenReturn(UUID.randomUUID().toString());
        doAnswer(invocation -> {
            sent.add(objectMapper.readTree(((TextMessage) invocation.getArgument(0)).getPayload()));
            return null;
        }).when(socket).sendMessage(any());
        registry.register("owner", "device", socket);
        return socket;
    }

    private void negotiate(List<JsonNode> sent) {
        registry.negotiate("device");
        registry.acceptCapabilities("device", capabilities(sent.getFirst()));
        assertThat(registry.getProtocolState("device")).isEqualTo("COMPATIBLE");
    }

    private JsonNode capabilities(JsonNode request) {
        return objectMapper.valueToTree(Map.of("type", "protocol_capabilities_response",
                "correlationId", request.path("correlationId").asText(), "extensions", List.of("local-signing-v1")));
    }
}
