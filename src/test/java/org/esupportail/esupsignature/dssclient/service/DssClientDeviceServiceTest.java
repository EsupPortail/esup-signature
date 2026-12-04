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
        DssClientHelloMessage request = signedRequest("device", "secret");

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

    private DssClientHelloMessage signedRequest(String deviceId, String secret) throws Exception {
        String timestamp = Instant.now().toString();
        String nonce = "unique-revocation-nonce";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(mac.doFinal(
                (deviceId + "|" + timestamp + "|" + nonce).getBytes(StandardCharsets.UTF_8)));
        DssClientHelloMessage request = new DssClientHelloMessage();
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
        private final DssClientDeviceService service =
                new DssClientDeviceService(devices, pairingCodes, users, properties);
    }
}
