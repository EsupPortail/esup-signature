package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.esupportail.esupsignature.dssclient.service.DssClientSignatureService;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.sign.NexuService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ui.ExtendedModelMap;
import java.util.Optional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class NexuKeystoresManageTest {
    private final DssClientSignatureService dssClientSignatureService = mock(DssClientSignatureService.class);
    private final DssClientConnectionRegistry dssClientConnectionRegistry = mock(DssClientConnectionRegistry.class);
    private final DssClientDeviceService dssClientDeviceService = mock(DssClientDeviceService.class);
    private final NexuProcessController controller = new NexuProcessController(mock(PreAuthorizeService.class), mock(NexuService.class),
            mock(UserService.class), mock(SignBookService.class), mock(SignRequestService.class), mock(ReportService.class),
            mock(GlobalProperties.class), dssClientDeviceService, dssClientConnectionRegistry, dssClientSignatureService);

    @Test
    void openingAcknowledgementDoesNotRefreshInventoryAndRenewsCorrelation() {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
        when(dssClientConnectionRegistry.getProtocolState("device")).thenReturn("COMPATIBLE");
        ExtendedModelMap model = new ExtendedModelMap();
        String correlationId = UUID.randomUUID().toString();
        assertThat(controller.manageDssClientKeystores("owner", "device", correlationId, model))
                .isEqualTo("fragments/signatures/dss-client-modes :: manage");
        assertThat(model.get("manageMessage")).isEqualTo("dssclient.manage.opened");
        assertThat(model.get("manageCorrelationId")).isNotEqualTo(correlationId);
        verify(dssClientSignatureService).manageKeystores("device", correlationId);
        verify(dssClientSignatureService, never()).localModes(anyString());
        controller.dssClientModes("owner", "device", new ExtendedModelMap());
        verify(dssClientSignatureService).localModes("device");
    }

    @ParameterizedTest
    @ValueSource(strings = {"client.busy", "mode.unavailable", "protocol.unsupported", "client.not_authenticated"})
    void managementErrorsUseTheirTranslatedFeedback(String code) {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
        doThrow(new DssClientSignatureException(code, "error", null)).when(dssClientSignatureService).manageKeystores(anyString(), anyString());
        ExtendedModelMap model = new ExtendedModelMap();
        controller.manageDssClientKeystores("owner", "device", UUID.randomUUID().toString(), model);
        assertThat(model.get("manageError")).isEqualTo("dssclient.manage." + code);
        assertThat(model).doesNotContainKey("manageMessage");
    }

    @Test
    void foreignDevicesCannotOpenManagement() {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.manageDssClientKeystores("owner", "device", UUID.randomUUID().toString(), new ExtendedModelMap()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verifyNoInteractions(dssClientSignatureService);
    }
}
