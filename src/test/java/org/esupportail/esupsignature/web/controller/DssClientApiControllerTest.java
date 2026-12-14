package org.esupportail.esupsignature.web.controller;

import org.esupportail.esupsignature.dssclient.dto.DssClientPairRequest;
import org.esupportail.esupsignature.dssclient.dto.DssClientPairResponse;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class DssClientApiControllerTest {
    @Test
    void pairingCredentialResponseMustNotBeCached() {
        DssClientDeviceService deviceService = mock(DssClientDeviceService.class);
        DssClientPairRequest request = new DssClientPairRequest();
        when(deviceService.pairClient(request.getPairingUrlOrCode(), request)).thenReturn(
                new DssClientDeviceService.PairingResult("device", "secret", "wss://localhost/dss-client/ws"));
        DssClientApiController controller = new DssClientApiController(deviceService,
                mock(DssClientConnectionRegistry.class));

        ResponseEntity<DssClientPairResponse> response = controller.pair(request);

        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().getSecret()).isEqualTo("secret");
    }
}
