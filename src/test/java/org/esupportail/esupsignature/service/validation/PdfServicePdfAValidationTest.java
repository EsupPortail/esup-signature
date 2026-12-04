package org.esupportail.esupsignature.service.validation;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.esupportail.esupsignature.service.LogService;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquare;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.xmpbox.XMPMetadata;
import org.apache.xmpbox.schema.PDFAIdentificationSchema;
import org.apache.xmpbox.xml.XmpSerializer;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.pdf.PdfConfig;
import org.esupportail.esupsignature.config.pdf.PdfProperties;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.verapdf.gf.foundry.VeraGreenfieldFoundryProvider;
import org.verapdf.pdfa.Foundries;
import org.verapdf.pdfa.PDFAParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.ValidationResult;
import org.springframework.context.i18n.LocaleContextHolder;

import javax.imageio.ImageIO;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

class PdfServicePdfAValidationTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(PdfService.class);

    @TempDir
    Path temporaryDirectory;

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void validatesAnUndeclaredPdfAgainstTheConfiguredProfile(int level) throws Exception {
        List<String> report = createService(level).checkPDFA(createPdf(null), true);

        assertThat(report).hasSizeGreaterThan(2);
        assertThat(report.get(0)).isEqualTo("secondary");
        assertThat(report.get(1)).contains("PDF/A-" + level + "b");
        assertThat(report.subList(2, report.size())).anyMatch(message -> message.contains("Metadata"));
        assertThat(report.subList(2, report.size())).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 90, 180, 270})
    void horizontalAnnotationKeepsItsThicknessWhileStretchingOnRotatedPages(int rotation) throws Exception {
        byte[] source;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(new PDRectangle(200, 300));
            page.setCropBox(new PDRectangle(10, 20, 180, 260));
            page.setRotation(rotation);
            document.addPage(page);
            document.save(output);
            source = output.toByteArray();
        }
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setSignType(SignType.signature);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(step);
        SignBook book = new SignBook();
        book.setLiveWorkflow(workflow);
        SignRequest request = new SignRequest();
        request.setParentSignBook(book);
        PdfService service = new PdfService(null, null, new GlobalProperties(), mock(LogService.class), null);

        SignRequestParams shortLine = new SignRequestParams();
        shortLine.setSignImageNumber(-4);
        shortLine.setSignWidth(24);
        shortLine.setSignHeight(20);
        shortLine.setxPos(20);
        shortLine.setyPos(20);
        SignRequestParams longLine = new SignRequestParams();
        longLine.setSignImageNumber(-4);
        longLine.setSignWidth(60);
        longLine.setSignHeight(10);
        longLine.setSignScale(2f);
        longLine.setxPos(20);
        longLine.setyPos(60);

        byte[] stamped = service.stampImagesIncrementally(source, request, List.of(shortLine, longLine),
                new User(), new Date(), false, "layer", null, null);
        try (PDDocument document = Loader.loadPDF(stamped)) {
            PDFRenderer renderer = new PDFRenderer(document);
            renderer.setRenderingHints(new RenderingHints(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE));
            BufferedImage image = renderer.renderImageWithDPI(0, 144);
            int[] centers = {60, 140};
            for (int index = 0; index < centers.length; index++) {
                int centerY = centers[index];
                int expectedHeight = 4;
                int painted = 0;
                for (int row = centerY - 20; row < centerY + 20; row++) {
                    if (((image.getRGB(60, row) >> 16) & 255) < 128) painted++;
                }
                assertThat(painted).isCloseTo(expectedHeight, org.assertj.core.api.Assertions.within(1));
                assertThat(image.getRGB(60, centerY)).isEqualTo(0xff000000);
            }
            assertThat(image.getRGB(220, 60)).isEqualTo(0xffffffff);
            assertThat(image.getRGB(220, 140)).isEqualTo(0xff000000);
        }
    }

    @Test
    void countsDistinctFailedRulesInTheSummary() throws Exception {
        byte[] pdf = createPdf(null);
        VeraGreenfieldFoundryProvider.initialise();
        int failedRules;
        try (PDFAParser parser = Foundries.defaultInstance().createParser(new ByteArrayInputStream(pdf),
                PDFAFlavour.PDFA_3_B);
             PDFAValidator validator = Foundries.defaultInstance().createValidator(parser.getFlavour(), false)) {
            ValidationResult validation = validator.validate(parser);
            failedRules = validation.getFailedChecks().size();
        }
        Locale previousLocale = LocaleContextHolder.getLocale();
        try {
            LocaleContextHolder.setLocale(Locale.FRENCH);
            List<String> report = createService(3).checkPDFA(pdf, true);
            assertThat(failedRules).isGreaterThan(1);
            assertThat(report.get(1)).isEqualTo("Non conforme PDF/A-3b — " + failedRules + " règles non respectées.");
        } finally {
            LocaleContextHolder.setLocale(previousLocale);
        }
    }

    @Test
    void returnsNoComplianceVerdictWhenValidationCannotRun() {
        assertThat(createService(3).checkPDFA("invalid PDF".getBytes(StandardCharsets.US_ASCII), true)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void validatesAgainstTheConfiguredProfileRegardlessOfTheDeclaredProfile(int level) throws Exception {
        for (int declaredLevel = 1; declaredLevel <= 3; declaredLevel++) {
            List<String> report = createService(level).checkPDFA(createPdf(declaredLevel), false);

            assertThat(report).hasSize(2);
            assertThat(report.get(1)).contains("PDF/A-" + level + "b");
        }
    }

    @Test
    void validatesIncrementalLayersWithoutChangingTheSignedRevision() throws Exception {
        byte[] original = createPdf(null);
        byte[] incremental;
        try (PDDocument document = Loader.loadPDF(original)) {
            PDOptionalContentProperties layers = new PDOptionalContentProperties();
            layers.addGroup(new PDOptionalContentGroup("signature"));
            document.getDocumentCatalog().setOCProperties(layers);
            document.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.saveIncremental(output);
            incremental = output.toByteArray();
        }
        byte[] beforeValidation = incremental.clone();

        List<String> report = createService(3).checkPDFA(incremental, true);

        assertThat(report).hasSizeGreaterThan(2);
        assertThat(report.get(1)).contains("PDF/A-3b");
        assertThat(incremental).isEqualTo(beforeValidation);
        assertThat(Arrays.copyOf(incremental, original.length)).isEqualTo(original);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void ghostscriptConversionAndStampsUseTheConfiguredProfile(int level) throws Exception {
        Path ghostscript = Path.of("/usr/bin/gs");
        if (!Files.isExecutable(ghostscript)) {
            ghostscript = Path.of("/usr/local/bin/gs");
        }
        assumeTrue(Files.isExecutable(ghostscript), "Ghostscript is required for conversion testing");
        PdfProperties properties = new PdfProperties();
        properties.setPdfALevel(level);
        properties.setPathToGS(ghostscript.toString());
        Path iccProfile = temporaryDirectory.resolve("srgb.icc");
        Files.write(iccProfile, new ClassPathResource("srgb.icc").getInputStream().readAllBytes());
        String definition = new String(new ClassPathResource("PDFA_def.ps").getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        List<String> lines = new ArrayList<>(definition.lines().toList());
        lines.set(11, "/ICCProfile (" + iccProfile + ") % Customise");
        Path definitionPath = temporaryDirectory.resolve("PDFA_def.ps");
        Files.write(definitionPath, lines, StandardCharsets.UTF_8);
        PdfConfig config = mock(PdfConfig.class);
        when(config.getPdfProperties()).thenReturn(properties);
        when(config.getPdfADefPath()).thenReturn(definitionPath);
        when(config.getIccProfilePath()).thenReturn(iccProfile);
        PdfService service = new PdfService(config, null, null, null, null);

        byte[] converted = service.convertToPDFA(createPdf(null));

        VeraGreenfieldFoundryProvider.initialise();
        try (PDFAParser parser = Foundries.defaultInstance().createParser(new ByteArrayInputStream(converted))) {
            assertThat(parser.getFlavours()).isNotEmpty();
            assertThat(parser.getFlavour().getId()).isEqualTo(level + "b");
        }
        assertThat(service.checkPDFA(converted, false).get(0)).isEqualTo("success");

        FileService files = mock(FileService.class);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", png);
        when(files.getDefaultImage(any(), any(), any(), anyBoolean()))
                .thenAnswer(invocation -> new ByteArrayInputStream(png.toByteArray()));
        when(files.addTextToImage(any(InputStream.class), any(), any(), any(), any(), anyBoolean()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(files.getFileChecksum(any(InputStream.class)))
                .thenAnswer(invocation -> DigestUtils.sha3_256Hex((InputStream) invocation.getArgument(0)));
        GlobalProperties globals = new GlobalProperties();
        globals.setRootUrl("https://signature.example.org");
        LogService logs = mock(LogService.class);
        when(logs.getIp()).thenReturn("127.0.0.1");
        PdfService signingService = new PdfService(config, files, globals, logs, null);
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setId(12L);
        step.setSignType(SignType.signature);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(step);
        workflow.setLiveWorkflowSteps(List.of(step));
        SignBook book = new SignBook();
        book.setLiveWorkflow(workflow);
        SignRequest request = new SignRequest();
        request.setParentSignBook(book);
        request.setToken("test-token");
        SignRequestParams params = new SignRequestParams();
        params.setSignPageNumber(1);
        params.setxPos(20);
        params.setyPos(20);
        params.setSignWidth(120);
        params.setSignHeight(60);
        SignRequestParams imageParams = new SignRequestParams();
        imageParams.setSignImageNumber(-1);
        imageParams.setxPos(20);
        imageParams.setyPos(100);
        SignRequestParams textParams = new SignRequestParams();
        textParams.setTextPart("Annotation");
        textParams.setFontSize(10);
        textParams.setxPos(20);
        textParams.setyPos(180);
        User signer = new User();
        signer.setFirstname("Ada");
        signer.setName("Lovelace");
        signer.setEmail("ada@example.org");
        String proofId = "test-proof";
        byte[] signedRevision = signingService.stampImagesIncrementally(converted, request,
                List.of(params, imageParams, textParams),
                signer, new Date(), false, "layer_12", proofId, globals.getRootUrl());
        try (PDDocument document = Loader.loadPDF(signedRevision)) {
            assertThat(document.getPage(0).getResources().getXObjectNames()).isNotEmpty();
            assertThat(document.getDocumentCatalog().getOCProperties().getGroupNames()).contains("layer_12");
            assertThat(document.getPage(0).getAnnotations().stream()
                    .filter(annotation -> annotation instanceof PDAnnotationSquare)).hasSize(2);
            for (PDAnnotation annotation : document.getPage(0).getAnnotations()) {
                if (annotation instanceof PDAnnotationSquare) {
                    assertThat(annotation.getRectangle().getWidth()).isPositive();
                    assertThat(annotation.getRectangle().getHeight()).isPositive();
                    assertThat(annotation.getAnnotationName()).isEqualTo("layer_12");
                    assertThat(annotation.getOptionalContent()).isNotNull();
                    assertThat(annotation.getContents()).contains(proofId);
                    assertThat(annotation.getNormalAppearanceStream()).isNotNull();
                    try (InputStream appearance = annotation.getNormalAppearanceStream().getContents()) {
                        assertThat(appearance.readAllBytes()).isEmpty();
                    }
                }
            }
        }
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofVersion(1);
        proof.setProofId(proofId);
        proof.setIssuer(globals.getRootUrl());
        proof.setDigestAlgorithm("SHA3-256");
        proof.setDigestScope("SIGNED_REVISION");
        proof.setRevisionLength((long) signedRevision.length);
        proof.setDocumentDigest(DigestUtils.sha3_256Hex(signedRevision));
        proof.setCreatedAt(new Date());
        byte[] signedDocument = signingService.appendSimpleSignatureProof(signedRevision, proof);
        assertThat(signedDocument).startsWith(signedRevision);
        SimpleSignatureValidationService validation = spy(new SimpleSignatureValidationService(
                signingService, files, null, null, null, null));
        doReturn(SimpleSignatureValidationService.VerificationResult.VERIFIED)
                .when(validation).verifyIssuer(any());
        assertThat(validation.validate(signedDocument)).singleElement()
                .satisfies(result -> assertThat(result.getStatus()).isEqualTo(SimpleSignatureValidationStatus.VERIFIED));
        List<String> signedPdfAReport = signingService.checkPDFA(signedDocument, true);
        assertThat(signedPdfAReport.get(0)).as("PDF/A report: %s", signedPdfAReport).isEqualTo("success");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void metadataPreparationDeclaresTheConfiguredProfile(int level) throws Exception {
        PdfProperties properties = new PdfProperties();
        properties.setPdfALevel(level);
        SignRequest request = new SignRequest();
        request.setId(1L);
        request.setTitle("Test");
        request.setToken("test-token");
        User user = new User();
        user.setEppn("test@example.org");
        request.setCreateBy(user);
        LogService logService = mock(LogService.class);
        when(logService.getSignLogs(1L)).thenReturn(List.of());
        PdfService service = new PdfService(new PdfConfig(properties), null, new GlobalProperties(), logService, null);

        byte[] prepared = service.writeMetadatas(createPdf(null), "test.pdf", request, List.of());

        VeraGreenfieldFoundryProvider.initialise();
        try (PDFAParser parser = Foundries.defaultInstance().createParser(new ByteArrayInputStream(prepared))) {
            assertThat(parser.getFlavours()).isNotEmpty();
            assertThat(parser.getFlavour().getId()).isEqualTo(level + "b");
        }
    }

    @Test
    void preservesTheMillisecondDateInTheNewProofEncoding() throws Exception {
        Date createdAt = new Date(1791272004057L);
        PdfService service = createService(3);
        SimpleSignatureProof proof = datedProof(createdAt);

        byte[] pdf = service.appendSimpleSignatureProof(createPdf(null), proof);

        assertThat(service.readSimpleSignatureProofs(pdf)).singleElement()
                .satisfies(actual -> assertThat(actual.getCreatedAt()).isEqualTo(createdAt));
        try (PDDocument document = Loader.loadPDF(pdf)) {
            COSArray proofs = (COSArray) document.getDocumentCatalog().getCOSObject()
                    .getDictionaryObject(COSName.getPDFName("ESUP_SignatureProofs"));
            COSDictionary dictionary = (COSDictionary) proofs.getObject(0);
            assertThat(dictionary.getString(COSName.getPDFName("CreatedAt")))
                    .isEqualTo(Long.toString(createdAt.getTime()));
        }
    }

    @Test
    void stillReadsLegacyIntegerDates() throws Exception {
        Date createdAt = new Date(1791272004057L);
        PdfService service = createService(3);
        byte[] pdf = service.appendSimpleSignatureProof(createPdf(null), datedProof(createdAt));
        byte[] legacyPdf;
        try (PDDocument document = Loader.loadPDF(pdf)) {
            COSArray proofs = (COSArray) document.getDocumentCatalog().getCOSObject()
                    .getDictionaryObject(COSName.getPDFName("ESUP_SignatureProofs"));
            COSDictionary dictionary = (COSDictionary) proofs.getObject(0);
            dictionary.setLong(COSName.getPDFName("CreatedAt"), createdAt.getTime());
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            legacyPdf = output.toByteArray();
        }

        assertThat(service.readSimpleSignatureProofs(legacyPdf)).singleElement()
                .satisfies(actual -> assertThat(actual.getCreatedAt()).isEqualTo(createdAt));
    }

    private SimpleSignatureProof datedProof(Date createdAt) {
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofVersion(1);
        proof.setProofId("test-date");
        proof.setIssuer("https://signature.example.org");
        proof.setDigestAlgorithm("SHA3-256");
        proof.setDigestScope("SIGNED_REVISION");
        proof.setRevisionLength(1L);
        proof.setDocumentDigest("digest");
        proof.setCreatedAt(createdAt);
        return proof;
    }

    private PdfService createService(int level) {
        PdfProperties properties = new PdfProperties();
        properties.setPdfALevel(level);
        return new PdfService(new PdfConfig(properties), null, null, null, null);
    }

    private byte[] createPdf(Integer declaredLevel) throws Exception {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 750);
                content.showText("PDF/A validation");
                content.endText();
            }
            if (declaredLevel != null) {
                XMPMetadata metadata = XMPMetadata.createXMPMetadata();
                PDFAIdentificationSchema identification = metadata.createAndAddPDFAIdentificationSchema();
                identification.setPart(declaredLevel);
                identification.setConformance("B");
                ByteArrayOutputStream xmp = new ByteArrayOutputStream();
                new XmpSerializer().serialize(metadata, xmp, true);
                PDMetadata pdfMetadata = new PDMetadata(document);
                pdfMetadata.importXMPMetadata(xmp.toByteArray());
                document.getDocumentCatalog().setMetadata(pdfMetadata);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }
}
