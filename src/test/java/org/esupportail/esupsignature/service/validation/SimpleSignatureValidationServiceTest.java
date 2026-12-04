package org.esupportail.esupsignature.service.validation;

import org.esupportail.esupsignature.service.LogService;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquare;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

class SimpleSignatureValidationServiceTest {

    @Test
    void writesAllSignatureObjectsInOneIncrementalRevision() throws Exception {
        String proofId = "77ef5b55-fe82-43b7-b5c3-91b5babe6904";
        String issuer = "https://signature.example.org";
        FileService fileService = mock(FileService.class);
        byte[] image = createPng();
        when(fileService.getDefaultImage(anyString(), anyString(), anyString(), anyBoolean()))
                .thenAnswer(invocation -> new ByteArrayInputStream(image));
        GlobalProperties properties = new GlobalProperties();
        properties.setRootUrl(issuer);
        LogService pdfLogService = mock(LogService.class);
        when(pdfLogService.getIp()).thenReturn("127.0.0.1");
        PdfService pdfService = new PdfService(null, fileService, properties, pdfLogService, null);
        SignRequest signRequest = createSignRequest();
        SignRequestParams params = new SignRequestParams();
        params.setSignPageNumber(1);
        params.setxPos(20);
        params.setyPos(20);
        params.setSignWidth(120);
        params.setSignHeight(60);
        User signer = new User();
        signer.setFirstname("Ada");
        signer.setName("Lovelace");
        signer.setEmail("ada@example.org");
        byte[] initialPdf = createPdf();

        byte[] signedRevision = pdfService.stampImagesIncrementally(initialPdf, signRequest,
                List.of(params), signer, new Date(123456789L), false, "layer_12", proofId, issuer);

        assertThat(signedRevision).startsWith(initialPdf);
        assertThat(pdfService.containsSimpleSignatureToken(signedRevision, proofId)).isTrue();
        try (PDDocument document = Loader.loadPDF(signedRevision)) {
            assertThat(document.getDocumentCatalog().getOCProperties().getGroupNames())
                    .containsExactly("layer_12");
        }
    }

    @Test
    void preservesAnExistingProofWhenAddingThePadesVisualIncrementally() throws Exception {
        String proofId = "3af8f0d4-f820-4dda-b0d8-f9872bbd32fa";
        String issuer = "https://signature.example.org";
        FileService fileService = mock(FileService.class);
        byte[] image = createPng();
        when(fileService.getDefaultImage(anyString(), anyString(), anyString(), anyBoolean()))
                .thenAnswer(invocation -> new ByteArrayInputStream(image));
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        GlobalProperties properties = new GlobalProperties();
        properties.setRootUrl(issuer);
        LogService pdfLogService = mock(LogService.class);
        when(pdfLogService.getIp()).thenReturn("127.0.0.1");
        PdfService pdfService = new PdfService(null, fileService, properties, pdfLogService, null);
        SignRequestParams params = new SignRequestParams();
        params.setSignPageNumber(1);
        params.setxPos(20);
        params.setyPos(20);
        params.setSignWidth(120);
        params.setSignHeight(60);
        User signer = new User();
        signer.setFirstname("Ada");
        signer.setName("Lovelace");
        signer.setEmail("ada@example.org");
        SignRequest signRequest = createSignRequest();
        byte[] signedRevision = pdfService.stampImagesIncrementally(createPdf(), signRequest,
                List.of(params), signer, new Date(123456789L), false, "layer_11", proofId, issuer);
        byte[] pdfWithProof = pdfService.appendSimpleSignatureProof(
                signedRevision, createProof(signedRevision, proofId, issuer));

        byte[] padesInput = pdfService.stampImageIncrementally(pdfWithProof, signRequest, params,
                1, signer, new Date(123456789L), false, true, "layer_12");

        assertThat(padesInput).startsWith(pdfWithProof);
        assertThat(pdfService.readSimpleSignatureProofs(padesInput)).singleElement()
                .satisfies(proof -> assertThat(proof.getProofId()).isEqualTo(proofId));
        SimpleSignatureValidationService validationService = spy(new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null));
        doReturn(SimpleSignatureValidationService.VerificationResult.VERIFIED)
                .when(validationService).verifyIssuer(any());
        assertThat(validationService.validate(padesInput)).singleElement().satisfies(result -> {
            assertThat(result.getStatus()).isEqualTo(SimpleSignatureValidationStatus.VERIFIED);
            assertThat(result.getSigner()).isEqualTo("Ada Lovelace");
            assertThat(result.getEmail()).isEqualTo("ada@example.org");
        });
    }

    @Test
    void preservesEachSignedRevisionWhenFormFieldsAreFilledAcrossSteps() throws Exception {
        String issuer = "https://signature.example.org";
        String firstProofId = "9c907d26-c901-4cb9-952b-c01d33d2e626";
        String secondProofId = "a5e2bef5-5e69-4388-9fe6-b8de7f368b9d";
        FileService fileService = mock(FileService.class);
        byte[] image = createPng();
        when(fileService.getDefaultImage(anyString(), anyString(), anyString(), anyBoolean()))
                .thenAnswer(invocation -> new ByteArrayInputStream(image));
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        PdfService pdfService = new PdfService(null, fileService, new GlobalProperties(), mock(LogService.class), null);
        SignRequest signRequest = createSignRequest();
        SignRequestParams params = createSignatureParams();
        User signer = createSigner();

        byte[] firstRevision = pdfService.stampImagesAndFillFormIncrementally(createAcroFormPdf(), signRequest,
                List.of(params), signer, new Date(123456789L), false, "layer_step_1", firstProofId, issuer,
                Map.of("step1", "Valeur 1"), null);
        byte[] firstDocument = pdfService.appendSimpleSignatureProof(firstRevision,
                createProof(firstRevision, firstProofId, issuer));
        byte[] secondRevision = pdfService.stampImagesAndFillFormIncrementally(firstDocument, signRequest,
                List.of(params), signer, new Date(223456789L), false, "layer_step_2", secondProofId, issuer,
                Map.of("step2", "Valeur 2"), null);
        byte[] finalDocument = pdfService.appendSimpleSignatureProof(secondRevision,
                createProof(secondRevision, secondProofId, issuer));

        assertThat(secondRevision).startsWith(firstDocument);
        try (PDDocument document = Loader.loadPDF(finalDocument)) {
            PDAcroForm acroForm = document.getDocumentCatalog().getAcroForm();
            assertThat(acroForm.getField("step1").getValueAsString()).isEqualTo("Valeur 1");
            assertThat(acroForm.getField("step2").getValueAsString()).isEqualTo("Valeur 2");
            assertThat(acroForm.getField("step1").getWidgets().get(0).getOptionalContent()).isNotNull();
            assertThat(acroForm.getField("step2").getWidgets().get(0).getOptionalContent()).isNotNull();
        }
        assertThat(pdfService.readSimpleSignatureProofs(finalDocument))
                .extracting(SimpleSignatureProof::getProofId)
                .containsExactly(firstProofId, secondProofId);
        SimpleSignatureValidationService validationService = spy(new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null));
        doReturn(SimpleSignatureValidationService.VerificationResult.VERIFIED)
                .when(validationService).verifyIssuer(any());
        assertThat(validationService.validate(finalDocument))
                .allSatisfy(result -> {
                    assertThat(result.getStatus()).isEqualTo(SimpleSignatureValidationStatus.VERIFIED);
                    assertThat(result.getSigner()).isEqualTo("Ada Lovelace");
                    assertThat(result.getEmail()).isEqualTo("ada@example.org");
                });
    }

    @Test
    void appendsAndValidatesAnAttestedIncrementalProof() throws Exception {
        String proofId = "c84e6b38-bfdd-4f3d-acf5-cb798b9528ec";
        String issuer = "https://signature.example.org";
        byte[] initialPdf = createPdf();
        byte[] signedRevision = appendSignatureMarker(initialPdf, proofId);
        SimpleSignatureProof proof = createProof(signedRevision, proofId, issuer);
        PdfService pdfService = new PdfService(null, null, null, null, null);

        byte[] finalPdf = pdfService.appendSimpleSignatureProof(signedRevision, proof);

        assertThat(finalPdf).startsWith(signedRevision);
        assertThat(pdfService.readSimpleSignatureProofs(finalPdf)).hasSize(1);
        assertThat(pdfService.containsSimpleSignatureToken(signedRevision, proofId)).isTrue();

        FileService fileService = mock(FileService.class);
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        SimpleSignatureValidationService service = spy(new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null));
        doReturn(SimpleSignatureValidationService.VerificationResult.VERIFIED)
                .when(service).verifyIssuer(any());

        List<SimpleSignatureValidationResult> results = service.validate(finalPdf);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).getStatus()).isEqualTo(SimpleSignatureValidationStatus.VERIFIED);
        assertThat(results.get(0).isSignatureTokenPresent()).isTrue();
    }

    @Test
    void recoversAProofFromThePreviousRevisionWhenTheCurrentCatalogNoLongerReferencesIt() throws Exception {
        String proofId = "ac0d8ab8-4aa0-4a3f-8ff5-b33596649838";
        String issuer = "https://signature.example.org";
        byte[] signedRevision = appendSignatureMarker(createPdf(), proofId);
        SimpleSignatureProof proof = createProof(signedRevision, proofId, issuer);
        PdfService pdfService = new PdfService(null, null, null, null, null);
        byte[] pdfWithProof = pdfService.appendSimpleSignatureProof(signedRevision, proof);
        byte[] pdfWithRewrittenCatalog;
        try (PDDocument document = Loader.loadPDF(pdfWithProof);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.getDocumentCatalog().getCOSObject().removeItem(COSName.getPDFName("ESUP_SignatureProofs"));
            document.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
            document.saveIncremental(output);
            pdfWithRewrittenCatalog = output.toByteArray();
        }
        try (PDDocument document = Loader.loadPDF(pdfWithRewrittenCatalog)) {
            assertThat(document.getDocumentCatalog().getCOSObject()
                    .getDictionaryObject(COSName.getPDFName("ESUP_SignatureProofs"))).isNull();
        }
        FileService fileService = mock(FileService.class);
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        SimpleSignatureValidationService service = spy(new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null));
        doReturn(SimpleSignatureValidationService.VerificationResult.VERIFIED)
                .when(service).verifyIssuer(any());

        List<SimpleSignatureValidationResult> results = service.validate(pdfWithRewrittenCatalog);

        assertThat(results).singleElement().satisfies(result -> {
            assertThat(result.getProof().getProofId()).isEqualTo(proofId);
            assertThat(result.getStatus()).isEqualTo(SimpleSignatureValidationStatus.VERIFIED);
        });
    }

    @Test
    void readsTheLegacyProofKeyAndMigratesItWhenAppendingAProof() throws Exception {
        String legacyProofId = "c51a3995-c975-4afd-a02b-4b4932817964";
        String newProofId = "5f888533-3aeb-4054-b133-4acc563874ab";
        String issuer = "https://signature.example.org";
        byte[] signedRevision = appendSignatureMarker(createPdf(), legacyProofId);
        PdfService pdfService = new PdfService(null, null, null, null, null);
        byte[] pdfWithProof = pdfService.appendSimpleSignatureProof(signedRevision,
                createProof(signedRevision, legacyProofId, issuer));
        byte[] legacyPdf;
        try (PDDocument document = Loader.loadPDF(pdfWithProof);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            COSDictionary catalog = document.getDocumentCatalog().getCOSObject();
            COSBase proofs = catalog.getDictionaryObject(COSName.getPDFName("ESUP_SignatureProofs"));
            catalog.setItem(COSName.getPDFName("ESUPSignatureProofs"), proofs);
            catalog.removeItem(COSName.getPDFName("ESUP_SignatureProofs"));
            document.save(output);
            legacyPdf = output.toByteArray();
        }

        assertThat(pdfService.readSimpleSignatureProofs(legacyPdf))
                .extracting(SimpleSignatureProof::getProofId)
                .containsExactly(legacyProofId);

        byte[] migratedPdf = pdfService.appendSimpleSignatureProof(legacyPdf,
                createProof(legacyPdf, newProofId, issuer));

        try (PDDocument document = Loader.loadPDF(migratedPdf)) {
            COSDictionary catalog = document.getDocumentCatalog().getCOSObject();
            assertThat(catalog.getDictionaryObject(COSName.getPDFName("ESUP_SignatureProofs"))).isNotNull();
            assertThat(catalog.getDictionaryObject(COSName.getPDFName("ESUPSignatureProofs"))).isNull();
        }
        assertThat(pdfService.readSimpleSignatureProofs(migratedPdf))
                .extracting(SimpleSignatureProof::getProofId)
                .containsExactly(legacyProofId, newProofId);
    }

    @Test
    void reportsEmbeddedOnlyForAnotherIssuer() throws Exception {
        String proofId = "845397a5-76ec-49a9-9394-fec9379120f5";
        byte[] initialPdf = createPdf();
        byte[] signedRevision = appendSignatureMarker(initialPdf, proofId);
        SimpleSignatureProof proof = createProof(signedRevision, proofId, "https://remote.example.org");
        PdfService pdfService = new PdfService(null, null, null, null, null);
        byte[] finalPdf = pdfService.appendSimpleSignatureProof(signedRevision, proof);
        FileService fileService = mock(FileService.class);
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        SimpleSignatureValidationService service = spy(new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null));
        doReturn(SimpleSignatureValidationService.VerificationResult.UNTRUSTED)
                .when(service).verifyIssuer(any());

        SimpleSignatureValidationResult result = service.validate(finalPdf).get(0);

        assertThat(result.getStatus()).isEqualTo(SimpleSignatureValidationStatus.EMBEDDED_ONLY);
    }

    @Test
    void detectsAChangeInsideTheSignedRevision() throws Exception {
        String proofId = "51d5724d-4367-4c68-8746-a91736af03e9";
        String issuer = "https://signature.example.org";
        byte[] signedRevision = appendSignatureMarker(createPdf(), proofId);
        SimpleSignatureProof proof = createProof(signedRevision, proofId, issuer);
        PdfService pdfService = new PdfService(null, null, null, null, null);
        byte[] finalPdf = pdfService.appendSimpleSignatureProof(signedRevision, proof);
        finalPdf[7] = finalPdf[7] == '7' ? (byte) '6' : (byte) '7';
        FileService fileService = mock(FileService.class);
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null);

        SimpleSignatureValidationResult result = service.validate(finalPdf).get(0);

        assertThat(result.getStatus()).isEqualTo(SimpleSignatureValidationStatus.ALTERED);
    }

    @Test
    void reportsUnavailableHistoryAfterAFullSave() throws Exception {
        String proofId = "56c8204f-bcea-4b97-a8f3-1314a16cbcff";
        String issuer = "https://signature.example.org";
        byte[] signedRevision = appendSignatureMarker(createPdf(), proofId);
        SimpleSignatureProof proof = createProof(signedRevision, proofId, issuer);
        PdfService pdfService = new PdfService(null, null, null, null, null);
        byte[] incrementalPdf = pdfService.appendSimpleSignatureProof(signedRevision, proof);
        byte[] rewrittenPdf;
        try (PDDocument document = Loader.loadPDF(incrementalPdf);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.save(output);
            rewrittenPdf = output.toByteArray();
        }
        FileService fileService = mock(FileService.class);
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null);

        SimpleSignatureValidationResult result = service.validate(rewrittenPdf).get(0);

        assertThat(result.getStatus()).isEqualTo(SimpleSignatureValidationStatus.HISTORY_UNAVAILABLE);
    }

    @Test
    void doesNotUseTheRequestLogWhenTheEmbeddedProofWasRemoved() throws Exception {
        String proofId = "c982c9d9-69c2-42ab-843d-b921207b98b9";
        String issuer = "https://signature.example.org";
        byte[] signedRevision = appendSignatureMarker(createPdf(), proofId);
        SimpleSignatureProof proof = createProof(signedRevision, proofId, issuer);
        FileService fileService = mock(FileService.class);
        when(fileService.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex(((InputStream) invocation.getArgument(0))));
        PdfService pdfService = new PdfService(null, null, null, null, null);
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                pdfService, fileService, null, null, null, null);

        List<SimpleSignatureValidationResult> results = service.validate(signedRevision);

        assertThat(results).isEmpty();
    }

    private byte[] createPdf() throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            return output.toByteArray();
        }
    }

    private byte[] createPng() throws Exception {
        BufferedImage image = new BufferedImage(20, 10, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private byte[] createAcroFormPdf() throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            PDAcroForm acroForm = new PDAcroForm(document);
            document.getDocumentCatalog().setAcroForm(acroForm);
            PDResources resources = new PDResources();
            resources.put(COSName.getPDFName("Helv"),
                    new PDType1Font(Standard14Fonts.FontName.HELVETICA));
            acroForm.setDefaultResources(resources);
            acroForm.setDefaultAppearance("/Helv 10 Tf 0 g");
            addTextField(acroForm, page, "step1", 620);
            addTextField(acroForm, page, "step2", 570);
            document.save(output);
            return output.toByteArray();
        }
    }

    private void addTextField(PDAcroForm acroForm, PDPage page, String name, float y) throws Exception {
        PDTextField field = new PDTextField(acroForm);
        field.setPartialName(name);
        field.setDefaultAppearance("/Helv 10 Tf 0 g");
        PDAnnotationWidget widget = field.getWidgets().get(0);
        widget.setRectangle(new PDRectangle(50, y, 200, 25));
        widget.setPage(page);
        page.getAnnotations().add(widget);
        acroForm.getFields().add(field);
    }

    private SignRequestParams createSignatureParams() {
        SignRequestParams params = new SignRequestParams();
        params.setSignPageNumber(1);
        params.setxPos(20);
        params.setyPos(20);
        params.setSignWidth(120);
        params.setSignHeight(60);
        return params;
    }

    private User createSigner() {
        User signer = new User();
        signer.setFirstname("Ada");
        signer.setName("Lovelace");
        signer.setEmail("ada@example.org");
        return signer;
    }

    private SignRequest createSignRequest() {
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setId(12L);
        step.setSignType(SignType.signature);
        step.setMultiSign(true);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(step);
        workflow.setLiveWorkflowSteps(List.of(step));
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(workflow);
        SignRequest signRequest = new SignRequest();
        signRequest.setToken("request-token");
        signRequest.setParentSignBook(signBook);
        return signRequest;
    }

    private byte[] appendSignatureMarker(byte[] source, String proofId) throws Exception {
        try (PDDocument document = Loader.loadPDF(source); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = document.getPage(0);
            PDAnnotationSquare annotation = new PDAnnotationSquare();
            annotation.setContents("{\"proof_id\": \"" + proofId + "\"}");
            annotation.setPage(page);
            page.getAnnotations().add(annotation);
            COSDictionary pageDictionary = page.getCOSObject();
            while (pageDictionary != null) {
                pageDictionary.setNeedToBeUpdated(true);
                pageDictionary = pageDictionary.getCOSDictionary(COSName.PARENT);
            }
            document.saveIncremental(output);
            return output.toByteArray();
        }
    }

    private SimpleSignatureProof createProof(byte[] signedRevision, String proofId, String issuer) {
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofVersion(1);
        proof.setProofId(proofId);
        proof.setIssuer(issuer);
        proof.setDigestAlgorithm("SHA3-256");
        proof.setDigestScope("SIGNED_REVISION");
        proof.setRevisionLength((long) signedRevision.length);
        proof.setDocumentDigest(DigestUtils.sha3_256Hex(signedRevision));
        proof.setCreatedAt(new Date(123456789L));
        return proof;
    }

}
