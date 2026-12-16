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
    private final DssClientConnectionRegistry dssClientConnectionRegistry = mock(DssClientConnectionRegistry.class);
    private final NexuProcessController controller = new NexuProcessController(
            mock(PreAuthorizeService.class), mock(NexuService.class), mock(UserService.class),
            mock(SignBookService.class), mock(SignRequestService.class), mock(ReportService.class),
            mock(GlobalProperties.class), dssClientDeviceService, dssClientConnectionRegistry, dssClientSignatureService);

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

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"documents_review,0,0", "certificate_selection,0,0", "preparing,0,0", "signing,0,0", "signing,1,1", "finalizing,0,2"})
    void signatureCounterIsAvailableThroughoutTheWorkflow(String phase, int clientCompleted, int expectedCompleted) {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
        DssClientSignatureService.PreparedDocuments preparedDocuments = mock(DssClientSignatureService.PreparedDocuments.class);
        when(preparedDocuments.getSignatureCount()).thenReturn(2);
        when(dssClientSignatureService.getPreparedDocuments("device", java.util.List.of(1L, 2L), "attempt")).thenReturn(preparedDocuments);
        when(dssClientConnectionRegistry.getWorkflow("device")).thenReturn(java.util.Map.of("phase", phase));
        when(dssClientConnectionRegistry.getSignatureProgress("device")).thenReturn(java.util.Map.of("completed", clientCompleted));
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        controller.dssClientDocuments("owner", "device", java.util.List.of(1L, 2L), "attempt", true, model);
        assertThat(model.get("completedSignatureCount")).isEqualTo(expectedCompleted);
    }
    @Test
    void finalizationExposesRealFileProgressForHtmx() {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
        DssClientSignatureService.PreparedDocuments preparedDocuments = mock(DssClientSignatureService.PreparedDocuments.class);
        when(dssClientSignatureService.getPreparedDocuments("device", java.util.List.of(1L), "attempt")).thenReturn(preparedDocuments);
        when(dssClientConnectionRegistry.getWorkflow("device")).thenReturn(java.util.Map.of(
                "phase", "finalizing", "finalizedDocuments", 2, "totalDocuments", 3));
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        controller.dssClientDocuments("owner", "device", java.util.List.of(1L), "attempt", true, model);
        assertThat(model).containsEntry("finalizedDocuments", 2).containsEntry("totalDocuments", 3)
                .containsEntry("finalizationPercent", 66).containsEntry("statusOnly", true)
                .containsEntry("finalizationSwapOob", "true");
    }

    @Test
    void initialDocumentsDoNotRequestAnOutOfBandSwap() {
        when(dssClientDeviceService.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        assertThat(controller.dssClientDocuments("owner", "device", java.util.List.of(1L), "attempt", false, model))
                .isEqualTo("fragments/signatures/dss-client-documents :: documents");
        assertThat(model).doesNotContainKey("finalizationSwapOob");
    }

}
