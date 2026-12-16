package org.esupportail.esupsignature.dssclient.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DssClientWebSocketHandlerTest {

    private final DssClientDeviceService devices = mock(DssClientDeviceService.class);
    private final DssClientConnectionRegistry connections = mock(DssClientConnectionRegistry.class);
    private final DssClientWebSocketHandler handler =
            new DssClientWebSocketHandler(new ObjectMapper(), devices, connections);

    @AfterEach
    void shutdownScheduler() {
        handler.destroy();
    }

    @Test
    void workflowProgressIsForwardedWithoutCompletingPendingRequest() throws Exception {
        WebSocketSession session = session();
        session.getAttributes().put("deviceId", "device");
        handler.handleTextMessage(session, new TextMessage("""
                {"type":"workflow_progress","sessionId":"session","correlationId":"request","phase":"certificate_selection"}
                """));
        verify(connections).updateWorkflowPhase(eq("device"), any());
        verify(connections, never()).completeResponse(anyString(), any());
    }

    @Test
    void validPendingHelloReceivesPendingStatusAndCloses() throws Exception {
        WebSocketSession session = session();
        when(devices.authenticateHello(any())).thenReturn(Optional.empty());
        when(devices.authenticatePendingHello(any())).thenReturn(true);

        handler.handleTextMessage(session, hello());

        ArgumentCaptor<TextMessage> response = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(response.capture());
        assertThat(response.getValue().getPayload()).contains("association_pending");
        verify(session).close(CloseStatus.POLICY_VIOLATION);
        verifyNoInteractions(connections);
    }

    @Test
    void activeHelloIsRegisteredAndAcknowledged() throws Exception {
        WebSocketSession session = session();
        when(devices.authenticateHello(any())).thenReturn(Optional.of(
                new DssClientDeviceService.AuthenticatedDevice("device", "owner")));

        handler.handleTextMessage(session, hello());

        verify(connections).register("owner", "device", session);
        verify(connections).negotiate("device");
        ArgumentCaptor<TextMessage> response = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(response.capture());
        assertThat(response.getValue().getPayload()).contains("authenticated");
        verify(session, never()).close(any(CloseStatus.class));
    }

    @Test
    void revokedDeviceIsNotifiedAndClosed() throws Exception {
        WebSocketSession session = session();
        when(devices.authenticateHello(any())).thenReturn(Optional.empty());
        when(devices.authenticateRevokedHello(any())).thenReturn(true);

        handler.handleTextMessage(session, hello());

        ArgumentCaptor<TextMessage> response = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(response.capture());
        assertThat(response.getValue().getPayload()).contains("device_revoked");
        verify(session).close(CloseStatus.POLICY_VIOLATION);
        verifyNoInteractions(connections);
    }

	@Test
	void expiredSessionCompletesPendingRequest() throws Exception {
		WebSocketSession session = session();
		session.getAttributes().put("deviceId", "device");

		handler.handleTextMessage(session, new TextMessage("""
				{"type":"session_expired","sessionId":"session","correlationId":"request"}
				"""));

		verify(connections).expireSession(eq("device"), any());
		verify(connections).finishSignatureProgress("device", "request");
	}

    @Test
    void unauthenticatedPayloadIsLimitedBeforeParsing() throws Exception {
        WebSocketSession session = session();
        handler.afterConnectionEstablished(session);
        verify(session).setTextMessageSizeLimit(4096);
        handler.handleTextMessage(session, new TextMessage("x".repeat(4097)));
        verify(session).close(CloseStatus.TOO_BIG_TO_PROCESS);
        verifyNoInteractions(devices);
    }

    @Test
    void authenticatedPayloadLimitCountsUtf8BytesRatherThanCharacters() throws Exception {
        WebSocketSession session = session();
        session.getAttributes().put("deviceId", "device");
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"error\",\"data\":\"" + "é".repeat(1024 * 1024) + "\"}"));
        verify(session).close(CloseStatus.TOO_BIG_TO_PROCESS);
        verifyNoInteractions(connections);
    }

    @Test
    void oneAttemptPerConnectionDoesNotBlockOtherConnections() throws Exception {
        WebSocketSession first = session();
        handler.handleTextMessage(first, hello());
        handler.handleTextMessage(first, hello());
        verify(devices, times(1)).authenticateHello(any());
        WebSocketSession second = session();
        handler.handleTextMessage(second, hello());
        verify(devices, times(2)).authenticateHello(any());
    }

    @Test
    void capabilitiesAndResultsAreRoutedSeparatelyFromSignatureResponses() throws Exception {
        WebSocketSession session = session();
        session.getAttributes().put("deviceId", "device");
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"protocol_capabilities_response\",\"correlationId\":\"request\",\"extensions\":[\"local-signing-v1\"]}"));
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"session_result_ack\",\"sessionId\":\"session\",\"correlationId\":\"result\"}"));
        verify(connections).acceptCapabilities(eq("device"), any());
        verify(connections).acknowledgeResult(eq("device"), any());
        verify(connections, never()).completeResponse(anyString(), any());
    }

    @Test
    void conflictingReplayCannotFinishAnActiveSignature() throws Exception {
        WebSocketSession session = session();
        session.getAttributes().put("deviceId", "device");
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"error\",\"errorCode\":\"command.replay_conflict\",\"correlationId\":\"request\"}"));
        verifyNoInteractions(connections);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "{\"type\":\"heartbeat\",\"type\":\"error\"}",
            "{\"type\":\"error\",\"correlationId\":7}", "[]", "null"
    })
    void malformedProtocolObjectsAreRejected(String payload) throws Exception {
        WebSocketSession session = session();
        session.getAttributes().put("deviceId", "device");
        handler.handleTextMessage(session, new TextMessage(payload));
        verify(session).close(CloseStatus.BAD_DATA);
        verifyNoInteractions(connections);
    }

    private WebSocketSession session() {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        when(session.getAttributes()).thenReturn(attributes);
        return session;
    }

    private TextMessage hello() {
        return new TextMessage("""
                {"type":"hello","deviceId":"device","timestamp":"2026-08-31T12:00:00Z", "nonce":"nonce","signature":"signature"}
                """);
    }
}
