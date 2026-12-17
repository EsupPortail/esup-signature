package org.esupportail.esupsignature.dssclient.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import eu.europa.esig.dss.model.ToBeSigned;
import org.apache.commons.codec.digest.DigestUtils;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dss.model.*;
import org.esupportail.esupsignature.dssclient.dto.DssClientDocumentDto;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.esupportail.esupsignature.service.utils.sign.NexuService;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DssClientSignatureServiceTest {
    @Test
    void managementPreservesCorrelatedClientErrorsAndUnlocksForRetry() throws Exception {
        Fixture fixture = new Fixture();
        DssClientErrorMessageResolver resolver = new DssClientErrorMessageResolver(fixture.resourceBundleMessageSource);
        when(fixture.errors.toException(any(), anyString(), anyList())).thenAnswer(invocation ->
                resolver.toException(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2)));
        for (String code : List.of("client.busy", "mode.unavailable", "protocol.unsupported", "client.not_authenticated")) {
            when(fixture.registry.sendAndAwait(eq("device"), isNull(), anyString(), anyMap(), any()))
                    .thenReturn(fixture.mapper.createObjectNode().put("type", "error").put("errorCode", code));
            assertThatThrownBy(() -> fixture.service.manageKeystores("device", UUID.randomUUID().toString()))
                    .extracting("errorCode").isEqualTo(code);
        }
    }

    @Test
    void managementSharesTheOperationLockAndReleasesItAfterAcknowledgement() throws Exception {
        Fixture fixture = new Fixture();
        String correlationId = UUID.randomUUID().toString();
        when(fixture.registry.sendAndAwait(eq("device"), isNull(), eq(correlationId), anyMap(), any()))
                .thenAnswer(invocation -> {
                    assertThat(invocation.<Map<String, Object>>getArgument(3)).containsExactlyInAnyOrderEntriesOf(
                            Map.of("type", "local_keystores_manage_request", "correlationId", correlationId));
                    assertThatThrownBy(() -> fixture.service.manageKeystores("device", UUID.randomUUID().toString()))
                            .extracting("errorCode").isEqualTo("client.busy");
                    assertThatThrownBy(() -> fixture.service.addPkcs12("device", UUID.randomUUID().toString()))
                            .extracting("errorCode").isEqualTo("client.busy");
                    assertThatThrownBy(() -> fixture.service.sign("owner", "owner", List.of(1L), "device", null, "attempt", "inventory", "mode"))
                            .isInstanceOf(org.esupportail.esupsignature.exception.EsupSignatureRuntimeException.class)
                            .hasMessage(fixture.documentErrorMessage("busy"));
                    return fixture.mapper.createObjectNode().put("type", "local_keystores_manage_response");
                });
        fixture.service.manageKeystores("device", correlationId);
        fixture.service.manageKeystores("device", correlationId);
        verify(fixture.registry, times(2)).sendAndAwait(eq("device"), isNull(), eq(correlationId), anyMap(), eq(java.time.Duration.ofSeconds(10)));
        when(fixture.registry.getProtocolState("device")).thenReturn("INCOMPATIBLE");
        assertThatThrownBy(() -> fixture.service.manageKeystores("device", correlationId)).extracting("errorCode").isEqualTo("protocol.unsupported");
    }

    @Test
    void knownHashUsesOneStableReadAndIsolatesOriginalBytes() throws Exception {
        Fixture fixture = new Fixture();
        byte[] source;
        try (java.io.InputStream input = new org.springframework.core.io.ClassPathResource(
                "dss-client/sha256-reference.txt").getInputStream()) {
            source = input.readAllBytes();
        }
        MultipartFile file = mock(MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("convention.pdf");
        when(file.getBytes()).thenReturn(source);
        SignatureDocumentForm form = new SignatureDocumentForm();
        form.setDocumentToSign(file);
        List<DssClientDocumentDto> documents = fixture.service.prepareDocuments(form);
        source[0] = 'x';
        assertThat(documents.get(0).getSha256())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(form.getDocumentToSign().getBytes()).isEqualTo("abc".getBytes(StandardCharsets.UTF_8));
        verify(file, times(1)).getBytes();
    }

    @Test
    void invalidNamesAreRejected() throws Exception {
        Fixture fixture = new Fixture();
        for (String name : List.of("", " ", "bad\n.pdf", "x".repeat(256))) {
            SignatureDocumentForm form = scalar(name, "abc");
            assertThatThrownBy(() -> fixture.service.prepareDocuments(form)).hasMessage(fixture.documentErrorMessage("invalid"));
        }
    }

    @Test
    void scalarAndGroupedBatchKeepFileAndSignatureOrder() throws Exception {
        Fixture fixture = new Fixture();
        SignatureMultipleDocumentsForm grouped = new SignatureMultipleDocumentsForm();
        grouped.setDocumentsToSign(List.of(file("convention.pdf", "abc"), file("annexe.pdf", "annexe")));
        fixture.forms.put(1L, grouped);
        fixture.forms.put(2L, scalar("autre.pdf", "autre"));
        fixture.sign(List.of(1L, 2L));
        verify(fixture.registry).retainResult(eq("device"), anyString(), eq("SUCCEEDED"), eq(List.of(0, 1)));
        assertThat(fixture.signMessage.path("dataToSign").size()).isEqualTo(2);
        assertThat(fixture.signMessage.path("documents").size()).isEqualTo(2);
        assertThat(fixture.signMessage.at("/documents/0/0/name").asText()).isEqualTo("convention.pdf");
        assertThat(fixture.signMessage.at("/documents/0/1/name").asText()).isEqualTo("annexe.pdf");
        assertThat(fixture.signMessage.at("/documents/1/0/name").asText()).isEqualTo("autre.pdf");
        assertThat(fixture.signMessage.at("/documents/0/0/sha256").asText())
                .isEqualTo(fixture.dssInputHashes.get(1L).get(0));
        assertThat(fixture.signMessage.at("/documents/0/1/sha256").asText())
                .isEqualTo(fixture.dssInputHashes.get(1L).get(1));
        assertThat(fixture.signMessage.at("/documents/1/0/sha256").asText())
                .isEqualTo(fixture.dssInputHashes.get(2L).get(0));
        DssClientSignatureService.PreparedDocuments metadata =
                fixture.service.getPreparedDocuments("device", List.of(1L, 2L), "attempt");
        assertThat(metadata.getSignatureCount()).isEqualTo(2);
        assertThat(metadata.getFileCount()).isEqualTo(3);
        assertThat(fixture.service.getPreparedDocuments("device", List.of(1L, 2L), "old")).isNull();
        verify(fixture.nexuService).getSignDocumentResponse(eq(1L), any(), same(grouped), eq("owner"));
        org.mockito.InOrder finalizationOrder = inOrder(fixture.registry, fixture.nexuService, fixture.requests);
        finalizationOrder.verify(fixture.registry).startFinalization("device", 2);
        finalizationOrder.verify(fixture.nexuService).getSignDocumentResponse(eq(1L), any(), same(grouped), eq("owner"));
        finalizationOrder.verify(fixture.registry).advanceFinalization("device", 1);
        finalizationOrder.verify(fixture.requests).applyEndOfSignRules(eq(1L), eq("owner"), eq("owner"), any(), eq(""));
        finalizationOrder.verify(fixture.nexuService).getSignDocumentResponse(eq(2L), any(), any(), eq("owner"));
        finalizationOrder.verify(fixture.registry).advanceFinalization("device", 1);
        verify(fixture.nexuService, never()).getAbstractSignatureForm(anyLong());
    }

    @Test
    void threeSignaturesWaitForFinalizationBeforePublishingSuccess() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("first.pdf", "first"));
        fixture.forms.put(2L, scalar("second.pdf", "second"));
        fixture.forms.put(3L, scalar("third.pdf", "third"));
        java.util.concurrent.CountDownLatch finalizing = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch finish = new java.util.concurrent.CountDownLatch(1);
        when(fixture.nexuService.getSignDocumentResponse(eq(1L), any(), any(), eq("owner"))).thenAnswer(invocation -> {
            finalizing.countDown();
            if (!finish.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new IllegalStateException("Finalization test timeout");
            }
            return null;
        });
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            java.util.concurrent.Future<?> signing = executor.submit(() -> fixture.sign(List.of(1L, 2L, 3L)));
            org.junit.jupiter.api.Assertions.assertTrue(finalizing.await(10, java.util.concurrent.TimeUnit.SECONDS));
            assertThat(fixture.signMessage.path("dataToSign")).hasSize(3);
            verify(fixture.registry, never()).retainResult(anyString(), anyString(), anyString(), anyList());
            finish.countDown();
            signing.get(10, java.util.concurrent.TimeUnit.SECONDS);
            verify(fixture.registry).retainResult(eq("device"), anyString(), eq("SUCCEEDED"), eq(List.of(0, 1, 2)));
        } finally {
            finish.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void failedFileIsNotCountedAsFinalized() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("first.pdf", "first"));
        fixture.forms.put(2L, scalar("second.pdf", "second"));
        when(fixture.nexuService.getSignDocumentResponse(eq(2L), any(), any(), eq("owner")))
                .thenThrow(new IllegalStateException("Storage failed"));
        try {
            fixture.sign(List.of(1L, 2L));
            org.junit.jupiter.api.Assertions.fail("Expected finalization failure");
        } catch (org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException exception) {
            assertThat(exception.getSignatureStatus()).isEqualTo("PARTIALLY_SUCCEEDED");
            assertThat(exception.getFinalizedIndexes()).containsExactly(0);
        }
        verify(fixture.registry).retainResult(eq("device"), anyString(), eq("PARTIALLY_SUCCEEDED"), eq(List.of(0)));
        verify(fixture.registry).startFinalization("device", 2);
        verify(fixture.registry, times(1)).advanceFinalization("device", 1);
    }

    @Test
    void scalarDataHasExactlyOneGroupAndKeepsPreviousPdfRevisions() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("signed.pdf", "%PDF-previous-revisions\n%%EOF"));
        fixture.sign(List.of(1L));
        assertThat(fixture.signMessage.path("dataToSign").isTextual()).isTrue();
        assertThat(fixture.signMessage.path("documents").size()).isEqualTo(1);
        assertThat(fixture.signMessage.at("/documents/0").size()).isEqualTo(1);
        assertThat(fixture.signMessage.at("/documents/0/0/sha256").asText())
                .isEqualTo(DigestUtils.sha256Hex("%PDF-previous-revisions\n%%EOF"));
    }

    @Test
    void changedSourceInvalidatesPreparationAndRetryRebuildsTogether() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("document.pdf", "initial"));
        fixture.changeDuringConfirmation = true;
        assertThatThrownBy(() -> fixture.sign(List.of(1L))).hasRootCauseMessage(fixture.documentErrorMessage("changed"));
        assertThat(fixture.service.getPreparedDocuments("device", List.of(1L), "attempt")).isNull();
        verify(fixture.nexuService, never()).getSignDocumentResponse(anyLong(), any(), any(), anyString());
        fixture.changeDuringConfirmation = false;
        fixture.forms.put(1L, scalar("document.pdf", "changed"));
        fixture.sign(List.of(1L));
        assertThat(fixture.signMessage.at("/documents/0/0/sha256").asText()).isEqualTo(DigestUtils.sha256Hex("changed"));
        verify(fixture.nexuService, times(2)).getDataToSign(eq(1L), eq("owner"), any());
    }

    @Test
    void documentReviewPrecedesCertificateAndReusesFrozenFiles() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("document.pdf", "reviewed"));
        fixture.sign(List.of(1L));
        assertThat(fixture.certificateMessage.at("/selectedMode/modeId").asText()).isEqualTo("mode");
        assertThat(fixture.certificateMessage.get("documents")).isEqualTo(fixture.signMessage.get("documents"));
        assertThat(fixture.dssInputHashes.get(1L)).containsExactly(DigestUtils.sha256Hex("reviewed"));
        verify(fixture.nexuService, times(1)).getSignatureForm(eq(1L), eq("owner"), any());
        verify(fixture.registry).clearWorkflow(eq("device"), anyString());
    }

    @Test
    void sourceChangedDuringCertificateSelectionAbortsBeforeCryptographicPreparation() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("document.pdf", "reviewed"));
        fixture.changeDuringCertificate = true;
        assertThatThrownBy(() -> fixture.sign(List.of(1L))).hasMessage(fixture.documentErrorMessage("changed"));
        verify(fixture.nexuService, never()).getDataToSign(anyLong(), anyString(), any());
        assertThat(fixture.service.getPreparedDocuments("device", List.of(1L), "attempt")).isNull();
        verify(fixture.registry).clearWorkflow(eq("device"), anyString());
    }

    @Test
    void cancellationArrivingBeforeSigningPreventsAnyClientRequest() throws Exception {
        Fixture fixture = new Fixture();
        String preparationId = "a".repeat(32);
        fixture.service.cancel("owner", "device", preparationId);
        assertThatThrownBy(() -> fixture.service.sign("owner", "owner", List.of(1L), "device", null, preparationId, "inventory", "mode"))
                .isInstanceOf(org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException.class);
        verify(fixture.registry, never()).sendAndAwait(anyString(), anyString(), anyString(), anyMap(), any());
    }

    @Test
    void staleCancellationDoesNotCancelAnotherAttempt() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("document.pdf", "reviewed"));
        fixture.service.cancel("owner", "device", "a".repeat(32));
        fixture.sign(List.of(1L));
        verify(fixture.nexuService).getSignDocumentResponse(anyLong(), any(), any(), anyString());
    }

    @Test
    void timeoutSendsCancelSessionToTheClient() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("document.pdf", "reviewed"));
        when(fixture.registry.isConnected("device")).thenReturn(true);
        when(fixture.registry.sendAndAwait(anyString(), anyString(), anyString(), anyMap(), any()))
                .thenThrow(new org.esupportail.esupsignature.exception.EsupSignatureRuntimeException(
                        "timeout", new java.util.concurrent.TimeoutException()));
        assertThatThrownBy(() -> fixture.sign(List.of(1L))).isInstanceOf(RuntimeException.class);
        org.mockito.ArgumentCaptor<Map<String, Object>> message = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(fixture.registry).send(eq("device"), message.capture());
        assertThat(message.getValue()).containsEntry("type", "cancel_session").containsKey("sessionId");
        verify(fixture.nexuService, never()).getSignDocumentResponse(anyLong(), any(), any(), anyString());
    }

    @Test
    void cancellationDuringCertificateSelectionStopsTheBatch() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("document.pdf", "reviewed"));
        fixture.cancelDuringCertificate = true;
        assertThatThrownBy(() -> fixture.service.sign("owner", "owner", List.of(1L), "device", null, "a".repeat(32), "inventory", "mode"))
                .isInstanceOf(org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException.class);
        verify(fixture.registry).cancelSession(eq("device"), anyString());
        verify(fixture.nexuService, never()).getDataToSign(anyLong(), anyString(), any());
    }

    private static DssMultipartFile file(String name, String content) {
        return new DssMultipartFile("input", name, "application/pdf", content.getBytes(StandardCharsets.UTF_8));
    }

    private static SignatureDocumentForm scalar(String name, String content) {
        SignatureDocumentForm form = new SignatureDocumentForm();
        form.setDocumentToSign(file(name, content));
        return form;
    }

    @Test
    void lastBusinessRuleFailureCannotProduceAPartialResultContainingTheWholeBatch() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("document.pdf", "document"));
        when(fixture.requests.applyEndOfSignRules(anyLong(), anyString(), anyString(), any(), anyString()))
                .thenThrow(new IllegalStateException("Business rule failed"));
        assertThatThrownBy(() -> fixture.sign(List.of(1L))).hasRootCauseMessage("Business rule failed");
        verify(fixture.registry).retainResult(eq("device"), anyString(), eq("FAILED"), eq(List.of()));
        verify(fixture.registry, never()).send(anyString(), any());
    }

    @Test
    void incompatibleClientCannotStartSigning() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.registry.getProtocolState("device")).thenReturn("INCOMPATIBLE");
        assertThatThrownBy(() -> fixture.sign(List.of(1L)))
                .isInstanceOf(org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException.class)
                .extracting("errorCode").isEqualTo("protocol.unsupported");
        verify(fixture.registry, never()).sendAndAwait(any(), any(), any(), anyMap(), any());
    }

    @Test
    void cryptographicFailureDoesNotFinalizeAnyDocument() throws Exception {
        Fixture fixture = new Fixture();
        fixture.forms.put(1L, scalar("first.pdf", "first"));
        fixture.forms.put(2L, scalar("second.pdf", "second"));
        when(fixture.registry.sendAndAwait(anyString(), anyString(), anyString(), argThat(message ->
                message != null && "sign_request".equals(message.get("type"))), any()))
                .thenReturn(fixture.mapper.createObjectNode().put("type", "error").put("errorCode", "token.removed").put("failedIndex", 1));
        assertThatThrownBy(() -> fixture.sign(List.of(1L, 2L))).isInstanceOf(RuntimeException.class);
        verify(fixture.nexuService, never()).getSignDocumentResponse(anyLong(), any(), any(), anyString());
        verify(fixture.registry, never()).retainResult(anyString(), anyString(), anyString(), anyList());
    }

    @Test
    void discoveryAndPkcs12CommandsUseSessionlessCorrelationsAndValidateInventory() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.registry.sendAndAwait(eq("device"), isNull(), anyString(), anyMap(), any()))
                .thenReturn(fixture.mapper.readTree("""
                        {"type":"local_modes_response","inventoryId":"inventory","canAddPkcs12":true,
                         "modes":[{"modeId":"mode","kind":"FUTURE_KIND","displayName":"Local", "availability":"REQUIRES_INTERACTION"}]}
                        """));
        assertThat(fixture.service.localModes("device").path("modes").size()).isEqualTo(1);
        when(fixture.registry.sendAndAwait(eq("device"), isNull(), anyString(), anyMap(), any()))
                .thenReturn(fixture.mapper.readTree("""
                        {"type":"local_modes_response","inventoryId":"inventory","canAddPkcs12":true,"modes":[{}]}
                        """));
        assertThatThrownBy(() -> fixture.service.localModes("device")).extracting("errorCode").isEqualTo("protocol.invalid");
        String correlationId = UUID.randomUUID().toString();
        when(fixture.registry.sendAndAwait(eq("device"), isNull(), eq(correlationId), anyMap(), any()))
                .thenReturn(fixture.mapper.createObjectNode().put("type", "local_pkcs12_add_response").put("modeId", "new-mode"));
        fixture.service.addPkcs12("device", correlationId);
        fixture.service.cancelPkcs12("device", correlationId);
        org.mockito.ArgumentCaptor<Map<String, Object>> cancellation = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(fixture.registry).send(eq("device"), cancellation.capture());
        assertThat(cancellation.getValue()).containsEntry("targetCorrelationId", correlationId)
                .containsEntry("type", "local_pkcs12_add_cancel");
        assertThat(cancellation.getValue().get("correlationId")).isNotEqualTo(correlationId);
    }

    private static class Fixture {
        private final DssClientConnectionRegistry registry = mock(DssClientConnectionRegistry.class);
        private final DssClientDeviceService devices = mock(DssClientDeviceService.class);
        private final NexuService nexuService = mock(NexuService.class);
        private final SignRequestService requests = mock(SignRequestService.class);
        private final SignRequestRepository repository = mock(SignRequestRepository.class);
        private final DssClientErrorMessageResolver errors = mock(DssClientErrorMessageResolver.class);
        private final PreAuthorizeService authorization = mock(PreAuthorizeService.class);
        private final Map<Long, AbstractSignatureForm> forms = new HashMap<>();
        private final DssClientSignatureService service;
        private final ObjectMapper mapper = new ObjectMapper();
        private ObjectNode signMessage;
        private ObjectNode certificateMessage;
        private boolean changeDuringCertificate;
        private boolean cancelDuringCertificate;
        private final Map<Long, List<String>> dssInputHashes = new HashMap<>();
        private String source = "initial";
        private boolean changeDuringConfirmation;

        private final ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();

        private String documentErrorMessage(String code) {
            return resourceBundleMessageSource.getMessage("dssclient.documents." + code, null, Locale.getDefault());
        }

        private Fixture() throws Exception {
            resourceBundleMessageSource.setBasename("i18n/messages");
            resourceBundleMessageSource.setDefaultEncoding("UTF-8");
            service = new DssClientSignatureService(registry, devices, nexuService, requests,
                    mock(SignBookService.class), mock(ReportService.class), authorization, repository,
                    errors, mock(GlobalProperties.class), resourceBundleMessageSource);
            when(devices.findActiveDevice("owner", "device")).thenReturn(Optional.of(new DssClientDevice()));
            when(registry.getProtocolState("device")).thenReturn("COMPATIBLE");
            when(registry.findConnectedDevices("owner")).thenReturn(List.of("device"));
            when(authorization.signRequestSign(anyLong(), eq("owner"), eq("owner"))).thenReturn(true);
            when(repository.findById(anyLong())).thenAnswer(invocation -> Optional.of(mock(SignRequest.class)));
            when(requests.getToSignDocuments(anyLong())).thenAnswer(invocation -> {
                Document document = mock(Document.class);
                when(document.getFileName()).thenReturn("source.pdf");
                return List.of(document);
            });
            when(nexuService.getSourceFingerprints(anyLong())).thenAnswer(invocation -> List.of(DigestUtils.sha256Hex(source)));
            when(nexuService.getSignatureForm(anyLong(), anyString(), any())).thenAnswer(invocation -> forms.get(invocation.getArgument(0)));
            when(nexuService.getDataToSign(anyLong(), anyString(), any())).thenAnswer(invocation -> {
                AbstractSignatureForm form = invocation.getArgument(2);
                List<MultipartFile> files = new ArrayList<>();
                if (form instanceof SignatureMultipleDocumentsForm multipleDocumentsForm) {
                    files.addAll(multipleDocumentsForm.getDocumentsToSign());
                } else {
                    files.add(((SignatureDocumentForm) form).getDocumentToSign());
                }
                List<String> hashes = new ArrayList<>();
                for (MultipartFile file : files) {
                    hashes.add(DigestUtils.sha256Hex(file.getBytes()));
                }
                dssInputHashes.put(invocation.getArgument(0), hashes);
                return new ToBeSigned(new byte[]{1, 2, 3});
            });
            when(requests.applyEndOfSignRules(anyLong(), anyString(), anyString(), any(), anyString())).thenReturn(StepStatus.last_end);
            when(errors.resolveServerError(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(registry.sendAndAwait(anyString(), anyString(), anyString(), anyMap(), any())).thenAnswer(invocation -> {
                Map<String, Object> message = invocation.getArgument(3);
                if (message == null) return null;
                ObjectNode response = mapper.createObjectNode();
                response.put("sessionId", (String) message.get("sessionId"));
                if ("certificate_request".equals(message.get("type"))) {
                    if (cancelDuringCertificate) {
                        service.cancel("owner", "device", "a".repeat(32));
                    }
                    certificateMessage = mapper.valueToTree(message);
                    assertThat(certificateMessage.path("documents").isArray()).isTrue();
                    assertThat(certificateMessage.path("documents").size()).isEqualTo(forms.size());
                    if (changeDuringCertificate) {
                        source = "changed";
                    }
                    response.put("type", "certificate_response");
                    response.put("certificate", "AQ==");
                    response.put("encryptionAlgorithm", "RSA");
                } else {
                    signMessage = mapper.valueToTree(message);
                    response.put("type", "sign_response");
                    if (forms.size() == 1) {
                        response.put("signatureValue", "AQ==");
                    } else {
                        com.fasterxml.jackson.databind.node.ArrayNode values = response.putArray("signatureValues");
                        for (int index = 0; index < forms.size(); index++) {
                            values.add("AQ==");
                        }
                    }
                    if (changeDuringConfirmation) {
                        source = "changed";
                    }
                }
                return response;
            });
        }

        private void sign(List<Long> ids) {
            service.sign("owner", "owner", ids, "device", null, "attempt", "inventory", "mode");
        }
    }
}
