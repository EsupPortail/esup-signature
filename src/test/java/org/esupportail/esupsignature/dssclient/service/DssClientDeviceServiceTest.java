package org.esupportail.esupsignature.dssclient.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.dto.DssClientMetadata;
import org.esupportail.esupsignature.dssclient.dto.DssClientHelloMessage;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.entity.DssClientPairingCode;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.DssClientDeviceStatus;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.DssClientDeviceRepository;
import org.esupportail.esupsignature.repository.DssClientPairingCodeRepository;
import org.esupportail.esupsignature.service.UserService;
import org.junit.jupiter.api.Test;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.mockito.ArgumentCaptor;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.time.Instant;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DssClientDeviceServiceTest {

    @Test
    void approvalCodeMatchesClientProtocol() {
        assertThat(DssClientDeviceService.approvalCode("device", "secret")).isEqualTo("165732");
    }

    @Test
    void pairingCreatesPendingDevice() {
        Fixture fixture = new Fixture();
        User owner = new User();
        owner.setEppn("owner@example.org");
        DssClientPairingCode code = new DssClientPairingCode();
        code.setUser(owner);
        code.setExpiresDate(new Date(System.currentTimeMillis() + 60_000));
        when(fixture.pairingCodes.findByCodeHash(any())).thenReturn(Optional.of(code));
        when(fixture.properties.getRootUrl()).thenReturn("https://signature.example.org");
        DssClientMetadata metadata = mock(DssClientMetadata.class);
        when(metadata.getHostname()).thenReturn("trusted-workstation");

        fixture.service.pairClient("ABCDE-FGHIJ", metadata);

        ArgumentCaptor<DssClientDevice> device = ArgumentCaptor.forClass(DssClientDevice.class);
        verify(fixture.devices).save(device.capture());
        assertThat(device.getValue().getStatus()).isEqualTo(DssClientDeviceStatus.PENDING);
        assertThat(code.isConsumed()).isTrue();
    }

    @Test
    void ownerCanApprovePendingDevice() {
        Fixture fixture = new Fixture();
        DssClientDevice device = new DssClientDevice();
        device.setDeviceId("device");
        device.setSecretHash("secret");
        device.setStatus(DssClientDeviceStatus.PENDING);
        when(fixture.devices.findByUserEppnAndDeviceId("owner", "device"))
                .thenReturn(Optional.of(device));

        fixture.service.approveDevice("owner", "device", DssClientDeviceService.approvalCode("device", "secret"));

        assertThat(device.getStatus()).isEqualTo(DssClientDeviceStatus.ACTIVE);
        verify(fixture.devices).save(device);
    }

    @Test
    void anotherUserCannotApproveDevice() {
        Fixture fixture = new Fixture();
        when(fixture.devices.findByUserEppnAndDeviceId("attacker", "device"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> fixture.service.approveDevice("attacker", "device", "123456"))
                .isInstanceOf(EsupSignatureRuntimeException.class);
        verify(fixture.devices, never()).save(any());
    }

    @Test
    void incorrectApprovalCodeKeepsDevicePending() {
        Fixture fixture = new Fixture();
        DssClientDevice device = new DssClientDevice();
        device.setDeviceId("device");
        device.setSecretHash("secret");
        device.setStatus(DssClientDeviceStatus.PENDING);
        when(fixture.devices.findByUserEppnAndDeviceId("owner", "device"))
                .thenReturn(Optional.of(device));

        assertThatThrownBy(() -> fixture.service.approveDevice("owner", "device", "000000"))
                .isInstanceOf(EsupSignatureRuntimeException.class)
                .hasMessage("Code de validation incorrect");
        assertThat(device.getStatus()).isEqualTo(DssClientDeviceStatus.PENDING);
        verify(fixture.devices, never()).save(any());
    }

    @Test
    void authenticatedClientCanRevokeItself() throws Exception {
        Fixture fixture = new Fixture();
        DssClientDeviceRepository.DssClientHelloProjection projection = mock(DssClientDeviceRepository.DssClientHelloProjection.class);
        when(projection.getDeviceId()).thenReturn("device");
        when(projection.getSecretHash()).thenReturn("secret");
        when(projection.getStatus()).thenReturn(DssClientDeviceStatus.ACTIVE);
        when(projection.getUserEppn()).thenReturn("owner");
        when(fixture.devices.findHelloProjectionByDeviceId("device")).thenReturn(Optional.of(projection));
        DssClientDevice device = new DssClientDevice();
        device.setDeviceId("device");
        device.setStatus(DssClientDeviceStatus.ACTIVE);
        when(fixture.devices.findByDeviceId("device")).thenReturn(Optional.of(device));
        DssClientHelloMessage request = signedOperation("device", "secret", Instant.now().toString(), "revoke");

        assertThat(fixture.service.revokeAuthenticatedDevice(request)).isPresent();

        assertThat(device.getStatus()).isEqualTo(DssClientDeviceStatus.REVOKED);
        assertThat(device.getRevokedDate()).isNotNull();
        verify(fixture.devices).save(device);
        verify(fixture.devices, never()).delete(any());
    }

    @Test
    void invalidSignatureCannotRevokeClient() {
        Fixture fixture = new Fixture();
        DssClientDeviceRepository.DssClientHelloProjection projection = mock(DssClientDeviceRepository.DssClientHelloProjection.class);
        when(projection.getDeviceId()).thenReturn("device");
        when(projection.getSecretHash()).thenReturn("secret");
        when(projection.getStatus()).thenReturn(DssClientDeviceStatus.ACTIVE);
        when(fixture.devices.findHelloProjectionByDeviceId("device")).thenReturn(Optional.of(projection));
        DssClientHelloMessage request = new DssClientHelloMessage();
        request.setType("revoke");
        request.setDeviceId("device");
        request.setTimestamp(Instant.now().toString());
        request.setNonce("nonce");
        request.setSignature("invalid");

        assertThat(fixture.service.revokeAuthenticatedDevice(request)).isEmpty();

        verify(fixture.devices, never()).save(any());
    }

    @Test
    void revokedClientCanBePermanentlyCleaned() {
        Fixture fixture = new Fixture();
        DssClientDevice device = new DssClientDevice();
        device.setDeviceId("device");
        device.setStatus(DssClientDeviceStatus.REVOKED);
        DssClientPairingCode pairingCode = new DssClientPairingCode();
        pairingCode.setDevice(device);
        when(fixture.devices.findByUserEppnAndDeviceId("owner", "device")).thenReturn(Optional.of(device));
        when(fixture.pairingCodes.findByDevice(device)).thenReturn(List.of(pairingCode));

        fixture.service.deleteRevokedDevice("owner", "device");

        assertThat(pairingCode.getDevice()).isNull();
        verify(fixture.pairingCodes).save(pairingCode);
        verify(fixture.devices).delete(device);
    }

    @Test
    void activeClientCannotBeCleanedWithoutRevocation() {
        Fixture fixture = new Fixture();
        DssClientDevice device = new DssClientDevice();
        device.setDeviceId("device");
        device.setStatus(DssClientDeviceStatus.ACTIVE);
        when(fixture.devices.findByUserEppnAndDeviceId("owner", "device")).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> fixture.service.deleteRevokedDevice("owner", "device"))
                .isInstanceOf(EsupSignatureRuntimeException.class)
                .hasMessageContaining("déjà révoqué");

        verify(fixture.devices, never()).delete(any());
    }

    @Test
    void authenticationDiagnosticsDistinguishFailuresWithoutLeakingCredentials() throws Exception {
        Fixture fixture = new Fixture();
        Logger logger = (Logger) LoggerFactory.getLogger(DssClientDeviceService.class);
        Level previousLevel = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        try {
            String deviceId = "12345678-private-device";
            DssClientHelloMessage request = signedOperation(deviceId, "sensitive-secret", Instant.now().toString(), "revoke");
            assertThat(fixture.service.revokeAuthenticatedDevice(null)).isEmpty();
            request.setSignature(null);
            assertThat(fixture.service.revokeAuthenticatedDevice(request)).isEmpty();
            request = signedOperation(deviceId, "sensitive-secret", Instant.now().toString(), "revoke");
            request.setTimestamp("invalid-clock");
            assertThat(fixture.service.revokeAuthenticatedDevice(request)).isEmpty();
            request.setTimestamp("2000-01-01T00:00:00Z");
            assertThat(fixture.service.revokeAuthenticatedDevice(request)).isEmpty();
            request = signedOperation(deviceId, "sensitive-secret", Instant.now().toString(), "revoke");
            assertThat(fixture.service.revokeAuthenticatedDevice(request)).isEmpty();
            DssClientDeviceRepository.DssClientHelloProjection projection =
                    mock(DssClientDeviceRepository.DssClientHelloProjection.class);
            when(projection.getDeviceId()).thenReturn(deviceId);
            when(projection.getSecretHash()).thenReturn("sensitive-secret");
            when(projection.getStatus()).thenReturn(DssClientDeviceStatus.PENDING);
            when(fixture.devices.findHelloProjectionByDeviceId(deviceId)).thenReturn(Optional.of(projection));
            request.setType("hello");
            assertThat(fixture.service.authenticateHello(request)).isEmpty();
            when(projection.getStatus()).thenReturn(DssClientDeviceStatus.ACTIVE);
            request.setType("revoke");
            request.setSignature("sensitive-invalid-signature");
            assertThat(fixture.service.revokeAuthenticatedDevice(request)).isEmpty();
            request = signedRequest(deviceId, "sensitive-secret");
            assertThat(fixture.service.authenticateHello(request)).isPresent();
            assertThat(fixture.service.authenticateHello(request)).isEmpty();

            List<String> messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
            assertThat(messages).hasSize(8);
            assertThat(messages).anyMatch(message -> message.contains("reason=missing_fields"));
            assertThat(messages).anyMatch(message -> message.contains("reason=invalid_timestamp")
                    && message.contains("timestamp=invalid-clock") && !message.contains("serverTime=null"));
            assertThat(messages).anyMatch(message -> message.contains("timestamp=2000-01-01T00:00:00Z"));
            assertThat(messages).anyMatch(message -> message.contains("reason=device_not_found"));
            assertThat(messages).anyMatch(message -> message.contains("reason=status_not_accepted"));
            assertThat(messages).anyMatch(message -> message.contains("reason=invalid_signature")
                    && message.contains("operation=revoke") && message.contains("device=12345678"));
            assertThat(messages).anyMatch(message -> message.contains("reason=nonce_reused")
                    && message.contains("operation=hello"));
            assertThat(String.join("\n", messages)).doesNotContain("sensitive-secret",
                    "sensitive-invalid-signature", request.getNonce(), request.getSignature(), deviceId);
            assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.WARN);
            assertThat(appender.list.get(7).getLevel()).isEqualTo(Level.DEBUG);
            logger.setLevel(Level.INFO);
            fixture.service.authenticateHello(null);
            assertThat(appender.list).hasSize(8);
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(previousLevel);
            appender.stop();
        }
    }

    @Test
    void futureTimestampRetainsNonceUntilEndOfSignedValidity() throws Exception {
        Fixture fixture = new Fixture();
        DssClientDeviceRepository.DssClientHelloProjection projection =
                mock(DssClientDeviceRepository.DssClientHelloProjection.class);
        when(projection.getDeviceId()).thenReturn("device");
        when(projection.getSecretHash()).thenReturn("secret");
        when(projection.getStatus()).thenReturn(DssClientDeviceStatus.ACTIVE);
        when(fixture.devices.findHelloProjectionByDeviceId("device")).thenReturn(Optional.of(projection));
        Instant future = Instant.now().plusSeconds(110);
        assertThat(fixture.service.authenticateHello(signedRequest("device", "secret", future.toString()))).isPresent();
        verify(fixture.nonces).consume("device", "unique-revocation-nonce", future.plusSeconds(120));
        assertThat(fixture.service.authenticateHello(signedRequest("device", "secret",
                Instant.now().plusSeconds(180).toString()))).isEmpty();
    }

    @Test
    void entityAndListDtoNeverSerializeCredential() throws Exception {
        DssClientDevice device = new DssClientDevice();
        device.setSecretHash("sensitive-secret");
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        assertThat(mapper.writeValueAsString(device)).doesNotContain("secretHash", "sensitive-secret");
        assertThat(mapper.writeValueAsString(
                org.esupportail.esupsignature.dssclient.dto.DssClientDeviceDto.from(device, false)))
                .doesNotContain("secretHash", "sensitive-secret");
    }

    private DssClientHelloMessage signedRequest(String deviceId, String secret) throws Exception {
        return signedRequest(deviceId, secret, Instant.now().toString());
    }

    private DssClientHelloMessage signedRequest(String deviceId, String secret, String timestamp) throws Exception {
        return signedOperation(deviceId, secret, timestamp, "hello");
    }

    private DssClientHelloMessage signedOperation(String deviceId, String secret, String timestamp, String operation) throws Exception {
        String nonce = "unique-revocation-nonce";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(mac.doFinal(
                ("dss-client:v2|" + operation + "|" + deviceId + "|" + timestamp + "|" + nonce).getBytes(StandardCharsets.UTF_8)));
        DssClientHelloMessage request = new DssClientHelloMessage();
        request.setType(operation);
        request.setDeviceId(deviceId);
        request.setTimestamp(timestamp);
        request.setNonce(nonce);
        request.setSignature(signature);
        return request;
    }

    private static class Fixture {
        private final DssClientDeviceRepository devices = mock(DssClientDeviceRepository.class);
        private final DssClientPairingCodeRepository pairingCodes = mock(DssClientPairingCodeRepository.class);
        private final UserService users = mock(UserService.class);
        private final GlobalProperties properties = mock(GlobalProperties.class);
        private final DssClientNonceService nonces = mock(DssClientNonceService.class);
        {
            java.util.Set<String> consumed = java.util.concurrent.ConcurrentHashMap.newKeySet();
            when(nonces.consume(anyString(), anyString(), any())).thenAnswer(invocation ->
                    consumed.add(invocation.getArgument(0) + ":" + invocation.getArgument(1)));
        }
        private final DssClientDeviceService service =
                new DssClientDeviceService(devices, pairingCodes, users, properties, messageSource(), nonces);

        private static ResourceBundleMessageSource messageSource() {
            ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
            messageSource.setBasename("i18n/messages");
            messageSource.setDefaultEncoding("UTF-8");
            return messageSource;
        }
    }
}
