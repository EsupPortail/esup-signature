package org.esupportail.esupsignature.service;

import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.service.utils.metric.CustomMetricsService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SignRequestServicePdfAConversionTest {

    @Test
    void assignsADistinctLayerToEveryActionAndUsesItsUuidForTheProof() throws Exception {
        Fixture fixture = new Fixture(false, false);
        fixture.request.getSignRequestParams().get(0).setRecipientId(101L);
        fixture.sign();
        fixture.request.getSignRequestParams().get(0).setRecipientId(102L);
        fixture.sign();
        org.mockito.ArgumentCaptor<String> layers = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<String> proofs = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(fixture.pdfService, times(2)).stampImagesAndFillFormIncrementally(any(), eq(fixture.request),
                anyList(), any(), any(), anyBoolean(), layers.capture(), proofs.capture(), anyString(), anyMap(), isNull());
        org.junit.jupiter.api.Assertions.assertNotEquals(layers.getAllValues().get(0), layers.getAllValues().get(1));
        org.junit.jupiter.api.Assertions.assertTrue(layers.getAllValues().get(0).startsWith("layer_12_recipients_101_action_"));
        org.junit.jupiter.api.Assertions.assertTrue(layers.getAllValues().get(1).startsWith("layer_12_recipients_102_action_"));
        for (int index = 0; index < 2; index++) {
            org.junit.jupiter.api.Assertions.assertTrue(layers.getAllValues().get(index)
                    .endsWith("_action_" + proofs.getAllValues().get(index)));
        }
    }

    @Test
    void convertsBeforeTheFirstLayerAndProofEvenWhenOtherSignersRemain() throws Exception {
        Fixture fixture = new Fixture(false, false);
        fixture.step.setConvertToPDFA(true);
        fixture.step.setAllSignToComplete(true);
        fixture.sign();

        org.mockito.InOrder order = inOrder(fixture.pdfService);
        order.verify(fixture.pdfService).writeMetadatas(eq(fixture.source), eq("test.pdf"), eq(fixture.request), anyList());
        order.verify(fixture.pdfService).convertToPDFA(fixture.metadata);
        order.verify(fixture.pdfService).stampImagesAndFillFormIncrementally(eq(fixture.converted), eq(fixture.request),
                anyList(), any(), any(), anyBoolean(), anyString(), anyString(), anyString(), anyMap(), isNull());
        order.verify(fixture.pdfService).appendSimpleSignatureProof(eq(fixture.stamped), any());
        verify(fixture.pdfService, times(1)).convertToPDFA(any(byte[].class));
    }

    @Test
    void neverConvertsAnExistingSimpleProofDuringAVisa() throws Exception {
        Fixture fixture = new Fixture(true, false);
        fixture.step.setSignType(SignType.hiddenVisa);
        fixture.sign();

        verify(fixture.pdfService, never()).writeMetadatas(any(byte[].class), anyString(), any(), anyList());
        verify(fixture.pdfService, never()).convertToPDFA(any(byte[].class));
    }

    @Test
    void neverConvertsAnExistingDigitalSignature() throws Exception {
        Fixture fixture = new Fixture(false, true);
        fixture.sign();

        verify(fixture.pdfService, never()).writeMetadatas(any(byte[].class), anyString(), any(), anyList());
        verify(fixture.pdfService, never()).convertToPDFA(any(byte[].class));
    }

    @Test
    void respectsTheWorkflowConversionSetting() throws Exception {
        Fixture fixture = new Fixture(false, false);
        fixture.step.setConvertToPDFA(false);
        fixture.sign();

        verify(fixture.pdfService, never()).convertToPDFA(any(byte[].class));
    }

    @Test
    void fillsAssociatedFormWithoutConversionOrNormalization() throws Exception {
        Fixture fixture = new Fixture(false, false);
        Data data = new Data();
        Form form = new Form();
        data.setForm(form);
        Map<String, String> fields = Map.of("name", "Signer");
        when(fixture.pdfService.stampImagesAndFillFormIncrementally(any(byte[].class), any(), anyList(), any(), any(),
                anyBoolean(), anyString(), anyString(), anyString(), eq(fields), eq(form))).thenReturn(fixture.stamped);

        fixture.service.sign(fixture.request, null, null, null, data, fields,
                "signer@example.org", "signer@example.org", null, null, false);

        verify(fixture.pdfService, never()).convertToPDFA(any(byte[].class));
        verify(fixture.pdfService, never()).writeMetadatas(any(byte[].class), anyString(), any(), anyList());
        verify(fixture.pdfService, never()).normalizePDF(any(byte[].class), anyBoolean(), anyBoolean());
        verify(fixture.pdfService).stampImagesAndFillFormIncrementally(eq(fixture.source), eq(fixture.request),
                anyList(), any(), any(), anyBoolean(), anyString(), anyString(), anyString(), eq(fields), eq(form));
        verify(fixture.pdfService).appendSimpleSignatureProof(eq(fixture.stamped), any());
    }

    @Test
    void preservesRequestFormEvenWithoutSubmittedFields() throws Exception {
        Fixture fixture = new Fixture(false, false);
        Data data = new Data();
        data.setForm(new Form());
        fixture.request.setData(data);

        fixture.service.sign(fixture.request, null, null, null, null, null,
                "signer@example.org", "signer@example.org", null, null, false);

        verify(fixture.pdfService, never()).convertToPDFA(any(byte[].class));
        verify(fixture.pdfService, never()).normalizePDF(any(byte[].class), anyBoolean(), anyBoolean());
        verify(fixture.pdfService).stampImagesAndFillFormIncrementally(eq(fixture.source), eq(fixture.request),
                anyList(), any(), any(), anyBoolean(), anyString(), anyString(), anyString(), anyMap(), isNull());
    }

    private static class Fixture {
        private final byte[] source = "original".getBytes(StandardCharsets.US_ASCII);
        private final byte[] metadata = "metadata".getBytes(StandardCharsets.US_ASCII);
        private final byte[] converted = "converted".getBytes(StandardCharsets.US_ASCII);
        private final byte[] stamped = "stamped".getBytes(StandardCharsets.US_ASCII);
        private final PdfService pdfService = mock(PdfService.class);
        private final LiveWorkflowStep step = new LiveWorkflowStep();
        private final SignRequest request = new SignRequest();
        private final SignRequestService service;

        private Fixture(boolean hasSimpleProof, boolean hasDigitalSignature) throws Exception {
            GlobalProperties properties = new GlobalProperties();
            properties.setRootUrl("https://signature.example.org");
            UserService users = mock(UserService.class);
            User user = new User();
            user.setEppn("signer@example.org");
            when(users.getByEppn(user.getEppn())).thenReturn(user);
            when(users.getRoles(user.getEppn())).thenReturn(Set.of());
            DssSignatureValidationService validation = mock(DssSignatureValidationService.class);
            Reports reports = mock(Reports.class);
            SimpleReport simpleReport = mock(SimpleReport.class);
            when(reports.getSimpleReport()).thenReturn(simpleReport);
            when(simpleReport.getSignatureIdList()).thenReturn(hasDigitalSignature ? List.of("digital-signature") : List.of());
            when(validation.validatePdf(any(InputStream.class))).thenReturn(reports);
            when(pdfService.readSimpleSignatureProofs(source)).thenReturn(hasSimpleProof ? List.of(new SimpleSignatureProof()) : List.of());
            when(pdfService.writeMetadatas(any(byte[].class), anyString(), any(), anyList())).thenReturn(metadata);
            when(pdfService.convertToPDFA(any(byte[].class))).thenReturn(converted);
            when(pdfService.stampImagesAndFillFormIncrementally(any(byte[].class), any(), anyList(), any(), any(),
                    anyBoolean(), anyString(), anyString(), anyString(), anyMap(), isNull())).thenReturn(stamped);
            when(pdfService.appendSimpleSignatureProof(any(byte[].class), any())).thenReturn(stamped);
            FileService files = mock(FileService.class);
            when(files.getFileChecksum(any(InputStream.class))).thenReturn("digest");
            when(files.getExtension("test.pdf")).thenReturn("pdf");
            service = spy(new SignRequestService(properties, null, null, null, null, pdfService,
                mock(DocumentService.class), mock(CustomMetricsService.class), users, null, null,
                null, mock(AuditTrailService.class), null, null, null,
                null, files, null, null, mock(SignRequestParamsService.class),
                validation, null, null, null, null,
                null, null, null, null));
            step.setId(12L);
            step.setSignType(SignType.signature);
            step.setAllSignToComplete(false);
            step.setConvertToPDFA(true);
            LiveWorkflow workflow = new LiveWorkflow();
            workflow.setCurrentStep(step);
            workflow.setLiveWorkflowSteps(List.of(step));
            SignBook book = new SignBook();
            book.setLiveWorkflow(workflow);
            request.setId(42L);
            request.setTitle("Test");
            request.setToken("request-token");
            request.setAuditTrail(new AuditTrail());
            request.setParentSignBook(book);
            SignRequestParams params = new SignRequestParams();
            params.setSignImageNumber(0);
            request.getSignRequestParams().add(params);
            Document document = mock(Document.class);
            when(document.isPdf()).thenReturn(true);
            when(document.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(source));
            when(document.getFileName()).thenReturn("test.pdf");
            when(document.getContentType()).thenReturn("application/pdf");
            doReturn(List.of(document)).when(service).getToSignDocuments(42L);
            doReturn(null).when(service).applyEndOfSignRules(eq(42L), anyString(), anyString(), any(SignType.class), isNull());
        }

        private void sign() throws Exception {
            service.sign(request, null, null, null, null, null, "signer@example.org", "signer@example.org", null, null, true);
        }
    }
}
