package org.esupportail.esupsignature.dssclient.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.dto.DssClientHelloMessage;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.entity.enums.DssClientDeviceStatus;
import org.esupportail.esupsignature.repository.DssClientDeviceRepository;
import org.esupportail.esupsignature.repository.DssClientPairingCodeRepository;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.web.controller.DssClientApiController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class DssClientHmacTest {
    @Test
    void referenceVectorsMatchExactProtocolBytes() throws Exception {
        try (java.io.InputStream input = new ClassPathResource("dss-client/hmac-v2-vectors.json").getInputStream()) {
            for (JsonNode vector : new ObjectMapper().readTree(input)) {
                String operation = vector.path("operation").asText();
                String deviceId = vector.path("deviceId").asText();
                String timestamp = vector.path("timestamp").asText();
                String nonce = vector.path("nonce").asText();
                String data = "dss-client:v2|" + operation + "|" + deviceId + "|" + timestamp + "|" + nonce;
                assertThat(data).isEqualTo(vector.path("data").asText());
                Fixture fixture = new Fixture(DssClientDeviceStatus.ACTIVE);
                Boolean verified = ReflectionTestUtils.invokeMethod(fixture.service, "verifySignature",
                        operation, deviceId, vector.path("secret").asText(), timestamp, nonce, vector.path("hmac").asText());
                assertThat(verified).isTrue();
            }
        }
    }

    @ParameterizedTest
    @EnumSource(DssClientDeviceStatus.class)
    void helloV2WorksForEachStatusAndRejectsReplay(DssClientDeviceStatus status) throws Exception {
        Fixture fixture = new Fixture(status);
        DssClientHelloMessage hello = request("hello", "dss-client:v2|hello|");
        assertThat(fixture.authenticateHello(hello)).isTrue();
        assertThat(fixture.authenticateHello(hello)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(DssClientDeviceStatus.class)
    void revokeV2WorksForEachStatusAndRejectsReplay(DssClientDeviceStatus status) throws Exception {
        Fixture fixture = new Fixture(status);
        DssClientHelloMessage revoke = request("revoke", "dss-client:v2|revoke|");
        assertThat(fixture.controller.revoke(revoke).getStatusCode().value()).isEqualTo(204);
        assertThat(fixture.controller.revoke(revoke).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void helloProofCannotRevokeWithUnusedNonce() throws Exception {
        Fixture fixture = new Fixture(DssClientDeviceStatus.ACTIVE);
        DssClientHelloMessage request = request("revoke", "dss-client:v2|hello|");
        assertThat(fixture.controller.revoke(request).getStatusCode().value()).isEqualTo(401);
        verifyNoInteractions(fixture.nonces);
        request.setType("hello");
        assertThat(fixture.authenticateHello(request)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(DssClientDeviceStatus.class)
    void revokeProofCannotAuthenticateHelloWithUnusedNonce(DssClientDeviceStatus status) throws Exception {
        Fixture fixture = new Fixture(status);
        DssClientHelloMessage request = request("hello", "dss-client:v2|revoke|");
        assertThat(fixture.authenticateHello(request)).isFalse();
        verifyNoInteractions(fixture.nonces);
        request.setType("revoke");
        assertThat(fixture.controller.revoke(request).getStatusCode().value()).isEqualTo(204);
    }

    @ParameterizedTest
    @ValueSource(strings = {"hello", "revoke"})
    void legacyProofIsRejectedWithoutConsumingNonce(String operation) throws Exception {
        Fixture fixture = new Fixture(DssClientDeviceStatus.ACTIVE);
        DssClientHelloMessage request = request(operation, "");
        assertThat(fixture.authenticate(operation, request)).isFalse();
        verifyNoInteractions(fixture.nonces);
        request.setSignature(signature("dss-client:v2|" + operation + "|", request));
        assertThat(fixture.authenticate(operation, request)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"wrong", "HELLO", "REVOKE"})
    void absentOrIncorrectTypeIsRejectedWithoutConsumingNonce(String type) throws Exception {
        for (String operation : new String[]{"hello", "revoke"}) {
            Fixture fixture = new Fixture(DssClientDeviceStatus.ACTIVE);
            DssClientHelloMessage request = request(type, "dss-client:v2|" + operation + "|");
            assertThat(fixture.authenticate(operation, request)).isFalse();
            verifyNoInteractions(fixture.nonces);
            request.setType(operation);
            assertThat(fixture.authenticate(operation, request)).isTrue();
        }
    }

    @Test
    void otherOperationTypeCannotSelectVerificationContext() throws Exception {
        for (String operation : new String[]{"hello", "revoke"}) {
            Fixture fixture = new Fixture(DssClientDeviceStatus.ACTIVE);
            DssClientHelloMessage request = request(operation, "dss-client:v2|" + operation + "|");
            if ("hello".equals(operation)) {
                request.setType("revoke");
            } else {
                request.setType("hello");
            }
            assertThat(fixture.authenticate(operation, request)).isFalse();
            verifyNoInteractions(fixture.nonces);
            request.setType(operation);
            assertThat(fixture.authenticate(operation, request)).isTrue();
        }
    }

    @Test
    void operationsShareNonceNamespace() throws Exception {
        Fixture fixture = new Fixture(DssClientDeviceStatus.ACTIVE);
        DssClientHelloMessage request = request("hello", "dss-client:v2|hello|");
        assertThat(fixture.authenticateHello(request)).isTrue();
        request.setType("revoke");
        request.setSignature(signature("dss-client:v2|revoke|", request));
        assertThat(fixture.controller.revoke(request).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void timestampTextIsNotNormalized() throws Exception {
        Fixture fixture = new Fixture(DssClientDeviceStatus.ACTIVE);
        DssClientHelloMessage request = request("hello", "dss-client:v2|hello|");
        request.setTimestamp(Instant.now().atOffset(java.time.ZoneOffset.ofHours(1)).toString());
        request.setSignature(signature("dss-client:v2|hello|", request));
        assertThat(fixture.authenticateHello(request)).isTrue();
    }

    private static DssClientHelloMessage request(String type, String prefix) throws Exception {
        DssClientHelloMessage request = new DssClientHelloMessage();
        request.setType(type);
        request.setDeviceId("device");
        request.setTimestamp(Instant.now().toString());
        request.setNonce("unused-nonce");
        request.setSignature(signature(prefix, request));
        return request;
    }

    private static String signature(String prefix, DssClientHelloMessage request) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("0123456789abcdef".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal((prefix + request.getDeviceId() + "|"
                + request.getTimestamp() + "|" + request.getNonce()).getBytes(StandardCharsets.UTF_8)));
    }

    private static class Fixture {
        private final DssClientNonceService nonces = mock(DssClientNonceService.class);
        private final DssClientDeviceService service;
        private final DssClientApiController controller;
        private final DssClientDeviceStatus status;

        private Fixture(DssClientDeviceStatus status) {
            this.status = status;
            DssClientDeviceRepository deviceRepository = mock(DssClientDeviceRepository.class);
            DssClientDeviceRepository.DssClientHelloProjection projection =
                    mock(DssClientDeviceRepository.DssClientHelloProjection.class);
            when(projection.getDeviceId()).thenReturn("device");
            when(projection.getSecretHash()).thenReturn("0123456789abcdef");
            when(projection.getStatus()).thenReturn(status);
            when(projection.getUserEppn()).thenReturn("owner");
            when(deviceRepository.findHelloProjectionByDeviceId("device")).thenReturn(Optional.of(projection));
            DssClientDevice device = new DssClientDevice();
            device.setDeviceId("device");
            device.setStatus(status);
            when(deviceRepository.findByDeviceId("device")).thenReturn(Optional.of(device));
            Set<String> consumed = ConcurrentHashMap.newKeySet();
            when(nonces.consume(anyString(), anyString(), any())).thenAnswer(invocation ->
                    consumed.add(invocation.getArgument(0) + ":" + invocation.getArgument(1)));
            ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
            messageSource.setBasename("i18n/messages");
            messageSource.setDefaultEncoding("UTF-8");
            service = new DssClientDeviceService(deviceRepository, mock(DssClientPairingCodeRepository.class),
                    mock(UserService.class), mock(GlobalProperties.class), messageSource, nonces);
            controller = new DssClientApiController(service, mock(DssClientConnectionRegistry.class));
        }

        private boolean authenticate(String operation, DssClientHelloMessage request) {
            if ("revoke".equals(operation)) {
                return controller.revoke(request).getStatusCode().value() == 204;
            }
            return authenticateHello(request);
        }

        private boolean authenticateHello(DssClientHelloMessage request) {
            if (status == DssClientDeviceStatus.PENDING) {
                return service.authenticatePendingHello(request);
            }
            if (status == DssClientDeviceStatus.REVOKED) {
                return service.authenticateRevokedHello(request);
            }
            return service.authenticateHello(request).isPresent();
        }
    }
}
