package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SignRequestServiceIncrementalImportTest {

    @Test
    void preservesIncrementalHistoryWhenImportingBytesFromAnotherRequest() throws Exception {
        byte[] source = "%PDF-incremental-proof".getBytes();
        ImportFixture fixture = createFixture(source);

        fixture.service.addDocToSignRequestFromBytes(fixture.signRequest, source, "signed.pdf",
                "application/pdf", true, false, 0, new ArrayList<>(), null, false);

        assertThat(fixture.savedBytes.get()).isEqualTo(source);
        verify(fixture.pdfService, never()).normalizePDF(any(byte[].class), anyBoolean(), anyBoolean());
        verify(fixture.pdfService, never()).removeSignField(any(InputStream.class), any(), anyBoolean());
        verify(fixture.signRequestParamsService).scanSignatureFields(any(InputStream.class),
                isNull(OutputStream.class), anyInt(), isNull(), anyBoolean(), anyBoolean());
    }

    @Test
    void preservesIncrementalHistoryWhenUploadingIntoAnotherRequest() throws Exception {
        byte[] source = "%PDF-incremental-proof".getBytes();
        ImportFixture fixture = createFixture(source);
        MockMultipartFile file = new MockMultipartFile("multipartFiles", "signed.pdf",
                "application/pdf", source);

        fixture.service.addDocsToSignRequest(fixture.signRequest, true, false, 0,
                new ArrayList<>(), null, false, file);

        assertThat(fixture.savedBytes.get()).isEqualTo(source);
        verify(fixture.pdfService, never()).normalizePDF(any(byte[].class), anyBoolean(), anyBoolean());
        verify(fixture.pdfService, never()).removeSignField(any(InputStream.class), any(), anyBoolean());
        verify(fixture.signRequestParamsService).scanSignatureFields(any(InputStream.class),
                isNull(OutputStream.class), anyInt(), isNull(), anyBoolean(), anyBoolean());
    }

    private ImportFixture createFixture(byte[] source) throws Exception {
        PdfService pdfService = mock(PdfService.class);
        DocumentService documentService = mock(DocumentService.class);
        SignRequestParamsService signRequestParamsService = mock(SignRequestParamsService.class);
        DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofId("proof-id");
        when(pdfService.readSimpleSignatureProofs(source)).thenReturn(List.of(proof));
        when(pdfService.checkPDFA(source, true)).thenReturn(List.of());
        when(signRequestParamsService.scanSignatureFields(any(InputStream.class), isNull(OutputStream.class),
                anyInt(), isNull(), anyBoolean(), anyBoolean())).thenReturn(List.of());
        AtomicReference<byte[]> savedBytes = new AtomicReference<>();
        when(documentService.createDocument(any(InputStream.class), any(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    InputStream inputStream = invocation.getArgument(0);
                    savedBytes.set(inputStream.readAllBytes());
                    return new Document();
                });
        SignRequestService service = new SignRequestService(null, null, null, null, null, pdfService,
                documentService, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, signRequestParamsService,
                validationService, null, null, null, null,
                null, null, null, null);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(liveWorkflow);
        SignRequest signRequest = new SignRequest();
        signRequest.setParentSignBook(signBook);
        return new ImportFixture(service, pdfService, signRequestParamsService, signRequest, savedBytes);
    }

    private static class ImportFixture {

        private final SignRequestService service;
        private final PdfService pdfService;
        private final SignRequestParamsService signRequestParamsService;
        private final SignRequest signRequest;
        private final AtomicReference<byte[]> savedBytes;

        private ImportFixture(SignRequestService service, PdfService pdfService,
                              SignRequestParamsService signRequestParamsService, SignRequest signRequest,
                              AtomicReference<byte[]> savedBytes) {
            this.service = service;
            this.pdfService = pdfService;
            this.signRequestParamsService = signRequestParamsService;
            this.signRequest = signRequest;
            this.savedBytes = savedBytes;
        }
    }
}
