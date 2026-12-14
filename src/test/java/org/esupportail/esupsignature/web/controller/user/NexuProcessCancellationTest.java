package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.esupportail.esupsignature.dssclient.service.DssClientSignatureService;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.service.ReportService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.sign.NexuService;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class NexuProcessCancellationTest {
    private final DssClientDeviceService dssClientDeviceService = mock(DssClientDeviceService.class);
    private final DssClientSignatureService dssClientSignatureService = mock(DssClientSignatureService.class);
    private final NexuProcessController controller = new NexuProcessController(
            mock(PreAuthorizeService.class), mock(NexuService.class), mock(UserService.class),
            mock(SignBookService.class), mock(SignRequestService.class), mock(ReportService.class),
            mock(GlobalProperties.class), dssClientDeviceService, mock(DssClientConnectionRegistry.class), dssClientSignatureService);

    @Test
    void onlyTheDeviceOwnerCanCancelAnAttempt() {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
        assertThat(controller.cancelDssClient("owner", "device", "a".repeat(32)).getStatusCode().value()).isEqualTo(204);
        verify(dssClientSignatureService).cancel("owner", "device", "a".repeat(32));
    }

    @Test
    void foreignOrInactiveDeviceIsRejected() {
        when(dssClientDeviceService.findActiveDevice("other", "device")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.cancelDssClient("other", "device", "a".repeat(32)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(dssClientSignatureService);
    }

    @Test
    void statusPollingReturnsOnlyTheDynamicFragment() {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        assertThat(controller.dssClientDocuments("owner", "device", java.util.List.of(1L), "a".repeat(32), true, model))
                .isEqualTo("fragments/signatures/dss-client-documents :: status");
    }
}
